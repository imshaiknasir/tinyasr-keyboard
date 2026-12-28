package ly.anoma.hex.updates

import java.io.File
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class DownloadSessionTest {
    private val release = Release("v0.2.11", "a".repeat(64), 512)

    @Test fun sharedTransferOnlyBecomesInstallableAfterVerification() = runBlocking {
        val session = DownloadSession(this)
        val verified = CompletableDeferred<File>()
        val file = File("verified.apk")
        session.start(release) { progress ->
            progress(48)
            progress(48)
            progress(31)
            yield()
            assertEquals(Transfer.Running(release, 48), session.state.value)
            progress(100)
            verified.await()
        }
        session.start(release) { throw AssertionError("Duplicate transfer") }
        repeat(3) { yield() }
        assertEquals(Transfer.Running(release, 100), session.state.value)
        verified.complete(file)
        yield()
        assertEquals(Transfer.Ready(release, file), session.state.value)
        session.start(release) { throw AssertionError("Already verified") }
    }

    @Test fun cancellationAndFailureAllowRetry() = runBlocking {
        val session = DownloadSession(this)
        session.start(release) { progress ->
            progress(10)
            awaitCancellation()
        }
        yield()
        session.cancel()
        assertNull(session.state.value)
        session.start(release) { progress ->
            progress(100)
            error("Signature mismatch")
        }
        repeat(2) { yield() }
        assertEquals(Transfer.Failed(release), session.state.value)
        session.start(release) { File("verified.apk") }
        yield()
        assertTrue(session.state.value is Transfer.Ready)
    }
}
