package ly.anoma.hex.updates

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.*

// commit waits for earlier apply writes. Keep the same private stores across Android package replacement.
internal suspend fun flushPreferencesForUpdate(context: Context): Boolean = withContext(Dispatchers.IO) {
    listOf("typing", "speech").all { name ->
        context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().commit()
    }
}

/** Opened only by an explicit tap. The system installer owns user consent and replacement. */
class UpdateActivity : ComponentActivity() {
    private val session = GitHubUpdates.session

    private var resumed by mutableStateOf(false)

    private var offered by mutableStateOf(false)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // A fresh tap on Install may return to an existing task after an installer dismissal.
        offered = false
    }

    override fun onResume() {
        super.onResume()
        resumed = true
    }

    override fun onPause() {
        resumed = false
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("offered", offered)
        super.onSaveInstanceState(outState)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        offered = savedInstanceState?.getBoolean("offered") == true
        val release = session.state.value?.release ?: GitHubUpdates.available ?: return finish()
        if (session.state.value == null) {
            if (savedInstanceState != null) return finish()
            GitHubUpdates.startDownload(this, release)
        }
        setContent {
            val state by session.state.collectAsState()
            val transfer = state ?: return@setContent
            val file = (transfer as? Transfer.Ready)?.file
            var installerError by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            var saving by remember { mutableStateOf(false) }
            var saveError by remember { mutableStateOf(false) }
            suspend fun install(apk: File) {
                if (saving) return
                saving = true
                try {
                    saveError = !flushPreferencesForUpdate(applicationContext)
                } finally { saving = false }
                if (saveError || !resumed || isFinishing || isDestroyed) return
                try {
                    val uri = FileProvider.getUriForFile(this, "$packageName.updates", apk)
                    offered = true
                    startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                } catch (_: RuntimeException) {
                    installerError = true
                }
            }
            LaunchedEffect(file, resumed, offered) {
                if (resumed && file != null && !offered) {
                    install(file)
                }
            }
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(28.dp), verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Hex+ ${transfer.release.version}", style = MaterialTheme.typography.headlineMedium)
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
                            transfer is Transfer.Failed -> {
                                Text("Couldn’t download or verify the update. Your installed version is unchanged.")
                                Button(onClick = { GitHubUpdates.startDownload(applicationContext, GitHubUpdates.available ?: transfer.release) }) { Text("Retry") }
                            }
                            transfer is Transfer.Running -> {
                                val percent = transfer.percent
                                Text(if (percent == 100) "Verifying update…" else "Downloading from GitHub · $percent%")
                                CircularProgressIndicator(progress = { percent / 100f }, modifier = Modifier.padding(16.dp))
                            }
                        }
                        TextButton(onClick = { finish() }) {
                            Text(if (transfer is Transfer.Running) "Continue in keyboard" else "Close")
                        }
                        if (transfer !is Transfer.Failed) TextButton(enabled = !saving, onClick = {
                            session.cancel()
                            finish()
                        }) { Text(if (file != null) "Discard download" else "Cancel download") }
                    }
                }
            }
        }
    }
}
