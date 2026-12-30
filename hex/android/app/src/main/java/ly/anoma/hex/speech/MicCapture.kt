package ly.anoma.hex.speech

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.sqrt
import kotlinx.coroutines.flow.MutableStateFlow

internal enum class SpeechPhase { Idle, Opening, Listening, Transcribing }



/** Recorder-thread state. A stop request does not turn a failed in-flight read into EOF. */
internal class RecorderReads(private val block: Int) {
    private var failed = false

    // One 40 ms frame gets a generous wall-clock budget, even if samples trickle in.
    // This is a progress deadline, independent of the optional silence endpoint.
    // All recorder operations stay on the same worker. Platform calls must return.
    fun capture(ticket: MicCapture.Ticket, pcm: ShortArray,
                start: () -> Unit, read: (ShortArray, Int, Int) -> Int,
                now: () -> Long, pause: (Long) -> Unit,
                consume: (Int) -> Boolean, stop: () -> Unit, release: () -> Unit, restore: () -> Unit) {
        try {
            if (ticket.cancelled || ticket.finish || ticket.streamFailed) return
            start()
            while (!ticket.cancelled && !ticket.finish && !ticket.streamFailed) {
                val began = now()
                var used = 0
                while (used < block) {
                    if (ticket.cancelled || ticket.streamFailed) return
                    if (now() - began >= FRAME_TIMEOUT_MS) { failed = true; return }
                    if (ticket.finish) break
                    val remaining = block - used
                    val n = read(pcm, used, remaining)
                    if (ticket.cancelled) return
                    if (n !in 0..remaining || now() - began >= FRAME_TIMEOUT_MS) {
                        failed = true
                        return
                    }
                    used += n
                    if (n == 0 && !ticket.finish && !ticket.streamFailed) pause(POLL_MS)
                }
                // Keep the already captured tail on finish. Never poll again to fill it.
                if (ticket.cancelled || ticket.streamFailed || used == 0 || !consume(used)) return
            }
        } finally {
            pcm.fill(0)
            try { stop() } finally {
                try { release() } finally { restore() }
            }
        }
    }

    private companion object {
        const val POLL_MS = 10L
        const val FRAME_TIMEOUT_MS = 1000L
    }

    // Called only after recorder cleanup. Queue delivery still checks cancellation and ticket ownership.
    fun dispatch(ticket: MicCapture.Ticket, silenced: Boolean, voiced: Long, count: Long, rate: Int,
                 stop: (String, Boolean) -> Unit, decode: () -> Unit) {
        when {
            ticket.cancelled -> return
            failed -> stop("Microphone stopped unexpectedly", true)
            ticket.streamFailed -> stop("Local transcription unavailable", true)
            silenced -> stop(MIC_MUTED_NOTE, true)
            voiced < rate / 10 || count < rate / 4 -> stop("No speech heard", false)
            else -> decode()
        }
    }
}

internal const val SPEECH_LEAD_MS = 300
internal const val SPEECH_TAIL_MS = 500

/** The part of a recording Whisper transcribes: from [SPEECH_LEAD_MS] before the speech ([first], -1 for none:
 * all of it) to [SPEECH_TAIL_MS] after it ([last], where it ends), within the [count] samples recorded ([SpeechEdges]).
 * Quiet around the speech only slows Whisper (3 s of speech in a 60 s recording took 8.5× as long) and
 * invites stray words ("you", a repeated sentence); pauses between words stay. */
internal fun speechSpan(first: Int, last: Int, count: Int, rate: Int = 16_000): IntRange =
    if (first < 0) 0 until count
    else maxOf(0, first - rate * SPEECH_LEAD_MS / 1000) until minOf(count, last + rate * SPEECH_TAIL_MS / 1000)

/** Voiced 40 ms blocks less than SPEECH_GAP_MS apart form a stretch, which is speech once it holds SPEECH_MIN_MS of
 * voice. A click, a knock or the tap on ✓ (one or two loud blocks) away from the speech never is, so it doesn't stretch
 * what Whisper hears; any word is longer. */
internal const val SPEECH_GAP_MS = 300
internal const val SPEECH_MIN_MS = 120

