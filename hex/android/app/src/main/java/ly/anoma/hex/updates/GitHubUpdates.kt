package ly.anoma.hex.updates

import android.content.Context
import androidx.compose.runtime.*
import android.content.pm.PackageManager
import android.content.pm.PackageInfo
import java.io.File
import java.io.InputStream
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import ly.anoma.hex.BuildConfig
import org.json.JSONArray

/** Only public release coordinates cross this boundary. No editor or device identifiers. */
internal object GitHubUpdates {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val session = DownloadSession(scope)
    fun startDownload(context: Context, release: Release) {
        if (context.packageName != "ly.anoma.hex.local") return
        val app = context.applicationContext
        session.start(release) { progress -> download(app, release, progress) }
    }

    var checking by mutableStateOf(false)
        private set
    var lastAttempt by mutableStateOf(0L)
        private set
    var success by mutableStateOf(false)
        private set
    // Both Settings and attached IME windows observe cached and freshly discovered releases.
    private val releases = MutableStateFlow<Release?>(null)
    val latestRelease = releases.asStateFlow()
    val available get() = releases.value?.takeIf { it.eligible(BuildConfig.VERSION_NAME) }

    fun nextWakeDelay() = nextCheckDelay(System.currentTimeMillis(), lastAttempt, success)

    fun check(context: Context, force: Boolean = false) {
        if (context.packageName != "ly.anoma.hex.local" || checking) return
        val now = System.currentTimeMillis()
        if (!force && !checkDue(now, lastAttempt, success)) return
        val app = context.applicationContext
        checking = true
        scope.launch {
            try {
                val prefs = withContext(Dispatchers.IO) { app.getSharedPreferences("updates", 0).also { it.all } }
                lastAttempt = prefs.getLong("last", 0)
                success = prefs.getBoolean("success", false)
                val cached = Release(prefs.getString("tag", "").orEmpty(), prefs.getString("digest", "").orEmpty(), prefs.getLong("size", 0))
                releases.value = cached.takeIf { it.eligible("0.0.0") }
                if (!force && (!success || releases.value != null) && !checkDue(now, lastAttempt, success)) return@launch
                val result = withContext(Dispatchers.IO) { runCatching { requireNotNull(latest()) } }
                lastAttempt = now
                success = result.isSuccess
                val edit = prefs.edit().putLong("last", now).putBoolean("success", success)
                result.onSuccess {
                    releases.value = it
                    edit.putString("tag", it.tag).putString("digest", it.digest).putLong("size", it.size)
                }
                edit.apply()
            } finally {
                checking = false
            }
        }
    }

    private fun latest(): Release? {
        val releases = get(URI("https://api.github.com/repos/$REPOSITORY/releases?per_page=20")) { stream ->
            val bytes = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                require(bytes.size() + count <= 2_000_000)
                bytes.write(buffer, 0, count)
            }
            JSONArray(bytes.toString("UTF-8"))
        }
        return selectRelease(releases, "0.0.0")
    }

    internal fun selectRelease(releases: JSONArray, installed: String): Release? {
        val candidates = mutableListOf<Release>()
        for (i in 0 until releases.length()) {
            val item = releases.getJSONObject(i)
            if (item.getBoolean("draft")) continue
            val assets = item.getJSONArray("assets")
            for (k in 0 until assets.length()) {
                val asset = assets.getJSONObject(k)
                if (asset.optString("name") != "app-debug.apk" || asset.optString("state") != "uploaded") continue
                val digest = asset.optString("digest")
                if (!digest.startsWith("sha256:")) continue
                val release = Release(item.getString("tag_name"), digest.removePrefix("sha256:"), asset.getLong("size"))
                if (release.eligible(installed) && asset.optString("browser_download_url") == release.url)
                    candidates.add(release)
            }
        }
        return candidates.maxWithOrNull { a, b -> compareVersion(a.version, b.version) }
    }

    private fun <T> get(uri: URI, redirect: Boolean = false, read: (InputStream) -> T): T {
        val connection = uri.toURL().openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 10_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("User-Agent", "HexPlus-Updater")
            connection.setRequestProperty("Accept-Encoding", "identity")
            val status = connection.responseCode
            if (redirect && status in listOf(301, 302, 303, 307, 308)) {
                val target = URI(connection.getHeaderField("Location"))
                require(allowedAsset(target))
                return get(target, false, read)
            }
            require(status == 200)
            return connection.inputStream.use(read)
        } finally {
            connection.disconnect()
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun download(app: Context, release: Release, progress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
        require(release.eligible(BuildConfig.VERSION_NAME))
        val dir = File(app.cacheDir, "updates").apply { mkdirs() }
        // Discard leftovers from interrupted downloads and completed installs.
        dir.listFiles()?.filter { it.extension == "apk" && System.currentTimeMillis() - it.lastModified() > 86_400_000L }
            ?.forEach { it.delete() }
        val file = File.createTempFile("hex-", ".apk", dir)
        try {
            get(URI(release.url), true) { input ->
                file.outputStream().use { output ->
                    release.copyVerified(input, output, { ensureActive() }, progress)
                }
            }
            val pm = app.packageManager
            val installed = pm.getPackageInfo(app.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            verifyPackage(pm, installed, file, release)
            file
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    @Suppress("DEPRECATION")
    internal fun verifyPackage(pm: PackageManager, installed: PackageInfo, file: File, release: Release) {
        val apk = requireNotNull(pm.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNING_CERTIFICATES))
        require(apk.packageName == installed.packageName && apk.longVersionCode > installed.longVersionCode &&
            apk.versionName == release.version)
        val signers = requireNotNull(installed.signingInfo).apkContentsSigners.toSet()
        require(signers.isNotEmpty() && requireNotNull(apk.signingInfo).apkContentsSigners.toSet() == signers)
    }
}
