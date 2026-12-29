package ly.anoma.hex

import android.content.Context
import android.util.JsonReader
import android.util.JsonToken
import java.io.InputStream
import kotlin.reflect.KMutableProperty0
import ly.anoma.hex.keyboard.*
import ly.anoma.hex.speech.*
import ly.anoma.hex.typing.TypingPreferences
import org.json.JSONObject

/** Flat, versioned JSON. Bind only portable controls, never enumerate the private stores. */
internal class PreferenceBackup(context: Context) {
    private val typing = TypingPreferences(context)
    private val speech = SpeechPreferences(context)
    private val fields = linkedMapOf<String, Field>()
    private class Field(val read: () -> Any, val prepare: (Any) -> (() -> Unit))

    private fun flags(vararg properties: KMutableProperty0<Boolean>) {
        for (p in properties) fields[p.name] = Field(p::get) { raw ->
            require(raw is Boolean)
            val write: () -> Unit = { p.set(raw) }
            write
        }
    }

    private fun choice(key: String, keys: List<String>, get: () -> String, set: (String) -> Unit) {
        fields[key] = Field(get) { raw ->
            require(raw is String && raw in keys)
            val write: () -> Unit = { set(raw) }
            write
        }
    }

    init {
        with(typing) {
            flags(::splitTablet, ::splitLandscape, ::autoCapitalize, ::autocorrect, ::swipe, ::swipeTrail, ::swipeDeleteLetters,
                ::keyBorders, ::hexKeyLeft, ::localCurrency, ::numberRow, ::letterSymbols, ::popups,
                ::emojiSearch, ::emojiFavourites, ::keyboardTools, ::toolsBetweenWords, ::clipboardKeys,
                ::hardwareKeyboard, ::hardwareShortcutHold, ::voiceBarFromMenu, ::voiceBarFirst,
                ::haptics, ::slideTicks, ::holdClick, ::silentKeys, ::smartQuotes, ::nextWordSuggestions, ::emojiSuggestions)
            choice("theme", KeyboardTheme.entries.map { it.key }, { theme.key }) { theme = KeyboardTheme.from(it) }
            choice("height", KeyboardHeight.entries.map { it.key }, { height.key }) {
                height = KeyboardHeight.of(it)
                customHeight = false
            }
            choice("layout", Spoken.entries.map { it.layoutCode } + "device", { layout?.layoutCode ?: "device" }) {
                val selected = Spoken.matching(it)
                if (selected == Spoken.Arabic) arabicLayout = true
                if (selected == Spoken.Korean) koreanLayout = true
                layout = selected
            }
            choice("holdSpace", HoldSpace.entries.map { it.key }, { holdSpace.key }) { holdSpace = HoldSpace.of(it) }
            choice("hardwareShortcut", HardwareShortcut.entries.map { it.key }, { hardwareShortcut.key }) {
                hardwareShortcut = HardwareShortcut.of(it)
            }
        }
        with(speech) {
            choice("autoStop", AutoStop.entries.map { it.name }, { autoStop.name }) { autoStop = AutoStop.valueOf(it) }
            flags(::reviewVoice, ::clean, ::lowercase, ::endWithPeriod, ::formatLists, ::spokenPunctuation, ::signatureSameLine)
            choice("language", TinyAsr.languages.toList() + "auto", { language?.code ?: "auto" }) {
                language = DictationLanguage.matching(it)
            }
            choice("style", Style.entries.filter { it != Style.Verbatim }.map { it.name }, { style.name }) {
                style = Style.valueOf(it)
            }
        }
    }

    fun export(): String = JSONObject().apply {
        put("schema", 1)
        fields.forEach { (key, field) -> put(key, field.read()) }
    }.toString(2)

    class Plan(val changes: Map<String, () -> Unit>) {
        fun applyChanges() = changes.values.forEach { it() }
    }

    // Parse the complete file before offering confirmation. No recursion into unknown JSON.
    fun prepare(input: InputStream): Plan {
        val bytes = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            require(bytes.size() + n <= 32768)
            bytes.write(buffer, 0, n)
        }
        val seen = mutableSetOf<String>()
        val changes = linkedMapOf<String, () -> Unit>()
        JsonReader(bytes.toByteArray().inputStream().reader()).use { reader ->
            reader.beginObject()
            while (reader.hasNext()) {
                val key = reader.nextName()
                require(seen.add(key))
                if (key == "schema") {
                    require(reader.peek() == JsonToken.NUMBER && reader.nextString() == "1")
                    continue
                }
                val field = requireNotNull(fields[key])
                val value: Any = when (reader.peek()) {
                    JsonToken.STRING -> reader.nextString()
                    JsonToken.BOOLEAN -> reader.nextBoolean()
                    else -> error("Invalid setting")
                }
                val write = field.prepare(value)
                if (field.read() != value) changes["$key   →   $value"] = write
            }
            reader.endObject()
            require(reader.peek() == JsonToken.END_DOCUMENT && seen.any { it != "schema" })
        }
        return Plan(changes)
    }
}
