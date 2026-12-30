package ly.anoma.hex.keyboard

import android.content.SharedPreferences
import android.text.InputType
import android.view.inputmethod.EditorInfo
import java.io.File
import ly.anoma.hex.speech.Spoken
import ly.anoma.hex.typing.KeyGrid
import ly.anoma.hex.typing.KeyPoint
import ly.anoma.hex.typing.SpatialDecoder
import ly.anoma.hex.typing.Suggestion
import ly.anoma.hex.typing.TypingModel
import ly.anoma.hex.typing.TypingPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Swipe strip previews stay display-only; later picks, replacement, delete and cancel still work. */
class SwipeStripTapTest {
    private val readings = listOf("hello", "help", "held")

    @Test fun quickUndoRevertsOnlyAnActiveCorrection() {
        val h = Harness()
        h.tap("teh")
        h.engine.space()
        assertTrue(h.field.text.toString(), h.engine.canUndoAutocorrection)
        h.engine.undoAutocorrection()
        assertEquals("teh", h.field.text.toString().lowercase())
        assertFalse(h.engine.canUndoAutocorrection)
        h.engine.undoAutocorrection()
        assertEquals("teh", h.field.text.toString().lowercase())
    }

    @Test fun quickActionsSkipClipboardAndEditorWhenUnavailable() {
        for ((enabled, busy, secure) in listOf(
            Triple(false, false, false), Triple(true, true, false), Triple(true, false, true)
        )) {
            assertEquals(null, KeyboardTools.actions(enabled, busy, secure,
                clipboard = { error("clipboard queried") }, canUndo = { error("editor queried") }))
        }
    }

    @Test fun unavailableShortcutsKeepTheirSlots() {
        for (paste in listOf(false, true)) for (undo in listOf(false, true)) {
            assertEquals(QuickActions(paste, undo),
                KeyboardTools.actions(true, false, false, { paste }, { undo }))
        }
    }

    @Test fun quickActionsRespectAnExplicitOptOut() {
        val memory = MemoryPrefs()
        val settings = TypingPreferences(memory)
        assertTrue(settings.keyboardTools)
        settings.keyboardTools = false
        assertFalse(TypingPreferences(memory).keyboardTools)
    }

    @Test fun nextWordsCanBeHiddenWithoutDisablingCompletions() {
        val h = Harness()
        h.tap("hello")
        h.engine.space()
        assertTrue(h.strip.slots.any { it?.kind == Suggestion.Kind.Next })
        h.prefs.nextWordSuggestions = false
        h.engine.nextWordsChanged()
        assertTrue(h.strip.slots.all { it == null })
        h.tap("wor")
        assertTrue(h.strip.slots.any { it?.kind == Suggestion.Kind.Word })
        h.engine.space()
        assertTrue(h.strip.slots.all { it == null })
        h.prefs.nextWordSuggestions = true
        h.engine.nextWordsChanged()
        assertTrue(h.strip.slots.any { it?.kind == Suggestion.Kind.Next })
    }

    @Test fun editablePreviewKeepsKeysAndDeletesOutOfTheApp() {
        val h = Harness()
        val local = StringBuilder()
        h.engine.editDraft(object : DraftInput {
            override fun type(value: String) { local.append(value) }
            override fun delete() { if (local.isNotEmpty()) local.deleteAt(local.lastIndex) }
        })
        h.tap("hello")
        h.engine.space()
        h.engine.type("x")
        h.engine.delete()
        h.engine.enter()
        assertEquals("hello \n", local.toString().lowercase())
        assertFalse(h.engine.swipes)
        assertEquals("", h.field.text.toString())
        h.engine.editDraft(null)
        h.tap("a")
        assertEquals("a", h.field.text.toString().lowercase())
    }

