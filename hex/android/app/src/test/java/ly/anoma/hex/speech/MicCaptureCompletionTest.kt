package ly.anoma.hex.speech

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import ly.anoma.hex.keyboard.DictationField
import ly.anoma.hex.keyboard.VoiceOnly
import ly.anoma.hex.speech.MicCapture.Ticket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Run the main-thread ticket transitions with synthetic results, without a recorder or decoder. */
class MicCaptureCompletionTest {
    @Test fun silenceUsesSelectedDelayAndResetsAfterResumedSpeech() {
        assertNull(AutoStop.Off.endpoint())
        for (setting in listOf(AutoStop.Short, AutoStop.Medium, AutoStop.Long)) {
            val end = requireNotNull(setting.endpoint())
            val edges = SpeechEdges()
            var count = 0L
            fun frame(rms: Double): Boolean {
                count += 640
                return end.reached(edges, count, 640, rms)
            }
            repeat(20) { assertTrue(!frame(.001)) }
            repeat(6) { assertTrue(!frame(.05)) }
            repeat(setting.seconds * 25 - 1) { assertTrue(!frame(.001)) }
            repeat(5) { assertTrue(!frame(.04)) }
            repeat(setting.seconds * 25 - 1) { assertTrue(!frame(.001)) }
            assertTrue(frame(.001))
        }
    }

    @Test fun knockDoesNotArmAutoStopAndInitialSilenceTimesOut() {
        val end = VoiceEndpoint(16_000)
        repeat(375) { frame ->
            val stop = end.ended(frame * 640L, 640, if (frame in 20..21) .08 else .0002, 2000, 15000)
            assertEquals(frame == 374, stop)
        }
    }

    @Test fun recognizerKeepsItsOwnFixedDeadlines() {
        val end = SpeechEnd(600, 2000)
        val edges = SpeechEdges()
        assertTrue(!end.reached(edges, 31999))
        assertTrue(end.reached(edges, 32000))
        edges.block(0, 1920, true)
        assertTrue(!end.reached(edges, 11519))
        assertTrue(end.reached(edges, 11520))
    }

    private val options = SpeechOptions(Style.Verbatim, DictationLanguage.English, false, false)
    private val jobs = mutableListOf<Long>()
    private val inserts = mutableListOf<Pair<Int, String>>()
    private val delivered = mutableListOf<Ticket>()
    private val released = mutableListOf<Ticket>()
    private val queue = MicCapture.TicketQueue(
        insert = { text, _, _, field, job -> jobs.add(job); inserts.add(field to text) },
        release = { released.add(it) }
    )

    private fun ticket(field: Int) = Ticket(options, field, null, null)
    private fun complete(ticket: Ticket, text: String?, note: String? = null) =
        queue.complete(ticket, note, text, null, null, failed = text == null) { delivered.add(it) }

    /** Observe the real queue from inside insert, before MicCapture publishes the next phase. */
    private inner class VoiceDelivery {
        var active: Ticket? = null
        val departures = mutableListOf<String>()
        val results: MicCapture.TicketQueue = MicCapture.TicketQueue(::insert) {}

        private fun insert(text: String, heard: String, written: SpeechOptions, field: Int, job: Long) {
            jobs.add(job)
            inserts.add(field to text)
            if (!results.hasOutstanding(active)) departures.add(text)
        }

        fun finish(ticket: Ticket, text: String?) =
            results.complete(ticket, if (text == null) "failed" else null, text, null, null, text == null) {
                delivered.add(it)
            }
    }

    @Test fun olderSuccessDuringShortcutRecordingLeavesOnlyAfterNewerSuccess() {
        val h = VoiceDelivery()
        val a = ticket(1)
        val b = ticket(2)
        h.results.enqueue(a)
        h.active = b
        h.finish(a, "first")
        assertEquals(listOf(1 to "first"), inserts)
        assertTrue(h.departures.isEmpty())
        h.active = null
        h.results.enqueue(b)
        h.finish(b, "second")
        assertEquals(listOf(1 to "first", 2 to "second"), inserts)
        assertEquals(listOf("second"), h.departures)
        assertEquals(listOf(a.job, b.job), jobs)
    }

