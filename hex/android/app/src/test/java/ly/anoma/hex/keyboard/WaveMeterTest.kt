package ly.anoma.hex.keyboard

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Shallow LiveKit-style wave geometry and recording-state wiring, without a device renderer. */
class WaveMeterTest {
    private val density = 2.75f
    private val well = 34f * density
    private val width = 280f * density

    @Test fun silenceStaysAFlatQuietLineAndEnergyRaisesAShallowWave() {
        assertEquals(0f, WaveMeter.amplitudePx(0f, well, density), 0f)
        assertEquals(0f, WaveMeter.amplitudePx(WaveMeter.level(0.003f), well, density), 0f)
        val loud = WaveMeter.amplitudePx(1f, well, density)
        assertTrue(loud > 0f)
        assertTrue(loud <= WaveMeter.MAX_AMP_DP * density + 0.01f)
        assertTrue(loud < well / 2f)
        assertFalse(WaveMeter.energetic(0f))
        assertTrue(WaveMeter.energetic(WaveMeter.level(0.005f)))
        val mid = well / 2f
        assertEquals(mid, WaveMeter.waveY(width / 2f, width, mid, 0f, WaveMeter.frequency(0f), 0.4f), 0.001f)
        assertTrue(WaveMeter.peakOffset(width, well, density, 1f, 0.7f) > WaveMeter.silenceStroke(density))
        assertTrue(WaveMeter.peakOffset(width, well, density, 1f, 0.7f) <= loud + 0.05f)
    }

    @Test fun rmsMappingMatchesTheExistingMeterScale() {
        assertEquals(0f, WaveMeter.level(0f), 0f)
        assertEquals(0f, WaveMeter.level(-1f), 0f)
        assertEquals(1f, WaveMeter.level(1f), 0f)
        val mid = WaveMeter.level(0.04f)
        assertTrue(mid > 0f && mid < 1f)
        assertEquals((kotlin.math.sqrt(0.04f) * 3.2f).coerceIn(0f, 1f), mid, 0.0001f)
    }

    @Test fun bellEnvelopeKeepsTheWaveShallowAndFlatAtTheEnds() {
        assertEquals(1f, WaveMeter.bell(0f), 0.0001f)
        assertTrue(WaveMeter.bell(1f) < 0.01f)
        val mid = well / 2f
        val amplitude = WaveMeter.amplitudePx(1f, well, density)
        val frequency = WaveMeter.frequency(1f)
        val center = WaveMeter.waveY(width / 2f, width, mid, amplitude, frequency, 0.3f)
        val edge = WaveMeter.waveY(0f, width, mid, amplitude, frequency, 0.3f)
        assertTrue(kotlin.math.abs(center - mid) > kotlin.math.abs(edge - mid))
        assertEquals(mid, edge, amplitude * 0.02f + 0.05f)
        assertEquals(0f, WaveMeter.edgeAlpha(0f, width), 0.001f)
        assertEquals(1f, WaveMeter.edgeAlpha(width / 2f, width), 0.001f)
        assertEquals(0f, WaveMeter.edgeAlpha(width, width), 0.001f)
        for (w in listOf(280f, 520f, 148f, 72f).map { it * density }) {
            assertTrue(WaveMeter.peakOffset(w, well, density, 1f, 1.1f) < well / 2f)
        }
    }

    @Test fun phaseMovesOnlyWithEnergeticFlowAndTranscribingStaysQuiet() {
        val wave = Waveform()
        wave.push(0f, flow = true)
        assertEquals(0f, wave.phase, 0f)
        wave.push(0.25f, flow = false)
        assertTrue(WaveMeter.energetic(wave.level))
        assertEquals(0f, wave.phase, 0f)
        wave.push(0.25f, flow = true)
        assertTrue(wave.phase > 0f)
        val held = wave.phase
        wave.transcribing(true)
        wave.push(0.9f, flow = true)
        assertEquals(held, wave.shownPhase(), 0f)
        assertTrue(WaveMeter.alpha(wave.shownLevel(), transcribing = true) < WaveMeter.alpha(wave.shownLevel(), transcribing = false))
        wave.clear()
        assertEquals(0f, wave.shownLevel(), 0f)
        assertEquals(0f, wave.shownPhase(), 0f)
    }

    @Test fun stripAndVoiceBarKeepTheMeterCallSitesAndDropBars() {
        val scope = File("src/main/java/ly/anoma/hex/keyboard/DotScopeView.kt").readText()
        val strip = File("src/main/java/ly/anoma/hex/keyboard/StripView.kt").readText()
        val bar = File("src/main/java/ly/anoma/hex/keyboard/VoiceBarView.kt").readText()
        val capture = File("src/main/java/ly/anoma/hex/speech/MicCapture.kt").readText()
        assertTrue(scope.contains("WaveMeter.waveY"))
        assertTrue(scope.contains("fun push(rms: Float)"))
        assertTrue(scope.contains("fun clear()"))
        assertTrue(scope.contains("fun transcribing(on: Boolean)"))
        assertTrue(scope.contains("if (quiet) return"))
        assertTrue(scope.contains("drawPath"))
        assertTrue(scope.contains("ValueAnimator.areAnimatorsEnabled()"))
        assertFalse(scope.contains("drawCircle"))
        assertFalse(scope.contains("drawRoundRect"))
        assertFalse(scope.contains("TrayBars"))
        assertFalse(File("src/main/java/ly/anoma/hex/keyboard/TrayBars.kt").exists())
        assertTrue(strip.contains("DotScopeView(context)"))
        assertTrue(strip.contains("fun setLevel(value: Float) = scope.push(value)"))
        assertTrue(strip.contains("scope.transcribing(processing)"))
        assertTrue(strip.contains("scope.clear()"))
        assertTrue(bar.contains("DotScopeView(context)"))
        assertTrue(bar.contains("fun setLevel(value: Float) = scope.push(value)"))
        assertTrue(bar.contains("scope.transcribing(meter.quiet)"))
        assertTrue(bar.contains("scope.visibility = if (meter.visible) VISIBLE else GONE"))
        assertTrue(bar.contains("if (meter.clear) scope.clear()"))
        assertTrue(capture.contains("phase == SpeechPhase.Listening) meter(rms.toFloat())"))
        assertTrue(File("src/main/java/ly/anoma/hex/keyboard/VoiceDraft.kt").readText()
            .contains("live.text = previewTail(model.original)"))
        assertTrue(bar.contains("transcript.text = previewTail(partial)"))
        assertFalse(scope.contains("http"))
        assertFalse(scope.contains("ValueAnimator.of"))
        assertTrue(scope.contains("R.color.quiet"))
        assertTrue(scope.contains("private val ink = context.getColor(R.color.ink)"))
        assertTrue(File("src/main/java/ly/anoma/hex/keyboard/WaveMeter.kt").readText()
            .contains("Not a voice-activity detector"))
    }
}