    @Test fun editSurvivesNewAudioAndConflictingFinals() {
        assertEquals("call Ana today", mergeTranscript("call Anna", "call Ana", "call Anna today"))
        assertEquals("call Ana today.", mergeTranscript("call Anna", "call Ana", "Call Anna today."))
        assertEquals("go home", mergeTranscript("go now", "go now", "go home"))
        assertEquals("call Ana", mergeTranscript("call Anna", "call Ana", "cancel it"))
        val divergent = mergeTranscriptResult("call Anna", "call Ana", "cancel it")
        assertEquals("call Ana", divergent.text)
        assertEquals("cancel it", divergent.conflict)
        assertEquals("", mergeTranscript("stop", "", "Stop."))
        val deleted = mergeTranscriptResult("stop", "", "Stop.")
        assertEquals("", deleted.text)
        assertEquals("Stop.", deleted.conflict)
        assertEquals("call Ana today", mergeTranscriptResult("call Anna", "call Ana", "call Anna today").text)
        assertEquals(null, mergeTranscriptResult("call Anna", "call Ana", "call Anna today").conflict)
    }

    @Test fun overlappingPressSuppressesOnlyTheOldRelease() {
        val ticks = ReleaseTicks()
        ticks.pressed(100)
        assertTrue(ticks.allow(100, 320))
        ticks.pressed(310)
        assertFalse(ticks.allow(100, 320))
        assertTrue(ticks.allow(310, 510))
    }

    @Test fun customTicksAreSofterThanPressesAndScaleIsBounded() {
        assertEquals(1f, KeyVibration.scale(Tap.Press, 101), 0.001f)
        assertEquals(0.05f, KeyVibration.scale(Tap.Press, 0), 0.001f)
        assertTrue(KeyVibration.scale(Tap.Release, 80) < KeyVibration.scale(Tap.Press, 80))
    }

    @Test fun liveCentreAndSidePreviewsAreDisplayOnlyDuringASwipe() {
        val h = Harness()
        assertNotNull(h.engine.beginSwipe())
        h.engine.swipePreview(readings)
        assertTrue(h.engine.swiping)
        assertEquals("", h.field.text.toString())
        assertEquals("Help", h.strip.slots.getOrNull(0)?.text)
        assertEquals("Hello", h.strip.slots.getOrNull(1)?.text)
        assertEquals("Held", h.strip.slots.getOrNull(2)?.text)
        for (i in 0..2) assertFalse(h.tapSlot(i))
        assertEquals("", h.field.text.toString())
        assertTrue(h.engine.swiping)
        assertEquals("Hello", h.strip.slots.getOrNull(1)?.text)
    }

    @Test fun aSecondPointerStripTapDoesNotInsertEarlyOrTwice() {
        val h = Harness()
        assertNotNull(h.engine.beginSwipe())
        h.engine.swipePreview(readings)
        h.roll.down("swipe") { h.engine.endSwipe(readings) }
        h.tapSlot(1)
        h.tapSlot(0)
        h.tapSlot(2)
        assertEquals("", h.field.text.toString())
        assertTrue(h.engine.swiping)
        h.engine.endSwipe(readings)
        assertEquals("Hello", h.field.text.toString())
        assertFalse(h.engine.swiping)
    }

    @Test fun literalPressAcrossDelayedCorrectionStillCommitsItsSpace() {
        val timer = ChipClock()
        val h = Harness(timer)
        h.tap("hello")
        val i = h.strip.slots.indexOfFirst { it?.kind == Suggestion.Kind.Typed }
        val initial = h.strip.slots
        timer.advanceTo(70)
        val release = h.pressSlot(i)
        timer.advanceTo(99)
        assertTrue(initial === h.strip.slots)
        timer.advanceTo(100)
        assertTrue(initial !== h.strip.slots)
        assertEquals(initial[i], h.strip.slots[i])
        timer.advanceTo(150)
        release()
        assertEquals("Hello ", h.field.text.toString())
    }