/** Where speech starts ([first], -1 for none yet) and ends ([last]) in a recording, fed its blocks in order. */
internal class SpeechEdges(private val rate: Int = 16_000) {
    var first = -1
        private set
    var last = 0
        private set
    private var start = -1
    private var end = 0
    private var voice = 0
    fun block(at: Int, n: Int, voiced: Boolean) {
        if (!voiced) return
        if (start < 0 || at - end > rate * SPEECH_GAP_MS / 1000) { start = at; voice = 0 }
        voice += n; end = at + n
        if (voice >= rate * SPEECH_MIN_MS / 1000) { if (first < 0) first = start; last = end }
    }
}

/** Labs › Dictation › Speech recognizer for apps: a recording nobody stops with ✓ ends by itself [quietMs] after
 * the speech ([SpeechEdges]) ends, or [waitMs] in when no speech came by then. */
internal class SpeechEnd(private val quietMs: Int, private val waitMs: Int, private val rate: Int = 16_000,
                         adaptive: Boolean = false) {
    private val endpoint = if (adaptive) VoiceEndpoint(rate) else null
    fun reached(edges: SpeechEdges, count: Long, n: Int, rms: Double) =
        endpoint?.ended(count - n, n, rms, quietMs, waitMs) ?: reached(edges, count.toInt())

    /** Whether a recording [count] samples long, its speech where [edges] puts it, has ended. */
    fun reached(edges: SpeechEdges, count: Int) =
        if (edges.first < 0) count >= rate.toLong() * waitMs / 1000
        else count - edges.last >= rate.toLong() * quietMs / 1000
}

/** A microphone's own noise never reads exactly 0, so this long a run of nothing but zero samples, before any other,
 * means the phone muted the capture (Samsung's Modes and Routines when Hex isn't allowed, Android's microphone access
 * switch): the recorder starts and reports recording, but every buffer is silence. */
internal const val SILENCED_MS = 1000

/** Said instead of "No speech heard" when [Silenced] ends a dictation. */
internal const val MIC_MUTED_NOTE = "The phone muted the microphone"

/** Whether a recording has so far read only exact zeros for [SILENCED_MS], fed its samples in order (leaving out the
 * head Labs › Dictation sounds zeroes itself). Once one sample isn't 0 it never is. */
internal class Silenced(private val rate: Int = 16_000) {
    private var zeros = 0
    private var live = false
    fun block(pcm: ShortArray, from: Int, to: Int): Boolean {
        if (live) return false
        for (i in from until to) if (pcm[i].toInt() != 0) { live = true; return false }
        zeros += to - from
        return zeros >= rate * SILENCED_MS / 1000
    }
}

/** Names a dictation's decode to whisper.cpp, in this process (Home and the keyboard share the model). */
private val jobs = AtomicLong()

/** Where a dictation was made, for Labs › Diagnostics' last dictation. */
internal enum class DictationPlace { Keyboard, Home, QuickSettings, SpeechRequest, Recognizer }

/** The speech model when ✓ was tapped: loaded before the dictation, loaded while the person spoke, still loading
 * (ready [DictationTimes.modelReadyMs] after ✓), loaded by the decode itself after ✓, or not known. */
internal enum class ModelAtTick { Loaded, LoadedWhileSpeaking, Loading, LoadedAfter, Unknown }

/** [ModelAtTick] from the times (System.nanoTime) of ✓ ([tick]) and of the model's load ahead of the dictation
 * ([prepared], 0 when it never finished), whether that load read the model ([prepareLoaded]), and whether the
 * decode had to load it ([decodeLoaded]). */
internal fun modelAtTick(tick: Long, prepared: Long, prepareLoaded: Boolean, decodeLoaded: Boolean) = when {
    decodeLoaded -> ModelAtTick.LoadedAfter
    prepared == 0L -> ModelAtTick.Unknown
    prepareLoaded && tick != 0L && prepared > tick -> ModelAtTick.Loading
    prepareLoaded -> ModelAtTick.LoadedWhileSpeaking
    else -> ModelAtTick.Loaded
}

/** The last dictation that reached a speech model, for Labs › Diagnostics: durations only, never what was said or typed.
 * Times are ms after ✓; [insertedMs] is null
 * when no text went in. [timings] are whisper.cpp's (Whisper.timings; null when today's model didn't run, since the
 * faster model gives no split), [cpuMs] the process's processor time during the decode (-1: unreadable), [ran] the
 * model that wrote the text, [threads] the threads it ran on (0: not known) and [choice] the language Labs › Automatic
 * listens for the language chose (null with the lab off). */
