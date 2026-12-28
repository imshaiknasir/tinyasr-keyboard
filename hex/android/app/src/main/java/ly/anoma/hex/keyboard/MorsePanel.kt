package ly.anoma.hex.keyboard

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.util.TypedValue
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

internal object MorseCode {
    const val MAX_LENGTH = 7
    val characters get() = text.keys
    private val text: Map<Char, String> = linkedMapOf(
        'A' to ".-", 'B' to "-...", 'C' to "-.-.", 'D' to "-..", 'E' to ".",
        'F' to "..-.", 'G' to "--.", 'H' to "....", 'I' to "..", 'J' to ".---",
        'K' to "-.-", 'L' to ".-..", 'M' to "--", 'N' to "-.", 'O' to "---",
        'P' to ".--.", 'Q' to "--.-", 'R' to ".-.", 'S' to "...", 'T' to "-",
        'U' to "..-", 'V' to "...-", 'W' to ".--", 'X' to "-..-", 'Y' to "-.--",
        'Z' to "--..",
        '0' to "-----", '1' to ".----", '2' to "..---", '3' to "...--", '4' to "....-",
        '5' to ".....", '6' to "-....", '7' to "--...", '8' to "---..", '9' to "----.",
        '.' to ".-.-.-", ',' to "--..--", '?' to "..--..", '\'' to ".----.", '!' to "-.-.--",
        '/' to "-..-.", '(' to "-.--.", ')' to "-.--.-", '&' to ".-...", ':' to "---...",
        ';' to "-.-.-.", '=' to "-...-", '+' to ".-.-.", '-' to "-....-", '_' to "..--.-",
        '"' to ".-..-.", '$' to "...-..-", '@' to ".--.-.",
    )
    private val symbols: Map<String, Char> = text.entries.associate { (character, code) -> code to character }

    fun encode(character: Char): String? = text[character] ?: text[character.uppercaseChar()]

    fun decode(code: String): Char? = symbols[code]
}

internal class MorseInput {
    var code = ""
        private set
    var caps = false
        private set

    val decoded: Char? get() = MorseCode.decode(code)
    val letter: Char? get() = decoded?.let { if (caps) it.uppercaseChar() else it.lowercaseChar() }

    fun dot() = append('.')
    fun dash() = append('-')

    fun toggleCaps() { caps = !caps }

    fun deleteSymbol(): Boolean {
        if (code.isEmpty()) return false
        code = code.dropLast(1)
        return true
    }

    fun commitLetter(): Char? {
        val value = letter ?: return null
        code = ""
        return value
    }

    fun commitForSpace(): Char? {
        val value = letter
        code = ""
        return value
    }

    fun clear() {
        code = ""
        caps = false
    }

    private fun append(symbol: Char) {
        if (code.length < MorseCode.MAX_LENGTH) code += symbol
    }
}

internal class MorsePanel(context: Context, private val ime: HexKeyboard, private val close: () -> Unit) :
    LinearLayout(context) {
    companion object { const val HEIGHT_DP = 200 }

    private val input = MorseInput()
    private val ink = context.getColor(R.color.ink)
    private val preview = TextView(context)
    private val capsButton: Button
    private val deleteButton: Button
    private val commitButton: Button
    private val dotButton: Button
    private val dashButton: Button
    private val spaceButton: Button
    private val closeButton: Button

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(8), dp(6), dp(8), dp(6))
        minimumHeight = dp(HEIGHT_DP)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(HEIGHT_DP))
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES

        preview.apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20f)
            useInter(600)
            setTextColor(ink)
            includeFontPadding = false
            isSingleLine = true
            accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        addView(preview, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)))

        dotButton = Button(context)
        styleKey(dotButton, "·", "Dot", 24f) { input.dot(); render() }
        dashButton = Button(context)
        styleKey(dashButton, "–", "Dash", 24f) { input.dash(); render() }
        deleteButton = Button(context)
        styleKey(deleteButton, "Delete", "Delete text", 16f) { delete() }
        addRow(dp(56), dotButton, dashButton, deleteButton)

        capsButton = Button(context)
        styleKey(capsButton, "Aa", "Capital letters, off", 18f) { input.toggleCaps(); render() }
        commitButton = Button(context)
        styleKey(commitButton, "Letter", "Commit letter", 16f) { commitLetter() }
        spaceButton = Button(context)
        styleKey(spaceButton, "Space", "Space", 16f) { space() }
        closeButton = Button(context)
        styleKey(closeButton, "Close", "Close Morse input", 16f) { closePanel() }
        addRow(dp(56), capsButton, commitButton, spaceButton, closeButton)

        render()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    private fun keyShape(colorId: Int) = GradientDrawable().apply {
        cornerRadius = KeyboardMetrics.CORNER * resources.displayMetrics.density
        setColor(context.getColor(colorId))
    }

    private fun keyBackground() = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), keyShape(R.color.pressed))
        addState(intArrayOf(android.R.attr.state_selected), keyShape(R.color.modifier))
        addState(intArrayOf(), keyShape(R.color.key))
    }

    private fun styleKey(button: Button, label: String, description: String, size: Float, click: () -> Unit) {
        button.text = label
        button.contentDescription = description
        button.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size)
        button.useInter(500)
        button.includeFontPadding = false
        button.isAllCaps = false
        button.setTextColor(ink)
        button.gravity = Gravity.CENTER
        button.minWidth = dp(48)
        button.minHeight = dp(48)
        button.setPadding(dp(4), 0, dp(4), 0)
        button.background = keyBackground()
        button.stateListAnimator = null
        button.isFocusable = true
        button.isClickable = true
        button.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        button.setOnClickListener { click() }
    }

    private fun addRow(height: Int, vararg buttons: Button) {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        for ((index, button) in buttons.withIndex()) {
            val params = LinearLayout.LayoutParams(0, height, 1f).apply {
                if (index > 0) marginStart = dp(4)
            }
            row.addView(button, params)
        }
        addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height).apply { topMargin = dp(4) })
    }

    private fun render() {
        val code = input.code
        val letter = input.letter
        preview.text = when {
            code.isEmpty() -> "Morse  ·  preview"
            letter != null -> "$code   →   $letter"
            else -> "$code   →   ?"
        }
        preview.contentDescription = when {
            code.isEmpty() -> "Morse input, no pattern yet"
            letter != null -> "Morse pattern $code, preview letter $letter"
            else -> "Morse pattern $code, no matching letter"
        }
        capsButton.isSelected = input.caps
        capsButton.contentDescription = if (input.caps) "Capital letters, on" else "Capital letters, off"
        deleteButton.contentDescription = if (code.isEmpty()) "Delete text" else "Delete Morse symbol"
        commitButton.isEnabled = letter != null
        commitButton.alpha = if (letter != null) 1f else 0.45f
        commitButton.contentDescription = if (letter != null) "Commit letter $letter" else "Commit letter, no letter to commit"
    }

    private fun commitLetter() {
        val letter = input.commitLetter() ?: return
        ime.engine.type(letter.toString())
        render()
    }

    private fun space() {
        val pending = input.commitForSpace()
        if (pending != null) ime.engine.type(pending.toString())
        ime.engine.space()
        render()
    }

    private fun delete() {
        if (input.deleteSymbol()) {
            render()
            return
        }
        ime.engine.delete()
        render()
    }

    private fun closePanel() {
        input.clear()
        render()
        close()
    }

    override fun onDetachedFromWindow() {
        input.clear()
        render()
        super.onDetachedFromWindow()
    }
}
