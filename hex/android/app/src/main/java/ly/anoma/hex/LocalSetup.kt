package ly.anoma.hex

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.text.selection.SelectionContainer
import ly.anoma.hex.updates.REPOSITORY
import ly.anoma.hex.speech.AutoStop
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.text.InputFilter
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.view.WindowCompat
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ly.anoma.hex.keyboard.HardwareShortcut
import ly.anoma.hex.keyboard.KeyboardHeight
import ly.anoma.hex.keyboard.VoiceOnly
import ly.anoma.hex.speech.DictationFixStore
import ly.anoma.hex.speech.Signature
import ly.anoma.hex.speech.SpeechPreferences
import ly.anoma.hex.speech.Spoken
import ly.anoma.hex.speech.TinyAsr
import ly.anoma.hex.typing.LocalDictionary
import ly.anoma.hex.typing.TypingPreferences


class LocalSetup : ComponentActivity() {
    private val typing by lazy { TypingPreferences(this) }
    private val speech by lazy { SpeechPreferences(this) }
    private val fixes by lazy { DictationFixStore(this) }
    private var page by mutableStateOf(SetupPage.Hub)
    private var resumeTick by mutableIntStateOf(0)
    private var importNote by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        page = SetupPage.entries.getOrElse(savedInstanceState?.getInt(PAGE) ?: 0) { SetupPage.Hub }
        setContent {
            var theme by remember(resumeTick) { mutableStateOf(typing.theme) }
            val palette = remember(theme, LocalConfiguration.current) {
                theme.context(this, R.style.HexApp)
            }
            SideEffect {
                val light = palette.resources.getBoolean(R.bool.light_bars)
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = light
                    isAppearanceLightNavigationBars = light
                }
            }
            HexTheme(palette) {
                BackHandler(LocalSetupCatalog.back(page) != null) {
                    LocalSetupCatalog.back(page)?.let { page = it }
                }
                if (packageName == "ly.anoma.hex.local") ReleaseHistory(true) { page = SetupPage.History }
                LocalSetupScreen(
                    restored = { resumeTick++ },
                    page = page,
                    resumeTick = resumeTick,
                    importNote = importNote,
                    typing = typing,
                    theme = theme,
                    setTheme = {
                        typing.theme = it
                        theme = it
                    },
                    speech = speech,
                    fixes = fixes,
                    asrReady = TinyAsr.available(this),
                    keyboardEnabled = keyboardEnabled(),
                    keyboardChosen = keyboardChosen(),
                    micGranted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
                    recognizerOn = SpeechRecognizerLab.enabled(this),
                    open = { page = it },
                    enableKeyboard = { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) },
                    chooseKeyboard = { getSystemService(InputMethodManager::class.java).showInputMethodPicker() },
                    allowMic = { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1) },
                    importWords = ::pickWords,
                    setVoiceOnly = { on ->
                        typing.voiceOnly = on
                        VoiceOnly.setEnabledFromSettings(this, on)
                    },
                    setRecognizer = { SpeechRecognizerLab.setEnabled(this, it) },
                    shortcutLabel = { getString(it.label) },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
        ly.anoma.hex.updates.GitHubUpdates.check(this)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(PAGE, page.ordinal)
    }

    @Deprecated("Kept so the existing local document import still returns here.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != IMPORT || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val app = applicationContext
        Thread {
            val message = try { "Imported ${LocalDictionary.importFile(app, uri)} entries" }
                catch (_: Exception) { "Import failed. Check local storage and file format." }
            runOnUiThread {
                importNote = message
                resumeTick++
                Toast.makeText(app, message, Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    private fun pickWords() {
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*").putExtra(Intent.EXTRA_LOCAL_ONLY, true)
        try { startActivityForResult(pick, IMPORT) }
        catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(this, "No document picker available", Toast.LENGTH_SHORT).show()
        }
    }

    private fun keyboardId() =
        getSystemService(InputMethodManager::class.java).enabledInputMethodList
            .firstOrNull { it.packageName == packageName }?.id

    private fun keyboardEnabled() = keyboardId() != null

    private fun keyboardChosen(): Boolean {
        val id = keyboardId() ?: return false
        return Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) == id
    }

    private companion object {
        const val IMPORT = 20
        const val PAGE = "setupPage"
    }
}

@Composable
private fun LocalSetupScreen(
    restored: () -> Unit,
    page: SetupPage,
    theme: KeyboardTheme,
    setTheme: (KeyboardTheme) -> Unit,
    resumeTick: Int,
    importNote: String?,
    typing: TypingPreferences,
    speech: SpeechPreferences,
    fixes: DictationFixStore,
    asrReady: Boolean,
    keyboardEnabled: Boolean,
    keyboardChosen: Boolean,
    micGranted: Boolean,
    recognizerOn: Boolean,
    open: (SetupPage) -> Unit,
    enableKeyboard: () -> Unit,
    chooseKeyboard: () -> Unit,
    allowMic: () -> Unit,
    importWords: () -> Unit,
    setVoiceOnly: (Boolean) -> Unit,
    setRecognizer: (Boolean) -> Unit,
    shortcutLabel: (HardwareShortcut) -> String,
) {
    val colors = MaterialTheme.colorScheme
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    val bodyScroll = rememberSetupBodyScroll(page)
    Surface(Modifier.fillMaxSize(), color = colors.background) {
        Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().fillMaxHeight().padding(horizontal = 20.dp)) {
                Row(Modifier.fillMaxWidth().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (page != SetupPage.Hub) {
                        IconButton(onClick = { open(SetupPage.Hub) }) {
                            Icon(painterResource(R.drawable.ic_back), "Back", Modifier.size(22.dp), tint = colors.onSurface)
                        }
                    } else {
                        Image(painterResource(R.drawable.ic_hex_plus), null,
                            Modifier.size(24.dp).clip(RoundedCornerShape(percent = 23)))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(page.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface, modifier = Modifier.semantics { heading() })
                    Spacer(Modifier.weight(1f))
                    if (page == SetupPage.Hub) OfflineBadge()
                }
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(bodyScroll).padding(bottom = 28.dp)) {
                    when (page) {
                        SetupPage.Hub -> HubPage(
                            resumeTick, typing, asrReady, keyboardEnabled, keyboardChosen, micGranted, imeBottom, open,
                            enableKeyboard, chooseKeyboard, allowMic, shortcutLabel,
                        )
                        SetupPage.Layout -> LayoutPage(resumeTick, typing, theme, setTheme)
                        SetupPage.Typing -> TypingPage(resumeTick, typing)
                        SetupPage.Dictation -> DictationPage(
                            resumeTick, typing, speech, fixes, asrReady, micGranted, recognizerOn,
                            allowMic, setVoiceOnly, setRecognizer,
                        )
                        SetupPage.Tools -> ToolsPage(resumeTick, typing)
                        SetupPage.Hardware -> HardwarePage(resumeTick, typing, shortcutLabel)
                        SetupPage.Words -> WordsPage(resumeTick, importNote, typing, importWords)
                        SetupPage.Privacy -> PrivacyPage()
                        SetupPage.Backup -> BackupPage(restored)
                        SetupPage.Updates -> UpdatesPage { open(SetupPage.History) }
                        SetupPage.History -> ReleaseHistory(false)
                    }
                }
            }
        }
    }
}

