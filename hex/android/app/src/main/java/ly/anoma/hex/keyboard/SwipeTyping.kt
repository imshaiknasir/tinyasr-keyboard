package ly.anoma.hex.keyboard

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.view.View
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import ly.anoma.hex.typing.KeyGrid
import ly.anoma.hex.typing.SwipeReader
import kotlin.math.hypot


internal object SwipeText {
    /** Whether a swiped word needs a space before it: unless the text before the cursor is empty or ends in a
     * space, a line break or opening punctuation (a bracket, an opening quote, ¿ or ¡, or a mark that starts a word
     * such as @ # /). A quote opens when nothing or a space comes before it, straight or typographic. */
    fun needsSpace(before: String?): Boolean {
        val last = before?.lastOrNull() ?: return false
        if (last.isWhitespace() || last == '\uFFFC' || last in OPENING) return false
        if (last == '"' || last == '\'' || last == '”') {
            val previous = before.getOrNull(before.length - 2)
            return !(previous == null || previous.isWhitespace() || previous in OPENING)
        }
        return true
    }
    private const val OPENING = "([{<«‹“‘„¿¡@#/"

    /** Whether delete takes back [word], the word a swipe just typed: only while the cursor is still where the swipe
     * left it ([before] is [anchor], the text then) with the word right before it. [letterByLetter] (Labs › Keyboard ›
     * Delete swiped words letter by letter) makes delete an ordinary one, a letter at a time, as iPhone Hex's. */
    fun takesBack(before: String, anchor: String?, word: String, letterByLetter: Boolean): Boolean {
        if (letterByLetter || anchor == null || !before.endsWith(word)) return false
        val same = if (anchor.length >= 64 && before.length >= 64) anchor.takeLast(64) == before.takeLast(64) else anchor == before
        return same
    }
}


internal class SwipeRetries {
    private var place: String? = null
    private val words = ArrayList<String>()

    /** [readings] with the words taken back where [before] ends moved after the others. A word's
     * apostrophe counts either way, so a reading with a straight one matches the smart one inserted. */
    fun reordered(readings: List<String>, before: String?): List<String> {
        if (words.isEmpty() || place(before) != place) return readings
        fun key(word: String) = word.lowercase().replace('\u2019', '\'')
        return readings.filter { key(it) !in words } + readings.filter { key(it) in words }
    }

    /** [reordered], for a swipe going in now; one somewhere else forgets the words. */
    fun typing(readings: List<String>, before: String?): List<String> {
        if (place(before) != place) forget()
        return reordered(readings, before)
    }

    /** Delete took back [word], which had [before] before it. */
    fun tookBack(word: String, before: String?) {
        val at = place(before)
        if (at != place) { words.clear(); place = at }
        words.add(word.lowercase().replace('\u2019', '\''))
    }

    fun forget() { place = null; words.clear() }

    private fun place(before: String?) = before.orEmpty().trimEnd(' ')
}

/** Geometry for the swipe trail: skip jitter, then a midpoint quadratic so the stroke stays smooth. */
internal object SwipeTrailShape {
    const val MIN_STEP = 1.5f

    fun farEnough(x0: Float, y0: Float, x1: Float, y1: Float, min: Float = MIN_STEP): Boolean {
        val dx = x1 - x0; val dy = y1 - y0
        return dx * dx + dy * dy >= min * min
    }

    /** Writes a smoothed polyline into [outX]/[outY] and returns its length. */
    fun smooth(xs: FloatArray, ys: FloatArray, first: Int, count: Int, outX: FloatArray, outY: FloatArray): Int {
        val n = count - first
        if (n <= 0) return 0
        if (n == 1) { outX[0] = xs[first]; outY[0] = ys[first]; return 1 }
        var o = 0
        outX[o] = xs[first]; outY[o] = ys[first]; o++
        if (n == 2) {
            outX[o] = xs[count - 1]; outY[o] = ys[count - 1]
            return 2
        }
        for (i in first + 1 until count - 1) {
            val sx = if (i == first + 1) xs[first] else (xs[i - 1] + xs[i]) * 0.5f
            val sy = if (i == first + 1) ys[first] else (ys[i - 1] + ys[i]) * 0.5f
            val mx = (xs[i] + xs[i + 1]) * 0.5f
            val my = (ys[i] + ys[i + 1]) * 0.5f
            for (s in 1..3) {
                if (o >= outX.size) return o
                val t = s / 3f
                val u = 1f - t
                outX[o] = u * u * sx + 2f * u * t * xs[i] + t * t * mx
                outY[o] = u * u * sy + 2f * u * t * ys[i] + t * t * my
                o++
            }
        }
        if (o < outX.size) {
            outX[o] = xs[count - 1]; outY[o] = ys[count - 1]; o++
        }
        return o
    }

    fun widthAt(base: Float, t: Float): Float {
        val u = t.coerceIn(0f, 1f)
        return base * (0.28f + 0.72f * u * u)
    }

