package ly.anoma.hex

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import ly.anoma.hex.updates.GitHubUpdates
import ly.anoma.hex.updates.UpdateActivity
import ly.anoma.hex.updates.Transfer

@Composable
internal fun BackupPage(restored: () -> Unit) {
    val app = LocalContext.current.applicationContext
    val backup = remember { PreferenceBackup(app) }
    val scope = rememberCoroutineScope()
    var plan by remember { mutableStateOf<PreferenceBackup.Plan?>(null) }
    var message by remember { mutableStateOf("") }
    var manual by remember { mutableStateOf<String?>(null) }
    var readOnly by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    fun transfer(uri: Uri, export: Boolean) {
        if (uri.scheme != "content") { message = "Choose a local document."; return }
        busy = true
        scope.launch {
            try {
                val pending = withContext(Dispatchers.IO) {
                    if (export) {
                        requireNotNull(app.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use {
                            it.write(backup.export())
                        }
                        null
                    } else requireNotNull(app.contentResolver.openInputStream(uri)).use(backup::prepare)
                }
                message = when {
                    pending == null -> "Settings exported."
                    pending.changes.isEmpty() -> "These settings already match."
                    else -> { plan = pending; "" }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = if (export) "Couldn’t save the file. Try another location."
                    else "Nothing imported. Check setting names, values, JSON format and the 32 KB limit."
            } finally { busy = false }
        }
    }
    val save = rememberLauncherForActivityResult(StartActivityForResult()) {
        if (it.resultCode == android.app.Activity.RESULT_OK) it.data?.data?.let { uri -> transfer(uri, true) }
    }
    val load = rememberLauncherForActivityResult(StartActivityForResult()) {
        if (it.resultCode == android.app.Activity.RESULT_OK) it.data?.data?.let { uri -> transfer(uri, false) }
    }
    fun pick(export: Boolean) {
        val intent = Intent(if (export) Intent.ACTION_CREATE_DOCUMENT else Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType(if (export) "application/json" else "*/*")
            .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
        if (export) intent.putExtra(Intent.EXTRA_TITLE, "Hex-settings.json")
        try { (if (export) save else load).launch(intent) }
        catch (_: ActivityNotFoundException) {
            readOnly = export
            manual = if (export) backup.export() else ""
            message = ""
        }
    }
    NoteCard("Save layout, typing, appearance and dictation settings. Private text, clipboard history, learning, signatures, permissions and privacy opt-ins stay out of backups.")
    Spacer(Modifier.height(12.dp))
    if (!busy) SettingsGroup {
        ActionRow("Export JSON") { pick(true) }
        GroupDivider()
        ActionRow("Import JSON") { pick(false) }
    }
    if (busy) CircularProgressIndicator()
    if (message.isNotEmpty()) Text(message, Modifier.padding(vertical = 12.dp))
    SectionLabel("Custom settings")
    NoteCard("Edit an exported file or include just the settings you want. Omitted settings stay unchanged.\n\n{\"theme\": \"dark\", \"swipe\": true}")
    manual?.let { json ->
        AlertDialog(onDismissRequest = { manual = null },
            title = { Text(if (readOnly) "Copy settings JSON" else "Paste settings JSON") },
            text = {
                Column {
                    Text("No document picker found on this device.")
                    if (readOnly) SelectionContainer { Text(json, Modifier.verticalScroll(rememberScrollState())) }
                    else OutlinedTextField(json, { if (it.length <= 32768) manual = it }, maxLines = 8)
                }
            },
            dismissButton = { TextButton(onClick = { manual = null }) { Text("Close") } },
            confirmButton = {
                if (!readOnly) TextButton(onClick = {
                    val pending = runCatching { backup.prepare(json.byteInputStream()) }.getOrNull()
                    manual = null
                    message = when {
                        pending == null -> "Invalid JSON or unsupported settings. Nothing imported."
                        pending.changes.isEmpty() -> "These settings already match."
                        else -> { plan = pending; "" }
                    }
                }) { Text("Review") }
            })
    }
    plan?.let { pending ->
        AlertDialog(onDismissRequest = { plan = null },
            title = { Text("Apply changes (${pending.changes.size})?") },
            text = { Text(pending.changes.keys.joinToString("\n"), Modifier.verticalScroll(rememberScrollState())) },
            dismissButton = { TextButton(onClick = { plan = null }) { Text("Cancel") } },
            confirmButton = { TextButton(onClick = {
                pending.applyChanges()
                plan = null
                message = "Settings imported."
                restored()
            }) { Text("Apply") } })
    }
}

@Composable
internal fun UpdatesPage(openHistory: () -> Unit) {
    val context = LocalContext.current
    val updates = GitHubUpdates
    val latest by updates.latestRelease.collectAsState()
    val transfer by updates.session.state.collectAsState()
    val last = updates.lastAttempt
    val checked = if (last == 0L) "Never" else java.text.DateFormat.getDateTimeInstance(
        java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(last))
    val status = when {
        updates.checking -> "Checking…"
        !updates.success -> "Couldn’t check GitHub. Try again."
        updates.available != null -> "Update available"
        else -> "You’re up to date."
    }
    NoteCard("Installed    ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})\nLatest known    ${latest?.version ?: "Unknown"}\nLast check    $checked\n\n$status")
    Spacer(Modifier.height(12.dp))
    SettingsGroup {
        (transfer?.release ?: updates.available)?.let { release ->
            val action = when (val active = transfer) {
                is Transfer.Ready -> "Install ${release.version}"
                is Transfer.Failed -> "Download failed · Review and retry"
                is Transfer.Running -> if (active.percent == 100) "Verifying update…" else "Downloading · ${active.percent}%"
                null -> "Update to ${release.version}"
            }
            ActionRow(action) { context.startActivity(Intent(context, UpdateActivity::class.java)) }
            GroupDivider()
        }
        if (!updates.checking) {
            ActionRow("Check for updates") { updates.check(context, force = true) }
            GroupDivider()
        }
        ActionRow("What’s new") { openHistory() }
    }
    Spacer(Modifier.height(12.dp))
    NoteCard("Hex+ checks GitHub hourly when you open Settings or use the keyboard outside password fields. Downloads start only when you tap Update.")
}

@Composable
internal fun ReleaseHistory(popup: Boolean, history: () -> Unit = {}) {
    val app = LocalContext.current.applicationContext
    val pages = remember {
        runCatching { app.assets.open("history.txt").bufferedReader().use { it.readText() }.split("\n\n").take(10) }
            .getOrDefault(emptyList())
    }
    val version = BuildConfig.VERSION_NAME
    if (!popup) {
        if (pages.isEmpty()) NoteCard("Release notes unavailable for this build.")
        pages.forEachIndexed { index, page ->
            SectionLabel(if (index == 0) version else page.substringBefore('\n'))
            Text(if (index == 0) page else page.substringAfter('\n'), color = MaterialTheme.colorScheme.onSurface)
        }
        return
    }
    val prefs = remember { app.getSharedPreferences("updates", 0) }
    var show by remember { mutableStateOf(pages.isNotEmpty() && prefs.getString("seen", null) != version &&
        app.packageManager.getPackageInfo(app.packageName, 0).let { it.lastUpdateTime > it.firstInstallTime }) }
    fun dismiss() { show = false; prefs.edit().putString("seen", version).apply() }
    if (show) AlertDialog(onDismissRequest = ::dismiss, title = { Text("What’s new in $version") },
        text = { Text(pages.first(), Modifier.verticalScroll(rememberScrollState())) },
        dismissButton = { TextButton(onClick = { dismiss(); history() }) { Text("View history") } },
        confirmButton = { TextButton(onClick = ::dismiss) { Text("Done") } })
}
