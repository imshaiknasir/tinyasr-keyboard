package ly.anoma.hex.keyboard

import ly.anoma.hex.typing.TypingWord

/** A null row yields to other toolbar content. Disabled actions retain their position. */
internal data class QuickActions(val paste: Boolean, val undo: Boolean)

internal object KeyboardTools {
    inline fun actions(enabled: Boolean, busy: Boolean, secure: Boolean, clipboard: () -> Boolean,
                       canUndo: () -> Boolean): QuickActions? {
        if (!enabled || busy || secure) return null
        return QuickActions(clipboard(), canUndo())
    }

    /** Whether an empty field's line goes to the tools instead of the sentence starters it would
     * otherwise offer: the lab is on and the field has no text before the cursor or after it. The
     * text after the cursor is read only once the lab is on and nothing comes before. */
    fun showsInEmptyField(enabled: Boolean, before: String, after: () -> String?): Boolean =
        enabled && before.isEmpty() && after().isNullOrEmpty()

    /** Whether the line after a sentence's end (". ", "! ", "? " or a new line, quotes and brackets allowed before the
     * space) goes to the tools instead of sentence starters (Labs › Keyboard › Keyboard tools between words, #3235).
     * [enabled] is that lab and Keyboard tools both on; an empty field is [showsInEmptyField]'s. */
    fun showsAfterSentence(enabled: Boolean, before: String): Boolean =
        enabled && before.isNotEmpty() && TypingWord.startsSentence(before)
}