/** One saveable body scroll per settings page, so a new subpage starts at the top and Back restores the hub. */
@Composable
private fun rememberSetupBodyScroll(page: SetupPage): ScrollState {
    val scrolls = SetupPage.entries.associateWith { entry ->
        rememberSaveable(saver = ScrollState.Saver, key = setupBodyScrollKey(entry)) { ScrollState(0) }
    }
    return scrolls.getValue(page)
}

internal fun setupBodyScrollKey(page: SetupPage) = "setup-body-scroll-${page.name}"

@Composable
private fun HubPage(
    resumeTick: Int,
    typing: TypingPreferences,
    asrReady: Boolean,
    keyboardEnabled: Boolean,
    keyboardChosen: Boolean,
    micGranted: Boolean,
    imeBottom: Int,
    open: (SetupPage) -> Unit,
    enableKeyboard: () -> Unit,
    chooseKeyboard: () -> Unit,
    allowMic: () -> Unit,
    shortcutLabel: (HardwareShortcut) -> String,
) {
    val layout = remember(resumeTick) { typing.layout?.label ?: "Device" }
    val height = remember(resumeTick) { typing.height.percent }
    val swipe = remember(resumeTick) { typing.swipe }
    val autocorrect = remember(resumeTick) { typing.autocorrect }
    val clipboard = remember(resumeTick) { typing.clipboardHistory }
    val hardware = remember(resumeTick) { typing.hardwareKeyboard }
    val shortcut = remember(resumeTick) { shortcutLabel(typing.hardwareShortcut) }
    val learn = remember(resumeTick) { typing.learnWords }
    var practice by remember { mutableStateOf("") }

    UsageCard(resumeTick)
    Spacer(Modifier.height(12.dp))
    SetupCard(keyboardEnabled, keyboardChosen, asrReady, micGranted, enableKeyboard, chooseKeyboard, allowMic)
    Spacer(Modifier.height(16.dp))
    NoteCard("Typing works without microphone access. Only use test text during this preview. The receiving app can read what you enter.")
    Spacer(Modifier.height(20.dp))
    SectionLabel("Keyboard")
    SettingsGroup {
        CategoryRow(SetupPage.Layout.title, "$layout · $height% key height · ${typing.theme.label} theme", R.drawable.ic_keyboard) { open(SetupPage.Layout) }
        GroupDivider()
        CategoryRow(SetupPage.Typing.title, onOff(swipe, "Swipe") + " · " + onOff(autocorrect, "Autocorrect"), R.drawable.ic_shift) {
            open(SetupPage.Typing)
        }
        GroupDivider()
        CategoryRow(SetupPage.Tools.title, onOff(clipboard, "Clipboard history"), R.drawable.ic_clipboard) {
            open(SetupPage.Tools)
        }
        GroupDivider()
        CategoryRow(SetupPage.Hardware.title, if (hardware) "On · $shortcut" else "Off · $shortcut", R.drawable.ic_tools) {
            open(SetupPage.Hardware)
        }
    }
    Spacer(Modifier.height(20.dp))
    SectionLabel("Dictation & words")
    SettingsGroup {
        CategoryRow(
            SetupPage.Dictation.title,
            if (asrReady) "Offline · Hinglish, English, Spanish, Italian, Portuguese" else "Local TinyASR files unavailable",
            R.drawable.ic_mic,
        ) { open(SetupPage.Dictation) }
        GroupDivider()
        CategoryRow(SetupPage.Words.title, onOff(learn, "Remember spellings"), R.drawable.ic_copy) { open(SetupPage.Words) }
        GroupDivider()
        CategoryRow(SetupPage.Privacy.title, "Local typing and speech · app updates", R.drawable.ic_lock) { open(SetupPage.Privacy) }
    }
    Spacer(Modifier.height(20.dp))
    SectionLabel("Support")
    SettingsGroup {
        CategoryRow("Backup & restore", "Export or import settings as JSON", R.drawable.ic_copy) { open(SetupPage.Backup) }
        GroupDivider()
        if (LocalContext.current.packageName == "ly.anoma.hex.local") {
            CategoryRow("App updates", "Hex+ ${BuildConfig.VERSION_NAME} · Check for updates", R.drawable.ic_settings) { open(SetupPage.Updates) }
            GroupDivider()
            ActionRow("What’s new") { open(SetupPage.History) }
            GroupDivider()
        }
        FeedbackRow()
    }
    Spacer(Modifier.height(20.dp))
    SectionLabel("Try the keyboard")
    SettingsGroup {
        PracticeField(practice, imeBottom) { practice = it }
    }
}

