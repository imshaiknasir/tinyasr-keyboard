package ly.anoma.hex.keyboard

import android.view.KeyEvent
import java.io.File
import ly.anoma.hex.R
import ly.anoma.hex.speech.SpeechPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Voice-bar meter states, display-only partials, collapsed chrome, and reduced-motion freeze. */
class VoiceBarMeterTest {
    private val density = 2.75f
    private val well = 34f * density

    @Test fun voiceOnlyRestartShowsCaptureWithoutRetryingOrShowingAnIdleError() {
        for (phase in listOf(SpeechPhase.Opening, SpeechPhase.Listening)) {
            val shown = mutableListOf<SpeechPhase>()
            repeat(2) {
                VoiceOnly.onShow(phase, restarting = true, left = false, collapsed = false, pendingNote = null,
                    start = { error("capture already active") }) { state, _ -> shown.add(state) }
            }
            assertEquals(listOf(phase, phase), shown)
            assertEquals(R.string.keyboard_finish_dictation, voiceBarDoneName(shown.last()))
        }
    }

    @Test fun queuedTranscriptionCannotAutoStartEvenWithTheMicrophoneFree() {
        for (restart in listOf(true, false)) for (left in listOf(true, false)) {
            val shown = mutableListOf<SpeechPhase>()
            VoiceOnly.onShow(SpeechPhase.Transcribing, restart, left, collapsed = false, pendingNote = null,
                start = { error("second recording") }) { state, _ -> shown.add(state) }
            assertEquals(listOf(SpeechPhase.Transcribing), shown)
            assertTrue(voiceBarMeter(shown.single()).quiet)
            assertEquals(R.string.keyboard_transcribing, voiceBarDoneName(shown.single()))
        }
    }

    @Test fun idleVoiceOnlyPreservesStartAndPostLeaveRules() {
        var starts = 0
        val shown = mutableListOf<SpeechPhase>()
        fun show(restart: Boolean, left: Boolean) =
            VoiceOnly.onShow(SpeechPhase.Idle, restart, left, false, null, { starts++ }) { state, _ -> shown.add(state) }
        show(restart = true, left = true)
        assertEquals(0, starts)
        assertEquals(listOf(SpeechPhase.Idle), shown)
        show(restart = false, left = false)
        show(restart = false, left = true)
        show(restart = true, left = false)
        assertEquals(3, starts)
    }

    @Test fun pendingFailureKeepsItsNoteAndNeverCallsStartWhichWouldCancelLeave() {
        val shown = mutableListOf<String?>()
        for (restart in listOf(true, true, false)) {
            VoiceOnly.onShow(SpeechPhase.Idle, restart, left = false, collapsed = false, pendingNote = "failed",
                start = { error("automatic retry would cancel pending leave") }) { phase, note ->
                assertEquals(SpeechPhase.Idle, phase)
                shown.add(note)
            }
        }
        assertEquals(listOf("failed", "failed", "failed"), shown)
    }

    @Test fun collapsedBarAlwaysReflectsCaptureAndNeverAutoStarts() {
        for (phase in SpeechPhase.entries) for (restart in listOf(false, true)) {
            val shown = mutableListOf<SpeechPhase>()
            VoiceOnly.onShow(phase, restart, left = false, collapsed = true, pendingNote = null,
                start = { error("collapsed bar needs a tap") }) { state, _ -> shown.add(state) }
            assertEquals(listOf(phase), shown)
        }
    }

    private class LeaveHarness {
        var phase = SpeechPhase.Idle
        var switches = 0
        val removed = mutableListOf<Runnable>()
        val state = VoiceLeave({ removed.add(it) }, { phase }, ::leave)
        private fun leave() {
            state.markLeft()
            switches++
        }
    }

