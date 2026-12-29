package ly.anoma.hex.typing

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ContextSuggestionsTest {
    private fun model(language: String) =
        TypingModel.file(File("src/main/assets/typing/$language.hextm"), language)

    @Test fun swappedLettersRecoverWithoutChangingTheLiteral() {
        val word = TypingWord(SpatialDecoder(model("en")), false)
        for ((input, expected) in listOf("keybaor" to "keyboard", "messgae" to "message", "Keybaor" to "Keyboard")) {
            word.reset()
            word.explicit(input)
            val suggestions = word.strip(false)
            assertTrue("$input $suggestions", suggestions.any { it.kind == Suggestion.Kind.Word && it.text == expected })
            assertEquals(input, word.token)
            assertEquals(Suggestion(input, Suggestion.Kind.Typed), suggestions.first())
            assertFalse(suggestions.any { it.kind == Suggestion.Kind.Fix })
        }
    }

    @Test fun longerContextWinsAndGreetingsRespectSentences() {
        val word = TypingWord(SpatialDecoder(model("en")), false)
        assertEquals("doing", word.predictions("How are you ").first())
        assertEquals("much", word.predictions("Thank you so ").first())
        assertEquals("if", word.predictions("Please let me know ").first())
        assertFalse("morning" in word.predictions("This is good "))
        assertEquals("morning", word.predictions("Hello! Good ").first())
        assertTrue(Conversation.candidates("en", "There is no ", "no").isEmpty())
    }

    @Test fun shortlistMatchesExhaustiveRanking() {
        val m = model("en")
        val words = List(m.words) { m.text(it) }
        for (prefix in listOf("a", "th", "con", "morn", "inter", "friend", "zzz")) {
            val candidates = words.indices.filter { words[it].length > prefix.length && words[it].startsWith(prefix) }
            for (context in listOf("the", "you", "good", "my", "qzxv")) for (swears in listOf(false, true)) {
                val prev = m.context(context)
                fun rank(i: Int): Int {
                    val pair = m.pairCost(prev, i)
                    val f = m.frequencyCost(i)
                    val cost = if (pair < 0) f + 7 else minOf(f + 7, (8 * pair).toInt())
                    return cost * 256 + f
                }
                val expected = candidates.filterNot { m.neverSuggest.blocks(it, swears, prev) }
                    .sortedBy(::rank).take(3)
                assertEquals("$context $prefix", expected, m.completionsAfter(prefix, prev, swears).toList())
            }
        }
    }

    @Test fun contextCarriesIntoCompletionsAndResets() {
        val word = TypingWord(SpatialDecoder(model("en")), false)
        for ((before, expected) in listOf("How are " to "you", "See you " to "soon",
            "Thank you " to "so", "Let me " to "know", "I don’t " to "know", "Good " to "morning")) {
            val values = word.predictions(before)
            assertEquals(expected, values.first())
            assertEquals(3, values.distinct().size)
            word.reset(before)
            word.explicit(expected.dropLast(1))
            assertEquals(expected, word.strip(false).first { it.kind == Suggestion.Kind.Word }.text)
        }
        assertFalse("can" in word.predictions("Can you "))
        assertEquals("tomorrow", word.predictions("see you ")[1])
        assertTrue(word.predictions("unlistedxyz ").isNotEmpty())
        for (before in listOf("@you ", "/you ", "a@b.com ", "42 ", "you  "))
            assertTrue(before, word.predictions(before).isEmpty())
        word.standIn = true
        assertTrue(word.predictions("how are ").isEmpty())
    }

    @Test fun cuesStayInTheirLanguageAndRespectBoundaries() {
        for ((lang, pair) in mapOf("es" to ("muchas " to "gracias"), "de" to ("vielen " to "dank"),
            "fr" to ("merci " to "beaucoup"), "it" to ("grazie " to "mille"),
            "pt" to ("tudo " to "bem"), "nb" to ("tusen " to "takk"))) {
            val word = TypingWord(SpatialDecoder(model(lang)), false)
            assertEquals(pair.second, word.predictions(pair.first).first())
        }
        for (before in listOf("somehow are ", "how. are ", "@how are ", "how\nare "))
            assertTrue(Conversation.candidates("en", before, "are").isEmpty())
    }
}