    @Test fun microphoneFreeWithNewerDecodeQueuedStillDefersDeparture() {
        val h = VoiceDelivery()
        val a = ticket(1)
        val b = ticket(1)
        h.results.enqueue(a)
        h.results.enqueue(b)
        h.finish(a, "first")
        assertTrue(h.departures.isEmpty())
        h.finish(b, "second")
        assertEquals(listOf("second"), h.departures)
        assertEquals(listOf(a, b), delivered)
    }

    @Test fun newerRecorderFailureWaitingBehindSuccessKeepsItsFailureNoteAndDeadline() {
        val h = VoiceDelivery()
        val a = ticket(1)
        val b = ticket(1)
        h.results.enqueue(a)
        assertNull(h.finish(b, null))
        assertEquals("failed", h.finish(a, "first"))
        assertEquals(listOf(1 to "first"), inserts)
        assertTrue(h.departures.isEmpty())
    }

    @Test fun ordinarySuccessLeavesOnceInsideDeliveryEvenBeforeIdleIsPublished() {
        val h = VoiceDelivery()
        val only = ticket(1)
        h.results.enqueue(only)
        h.finish(only, "only")
        assertEquals(listOf("only"), h.departures)
        assertEquals(listOf(1 to "only"), inserts)
    }

    @Test fun voiceOnlySuccessUsesOutstandingTicketsAtTheCommitSite() {
        val ime = File("src/main/java/ly/anoma/hex/keyboard/HexKeyboard.kt").readText()
        val commit = ime.substringAfter("private fun commitSpeech(").substringBefore("private fun insertSpoken(")
        assertEquals(listOf("if (!capture.hasOutstanding) leaveVoiceOnly()"),
            commit.lines().map { it.trim() }.filter { it.contains("leaveVoiceOnly()") })
    }

    @Test fun voiceRestartWhileFinishingAndQueuedDeliversOnceOnlyToTheOriginalField() {
        for (sameField in listOf(true, false)) {
            val fields = DictationField().apply { started("example") }
            val original = ticket(fields.current)
            val accepted = mutableListOf<String>()
            val kept = mutableListOf<Int>()
            val results = MicCapture.TicketQueue(insert = { text, _, _, field, job ->
                assertEquals(original.job, job)
                if (fields.takes(field, connected = true, secure = false)) accepted.add(text) else kept.add(field)
            }, release = {})
            var active: Ticket? = original
            val shown = mutableListOf<SpeechPhase>()
            fun restart() {
                // Model MicCapture.canStart on each side of the recorder-to-decoder handoff.
                val canStart = active == null
                VoiceOnly.onShow(SpeechPhase.Transcribing, restarting = true, left = false,
                    collapsed = false, pendingNote = null, start = {
                        error(if (canStart) "second recording" else "idle microphone error")
                    }) { phase, _ -> shown.add(phase) }
            }
            original.requestFinish()
            restart()
            active = null
            results.enqueue(original)
            fields.started("example", sameField = sameField)
            if (!sameField) results.leave()
            restart()
            assertEquals(listOf(SpeechPhase.Transcribing, SpeechPhase.Transcribing), shown)
            results.complete(original, null, "final", null, null, false) { delivered.add(it) }
            assertEquals(if (sameField) listOf("final") else emptyList(), accepted)
            assertEquals(if (sameField) emptyList() else listOf(original.field), kept)
            assertNull(results.oldest)
        }
        assertEquals(2, delivered.distinct().size)
        assertEquals(2, delivered.size)
    }

    @Test fun repeatedFinishRequestsAndOneDecodeInsertOncePerTicketInOrder() {
        val first = ticket(1)
        first.requestFinish()
        val tick = first.tickAt
        first.requestFinish()
        assertTrue(first.finish)
        assertEquals(tick, first.tickAt)
        queue.enqueue(first)
        val second = ticket(2)
        queue.enqueue(second)
        complete(second, "same")
        assertTrue(inserts.isEmpty())
        complete(first, "same")
        assertEquals(listOf(1 to "same", 2 to "same"), inserts)
        assertEquals(listOf(first, second), delivered)
        assertNull(queue.oldest)
    }

    @Test fun cancellingActiveAfterFinishDropsLateResultAndKeepsEarlierDecode() {
        val earlier = ticket(1)
        queue.enqueue(earlier)
        val active = ticket(2)
        active.requestFinish()
        queue.discard(active)
        assertNull(complete(active, "discard", "stale"))
        assertEquals(listOf(active), released)
        complete(earlier, "keep")
        assertEquals(listOf(1 to "keep"), inserts)
        assertEquals(listOf(earlier), delivered)
    }