    @Test fun hardwareRetryCancelsDeadlineAndResetsPriorPickerRequest() {
        assertEquals(HardwareKeyboard.Action.Dictate,
            HardwareKeyboard.action(KeyEvent.KEYCODE_SPACE, KeyEvent.META_CTRL_ON, 0))
        val h = LeaveHarness()
        val old = h.state.failed("failed")
        h.state.reset()
        assertEquals(listOf(old), h.removed)
        assertNull(h.state.pending)
        h.phase = SpeechPhase.Opening
        old.run()
        h.phase = SpeechPhase.Idle
        old.run()
        assertEquals(0, h.switches)
        h.state.failed("failed").run()
        assertTrue(h.state.left)
        h.state.reset()
        assertFalse(h.state.left)
    }

    @Test fun staleDeadlineCannotLeaveDuringCaptureOrAfterReturningToIdle() {
        for (phase in listOf(SpeechPhase.Opening, SpeechPhase.Listening, SpeechPhase.Transcribing)) {
            val h = LeaveHarness()
            val stale = h.state.failed("failed")
            h.phase = phase
            stale.run()
            assertNull(h.state.pending)
            h.phase = SpeechPhase.Idle
            stale.run()
            assertEquals(0, h.switches)
        }
    }

    @Test fun touchRetryAndIdenticalFailureKeepOnlyTheNewDeadline() {
        val h = LeaveHarness()
        val old = h.state.failed("failed")
        h.state.reset()
        val fresh = h.state.failed("failed")
        old.run()
        assertEquals(0, h.switches)
        assertTrue(h.state.pending === fresh)
        fresh.run()
        fresh.run()
        assertEquals(1, h.switches)
        assertTrue(h.state.left)
        assertNull(h.state.pending)
    }

    @Test fun ordinaryFailureSurvivesRestartAndLeavesOnce() {
        val h = LeaveHarness()
        val deadline = h.state.failed("failed")
        VoiceOnly.onShow(h.phase, true, h.state.left, false, h.state.pending?.note,
            { error("unexpected restart") }) { _, note -> assertEquals("failed", note) }
        assertTrue(h.removed.isEmpty())
        deadline.run()
        deadline.run()
        assertEquals(1, h.switches)
    }

    @Test fun shortcutAndTouchUseTheSameLeaveResetWithTheShortcutBehindItsGuards() {
        val ime = File("src/main/java/ly/anoma/hex/keyboard/HexKeyboard.kt").readText()
        val shortcut = ime.substringAfter("internal fun beginSpeech()").substringBefore("internal fun toggleSpeech()")
        val reset = shortcut.indexOf("if (bar?.collapsed == false) voiceLeave.reset()")
        assertTrue(shortcut.indexOf("return false") in 0 until reset)
        assertTrue(reset < shortcut.indexOf("capture.start("))
        val touch = ime.substringAfter("private fun beginVoice()").substringBefore("private fun tapVoice()")
        assertTrue(touch.indexOf("voiceLeave.reset()") in 0 until touch.indexOf("capture.start("))
        assertTrue(ime.contains("SpeechPhase.Idle, SpeechPhase.Transcribing -> beginSpeech() && feedback.hardwareShortcutHold"))
    }

    @Test fun idleHidesAndClearsTheMeter() {
        val meter = voiceBarMeter(SpeechPhase.Idle)
        assertFalse(meter.visible)
        assertFalse(meter.quiet)
        assertTrue(meter.clear)
        assertNull(voiceBarMeterName(SpeechPhase.Idle, "Recording"))
    }

    @Test fun openingAndListeningKeepALiveMeter() {
        for (phase in listOf(SpeechPhase.Opening, SpeechPhase.Listening)) {
            val meter = voiceBarMeter(phase)
            assertTrue(meter.visible)
            assertFalse(meter.quiet)
            assertFalse(meter.clear)
            assertEquals("Recording", voiceBarMeterName(phase, "Recording"))
            assertEquals(R.string.keyboard_finish_dictation, voiceBarDoneName(phase))
        }
    }

    @Test fun transcribingKeepsTheFrozenQuietMeter() {
        val meter = voiceBarMeter(SpeechPhase.Transcribing)
        assertTrue(meter.visible)
        assertTrue(meter.quiet)
        assertFalse(meter.clear)
        assertEquals("Transcribing", voiceBarMeterName(SpeechPhase.Transcribing, "Transcribing"))
        assertEquals(R.string.keyboard_transcribing, voiceBarDoneName(SpeechPhase.Transcribing))
    }

