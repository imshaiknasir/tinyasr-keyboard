package ly.anoma.hex.speech

import android.content.Context

/** One TinyASR stream per ticket. Replayed audio respects the JNI limit of 2048 samples. */
internal class DictationStream(
    private val context: Context,
    initial: SpeechOptions,
    detectLanguage: Boolean,
    private val cancelled: () -> Boolean
) : AutoCloseable {
    var options = initial
        private set
    private var stream: TinyAsr.Stream? = null
    private var partial: String? = null
    private val gate = if (detectLanguage) LanguageGate(initial.spoken.code,
        { audio, reply -> LocalDetector.submit(context, audio, reply) }, ::send) else null

    init { if (gate == null) stream = TinyAsr.open(context, options) }

    private fun send(code: String, pcm: ShortArray) {
        if (cancelled()) return
        if (stream == null) {
            options = options.writtenIn(requireNotNull(DictationLanguage.matching(code)))
            stream = TinyAsr.open(context, options)
        }
        var at = 0
        while (at < pcm.size && !cancelled()) {
            val end = minOf(at + 640, pcm.size)
            val chunk = if (pcm.size <= 640) pcm else pcm.copyOfRange(at, end)
            try { stream!!.push(chunk)?.let { partial = it } }
            finally { if (chunk !== pcm) chunk.fill(0) }
            at = end
        }
    }

    fun push(audio: ShortArray, voiced: Boolean): String? {
        partial = null
        if (gate != null) gate.push(audio, voiced) else send(options.spoken.code, audio)
        return partial?.let { HinglishRomanizer.display(it, options) }
    }
    fun finish(): String? {
        gate?.finish()
        return if (cancelled()) null else stream?.finish()
    }
    override fun close() {
        gate?.close()
        stream?.close()
        stream = null
        partial = null
    }
}
