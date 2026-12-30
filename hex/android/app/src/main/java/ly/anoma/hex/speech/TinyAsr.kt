package ly.anoma.hex.speech

import android.content.Context
import android.content.res.AssetManager
import org.json.JSONArray

/** One session per utterance. Only the owner thread touches its native handle. */
internal object TinyAsr {
    private val loaded by lazy {
        try { System.loadLibrary("hextiny"); true } catch (_: UnsatisfiedLinkError) { false }
    }
    @Volatile private var ready: Boolean? = null
    @Volatile private var cancelled = -1L
    fun available(context: Context): Boolean = ready ?: (loaded && present(context.assets)).also { ready = it }
    val languages = setOf("en", "es", "it", "pt", "hi")

    fun open(context: Context, options: SpeechOptions): Stream {
        require(available(context) && options.spoken.code in languages && !options.translate && options.candidates.isEmpty())
        return Stream(startSession(context.assets, options.spoken.code).also { check(it != 0L) })
    }

    class Stream internal constructor(private var handle: Long) : AutoCloseable {
        private val owner = Thread.currentThread()
        private val committed = StringBuilder()
        private var previous = ""
        private fun consume(pcm: ShortArray?, n: Int): String? {
            check(Thread.currentThread() === owner && handle != 0L)
            val data = checkNotNull(events(handle, pcm, n))
            if (data.size == 2 && data[0].toInt() == 91 && data[1].toInt() == 93) return null
            val list = JSONArray(data.decodeToString(throwOnInvalidSequence = true))
            var open: String? = null
            fun append(target: StringBuilder, words: JSONArray) {
                for (i in 0 until words.length()) {
                    val word = words.getJSONObject(i)
                    val text = word.getString("text")
                    if (text.isEmpty()) continue
                    if (target.isNotEmpty() && !word.optBoolean("join") && !text.startsWith("\n") &&
                        !target.last().isWhitespace() && text.first() !in ".,!?;:") target.append(' ')
                    target.append(text)
                }
            }
            for (i in 0 until list.length()) {
                val event = list.getJSONObject(i)
                when (event.getString("type")) {
                    "commit", "replace" -> {
                        if (event.getString("type") == "replace") committed.clear()
                        append(committed,event.getJSONArray("words"))
                        open = ""
                    }
                    "partial" -> open = buildString {
                        append(this,event.getJSONArray("open"))
                        append(this,event.getJSONArray("tail"))
                    }
                }
            }
            if (open == null || pcm == null) return null
            // An editable preview needs the stable prefix, not just the last line.
            val preview = (committed.toString() + " " + open).trim()
            if (preview == previous) return null
            previous = preview
            return preview
        }
        fun push(pcm: ShortArray, n: Int = pcm.size): String? = consume(pcm,n)
        fun finish(): String = try {
            consume(null,0)
            committed.toString()
        } finally { close() }
        override fun close() {
            check(Thread.currentThread() === owner)
            if (handle != 0L) { dispose(handle); handle = 0 }
            previous = ""
            committed.clear()
        }
    }

    fun decode(context: Context, pcm: ShortArray, count: Int, options: SpeechOptions, job: Long): Heard {
        if (count !in 1..pcm.size || options.spoken.code !in languages || options.translate ||
            options.candidates.isNotEmpty() || !available(context)) return Heard(null)
        return open(context,options).use { stream ->
            var at = 0
            while (at < count) {
                if (job == cancelled) return Heard(null)
                val end = at + minOf(2048,count-at)
                stream.push(pcm.copyOfRange(at,end))
                at = end
            }
            val final = stream.finish()
            Heard(final.takeUnless { job == cancelled })
        }
    }
    fun abort(job: Long) { cancelled = job }
    private external fun present(assets: AssetManager): Boolean
    private external fun startSession(assets: AssetManager, language: String): Long
    private external fun events(handle: Long, pcm: ShortArray?, n: Int): ByteArray?
    private external fun dispose(handle: Long)
}