    @Test fun cancellingQueueDropsBothBlockedResultAndPostedDecode() {
        val first = ticket(1)
        queue.enqueue(first)
        val later = ticket(2)
        queue.enqueue(later)
        complete(later, "blocked")
        queue.discardAll()
        assertTrue(first.cancelled && later.cancelled)
        assertNull(complete(first, "late", "stale"))
        assertTrue(inserts.isEmpty())
        assertTrue(delivered.isEmpty())
        assertNull(queue.oldest)
    }

    @Test fun leavingKeepsOriginalFieldAndSuppressesItsNote() {
        val old = ticket(7)
        queue.enqueue(old)
        queue.leave()
        assertNull(complete(old, "keep", "old field"))
        assertEquals(listOf(7 to "keep"), inserts)
        assertEquals(listOf(old), delivered)
    }

    @Test fun replayBeforeAndAfterDrainCannotRewriteOrRedeliver() {
        val a = ticket(7)
        val b = ticket(7)
        assertTrue(queue.enqueue(a))
        assertTrue(!queue.enqueue(a))
        queue.enqueue(b)
        complete(b, "second")
        complete(b, "replace")
        complete(a, "first")
        assertTrue(!queue.enqueue(a))
        complete(a, "replay")
        complete(b, null, "error")
        assertEquals(listOf(a.job, b.job), jobs)
        assertEquals(listOf(7 to "first", 7 to "second"), inserts)
        assertEquals(listOf(a, b), delivered)
        assertEquals(listOf(b, a), released)
        assertNull(queue.oldest)
    }

    @Test fun earlierCompletionNeverReopensListeningAfterLaterFinish() {
        val a = ticket(1)
        val b = ticket(2)
        queue.enqueue(a)
        b.requestFinish()
        complete(a, "first")
        assertEquals(SpeechPhase.Transcribing, queue.phaseFor(b, SpeechPhase.Transcribing))
        assertEquals(listOf(a.job), jobs)
    }

    @Test fun failedPrefixEmptyAndCancelledHaveDistinctDelivery() {
        val callbacks = mutableListOf<Long>()
        val resolved = options.copy(learnFixes = true)
        val results = MicCapture.TicketQueue({ _, _, _, _, _ -> error("unexpected insert") },
            { field, job, actual ->
                assertEquals(1, field)
                assertEquals(resolved, actual)
                callbacks.add(job)
            }) {}
        val failed = ticket(1)
        val empty = ticket(1)
        val cancelled = ticket(1)
        results.enqueue(failed)
        results.complete(empty, null, "", null, resolved, false) {}
        assertTrue(callbacks.isEmpty())
        results.complete(failed, "failed", "prefix", null, resolved, true) {}
        results.discard(cancelled)
        results.complete(cancelled, null, null, null, resolved, true) {}
        results.complete(failed, null, null, null, resolved, true) {}
        assertEquals(listOf(failed.job, empty.job), callbacks)
    }

    @Test fun recorderFailureWaitsBehindDecodeAndNeverInserts() {
        val first = ticket(1)
        queue.enqueue(first)
        queue.leave()
        val failed = ticket(2)
        assertNull(complete(failed, null, "failed"))
        assertEquals("failed", complete(first, "keep", "old field"))
        assertEquals(listOf(1 to "keep"), inserts)
        assertEquals(listOf(first, failed), delivered)
    }

