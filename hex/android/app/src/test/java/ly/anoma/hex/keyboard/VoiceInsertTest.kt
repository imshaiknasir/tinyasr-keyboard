package ly.anoma.hex.keyboard

import android.content.SharedPreferences
import android.text.InputType
import android.view.inputmethod.EditorInfo
import java.io.File
import ly.anoma.hex.speech.Spoken
import ly.anoma.hex.speech.SpokenText
import ly.anoma.hex.speech.HinglishRomanizer
import ly.anoma.hex.speech.MicCapture
import ly.anoma.hex.speech.SpeechOptions
import ly.anoma.hex.speech.Style
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.typing.KeyGrid
import ly.anoma.hex.typing.KeyPoint
import ly.anoma.hex.typing.SpatialDecoder
import ly.anoma.hex.typing.TypingModel
import ly.anoma.hex.typing.TypingPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dictation insertion goes through the engine once. Preview text is not this path. */
class VoiceInsertTest {
    @Test fun romanDraftEditSurvivesFinalAndInsertsOnceAtExistingCaret() {
        val target = Field().apply { text.append("prior text") }
        val engine = engine(target)
        val options = SpeechOptions(Style.Polished, DictationLanguage.Hinglish, true, false)
        val review = VoiceReviewController()
        val model = VoiceDraftModel()
        review.begin(1, 7L, options, review = true)
        model.partial(HinglishRomanizer.display("Hello, मैं क्या", options))
        model.beginEditing()
        model.syncWidget("Hi, mai kya", 2, 2)
        model.updateRecognizer(HinglishRomanizer.display("Hello, मैं क्या करता", options))
        val raw = "Hello, मैं क्या करता हूँ?"
        val final = SpokenText.format(raw, options)
        assertEquals("Hello, mai kya karta hoon?", final)
        assertEquals(FinalDisposition.APPLIED, review.onFinal(1, 7L, raw, options, 10, final, true, false, true, true))
        val input = object : DraftInput {
            override fun type(value: String) = model.type(value)
            override fun delete() = model.delete()
        }
        assertTrue(review.show(model, 1, true, false, true, engine, input) {})
        assertEquals("Hi, mai kya karta hoon?", model.displayText)
        assertEquals(0, target.mutations)
        val owner = review.currentOwner()!!
        fun insert(secure: Boolean) = review.insert(owner, model,
            { DraftDestination(1, true, secure, true, true) }, {}, review::discard) { text, candidate, _ ->
            assertEquals(raw, candidate.heard)
            engine.insertDictation(text, "hi")
        }
        insert(true)
        assertEquals(0, target.mutations)
        insert(false)
        insert(false)
        assertEquals(1, target.mutations)
        assertEquals("Hi, mai kya karta hoon? prior text", target.text.toString())
    }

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

