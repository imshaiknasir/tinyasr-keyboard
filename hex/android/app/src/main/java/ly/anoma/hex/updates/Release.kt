package ly.anoma.hex.updates

import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.security.MessageDigest

internal const val REPOSITORY = "imshaiknasir/tinyasr-keyboard"
internal const val MAX_APK = 256L * 1024 * 1024
private val tagPattern = Regex("""v(\d{1,6})\.(\d{1,6})\.(\d{1,6})(?:-debug-[a-f0-9]{7,40})?""")

internal data class Release(val tag: String, val digest: String, val size: Long) {
    val url get() = "https://github.com/$REPOSITORY/releases/download/$tag/app-debug.apk"
    val version get() = tag.substringBefore('-').removePrefix("v")

    fun eligible(installed: String): Boolean =
        tagPattern.matches(tag) && size in 1..MAX_APK && digest.matches(Regex("[0-9a-f]{64}")) &&
            compareVersion(version, installed) > 0
}

internal fun compareVersion(a: String, b: String): Int {
    val left = a.split('.').map(String::toInt)
    val right = b.split('.').map(String::toInt)
    return left.zip(right).firstOrNull { it.first != it.second }?.let { it.first.compareTo(it.second) } ?: 0
}

internal fun allowedAsset(uri: URI) = uri.scheme == "https" && uri.userInfo == null &&
    uri.port in listOf(-1, 443) && uri.host == "release-assets.githubusercontent.com"

internal fun interval(success: Boolean) = if (success) 3_600_000L else 900_000L

internal fun checkDue(now: Long, last: Long, success: Boolean): Boolean =
    last == 0L || now < last || now - last >= interval(success)

// Re-evaluate a changed manual-check result or clock within a minute. Only
// checkDue authorizes a request. Never spin while a check is in progress.
internal fun nextCheckDelay(now: Long, last: Long, success: Boolean): Long =
    if (checkDue(now, last, success)) 60_000L else minOf(60_000L, interval(success) - (now - last))

internal fun Release.copyVerified(input: InputStream, output: OutputStream,
                                  checkActive: () -> Unit, progress: (Int) -> Unit) {
    val hash = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(65536)
    var total = 0L
    while (true) {
        checkActive()
        val count = input.read(buffer)
        if (count < 0) break
        total += count
        require(total <= size)
        hash.update(buffer, 0, count)
        output.write(buffer, 0, count)
        progress((100 * total / size).toInt())
    }
    require(total == size)
    require(hash.digest().joinToString("") { "%02x".format(it) } == digest)
}