internal class DictationTimes(val place: DictationPlace, val recordedMs: Long, val keptMs: Long, val model: ModelAtTick,
                              val modelReadyMs: Long, val tick: Boolean, val stoppedMs: Long, val decodeStartedMs: Long,
                              val decodeEndedMs: Long, val insertedMs: Long?, val cpuMs: Long, val timings: LongArray?,
                              val ran: RanOn = RanOn.Standard, val threads: Int = 0, val choice: LanguageChoice? = null)

/** Held in memory only, so it goes when Hex's process ends; Home and the keyboard share the process. */
internal val lastDictation = MutableStateFlow<DictationTimes?>(null)

// The IME calls start/finish/cancel on the main thread. One worker records, another transcribes,
// so a dictation can start while the one before is still transcribing (as desktop Hex queues
// them); results are inserted in the order they were spoken. Every posted result belongs to its
// original ticket, including failures.
internal class MicCapture(
    /** Reads Labs › Dictation sounds at each start. */
    private val context: Context,
    private val recognizer: Recognizer,
    private val place: DictationPlace,
    private val update: (SpeechPhase, String?) -> Unit,
    private val meter: (Float) -> Unit,
    /** The text, what was heard, the options it was written with, the field number [start] was given and the ticket job. */
    private val insert: (String, String, SpeechOptions, Int, Long) -> Unit,
    /** Speech began in a recording started with a [SpeechEnd] (Labs › Dictation › Speech recognizer for apps). */
    private val speaking: () -> Unit = {},
    private val preview: (String) -> Unit = {},
    private val incomplete: (Int, Long, SpeechOptions) -> Unit = { _, _, _ -> },
) {
    internal class Ticket(val options: SpeechOptions, val field: Int, val end: SpeechEnd?, val audio: Context?) {
        val job = jobs.incrementAndGet()
        var usageStartNs: Long? = null
        // Worker-owned handle. At most two seconds of audio can wait for the decoder.
        val slots = java.util.concurrent.Semaphore(50)
        var stream: DictationStream? = null
        @Volatile var streamFailed = false
        fun release() { stream?.close(); stream = null }
        @Volatile var finish = false
        fun requestFinish() {
            if (tickAt == 0L) tickAt = System.nanoTime()
            finish = true
        }
        @Volatile var cancelled = false
        /** The keyboard's field went away: its notes aren't shown in the next one. */
        var left = false
        var done = false
        var note: String? = null
        var text: String? = null
        /** What the model heard, before formatting: Labs › Learn from my fixes follows the raw words. */
        var heard: String? = null
        /** [options] in the language Labs › Automatic listens for the language chose for it, once decoded. */
        var written: SpeechOptions? = null
        // Labs › Diagnostics' last dictation: System.nanoTime of each step (0: not reached) and sample counts.
        @Volatile var tickAt = 0L
        var preparedAt = 0L
        var prepareLoaded = false
        var stoppedAt = 0L
        var recorded = 0
        var kept = 0
        var spent: SpeechModel.Spent? = null
        // Labs › Dictation sounds, as it was when the dictation started: whether it plays them, the start sound's length
        // plus START_GUARD_EXTRA_MS, whether the start sound is still to play or be dropped, when the zeroed head of the
        // recording ends (uptime ms: when the start sound played plus that guard; 0: nothing to zero), whether the start
        // sound played, when the stop sound played (uptime ms, 0: not) and whether the dictation failed (the error sound).
        var sounds = false
        var guardMs = 0L
        @Volatile var startPending = false
        @Volatile var muteEndsAt = 0L
        @Volatile var startSounded = false
        var stopSoundAt = 0L
        var failed = false
    }
    private val main = Handler(Looper.getMainLooper())
    private val recorder = Executors.newSingleThreadExecutor { Thread(it, "Hex dictation") }
    private val transcriber = Executors.newSingleThreadExecutor { Thread(it, "Hex transcription") }
    /** The dictation holding the microphone. */
    private var active: Ticket? = null
    /** Dictations that stopped recording, oldest first, until their text is inserted. */
    private val queue = TicketQueue(insert, incomplete) { ticket -> transcriber.execute { ticket.release() } }

    val insertionMs get() = queue.insertionMs

    /** Main-thread ordering only. Each recorder or decoder posts one terminal result per live ticket. */
    internal class TicketQueue(
        private val insert: (String, String, SpeechOptions, Int, Long) -> Unit,
        private val incomplete: (Int, Long, SpeechOptions) -> Unit = { _, _, _ -> },
        private val release: (Ticket) -> Unit,
    ) {
        var insertionMs = 0L
            private set
        private val pending = ArrayDeque<Ticket>()
        val oldest get() = pending.firstOrNull()
        fun hasOutstanding(active: Ticket?) = active != null || pending.isNotEmpty()
        fun enqueue(ticket: Ticket): Boolean {
            if (ticket.done || ticket.cancelled || ticket in pending) return false
            pending.addLast(ticket)
            return true
        }

        fun phaseFor(active: Ticket?, previous: SpeechPhase) = when {
            active?.finish == true -> SpeechPhase.Transcribing
            active != null -> if (previous == SpeechPhase.Opening) previous else SpeechPhase.Listening
            pending.isNotEmpty() -> SpeechPhase.Transcribing
            else -> SpeechPhase.Idle
        }
        fun leave() { pending.forEach { it.left = true } }

        fun discard(ticket: Ticket) {
            if (ticket.cancelled) return
            ticket.cancelled = true
            if (!ticket.done) release(ticket)
        }

        fun discardAll() {
            pending.forEach(::discard)
            pending.clear()
        }

        fun complete(ticket: Ticket, note: String?, text: String?, heard: String?, written: SpeechOptions?,
                     failed: Boolean, delivered: (Ticket) -> Unit): String? {
            if (ticket.cancelled || ticket.done) return null
            if (ticket !in pending) enqueue(ticket)
            ticket.done = true
            ticket.note = note
            ticket.text = text?.takeUnless { failed || it.isBlank() }
            ticket.heard = heard
            ticket.written = written
            ticket.failed = failed
            release(ticket)
            var shown: String? = null
            while (oldest?.done == true) {
                val next = pending.removeFirst()
                if (!next.left) shown = next.note ?: shown
                if (next.cancelled) continue
                next.text?.let {
                    insertionMs = next.usageStartNs?.let { start -> (System.nanoTime() - start) / 1_000_000 } ?: 0L
                    try { insert(it, next.heard.orEmpty(), next.written ?: next.options, next.field, next.job) }
                    finally { insertionMs = 0L }
                } ?: incomplete(next.field, next.job, next.written ?: next.options)
                delivered(next)
            }
            return shown
        }
    }

    /** The dictation Whisper is decoding, so discarding it stops the decode. */
    @Volatile private var decoding: Ticket? = null
    var phase = SpeechPhase.Idle
        private set
    /** A new ticket can queue behind cleanup on the single recorder worker. */
    val canStart get() = active == null
    val canEdit get() = phase == SpeechPhase.Listening && active?.left == false && queue.oldest == null

    // These are format metadata, never an AudioRecord, audio focus or a device route.
    // Resolve them on the worker before a tap, even on a cold keyboard.
    private val format by lazy {
        AudioFormat.Builder().setSampleRate(16_000).setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()
    }
    private var bufferBytes = 0
    private fun bufferSize(): Int {
        if (bufferBytes <= 0) bufferBytes = AudioRecord.getMinBufferSize(16_000,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        return bufferBytes
    }
    private var prepared = false
    fun prepareKeyboard() {
        if (prepared || place != DictationPlace.Keyboard) return
        prepared = true
        recorder.execute { runCatching { format; bufferSize() } }
        transcriber.execute { TinyAsr.available(context) }
        DictationSounds.prepare(context)
    }

    /** During insert the delivered ticket has left the queue, but phase is still awaiting publication. */
    val hasOutstanding get() = queue.hasOutstanding(active)

    /** [field]: the keyboard's number for the field it is spoken in, handed back with the text. [end]: the recording
     * also stops by itself once the speech ends (null: manual finish or discard). [audio]: the context the
     * microphone is opened with, so Android counts it for the app that asked (null: Hex's own). */
    fun start(options: SpeechOptions, field: Int = 0, end: SpeechEnd? = null, audio: Context? = null, detectLanguage: Boolean = false, measureTime: Boolean = false): Long {
        if (active != null) return 0L
        val ticket = Ticket(options, field, end, audio)
        if (measureTime) ticket.usageStartNs = System.nanoTime()
        DictationSounds.prepare(context)?.let { ticket.sounds = true; ticket.guardMs = it; ticket.startPending = true }
        active = ticket
        // The model loads while the person speaks, not after they let go.
        transcriber.execute {
            try {
                if (!ticket.cancelled) ticket.stream = DictationStream(context, ticket.options, detectLanguage) { ticket.cancelled }
            } catch (_: Exception) { ticket.streamFailed = true }
        }
        recorder.execute {
            try {
                record(ticket)
            } catch (_: SecurityException) {
                complete(ticket, "Allow the microphone in Hex", failed = true)
            } catch (_: Exception) {
                complete(ticket, "Microphone unavailable. Try again.", failed = true)
            }
        }
        // Dispatch both workers before redrawing the IME. Listening and completion
        // are posted back to this thread and cannot overtake Opening.
        publish(SpeechPhase.Opening)
        return ticket.job
    }

    /** ✓, a hold's release, or the keyboard hiding with its field still there: the recorder is asked to stop and what
     * was heard is transcribed. */
    fun finish() {
        val ticket = active ?: return
        ticket.requestFinish()
        publish(SpeechPhase.Transcribing)
    }

    /** The ✕: discards the dictation recording now, else the ones still transcribing. Earlier
     * dictations still arrive when a later one is discarded while it records. */
    fun cancelLatest() {
        val ticket = active
        if (ticket != null) {
            // Like the stop sound, only once the start sound has played.
            if (ticket.sounds && ticket.startSounded) DictationSounds.play(SoundCue.Cancel)
            queue.discard(ticket)
            active = null
            publish(current())
        } else cancel(sound = true)
    }

    /** The keyboard's field went away: a recording stops as with ✓ and is still transcribed, and nothing of it is shown
     * in the next field; [insert] gets each text with its old field number, so the keyboard keeps it rather than type it. */
    fun leave() {
        queue.leave()
        active?.let { it.left = true; finish() }
    }

    /** Nothing recording or transcribing goes in: Next keyboard, Home or the Quick Settings sheet closing. A decode in progress stops too, or the next dictation's load and decode would wait for it. */
    fun cancel(sound: Boolean = false) {
        // Labs › Dictation sounds: the cancel sound only when the person discards a dictation (✕, Cancel, Home's pages)
        // and something was discarded; Hex closing, the screen going off or a field going away discard silently.
        // A recording counts once its start sound played, like the stop sound; a transcribing one already sounded both.
        val discarded = active?.takeIf { it.startSounded } ?: queue.oldest
        if (sound && discarded?.sounds == true) DictationSounds.play(SoundCue.Cancel)
        active?.let(queue::discard)
        active = null
        queue.discardAll()
        decoding?.takeIf { it.cancelled }?.let { recognizer.abort(it.job) }
        publish(SpeechPhase.Idle)
    }

    fun close() { cancel(); recorder.shutdownNow(); transcriber.shutdown() }

    private fun current() = queue.phaseFor(active, phase)

    private fun publish(value: SpeechPhase, note: String? = null) {
        if (value != SpeechPhase.Listening) preview("")
        phase = value
        update(value, note)
    }

    /** A dictation ends: recording stopped with nothing to transcribe, or its text is ready. */
    private fun complete(ticket: Ticket, note: String? = null, text: String? = null, heard: String? = null,
                         written: SpeechOptions? = null, failed: Boolean = false) = main.post {
        if (ticket.done || ticket.cancelled) return@post
        if (active === ticket) active = null
        val shown = queue.complete(ticket, note, text, heard, written, failed) { next ->
            sound(next)
            next.spent?.let {
                val times = durations(next, it, if (next.text != null) System.nanoTime() else 0L)
                lastDictation.value = times
                // Labs › Pick the English model for this phone: numbers only, and never at a dictation's cost.
                try { recognizer.timed(times, next.options) } catch (_: Exception) {}
            }
        }
        publish(current(), shown)
    }

    /** Labs › Dictation sounds once [ticket]'s outcome is shown: the error sound for a failure, and done for text that
     * went in [DONE_AFTER_STOP_MS] or more after the stop sound. Neither plays while another dictation records, which
     * would hear it. */
    private fun sound(ticket: Ticket) {
        if (!ticket.sounds || active != null) return
        when {
            ticket.failed -> DictationSounds.play(SoundCue.Error)
            ticket.text != null && ticket.stopSoundAt != 0L &&
                SystemClock.uptimeMillis() - ticket.stopSoundAt >= DONE_AFTER_STOP_MS -> DictationSounds.play(SoundCue.Done)
        }
    }

    /** The start sound played at [at] (uptime ms), or never (null): the recorder zeroes up to its end and the guard, and
     * stops zeroing everything it reads. */
    private fun startPlayed(ticket: Ticket, at: Long?) {
        if (at != null) { ticket.muteEndsAt = at + ticket.guardMs; ticket.startSounded = true }
        ticket.startPending = false
    }

    /** [ticket]'s durations once its text went in at [inserted] (0: no text). Arithmetic only. */
    private fun durations(ticket: Ticket, spent: SpeechModel.Spent, inserted: Long): DictationTimes {
        val base = if (ticket.tickAt != 0L) ticket.tickAt else ticket.stoppedAt
        fun ms(at: Long) = (at - base) / 1_000_000
        return DictationTimes(place, ticket.recorded * 1000L / 16_000, ticket.kept * 1000L / 16_000,
            modelAtTick(ticket.tickAt, ticket.preparedAt, ticket.prepareLoaded, spent.loaded),
            if (ticket.preparedAt != 0L) ms(ticket.preparedAt) else 0,
            ticket.tickAt != 0L, ms(ticket.stoppedAt), ms(spent.startedAt), ms(spent.endedAt),
            if (inserted != 0L) ms(inserted) else null, spent.cpuMs, spent.timings, spent.ran, spent.threads, spent.choice)
    }

    /** Recording stopped with audio to transcribe: queue it behind earlier dictations. [note] goes with its text. */
    private fun transcribe(ticket: Ticket) = main.post {
        if (active !== ticket || !queue.enqueue(ticket)) return@post
        active = null
        publish(current())
        transcriber.execute {
            // Set before the check: cancel() either sees it and stops the decode, or this sees the ticket cancelled.
            decoding = ticket
            try {
                if (ticket.cancelled) return@execute
                val heard = if (ticket.streamFailed) Heard(null, "Local transcription failed")
                    else Heard(ticket.stream?.finish())
                ticket.spent = recognizer.spent(ticket.job)
                if (ticket.cancelled) return@execute
                // Labs › Automatic listens for the language: formatted and inserted in the language it was written in.
                val options = ticket.stream?.options ?: ticket.options
                when (val text = heard.text?.let { SpokenText.format(it, options) }) {
                    null -> complete(ticket, heard.note ?: "Couldn’t transcribe. Try again.", written = options, failed = true)
                    "" -> complete(ticket, "No speech heard", written = options)
                    else -> complete(ticket, heard.note, text, heard.text, options)
                }
            } catch (_: UnsatisfiedLinkError) {
                complete(ticket, "Speech model unavailable", failed = true)
            } catch (_: Exception) {
                complete(ticket, "Couldn’t transcribe. Try again.", failed = true)
            } finally {
                ticket.release()
                decoding = null
            }
        }
    }

    // Transient exclusive audio focus pauses/ducks media while listening, VOICE_RECOGNITION selects Android's
    // speech input path, and API 31 setCommunicationDevice routes connected Bluetooth HFP/BLE headsets.
    // A reusable capture block feeds an ordered, bounded queue. No audio is written to storage.
    @SuppressLint("MissingPermission")
    private fun record(ticket: Ticket) {
        if (ticket.cancelled) return
        val rate = 16_000
        val block = rate / 25
        val minBuffer = bufferSize()
        check(minBuffer > 0)
        val pcm = ShortArray(block)
        val audioManager = context.getSystemService(AudioManager::class.java)
        val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build())
            .setOnAudioFocusChangeListener {}
            .build()
        var hasFocus = false
        var routedBt = false
        val record = AudioRecord.Builder()
            .apply { ticket.audio?.let { setContext(it) } }
            .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            .setAudioFormat(format)
            // Two seconds, so the reader can fall behind while an earlier dictation transcribes.
            .setBufferSizeInBytes(maxOf(minBuffer, rate * 2 * 2)).build()
        var count = 0L
        var voiced = 0L
        val edges = SpeechEdges(rate)
        var lastUpdate = 0L
        val reads = RecorderReads(block)
        var recordingStarted = 0L
        val silence = Silenced(rate)
        var silenced = false
        var spoke = false
        reads.capture(ticket, pcm, start = opening@{
            check(record.state == AudioRecord.STATE_INITIALIZED)
            if (!ticket.cancelled && !ticket.finish) {
                hasFocus = runCatching {
                    audioManager?.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
                }.getOrDefault(false)
                val btComm = runCatching {
                    audioManager?.availableCommunicationDevices?.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                    }
                }.getOrNull()
                if (btComm != null) {
                    routedBt = runCatching { audioManager?.setCommunicationDevice(btComm) == true }.getOrDefault(false)
                    runCatching {
                        audioManager?.getDevices(AudioManager.GET_DEVICES_INPUTS)?.firstOrNull {
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                        }?.let(record::setPreferredDevice)
                    }
                }
                if (ticket.cancelled || ticket.finish || ticket.streamFailed) return@opening
                record.startRecording()
                recordingStarted = SystemClock.uptimeMillis()
                check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING)
                main.post {
                    if (active === ticket && !ticket.finish) {
                        publish(SpeechPhase.Listening)
                        // Labs › Dictation sounds: the microphone is open. What it hears of this is zeroed below.
                        // A start sound still waiting for its set is dropped once the dictation stopped or was discarded,
                        // so it never plays after the microphone closed.
                        if (ticket.sounds) DictationSounds.play(SoundCue.Start,
                            wanted = { active === ticket && !ticket.finish && !ticket.cancelled }) { at -> startPlayed(ticket, at) }
                    } else ticket.startPending = false
                }
            }
        }, read = { buffer, offset, length ->
            record.read(buffer, offset, length, AudioRecord.READ_NON_BLOCKING)
        }, now = SystemClock::elapsedRealtime, pause = Thread::sleep, consume = frame@{ n ->
            // The start sound and START_GUARD_EXTRA_MS after it are silence to Whisper (0 with the lab off).
            val muted = startMuteSamples(ticket.startPending, ticket.muteEndsAt, recordingStarted, rate)
            val skip = (muted.toLong() - count).coerceIn(0L,n.toLong()).toInt()
            pcm.fill(0,0,skip)
            if (skip < n && silence.block(pcm,skip,n)) silenced = true
            var energy = 0.0
            for (i in 0 until n) energy += pcm[i].toDouble() * pcm[i]
            val rms = sqrt(energy / n) / 32768.0
            if (rms > .004) voiced += n
            if (ticket.end != null) edges.block(count.toInt(), n, rms > .004)
            count += n
            if (!ticket.slots.tryAcquire()) { ticket.streamFailed = true; return@frame false }
            val audio = pcm.copyOf(n)
            transcriber.execute {
                try {
                    if (!ticket.cancelled && !ticket.streamFailed) {
                        val partial = ticket.stream?.push(audio, rms > .004)
                        if (partial != null) main.post {
                            if (active === ticket && !ticket.left && !ticket.cancelled && !ticket.finish &&
                                phase == SpeechPhase.Listening) preview(partial)
                        }
                    }
                } catch (_: Exception) { ticket.streamFailed = true }
                finally { audio.fill(0); ticket.slots.release() }
            }
            val end = ticket.end
            if (end != null) {
                if (!spoke && edges.first >= 0) {
                    spoke = true
                    main.post { if (active === ticket && !ticket.cancelled) speaking() }
                }
                // The speech ended: stopped as with ✓, which Diagnostics' last dictation counts it as.
                if (skip == 0 && end.reached(edges, count, n, rms)) { if (ticket.tickAt == 0L) ticket.tickAt = System.nanoTime(); return@frame false }
            }
            val now = SystemClock.elapsedRealtime()
            if (now - lastUpdate >= 75) {
                lastUpdate = now
                main.post { if (active === ticket && phase == SpeechPhase.Listening) meter(rms.toFloat()) }
            }
            !silenced
        }, stop = {
            if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop()
        }, release = record::release, restore = {
            if (routedBt) runCatching { audioManager?.clearCommunicationDevice() }
            if (hasFocus) runCatching { audioManager?.abandonAudioFocusRequest(focusRequest) }
        })
        ticket.stoppedAt = System.nanoTime()
        // Labs › Dictation sounds: the stop sound once the microphone is closed, so the recording never holds it; a
        // dictation whose start sound never played (stopped before the microphone opened) stays silent.
        if (ticket.sounds && !ticket.cancelled) main.post {
            if (ticket.startSounded && !ticket.cancelled) { ticket.stopSoundAt = SystemClock.uptimeMillis(); DictationSounds.play(SoundCue.Stop) }
        }
        reads.dispatch(ticket, silenced, voiced, count, rate,
            stop = { note, failed -> complete(ticket, note, failed = failed) },
            decode = { transcribe(ticket) })
    }
}
