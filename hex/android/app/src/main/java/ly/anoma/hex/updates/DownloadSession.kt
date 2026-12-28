package ly.anoma.hex.updates

import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal sealed interface Transfer {
    val release: Release
    data class Running(override val release: Release, val percent: Int) : Transfer
    data class Ready(override val release: Release, val file: File) : Transfer
    data class Failed(override val release: Release) : Transfer
}

/** Main-thread owner shared by Settings and all keyboard windows. Never retains an editor or view. */
internal class DownloadSession(private val scope: CoroutineScope) {
    private val current = MutableStateFlow<Transfer?>(null)
    val state = current.asStateFlow()
    private var job: Job? = null

    fun start(release: Release, fetch: suspend ((Int) -> Unit) -> File) {
        if (current.value is Transfer.Running || current.value is Transfer.Ready) return
        current.value = Transfer.Running(release, 0)
        job = scope.launch {
            try {
                // The network callback runs on IO. Queue at most one UI change per percent.
                var last = 0
                val file = fetch { percent ->
                    if (percent > last) {
                        last = percent
                        launch {
                            if (current.value is Transfer.Running)
                                current.value = Transfer.Running(release, percent)
                        }
                    }
                }
                if (isActive) current.value = Transfer.Ready(release, file) else file.delete()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (isActive) current.value = Transfer.Failed(release)
            }
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        (current.value as? Transfer.Ready)?.file?.delete()
        current.value = null
    }
}
