package ly.anoma.hex.keyboard

import kotlin.math.abs
import kotlin.math.roundToInt

/** All measurements use the IME's available width after insets, including in multi-window. */
internal object SplitLayout {
    fun gap(width: Int, density: Float, landscape: Boolean, tablet: Boolean,
            landscapeEnabled: Boolean, tabletEnabled: Boolean): Int {
        if (!(if (landscape) landscapeEnabled else tablet && tabletEnabled)) return 0
        val dp = width / density
        if (dp < 480f) return 0
        // Keep both thumbs within reach on big screens and leave at least 420 dp for keys.
        return (width - (dp * .80f).coerceIn(420f, 680f) * density).roundToInt()
    }

    data class Cell(val start: Float, val end: Float)
    data class Bounds(val left: Int, val right: Int, val capLeft: Int, val capRight: Int)

    fun bounds(keys: List<Cell>, cells: Float, width: Int, side: Float, spacing: Float, gap: Int): List<Bounds> {
        if (keys.isEmpty()) return emptyList()
        val split = if (gap > 0) (1 until keys.size).minByOrNull {
            abs(keys[it].start - cells / 2)
        } else null
        val pivot = split?.let { keys[it].start } ?: cells
        val middle = (width - gap) / 2
        fun position(i: Int, x: Float): Float = when {
            split == null -> side + x * ((width - 2 * side) / cells)
            i < split -> side + x * ((middle - side) / pivot)
            else -> middle + gap + (x - pivot) * ((width - middle - gap - side) / (cells - pivot))
        }
        val left = keys.mapIndexed { i, k -> (position(i, k.start) + spacing / 2).roundToInt() }
        val right = keys.mapIndexed { i, k -> (position(i, k.end) - spacing / 2).roundToInt() }
        return keys.indices.map { i ->
            val a = when (i) { 0 -> 0; split -> middle + gap; else -> (right[i - 1] + left[i]) / 2 }
            val b = when { i == keys.lastIndex -> width; i + 1 == split -> middle; else -> (right[i] + left[i + 1]) / 2 }
            Bounds(a, b, left[i], right[i])
        }
    }
}
