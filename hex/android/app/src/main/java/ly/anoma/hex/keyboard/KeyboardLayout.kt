package ly.anoma.hex.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import ly.anoma.hex.speech.Spoken

/** The enter key: the editor's own label, else one of the standard actions, else plain return. */
internal data class EnterKey(val label: String?, val action: Int) {
    companion object {
        const val RETURN = EditorInfo.IME_ACTION_NONE
        fun from(info: EditorInfo?): EnterKey {
            val options = info?.imeOptions ?: 0
            if (options and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return EnterKey(null, RETURN)
            return EnterKey(info?.actionLabel?.toString(), options and EditorInfo.IME_MASK_ACTION)
        }
    }
}


internal enum class FieldKind(val mark: String) {
    Text(","), Email("@"), Url("/");
    companion object {
        fun of(inputType: Int): FieldKind {
            if (inputType and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return Text
            return when (inputType and InputType.TYPE_MASK_VARIATION) {
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> Email
                InputType.TYPE_TEXT_VARIATION_URI -> Url
                else -> Text
            }
        }
    }
}

/** What the keys show: one page of one layout, with shift, the enter key and the field's kind. */
internal data class KeyboardPage(
    val language: Spoken,
    val symbols: Boolean,
    val more: Boolean,
    val shifted: Boolean,
    val locked: Boolean,
    val enter: EnterKey,
    val kind: FieldKind = FieldKind.Text,
    val pad: Pad? = null,
    /** Labs › Keyboard › Number row: the letter pages draw 1 to 0 above their letters too. */
    val numberRow: Boolean = false,
    /** Labs › Keyboard › Local currency: the phone's symbol, read once for the page, that the ?123 page shows
     * in place of $ and that d holds on the letters, or null for $. The =< page then shows $ in that symbol's
     * slot, or in ¥'s for one it has none, so both pages keep their keys and neither draws a symbol twice. */
    val currency: Char? = null,

    val swiftKey: Boolean = false,
    /** Labs › Keyboard › Compact German layout: German's letters without the ü, ö and ä keys, held on u, o and a. */
    val compactGerman: Boolean = false,
    /** Labs › Keyboard › Hungarian QWERTY layout: Hungarian's letters on QWERTY instead of QWERTZ, the same holds. */
    val hungarianQwerty: Boolean = false,
) {
    /** Which letters the keys draw and hold: [KeyboardLetters.COMPACT_GERMAN] for German with Compact German layout
     * on, [KeyboardLetters.HUNGARIAN_QWERTY] for Hungarian with Hungarian QWERTY layout on, else the layout's own code. */
    val letterLayout: String get() = when {
        compactGerman && language.layoutCode == "de" -> KeyboardLetters.COMPACT_GERMAN
        hungarianQwerty && language.layoutCode == "hu" -> KeyboardLetters.HUNGARIAN_QWERTY
        else -> language.layoutCode
    }

    val lines: List<String> get() = when {
        !symbols -> KeyboardLetters.rows(letterLayout)
        swiftKey && more -> KeyboardLetters.swiftKeySymbols(currency)
        swiftKey -> KeyboardLetters.swiftKeyNumbers(currency)
        more -> KeyboardLetters.symbols(currency)
        else -> KeyboardLetters.numbers(currency, digitSet, arabic)
    }

    /** Whether the layout is Arabic's (Labs › Keyboard › Arabic layout): its Eastern Arabic digits, ، ؛ ؟ and
     * its comma key's own mark. */
    val arabic: Boolean get() = letterLayout == "ar"

    /** The digits the keys type: the layout's own set, Arabic's ١ to ٠ for العربية. */
    val digitSet: String get() = KeyboardLetters.digits(letterLayout)

    /** SwiftKey's {&= page has no comma, period or emoji key in its bottom row: these four marks sit between space
     * and enter instead. Every other page has none, and keeps its comma and period keys. */
    val bottomMarks: String get() = if (swiftKey && symbols && more) KeyboardLetters.SWIFTKEY_BOTTOM else ""


    val commaText: String get() = when {
        !symbols -> if (arabic && kind == FieldKind.Text) "،" else kind.mark
        swiftKey -> ","
        more -> "<"
        arabic -> "،"
        else -> ","
    }

    /** What the bottom row's period key types: . on the letters and ?123, and =<'s >. */
    val periodText: String get() = if (symbols && more && !swiftKey) ">" else "."

    /** The ten digits above the letter rows while the number row shows; ?123 and the pads keep their own. */
    val digits: String? get() = if (numberRow && !symbols && pad == null) digitSet else null

    /** Row 1's digit corner hint, or none while the number row already shows the digit, and none on Arabic's
     * letters: Arabic's row-1 keys hold their hamza seats and forms first, as Apple's Arabic keyboard's do. */
    fun hint(row: Int, index: Int): Char? =
        if (digits != null || arabic) null else KeyboardLetters.digit(row, index, digitSet)
}


internal object KeyboardMetrics {
    const val SIDE = 1.9f
    const val GAP = 5.33f
    const val STRIP = 44.25f

    const val ROW1_REACH = 2f

    const val STRIP_CENTER = 21.7f
    const val ROW = 58.9f
    const val KEY_HEIGHT = 47f

    const val BOTTOM = 6.25f

    const val STRIP_LANDSCAPE = 38f
    const val STRIP_CENTER_LANDSCAPE = 19f
    const val ROW_LANDSCAPE = 43f
    const val KEY_HEIGHT_LANDSCAPE = 39f
    const val BOTTOM_LANDSCAPE = 2f
    const val CORNER = 7f

    const val HEX_KEY = 42.7f
    /** The Hex key's circle when pressed or dictating, and the recording bar's height. */
    const val PILL = 34f
    const val MARK = 24f
    const val MENU_ROWS = 4

    const val CURSOR_START = 17f
    const val CURSOR_STEP = 12.6f

    const val DELETE_START = 53f
    const val DELETE_STEP = 36f
    const val DELETE_CANCEL = 32f
    const val DELETE_REPEAT_DELAY = 400L
    const val DELETE_REPEAT_EVERY = 50L

    const val HOLD_MS = 300L
    /** A key held still this long dictates, as the Hex key does (SwiftKey layout's comma). */
    const val TALK_HOLD_MS = 350L

    const val PAD_ROW_GAP = 5.7f

    const val RELEASE_TICK_MS = 200L


    const val MODE = 1.5f
    const val COMMA = 1f
    const val EMOJI = 1f
    const val SPACE = 4f
    const val PERIOD = 1f
    const val ENTER = 1.5f

    const val EMOJI_CELL = 45f
    const val EMOJI_CELL_LANDSCAPE = 38f
    /** The emoji picker's own category bar above the grid, and a category's title in it. */
    const val EMOJI_HEADER = 42f
    const val EMOJI_TITLE = 24f

    const val EMOJI_GROW = 124f

    /** Cells across the letter rows: the longer of rows 1 and 2. */
    fun columns(lines: List<String>) = maxOf(lines[0].length, lines[1].length)
    /** Shift and delete (or the symbol pages' switch) beside row 3's keys, in that row's cells. */
    fun sideWidth(page: KeyboardPage, lines: List<String>): Float =
        if (page.symbols) 1.5f else (columns(lines) - lines[2].length) / 2f
}
