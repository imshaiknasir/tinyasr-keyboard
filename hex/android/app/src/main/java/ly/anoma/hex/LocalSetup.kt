package ly.anoma.hex

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.*
import android.app.AlertDialog
import ly.anoma.hex.speech.*
import ly.anoma.hex.keyboard.VoiceOnly
import ly.anoma.hex.keyboard.HardwareShortcut
import ly.anoma.hex.keyboard.KeyboardHeight
import ly.anoma.hex.typing.LocalDictionary
import ly.anoma.hex.typing.TypingPreferences

/** No online onboarding, updater, sharing, feedback. */
class LocalSetup : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val inset = (24 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(inset, inset * 3, inset, inset * 2)
        }
        fun label(value: String, size: Float) = column.addView(TextView(this).apply {
            text = value
            textSize = size
            setPadding(0, 0, 0, inset)
        })
        fun action(value: String, tap: () -> Unit) = column.addView(Button(this).apply {
            text = value
            setOnClickListener { tap() }
        })
        label("Hex Local", 30f)
        label("Typing works without microphone access. Only use test text during this preview. The receiving app can read what you enter.", 17f)
        action("Enable keyboard") { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        action("Choose keyboard") { getSystemService(InputMethodManager::class.java).showInputMethodPicker() }
        val typing = TypingPreferences(this)
        val speech = SpeechPreferences(this)
        fun toggle(value: String, current: Boolean, change: (Boolean) -> Unit) =
            column.addView(Switch(this).apply {
                text = value
                isChecked = current
                minHeight = inset * 2
                setOnCheckedChangeListener { _, enabled -> change(enabled) }
            })
        fun confirm(message: String, remove: () -> Unit) {
            AlertDialog.Builder(this).setMessage(message).setNegativeButton("Cancel", null)
                .setPositiveButton("Clear") { _, _ -> remove() }.show()
        }
        label("Typing", 22f)
        action("Layout · " + (typing.layout?.label ?: "Device")) {
            val options = listOf(null) + Spoken.entries
            AlertDialog.Builder(this).setTitle("Keyboard layout").setItems(options.map {
                it?.label?.plus(if (it.hasModel) "" else " · keys only") ?: "Device"
            }.toTypedArray()) { _, i ->
                if (options[i] == Spoken.Arabic) typing.arabicLayout = true
                if (options[i] == Spoken.Korean) typing.koreanLayout = true
                typing.layout = options[i]
                recreate()
            }.show()
        }
        action("Key height · ${typing.height.percent}%") {
            val sizes = KeyboardHeight.entries
            AlertDialog.Builder(this).setTitle("Key height").setItems(sizes.map { "${it.percent}%" }.toTypedArray()) { _, i ->
                typing.customHeight = false
                typing.height = sizes[i]
                recreate()
            }.show()
        }
        toggle("Key borders", typing.keyBorders) { typing.keyBorders = it }
        toggle("Swipe typing", typing.swipe) { typing.swipe = it }
        toggle("Show swipe trail", typing.swipeTrail) { typing.swipeTrail = it }
        toggle("Delete a swiped word letter by letter", typing.swipeDeleteLetters) { typing.swipeDeleteLetters = it }
        toggle("Autocorrect", typing.autocorrect) { typing.autocorrect = it }
        toggle("Auto-capitalize", typing.autoCapitalize) { typing.autoCapitalize = it }
        toggle("Password manager suggestions", typing.passwordManagerSuggestions) { typing.passwordManagerSuggestions = it }
        toggle("Hex key on the left", typing.hexKeyLeft) { typing.hexKeyLeft = it }
        toggle("Local currency on symbols", typing.localCurrency) { typing.localCurrency = it }
        toggle("Hardware keyboard mode", typing.hardwareKeyboard) { typing.hardwareKeyboard = it }
        action("Hardware shortcut · " + getString(typing.hardwareShortcut.label)) {
            val choices = HardwareShortcut.entries
            AlertDialog.Builder(this).setTitle("Dictation shortcut")
                .setItems(choices.map { getString(it.label) }.toTypedArray()) { _, i ->
                    typing.hardwareShortcut = choices[i]
                    recreate()
                }.show()
        }
        toggle("Hold hardware shortcut to talk", typing.hardwareShortcutHold) { typing.hardwareShortcutHold = it }
        toggle("Offer copied text", typing.offerCopied) { typing.offerCopied = it }
        toggle("Clipboard keys", typing.clipboardKeys) { typing.clipboardKeys = it }
        toggle("Keyboard tools", typing.keyboardTools) { typing.keyboardTools = it }
        toggle("Emoji search", typing.emojiSearch) { typing.emojiSearch = it }
        toggle("Emoji favorites", typing.emojiFavourites) { typing.emojiFavourites = it }
        toggle("Local clipboard history", typing.clipboardHistory) { typing.clipboardHistory = it }
        label("Import a local UTF-8 file. Use one word per line or a shortcut and phrase separated by a tab. Import replaces the previous file.", 16f)
        toggle("Remember spellings I keep", typing.learnWords) { typing.learnWords = it }
        label("Off by default. Turning this off hides saved words and stops learning. Forget them below. No shared dictionary writes.", 15f)
        action("Forget a saved spelling") {
            val entries = typing.privateWords()
            AlertDialog.Builder(this).setTitle("Tap a spelling to forget it (${entries.size})")
                .setItems(entries.toTypedArray()) { _, i ->
                    typing.changePrivateWord(entries[i].substringBefore(':'), entries[i].substringAfter(':'), false)
                }.setNegativeButton("Cancel", null).show()
        }
        action("Forget all saved spellings") { confirm("Clear learned spellings?") { typing.clearPrivateWords() } }
        action("Import words and shortcuts") {
            val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*").putExtra(Intent.EXTRA_LOCAL_ONLY, true)
            try { startActivityForResult(pick, 20) }
            catch (_: android.content.ActivityNotFoundException) {
                Toast.makeText(this, "No document picker available", Toast.LENGTH_SHORT).show()
            }
        }
        action("Clear imported words") { confirm("Remove all file imports?") { LocalDictionary.clear(this) } }
        label("Dictation", 22f)
        if (TinyAsr.available(this)) {
            label("TinyASR · English, Spanish, Italian and Portuguese. Choose a language in the keyboard menu. Manual selection overrides detection. Automatic falls back to the keyboard or device language, then English.", 16f)
            action("Allow microphone") { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1) }
            label("Detection can mistake Italian for Spanish or miss Portuguese. For reliable language selection, choose a language in the keyboard menu.", 14f)
            toggle("Detect spoken language on device · keyboard only (experimental)", speech.detectSpeech) { speech.detectSpeech = it }
            toggle("Speech cleanup · English and Spanish", speech.clean) { speech.clean = it }
            toggle("Learn dictation fixes on this device", speech.learnFixes) { speech.learnFixes = it }
            toggle("End with a period", speech.endWithPeriod) { speech.endWithPeriod = it }
            toggle("Lowercase dictation", speech.lowercase) { speech.lowercase = it }
            toggle("Format spoken lists", speech.formatLists) { speech.formatLists = it }
            toggle("Spoken punctuation", speech.spokenPunctuation) { speech.spokenPunctuation = it }
            toggle("Add a dictation signature", speech.signature) { speech.signature = it }
            toggle("Signature on the same line", speech.signatureSameLine) { speech.signatureSameLine = it }
            action("Edit signature") {
                val field = EditText(this).apply {
                    setSingleLine()
                    imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                    filters = arrayOf(android.text.InputFilter.LengthFilter(Signature.MAX_CHARS))
                    setText(speech.signatureText)
                }
                AlertDialog.Builder(this).setTitle("Local signature").setView(field)
                    .setNegativeButton("Cancel", null).setPositiveButton("Save") { _, _ ->
                        val line = field.text.toString().trim()
                        if (Signature.textProblem(line) == null) speech.signatureText = line
                    }.show()
            }
            val fixes = DictationFixStore(this)
            action("Review learned fixes") {
                val items = fixes.learned()
                val off = fixes.disabled()
                AlertDialog.Builder(this).setTitle("Enabled fixes (${items.size})")
                    .setMultiChoiceItems(items.map { "${it.heard} → ${it.meant}" }.toTypedArray(),
                        BooleanArray(items.size) { items[it].id !in off }) { _, i, enabled ->
                            fixes.disable(items[i].id, !enabled)
                        }.setPositiveButton("Done", null).show()
            }
            action("Clear learned fixes") { confirm("Forget all dictation fixes?") { fixes.clear() } }
            toggle("Voice-only input option", typing.voiceOnly) {
                typing.voiceOnly = it
                VoiceOnly.setEnabledFromSettings(this, it)
            }
            toggle("Show voice bar in menu", typing.voiceBarFromMenu) { typing.voiceBarFromMenu = it }
            label("Other apps can request local recognition if enabled. The requesting app receives the result and controls what happens to it.", 16f)
            toggle("Speech recognizer for apps", SpeechRecognizerLab.enabled(this)) {
                SpeechRecognizerLab.setEnabled(this, it)
            }
        } else label("Local TinyASR files unavailable.", 16f)
        setContentView(ScrollView(this).apply { addView(column) })
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 20 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val app = applicationContext
        Thread {
            val message = try { "Imported ${LocalDictionary.importFile(app, uri)} entries" }
                catch (_: Exception) { "Import failed. Check local storage and file format." }
            runOnUiThread { Toast.makeText(app, message, Toast.LENGTH_LONG).show() }
        }.start()
    }
}