    @Test fun completionPressAcrossDelayedCorrectionStillPicksTheSameOffer() {
        val timer = ChipClock()
        val h = Harness(timer)
        h.tap("he")
        val i = h.strip.slots.indexOfFirst { it?.kind == Suggestion.Kind.Word }
        val completion = h.strip.slots[i]!!
        timer.advanceTo(70)
        val release = h.pressSlot(i)
        timer.advanceTo(100)
        assertEquals(completion, h.strip.slots[i])
        timer.advanceTo(150)
        release()
        assertEquals(completion.text + " ", h.field.text.toString())
    }

    @Test fun changedKindTextSlotOrTokenGenerationCannotCarryAPress() {
        val h = Harness()
        h.tap("hello")
        val literal = Suggestion("Hello", Suggestion.Kind.Typed)
        val first = h.strip.taps[0]
        val second = h.strip.taps[1]
        fun begin(): WordRefinement {
            val pair = WordRefinement()
            first.bind(literal, pair)
            second.bind(null, pair)
            assertTrue(first.down())
            return pair
        }
        for (replacement in listOf(literal.copy(kind = Suggestion.Kind.Word), literal.copy(text = "Other"))) {
            first.bind(replacement, begin())
            assertFalse(first.up())
        }
        val pair = begin()
        first.bind(null, pair)
        second.bind(literal, pair)
        assertFalse(first.up())
        assertFalse(second.up())
        begin()
        first.bind(literal, WordRefinement())
        assertFalse(first.up())
        val cancelled = begin()
        first.cancel()
        first.bind(literal, cancelled)
        assertFalse(first.up())
    }

    @Test fun delayedPassDuringRolloverCannotAuthorizeTheClick() {
        val timer = ChipClock()
        val h = Harness(timer)
        h.tap("hello")
        val i = h.strip.slots.indexOfFirst { it?.kind == Suggestion.Kind.Typed }
        timer.advanceTo(70)
        val release = h.pressSlot(i)
        h.roll.down(Any()) { timer.advanceTo(100) }
        release()
        assertEquals("Hello", h.field.text.toString())
        h.tapSlot(i)
        assertEquals("Hello ", h.field.text.toString())
    }

    @Test fun heldSpaceStillInvalidatesALiteralThatSurvivedTheDelay() {
        val timer = ChipClock()
        val h = Harness(timer)
        h.tap("hello")
        val i = h.strip.slots.indexOfFirst { it?.kind == Suggestion.Kind.Typed }
        val word = h.strip.slots[i]!!.text
        val space = Any()
        h.roll.down(space) {
            h.engine.space()
            h.strip.shown(List(Suggestion.SLOTS) { if (it == i) Suggestion(word, Suggestion.Kind.Next) else null })
        }
        timer.advanceTo(70)
        val release = h.pressSlot(i)
        timer.advanceTo(100)
        timer.advanceTo(150)
        release()
        assertFalse(h.roll.up(space))
        assertEquals("Hello ", h.field.text.toString())
    }

    @Test fun heldSpaceFlushDoesNotReplayTypedSlotOrPickANewPrediction() {
        val h = Harness()
        h.tap("hello")
        val typed = h.strip.slots.indexOfFirst { it?.kind == Suggestion.Kind.Typed }
        assertTrue(typed >= 0)
        val space = Any()
        h.roll.down(space) { h.engine.space() }
        h.pressSlot(typed).invoke()
        assertFalse(h.roll.up(space))
        assertEquals("Hello ", h.field.text.toString())
        assertTrue(h.strip.slots.any { it?.kind == Suggestion.Kind.Next })
    }

