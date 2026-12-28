package ly.anoma.hex.keyboard

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Hex+ recording meter: a shallow LiveKit-style sine wave in the 34 dp well.
 * Amplitude follows the mapped RMS level. That level is energy, not speech detection. */
internal object WaveMeter {
    /** Match MicCapture’s strict RMS > .004 before display scaling. Not a voice-activity detector. */
    private const val RMS_GATE = 0.004f
    const val LINE_DP = 2f
    const val SILENCE_DP = 1.25f
    const val MAX_AMP_DP = 9.5f
    const val STEPS = 64
    private const val EDGE = 0.20f

    fun level(rms: Float) = if (rms > RMS_GATE) (sqrt(rms) * 3.2f).coerceAtMost(1f) else 0f

    fun energetic(level: Float) = level > 0f

    /** LiveKit Wave bell: rounded top, nearly flat at the ends. */
    fun bell(normalizedDistance: Float): Float {
        val d = normalizedDistance.coerceIn(0f, 1f)
        return cos(d * (PI.toFloat() / 4f)).pow(16)
    }

    /** LiveKit speaking map, kept shallow for the keyboard well. */
    fun frequency(level: Float) = 20f + 60f * level.coerceIn(0f, 1f)

    fun amplitudePx(level: Float, height: Float, density: Float): Float {
        if (!energetic(level)) return 0f
        val cap = min(height * 0.38f, MAX_AMP_DP * density)
        return (SILENCE_DP * density + level.coerceIn(0f, 1f) * (cap - SILENCE_DP * density))
            .coerceIn(0f, cap)
    }

    fun lineWidth(density: Float) = LINE_DP * density

    fun silenceStroke(density: Float) = SILENCE_DP * density

    /** Horizontal mask like LiveKit's 20% edge fade. */
    fun edgeAlpha(x: Float, width: Float): Float {
        if (width <= 0f) return 0f
        val t = (x / width).coerceIn(0f, 1f)
        return when {
            t < EDGE -> t / EDGE
            t > 1f - EDGE -> (1f - t) / EDGE
            else -> 1f
        }.coerceIn(0f, 1f)
    }

    fun waveY(x: Float, width: Float, mid: Float, amplitude: Float, frequency: Float, phase: Float): Float {
        if (width <= 0f) return mid
        val relative = x / width - 0.5f
        val envelope = bell(abs(relative) / 0.5f)
        return mid + sin(relative * frequency + phase) * amplitude * envelope
    }

    fun peakOffset(width: Float, height: Float, density: Float, level: Float, phase: Float): Float {
        val mid = height / 2f
        val amplitude = amplitudePx(level, height, density)
        val frequency = frequency(level)
        var peak = 0f
        for (i in 0..STEPS) {
            val x = width * i / STEPS
            peak = maxOf(peak, abs(waveY(x, width, mid, amplitude, frequency, phase) - mid))
        }
        return peak
    }

    fun alpha(level: Float, transcribing: Boolean): Int = when {
        transcribing -> 204
        !energetic(level) -> 216
        else -> ((0.86f + 0.14f * level.coerceIn(0f, 1f)) * 255f).toInt()
    }

    fun phaseStep(level: Float) = 0.55f + 0.45f * level.coerceIn(0f, 1f)
}

/** Current RMS wave. Transcribing freezes the last shape. Phase moves only with new energetic samples. */
internal class Waveform {
    var level = 0f
        private set
    var phase = 0f
        private set
    var quiet = false
        private set
    private var frozenLevel = 0f
    private var frozenPhase = 0f

    fun clear() {
        quiet = false
        level = 0f
        phase = 0f
        frozenLevel = 0f
        frozenPhase = 0f
    }

    fun push(rms: Float, flow: Boolean) {
        if (quiet) return
        level = WaveMeter.level(rms)
        if (flow && WaveMeter.energetic(level)) phase += WaveMeter.phaseStep(level)
    }

    fun transcribing(on: Boolean) {
        if (on && !quiet) {
            frozenLevel = level
            frozenPhase = phase
        }
        quiet = on
    }

    fun shownLevel() = if (quiet) frozenLevel else level
    fun shownPhase() = if (quiet) frozenPhase else phase
}