internal const val FEEDBACK_URL = "https://github.com/$REPOSITORY/issues/new"

@Composable
private fun FeedbackRow() {
    val context = LocalContext.current
    var showLink by rememberSaveable { mutableStateOf(false) }
    CategoryRow("Feedback", "Open a public GitHub issue. You can attach screenshots before submitting.", R.drawable.ic_feedback) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(FEEDBACK_URL)))
        } catch (_: ActivityNotFoundException) {
            showLink = true
        } catch (_: SecurityException) {
            showLink = true
        }
    }
    if (showLink) AlertDialog(
        onDismissRequest = { showLink = false },
        title = { Text("Open GitHub in a browser") },
        text = { SelectionContainer { Text(FEEDBACK_URL) } },
        confirmButton = { TextButton(onClick = { showLink = false }) { Text("Close") } },
    )
}

@Composable
private fun LayoutPage(
    resumeTick: Int, typing: TypingPreferences, theme: KeyboardTheme, setTheme: (KeyboardTheme) -> Unit,
) {
    var layout by remember(resumeTick) { mutableStateOf(typing.layout) }
    var height by remember(resumeTick) { mutableStateOf(typing.height) }
    var borders by remember(resumeTick) { mutableStateOf(typing.keyBorders) }
    var hexLeft by remember(resumeTick) { mutableStateOf(typing.hexKeyLeft) }
    var currency by remember(resumeTick) { mutableStateOf(typing.localCurrency) }
    var pickLayout by remember { mutableStateOf(false) }
    var pickHeight by remember { mutableStateOf(false) }
    NoteCard("The layout sets the keys. Dictation language is chosen in the keyboard menu.")
    Spacer(Modifier.height(16.dp))
    SettingsGroup {
        ValueRow("Keyboard layout", layout?.label ?: "Device") { pickLayout = true }
        GroupDivider()
        ToggleRow("Key borders", "Turn off to keep rounded backgrounds only on ?123, Space and Enter.", borders) {
            borders = it
            typing.keyBorders = it
        }
        GroupDivider()
        ValueRow("Key height", "${height.percent}%") { pickHeight = true }
        GroupDivider()
        ToggleRow("Hex+ key on the left", "Moves the Hex+ action key to the left side of the strip.", hexLeft) {
            hexLeft = it; typing.hexKeyLeft = it
        }
        GroupDivider()
        ToggleRow("Local currency on symbols", "Uses this phone’s currency on the symbols page.", currency) {
            currency = it; typing.localCurrency = it
        }
    }
    Spacer(Modifier.height(16.dp))
    var tablet by remember(resumeTick) { mutableStateOf(typing.splitTablet) }
    var landscape by remember(resumeTick) { mutableStateOf(typing.splitLandscape) }
    SectionLabel("Split keyboard")
    SettingsGroup {
        ToggleRow("Tablet portrait", "Two thumb zones on tablets and unfolded displays.", tablet) {
            tablet = it
            typing.splitTablet = it
        }
        GroupDivider()
        ToggleRow("Landscape", "Split the keyboard when you turn your phone or tablet sideways.", landscape) {
            landscape = it
            typing.splitLandscape = it
        }
    }
    NoteCard("Both spacebars support cursor control. Narrow windows and dedicated number pads stay together.")
    SectionLabel("Theme")
    SettingsGroup {
        Column(Modifier.selectableGroup()) {
            KeyboardTheme.entries.forEach { option ->
                val selected = theme == option
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .selectable(selected, role = Role.RadioButton) { setTheme(option) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected, onClick = null)
                    Spacer(Modifier.width(12.dp))
                    Text(option.label, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
        Text(
            "System follows Android. Settings update immediately. Reopen the keyboard or voice bar to apply the theme. Finish any dictation first.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        )
    }
    if (pickLayout) {
        val options = listOf(null) + Spoken.entries
        ChoiceDialog("Keyboard layout", options.map {
            it?.label?.plus(if (it.hasModel) "" else " · keys only") ?: "Device"
        }, options.indexOf(layout).coerceAtLeast(0), { pickLayout = false }) { i ->
            val chosen = options[i]
            if (chosen == Spoken.Arabic) typing.arabicLayout = true
            if (chosen == Spoken.Korean) typing.koreanLayout = true
            typing.layout = chosen
            layout = chosen
            pickLayout = false
        }
    }
    if (pickHeight) {
        val sizes = KeyboardHeight.entries
        ChoiceDialog("Key height", sizes.map { "${it.percent}%" }, sizes.indexOf(height).coerceAtLeast(0),
            { pickHeight = false }) { i ->
            typing.customHeight = false
            typing.height = sizes[i]
            height = sizes[i]
            pickHeight = false
        }
    }
}

@Composable
private fun TypingPage(resumeTick: Int, typing: TypingPreferences) {
    var swipe by remember(resumeTick) { mutableStateOf(typing.swipe) }
    var trail by remember(resumeTick) { mutableStateOf(typing.swipeTrail) }
    var letters by remember(resumeTick) { mutableStateOf(typing.swipeDeleteLetters) }
    var autocorrect by remember(resumeTick) { mutableStateOf(typing.autocorrect) }
    var capitalize by remember(resumeTick) { mutableStateOf(typing.autoCapitalize) }
    var hold by remember(resumeTick) { mutableStateOf(typing.holdSpace) }
    var ticks by remember(resumeTick) { mutableStateOf(typing.slideTicks) }
    var chooseHold by remember { mutableStateOf(false) }
    val choices = ly.anoma.hex.keyboard.HoldSpace.entries
    val labels = listOf("Languages", "Cursor trackpad", "Dictation")
    SectionLabel("Spacebar")
    SettingsGroup {
        ValueRow("Hold space", labels[hold.ordinal]) { chooseHold = true }
        GroupDivider()
        ToggleRow("Tick while sliding", "Requires keyboard haptics", ticks) {
            ticks = it
            typing.slideTicks = it
        }
    }
    NoteCard("Slide sideways to move the cursor. While sliding, drag up to select from the starting point. Slide back to shrink the selection.")
    if (chooseHold) ChoiceDialog("Hold space", labels, hold.ordinal, { chooseHold = false }) {
        hold = choices[it]
        typing.holdSpace = hold
        chooseHold = false
    }
    SectionLabel("Glide")
    var passwords by remember(resumeTick) { mutableStateOf(typing.passwordManagerSuggestions) }
    SettingsGroup {
        ToggleRow("Swipe typing", "Slide through a word’s letters to type it.", swipe) {
            swipe = it; typing.swipe = it
        }
        GroupDivider()
        ToggleRow("Show swipe trail", "Draws the path of a swipe.", trail, dimmed = !swipe) {
            trail = it; typing.swipeTrail = it
        }
        GroupDivider()
        ToggleRow("Delete a swiped word letter by letter", "Delete after a swipe removes one letter.", letters, dimmed = !swipe) {
            letters = it; typing.swipeDeleteLetters = it
        }
    }
    Spacer(Modifier.height(16.dp))
    SettingsGroup {
        ToggleRow("Autocorrect", null, autocorrect) { autocorrect = it; typing.autocorrect = it }
        GroupDivider()
        ToggleRow("Auto-capitalize", null, capitalize) { capitalize = it; typing.autoCapitalize = it }
        GroupDivider()
        ToggleRow("Password manager suggestions", "Shows Android’s inline suggestions in the strip.", passwords) {
            passwords = it; typing.passwordManagerSuggestions = it
        }
    }
}

@Composable
private fun DictationPage(
    resumeTick: Int,
    typing: TypingPreferences,
    speech: SpeechPreferences,
    fixes: DictationFixStore,
    asrReady: Boolean,
    micGranted: Boolean,
    recognizerOn: Boolean,
    allowMic: () -> Unit,
    setVoiceOnly: (Boolean) -> Unit,
    setRecognizer: (Boolean) -> Unit,
) {
    if (!asrReady) {
        NoteCard("Local TinyASR files unavailable.")
        return
    }
    var autoStop by remember(resumeTick) { mutableStateOf(speech.autoStop) }
    var chooseStop by remember { mutableStateOf(false) }
    var reviewVoice by remember(resumeTick) { mutableStateOf(speech.reviewVoice) }
    val delays = AutoStop.entries.map { if (it == AutoStop.Off) "Off" else "${it.seconds} seconds" }
    if (chooseStop) ChoiceDialog("Stop after silence", delays, autoStop.ordinal, { chooseStop = false }) {
        autoStop = AutoStop.entries[it]
        speech.autoStop = autoStop
        chooseStop = false
    }
    var detect by remember(resumeTick) { mutableStateOf(speech.detectSpeech) }
    var clean by remember(resumeTick) { mutableStateOf(speech.clean) }
    var learnFixes by remember(resumeTick) { mutableStateOf(speech.learnFixes) }
    var period by remember(resumeTick) { mutableStateOf(speech.endWithPeriod) }
    var lowercase by remember(resumeTick) { mutableStateOf(speech.lowercase) }
    var lists by remember(resumeTick) { mutableStateOf(speech.formatLists) }
    var punctuation by remember(resumeTick) { mutableStateOf(speech.spokenPunctuation) }
    var signature by remember(resumeTick) { mutableStateOf(speech.signature) }
    var sameLine by remember(resumeTick) { mutableStateOf(speech.signatureSameLine) }
    var voiceOnly by remember(resumeTick) { mutableStateOf(typing.voiceOnly) }
    var voiceBar by remember(resumeTick) { mutableStateOf(typing.voiceBarFromMenu) }
    var recognizer by remember(resumeTick) { mutableStateOf(recognizerOn) }
    var editSignature by remember { mutableStateOf(false) }
    var reviewFixes by remember { mutableStateOf(false) }
    var clearFixes by remember { mutableStateOf(false) }
    var signatureText by remember(resumeTick) { mutableStateOf(speech.signatureText) }
    var fixesTick by remember { mutableIntStateOf(0) }
    val learnedCount = remember(resumeTick, fixesTick) { fixes.learned().size }

    NoteCard("Hinglish is the default. Speak Hindi and English together. Hindi appears in English letters, like “mai kya karta hoon”. Spelling and recognition can vary. Review and edit before inserting. Change language in the keyboard menu. Your choice stays until you change it.")
    Spacer(Modifier.height(12.dp))
    SettingsGroup {
        ValueRow("Allow microphone", if (micGranted) "Allowed" else "Needed for dictation") { if (!micGranted) allowMic() }
        GroupDivider()
        ToggleRow(
            "Detect spoken language on device · keyboard only (experimental)",
            "Detection can mistake Italian for Spanish or miss Portuguese. For reliable language selection, choose a language in the keyboard menu.",
            detect,
        ) { detect = it; speech.detectSpeech = it }
    }
    Spacer(Modifier.height(16.dp))
    SectionLabel("Keyboard dictation")
    SettingsGroup {
        ValueRow("Stop after silence", delays[autoStop.ordinal]) { chooseStop = true }
        GroupDivider()
        ToggleRow("Review before inserting", "On the full keyboard, edit the draft before sending it to the text field. You can also tap Edit while speaking.", reviewVoice) {
            reviewVoice = it
            speech.reviewVoice = it
        }
    }
    if (autoStop != AutoStop.Off) NoteCard("Stops after ${autoStop.seconds} seconds of quiet following speech, or after 15 seconds if no speech is detected.")
    Spacer(Modifier.height(16.dp))
    SectionLabel("Cleanup & formatting")
    SettingsGroup {
        ToggleRow("Speech cleanup · English and Spanish", null, clean) { clean = it; speech.clean = it }
        GroupDivider()
        ToggleRow("End with a period", null, period) { period = it; speech.endWithPeriod = it }
        GroupDivider()
        ToggleRow("Lowercase dictation", null, lowercase) { lowercase = it; speech.lowercase = it }
        GroupDivider()
        ToggleRow("Format spoken lists", null, lists) { lists = it; speech.formatLists = it }
        GroupDivider()
        ToggleRow("Spoken punctuation", null, punctuation) { punctuation = it; speech.spokenPunctuation = it }
    }
    Spacer(Modifier.height(16.dp))
    SectionLabel("Learning & signature")
    SettingsGroup {
        ToggleRow("Learn dictation fixes on this device", null, learnFixes) { learnFixes = it; speech.learnFixes = it }
        GroupDivider()
        ToggleRow("Add a dictation signature", signatureText, signature) { signature = it; speech.signature = it }
        GroupDivider()
        ToggleRow("Signature on the same line", null, sameLine, dimmed = !signature) {
            sameLine = it; speech.signatureSameLine = it
        }
        GroupDivider()
        ValueRow("Edit signature", signatureText) { editSignature = true }
        GroupDivider()
        ValueRow("Review learned fixes", "$learnedCount saved") { reviewFixes = true }
        GroupDivider()
        ActionRow("Clear learned fixes") { clearFixes = true }
    }
    Spacer(Modifier.height(16.dp))
    SectionLabel("Other apps")
    SettingsGroup {
        ToggleRow("Voice-only input option", null, voiceOnly) { voiceOnly = it; setVoiceOnly(it) }
        GroupDivider()
        ToggleRow("Show voice bar in menu", null, voiceBar) { voiceBar = it; typing.voiceBarFromMenu = it }
        GroupDivider()
        ToggleRow(
            "Speech recognizer for apps",
            "Other apps can request local recognition if enabled. The requesting app receives the result and controls what happens to it.",
            recognizer,
        ) { recognizer = it; setRecognizer(it) }
    }
    if (editSignature) SignatureDialog(signatureText, { editSignature = false }) { line ->
        if (Signature.textProblem(line) == null) {
            speech.signatureText = line
            signatureText = speech.signatureText
        }
        editSignature = false
    }
    if (reviewFixes) FixesDialog(fixes) { reviewFixes = false; fixesTick++ }
    if (clearFixes) ConfirmDialog("Forget all dictation fixes?", { clearFixes = false }) {
        fixes.clear(); clearFixes = false; fixesTick++
    }
}

@Composable
private fun ToolsPage(resumeTick: Int, typing: TypingPreferences) {
    var history by remember(resumeTick) { mutableStateOf(typing.clipboardHistory) }
    var offer by remember(resumeTick) { mutableStateOf(typing.offerCopied) }
    var keys by remember(resumeTick) { mutableStateOf(typing.clipboardKeys) }
    var tools by remember(resumeTick) { mutableStateOf(typing.keyboardTools) }
    var search by remember(resumeTick) { mutableStateOf(typing.emojiSearch) }
    var favourites by remember(resumeTick) { mutableStateOf(typing.emojiFavourites) }
    SettingsGroup {
        ToggleRow("Local clipboard history", "Keeps recent copies on this phone.", history) {
            history = it; typing.clipboardHistory = it
        }
        GroupDivider()
        ToggleRow("Offer copied text", "Offers the latest copy in the strip.", offer, dimmed = !history) {
            offer = it; typing.offerCopied = it
        }
        GroupDivider()
        ToggleRow("Clipboard keys", "Copy, paste and clipboard beside the Hex+ key.", keys) {
            keys = it; typing.clipboardKeys = it
        }
    }
    Spacer(Modifier.height(16.dp))
    SettingsGroup {
        ToggleRow("Keyboard tools", "Show Paste and Undo when the suggestion strip is free.", tools) {
            tools = it; typing.keyboardTools = it
        }
        GroupDivider()
        ToggleRow("Emoji search", null, search) { search = it; typing.emojiSearch = it }
        GroupDivider()
        ToggleRow("Emoji favorites", null, favourites) { favourites = it; typing.emojiFavourites = it }
    }
}

@Composable
private fun HardwarePage(resumeTick: Int, typing: TypingPreferences, shortcutLabel: (HardwareShortcut) -> String) {
    var hardware by remember(resumeTick) { mutableStateOf(typing.hardwareKeyboard) }
    var shortcut by remember(resumeTick) { mutableStateOf(typing.hardwareShortcut) }
    var hold by remember(resumeTick) { mutableStateOf(typing.hardwareShortcutHold) }
    var pick by remember { mutableStateOf(false) }
    SettingsGroup {
        ToggleRow("Hardware keyboard mode", "Keeps a strip while a physical keyboard is attached.", hardware) {
            hardware = it; typing.hardwareKeyboard = it
        }
        GroupDivider()
        ValueRow("Hardware shortcut", shortcutLabel(shortcut), dimmed = !hardware) { pick = true }
        GroupDivider()
        ToggleRow("Hold hardware shortcut to talk", null, hold, dimmed = !hardware) {
            hold = it; typing.hardwareShortcutHold = it
        }
    }
    if (pick) {
        val choices = HardwareShortcut.entries
        ChoiceDialog("Dictation shortcut", choices.map(shortcutLabel), choices.indexOf(shortcut).coerceAtLeast(0),
            { pick = false }) { i ->
            typing.hardwareShortcut = choices[i]
            shortcut = choices[i]
            pick = false
        }
    }
}

@Composable
private fun WordsPage(resumeTick: Int, importNote: String?, typing: TypingPreferences, importWords: () -> Unit) {
    val context = LocalContext.current
    var learn by remember(resumeTick) { mutableStateOf(typing.learnWords) }
    var forgetOne by remember { mutableStateOf(false) }
    var forgetAll by remember { mutableStateOf(false) }
    var clearImports by remember { mutableStateOf(false) }
    var wordsTick by remember { mutableIntStateOf(0) }
    val saved = remember(resumeTick, learn, wordsTick) { typing.privateWords() }
    NoteCard("Import a local UTF-8 file. Use one word per line or a shortcut and phrase separated by a tab. Import replaces the previous file.")
    if (importNote != null) {
        Spacer(Modifier.height(12.dp))
        NoteCard(importNote)
    }
    Spacer(Modifier.height(16.dp))
    SettingsGroup {
        ToggleRow(
            "Remember spellings I keep",
            "Off by default. Turning this off hides saved words and stops learning. Forget them below. No shared dictionary writes.",
            learn,
        ) { learn = it; typing.learnWords = it }
        GroupDivider()
        ValueRow("Forget a saved spelling", "${saved.size} saved") { forgetOne = true }
        GroupDivider()
        ActionRow("Forget all saved spellings") { forgetAll = true }
        GroupDivider()
        ActionRow("Import words and shortcuts", importWords)
        GroupDivider()
        ActionRow("Clear imported words") { clearImports = true }
    }
    if (forgetOne) {
        val entries = typing.privateWords()
        ChoiceDialog("Tap a spelling to forget it (${entries.size})", entries.ifEmpty { listOf("None saved") },
            -1, { forgetOne = false }) { i ->
            if (entries.isNotEmpty()) {
                typing.changePrivateWord(entries[i].substringBefore(':'), entries[i].substringAfter(':'), false)
            }
            forgetOne = false
            wordsTick++
        }
    }
    if (forgetAll) ConfirmDialog("Clear learned spellings?", { forgetAll = false }) {
        typing.clearPrivateWords(); forgetAll = false; wordsTick++
    }
    if (clearImports) ConfirmDialog("Remove all file imports?", { clearImports = false }) {
        LocalDictionary.clear(context); clearImports = false
    }
}

@Composable
private fun PrivacyPage() {
    NoteCard("Typing, audio, transcripts, clipboard and learning stay on this phone. Hex+ checks GitHub for updates hourly during use or on request and downloads an APK only when you tap Update. GitHub can see your IP address.")
    Spacer(Modifier.height(12.dp))
    NoteCard("Typing works without microphone access. Only use test text during this preview. The receiving app can read what you enter.")
    Spacer(Modifier.height(12.dp))
    NoteCard("Settings survive updates. You can export portable settings to a local JSON file. Uninstalling Hex+ or clearing its storage removes them. Feedback opens a blank GitHub issue. Only include information you want to make public.")
    Spacer(Modifier.height(12.dp))
    NoteCard("Detection can mistake Italian for Spanish or miss Portuguese. For reliable language selection, choose a language in the keyboard menu.")
}

@Composable
private fun SetupCard(
    enabled: Boolean,
    chosen: Boolean,
    asrReady: Boolean,
    micGranted: Boolean,
    enable: () -> Unit,
    choose: () -> Unit,
    allowMic: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val step = when {
        !enabled -> "1 of 2"
        !chosen -> "2 of 2"
        else -> "Ready"
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(colors.surfaceVariant).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Set up Hex+", fontWeight = FontWeight.SemiBold, color = colors.onSurface, modifier = Modifier.weight(1f))
            Text(step, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            when {
                !enabled -> "Turn Hex+ on in Android’s keyboard list."
                !chosen -> "Choose Hex+ as the current keyboard."
                else -> "Hex+ is the current keyboard. Use the field below to try it."
            },
            color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!enabled) Button(onClick = enable) { Text("Enable keyboard") }
            else OutlinedButton(onClick = enable) { Text("Enable keyboard") }
            if (!chosen) Button(onClick = choose) { Text("Choose keyboard") }
            else OutlinedButton(onClick = choose) { Text("Choose keyboard") }
        }
        if (asrReady && !micGranted) {
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = allowMic) { Text("Allow microphone") }
        }
    }
}

@Composable
private fun OfflineBadge() {
    Row(
        Modifier.height(28.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_lock), null, Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.width(6.dp))
        Text("On this device", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
internal fun NoteCard(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant).padding(16.dp),
    )
}

@Composable
internal fun SectionLabel(text: String) {
    Text(
        text, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold,
        style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
    )
}

@Composable
internal fun SettingsGroup(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 4.dp, vertical = 4.dp),
    ) { content() }
}