    @Test fun orderedDeliveryHiddenReviewAndSameViewReshowKeepKeysLocalUntilExplicitInsert() {
        for (failure in listOf(false, true)) {
            val editor = Field()
            val engine = engine(editor)
            val fields = DictationField().apply { started("app") }
            val field = fields.current
            val reviews = VoiceReviewController()
            val model = VoiceDraftModel()
            val options = SpeechOptions(Style.Verbatim, DictationLanguage.English, false, false, learnFixes = true)
            val ticket = MicCapture.Ticket(options, field, null, null)
            val input = object : DraftInput {
                override fun type(value: String) = model.type(value)
                override fun delete() = model.delete()
            }
            reviews.begin(field, ticket.job, options, review = false)
            model.partial("call Anna")
            assertFalse(reviews.edit(field + 1, options))
            assertTrue(reviews.edit(field, options))
            model.beginEditing()
            model.syncWidget("call Ana", 8, 8)
            engine.editDraft(input)
            val queue = MicCapture.TicketQueue({ text, heard, actual, id, job ->
                assertEquals(FinalDisposition.RETAINED, reviews.onFinal(id, job, heard, actual, 12, text,
                    fields.takes(id, true, false), false, false, false))
            }, { id, job, actual ->
                assertEquals(FinalDisposition.APPLIED, reviews.onIncomplete(id, job, actual,
                    fields.takes(id, true, false), model))
            }) {}
            queue.enqueue(ticket)
            reviews.detach()
            engine.leave()
            assertTrue(engine.draftInput == null)
            queue.complete(ticket, null, if (failure) null else "Call Anna today.", "call Anna today",
                options, failure) {}
            queue.complete(ticket, null, "overwrite", "overwrite", options, false) { error("replay") }
            assertEquals(failure, model.incomplete)
            assertEquals(failure, model.ready)
            assertEquals(FinalDisposition.IGNORED, reviews.onFinal(field, ticket.job, "other", options,
                9, "other", true, false, true, true))
            val expected = if (failure) "call Ana" else "call Ana today."
            var renders = 0
            fun show() = reviews.show(model, field, true, false, true, engine, input) { renders++ }
            assertTrue(show())
            assertEquals(expected, model.displayText)
            val old = reviews.currentOwner()!!
            reviews.detach()
            engine.leave()
            assertFalse(reviews.show(model, field, true, true, true, engine, input) { error("secure") })
            assertTrue(show())
            assertEquals(2, renders)
            assertTrue(engine.draftInput === input)
            val grid = KeyGrid(mapOf('x' to KeyPoint(2.0, 2.0)), 4.0, 4.0)
            engine.letter("x", 2.0, 2.0, grid)
            assertTrue(model.displayText.contains("x"))
            engine.delete()
            engine.enter()
            assertTrue(model.displayText.contains("\n"))
            engine.delete()
            assertEquals(expected, model.displayText)
            assertEquals(0, editor.mutations)
            val safe = { DraftDestination(field, true, false, true, true) }
            val owner = reviews.currentOwner()!!
            fun stale(action: DraftOwner) = reviews.insert(action, model, safe, { error("stale sync") },
                reviews::discard) { _, _, _ -> error("stale commit") }
            stale(old)
            var attempts = 0
            fun insert() = reviews.insert(owner, model, safe, {}, reviews::discard) { text, candidate, learn ->
                stale(owner)
                attempts++
                assertEquals(!failure, learn)
                assertEquals(!failure, candidate.options.learnFixes)
                if (failure) assertEquals("", candidate.heard)
                engine.insertDictation(text, "en", heard = candidate.heard, learn = learn)
            }
            editor.accept = false
            insert()
            assertTrue(reviews.reviewing)
            editor.accept = true
            insert()
            insert()
            assertEquals(2, attempts)
            assertEquals(expected, editor.text.toString())
            assertFalse(reviews.reviewing)
        }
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
        var mutations = 0
        override val connected = true
        override fun before(length: Int) = text.substring(0, cursor).takeLast(length)
        override fun after(length: Int) = text.substring(cursor, minOf(text.length, cursor + length))
        override fun selected() = ""
        override fun capsMode(mask: Int) = if (cursor == 0) mask else 0
        override fun commit(text: String): Boolean {
            mutations++
            if (!accept) return false
            this.text.insert(cursor, text)
            cursor += text.length
            return true
        }
        override fun deleteBefore(length: Int): Boolean {
            mutations++
            val start = (cursor - length).coerceAtLeast(0)
            text.delete(start, cursor)
            cursor = start
            return true
        }
        override fun deleteCodePointsBefore(count: Int): Boolean {
            mutations++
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
            mutations++
            cursor = start.coerceIn(0, text.length)
            return true
        }
        override fun performEditorAction(id: Int): Boolean { mutations++; return true }
        override fun defaultEditorAction(): Boolean { mutations++; return true }
        override fun sendKey(code: Int) { mutations++ }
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

    @Test fun reviewedEdgesReachTheCaretOnceAndUndoRestoresPriorText() {
        val ime = File("src/main/java/ly/anoma/hex/keyboard/HexKeyboard.kt").readText()
        assertTrue(ime.contains("candidate.elapsed, allowLearn, reviewed = true"))
        assertTrue(ime.contains("learn, reviewed = reviewed"))
        for (entered in listOf("mai ghar mein hoon\n", "  hello\t", "\n\nhello\n\n", "\tHi  ")) {
            for (prior in listOf("", "AB")) {
                val target = Field().apply { text.append(prior); cursor = prior.length / 2 }
                val engine = engine(target)
                val draft = VoiceDraftModel().apply {
                    review("hello")
                    syncWidget(entered, entered.length, entered.length)
                }
                val opts = SpeechOptions(Style.Polished, DictationLanguage.Hinglish, true, false)
                val controller = VoiceReviewController()
                controller.begin(1, 8L, opts, true)
                controller.onFinal(1, 8L, "hello", opts, 10, "hello", true, false, true, true)
                val owner = controller.currentOwner()!!
                repeat(2) {
                    controller.insert(owner, draft, { DraftDestination(1,true,false,true,true) },
                        {}, controller::discard) { value, _, _ ->
                        engine.insertDictation(value, "hi", reviewed = true)
                    }
                }
                val expected = if (prior.isEmpty()) entered
                    else "A" + (if (entered.startsWith("mai")) " " else "") + entered + "B"
                assertEquals(expected, target.text.toString())
                assertEquals(1, target.mutations)
                engine.undoDictation()
                assertEquals(prior, target.text.toString())
            }
        }
        assertEquals(" hello ", dictationInsertion("  hello\n", "A", 'B', false))
        assertEquals("", dictationInsertion("\n ", "A", 'B', false, true))
        assertEquals("\nhello\n", dictationInsertion("\nhello\n", "A", 'B', true, true))
    }

    @Test fun interruptedReadOnlyOffersExplicitRecoveryInSafeField() = recoverRead(false)

    @Test fun stalledReadOnlyOffersExplicitRecoveryInSafeField() = recoverRead(true)

    private fun recoverRead(stall: Boolean) {
        val options = SpeechOptions(Style.Polished, DictationLanguage.Hinglish, true, false, learnFixes = true)
        val ticket = MicCapture.Ticket(options, 9, null, null)
        val review = VoiceReviewController()
        review.begin(9, ticket.job, options, true)
        val model = VoiceDraftModel().apply {
            partial("mai ghar")
            beginEditing()
            syncWidget("mai ghar mein\n", 14, 14)
        }
        val reads = ly.anoma.hex.speech.RecorderReads(640)
        var time = 0L
        var frames = 0
        val cleanup = mutableListOf<String>()
        reads.capture(ticket, ShortArray(640), {}, { _, _, length ->
            when {
                frames < 8 -> length
                stall -> 0
                else -> { ticket.requestFinish(); -6 }
            }
        }, { time }, { time += it; check(time <= 1000) }, { frames++; true },
            { cleanup.add("stop") }, { cleanup.add("release") }, { cleanup.add("restore") })
        assertEquals(8, frames)
        assertEquals(if (stall) 1000L else 0L, time)
        assertEquals(listOf("stop", "release", "restore"), cleanup)
        val results = MicCapture.TicketQueue({ _,_,_,_,_ -> error("truncated auto-insert") },
            { field, job, actual ->
                assertEquals(FinalDisposition.APPLIED, review.onIncomplete(field, job, actual, true, model))
            }) {}
        reads.dispatch(ticket, false, 5120, 5120, 16000, { note, failure ->
            assertTrue(failure)
            results.complete(ticket,note,null,null,null,failure) {}
        }, { error("truncated decode") })
        assertTrue(model.incomplete)
        assertTrue(model.reviewNotice.startsWith("Incomplete"))
        val editor = Field()
        val engine = engine(editor)
        val owner = review.currentOwner()!!
        fun insert(secure: Boolean) = review.insert(owner, model,
            { DraftDestination(9, true, secure, true, true) }, {}, review::discard) { text, candidate, learn ->
            assertFalse(learn)
            assertEquals("", candidate.heard)
            engine.insertDictation(text,"hi",reviewed = true)
        }
        insert(true)
        assertEquals(0,editor.mutations)
        insert(false)
        insert(false)
        assertEquals(1,editor.mutations)
        assertEquals("mai ghar mein\n",editor.text.toString())
    }
}
