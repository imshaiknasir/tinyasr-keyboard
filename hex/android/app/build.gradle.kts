import java.awt.AlphaComposite
import java.awt.Image
import java.awt.BasicStroke
import java.awt.Color
import java.awt.RenderingHints
import java.awt.geom.Path2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.*
import java.security.MessageDigest

plugins {
    id("com.android.application")
    kotlin("android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Labs › Dictation sounds plays desktop Hex's own sound sets, read from the repository rather than copied: the
// dictation sounds of each set only (none of the onboarding sounds), as assets/sounds/<set>/<sound>.wav.
val soundAssets = layout.buildDirectory.dir("generated/sounds/assets")
val prepareDictationSounds by tasks.registering(Sync::class) {
    val sets = listOf("classic", "signature", "click", "soft", "wood", "analog", "thock")
    val sounds = listOf("start", "stop", "done", "cancel", "error")
    from(rootProject.file("../resources/audio/sounds")) {
        sets.forEach { set -> sounds.forEach { include("$set/$it.wav") } }
    }
    into(soundAssets.map { it.dir("sounds") })
}

// Satin steel, sample B. Keep the full adaptive layer opaque and let the launcher mask it.
abstract class GenerateLauncherBackground : DefaultTask() {
    @get:OutputDirectory abstract val output: DirectoryProperty

    @TaskAction
    fun generate() {
        val file = output.get().file("drawable-nodpi/ic_launcher_background.png").asFile
        file.parentFile.mkdirs()
        // The center 72dp of the 108dp layer maps to the original artwork's [0, 1] square.
        val size = 750
        fun coordinate(pixel: Int) = (pixel + 0.5) * 1.5 / size - 0.25
        fun glow(x: Double, width: Double) = exp(-x * x / (2 * width * width))
        val image = BufferedImage(size, size, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until size) for (x in 0 until size) {
            val u = coordinate(x)
            val v = coordinate(y)
            val t = (u + v) / 2
            val k = t + 0.08 * (u - v).pow(2)
            // Signed distance to the rounded rim used by the selected preview.
            val a = abs(u - 0.5) - 0.27
            val b = abs(v - 0.5) - 0.27
            val d = 0.23 - hypot(max(0.0, a), max(0.0, b)) - min(0.0, max(a, b))
            val light = 3 + 24 * (1 - t).pow(3) + 54 * glow(k - 0.25, 0.116) + 16 * glow(k - 0.81, 0.095) +
                100 * glow(d - 0.004, 0.004) * (0.3 + 0.7 * glow(t - 0.22, 0.24)) +
                26 * glow(d - 0.015, 0.013) * (1 - t)
            val rgb = ((light * 0.87).toInt() shl 16) or (light.toInt() shl 8) or (light * 1.13).toInt()
            image.setRGB(x, y, rgb)
        }
        check(ImageIO.write(image, "png", file))

        // Flat mipmaps for bitmap consumers only. The adaptive icon retains its system mask.
        val tile = BufferedImage(500, 500, BufferedImage.TYPE_INT_ARGB)
        val g = tile.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.drawImage(image, -125, -125, null)
            g.scale(5.0, 5.0)
            g.color = Color.WHITE
            g.stroke = BasicStroke(6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            // A4 geometry in the same 100-unit coordinates as ic_launcher_foreground.xml.
            g.draw(Path2D.Double().apply {
                listOf(8, 21, 44, 27, 14, 34, 10).forEachIndexed { i, height ->
                    val x = 21.5 + i * 9.5
                    moveTo(x, 43 - height / 2.0)
                    lineTo(x, 37 + height / 2.0)
                }
                moveTo(24.0, 68.0)
                lineTo(24.0, 74.0)
                lineTo(76.0, 74.0)
                lineTo(76.0, 68.0)
            })
        } finally {
            g.dispose()
        }
        val sizes = mapOf("mdpi" to 48, "hdpi" to 72, "xhdpi" to 96, "xxhdpi" to 144, "xxxhdpi" to 192)
        for ((density, px) in sizes) {
            val bitmap = BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB)
            val canvas = bitmap.createGraphics()
            try {
                canvas.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                val side = px.toDouble()
                val arc = side * 0.46 // 23% corner radius
                canvas.fill(RoundRectangle2D.Double(0.0, 0.0, side, side, arc, arc))
                canvas.composite = AlphaComposite.SrcIn
                canvas.drawImage(tile.getScaledInstance(px, px, Image.SCALE_AREA_AVERAGING), 0, 0, null)
            } finally {
                canvas.dispose()
            }
            val png = output.get().file("mipmap-$density/ic_launcher.png").asFile
            png.parentFile.mkdirs()
            check(ImageIO.write(bitmap, "png", png))
        }
        // In-app Hex+ mark: the same satin tile, not the adaptive XML Compose cannot paint.
        val plus = output.get().file("drawable-nodpi/ic_hex_plus.png").asFile
        plus.parentFile.mkdirs()
        output.get().file("mipmap-xxxhdpi/ic_launcher.png").asFile.copyTo(plus, overwrite = true)
    }
}

android {
    namespace = "ly.anoma.hex"
    compileSdk = 36
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "io.github.imshaiknasir.hexplus"
        testInstrumentationRunner = "ly.anoma.hex.OfflineTest"
        minSdk = 31
        targetSdk = 36
        // CI counts first-parent commits since the last manually numbered release.
        val offset = providers.gradleProperty("hexReleaseOffset").orNull?.toInt() ?: 0
        require(offset in 0..999994)
        versionCode = 8 + offset
        versionName = "0.2.${5 + offset}"
        // Labs › Diagnostics: Hex Preview and debug builds (below), never the Play release.
        buildConfigField("boolean", "DIAGNOSTICS", "false")
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild.cmake {
            arguments += listOf("-DANDROID_STL=c++_static", "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON")
            targets += listOf("hextiny")
        }
    }
    externalNativeBuild.cmake {
        path = file("src/main/cpp/CMakeLists.txt")
        version = "3.22.1"
    }
    sourceSets["debug"].java.srcDir("src/play/java")
    packaging.resources.excludes += "DebugProbesKt.bin"
    buildFeatures { compose = true; buildConfig = true }
    // TypingModel.asset maps each typing file through openFd, which fails on a compressed asset (TypingAssetsTest).
    // Labs › Dictation sounds hands SoundPool each sound through openFd too.
    androidResources { noCompress += listOf("bin", "hextm", "valid", "capitals", "spellings", "wav", "tzf", "onnx", "ort") }
    sourceSets["main"].jniLibs.srcDir(rootProject.file("local-tinyasr/jniLibs"))
    sourceSets["androidTest"].assets.srcDir(rootProject.file("local-tinyasr/test-assets"))
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("history"))
    sourceSets["main"].assets.srcDir(soundAssets)
    sourceSets["main"].assets.srcDir(rootProject.file("local-tinyasr/assets"))

    sourceSets["test"].resources.srcDir("../../tests/fixtures/hex-words")
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

