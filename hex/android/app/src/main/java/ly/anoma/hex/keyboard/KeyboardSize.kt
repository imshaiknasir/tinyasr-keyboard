package ly.anoma.hex.keyboard

import android.content.res.Resources


internal enum class KeyboardHeight(val key: String, val share: Float) {
    ExtraShort("extra_short", 0.75f),
    Short("short", 0.83f),
    MidShort("mid_short", 0.92f),
    Normal("normal", 1f),
    MidTall("mid_tall", 1.08f),
    Tall("tall", 1.17f),
    ExtraTall("extra_tall", 1.25f);

    /** [rows] at this height: the step scaled, the gap under the keys kept. */
    fun of(rows: RowSize): RowSize = scaled(rows, share)

    /** This step on Labs › Keyboard › Custom height's slider. */
    val percent: Int get() = Math.round(share * 100)

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: Normal

        /** [rows] with their step at [share] of the screen's, the gap under the keys kept. */
        fun scaled(rows: RowSize, share: Float): RowSize {
            val pitch = rows.pitch * share
            return RowSize(pitch, pitch - rows.gap)
        }
    }
}


internal object CustomHeight {
    const val MIN = 75
    const val MAX = 125
    const val STEP = 1

    /** [percent] on the slider: kept inside its range. */
    fun clamp(percent: Int) = percent.coerceIn(MIN, MAX)
}


internal enum class HoldDelay(val key: String, val millis: kotlin.Long) {
    VeryShort("very_short", 150),
    Short("short", 200),
    Default("default", KeyboardMetrics.HOLD_MS),
    Long("long", 500),
    Custom("custom", KeyboardMetrics.HOLD_MS);

    /** The keys' hold: this step's [millis], or the [custom] slider's value at Custom. */
    fun keys(custom: Int): kotlin.Long = if (this == Custom) clampCustom(custom).toLong() else millis

    /** The space bar's hold: Android's [system] touch-and-hold delay at Default, else scaled by the keys' share of
     * [KeyboardMetrics.HOLD_MS] (Android's default 400 ms becomes 200 ms at Very short, 266 ms at Short, 666 ms
     * at Long and 133 ms at Custom's 100 ms), so the space bar still waits longer than a letter. */
    fun space(system: kotlin.Long, custom: Int = KeyboardMetrics.HOLD_MS.toInt()): kotlin.Long =
        if (this == Default) system else system * keys(custom) / KeyboardMetrics.HOLD_MS

    companion object {
        const val CUSTOM_MIN = 100
        const val CUSTOM_MAX = 700
        const val CUSTOM_STEP = 10

        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: Default

        /** [ms] on Custom's slider: rounded to its step and kept inside its range. */
        fun clampCustom(ms: Int) =
            (Math.round((ms - CUSTOM_MIN) / CUSTOM_STEP.toFloat()) * CUSTOM_STEP + CUSTOM_MIN).coerceIn(CUSTOM_MIN, CUSTOM_MAX)
    }
}

/** The rows one keyboard view was built with: this screen's ([KeyRows]) with their step at [share] of it (Settings ›
 * Keyboard › Height's step, or Labs › Keyboard › Custom height's percent). */
internal class KeySize private constructor(val share: Float, val rows: RowSize) {
    companion object {
        fun of(resources: Resources, share: Float) = KeySize(share, KeyboardHeight.scaled(KeyRows.of(resources), share))
    }
}
