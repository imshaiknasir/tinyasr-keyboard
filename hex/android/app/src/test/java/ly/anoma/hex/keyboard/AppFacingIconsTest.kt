package ly.anoma.hex.keyboard

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** App-facing Hex+ and dictation icons, with the old hexagon gone from UI sources. */
class AppFacingIconsTest {
    private val main = File("src/main")
    private val java = File(main, "java/ly/anoma/hex")

    @Test fun landingAndSettingsHeadersUseTheSelectedHexPlusIcon() {
        val setup = File(java, "LocalSetup.kt").readText()
        val activity = File(java, "MainActivity.kt").readText()
        val settings = File(java, "HexSettings.kt").readText()
        val tile = File(java, "QuickDictation.kt").readText()
        assertTrue(setup.contains("painterResource(R.drawable.ic_hex_plus)"))
        assertTrue(activity.contains("painterResource(R.drawable.ic_hex_plus)"))
        assertTrue(settings.contains("painterResource(R.drawable.ic_hex_plus)"))
        assertTrue(tile.contains("Icon.createWithResource(context, R.drawable.ic_hex_plus_mono)"))
        assertFalse(tile.contains("R.drawable.ic_hex_plus)"))
        assertFalse(setup.contains("hex_mark"))
        assertFalse(activity.contains("hex_mark"))
        assertFalse(settings.contains("hex_mark"))
        assertFalse(tile.contains("hex_mark"))
        assertTrue(setup.contains("Image(painterResource(R.drawable.ic_hex_plus)"))
        assertTrue(setup.contains("RoundedCornerShape(percent = 23)"))
        assertTrue(activity.contains("RoundedCornerShape(percent = 23)"))
        assertTrue(settings.contains("RoundedCornerShape(percent = 23)"))
        assertFalse(setup.contains("RoundedCornerShape(6.dp)"))
        assertFalse(activity.contains("clip(RoundedCornerShape(6.dp))"))
        assertFalse(settings.contains("clip(RoundedCornerShape(6.dp))"))
    }

    @Test fun quickSettingsPromptUsesATintableHexPlusMark() {
        val tile = File(java, "QuickDictation.kt").readText()
        val mono = File(main, "res/drawable/ic_hex_plus_mono.xml").readText()
        val launcher = File(main, "res/drawable/ic_launcher_foreground.xml").readText()
        assertTrue(tile.contains("R.drawable.ic_hex_plus_mono"))
        assertFalse(tile.contains("R.drawable.ic_hex_plus)"))
        assertFalse(tile.contains("hex_mark"))
        assertTrue(mono.contains("android:width=\"24dp\""))
        assertTrue(mono.contains("android:strokeColor=\"#FFFFFF\""))
        assertFalse(mono.contains("android:fillColor"))
        assertTrue(mono.contains("M21.5,39 V41 M31,32.5 V47.5 M40.5,21 V59"))
        assertTrue(launcher.contains("M21.5,39 V41 M31,32.5 V47.5 M40.5,21 V59"))
    }

    @Test fun stripAndCollapsedVoiceBarIdleKeysUseTheMicrophone() {
        val strip = File(java, "keyboard/StripView.kt").readText()
        val bar = File(java, "keyboard/VoiceBarView.kt").readText()
        assertTrue(strip.contains("mark.setImageResource(R.drawable.ic_mic)"))
        assertTrue(strip.contains("hexFace.background = pressable(key)"))
        assertTrue(bar.contains("R.drawable.ic_mic else R.drawable.ic_check"))
        assertFalse(strip.contains("hex_mark"))
        assertFalse(bar.contains("hex_mark"))
        assertTrue(File(main, "res/drawable/ic_mic.xml").readText().contains("M12,3 C10.6,3"))
    }

