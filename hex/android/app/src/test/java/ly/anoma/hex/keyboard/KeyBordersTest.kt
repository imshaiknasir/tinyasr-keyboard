package ly.anoma.hex.keyboard

import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.view.inputmethod.EditorInfo
import java.io.File
import kotlin.math.pow
import javax.xml.parsers.DocumentBuilderFactory
import ly.anoma.hex.KeyboardTheme
import ly.anoma.hex.speech.SpeechPhase
import ly.anoma.hex.R
import ly.anoma.hex.typing.TypingPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyBordersTest {
    private val store = PreferenceStore()
    private val prefs = TypingPreferences(store)
    private val light = Configuration.UI_MODE_NIGHT_NO
    private val dark = Configuration.UI_MODE_NIGHT_YES

    @Test fun themeDefaultsToSystemAndSurvivesReopening() {
        assertEquals(KeyboardTheme.System, prefs.theme)
        store.edit().putString(TypingPreferences.THEME, "unknown").apply()
        assertEquals(KeyboardTheme.System, prefs.theme)
        prefs.keyBorders = false
        for (theme in listOf(KeyboardTheme.Dark, KeyboardTheme.Light, KeyboardTheme.System)) {
            prefs.theme = theme
            val reopened = TypingPreferences(store)
            assertEquals(theme, reopened.theme)
            assertFalse(reopened.keyBorders)
        }
    }

    @Test fun themeOverridesBothPalettesAndReturningToSystemTracksAndroidAgain() {
        for (borders in listOf(true, false)) {
            prefs.keyBorders = borders
            for (system in listOf(light, dark)) {
                val mode = system or Configuration.UI_MODE_TYPE_CAR
                prefs.theme = KeyboardTheme.Light
                assertEquals(light, prefs.keyAppearance(mode).nightMode)
                prefs.theme = KeyboardTheme.Dark
                assertEquals(dark, prefs.keyAppearance(mode).nightMode)
                prefs.theme = KeyboardTheme.System
                assertEquals(system, prefs.keyAppearance(mode).nightMode)
            }
        }
    }

    @Test fun recordingAndSettingsContrastOnBothOverriddenPalettes() {
        for (system in listOf(light, dark)) {
            prefs.theme = if (system == light) KeyboardTheme.Dark else KeyboardTheme.Light
            val colors = palette(prefs.keyAppearance(system).nightMode)
            val ink = colors.getValue(R.color.ink)
            val quiet = colors.getValue(R.color.quiet)
            val well = colors.getValue(R.color.sheet)
            for (surface in listOf(well, colors.getValue(R.color.keyboard), colors.getValue(R.color.page))) {
                assertTrue(contrast(ink, surface) >= 4.5)
                assertTrue(contrast(quiet, surface) >= 4.5)
            }
            for (button in listOf(R.color.key, R.color.modifier, R.color.pressed)) {
                assertTrue(contrast(ink, colors.getValue(button)) >= 3.0)
            }
            for (phase in SpeechPhase.entries) {
                val meter = voiceBarMeter(phase)
                assertEquals(phase != SpeechPhase.Idle, meter.visible)
                if (!meter.visible) continue
                for (level in listOf(0.004f, 0.0041f, 1f).map(WaveMeter::level)) {
                    val color = if (meter.quiet || !WaveMeter.energetic(level)) quiet else ink
                    val alpha = WaveMeter.alpha(level, meter.quiet)
                    // Composite the solid centre of the gradient over the recording well.
                    fun channel(shift: Int) = (((color shr shift and 255) * alpha +
                        (well shr shift and 255) * (255 - alpha)) / 255) shl shift
                    val stroke = channel(16) or channel(8) or channel(0)
                    assertTrue("$phase at $level", contrast(stroke, well) >= 3.0)
                }
            }
        }
    }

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

    @Test fun borderlessControlsKeepOnlyTheThreeRoundedFills() {
        prefs.keyBorders = false
        prefs.keyColors = true
        prefs.keyColor = KeyColor.Navy
        for (mode in listOf(light, dark)) {
            val colors = palette(mode)
            val paints = KeyPaints(prefs.keyAppearance(mode), colors::getValue)
            val keyboard = colors.getValue(R.color.keyboard)
            val pressed = colors.getValue(R.color.pressed)
            for (role in listOf(KeyRole.Shift, KeyRole.Backspace, KeyRole.Emoji)) {
                val fill = if (role == KeyRole.Emoji) paints.key else paints.modifier
                assertEquals(KeyBackground(Color.TRANSPARENT, pressed), paints.background(role, fill))
            }
            val action = KeyBackground(colors.getValue(R.color.borderless_action), pressed, pill = true)
            val space = KeyBackground(colors.getValue(R.color.borderless_space), pressed, pill = true)
            assertEquals(action, paints.background(KeyRole.Mode, paints.modifier))
            assertEquals(action, paints.background(KeyRole.Enter, paints.modifier))
            assertEquals(space, paints.background(KeyRole.Space, paints.key))
            assertEquals(space, paints.background(KeyRole.Space, paints.modifier)) // numeric pad
            assertNotEquals(action.resting, space.resting)
            for (face in listOf(action, space)) {
                assertNotEquals(keyboard, face.resting)
                assertNotEquals(face.resting, face.pressed)
                assertNotEquals(Color.TRANSPARENT, face.resting)
            }
            assertNull(paints.action(EditorInfo.IME_ACTION_SEND))
            assertEquals(colors.getValue(R.color.key), paints.key) // emoji search field
            for (background in listOf(keyboard, action.resting, pressed)) {
                assertTrue(contrast(paints.ink, background) >= 4.5)
            }
            assertTrue(contrast(paints.spaceInk, space.resting) >= 4.5)
            assertTrue(contrast(paints.spaceInk, pressed) >= 4.5)
        }
    }

    @Test fun roundedControlsScaleInsideTheFaceWithoutChangingKeyDimensions() {
        prefs.keyBorders = false
        val paints = KeyPaints(prefs.keyAppearance(dark), palette(dark)::getValue)
        for (role in listOf(KeyRole.Space, KeyRole.Mode, KeyRole.Enter)) {
            val face = paints.background(role, paints.modifier)
            assertEquals(11f, face.inset(100f), 0.001f)
            assertEquals(39f, face.radius(360f, 100f), 0.001f)
            assertEquals(19.5f, face.radius(64f, 50f), 0.001f)
            assertEquals(15f, face.radius(30f, 50f), 0.001f)
        }
    }

    @Test fun borderedControlsRetainOriginalFillsAndThemedEnterActions() {
        for (mode in listOf(light, dark)) {
            val colors = palette(mode)
            for (theme in KeyColor.entries) {
                prefs.keyColors = true
                prefs.keyColor = theme
                prefs.keyBorders = false
                prefs.keyBorders = true
                val paints = KeyPaints(prefs.keyAppearance(mode), colors::getValue)
                assertEquals(theme, paints.color)
                assertEquals(paints.quiet, paints.spaceInk)
                for (role in KeyRole.entries) {
                    val fill = if (role == KeyRole.Space || role == KeyRole.Emoji) paints.key else paints.modifier
                    assertEquals(KeyBackground(fill, paints.pressed), paints.background(role, fill))
                }
                val action = paints.action(EditorInfo.IME_ACTION_SEND)
                assertEquals(theme.keys?.actionFill, action)
                if (action != null) {
                    val face = paints.background(KeyRole.Enter, action, paints.actionPressed)
                    assertEquals(KeyBackground(action, theme.keys!!.actionPressedFill), face)
                }
            }
        }
    }

    private fun contrast(first: Int, second: Int): Double {
        fun luminance(rgb: Int): Double {
            fun channel(shift: Int): Double {
                val c = ((rgb ushr shift) and 255) / 255.0
                return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
            }
            return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
        }
        val a = luminance(first)
        val b = luminance(second)
        return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
    }

    @Test fun characterAndPunctuationFillsDisappearWithoutChangingThePalette() {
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