    fun alphaAt(base: Int, t: Float, fade: Float): Int {
        val u = t.coerceIn(0f, 1f)
        return (base * (0.10f + 0.90f * u) * fade).toInt().coerceIn(0, 255)
    }

    /** Unit normals for a tapered ribbon, averaged at interior points and limited at sharp turns. */
    fun normals(xs: FloatArray, ys: FloatArray, n: Int, outX: FloatArray, outY: FloatArray) {
        if (n <= 0) return
        if (n == 1) { outX[0] = 0f; outY[0] = 1f; return }
        for (i in 0 until n) {
            val ax: Float; val ay: Float; val bx: Float; val by: Float
            if (i == 0) {
                ax = xs[1] - xs[0]; ay = ys[1] - ys[0]; bx = ax; by = ay
            } else if (i == n - 1) {
                ax = xs[i] - xs[i - 1]; ay = ys[i] - ys[i - 1]; bx = ax; by = ay
            } else {
                ax = xs[i] - xs[i - 1]; ay = ys[i] - ys[i - 1]
                bx = xs[i + 1] - xs[i]; by = ys[i + 1] - ys[i]
            }
            val al = hypot(ax, ay).coerceAtLeast(1e-4f)
            val bl = hypot(bx, by).coerceAtLeast(1e-4f)
            var nx = -ay / al + -by / bl
            var ny = ax / al + bx / bl
            val nl = hypot(nx, ny)
            if (nl < 1e-4f) { nx = -ay / al; ny = ax / al }
            else { nx /= nl; ny /= nl }
            val miter = (nx * (-ay / al) + ny * (ax / al)).coerceAtLeast(0.35f)
            outX[i] = nx / miter
            outY[i] = ny / miter
        }
    }
}

/** The light trail behind a swiping finger, drawn over the keys by [KeyPlaneView]: the last [TAIL_MS] of its path,
 * shortening behind the finger, smoothed and tapered in the keys' ink; it fades out when the finger lifts, animated as
 * the strip's recording bar is, only while Android's animations are on. */
internal class SwipeTrail(private val view: View, color: Int, width: Float) {
    private companion object {
        const val TAIL_MS = 420L
        const val FADE_MS = 180L
        const val MAX = 512
        const val SMOOTH = 2048
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL; this.color = color
    }
    private val glow = Paint(paint)
    private val rgb = color and 0xFFFFFF
    private val alpha = android.graphics.Color.alpha(color)
    private val baseWidth = width
    private val xs = FloatArray(MAX); private val ys = FloatArray(MAX); private val at = LongArray(MAX)
    private val sx = FloatArray(SMOOTH); private val sy = FloatArray(SMOOTH)
    private val nx = FloatArray(SMOOTH); private val ny = FloatArray(SMOOTH)
    private val ribbon = Path()
    private var count = 0
    private var live = false
    private var fade = 1f
    private var fading: ValueAnimator? = null

    val showing get() = count >= 2

    fun begin(points: List<FloatArray>, times: List<Long>? = null) {
        fading?.cancel(); fading = null; fade = 1f
        count = 0; live = true
        val now = SystemClock.uptimeMillis()
        for (i in points.indices) add(points[i][0], points[i][1], times?.getOrNull(i) ?: now)
    }

    fun add(x: Float, y: Float, time: Long = SystemClock.uptimeMillis()) {
        if (count > 0 && !SwipeTrailShape.farEnough(xs[count - 1], ys[count - 1], x, y)) {
            xs[count - 1] = x; ys[count - 1] = y; at[count - 1] = time
            view.postInvalidateOnAnimation()
            return
        }
        if (count == MAX) { System.arraycopy(xs, 1, xs, 0, MAX - 1); System.arraycopy(ys, 1, ys, 0, MAX - 1); System.arraycopy(at, 1, at, 0, MAX - 1); count-- }
        xs[count] = x; ys[count] = y; at[count] = time; count++
        view.postInvalidateOnAnimation()
    }

