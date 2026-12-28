package ly.anoma.hex.updates

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

internal class UpdateDownload(app: Application) : AndroidViewModel(app) {
    val progress = MutableStateFlow(0)
    var ready by mutableStateOf<File?>(null)
    var failed by mutableStateOf(false)
    private var job: Job? = null

    override fun onCleared() {
        ready?.delete()
    }

    fun start(release: Release) {
        if (job?.isActive == true || ready != null) return
        failed = false
        progress.value = 0
        job = viewModelScope.launch {
            try {
                ready = GitHubUpdates.download(getApplication(), release) { progress.value = it }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            }
        }
    }
}

// commit waits for earlier apply writes. Keep the same private stores across Android package replacement.
internal suspend fun flushPreferencesForUpdate(context: Context): Boolean = withContext(Dispatchers.IO) {
    listOf("typing", "speech").all { name ->
        context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().commit()
    }
}

/** Opened only by an explicit tap. The system installer owns user consent and replacement. */
class UpdateActivity : ComponentActivity() {
    private val model by viewModels<UpdateDownload>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val release = GitHubUpdates.available ?: return finish()
        if (savedInstanceState == null) model.start(release)
        setContent {
            val percent by model.progress.collectAsState()
            val file = model.ready
            var installerError by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            var saving by remember { mutableStateOf(false) }
            var saveError by remember { mutableStateOf(false) }
            suspend fun install(apk: File) {
                if (saving) return
                saving = true
                saveError = !flushPreferencesForUpdate(applicationContext)
                saving = false
                if (saveError || isFinishing || isDestroyed) return
                try {
                    val uri = FileProvider.getUriForFile(this, "$packageName.updates", apk)
                    startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                } catch (_: RuntimeException) {
                    installerError = true
                }
            }
            var offered by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(file) {
                if (file != null && !offered) {
                    offered = true
                    install(file)
                }
            }
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(28.dp), verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Hex+ ${release.version}", style = MaterialTheme.typography.headlineMedium)
                        Spacer(Modifier.height(20.dp))
                        when {
                            file != null -> {
                                Text(when {
                                    saveError -> "Couldn’t save your settings. Try again before installing."
                                    installerError -> "Couldn’t open the Android installer."
                                    saving -> "Saving your settings…"
                                    else -> "Update verified. Your settings will be kept."
                                })
                                Button(enabled = !saving, onClick = { scope.launch { install(file) } }) { Text("Install") }
                            }
                            model.failed -> {
                                Text("Couldn’t download or verify the update. Your installed version is unchanged.")
                                Button(onClick = { model.start(release) }) { Text("Retry") }
                            }
                            else -> {
                                Text(if (percent == 100) "Verifying update…" else "Downloading from GitHub · $percent%")
                                LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.padding(16.dp))
                            }
                        }
                        TextButton(onClick = { finish() }) { Text(if (file == null && !model.failed) "Cancel" else "Close") }
                    }
                }
            }
        }
    }
}