@Composable
internal fun GroupDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))
}

@Composable
private fun CategoryRow(title: String, summary: String, icon: Int, tap: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable(role = Role.Button, onClick = tap)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
            Text(summary, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        Chevron()
    }
}

@Composable
private fun ToggleRow(title: String, note: String?, checked: Boolean, dimmed: Boolean = false, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = change)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp).alpha(if (dimmed) 0.55f else 1f)) {
            Text(title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
            if (note != null) Text(note, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = null, colors = setupSwitchColors())
    }
}

@Composable
private fun setupSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
    checkedTrackColor = MaterialTheme.colorScheme.primary,
    checkedBorderColor = Color.Transparent,
    uncheckedThumbColor = MaterialTheme.colorScheme.surface,
    uncheckedTrackColor = MaterialTheme.colorScheme.onSurfaceVariant,
    uncheckedBorderColor = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun ValueRow(title: String, value: String, dimmed: Boolean = false, tap: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).alpha(if (dimmed) 0.55f else 1f)
            .clickable(role = Role.Button, onClick = tap).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
            Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        Chevron()
    }
}

@Composable
internal fun ActionRow(title: String, tap: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = tap)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Chevron()
    }
}

@Composable
private fun Chevron() {
    Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 22.sp,
        modifier = Modifier.clearAndSetSemantics {})
}

