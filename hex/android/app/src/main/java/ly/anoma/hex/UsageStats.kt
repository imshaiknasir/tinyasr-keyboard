package ly.anoma.hex

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlin.math.roundToLong

/** No text, app identifiers, per-key history or wall-clock dates. The first tap starts an interval. */
internal data class UsageTotals(
    val taps: Long = 0,
    val activeMs: Long = 0,
    val words: Long = 0,
    val voiceMs: Long = 0,
) {
    val speed: Double? get() = if (taps >= 25 && activeMs > 0) taps * 12000.0 / activeMs else null
    val savedMs get() = (words * 60000.0 / (speed ?: 35.0) - voiceMs).roundToLong().coerceAtLeast(0)
    fun interval(ms: Long) = if (ms in 1..5000) copy(taps = taps + 1, activeMs = activeMs + ms) else this
    fun dictated(count: Int, ms: Long) =
        if (count > 0 && ms > 0) copy(words = words + count, voiceMs = voiceMs + ms) else this
}

/** Shared by the settings activity and IME on the main thread. Coalesce writes during bursts. */
internal class UsageStats private constructor(context: Context) {
    private val store = context.getSharedPreferences("usage", Context.MODE_PRIVATE)
    private val handler = Handler(Looper.getMainLooper())
    private val pending = Runnable { flush() }
    private var dirty = false
    private var lastTap: Long? = null
    var enabled = store.getBoolean("enabled", false)
        private set
    var totals = UsageTotals(store.getLong("taps", 0), store.getLong("active", 0),
        store.getLong("words", 0), store.getLong("voice", 0))
        private set

    fun enable(on: Boolean) {
        endBurst()
        enabled = on
        store.edit().putBoolean("enabled", on).apply()
    }

    fun reset() {
        lastTap = null
        totals = UsageTotals()
        dirty = false
        handler.removeCallbacks(pending)
        store.edit().clear().putBoolean("enabled", enabled).apply()
    }

    fun tap() {
        if (!enabled) return
        val now = SystemClock.elapsedRealtime()
        lastTap?.let {
            val next = totals.interval(now - it)
            if (next != totals) {
                totals = next
                if (!dirty) handler.postDelayed(pending, 2000)
                dirty = true
            }
        }
        lastTap = now
    }

    fun voice(words: Int, ms: Long) {
        if (!enabled) return
        totals = totals.dictated(words, ms)
        dirty = true
        endBurst()
    }

    fun endBurst() {
        lastTap = null
        flush()
    }

    private fun flush() {
        if (!dirty) return
        handler.removeCallbacks(pending)
        dirty = false
        store.edit().putLong("taps", totals.taps).putLong("active", totals.activeMs)
            .putLong("words", totals.words).putLong("voice", totals.voiceMs).apply()
    }

    companion object {
        private var instance: UsageStats? = null
        fun get(context: Context) = instance ?: UsageStats(context.applicationContext).also { instance = it }
    }
}
