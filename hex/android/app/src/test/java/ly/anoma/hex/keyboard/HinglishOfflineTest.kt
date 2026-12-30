package ly.anoma.hex.keyboard

import ly.anoma.hex.speech.*
import org.junit.Assert.*
import org.junit.Test

class HinglishOfflineTest {
    private fun draft(base: String, edit: String) = VoiceDraftModel().apply {
        partial(base)
        beginEditing()
        syncWidget(edit, edit.length, edit.length)
    }

    private fun verify(model: VoiceDraftModel, final: String, expected: String, conflict: Boolean) {
        model.review(final)
        assertEquals(expected, model.displayText)
        assertEquals(final, model.original)
        assertEquals(if (conflict) final else null, model.conflict)
        if (expected != final) {
            assertTrue(model.compareVisible)
            model.swap()
            assertEquals(final, model.displayText)
            model.swap()
            assertEquals(expected, model.displayText)
        }
    }

    @Test fun movedOccurrence() {
        for (token in listOf("today", "🚀", "👩‍💻", "कल")) {
            val edit = "call $token Ram"
            verify(draft("call Ram", edit), "call Ram $token now", edit, true)
        }
        verify(draft("call Ram 🚀", "call 🚀 Ram"), "call Ram 🚀🚀 now", "call 🚀 Ram", true)
    }

    @Test fun realRepetitionAndCompetingTail() {
        verify(draft("call Ram", "call Ram today"), "call Ram today today", "call Ram today today", false)
        val edit = "call today Ram today"
        verify(draft("call Ram", edit), "call Ram today now", "$edit now", false)
        val m = draft("call Ram", edit)
        m.updateRecognizer("call Ram today")
        verify(m, "call Ram today today now", edit, true)
        verify(draft("call Ram", "call please Ram today"), "call Ram today now", "call please Ram today now", false)
    }

    @Test fun compoundAndSequentialEdits() {
        for (combined in listOf(true, false)) {
            val m = draft("call Ram ", if (combined) "call Pam" else "call Ram")
            repeat(2) { m.updateRecognizer("call Ram", 0, 0) }
            if (!combined) m.syncWidget("call Pam", 8, 8)
            verify(m, "call Ram now", "call Pam", true)
        }
    }

    @Test fun restoredSeparatorAndLineBreak() {
        val m = draft("call Ram ", "call Ram")
        repeat(2) { m.updateRecognizer("call Ram", 0, 0) }
        m.syncWidget("call Pam ", 9, 9)
        verify(m, "call Ram now", "call Pam now", false)
        verify(draft("call Ram ", "call Pam\n"), "call Ram now", "call Pam\nnow", false)
    }

    @Test fun supportedLanguages() {
        assertEquals(setOf("en","es","it","pt","hi"), TinyAsr.languages)
        for (code in TinyAsr.languages) assertEquals(code, DictationLanguage.matching(code)?.code)
        assertEquals(DictationLanguage.Hinglish, DictationLanguage.matching("hi"))
        assertEquals(DictationLanguage.English, DictationLanguage.automatic(Spoken.English, listOf("hi")))
        assertEquals(Spoken.English, typingLayout(null, DictationLanguage.Hinglish))
    }
}
