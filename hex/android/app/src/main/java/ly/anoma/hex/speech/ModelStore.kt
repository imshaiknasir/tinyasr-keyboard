package ly.anoma.hex.speech

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/** Whether the phone's network costs nothing per byte, as Android judges it: true on most Wi-Fi, false on mobile data or a
 * metered Wi-Fi (a phone's hotspot), null with no network. */
internal fun unmeteredNetwork(context: Context): Boolean? {
    val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return null
    return connectivity.getNetworkCapabilities(connectivity.activeNetwork ?: return null)?.let(::unmetered)
}
private fun unmetered(capabilities: NetworkCapabilities) = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ||
    capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_TEMPORARILY_NOT_METERED)

/** A Wi-Fi-first download waits on a network that charges for data, unless the person chose mobile data for it. */
internal fun waitsForWifi(mobileDataChosen: Boolean, unmetered: Boolean?) = !mobileDataChosen && unmetered == false

/** A Hex screen in front of another app that must make no network request. */
internal interface OfflineScreen

/** Legacy model registry kept as inert entries for compatibility: no remote URL and no transfer. */
internal class ModelStore private constructor(private val name: String, private val size: Long, private val hash: String,
                                              private val extension: String, internal val wifiFirst: Boolean = false) {
    companion object {
        /** Inert legacy standard speech entry. */
        val small = ModelStore("speech-model", 0L, "inert", "bin", wifiFirst = true)
        /** Inert entry for Labs › Faster English dictation. */
        val english = ModelStore("parakeet-tdt_ctc-110m", 135373280L, "7dd44c74a331d788a4e5f8b16913b3feb29ced22cf5613aad0e0f6cd30516296",
            "gguf", wifiFirst = true)
    }

    enum class Problem { Connection, Server, Space }
    sealed interface State {
        data object Available : State
        data object Ready : State
        data class Retry(val problem: Problem) : State
        data class Loading(val percent: Int) : State
        /** On a network that charges for data: it starts by itself on Wi-Fi, or now with [useMobileData]. */
        data object WaitingForWifi : State
    }
    internal class Deleted : Exception()
    private val progress = MutableStateFlow<State>(State.Available)
    val state = progress.asStateFlow()
    private var running = false
    private var waiting = false
    /** Bumped by [delete], so a transfer in progress stops and leaves nothing behind. */
    @Volatile private var generation = 0
    /** The [generation] of the last transfer started: one stopping after [delete] cleans up only while no newer one began. */
    private var transferring = -1
    /** The installed file's name, after its SHA-256. */
    internal val fileName get() = "$name-$hash.$extension"
    private fun partIn(dir: File) = File(dir, "$name-$hash.part")
    fun installed(context: Context) = installedIn(context.noBackupFilesDir)
    internal fun installedIn(dir: File) = File(dir, fileName).takeIf { it.isFile && it.length() == size }
    /** The download's size, said before it starts. */
    val megabytes get() = ((size + 500_000) / 1_000_000).toInt()
    /** The file checked against its SHA-256 in this process, so it is hashed once, not at every check. */
    @Volatile private var checked: File? = null

    /** [installed], once its contents match the pinned SHA-256 (hashed the first time in each process, on the caller's
     * thread). A file that doesn't is deleted, so its row offers the download again. */
    fun verified(context: Context) = verifiedIn(context.noBackupFilesDir)
    internal fun verifiedIn(dir: File): File? {
        val file = installedIn(dir) ?: return null
        if (checked == file) return file
        val digest = MessageDigest.getInstance("SHA-256")
        val ok = runCatching { file.inputStream().use { input -> pump(input) { buffer, count -> digest.update(buffer, 0, count) } } }.isSuccess &&
            digest.digest().joinToString("") { "%02x".format(it) } == hash
        if (ok) { checked = file; return file }
        synchronized(this) { file.delete(); if (!running) progress.value = State.Available }
        return null
    }

    /** Removes the file and any partial download, stopping a transfer in progress; [state] is Available again. */
    @Synchronized fun delete(context: Context) {
        deleteIn(context.applicationContext.noBackupFilesDir)
    }
    @Synchronized internal fun deleteIn(dir: File) {
        generation++
        // A transfer in progress no longer counts: one asked for now starts at once, and the old one stops at its next
        // touch of the part file ([owned]), so it never touches the new one's.
        running = false
        waiting = false
        checked = null
        File(dir, fileName).delete(); partIn(dir).delete()
        progress.value = State.Available
    }
    /** Whether a transfer of the current generation runs. */
    internal val downloading: Boolean
        @Synchronized get() = running

    /** Marks a transfer started, returning the [generation] it belongs to. */
    @Synchronized internal fun begin(): Int {
        running = true; waiting = false
        transferring = generation
        return generation
    }

    /** Runs [action] on the part file only while [mine] is still the current download, checked under the same lock as
     * [delete]: a transfer it stopped throws [Deleted] here instead, so it never deletes, truncates or writes a newer
     * download's part file. */
    internal fun <T> owned(mine: Int, action: () -> T): T = synchronized(this) {
        if (generation != mine) throw Deleted()
        action()
    }

    /** Whether a transfer of [mine] that just ended was stopped by [delete]. Its own end frees the store; a stopped one
     * clears whatever it wrote last, unless a download asked for since owns the files and the state now. */
    @Synchronized internal fun endedStopped(mine: Int, dir: File): Boolean {
        if (generation == mine) { running = false; return false }
        if (transferring == mine && !waiting) { partIn(dir).delete(); File(dir, fileName).delete(); progress.value = State.Available }
        return true
    }

    /** The person's choice to download on mobile data. Transfers are disabled, so this only refreshes the state. */
    @Synchronized fun useMobileData(context: Context) = download(context)

    @Synchronized fun refresh(context: Context) {
        val app = context.applicationContext
        progress.value = if (installed(app) != null) State.Ready else State.Available
    }

    /** Whether a start would be allowed on the network's policy. Transfers themselves are disabled. */
    internal fun startsNow(mobileDataChosen: Boolean, unmetered: Boolean?) = !wifiFirst || !waitsForWifi(mobileDataChosen, unmetered)

    /** Inert: never starts a connection or writes a file. */
    @Synchronized fun download(context: Context) {
        val app = context.applicationContext
        progress.value = if (installed(app) != null) State.Ready else State.Available
    }

    private inline fun pump(input: InputStream, each: (ByteArray, Int) -> Unit) {
        val buffer = ByteArray(128 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count == -1) break
            each(buffer, count)
        }
    }
}
