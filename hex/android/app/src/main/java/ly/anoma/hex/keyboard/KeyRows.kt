package ly.anoma.hex.keyboard

import android.content.res.Configuration
import android.content.res.Resources

/** One row's height in dp: [pitch] from its top to the next row's top, and its keycaps' [key] height. */
internal data class RowSize(val pitch: Float, val key: Float) {
    val gap get() = pitch - key
}

/** The rows while the number row shows: its [digits] row, and the [letters] rows under it. */
internal data class NumberRows(val letters: RowSize, val digits: RowSize)


internal object KeyRows {
    fun of(smallestWidthDp: Float, landscape: Boolean): RowSize = when {
        landscape -> RowSize(KeyboardMetrics.ROW_LANDSCAPE, KeyboardMetrics.KEY_HEIGHT_LANDSCAPE)
        smallestWidthDp >= 400f -> RowSize(KeyboardMetrics.ROW, KeyboardMetrics.KEY_HEIGHT)
        smallestWidthDp >= 360f -> RowSize(50.3f, 40.3f)
        else -> RowSize(48f, 37.7f)
    }


    fun withNumberRow(letters: RowSize, landscape: Boolean): NumberRows {
        val pitch = letters.pitch * NUMBER_ROW_LETTERS
        val gap = maxOf(pitch - letters.key, MIN_GAP)
        val digits = letters.pitch * if (landscape) NUMBER_ROW_LANDSCAPE else NUMBER_ROW
        return NumberRows(RowSize(pitch, pitch - gap), RowSize(digits, digits - gap))
    }
    const val NUMBER_ROW_LETTERS = 0.956f
    const val NUMBER_ROW = 0.892f
    const val NUMBER_ROW_LANDSCAPE = 0.814f
    private const val MIN_GAP = 2f

    fun of(resources: Resources): RowSize {
        val config = resources.configuration
        return of(config.smallestScreenWidthDp.toFloat(), config.orientation == Configuration.ORIENTATION_LANDSCAPE)
    }


    const val LANDSCAPE_LABEL_BASE = 43.2f
    fun labelBase(resources: Resources): Float =
        if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) LANDSCAPE_LABEL_BASE else of(resources).key
}
