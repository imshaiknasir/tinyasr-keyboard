package ly.anoma.hex.keyboard

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.view.View
import ly.anoma.hex.R

/** The recording bar's Hex+ meter: a shallow flowing wave from the latest level, frozen and quiet while transcribing. */
internal class DotScopeView(context: Context) : View(context) {
    private val meter = Waveform()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private val ink = context.getColor(R.color.ink)
    private val quietInk = context.getColor(R.color.quiet)
    private val quiet get() = meter.quiet

    fun clear() {
        meter.clear()
        invalidate()
    }

    fun push(rms: Float) {
        if (quiet) return
        meter.push(rms, flow = ValueAnimator.areAnimatorsEnabled())
        invalidate()
    }

    fun transcribing(on: Boolean) {
        meter.transcribing(on)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        val density = resources.displayMetrics.density
        val w = width.toFloat()
        val h = height.toFloat()
        val mid = h / 2f
        val level = meter.shownLevel()
        val phase = meter.shownPhase()
        val amplitude = WaveMeter.amplitudePx(level, h, density)
        val frequency = WaveMeter.frequency(level)
        val energetic = WaveMeter.energetic(level)
        val color = if (quiet || !energetic) quietInk else ink
        val alpha = WaveMeter.alpha(level, quiet)
        val shaded = (color and 0x00FFFFFF) or (alpha shl 24)
        paint.strokeWidth = if (energetic && !quiet) WaveMeter.lineWidth(density) else WaveMeter.silenceStroke(density)
        // The gradient already contains the meter opacity. Keep the paint fully opaque.
        paint.shader = LinearGradient(
            0f, 0f, w, 0f,
            intArrayOf(color and 0x00FFFFFF, shaded, shaded, color and 0x00FFFFFF),
            floatArrayOf(0f, 0.20f, 0.80f, 1f),
            Shader.TileMode.CLAMP,
        )
        path.rewind()
        if (amplitude <= 0f) {
            path.moveTo(0f, mid)
            path.lineTo(w, mid)
        } else {
            for (i in 0..WaveMeter.STEPS) {
                val x = w * i / WaveMeter.STEPS
                val y = WaveMeter.waveY(x, w, mid, amplitude, frequency, phase)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
        }
        canvas.drawPath(path, paint)
        paint.shader = null
    }
}