    private inner class FakeCapture(val owner: Ticket = ticket(1)) {
        val reads = RecorderReads(640)
        var time = 0L
        var calls = 0
        val frames = mutableListOf<Int>()
        val events = mutableListOf<String>()
        val pcm = ShortArray(640)
        var copied = 0
        var generated = 0
        fun run(fault: String = "", wait: () -> Unit = {}, next: (Int) -> Int) {
            fun event(name: String) {
                events.add(name)
                if (name == fault) error(name)
            }
            reads.capture(owner, pcm, { event("start") }, { buffer, offset, remaining ->
                check(++calls < 1000)
                check(offset + remaining == 640)
                if (fault == "read") error("read")
                val n = next(remaining)
                if (n in 1..remaining) repeat(n) { buffer[offset + it] = (++generated).toShort() }
                n
            }, { time }, {
                assertEquals(10L, it)
                time += it
                wait()
            }, { n ->
                repeat(n) { assertEquals((++copied).toShort(), pcm[it]) }
                frames.add(n)
                true
            }, { event("stop") }, { event("release") }, { event("restore") })
        }
        fun terminal() {
            assertEquals(listOf("start","stop","release","restore"), events)
            assertTrue(pcm.all { it.toInt() == 0 })
            val samples = copied.toLong()
            reads.dispatch(owner, false, samples, samples, 16000, { note, failed ->
                events.add(if (failed) "failed" else "empty")
                queue.complete(owner, note, null, null, null, failed) { delivered.add(it) }
            }, {
                events.add("decode")
                complete(owner, "synthetic")
            })
        }
    }

    @Test fun unexpectedReadEndsFailWithOrWithoutVoicedPrefixEvenIfFinishing() {
        for (blocks in listOf(0,8)) for (failure in listOf(-6,-1,641)) {
            val f = FakeCapture()
            f.run { if (f.frames.size < blocks) it else { f.owner.requestFinish(); failure } }
            f.terminal()
            assertTrue(f.owner.failed)
            assertEquals("Microphone stopped unexpectedly", f.owner.note)
            assertEquals("failed", f.events.last())
            assertEquals(1, delivered.count { it === f.owner })
        }
        assertTrue(inserts.isEmpty())
    }

    @Test fun shortReadsAggregateAcrossEmptyPollsAndFinishFlushesExactlyOnce() {
        val f = FakeCapture()
        f.run {
            when {
                f.frames.size == 7 -> { f.owner.requestFinish(); f.owner.requestFinish(); 17 }
                f.calls % 14 <= 11 -> 0
                it == 640 -> 29
                else -> it
            }
        }
        f.terminal()
        assertEquals(List(7) { 640 } + 17, f.frames)
        assertEquals(4497, f.copied)
        assertEquals(listOf(1 to "synthetic"), inserts)
        assertEquals("decode", f.events.last())
    }

    @Test fun emptyPollsTimeoutEvenWithNoEndpointOrPartialProgress() {
        for (prefix in listOf(0,8)) for (trickle in listOf(false,true)) {
            val f = FakeCapture()
            f.run {
                when {
                    f.frames.size < prefix -> it
                    trickle && f.calls % 3 == 0 -> 1
                    else -> 0
                }
            }
            f.terminal()
            assertEquals(1000L, f.time)
            assertEquals(prefix * 640, f.copied)
            assertEquals("failed", f.events.last())
            assertEquals(1, released.count { it === f.owner })
        }
        assertTrue(inserts.isEmpty())
    }

    @Test fun deadlineCheckedOnBothSidesOfReadAndResetsForNextFrame() {
        for (elapsed in listOf(999L,1000L,1200L)) {
            val f = FakeCapture()
            f.run {
                f.time += if (f.calls == 8) elapsed else 250L
                if (f.calls == 8) f.owner.requestFinish()
                it
            }
            f.terminal()
            assertEquals(if (elapsed < 1000) "decode" else "failed", f.events.last())
            assertEquals(if (elapsed < 1000) 8 else 7, f.frames.size)
        }
        assertEquals(1, inserts.size)
    }

    @Test fun cancelWinsDuringWaitLateReadOrCleanupBoundary() {
        for (stage in listOf("wait","late","cleaned")) {
            val f = FakeCapture()
            fun cancel() { queue.discard(f.owner); queue.discard(f.owner) }
            f.run(wait = { cancel() }) {
                if (f.calls <= 8) it
                else if (stage == "wait") 0
                else {
                    f.owner.requestFinish()
                    if (stage == "late") { f.time += 1200; cancel() }
                    it
                }
            }
            if (stage == "cleaned") cancel()
            f.terminal()
            assertEquals(9, f.calls)
            assertEquals(if (stage == "cleaned") 9 else 8, f.frames.size)
            assertEquals("restore", f.events.last())
            assertEquals(1, released.count { it === f.owner })
        }
        assertTrue(inserts.isEmpty() && delivered.isEmpty())
    }

