package ly.anoma.hex.updates

import org.junit.Assert.*
import org.junit.Test
import java.net.URI

class ReleaseTest {
    private val apk = Release("v0.2.10-debug-39ac29b", "a".repeat(64), 130000000)

    @Test fun continuousUseWakesAtTheDeadlineWithoutBusyPolling() {
        assertEquals(60_000L, nextCheckDelay(0, 0, false))
        assertEquals(3L, nextCheckDelay(3_599_998, 1, true))
        assertEquals(2L, nextCheckDelay(899_999, 1, false))
        assertEquals(60_000L, nextCheckDelay(3_600_001, 1, true))
    }

    @Test fun publishedChannelUsesNumericVersions() {
        assertTrue(apk.eligible("0.2.9"))
        assertTrue(apk.copy(tag = "v1.0.0").eligible("0.99.99"))
        assertFalse(apk.eligible("0.2.10"))
        assertFalse(apk.eligible("0.3.0"))
        assertEquals("https://github.com/imshaiknasir/tinyasr-keyboard/releases/download/v0.2.10-debug-39ac29b/app-debug.apk", apk.url)
    }

    @Test fun rejectUnsafeAssets() {
        for (tag in listOf("../v1.0.0", "v1.0", "v2.0.0-beta", "v1.0.0-debug-abc/def", "v99999999999.0.0"))
            assertFalse(apk.copy(tag = tag).eligible("0.2.5"))
        assertFalse(apk.copy(digest = "").eligible("0.2.5"))
        assertFalse(apk.copy(size = MAX_APK + 1).eligible("0.2.5"))
        assertFalse(apk.copy(size = 0).eligible("0.2.5"))
        val host = "release-assets.githubusercontent.com"
        assertTrue(allowedAsset(URI("https://$host/release")))
        for (url in listOf("http://$host", "https://$host.evil.example", "https://$host@evil.example", "https://$host:8080"))
            assertFalse(allowedAsset(URI(url)))
    }

    @Test fun throttleChecksAcrossKeyboardSessions() {
        assertTrue(checkDue(100, 0, false))
        assertFalse(checkDue(3_600_000, 1, true))
        assertTrue(checkDue(3_600_001, 1, true))
        assertFalse(checkDue(900_000, 1, false))
        assertTrue(checkDue(900_001, 1, false))
        assertTrue(checkDue(10, 100, true))
    }

    @Test fun transferRejectsTruncationOverflowAndTampering() {
        val release = apk.copy(size = 3, digest = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
        fun transfer(body: String): Int {
            var percent = 0
            release.copyVerified(body.byteInputStream(), java.io.ByteArrayOutputStream(), {}) { percent = it }
            return percent
        }
        assertEquals(100, transfer("abc"))
        for (body in listOf("ab", "abcd", "abd"))
            assertThrows(IllegalArgumentException::class.java) { transfer(body) }
    }
}
