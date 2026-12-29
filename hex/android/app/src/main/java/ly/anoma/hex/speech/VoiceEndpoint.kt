package ly.anoma.hex.speech

/** Keyboard only. Times are measured in captured samples, independent of decoder backlog. */
internal enum class AutoStop(val seconds: Int) {
    Off(0), Short(2), Medium(5), Long(10);

    fun endpoint() = if (this == Off) null else SpeechEnd(seconds * 1000, 15_000, adaptive = true)
}

/** A bounded noise estimate with a lower threshold for the end of a syllable.
 * A brief knock cannot arm the timer. A possible new word gets a short grace period. */
internal class VoiceEndpoint(private val rate: Int) {
    private val levels = DoubleArray(50)
    private val scratch = DoubleArray(levels.size)
    private var index = 0
    private var used = 0
    private var floor = .001
    private var speaking = false
    private var previous = -1L
    private var streak = 0
    private var last = -1L

    fun ended(at: Long, n: Int, rms: Double, quietMs: Int, waitMs: Int): Boolean {
        val threshold = maxOf(.003, floor * if (speaking) 1.65 else 2.5)
        speaking = rms >= threshold
        if (speaking) {
            if (previous < 0 || at - previous > rate / 10) streak = 0
            streak += n
            previous = at + n
            if (streak >= rate * SPEECH_MIN_MS / 1000) last = previous
        }
        // Estimate the quieter fifth of the last two seconds. Do not raise the
        // threshold indefinitely in continuous speech or train it on a muted cue.
        levels[index] = rms
        used = minOf(used + 1, levels.size)
        index = (index + 1) % levels.size
        if (used >= 5 && index % 5 == 0) {
            levels.copyInto(scratch, endIndex = used)
            scratch.sort(0, used)
            floor = scratch[used / 5].coerceIn(.0005, .015)
        }
        val now = at + n
        if (previous >= 0 && now - previous < rate / 8) return false
        return if (last < 0) now >= rate.toLong() * waitMs / 1000
        else now - last >= rate.toLong() * quietMs / 1000
    }
}
