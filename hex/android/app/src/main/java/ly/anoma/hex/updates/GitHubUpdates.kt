package ly.anoma.hex.updates

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.PackageInfo
import java.io.File
import java.io.InputStream
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*
import ly.anoma.hex.BuildConfig
import org.json.JSONArray

/** Only public release coordinates cross this boundary. No editor or device identifiers. */
internal object GitHubUpdates {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var checking = false
    private var nextCheck = 0L
    var available: Release? = null
        private set

    fun check(context: Context, refresh: () -> Unit) {
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        if (checking || nextCheck - now in 1..86_400_000L) return
        checking = true
        scope.launch {
            try {
                val prefs = withContext(Dispatchers.IO) { app.getSharedPreferences("updates", 0).also { it.all } }
                val last = prefs.getLong("last", 0)
                val success = prefs.getBoolean("success", false)
                val cached = Release(prefs.getString("tag", "")!!, prefs.getString("digest", "")!!, prefs.getLong("size", 0))
                available = cached.takeIf { now - last in 0..86_400_000L && it.eligible(BuildConfig.VERSION_NAME) }
                refresh()
                if (!checkDue(now, last, success)) {
                    nextCheck = last + if (success) 86_400_000L else 3_600_000L
                    return@launch
                }
                val result = withContext(Dispatchers.IO) { runCatching { latest() } }
                available = result.getOrNull()
                nextCheck = now + if (result.isSuccess) 86_400_000L else 3_600_000L
                prefs.edit().putLong("last", now).putBoolean("success", result.isSuccess)
                    .putString("tag", available?.tag).putString("digest", available?.digest)
                    .putLong("size", available?.size ?: 0L).apply()
                refresh()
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
        return selectRelease(releases, BuildConfig.VERSION_NAME)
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
    suspend fun download(app: Context, release: Release, progress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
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
