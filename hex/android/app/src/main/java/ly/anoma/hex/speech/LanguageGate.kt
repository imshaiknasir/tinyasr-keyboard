package ly.anoma.hex.speech

/** Single transcriber owner. The detector gets a private two-second copy, never this buffer. */
internal class LanguageGate(
    private val fallback: String,
    private val detect: (ShortArray, (FloatArray?) -> Unit) -> Unit,
    private val send: (String, ShortArray) -> Unit,
    private val now: () -> Long = System::nanoTime
) : AutoCloseable {
    private val prefix = ShortArray(64000)
    private var used = 0
    private var first = -1
    private var activeSamples = 0
    private var started: Long? = null
    private var language: String? = null
    private var closed = false
    @Volatile private var decision: String? = null

    fun push(audio: ShortArray, voiced: Boolean) {
        if (closed) return
        language?.let { send(it, audio); return }
        val n = minOf(prefix.size - used, audio.size)
        if (voiced) {
            if (first < 0) first = used
            activeSamples += n
        }
        audio.copyInto(prefix, used, 0, n)
        used += n
        if (started == null && first >= 0 && used - first >= 32000 && activeSamples >= 16000 && used < prefix.size) {
            started = now()
            detect(prefix.copyOfRange(used - 32000, used)) { decision = choose(it) ?: fallback }
        }
        val expired = started?.let { now() - it >= 500_000_000L } ?: false
        val selected = if (expired || used == prefix.size) fallback else decision
        if (selected != null) {
            resolve(selected)
            if (n < audio.size) send(selected, audio.copyOfRange(n, audio.size))
        }
    }

    private fun resolve(code: String) {
        language = code
        val data = prefix.copyOf(used)
        prefix.fill(0)
        used = 0
        try { if (data.isNotEmpty()) send(code, data) } finally { data.fill(0) }
    }

    fun finish() {
        if (!closed && language == null) resolve(fallback)
        close()
    }
    override fun close() {
        closed = true
        prefix.fill(0)
        used = 0
    }

    companion object {
        // Provisional abstention policy. Never renormalize away unsupported languages.
        fun choose(scores: FloatArray?): String? {
            if (scores == null || scores.size != 95 || scores.any { it !in 0f..1f } ||
                kotlin.math.abs(scores.sum() - 1f) > .0001f) return null
            val order = scores.indices.sortedByDescending { scores[it] }
            val best = order.first()
            if (scores[best] < .80f || scores[best] - scores[order[1]] < .35f) return null
            return when (best) { 30 -> "en"; 19 -> "es"; 8 -> "it"; 63 -> "pt"; else -> null }
        }
    }
}