    @Test fun transcribingFreezeIgnoresLaterLevelsAndKeepsTheLastShape() {
        val scope = Waveform()
        repeat(8) { scope.push(0.25f, flow = true) }
        val lastLevel = scope.shownLevel()
        val lastPhase = scope.shownPhase()
        assertTrue(lastLevel > 0f)
        scope.transcribing(true)
        scope.push(0.9f, flow = true)
        assertTrue(scope.quiet)
        assertEquals(lastLevel, scope.shownLevel(), 0f)
        assertEquals(lastPhase, scope.shownPhase(), 0f)
        assertTrue(WaveMeter.alpha(lastLevel, transcribing = true) < WaveMeter.alpha(lastLevel, transcribing = false))
        val frozen = WaveMeter.amplitudePx(scope.shownLevel(), well, density)
        assertTrue(frozen > 0f)
        assertTrue(frozen <= WaveMeter.MAX_AMP_DP * density + 0.01f)
    }

    @Test fun idleClearDropsTheFrozenShape() {
        val scope = Waveform()
        scope.push(0.3f, flow = true)
        scope.transcribing(true)
        scope.clear()
        assertFalse(scope.quiet)
        assertEquals(0f, scope.shownLevel(), 0f)
        val again = voiceBarMeter(SpeechPhase.Listening)
        assertTrue(again.visible)
        assertFalse(again.quiet)
    }

    @Test fun reducedMotionStillUpdatesListeningAmplitudeAndDoesNotAdvancePhase() {
        val silent = WaveMeter.amplitudePx(0f, well, density)
        val speechLevel = WaveMeter.level(0.2f)
        val speech = WaveMeter.amplitudePx(speechLevel, well, density)
        assertTrue(speech > silent)
        val scope = Waveform()
        scope.push(0.2f, flow = false)
        assertEquals(speech, WaveMeter.amplitudePx(scope.shownLevel(), well, density), 0.01f)
        assertEquals(0f, scope.shownPhase(), 0f)
        scope.transcribing(true)
        assertEquals(speech, WaveMeter.amplitudePx(scope.shownLevel(), well, density), 0.01f)
        val bar = File("src/main/java/ly/anoma/hex/keyboard/VoiceBarView.kt").readText()
        val view = File("src/main/java/ly/anoma/hex/keyboard/DotScopeView.kt").readText()
        assertFalse(bar.contains("ValueAnimator"))
        assertFalse(view.contains("ValueAnimator.of"))
        assertTrue(view.contains("flow = ValueAnimator.areAnimatorsEnabled()"))
        assertTrue(File("src/main/java/ly/anoma/hex/keyboard/StripView.kt").readText()
            .contains("if (idle || !ValueAnimator.areAnimatorsEnabled()) return"))
    }

    @Test fun partialsStayDisplayOnlyAboveALiveMeter() {
        assertTrue(voiceBarShowsPartial("hello there"))
        assertFalse(voiceBarShowsPartial(""))
        val capture = File("src/main/java/ly/anoma/hex/speech/MicCapture.kt").readText()
        val ime = File("src/main/java/ly/anoma/hex/keyboard/HexKeyboard.kt").readText()
        val bar = File("src/main/java/ly/anoma/hex/keyboard/VoiceBarView.kt").readText()
        assertTrue(capture.contains("phase == SpeechPhase.Listening) preview(partial)"))
        assertTrue(ime.contains("preview = { view?.preview(it); bar?.preview(it) }"))
        assertTrue(ime.contains("insert = ::commitSpeech"))
        assertFalse(bar.contains("commitText"))
        assertFalse(bar.contains("insertDictation"))
        assertTrue(bar.contains("transcript.text = previewTail(partial)"))
        assertTrue(bar.contains("addView(transcript"))
        assertFalse(bar.contains("scope.visibility = GONE"))
        assertFalse(bar.contains("statusText.text = partial"))
        assertTrue(voiceBarMeter(SpeechPhase.Listening).visible)
        assertTrue(voiceBarMeter(SpeechPhase.Transcribing).visible)
        assertTrue(File("src/main/java/ly/anoma/hex/keyboard/VoiceDraft.kt").readText()
            .contains("live.text = previewTail(model.original)"))
        assertTrue(File("src/main/java/ly/anoma/hex/keyboard/VoiceDraft.kt").readText()
            .contains("maxLines = 2"))
        assertTrue(bar.contains("setLines(2)"))
    }

