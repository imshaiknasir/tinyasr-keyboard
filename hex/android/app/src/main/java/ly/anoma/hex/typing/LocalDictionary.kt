package ly.anoma.hex.typing

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/** An offline personal dictionary imported from a local document: plain UTF-8 lines, either one word (which maps to
 * itself) or a shortcut and its phrase separated by a tab. It lives only in [Context.getNoBackupFilesDir]; an import
 * replaces only this list, atomically, and leaves Android's personal dictionary untouched. Read it off the main thread.
 * Nothing is logged or sent anywhere. */
internal object LocalDictionary {
    /** Bumped in the typing preferences whenever [clear] or a successful [importFile] changes the list. */
    const val CHANGED = "localDictionaryRevision"
    /** The most a file may be. */
    const val MAX_BYTES = 1024 * 1024
    /** The most entries Hex keeps. */
    const val LIMIT = 5_000
    /** The longest shortcut, in UTF-16 units; [PersonalWords.replacement] reads no farther back than 64. */
    const val MAX_SHORTCUT = 64
    /** The longest phrase, in UTF-16 units. */
    const val MAX_PHRASE = 4_096

    private const val FILE = "local-dictionary.tsv"
    private val AUTHORITIES = setOf(
        "com.android.externalstorage.documents",
        "com.android.providers.downloads.documents",
    )

    /** Whether [scheme] and [authority] name one of the local system document providers this import accepts. */
    internal fun allowed(scheme: String?, authority: String?): Boolean =
        scheme.equals("content", ignoreCase = true) && authority in AUTHORITIES

    /** Imports [uri]'s words and shortcuts, replacing only the local list atomically, and returns how many entries it
     * now holds. Call off the main thread; throws on an unsupported URI, unreadable or invalid input, or a write
     * error, leaving the previous list as it was. */
    @Synchronized
    fun importFile(context: Context, uri: Uri): Int {
        if (!allowed(uri.scheme, uri.authority)) throw IllegalArgumentException("Unsupported local dictionary URI")
        val app = context.applicationContext
        val input = app.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open local dictionary")
        val bytes = input.use { readBounded(it) }
        val entries = parse(bytes)
        writeAtomically(file(app), encode(entries))
        changed(app)
        return entries.size
    }

    /** Removes only the local list and tells the keyboard to refresh; nothing else is touched. */
    @Synchronized
    fun clear(context: Context) {
        val app = context.applicationContext
        AtomicFile(file(app)).delete()
        changed(app)
    }

    /** The local list: an ordinary word maps to itself, a shortcut to its phrase. Empty when nothing was imported or
     * the file cannot be read. */
    @Synchronized
    fun read(context: Context): Map<String, String> {
        val app = context.applicationContext
        return try {
            val bytes = AtomicFile(file(app)).openRead().use { readBounded(it) }
            parse(bytes)
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /** Parses and validates [bytes]: strict UTF-8 lines, blank lines ignored, each line either a word or
     * `shortcut<TAB>phrase`, with bounds on size, entry count and field lengths. Throws on any invalid input. */
    internal fun parse(bytes: ByteArray): Map<String, String> {
        if (bytes.size > MAX_BYTES) throw IllegalArgumentException("Local dictionary is too large")
        val text = decode(bytes).removePrefix("\uFEFF")
        val entries = LinkedHashMap<String, String>()
        var count = 0
        for (line in text.lineSequence()) {
            if (line.isBlank()) continue
            val tab = line.indexOf('\t')
            if (tab >= 0 && line.indexOf('\t', tab + 1) >= 0) throw IllegalArgumentException("Invalid local dictionary line")
            val word: String
            val phrase: String
            if (tab < 0) {
                word = validWord(line.trim())
                phrase = word
            } else {
                word = validShortcut(line.substring(0, tab).trim())
                phrase = validPhrase(line.substring(tab + 1).trim())
            }
            count++
            if (count > LIMIT) throw IllegalArgumentException("Local dictionary has too many entries")
            entries[word] = phrase
        }
        if (entries.isEmpty()) throw IllegalArgumentException("Local dictionary is empty")
        return entries
    }

    private fun validWord(raw: String): String {
        val word = raw.replace('\u2019', '\'')
        if (word.length !in 2..TypingWord.MAX_LENGTH || word.lowercase().length !in 2..TypingWord.MAX_LENGTH ||
            word.any { !it.isLetter() && it != '\'' } || word.none { it.isLetter() }) {
            throw IllegalArgumentException("Invalid local dictionary word")
        }
        return word
    }

    private fun validShortcut(raw: String): String {
        val shortcut = raw.replace('\u2019', '\'')
        if (shortcut.isEmpty() || shortcut.length > MAX_SHORTCUT ||
            shortcut.any { it.isWhitespace() || it.isISOControl() }) {
            throw IllegalArgumentException("Invalid local dictionary shortcut")
        }
        return shortcut
    }

    private fun validPhrase(raw: String): String {
        if (raw.isEmpty() || raw.length > MAX_PHRASE ||
            raw.any { it.isISOControl() || it == '\u2028' || it == '\u2029' }) {
            throw IllegalArgumentException("Invalid local dictionary phrase")
        }
        return raw
    }

    private fun decode(bytes: ByteArray): String {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (error: CharacterCodingException) {
            throw IllegalArgumentException("Local dictionary is not UTF-8", error)
        }
    }

    private fun readBounded(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) return out.toByteArray()
            if (out.size() + count > MAX_BYTES) throw IOException("Local dictionary is too large")
            out.write(buffer, 0, count)
        }
    }

    private fun encode(entries: Map<String, String>): ByteArray = buildString {
        for ((key, value) in entries) {
            if (key == value && isWord(key)) append(key) else append(key).append('\t').append(value)
            append('\n')
        }
    }.toByteArray(Charsets.UTF_8)

    private fun isWord(text: String) =
        text.length in 2..TypingWord.MAX_LENGTH && text.lowercase().length in 2..TypingWord.MAX_LENGTH &&
            text.any { it.isLetter() } && text.all { it.isLetter() || it == '\'' }

    private fun writeAtomically(target: File, bytes: ByteArray) {
        val dir = target.parentFile
        if (dir != null && !dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot create local dictionary directory")
        val atomic = AtomicFile(target)
        val output = atomic.startWrite()
        try {
            output.write(bytes)
            atomic.finishWrite(output)
        } catch (error: Exception) {
            atomic.failWrite(output)
            throw error
        }
    }

    private fun file(context: Context) = File(context.applicationContext.noBackupFilesDir, FILE)

    private fun changed(context: Context) {
        val prefs = context.getSharedPreferences("typing", Context.MODE_PRIVATE)
        prefs.edit().putInt(CHANGED, prefs.getInt(CHANGED, 0) + 1).apply()
    }
}
