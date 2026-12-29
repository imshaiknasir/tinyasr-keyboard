package ly.anoma.hex.typing

/** Small offline conversational priors for phrases underrepresented in the book corpus.
 * Keep one slot for the model. These hints never change autocorrection. */
internal object Conversation {
    private val standalone = setOf("good", "happy", "no", "take", "see", "call", "text")
    private val cues = mapOf(
        "en" to mapOf(
            "how are you" to "doing today", "thank you so" to "much", "see you" to "soon tomorrow",
            "see you later" to "today tonight", "let me know" to "if when", "on my way" to "to home",
            "i am good" to "thanks", "how are" to "you things", "how do" to "you i", "how can" to "i", "where are" to "you",
            "what are" to "you", "what do" to "you", "what time" to "is", "are you" to "sure",
            "can you" to "please help", "could you" to "please help", "would you" to "like mind",
            "thank you" to "so for", "thanks for" to "the", "talk to" to "you",
            "let me" to "know see", "let's" to "go", "i would" to "like be", "i love" to "you it",
            "i will" to "be call", "i'm" to "going sorry", "it's" to "a been", "i am" to "going not", "i don't" to "know",
            "on my" to "way own", "on the" to "way", "be right" to "back", "get back" to "to",
            "looking forward" to "to", "nice to" to "meet", "meet you" to "there",
            "good" to "morning night", "happy" to "birthday to", "thank" to "you", "see" to "you",
            "call" to "me", "text" to "me", "please let" to "me", "have a" to "great",
            "no" to "problem", "of course" to "i", "sounds" to "good", "take" to "care"
        ),
        "es" to mapOf("cómo" to "estás", "muchas" to "gracias", "buenos" to "días",
            "por" to "favor", "nos" to "vemos", "hasta" to "luego", "te" to "quiero"),
        "pt" to mapOf("tudo" to "bem", "bom" to "dia", "boa" to "noite", "por" to "favor",
            "como você" to "está", "até" to "amanhã", "eu te" to "amo"),
        "it" to mapOf("come" to "stai", "grazie" to "mille", "a dopo" to "allora",
            "ci" to "vediamo", "per" to "favore", "buona" to "sera"),
        "fr" to mapOf("merci" to "beaucoup", "ça" to "va", "à" to "bientôt", "bonne" to "journée"),
        "de" to mapOf("vielen" to "dank", "guten" to "morgen", "wie geht" to "es", "bis" to "bald"),
        "nb" to mapOf("tusen" to "takk", "god" to "morgen", "vi" to "ses", "hvordan går" to "det")
    ).mapValues { (_, phrases) ->
        phrases.mapValues { it.value.split(' ') }.entries
            .sortedByDescending { it.key.length }.groupBy { it.key.substringAfterLast(' ') }
    }

    fun candidates(language: String, before: String, last: String): List<String> {
        val choices = cues[language]?.get(last) ?: return emptyList()
        val end = if (before.endsWith(' ')) before.length - 1 else before.length
        for ((phrase, words) in choices) {
            val from = end - phrase.length
            if (from < 0 || (from > 0 && !before[from - 1].isWhitespace())) continue
            // A greeting on its own is weak evidence inside an existing sentence.
            if (language == "en" && phrase in standalone && from > 0 &&
                !TypingWord.startsSentence(before.substring(0, from))) continue
            if (phrase.indices.all { before[from + it].replaceQuote().equals(phrase[it], ignoreCase = true) })
                return words
        }
        return emptyList()
    }

    private fun Char.replaceQuote() = if (this == '’') '\'' else this
}