    @Test fun cancelFinishCollapsedMicAndMeterNamesStayOnTheVoiceBar() {
        val bar = File("src/main/java/ly/anoma/hex/keyboard/VoiceBarView.kt").readText()
        assertTrue(bar.contains("setOnClickListener { cancel() }"))
        assertTrue(bar.contains("setOnClickListener { tap() }"))
        assertTrue(bar.contains("voiceBarDoneName(phase)"))
        assertTrue(bar.contains("voiceBarCancelName(collapsed)"))
        assertTrue(bar.contains("voiceBarIdleMic(collapsed, phase)"))
        assertTrue(bar.contains("R.drawable.ic_mic"))
        assertTrue(bar.contains("scope.contentDescription = voiceBarMeterName(phase, state)"))
        assertTrue(bar.contains("scope.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE"))
        assertTrue(bar.contains("scope.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES"))
        assertTrue(bar.contains("spinner.visibility = if (phase == SpeechPhase.Transcribing) VISIBLE else GONE"))
        assertEquals(R.string.voice_only_back, voiceBarCancelName(false))
        assertEquals(R.string.voice_bar_show_keyboard, voiceBarCancelName(true))
        assertTrue(voiceBarIdleMic(true, SpeechPhase.Idle))
        assertFalse(voiceBarIdleMic(false, SpeechPhase.Idle))
        assertFalse(voiceBarIdleMic(true, SpeechPhase.Listening))
        assertEquals(R.string.keyboard_hex, voiceBarDoneName(SpeechPhase.Idle))
        val strip = File("src/main/java/ly/anoma/hex/keyboard/StripView.kt").readText()
        assertTrue(strip.contains("R.drawable.ic_mic"))
        assertTrue(strip.contains("R.string.keyboard_recording"))
        assertTrue(strip.contains("R.string.keyboard_transcribing"))
        assertTrue(strip.contains("scope.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE"))
        val ime = File("src/main/java/ly/anoma/hex/keyboard/HexKeyboard.kt").readText()
        assertTrue(ime.contains("feedback.theme.context(this, R.style.HexIme)"))
        assertTrue(ime.contains("KeyboardView(colors, this, compact)"))
        assertTrue(ime.contains("VoiceBarView(colors, ::tapVoice, ::cancelVoiceOnly, collapsed = kind)"))
        assertTrue(ime.contains("if (bar?.collapsed == true) { expandKeys(); return }"))
        assertTrue(ime.contains("insert = ::commitSpeech"))
        assertTrue(ime.contains("bar?.setLevel(level); view?.setLevel(level)"))
        assertTrue(ime.contains("engine.insertDictation"))
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertFalse(manifest.contains("QuickDictationTile"))
        val scope = File("src/main/java/ly/anoma/hex/keyboard/DotScopeView.kt").readText()
        assertFalse(scope.contains("drawRect"))
        assertTrue(scope.contains("private val ink = context.getColor(R.color.ink)"))
        assertTrue(scope.contains("R.color.quiet"))
        assertFalse(File("src/main/java/ly/anoma/hex/keyboard/VoiceBarViewSequence.kt").exists())
        assertFalse(bar.contains("VoiceBarViewSequence"))
        assertFalse(File("src/main/java/ly/anoma/hex/keyboard/VoiceBarView.kt").readText()
            .contains("runVoiceBarViewSequence"))
    }
}