    @Test fun previewPressCannotReplaceWinnerInEitherLiftOrder() {
        for (swipeFirst in listOf(true, false)) {
            val h = Harness()
            assertNotNull(h.engine.beginSwipe())
            h.engine.swipePreview(readings)
            val release = h.pressSlot(1)
            if (swipeFirst) h.engine.endSwipe(readings)
            release()
            if (!swipeFirst) {
                assertEquals("", h.field.text.toString())
                h.engine.endSwipe(readings)
            }
            assertEquals("Hello", h.field.text.toString())
            val alternative = h.strip.slots[1]!!.text
            assertTrue(alternative != "Hello")
            h.pressSlot(1).invoke()
            assertEquals(alternative, h.field.text.toString())
        }
    }

    @Test fun heldSpaceWithIdenticalNextWordInvalidatesTouchAndAccessibilityPicks() {
        for (touch in listOf(true, false)) {
            val h = Harness()
            h.tap("hello")
            val i = h.strip.slots.indexOfFirst { it?.kind == Suggestion.Kind.Typed }
            val word = h.strip.slots[i]!!.text
            val space = Any()
            h.roll.down(space) {
                h.engine.space()
                // Force the same label in the same physical slot under a new token.
                h.strip.shown(List(Suggestion.SLOTS) { if (it == i) Suggestion(word, Suggestion.Kind.Next) else null })
            }
            if (touch) h.pressSlot(i).invoke() else h.tapSlot(i)
            assertEquals("Hello ", h.field.text.toString())
            assertFalse(h.roll.up(space))
            assertEquals(Suggestion.Kind.Next, h.strip.slots[i]?.kind)
            // An intentional fresh selection of the repeated word is allowed.
            if (touch) h.pressSlot(i).invoke() else h.tapSlot(i)
            assertEquals("Hello Hello ", h.field.text.toString())
        }
    }

    @Test fun identicalRebindWithoutAnEditInvalidatesDownAndInFlightFlush() {
        val h = Harness()
        h.tap("hello")
        val i = h.strip.slots.indexOfFirst { it?.kind == Suggestion.Kind.Typed }
        val release = h.pressSlot(i)
        h.strip.shown(h.strip.slots)
        release()
        assertEquals("Hello", h.field.text.toString())
        h.roll.down(Any()) { h.strip.shown(h.strip.slots) }
        h.tapSlot(i)
        assertEquals("Hello", h.field.text.toString())
    }

