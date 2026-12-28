package ly.anoma.hex.keyboard

import android.view.KeyEvent

import kotlin.math.abs
import kotlin.math.sign


internal class SpaceGesture(private val start: Float, private val step: Float, private val stillSlop: Float) {
    companion object { const val QUICK_MS = 90L }
    var sliding = false
        private set
    /** Held still past the hold delay with Labs › Keyboard › Hold space to move the cursor on ([hold]). */
    var held = false
        private set
    var selecting = false
        private set
    private var steps = 0
    private var originX = 0f
    private var lastX = 0f
    private var originY = 0f
    private var downAt = 0L
    private var moved = 0f

    fun down(x: Float, y: Float, time: Long) { sliding = false; held = false; selecting = false; steps = 0; originX = x; lastX = x; originY = y; downAt = time; moved = 0f }

    /** The finger moved: how many characters the cursor should be from where it was, or null until it slides. */
    fun move(x: Float, y: Float, time: Long): Int? {
        val dx = x - originX
        lastX = x
        moved = maxOf(moved, abs(dx), abs(y - originY))
        if (!sliding) {
            // A decisive sideways flick can start early. Keep ordinary tap drift as a space.
            if (abs(dx) < start || abs(dx) < abs(y - originY) ||
                (time - downAt < QUICK_MS && abs(dx) < start * 2)) return null
            sliding = true
            originX += dx.sign * (start - step)
            steps = dx.sign.toInt() * characters(abs(dx))
        }
        // Drag up by about half a key to latch selection until release.
        if (originY - y >= start * 1.6f) selecting = true
        val distance = (x - originX) / step
        // A small hysteresis band prevents oscillation near a character boundary.
        if (distance >= steps + 1) steps = kotlin.math.floor(distance).toInt()
        else if (distance <= steps - 1) steps = kotlin.math.ceil(distance).toInt()
        return steps
    }

    fun characters(distance: Float) = if (distance < start) 0 else ((distance - start) / step).toInt() + 1

    /** The press was held still past the hold delay: the bar is a trackpad from where the finger is now, as iPhone
     * Hex's (one character each [step], no [start] to travel first), and lifting types nothing, moved or not. */
    fun hold() { held = true; sliding = true; originX = lastX }

    /** Still enough for a long press to mean the menu. */
    val still get() = moved < stillSlop

    /** The finger lifted: true when the press types its space. */
    fun up() = !sliding
}

/** Moves the cursor whole characters (grapheme clusters, so 👍🏽 is one) from where a slide began: left
 * from the selection's start, right from its end. Without a known position, or in a password field
 * whose text it shouldn't read, it steps with arrow keys instead. */
internal class CursorSlide(private val target: KeyboardTextTarget, start: Int, end: Int, readable: Boolean) {
    private val window = 2000
    private val left: IntArray
    private val right: IntArray
    private val arrows = !readable || start < 0 || end < 0
    private val originStart: Int
    private val originEnd: Int
    private var at = 0
    private var extending = false

    init {
        val beforeText = if (arrows) "" else target.before(window).orEmpty()
        val afterText = if (arrows) "" else target.after(window).orEmpty()
        originStart = if (arrows) 0 else maxOf(start, beforeText.length)
        originEnd = if (arrows) 0 else maxOf(end, originStart)
        left = if (arrows) IntArray(0) else boundaries(beforeText, backwards = true)
        right = if (arrows) IntArray(0) else boundaries(afterText, backwards = false)
    }

    /** Moves to [characters] from the origin; true when the cursor moved (false at the text's start or end, or
     * already there). With arrow keys the text's ends can't be read, so any step counts as a move. */
    fun moveTo(characters: Int, select: Boolean = false): Boolean {
        if (arrows) {
            if (characters == at) return false
            while (at > characters) { target.sendKey(KeyEvent.KEYCODE_DPAD_LEFT); at-- }
            while (at < characters) { target.sendKey(KeyEvent.KEYCODE_DPAD_RIGHT); at++ }
            return true
        }
        val next = characters.coerceIn(-left.size, right.size)
        if (next == at && select == extending) return false
        extending = select
        at = next
        when {
            next < 0 -> {
                val pos = (originStart - left[-next - 1]).coerceIn(0, originStart)
                target.setSelection(if (select) originEnd else pos, pos)
            }
            next > 0 -> {
                val pos = originEnd + right[next - 1]
                target.setSelection(if (select) originStart else pos, pos)
            }
            else -> target.setSelection(originStart, originEnd)
        }
        return true
    }

    private companion object {
        /** UTF-16 distances from the cursor to each character boundary, nearest first. */
        fun boundaries(text: String, backwards: Boolean): IntArray {
            if (text.isEmpty()) return IntArray(0)
            val out = ArrayList<Int>()
            val matcher = graphemes.matcher(text)
            while (matcher.find()) out.add(if (backwards) text.length - matcher.start() else matcher.end())
            if (backwards) out.reverse()
            return out.toIntArray()
        }
    }
}

// Extended grapheme clusters keep ZWJ sequences, skin tones and flags together on JVM and Android.
internal val graphemes = java.util.regex.Pattern.compile("\\X")