@Composable
private fun PracticeField(value: String, imeBottom: Int, change: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val inkColor = colors.onSurface
    val hintColor = colors.onSurfaceVariant
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(focused, imeBottom) {
        if (!focused) return@LaunchedEffect
        bringIntoViewRequester.bringIntoView()
        if (imeBottom > 0) {
            withFrameNanos { }
            bringIntoViewRequester.bringIntoView()
        }
    }
    AndroidView(
        modifier = Modifier.fillMaxWidth().padding(14.dp).heightIn(min = 48.dp)
            .bringIntoViewRequester(bringIntoViewRequester)
            .semantics { contentDescription = "Type here to try Hex+" },
        factory = { context ->
            EditText(context).apply {
                setSingleLine()
                imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                hint = "Type here to try Hex+"
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO
                setOnFocusChangeListener { _, hasFocus ->
                    focused = hasFocus
                    if (hasFocus) scope.launch { bringIntoViewRequester.bringIntoView() }
                }
                addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                    override fun afterTextChanged(s: android.text.Editable?) { change(s?.toString().orEmpty()) }
                })
            }
        },
        update = { field ->
            field.setHintTextColor(hintColor.toArgb())
            field.setTextColor(inkColor.toArgb())
            if (field.text?.toString() != value) {
                field.setText(value)
                field.setSelection(value.length)
            }
        },
    )
}

