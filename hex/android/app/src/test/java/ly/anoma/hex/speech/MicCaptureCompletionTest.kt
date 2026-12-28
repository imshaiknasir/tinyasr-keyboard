package ly.anoma.hex.speech

import java.io.File
import ly.anoma.hex.keyboard.DictationField
import ly.anoma.hex.keyboard.VoiceOnly
import ly.anoma.hex.speech.MicCapture.Ticket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Run the main-thread ticket transitions with synthetic results, without a recorder or decoder. */
class MicCaptureCompletionTest {
    private val options = SpeechOptions(Style.Verbatim, DictationLanguage.English, false, false)
    private val inserts = mutableListOf<Pair<Int, String>>()
    private val delivered = mutableListOf<Ticket>()
    private val released = mutableListOf<Ticket>()
    private val queue = MicCapture.TicketQueue(
        insert = { text, _, _, field -> inserts.add(field to text) },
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

        private fun insert(text: String, heard: String, written: SpeechOptions, field: Int) {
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
            val results = MicCapture.TicketQueue(insert = { text, _, _, field ->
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
}
