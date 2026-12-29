package ly.anoma.hex.keyboard

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import java.util.concurrent.atomic.AtomicInteger

/** Hex's taps, Android's own keyboard pair (HapticFeedbackVibrationProvider: a key press is EFFECT_CLICK, a
 * release EFFECT_TICK). Each plays the phone's predefined effect where its vibrator says it has one, or a
 * short pulse at the phone's default strength where it doesn't. */
internal enum class Tap(private val predefined: Int, private val millis: Long, val typing: Boolean) {
    /** A key going down, or an emoji picked: a click. */
    Press(VibrationEffect.EFFECT_CLICK, 20, typing = true),

    Release(VibrationEffect.EFFECT_TICK, 12, typing = true),
    /** Dictation starting: a click. */
    Start(VibrationEffect.EFFECT_CLICK, 20, typing = false),
    /** Dictation ending (done, cancelled or failed): a tick. */
    End(VibrationEffect.EFFECT_TICK, 12, typing = false),
    /** Labs › Keyboard › Delete words when held: each word a held Delete removes, so the words can be counted by feel. */
    Word(VibrationEffect.EFFECT_HEAVY_CLICK, 30, typing = false);

    // Effects are immutable. Retain at most one per tap, with no strong reference
    // to a device or IME context. Rebuild when the motor or the slider changes.
    private var motor = java.lang.ref.WeakReference<Vibrator>(null)
    private var lastStrength: Int? = null
    private var cached: VibrationEffect? = null

    @Synchronized fun effect(vibrator: Vibrator, strength: Int? = null): VibrationEffect {
        if (motor.get() === vibrator && strength == lastStrength) cached?.let { return it }
        val effect = createEffect(vibrator, strength)
        motor = java.lang.ref.WeakReference(vibrator)
        lastStrength = strength
        cached = effect
        return effect
    }

    private fun createEffect(vibrator: Vibrator, strength: Int?): VibrationEffect {
        // Preserve the strength slider on primitive-capable motors. A release is
        // deliberately softer than a press even at maximum slider strength.
        if (strength != null && typing) {
            val primitive = if (this == Press) VibrationEffect.Composition.PRIMITIVE_CLICK
                else VibrationEffect.Composition.PRIMITIVE_TICK
            if (vibrator.areAllPrimitivesSupported(primitive)) {
                return VibrationEffect.startComposition()
                    .addPrimitive(primitive, KeyVibration.scale(this, strength)).compose()
            }
        }
        val amplitude = KeyVibration.amplitude(this, strength, strength != null && vibrator.hasAmplitudeControl())
        if (amplitude != null) return VibrationEffect.createOneShot(millis, amplitude)
        return when (val play = plays(vibrator)) {
            is TapPlay.Predefined -> VibrationEffect.createPredefined(play.effect)
            is TapPlay.Pulse -> VibrationEffect.createOneShot(play.millis, play.amplitude)
        }
    }

    fun plays(vibrator: Vibrator) = plays(vibrator.areAllEffectsSupported(predefined) == Vibrator.VIBRATION_EFFECT_SUPPORT_YES)

    /** What this tap plays on a vibrator that does or doesn't offer its predefined effect; also what Labs › Diagnostics
     * names. */
    fun plays(offered: Boolean): TapPlay =
        if (offered) TapPlay.Predefined(predefined) else TapPlay.Pulse(millis, VibrationEffect.DEFAULT_AMPLITUDE, predefined)
}

internal sealed interface TapPlay {
    /** Android's predefined [effect] (VibrationEffect.EFFECT_*). */
    data class Predefined(val effect: Int) : TapPlay
    /** A one-shot pulse of [millis] at [amplitude] (1–255, or DEFAULT_AMPLITUDE), because the vibrator doesn't offer [missing]. */
    data class Pulse(val millis: Long, val amplitude: Int, val missing: Int) : TapPlay
}

/** Hex asks for a tap whenever its own Haptics switch is on. It doesn't read Android's Keyboard vibration
 * value: a Galaxy S23 (One UI 9) stores 0 there with touch vibration on, which silenced Hex. The phone's touch
 * feedback setting, strength and Do Not Disturb still apply, through the taps' touch usage. */
internal fun vibrates(haptics: Boolean) = haptics

/** Plays [tap] on the vibrator itself rather than through View.performHapticFeedback, whose keyboard
 * effects each phone maker may tie to its own keyboard's settings (One UI does), so the Haptics switch is
 * felt on every phone; only this path plays, so a press is never felt twice. The taps are touch feedback
 * (USAGE_TOUCH; before Android 13, sonification audio attributes, which Android maps to it), so the
 * system's touch vibration setting and Do Not Disturb apply to them as to Android's own. */
internal fun tap(context: Context, haptics: Boolean, tap: Tap, strength: Int? = null) {
    if (!vibrates(haptics)) { TapCounts.stopped.incrementAndGet(); return }
    try {
        val vibrator = context.getSystemService(VibratorManager::class.java)?.defaultVibrator ?: return
        if (!vibrator.hasVibrator()) return
        val effect = tap.effect(vibrator, strength)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        else @Suppress("DEPRECATION") vibrator.vibrate(effect, AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        TapCounts.asked.incrementAndGet()
    } catch (_: RuntimeException) {
        // A device rejecting vibration must never interrupt a key event.
        TapCounts.stopped.incrementAndGet()
    }
}

/** Labs › Keyboard › Keypress vibration strength (#3319): the slider's percent as a vibration amplitude. */
internal object KeyVibration {
    const val MIN = 5
    const val MAX = 100
    const val STEP = 5
    const val DEFAULT = 50

    fun scale(tap: Tap, percent: Int) = clamp(percent) / 100f * if (tap == Tap.Release) 0.65f else 1f

    fun clamp(percent: Int) = percent.coerceIn(MIN, MAX)

    /** The amplitude (1–255) [tap] plays at for [percent], or null where it keeps its usual tap: the lab off
     * ([percent] null), a tap that isn't typing, or a vibrator without [hasAmplitudeControl]. */
    fun amplitude(tap: Tap, percent: Int?, hasAmplitudeControl: Boolean): Int? {
        if (percent == null || !tap.typing || !hasAmplitudeControl) return null
        return (clamp(percent) * 255 + MAX / 2) / MAX
    }
}

/** A held key lifting just after a second finger lands must not mask the new press.
 * Shared only by the keycaps in one plane. Toolbar and speech cues are independent. */
internal class ReleaseTicks {
    private var latest = 0L
    fun pressed(time: Long) { latest = time }
    fun allow(down: Long, up: Long) = up - maxOf(down, latest) >= KeyboardMetrics.RELEASE_TICK_MS
}

/** Requests sent, and requests suppressed by settings or rejected by the device. */
internal object TapCounts {
    val asked = AtomicInteger()
    val stopped = AtomicInteger()
}