    @Test fun suspendedCallCannotBePreemptedButLateReturnCannotSucceed() {
        for (cancel in listOf(false, true)) {
            val f = FakeCapture()
            val suspended = CountDownLatch(1)
            val resume = CountDownLatch(1)
            val worker = FutureTask<Unit> {
                f.run {
                    if (f.calls == 9) {
                        suspended.countDown()
                        check(resume.await(5, TimeUnit.SECONDS))
                    }
                    it
                }
            }
            Thread(worker).start()
            try {
                assertTrue(suspended.await(5, TimeUnit.SECONDS))
                f.owner.requestFinish()
                if (cancel) queue.discard(f.owner)
                f.time += 1500
                assertEquals(listOf("start"), f.events)
                assertTrue(!worker.isDone)
            } finally {
                resume.countDown()
            }
            worker.get(5, TimeUnit.SECONDS)
            f.terminal()
            assertEquals(8, f.frames.size)
            assertEquals(if (cancel) "restore" else "failed", f.events.last())
            assertEquals(1, released.count { it === f.owner })
        }
        assertEquals(1, delivered.size)
        assertTrue(inserts.isEmpty())
    }

    @Test fun endpointStopsPollingAndPreCancelledTicketNeverStarts() {
        for (cancel in listOf(false, true)) {
            val f = FakeCapture()
            if (cancel) queue.discard(f.owner)
            var frames = 0
            f.reads.capture(f.owner, f.pcm, { f.events.add("start") }, { _, _, n ->
                check(++f.calls <= 8)
                n
            }, { 0L }, { error("unexpected wait") }, { ++frames < 8 },
                { f.events.add("stop") }, { f.events.add("release") }, { f.events.add("restore") })
            assertEquals(if (cancel) 0 else 8, f.calls)
            assertEquals(if (cancel) listOf("stop","release","restore")
                else listOf("start","stop","release","restore"), f.events)
        }
    }

    @Test fun finishDuringEmptyPollPreservesBufferedTailWithoutAnExtraRead() {
        val f = FakeCapture()
        f.run(wait = { f.owner.requestFinish() }) {
            when (f.calls) { in 1..8 -> it; 9 -> 51; 10 -> 0; else -> error("extra poll") }
        }
        f.terminal()
        assertEquals(10L, f.time)
        assertEquals(5171, f.copied)
        assertEquals("decode", f.events.last())
    }

    @Test fun invalidShortReadRemainderAndQueuedStreamFailureDoNotDecode() {
        for (stream in listOf(false,true)) {
            val f = FakeCapture()
            f.run {
                when (f.calls) {
                    in 1..8 -> it
                    9 -> 639
                    10 -> { assertEquals(1, it); f.owner.streamFailed = stream; if (stream) 1 else 2 }
                    else -> error("extra poll")
                }
            }
            f.terminal()
            assertEquals("failed", f.events.last())
            assertEquals(8, f.frames.size)
        }
        assertTrue(inserts.isEmpty())
    }

    @Test fun cleanupEvenOnStartReadStopOrReleaseException() {
        for (stage in listOf("start","read","stop","release")) {
            val f = FakeCapture()
            val thrown = runCatching { f.run(fault = stage) { f.owner.requestFinish(); it } }.exceptionOrNull()
            assertEquals(stage, thrown?.message)
            assertEquals(listOf("start","stop","release","restore"), f.events)
            assertTrue(f.pcm.all { it.toInt() == 0 })
        }
    }

    @Test fun readFailureWaitsForEarlierDeliveryAndCancellationWins() {
        val first = ticket(1)
        queue.enqueue(first)
        val next = ticket(2)
        val f = FakeCapture(next)
        f.run { if (f.frames.size < 8) it else 0 }
        assertEquals(1000L, f.time)
        val r = f.reads
        r.dispatch(next,false,5120,5120,16000,{ note,failed ->
            queue.complete(next,note,null,null,null,failed) { delivered.add(it) }
        }, { error("prefix") })
        assertTrue(delivered.isEmpty())
        complete(first,"safe")
        complete(next,"late")
        assertEquals(listOf(first,next),delivered)
        assertEquals(listOf(1 to "safe"), inserts)
        assertTrue(next.failed)
        assertEquals(1,released.count { it === next })
        val cancelled = ticket(3)
        queue.discard(cancelled)
        r.dispatch(cancelled,false,5120,5120,16000,{ _,_ -> error("late failure") }, { error("late decode") })
    }
}
