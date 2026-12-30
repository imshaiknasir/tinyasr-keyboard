package ly.anoma.hex.speech

import org.junit.Assert.*
import org.junit.Test

class HinglishRomanizerTest {
    private val hi = SpeechOptions(Style.Polished, DictationLanguage.Hinglish, true, false)

    @Test fun requestedSpellingAndVariants() {
        for (first in listOf("मैं", "मै", "मैँ", "mai"))
            for (last in listOf("हूँ", "हूं", "हू", "हु", "हुँ", "हुं", "hoon")) {
                val raw = "$first क्या करता $last"
                assertEquals("mai kya karta hoon", HinglishRomanizer.display(raw, hi))
                assertEquals("mai kya karta hoon", SpokenText.format(raw, hi))
            }
        assertEquals("main kya karta hun", SpokenText.format("main kya karta hun", hi))
        assertEquals("mai ghar mein hoon", SpokenText.format("मैं घर में हूँ", hi))
    }

    @Test fun latinPunctuationAndSpacing() {
        val mixed = "Hello, मैं  क्या करता हूँ?\nRiya, meeting ३:३० पर — OK! 👩‍💻"
        val expected = "Hello, mai  kya karta hoon?\nRiya, meeting 3:30 par — OK! 👩‍💻"
        assertEquals(expected, SpokenText.format(mixed, hi))
        assertEquals(expected, HinglishRomanizer.display(mixed, hi))
        val latin = "iPhone’s API: e\u0301, don't... mail@example.com 🙂"
        assertSame(latin, HinglishRomanizer.display(latin, hi))
        assertEquals(latin, SpokenText.format(latin, hi))
        assertEquals("kya?Hello!kaise ho।", SpokenText.format("क्या?Hello!कैसे हो।", hi))
    }

    @Test fun wordsMarksAndRevisedPartials() {
        val cases = mapOf("नम" to "nam", "नमस्ते" to "namaste", "नमस्‍ते Riya, कैसे हो?" to "namaste Riya, kaise ho?",
            "क" to "k", "कि" to "ki", "दिल" to "dil", "ज़रा" to "zara", "ज़रा" to "zara",
            "प्यार" to "pyar", "क्या आप ठीक हैं?" to "kya aap theek hain?", "हिंदी" to "hindi",
            "मैं English में बात करती हूं" to "mai English mein baat karti hoon", "" to "")
        for ((raw,want) in cases) {
            assertEquals(raw, want, HinglishRomanizer.display(raw, hi))
            assertEquals(raw, want, SpokenText.format(raw, hi))
            assertEquals(want, HinglishRomanizer.display(want, hi))
        }
    }

    @Test fun otherLanguagesAreNotRomanized() {
        for (lang in listOf(DictationLanguage.English, DictationLanguage.Spanish,
            DictationLanguage.Italian, DictationLanguage.Portuguese)) {
            val options = hi.copy(spoken = lang, style = Style.Verbatim)
            val text = "Olá, मैं café!"
            assertEquals(text, HinglishRomanizer.display(text, options))
            assertEquals(text, SpokenText.format(text, options))
        }
        assertEquals("मैं", HinglishRomanizer.display("मैं", hi.copy(translate = true)))
    }
}