    @Test fun dictationGesturesAndIdentifiersStayOnTheSameKey() {
        val strip = File(java, "keyboard/StripView.kt").readText()
        assertTrue(strip.contains("private val hexKey = FrameLayout(context)"))
        assertTrue(strip.contains("setOnClickListener { ime.toggleSpeech() }"))
        assertTrue(strip.contains("setOnTouchListener { v, e -> hexTouch(v, e) }"))
        assertTrue(strip.contains("held = ime.beginSpeech()"))
        assertTrue(strip.contains("if (held) ime.finishSpeech() else if (tracking) v.performClick()"))
        assertTrue(strip.contains("host.openMenu()"))
        assertTrue(strip.contains("ime.feedback.hexKeyLeft"))
        assertTrue(strip.contains("internal fun tapSuggestionSlot("))
        val prefs = File(java, "typing/TypingPreferences.kt").readText()
        assertTrue(prefs.contains("var hexKeyLeft: Boolean"))
        assertTrue(prefs.contains("const val HEX_KEY_LEFT = \"hexKeyLeft\""))
    }

    @Test fun oldHexagonIsUnusedInAppSourcesAndThePinnedInputRemains() {
        val hits = java.walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            file.readLines().mapIndexedNotNull { index, line ->
                if (line.contains("hex_mark")) "${file.relativeTo(java)}:${index + 1}" else null
            }
        }.toList()
        assertEquals(emptyList<String>(), hits)
        val xmlHits = File(main, "res").walkTopDown().filter { it.extension == "xml" && it.name != "hex_mark.xml" }
            .filter { it.readText().contains("hex_mark") }.map { it.path }.toList()
        assertEquals(emptyList<String>(), xmlHits)
        assertTrue(File(main, "res/drawable/hex_mark.xml").isFile)
    }

    @Test fun launcherIdentityPermissionsAndWaveformStay() {
        val manifest = File(main, "AndroidManifest.xml").readText()
        val gradle = File("build.gradle.kts").readText()
        assertTrue(gradle.contains("applicationId = \"io.github.imshaiknasir.hexplus\""))
        assertTrue(gradle.contains("drawable-nodpi/ic_hex_plus.png"))
        assertTrue(gradle.contains("addGeneratedSourceDirectory(background, GenerateLauncherBackground::output)"))
        assertTrue(gradle.contains("mipmap-xxxhdpi/ic_launcher.png"))
        val generated = File("build/generated/res/debugLauncherBackground/drawable-nodpi/ic_hex_plus.png")
        if (generated.isFile) {
            val xxx = File("build/generated/res/debugLauncherBackground/mipmap-xxxhdpi/ic_launcher.png")
            assertTrue(xxx.isFile)
            assertEquals(xxx.readBytes().toList(), generated.readBytes().toList())
        }
        assertTrue(manifest.contains("android:icon=\"@mipmap/ic_launcher\""))
        assertTrue(manifest.contains("android.permission.RECORD_AUDIO"))
        assertTrue(manifest.contains("android.permission.VIBRATE"))
        assertTrue(manifest.contains("android.permission.MODIFY_AUDIO_SETTINGS"))
        for (permission in listOf("INTERNET","REQUEST_INSTALL_PACKAGES","ACCESS_NETWORK_STATE")) {
            val entries = manifest.lineSequence().filter { it.contains("android.permission.$permission\"") }.toList()
            assertEquals(permission, 1, entries.size)
            assertTrue(permission, entries.single().contains("tools:node=\"remove\""))
        }
        val launcher = File(main, "res/mipmap-anydpi-v26/ic_launcher.xml").readText()
        assertTrue(launcher.contains("@drawable/ic_launcher_foreground"))
        assertTrue(launcher.contains("@drawable/ic_launcher_background"))
        val meter = File(java, "keyboard/DotScopeView.kt").readText()
        assertTrue(meter.contains("WaveMeter.waveY"))
        assertTrue(meter.contains("drawPath"))
        assertFalse(meter.contains("drawCircle"))
        assertFalse(meter.contains("TrayBars"))
        assertTrue(File(java, "keyboard/StripView.kt").readText().contains("DotScopeView(context)"))
        assertTrue(File(java, "keyboard/VoiceBarView.kt").readText().contains("DotScopeView(context)"))
    }
}
