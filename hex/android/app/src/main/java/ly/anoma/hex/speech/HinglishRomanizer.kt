package ly.anoma.hex.speech

import java.text.Normalizer

/** A display spelling for recognized Hindi, never a translation or an ASR correction.
 * Work on the complete current hypothesis: a later matra can change an earlier syllable.
 * Keep normalization local to Hindi words so Latin spelling and punctuation stay intact. */
internal object HinglishRomanizer {
    private val words = mapOf(
        "मैं" to "mai", "मैँ" to "mai", "मै" to "mai", "में" to "mein", "मे" to "me",
        "हू" to "hoon", "हु" to "hoon", "हूँ" to "hoon", "हूं" to "hoon", "हुं" to "hoon", "हुँ" to "hoon",
        "है" to "hai", "हैं" to "hain", "हो" to "ho", "हाँ" to "haan", "हां" to "haan",
        "नहीं" to "nahi", "नही" to "nahi", "क्या" to "kya", "क्यों" to "kyun",
        "कैसे" to "kaise", "कहाँ" to "kahan", "कहां" to "kahan", "कौन" to "kaun",
        "करता" to "karta", "करती" to "karti", "करते" to "karte", "करना" to "karna",
        "कर" to "kar", "करो" to "karo", "करूंगा" to "karunga", "करूँगा" to "karunga",
        "करेंगे" to "karenge", "करके" to "karke", "सकता" to "sakta", "सकती" to "sakti",
        "सकते" to "sakte", "मिलते" to "milte", "लिखना" to "likhna", "लिखो" to "likho",
        "चलो" to "chalo", "चलता" to "chalta", "देखना" to "dekhna", "सही" to "sahi",
        "होता" to "hota", "होती" to "hoti", "होते" to "hote", "चाहता" to "chahta",
        "मिलना" to "milna", "कितना" to "kitna", "इसका" to "iska", "उसका" to "uska",
        "आपसे" to "aapse", "सबसे" to "sabse", "दोस्त" to "dost", "दोस्तों" to "doston",
        "दिन" to "din", "रात" to "raat", "सुबह" to "subah", "शाम" to "shaam",
        "हुआ" to "hua", "हुई" to "hui", "बजे" to "baje", "बोल" to "bol", "भाई" to "bhai",
        "साल" to "saal", "खाना" to "khana", "बाहर" to "bahar", "पानी" to "paani",
        "रहा" to "raha", "रहे" to "rahe", "रही" to "rahi", "गया" to "gaya",
        "किया" to "kiya", "लिए" to "liye", "लिये" to "liye", "गई" to "gayi",
        "जाता" to "jaata", "जाती" to "jaati", "जाना" to "jaana",
        "बोलता" to "bolta", "बोलना" to "bolna", "बोलो" to "bolo",
        "आप" to "aap", "आपका" to "aapka", "आपकी" to "aapki", "आपको" to "aapko",
        "मुझे" to "mujhe", "मेरा" to "mera", "मेरी" to "meri", "हम" to "hum",
        "तुम" to "tum", "तुम्हारा" to "tumhara", "तुम्हें" to "tumhe",
        "यह" to "yeh", "ये" to "ye", "वह" to "woh", "वो" to "wo",
        "और" to "aur", "एक" to "ek", "भी" to "bhi", "तो" to "to",
        "बहुत" to "bahut", "अच्छा" to "achha", "अच्छी" to "achhi", "ठीक" to "theek",
        "आज" to "aaj", "अभी" to "abhi", "कल" to "kal", "बाद" to "baad",
        "साथ" to "saath", "नाम" to "naam", "काम" to "kaam", "बात" to "baat",
        "चाहिए" to "chahiye", "चाहिये" to "chahiye", "फिर" to "phir",
        "हिंदी" to "hindi", "हिन्दी" to "hindi", "इंग्लिश" to "English",
        "हिंग्लिश" to "Hinglish", "हेलो" to "hello", "हैलो" to "hello",
        "नमस्ते" to "namaste", "धन्यवाद" to "dhanyavaad", "शुक्रिया" to "shukriya",
        "फोन" to "phone", "फ़ोन" to "phone", "कॉल" to "call", "मीटिंग" to "meeting",
        "मैसेज" to "message", "टाइम" to "time", "टेस्ट" to "test", "कीबोर्ड" to "keyboard"
    )
    private val sounds = "k kh g gh ng ch chh j jh ny t th d dh n t th d dh n n p ph b bh m y r r l l l v sh sh s h".split(' ')
    private val dotted = mapOf('क' to "q", 'ख' to "kh", 'ग' to "gh", 'ज' to "z",
        'ड' to "r", 'ढ' to "rh", 'फ' to "f", 'य' to "y")
    private val vowels = mapOf(
        'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee", 'उ' to "u", 'ऊ' to "oo",
        'ऋ' to "ri", 'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au",
        'ऑ' to "o", 'ऍ' to "e", 'ॐ' to "om", 'ा' to "a", 'ि' to "i", 'ी' to "i",
        'ु' to "u", 'ू' to "oo", 'ृ' to "ri", 'ॄ' to "ri", 'े' to "e", 'ै' to "ai",
        'ो' to "o", 'ौ' to "au", 'ॉ' to "o", 'ॅ' to "e", 'ं' to "n", 'ँ' to "n", 'ः' to "h"
    )

    fun display(raw: String, options: SpeechOptions): String {
        if (options.spoken != DictationLanguage.Hinglish || options.translate ||
            raw.none { it in 'ऀ'..'ॿ' }) return raw
        return buildString(raw.length) {
            var i = 0
            while (i < raw.length) {
                val start = i
                while (i < raw.length && (raw[i] in 'ऀ'..'ॣ' ||
                        (i > start && raw[i - 1] == '्' && raw[i] in "\u200c\u200d"))) i++
                if (i > start) {
                    val word = Normalizer.normalize(raw.substring(start, i), Normalizer.Form.NFC)
                        .replace("\u200c", "").replace("\u200d", "")
                    append(words[word] ?: spell(word))
                } else {
                    val c = raw[i++]
                    append(if (c in '०'..'९') '0' + (c - '०') else c)
                }
            }
        }
    }

    private fun spell(word: String) = buildString {
        var i = 0
        while (i < word.length) {
            val c = word[i++]
            if (c in 'क'..'ह') {
                val base = sounds[c - 'क']
                val nukta = word.getOrNull(i) == '़'
                if (nukta) i++
                append(if (nukta) dotted[c] ?: base else base)
                // Virama suppresses the inherent vowel. Drop word-final schwa.
                val next = word.getOrNull(i)
                if (next == '्') i++
                else if (next != null && (next in 'क'..'ह' || next in "ंँः")) append('a')
            } else if (c != '्' && c != '़') {
                append(vowels[c] ?: c.toString())
            }
        }
    }
}