    /** The finger lifted: the trail fades out. */
    fun fade() {
        live = false
        if (!showing || !ValueAnimator.areAnimatorsEnabled()) { clear(); return }
        fading = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = FADE_MS
            addUpdateListener { fade = it.animatedValue as Float; view.invalidate() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) { if (fading === animation) clear() }
            })
            start()
        }
    }

    fun clear() {
        fading?.cancel(); fading = null
        live = false; count = 0; fade = 1f
        view.invalidate()
    }

    fun draw(canvas: Canvas) {
        if (count < 2) return
        val now = SystemClock.uptimeMillis()
        // Points older than the tail drop off behind the finger, down to its last stretch.
        var first = 0
        while (first < count - 2 && now - at[first] > TAIL_MS) first++
        val n = SwipeTrailShape.smooth(xs, ys, first, count, sx, sy)
        if (n >= 2) {
            SwipeTrailShape.normals(sx, sy, n, nx, ny)
            drawRibbon(canvas, n, glow, 2.15f, 28)
            drawRibbon(canvas, n, paint, 1f, 100)
        }
        if (live) view.postInvalidateOnAnimation()
    }

    private fun drawRibbon(canvas: Canvas, n: Int, ink: Paint, scale: Float, alphaPercent: Int) {
        val last = (n - 1).toFloat()
        for (i in 1 until n) {
            val t0 = (i - 1) / last
            val t1 = i / last
            val w0 = SwipeTrailShape.widthAt(baseWidth, t0) * scale * 0.5f
            val w1 = SwipeTrailShape.widthAt(baseWidth, t1) * scale * 0.5f
            ribbon.rewind()
            ribbon.moveTo(sx[i - 1] + nx[i - 1] * w0, sy[i - 1] + ny[i - 1] * w0)
            ribbon.lineTo(sx[i] + nx[i] * w1, sy[i] + ny[i] * w1)
            ribbon.lineTo(sx[i] - nx[i] * w1, sy[i] - ny[i] * w1)
            ribbon.lineTo(sx[i - 1] - nx[i - 1] * w0, sy[i - 1] - ny[i - 1] * w0)
            ribbon.close()
            ink.color = rgb or (SwipeTrailShape.alphaAt(alpha, t1, fade) * alphaPercent / 100 shl 24)
            canvas.drawPath(ribbon, ink)
            canvas.drawCircle(sx[i], sy[i], w1, ink)
        }
        val tail = SwipeTrailShape.widthAt(baseWidth, 0f) * scale * 0.5f
        ink.color = rgb or (SwipeTrailShape.alphaAt(alpha, 0f, fade) * alphaPercent / 100 shl 24)
        canvas.drawCircle(sx[0], sy[0], tail, ink)
    }
}

/** One letter touch that may become a swipe, and the swipe it became: its points in the keys' coordinates (the
 * KeyGrid's) and their times. */
internal class SwipeStroke(val pointer: Int) {
    var xs = DoubleArray(128); var ys = DoubleArray(128); var ts = DoubleArray(128)
    var count = 0
    fun add(x: Double, y: Double, seconds: Double) {
        if (count == xs.size) { xs = xs.copyOf(count * 2); ys = ys.copyOf(count * 2); ts = ts.copyOf(count * 2) }
        xs[count] = x; ys[count] = y; ts[count] = seconds; count++
    }
    fun travelled() = if (count < 2) 0.0 else hypot(xs[count - 1] - xs[0], ys[count - 1] - ys[0])
    /** Distance in key pitches from the touch-down point to the latest point. */
    fun travelledPitches(pitchX: Double, pitchY: Double): Double =
        if (count < 2 || pitchX <= 0 || pitchY <= 0) 0.0
        else hypot((xs[count - 1] - xs[0]) / pitchX, (ys[count - 1] - ys[0]) / pitchY)
    /** Whether every point stayed within [reach] of the first. */
    fun within(reach: Double): Boolean { for (i in 0 until count) if (hypot(xs[i] - xs[0], ys[i] - ys[0]) > reach) return false; return true }
    /** Whether every point stayed within [pitches] key pitches of the first. */
    fun withinPitches(pitches: Double, pitchX: Double, pitchY: Double): Boolean {
        if (pitchX <= 0 || pitchY <= 0) return false
        for (i in 0 until count) {
            if (hypot((xs[i] - xs[0]) / pitchX, (ys[i] - ys[0]) / pitchY) > pitches) return false
        }
        return true
    }
}

/** Reads a swipe's path so far off the main thread, at most every [INTERVAL_MS], for the strip while the finger
 * moves (iPhone: 70 ms). Results for an older swipe are dropped. */
internal class SwipePreview(private val post: (Runnable) -> Unit) {
    companion object {
        const val INTERVAL_MS = 70L
        private val worker: Executor by lazy { Executors.newSingleThreadExecutor { Thread(it, "Hex swipe").apply { isDaemon = true } } }
    }
    private var inFlight = false
    private var last = 0L
    var generation = 0
        private set

    fun next() { generation++; last = 0L }

    fun schedule(stroke: SwipeStroke, reader: SwipeReader, grid: KeyGrid, previous: String?, show: (List<String>) -> Unit) {
        val now = SystemClock.uptimeMillis()
        if (inFlight || stroke.count < 3 || now - last < INTERVAL_MS) return
        inFlight = true; last = now
        val n = stroke.count
        val xs = stroke.xs.copyOf(n); val ys = stroke.ys.copyOf(n); val ts = stroke.ts.copyOf(n)
        val generation = generation
        worker.execute {
            val words = reader.ranked(reader.decode(xs, ys, ts, n, grid, previous, 8).candidates)
            post(Runnable { inFlight = false; if (generation == this.generation) show(words) })
        }
    }
}
