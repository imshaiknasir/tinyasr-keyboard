package ly.anoma.hex.keyboard

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.util.TypedValue
import android.view.Gravity
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.updates.Transfer
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** Fixed 76 dp width, including the ring, so suggestions do not shift as the percentage grows. */
internal class UpdatePill(context: Context) : TextView(context) {
    private val dp = resources.displayMetrics.density
    private val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 2.2f * dp
    }
    private var sweep = 0f
    private var animation: ValueAnimator? = null
    private var state: Transfer? = null

    init {
        useInter(600)
        gravity = Gravity.CENTER
        val accent = if (dark) 0xffb5ecd9.toInt() else 0xff096148.toInt()
        setTextColor(accent)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isDuplicateParentStateEnabled = true
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), shape(R.color.pressed))
            addState(intArrayOf(), shape(R.color.keyboard).apply {
                setStroke(dp.roundToInt(), accent)
            })
        }
        render(null)
    }

    private fun shape(fill: Int) = GradientDrawable().apply {
        setColor(context.getColor(fill))
        cornerRadius = 20f * dp
    }

    fun render(next: Transfer?) {
        val previous = state
        state = next
        val running = next as? Transfer.Running
        val ring = running != null || next is Transfer.Ready
        setPadding(if (ring) (22 * dp).roundToInt() else 0, 0, 0, 0)
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, if (ring) 12f else 14f)
        text = when (next) {
            null -> "Update"
            is Transfer.Failed -> "Retry"
            is Transfer.Ready -> "Install"
            is Transfer.Running -> if (next.percent == 100) "Verify" else "${next.percent}%"
        }
        animation?.cancel()
        val target = (running?.percent ?: 0) * 3.6f
        if (running != null && previous is Transfer.Running && isShown && target > sweep) {
            animation = ValueAnimator.ofFloat(sweep, target).apply {
                duration = 100
                addUpdateListener { sweep = it.animatedValue as Float; invalidate() }
                start()
            }
        } else sweep = target
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val ready = state is Transfer.Ready
        if (!ready && state !is Transfer.Running) return
        val x = 16f * dp
        val y = height / 2f
        val r = 8f * dp
        arc.color = context.getColor(R.color.modifier)
        canvas.drawCircle(x, y, r, arc)
        arc.color = if (ready) {
            if (dark) 0xff73e2b7.toInt() else 0xff087d59.toInt()
        } else if (dark) 0xff9dbfff.toInt() else 0xff245dcc.toInt()
        canvas.drawArc(x - r, y - r, x + r, y + r, -90f, if (ready) 360f else sweep, false, arc)
        if (ready) {
            canvas.drawLine(x - 3.5f * dp, y, x - dp, y + 2.5f * dp, arc)
            canvas.drawLine(x - dp, y + 2.5f * dp, x + 3.5f * dp, y - 2.5f * dp, arc)
        }
    }

    override fun onDetachedFromWindow() {
        animation?.cancel()
        animation = null
        super.onDetachedFromWindow()
    }
}
