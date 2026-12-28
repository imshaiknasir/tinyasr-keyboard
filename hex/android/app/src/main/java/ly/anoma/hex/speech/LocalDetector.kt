package ly.anoma.hex.speech

import android.content.Context
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

internal object LocalDetector {
    private val worker = Executors.newSingleThreadExecutor()
    private val busy = AtomicBoolean()
    private var mapped: ByteBuffer? = null
    private external fun predict(model: ByteBuffer, audio: ShortArray): FloatArray?

    // Asset-only mapping. Do not accept user-provided or remote model paths.
    @Synchronized internal fun scores(context: Context, audio: ShortArray): FloatArray? {
        val model = mapped ?: context.assets.openFd("lid.ort").use { fd ->
            fd.createInputStream().use { input ->
                val data = input.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.length)
                val sha = MessageDigest.getInstance("SHA-256")
                sha.update(data.duplicate())
                check(sha.digest().joinToString("") { "%02x".format(it) } ==
                    "4af068571f312c6b011d925872b9d83d7dc7d92cf1a8014a90becac21f6eaab4")
                System.loadLibrary("hexlid")
                data.also { mapped = it }
            }
        }
        return predict(model, audio)
    }

    fun submit(context: Context, audio: ShortArray, done: (FloatArray?) -> Unit) {
        if (!busy.compareAndSet(false, true)) {
            audio.fill(0)
            done(null)
            return
        }
        val app = context.applicationContext
        worker.execute {
            val result = try { scores(app, audio) }
                catch (_: Exception) { null }
                catch (_: LinkageError) { null }
                finally { audio.fill(0); busy.set(false) }
            done(result)
        }
    }
}