@Composable
private fun ChoiceDialog(title: String, items: List<String>, selected: Int, dismiss: () -> Unit, pick: (Int) -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                items.forEachIndexed { i, item ->
                    Text(
                        item,
                        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { pick(i) }.padding(vertical = 12.dp),
                        fontWeight = if (i == selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ConfirmDialog(message: String, dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        text = { Text(message) },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
        confirmButton = { TextButton(onClick = confirm) { Text("Clear") } },
    )
}

@Composable
private fun SignatureDialog(current: String, dismiss: () -> Unit, save: (String) -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface.toArgb()
    var field by remember { mutableStateOf<EditText?>(null) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Local signature") },
        text = {
            AndroidView(factory = { context ->
                EditText(context).apply {
                    setSingleLine()
                    imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                    filters = arrayOf(InputFilter.LengthFilter(Signature.MAX_CHARS))
                    setTextColor(ink)
                    backgroundTintList = android.content.res.ColorStateList.valueOf(ink)
                    setText(current)
                    field = this
                }
            })
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
        confirmButton = { TextButton(onClick = { save(field?.text?.toString()?.trim().orEmpty()) }) { Text("Save") } },
    )
}

@Composable
private fun FixesDialog(fixes: DictationFixStore, dismiss: () -> Unit) {
    val items = remember { fixes.learned() }
    val off = remember { fixes.disabled().toMutableSet() }
    var revision by remember { mutableIntStateOf(0) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Enabled fixes (${items.size})") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (items.isEmpty()) Text("None saved", color = MaterialTheme.colorScheme.onSurfaceVariant)
                items.forEach { item ->
                    val enabled = revision.let { item.id !in off }
                    ToggleRow("${item.heard} → ${item.meant}", null, enabled) { on ->
                        fixes.disable(item.id, !on)
                        if (on) off.remove(item.id) else off.add(item.id)
                        revision++
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("Done") } },
    )
}

private fun onOff(on: Boolean, label: String) = if (on) "$label on" else "$label off"
