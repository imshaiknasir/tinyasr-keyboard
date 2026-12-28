package ly.anoma.hex.speech

import android.content.Context
import ly.anoma.hex.BuildConfig
import java.io.File

/** A dictation's text (null when it failed), the note that goes with it, if any, and the language Labs › Automatic listens
 * for the language chose for it among several ([spoken]; null when it chose none). */
internal class Heard(val text: String?, val note: String? = null, val spoken: DictationLanguage? = null)

internal interface Recognizer {
    /** Loads the model [options] dictate with ahead of a dictation, while it records (on the transcription thread).
     * Returns whether it read a model, false when the one it needs was already loaded. */
    fun prepare(options: SpeechOptions): Boolean = false
    /** [job] names this decode, so [abort] can stop it. */
    fun decode(pcm: ShortArray, count: Int, options: SpeechOptions, job: Long = 0): Heard
    /** Stops [job]'s decode, from any thread, if it is running: the person discarded it. */
    fun abort(job: Long) {}
    /** [job]'s decode times for Labs › Diagnostics, once it has run; null for another or none. */
    fun spent(job: Long): SpeechModel.Spent? = null
    /** A dictation's durations once it went in, with the options it started with (Labs › Pick the English model for this
     * phone). */
    fun timed(times: DictationTimes, options: SpeechOptions) {}
}

/** Shown when a shortage of memory sent an English dictation to today's model; at most once a day. */
internal const val LOW_MEMORY_NOTE = "Low on memory: used standard dictation."

internal class LocalSpeech(private val app: Context) : Recognizer {
    override fun decode(pcm: ShortArray, count: Int, options: SpeechOptions, job: Long): Heard =
        TinyAsr.decode(app, pcm, count, options, job)
    override fun abort(job: Long) = TinyAsr.abort(job)
}

/** Compatibility surface for diagnostics built around the retired speech engine. Decoding now runs through
 * [LocalSpeech] and [TinyAsr]; nothing here loads a native library or transfers a model. */
internal object SpeechModel {
    @Volatile var capacityOverride: List<Int?>? = null

    private val capacities: List<Int?> by lazy {
        capacityOverride?.takeIf { BuildConfig.DEBUG } ?: (0 until Runtime.getRuntime().availableProcessors()).map {
            runCatching { File("/sys/devices/system/cpu/cpu$it/cpu_capacity").readText().trim().toInt() }.getOrNull()
        }
    }

    /** One thread per fast core, at most four. A core is fast with at least half the strongest core's capacity. */
    internal val threads: Int by lazy {
        val rated = capacities.filterNotNull()
        val fast = if (rated.size == capacities.size && rated.max() > 0) rated.count { it * 2 >= rated.max() } else capacities.size
        fast.coerceIn(1, 4)
    }

    /** The cores [threads] counts, for the legacy diagnostic rows. */
    internal val poolMask: Long by lazy { fastCoreMask(capacities) }

    /** No retained pool exists now: report started for every graph. */
    @Synchronized fun dictationCores(): Long = -1L

    /** The debug ratings standing in for the kernel's, or null (always null outside debug builds). */
    val debugRatings: List<Int?>? get() = capacityOverride?.takeIf { BuildConfig.DEBUG }

    /** A legacy dictation's times, kept for the diagnostics types that still describe them. */
    class Spent(val job: Long, val startedAt: Long, val endedAt: Long, val cpuMs: Long, val timings: LongArray?, val loaded: Boolean,
                val ran: RanOn = RanOn.Standard, val threads: Int = 0, val choice: LanguageChoice? = null)
    fun spent(job: Long): Spent? = null

    /** Legacy speed-test entry points are inert; no model is loaded or decoded here. */
    fun measure(app: Context, pcm: ShortArray, threads: Int, pool: Int, mask: Long, job: Long): Measured? = null
    fun measureEnglish(app: Context, pcm: ShortArray, job: Long): Measured? = null
    class Measured(val downloaded: Boolean, val wallMs: Long, val cpuMs: Long, val timings: LongArray, val text: String)

    fun abort(job: Long) {}
    fun releaseSoon() {}
}

/** One bit per core the kernel rates at least half as strong as the strongest (cpu_capacity), the rule [SpeechModel.threads]
 * counts: a decode then runs its workers, and itself, on those cores instead of landing on slow ones.
 * 0, no restriction, when a core is unrated, when none has a positive rating, or when every core counts as fast (an 8
 * Elite: the rule can't tell them apart). Cores past 63 can't be named. */
internal fun fastCoreMask(capacities: List<Int?>): Long {
    if (capacities.isEmpty() || capacities.size > 64) return 0
    val rated = capacities.map { it ?: return 0 }
    val top = rated.max()
    if (top <= 0) return 0
    val fast = rated.withIndex().filter { (_, capacity) -> capacity * 2 >= top }
    if (fast.size == rated.size) return 0
    return fast.fold(0L) { mask, (core, _) -> mask or (1L shl core) }
}
