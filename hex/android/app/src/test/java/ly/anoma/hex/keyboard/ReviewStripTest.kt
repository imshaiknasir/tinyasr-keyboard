package ly.anoma.hex.keyboard

import java.io.File
import kotlin.math.pow
import org.junit.Assert.*
import org.junit.Test

/** Host checks for the app's actual palettes and view declarations. No Android rendering here. */
class ReviewStripTest {
    private val source = File("src/main/java/ly/anoma/hex/keyboard/VoiceDraft.kt").readText()

    private fun luminance(channels: List<Int>): Double {
        val rgb = channels.map { channel ->
            val v = channel / 255.0
            if (v <= .04045) v / 12.92 else ((v + .055) / 1.055).pow(2.4)
        }
        return .2126 * rgb[0] + .7152 * rgb[1] + .0722 * rgb[2]
    }

    @Test fun editorHintSelectionAndActionsUseContrastingDayAndNightColors() {
        val field = source.substringAfter("private val field = EditText").substringBefore("private val conflictView")
        for (part in listOf("backgroundTintList = null", "setBackgroundColor(context.getColor(R.color.key))",
            "isForceDarkAllowed = false", "setTextColor(ink)", "setHintTextColor(context.getColor(R.color.quiet))",
            "textCursorDrawable =", "setColor(ink)", "Color.argb(56,")) assertTrue(part, field.contains(part))
        for (qualifier in listOf("values", "values-night")) {
            val xml = File("src/main/res/$qualifier/colors.xml").readText()
            fun rgb(name: String) = xml.substringAfter("name=\"$name\">#")
                .substringBefore("<").chunked(2).map { it.toInt(16) }
            val ink = rgb("ink")
            val key = rgb("key")
            val selected = ink.zip(key) { fg,bg -> (56*fg + 199*bg)/255 }
            fun contrast(label: String, fg: List<Int>, bg: List<Int>) {
                val a = luminance(fg)
                val b = luminance(bg)
                val ratio = (maxOf(a,b)+.05)/(minOf(a,b)+.05)
                println("$qualifier $label contrast $ratio")
                assertTrue("$qualifier $label $ratio", ratio >= 4.5)
            }
            contrast("editor", ink, key)
            contrast("hint", rgb("quiet"), key)
            contrast("selected", ink, selected)
            contrast("actions", ink, rgb("keyboard"))
        }
    }

    @Test fun reviewEditorAndActionsOccupySeparateRows() {
        val init = source.substringAfter("    init {").substringBefore("field.doAfterTextChanged")
        assertTrue(init.contains("orientation = VERTICAL"))
        val editor = init.indexOf("addView(field, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))")
        val actions = init.indexOf("addView(actions, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))")
        assertTrue(editor >= 0 && actions > editor)
        assertTrue(source.contains("minHeight = dp(48)"))
        assertTrue(source.contains("actions.addView(it, LayoutParams(0, -2, 1f))"))
        assertTrue(source.contains("if (model.compareVisible) VISIBLE else GONE"))
        assertTrue(source.contains("isVerticalScrollBarEnabled = true"))
    }
}