androidComponents {
    beforeVariants { it.enable = it.buildType == "debug" }
    onVariants { variant ->
        val background = tasks.register<GenerateLauncherBackground>("${variant.name}LauncherBackground")
        variant.sources.res?.addGeneratedSourceDirectory(background, GenerateLauncherBackground::output)
    }
}
kotlin.compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
// Unmodified InterVariable.ttf from rsms/inter v4.1, stored locally for offline builds.
val verifyInter by tasks.registering {
    val font = file("src/main/res/font/inter_variable.ttf")
    inputs.file(font)
    doLast {
        check(MessageDigest.getInstance("SHA-256").digest(font.readBytes()).joinToString("") { "%02x".format(it) }
            == "4989b125924991b90d05b2d16e0e388c48f7d5bb8b30539bbf9c755278d0ccaf") { "Inter v4.1 checksum mismatch" }
    }
}
// Pin the licensed HXTM files. An older prototype word-pair list cannot slip into an APK.
val verifyTypingModels by tasks.registering {
    val dir = file("src/main/assets/typing")
    val names = listOf("en.hextm", "es.hextm", "de.hextm", "nb.hextm", "fr.hextm", "it.hextm", "pt.hextm", "en.valid",
        "es.valid", "de.valid", "nb.valid", "fr.valid", "it.valid", "pt.valid",
        "en.capitals", "es.capitals", "de.capitals", "fr.capitals", "it.capitals", "pt.capitals", "en.spellings")
    val manifest = dir.resolve("SHA256SUMS")
    inputs.files(names.map(dir::resolve) + manifest)
    doLast {
        val entries = manifest.readLines().map { it.trim().split(Regex("\\s+")) }.associate { it.last() to it.first() }
        check(entries.keys == names.toSet())
        for (name in names) {
            val actual = MessageDigest.getInstance("SHA-256").digest(dir.resolve(name).readBytes()).joinToString("") { "%02x".format(it) }
            check(entries[name] == actual) { "Unverified typing model: $name" }
        }
    }
}
// Also enforce the Hindi pin when Gradle is invoked without the Python preflight.
val verifyHindiPack by tasks.registering {
    val kit = rootProject.file("local-tinyasr")
    val hindi = kit.resolve("assets/hi-mr-ur.tzf")
    if (kit.exists()) inputs.file(hindi)
    doLast {
        if (kit.exists()) {
            val hash = MessageDigest.getInstance("SHA-256")
            hindi.inputStream().buffered().use { input ->
                val buffer = ByteArray(65536)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    hash.update(buffer, 0, count)
                }
            }
            check(hash.digest().joinToString("") { "%02x".format(it) } ==
                "8b936c34c4aa1857425c016e5e304db87419129d3509835fd539ade5ddd4a133") { "Unverified Hindi pack" }
        }
    }
}
tasks.named("preBuild").configure { dependsOn(prepareDictationSounds, verifyInter, verifyTypingModels, verifyHindiPack) }
// Every native library the APK ships, Hex's own and AndroidX's prebuilt ones, gets the check Hex's get when they are built
// (src/main/cpp/check-imports.cmake): no call that starts, replaces or traces a process or loads a shared object, and
// nothing exported but JNI entry points.
tasks.matching { it.name.matches(Regex("merge(Debug|Release|Preview)NativeLibs")) }.configureEach {
    val script = file("src/main/cpp/check-imports.cmake")
    val suffix = if (File.separatorChar == '\\') ".exe" else ""
    val cmake = android.sdkDirectory.resolve("cmake/3.22.1/bin/cmake$suffix")
    val nm = android.ndkDirectory.resolve("toolchains/llvm/prebuilt").listFiles().orEmpty().map { it.resolve("bin/llvm-nm$suffix") }
    doLast {
        val tool = nm.first { it.canExecute() }
        val libraries = outputs.files.asFileTree.matching { include("**/*.so") }.files
        check(libraries.isNotEmpty()) { "No native libraries to check" }
        for (library in libraries) {
            val process = ProcessBuilder(cmake.path, "-DNM=${tool.path}", "-DLIB=${library.path}", "-P", script.path)
                .redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().readText()
            check(process.waitFor() == 0) { output.trim() }
        }
    }
}

dependencies {
    implementation("androidx.activity:activity-compose:1.10.1")
    // The style bundle Android's password managers require to render inline suggestions in the strip.
    implementation("androidx.autofill:autofill:1.1.0")
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.compose.material3:material3")
    // The keyboard's emoji panel (Apache 2.0): categories, recents and skin tones, all kept on the device.
    implementation("androidx.emoji2:emoji2-emojipicker:1.7.0")
    testImplementation("junit:junit:4.13.2")
}
