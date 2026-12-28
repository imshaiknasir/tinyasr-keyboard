package ly.anoma.hex.keyboard

import android.content.SharedPreferences
import android.text.InputType
import android.view.inputmethod.EditorInfo
import java.io.File
import ly.anoma.hex.speech.Spoken
import ly.anoma.hex.typing.SpatialDecoder
import ly.anoma.hex.typing.TypingModel
import ly.anoma.hex.typing.TypingPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dictation insertion goes through the engine once. Preview text is not this path. */
class VoiceInsertTest {
    @Test fun insertDictationCommitsOnceAndPreviewHelpersDoNotTouchTheField() {
        val field = Field()
        val engine = engine(field)
        engine.insertDictation("Please bring the notebook.", "en")
        assertEquals("Please bring the notebook.", field.text.toString())
        engine.insertDictation("Please bring the notebook.", "en")
        assertEquals("Please bring the notebook. Please bring the notebook.", field.text.toString())
        val ime = File("src/main/java/ly/anoma/hex/keyboard/HexKeyboard.kt").readText()
        val bar = File("src/main/java/ly/anoma/hex/keyboard/VoiceBarView.kt").readText()
        val view = File("src/main/java/ly/anoma/hex/keyboard/KeyboardView.kt").readText()
        assertTrue(ime.contains("insert = ::commitSpeech"))
        assertTrue(ime.contains("private fun commitSpeech"))
        assertTrue(ime.contains("engine.insertDictation"))
        assertTrue(ime.contains("preview = { view?.preview(it); bar?.preview(it) }"))
        assertFalse(bar.contains("insertDictation"))
        assertFalse(view.contains("insertDictation"))
        assertTrue(view.contains("fun preview(value: String)"))
        assertTrue(bar.contains("fun preview(partial: String)"))
    }

    @Test fun productionMainHasNoVoiceBarHarness() {
        val main = File("src/main/java")
        val hits = main.walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            file.readLines().mapIndexedNotNull { index, line ->
                if (line.contains("VoiceBarViewSequence") || line.contains("runVoiceBarViewSequence"))
                    "${file.path}:${index + 1}" else null
            }
        }.toList()
        assertTrue(hits.joinToString(), hits.isEmpty())
        assertFalse(File("src/main/java/ly/anoma/hex/keyboard/VoiceBarViewSequence.kt").exists())
    }

    @Test fun countersExcludeSensitiveFieldsAndRejectedCommits() {
        var taps = 0
        val field = Field()
        val engine = engine(field) { taps++ }
        engine.type("a")
        assertEquals(1, taps)
        assertTrue(engine.insertDictation("Hello", "en"))
        field.accept = false
        assertFalse(engine.insertDictation("Rejected", "en"))
        engine.type("b")
        assertEquals(1, taps)
        field.accept = true
        for ((variation, flags) in listOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD to 0,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD to 0,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD to 0,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS to 0,
            InputType.TYPE_TEXT_VARIATION_URI to 0,
            0 to EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        )) {
            engine.startInput(EditorInfo().apply {
                inputType = InputType.TYPE_CLASS_TEXT or variation
                imeOptions = flags
            })
            assertFalse(engine.usageAllowed)
            engine.type("a")
            assertEquals(1, taps)
        }
    }

    private fun engine(field: Field, count: () -> Unit = {}) = KeyboardEngine(
        typedTap = count,
        target = field,
        feedback = TypingPreferences(MemoryPrefs()),
        layoutLanguage = { Spoken.English },
        typingLanguage = { "en" },
        loadDecoder = { SpatialDecoder(TypingModel.file(File("src/main/assets/typing/en.hextm"), "en")) },
        clock = { 1_000L },
        main = null,
    ).also {
        it.startInput(EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            initialSelStart = 0
            initialSelEnd = 0
        })
        it.configureTyping()
    }

    private class Field : KeyboardTextTarget {
        val text = StringBuilder()
        var cursor = 0
        var accept = true
        override val connected = true
        override fun before(length: Int) = text.substring(0, cursor).takeLast(length)
        override fun after(length: Int) = text.substring(cursor, minOf(text.length, cursor + length))
        override fun selected() = ""
        override fun capsMode(mask: Int) = if (cursor == 0) mask else 0
        override fun commit(text: String): Boolean {
            if (!accept) return false
            this.text.insert(cursor, text)
            cursor += text.length
            return true
        }
        override fun deleteBefore(length: Int): Boolean {
            val start = (cursor - length).coerceAtLeast(0)
            text.delete(start, cursor)
            cursor = start
            return true
        }
        override fun deleteCodePointsBefore(count: Int): Boolean {
            var index = cursor
            repeat(count) {
                if (index <= 0) return@repeat
                index = Character.offsetByCodePoints(text, index, -1)
            }
            text.delete(index, cursor)
            cursor = index
            return true
        }
        override fun beginBatch() {}
        override fun endBatch() {}
        override fun setSelection(start: Int, end: Int): Boolean {
            cursor = start.coerceIn(0, text.length)
            return true
        }
        override fun performEditorAction(id: Int) = true
        override fun defaultEditorAction() = true
        override fun sendKey(code: Int) {}
    }

    private class MemoryPrefs : SharedPreferences {
        private val values = mutableMapOf<String, Any?>()
        override fun getBoolean(key: String, fallback: Boolean) = values[key] as? Boolean ?: fallback
        override fun getString(key: String, fallback: String?) = values[key] as? String ?: fallback
        override fun edit() = object : SharedPreferences.Editor {
            private val pending = mutableMapOf<String, Any?>()
            override fun putBoolean(key: String, value: Boolean) = apply { pending[key] = value }
            override fun putString(key: String, value: String?) = apply { pending[key] = value }
            override fun putInt(key: String, value: Int) = apply { pending[key] = value }
            override fun apply() { values.putAll(pending) }
            override fun clear() = error("Unexpected clear")
            override fun remove(key: String) = error("Unexpected removal")
            override fun commit() = error("Unexpected commit")
            override fun putLong(key: String, value: Long) = error("Unexpected long")
            override fun putFloat(key: String, value: Float) = error("Unexpected float")
            override fun putStringSet(key: String, values: MutableSet<String>?) = error("Unexpected set")
        }
        override fun contains(key: String) = key in values
        override fun getAll() = values.toMutableMap()
        override fun getInt(key: String, fallback: Int) = values[key] as? Int ?: fallback
        override fun getLong(key: String, fallback: Long) = error("Unexpected long")
        override fun getFloat(key: String, fallback: Float) = error("Unexpected float")
        override fun getStringSet(key: String, fallback: MutableSet<String>?) = error("Unexpected set")
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {}
    }
}
