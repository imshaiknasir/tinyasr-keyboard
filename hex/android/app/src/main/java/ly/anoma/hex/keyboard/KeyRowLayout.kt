package ly.anoma.hex.keyboard

import android.content.Context
import android.view.View
import android.view.ViewGroup


/** One row of keys on a grid of cells. Each key's keycap spans its cells less half the gap on each
 * side; its touch target runs to the middle of the gaps around it, and the first and last keys'
 * reach the row's ends, except for the inactive split gap. A key's padding is its keycap's
 * place inside its target. Keys are read left to right by where they start, and a gone key takes no
 * room, so [place] can move a key in place without taking it out of the row (a finger already on
 * another key keeps its press). */
internal class KeyRowLayout(context: Context, private val cells: Float, private val side: Float,
                            private val gap: Float, private val insetTop: Int, private val insetBottom: Int) : ViewGroup(context) {
    private class Span(val start: Float, val width: Float) : LayoutParams(MATCH_PARENT, MATCH_PARENT)

    fun add(view: View, start: Float, width: Float) = addView(view, Span(start, width))

    /** Moves [view], already in the row, to [start] and [width] cells. */
    fun place(view: View, start: Float, width: Float) {
        val span = view.layoutParams as Span
        if (span.start != start || span.width != width) view.layoutParams = Span(start, width)
    }

    private fun span(v: View) = v.layoutParams as Span
    private fun shown(): List<View> {
        val out = ArrayList<View>(childCount)
        for (i in 0 until childCount) getChildAt(i).takeIf { it.visibility != GONE }?.let(out::add)
        out.sortBy { span(it).start }
        return out
    }
    var splitGap = 0
        set(value) {
            if (field != value) { field = value; requestLayout() }
        }
    private var measuredKeys = emptyList<View>()
    private var bounds = emptyList<SplitLayout.Bounds>()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(width, height)
        measuredKeys = shown()
        bounds = SplitLayout.bounds(measuredKeys.map { v ->
            span(v).let { SplitLayout.Cell(it.start, it.start + it.width) }
        }, cells, width, side, gap, splitGap)
        measuredKeys.forEachIndexed { i, child ->
            val rect = bounds[i]
            child.setPadding(rect.capLeft - rect.left, insetTop, rect.right - rect.capRight, insetBottom)
            child.measure(MeasureSpec.makeMeasureSpec(rect.right - rect.left, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        measuredKeys.forEachIndexed { i, child -> child.layout(bounds[i].left, 0, bounds[i].right, b - t) }
    }
}
