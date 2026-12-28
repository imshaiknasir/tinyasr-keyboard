package ly.anoma.hex.keyboard

import java.io.File
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Synthetic meter-signal checks. RMS is a level, not Silero speech detection. */
class MeterSignalTest {
    private fun rms(pcm: ShortArray): Float {
        var energy = 0.0
        for (sample in pcm) energy += sample.toDouble() * sample
        return (sqrt(energy / pcm.size) / 32768.0).toFloat()
    }

    private fun silence(n: Int = 640) = ShortArray(n)

    private fun tone(amplitude: Int, n: Int = 640) = ShortArray(n) { index ->
        if (index % 2 == 0) amplitude.toShort() else (-amplitude).toShort()
    }

    @Test fun silenceKeepsAFlatLineAndDoesNotInventMotion() {
        val meter = Waveform()
        repeat(8) { meter.push(rms(silence()), flow = true) }
        assertEquals(0f, meter.shownLevel(), 0f)
        assertEquals(0f, meter.shownPhase(), 0f)
        assertEquals(0f, WaveMeter.amplitudePx(meter.shownLevel(), 34f * 2.75f, 2.75f), 0f)
        val firstPhase = meter.shownPhase()
        meter.push(rms(silence()), flow = true)
        assertEquals(firstPhase, meter.shownPhase(), 0f)
        assertEquals(0f, meter.shownLevel(), 0f)
    }

    @Test fun gateUsesRawRmsBeforeScalingAndHoldsPhaseWhenEnergyDrops() {
        val meter = Waveform()
        val gate = 0.004f
        val above = Math.nextUp(gate)
        meter.push(above, flow = true)
        assertEquals(sqrt(above) * 3.2f, meter.shownLevel(), 0f)
        val phase = meter.shownPhase()
        assertTrue(phase > 0f)
        for (value in listOf(gate, Math.nextDown(gate), rms(tone(131)), 0.001f)) {
            meter.push(value, flow = true)
            assertEquals(0f, meter.shownLevel(), 0f)
            assertEquals(0f, WaveMeter.amplitudePx(meter.shownLevel(), 34f, 1f), 0f)
            assertEquals(phase, meter.shownPhase(), 0f)
        }
        meter.push(rms(tone(132)), flow = false)
        assertTrue(WaveMeter.amplitudePx(meter.shownLevel(), 34f, 1f) > 0f)
        assertEquals(phase, meter.shownPhase(), 0f)
    }

    @Test fun equalEnergyNoiseAndToneDriveTheSameWaveOnEitherSideOfTheGate() {
        // Scrambling the signs preserves exact block energy. The meter cannot identify speech.
        for (amplitude in listOf(131, 132, 2400)) {
            val periodic = tone(amplitude)
            val noise = periodic.copyOf().apply { shuffle(kotlin.random.Random(42)) }
            assertFalse(periodic.contentEquals(noise))
            assertEquals(rms(periodic), rms(noise), 0f)
            val a = Waveform().apply { push(rms(periodic), flow = true) }
            val b = Waveform().apply { push(rms(noise), flow = true) }
            assertEquals(amplitude > 131, WaveMeter.energetic(b.shownLevel()))
            assertEquals(a.shownLevel(), b.shownLevel(), 0f)
            assertEquals(a.shownPhase(), b.shownPhase(), 0f)
        }
    }

    @Test fun onsetAndOffsetMoveOnlyWhenNewSamplesArrive() {
        val meter = Waveform()
        repeat(8) { meter.push(rms(silence()), flow = true) }
        meter.push(rms(tone(6000)), flow = true)
        assertTrue(WaveMeter.energetic(meter.shownLevel()))
        assertTrue(meter.shownPhase() > 0f)
        val onset = meter.shownPhase()
        meter.push(rms(tone(6000)), flow = true)
        assertTrue(meter.shownPhase() > onset)
        meter.push(rms(silence()), flow = true)
        assertEquals(0f, meter.shownLevel(), 0f)
        val held = meter.shownPhase()
        meter.push(rms(silence()), flow = true)
        assertEquals(held, meter.shownPhase(), 0f)
    }

    @Test fun transcribingFreezeKeepsStaleHistoryUntilIdleClear() {
        val meter = Waveform()
        repeat(6) { meter.push(rms(tone(5000)), flow = true) }
        val lastLevel = meter.shownLevel()
        val lastPhase = meter.shownPhase()
        meter.transcribing(true)
        meter.push(rms(silence()), flow = true)
        meter.push(rms(tone(8000)), flow = true)
        assertEquals(lastLevel, meter.shownLevel(), 0f)
        assertEquals(lastPhase, meter.shownPhase(), 0f)
        meter.clear()
        assertFalse(meter.quiet)
        assertEquals(0f, meter.shownLevel(), 0f)
        assertEquals(0f, meter.shownPhase(), 0f)
    }

    @Test fun meterPathStaysRmsOnlyAndDoesNotStoreOrSendAudio() {
        val capture = File("src/main/java/ly/anoma/hex/speech/MicCapture.kt").readText()
        val tiny = File("src/main/java/ly/anoma/hex/speech/TinyAsr.kt").readText()
        val jni = File("src/main/cpp/hextiny.c").readText()
        val header = File("../local-tinyasr/include/tinyasr.h").readText()
        val scope = File("src/main/java/ly/anoma/hex/keyboard/DotScopeView.kt").readText()
        assertTrue(capture.contains("meter(rms.toFloat())"))
        assertTrue(capture.contains("audio.fill(0)"))
        assertFalse(capture.contains("tinylid_speech"))
        assertFalse(capture.contains("silero"))
        assertFalse(tiny.contains("vad"))
        assertFalse(jni.contains("tinylid_speech"))
        assertFalse(header.contains("tinyasr_session_vad"))
        assertFalse(header.contains("vad_prob"))
        assertTrue(header.contains("silero_vad.onnx"))
        assertFalse(scope.contains("http"))
        assertTrue(File("src/main/java/ly/anoma/hex/keyboard/WaveMeter.kt").readText()
            .contains("Not a voice-activity detector"))
        assertTrue(File("src/main/AndroidManifest.xml").readText().contains("tools:node=\"remove\""))
        for (source in listOf(capture, tiny, jni, scope)) {
            assertFalse(source.contains("GitHubUpdates"))
            assertFalse(source.contains("openConnection("))
            assertFalse(source.contains("java.net."))
        }
        assertFalse(File("src/main/java/ly/anoma/hex/keyboard/VoiceBarViewSequence.kt").exists())
        assertFalse(File("src/main/java").walkTopDown().any { it.name.contains("Sequence") && it.extension == "kt" })
    }
}