    @Test fun cancelAndFieldChangeRejectPendingPresses() {
        val h = Harness()
        h.tap("hello")
        val i = h.strip.slots.indexOfFirst { it?.kind == Suggestion.Kind.Typed }
        val release = h.pressSlot(i)
        h.strip.taps[i].cancel()
        release()
        assertEquals("Hello", h.field.text.toString())
        val tap = h.strip.taps[i]
        assertTrue(tap.down())
        h.engine.startInput(EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            initialSelStart = 5
            initialSelEnd = 5
        })
        assertFalse(tap.up())
        assertFalse(tap.enabled)
        h.roll.down(Any()) { error("a stale accessibility click flushed the new editor") }
        h.tapSlot(i)
        assertEquals("Hello", h.field.text.toString())
    }

    @Test fun selectionChangeWithoutRepublicationInvalidatesPress() {
        val h = Harness()
        h.tap("hello")
        val tap = h.strip.taps.first { it.enabled }
        assertTrue(tap.down())
        h.engine.startInput(EditorInfo().apply {
            initialSelStart = 2
            initialSelEnd = 2
        }, keepState = true)
        assertTrue(tap.enabled)
        assertFalse(tap.up())
    }

    @Test fun cancelledSwipePressCannotPickFromTheNextStrip() {
        val h = Harness()
        assertNotNull(h.engine.beginSwipe())
        h.engine.swipePreview(readings)
        val release = h.pressSlot(1)
        h.engine.cancelSwipe()
        h.tap("hel")
        release()
        assertEquals("Hel", h.field.text.toString())
    }

    @Test fun accessibilityClickNeedsNoTouchAndOnlyActsOnFreshAlternatives() {
        val h = Harness()
        assertNotNull(h.engine.beginSwipe())
        h.engine.swipePreview(readings)
        assertFalse(h.strip.taps[1].enabled)
        h.tapSlot(1)
        assertEquals("", h.field.text.toString())
        h.engine.endSwipe(readings)
        val alternative = h.strip.slots[1]!!.text
        assertTrue(h.strip.taps[1].enabled)
        h.tapSlot(1)
        assertEquals(alternative, h.field.text.toString())
    }

    @Test fun finishingTheSwipeInsertsOnce() {
        val h = Harness()
        assertNotNull(h.engine.beginSwipe())
        h.engine.swipePreview(readings)
        h.engine.endSwipe(readings)
        h.engine.endSwipe(readings)
        assertEquals("Hello", h.field.text.toString())
    }

    @Test fun pickSuggestionDuringASwipeDoesNotInsert() {
        val h = Harness()
        assertNotNull(h.engine.beginSwipe())
        h.engine.swipePreview(readings)
        h.engine.pickSuggestion("Hello")
        assertEquals("", h.field.text.toString())
        h.engine.endSwipe(readings)
        assertEquals("Hello", h.field.text.toString())
    }

    @Test fun typedSuggestionPickStillInserts() {
        val h = Harness()
        h.tap("hel")
        val offered = h.strip.slots.mapNotNull { it?.text }
        assertTrue(offered.any { it.equals("Hello", ignoreCase = true) || it.equals("Help", ignoreCase = true) })
        val pick = offered.first { !it.equals("hel", ignoreCase = true) }
        h.pressSlot(h.strip.slots.indexOfFirst { it?.text == pick }).invoke()
        assertTrue(h.field.text.toString().startsWith(pick))
        assertTrue(h.field.text.isNotEmpty())
    }

    @Test fun nextWordPickStillInserts() {
        val h = Harness()
        h.tap("hello")
        h.engine.space()
        assertEquals("Hello ", h.field.text.toString())
        val next = h.strip.slots.mapNotNull { it?.text }.firstOrNull()
        assertNotNull(next)
        assertTrue(h.tapSlot(h.strip.slots.indexOfFirst { it?.text == next }))
        assertTrue(h.field.text.toString().startsWith("Hello "))
        assertTrue(h.field.text.toString().length > "Hello ".length)
    }

    @Test fun postSwipeAlternativeReplacementStillWorks() {
        val h = Harness()
        assertNotNull(h.engine.beginSwipe())
        h.engine.endSwipe(readings)
        assertEquals("Hello", h.field.text.toString())
        val alternative = h.strip.slots.mapNotNull { it?.text }.first { it != "Hello" }
        h.tapSlot(h.strip.slots.indexOfFirst { it?.text == alternative })
        assertEquals(alternative, h.field.text.toString())
    }

    @Test fun wholeWordDeleteAfterASwipeStillWorks() {
        val h = Harness()
        assertNotNull(h.engine.beginSwipe())
        h.engine.endSwipe(readings)
        assertEquals("Hello", h.field.text.toString())
        h.engine.delete()
        assertEquals("", h.field.text.toString())
    }

    @Test fun cancelSwipeInsertsNothing() {
        val h = Harness()
        assertNotNull(h.engine.beginSwipe())
        h.engine.swipePreview(readings)
        h.engine.cancelSwipe()
        assertEquals("", h.field.text.toString())
        assertFalse(h.engine.swiping)
        h.engine.endSwipe(readings)
        assertEquals("", h.field.text.toString())
    }

    @Test fun otherFlushRolloverStillFinishesAHeldSwipeOnce() {
        val h = Harness()
        assertNotNull(h.engine.beginSwipe())
        h.engine.swipePreview(readings)
        h.roll.down("swipe") { h.engine.endSwipe(readings) }
        h.roll.flush()
        assertEquals("Hello", h.field.text.toString())
        assertFalse(h.engine.swiping)
        h.roll.flush()
        h.engine.endSwipe(readings)
        assertEquals("Hello", h.field.text.toString())
    }

    @Test fun aCancelledSwipeThenALetterTypesTheTap() {
        val h = Harness()
        assertNotNull(h.engine.beginSwipe())
        h.engine.swipePreview(readings)
        h.engine.cancelSwipe()
        h.tap("a")
        assertEquals("A", h.field.text.toString())
    }

    private class ChipClock {
        var now = 0L
        private val tasks = mutableListOf<Pair<Long, Runnable>>()
        fun schedule(task: Runnable, delay: Long) { tasks.add(now + delay to task) }
        fun advanceTo(time: Long) {
            check(time >= now)
            now = time
            while (tasks.isNotEmpty() && tasks.first().first <= time) tasks.removeAt(0).second.run()
        }
    }

    private class Harness(val timer: ChipClock? = null) {
        val field = Field()
        val strip = Strip()
        val prefs = TypingPreferences(MemoryPrefs())
        val grid = englishGrid()
        val roll = Rollover()
        val engine = KeyboardEngine(
            target = field,
            feedback = prefs,
            layoutLanguage = { Spoken.English },
            typingLanguage = { "en" },
            loadDecoder = { SpatialDecoder(TypingModel.file(File("src/main/assets/typing/en.hextm"), "en")) },
            clock = { 1_000L + (timer?.now ?: 0L) },
            scheduleChip = { task, delay -> timer?.schedule(task, delay) ?: task.run() },
            main = null,
        ).also {
            strip.taps = List(Suggestion.SLOTS) { _ -> SuggestionSlot(it, roll::flush) }
            it.surface = strip
            it.startInput(EditorInfo().apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                initialSelStart = 0
                initialSelEnd = 0
            })
            it.configureTyping()
        }

        fun pressSlot(index: Int): () -> Unit {
            val tap = strip.taps[index]
            tap.down()
            return { if (tap.up()) tap.tapSuggestionSlot() }
        }

        fun tapSlot(index: Int) = strip.taps[index].tapSuggestionSlot()

        fun tap(word: String) {
            for (ch in word) {
                val point = grid.centres.getValue(ch.lowercaseChar())
                val shown = if (engine.uppercase) ch.uppercaseChar().toString() else ch.toString()
                engine.letter(shown, point.x, point.y, grid)
            }
        }
    }

    private class Strip : KeyboardSurface {
        var slots: List<Suggestion?> = emptyList()
        override fun showPage(page: KeyboardPage) {}
        lateinit var taps: List<SuggestionSlot>
        override fun shown(slots: List<Suggestion?>, refinement: WordRefinement?) {
            this.slots = slots
            taps.forEachIndexed { i, tap -> tap.bind(slots[i], refinement) }
        }
        override fun undoDictation(shown: Boolean) {}
    }

    private class Field : KeyboardTextTarget {
        val text = StringBuilder()
        var cursor = 0
        override val connected = true
        override fun before(length: Int) = text.substring(0, cursor).takeLast(length)
        override fun after(length: Int) = text.substring(cursor, minOf(text.length, cursor + length))
        override fun selected() = ""
        override fun capsMode(mask: Int) = if (cursor == 0) mask else 0
        override fun commit(text: String): Boolean {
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

    private companion object {
        fun englishGrid(): KeyGrid {
            val rows = KeyboardLetters.rows("en")
            val cols = rows.maxOf { it.length }
            val centres = LinkedHashMap<Char, KeyPoint>()
            for ((r, line) in rows.withIndex()) {
                for ((i, c) in line.withIndex()) {
                    if (!c.isLetter()) continue
                    centres[c] = KeyPoint(((cols - line.length) / 2.0 + i + 0.5) * 40.0, (r + 0.5) * 56.0)
                }
            }
            return KeyGrid(centres, 40.0, 56.0)
        }
    }
}
