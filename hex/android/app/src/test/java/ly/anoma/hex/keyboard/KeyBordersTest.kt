package ly.anoma.hex.keyboard

import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import ly.anoma.hex.R
import ly.anoma.hex.typing.TypingPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyBordersTest {
    private val store = PreferenceStore()
    private val prefs = TypingPreferences(store)
    private val light = Configuration.UI_MODE_NIGHT_NO
    private val dark = Configuration.UI_MODE_NIGHT_YES

    @Test fun bordersDefaultOnAndSurviveReopeningInBothDirections() {
        assertTrue(prefs.keyBorders)
        prefs.keyBorders = false
        val reopened = TypingPreferences(store)
        assertFalse(reopened.keyBorders)
        reopened.keyBorders = true
        assertTrue(TypingPreferences(store).keyBorders)
    }

    @Test fun bordersAndSwipeSettingsAreIndependent() {
        prefs.swipe = false
        prefs.swipeTrail = false
        prefs.keyBorders = false
        assertFalse(prefs.swipe)
        assertFalse(prefs.swipeTrail)
        prefs.swipe = true
        assertFalse(prefs.keyBorders)
        prefs.keyBorders = true
        assertTrue(prefs.swipe)
        assertFalse(prefs.swipeTrail)
    }

    @Test fun borderlessUsesSystemInkAndRestoresTheSavedTheme() {
        prefs.keyColors = true
        prefs.keyColor = KeyColor.Navy
        val original = prefs.keyAppearance(light)
        assertEquals(KeyColor.Navy, original.color)
        prefs.keyBorders = false
        val reopened = TypingPreferences(store)
        assertTrue(reopened.keyColors)
        assertEquals(KeyColor.Navy, reopened.keyColor)
        assertEquals(KeyColor.Automatic, reopened.keyAppearance(light).color)
        assertEquals(KeyColor.Automatic, reopened.keyAppearance(dark).color)
        reopened.keyBorders = true
        assertEquals(original, reopened.keyAppearance(light))
    }

    @Test fun themeChangesWhileBorderlessTakeEffectOnlyWhenBordersReturn() {
        prefs.keyBorders = false
        val before = prefs.keyAppearance(dark)
        prefs.keyColor = KeyColor.White
        prefs.keyColors = true
        assertEquals(before, prefs.keyAppearance(dark))
        prefs.keyBorders = true
        assertEquals(KeyColor.White, prefs.keyAppearance(dark).color)
        prefs.keyColors = false
        prefs.keyBorders = false
        prefs.keyBorders = true
        assertEquals(KeyColor.Automatic, prefs.keyAppearance(dark).color)
        assertEquals(KeyColor.White, prefs.keyColor)
    }

    @Test fun systemNightChangesInvalidateBothStylesButUnrelatedModeBitsDoNot() {
        for (borders in listOf(true, false)) {
            prefs.keyBorders = borders
            val day = prefs.keyAppearance(light)
            val night = prefs.keyAppearance(dark)
            assertNotEquals(day, night)
            assertEquals(day, prefs.keyAppearance(light or Configuration.UI_MODE_TYPE_NORMAL))
            assertEquals(night, prefs.keyAppearance(dark or Configuration.UI_MODE_TYPE_CAR))
            assertNotEquals(night, prefs.keyAppearance(Configuration.UI_MODE_NIGHT_UNDEFINED))
        }
    }

    @Test fun savedThemeReturnsAfterSystemPaletteChanges() {
        prefs.keyColor = KeyColor.Navy
        prefs.keyColors = true
        fun paints(mode: Int) = KeyPaints(prefs.keyAppearance(mode), palette(mode)::getValue)
        val themed = paints(light)
        prefs.keyBorders = false
        val day = paints(light)
        val night = paints(dark)
        assertNotEquals(day.ink, night.ink)
        assertNotEquals(day.pressed, night.pressed)
        assertEquals(day.ink, paints(light).ink)
        prefs.keyBorders = true
        val restored = paints(dark)
        assertEquals(KeyColor.Navy.keys!!.keyFill, restored.character)
        assertEquals(themed.ink, restored.ink)
        assertEquals(themed.pressed, restored.pressed)
    }

    // Read the same solid colours as the app without needing a device or a mocked Android Context.
    private fun palette(mode: Int): Map<Int, Int> {
        val folder = if (mode == dark) "values-night" else "values"
        val xml = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/$folder/colors.xml"))
        val colors = xml.getElementsByTagName("color")
        return (0 until colors.length).associate { index ->
            val node = colors.item(index)
            val id = R.color::class.java.getField(node.attributes.getNamedItem("name").nodeValue).getInt(null)
            val hex = node.textContent.trim().removePrefix("#")
            id to (if (hex.length == 6) "ff$hex" else hex).toLong(16).toInt()
        }
    }

    @Test fun onlyRestingCharacterAndPunctuationFillsDisappear() {
        for (mode in listOf(light, dark)) {
            val palette = palette(mode)
            fun system(id: Int) = palette.getValue(id)
            prefs.keyBorders = true
            val on = KeyPaints(prefs.keyAppearance(mode), ::system)
            prefs.keyBorders = false
            val off = KeyPaints(prefs.keyAppearance(mode), ::system)
            assertEquals(system(R.color.key), on.character)
            assertEquals(system(R.color.modifier), on.punctuation)
            assertEquals(Color.TRANSPARENT, off.character)
            assertEquals(Color.TRANSPARENT, off.punctuation)
            assertEquals(on.key, off.key)
            assertEquals(on.modifier, off.modifier)
            assertEquals(system(R.color.ink), off.ink)
            assertEquals(system(R.color.quiet), off.quiet)
            assertEquals(system(R.color.pressed), off.pressed)
            assertEquals(on.pressed, off.pressed)
            assertNotEquals(off.character, off.pressed)
            assertNotEquals(system(R.color.keyboard), off.pressed)
            assertNotEquals(system(R.color.keyboard), off.ink)
        }
    }
}

/** Only the preference operations used here are supported. Changes become visible on apply. */
private class PreferenceStore : SharedPreferences {
    private val values = mutableMapOf<String, Any?>()
    override fun getBoolean(key: String, fallback: Boolean) = values[key] as? Boolean ?: fallback
    override fun getString(key: String, fallback: String?) = values[key] as? String ?: fallback
    override fun edit() = object : SharedPreferences.Editor {
        private val pending = mutableMapOf<String, Any?>()
        override fun putBoolean(key: String, value: Boolean) = apply { pending[key] = value }
        override fun putString(key: String, value: String?) = apply { pending[key] = value }
        override fun apply() { values.putAll(pending) }
        override fun clear() = error("Unexpected clear")
        override fun remove(key: String) = error("Unexpected removal")
        override fun commit() = error("Unexpected commit")
        override fun putInt(key: String, value: Int) = error("Unexpected int")
        override fun putLong(key: String, value: Long) = error("Unexpected long")
        override fun putFloat(key: String, value: Float) = error("Unexpected float")
        override fun putStringSet(key: String, values: MutableSet<String>?) = error("Unexpected set")
    }
    override fun contains(key: String) = key in values
    override fun getAll() = values.toMutableMap()
    override fun getInt(key: String, fallback: Int) = error("Unexpected int")
    override fun getLong(key: String, fallback: Long) = error("Unexpected long")
    override fun getFloat(key: String, fallback: Float) = error("Unexpected float")
    override fun getStringSet(key: String, fallback: MutableSet<String>?) = error("Unexpected set")
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = error("Unexpected listener")
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = error("Unexpected listener")
}
