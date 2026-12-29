package ly.anoma.hex.keyboard

import android.content.Context
import android.media.AudioManager
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.label
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.speech.SpokenCleanup
import ly.anoma.hex.speech.Style
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** Stays inside the IME window; opening a choice never changes the active editor. */
internal class SpeechMenu(context: Context, private val ime: HexKeyboard,
                          private val title: (String, Boolean) -> Unit, private val close: () -> Unit,
                          private val emoji: () -> Unit) : ScrollView(context) {
    private enum class Page(val title: Int) {
        Tools(R.string.quick_tools), Editing(R.string.quick_text),
        Home(R.string.keyboard_menu), Style(R.string.keyboard_menu_style), Language(R.string.keyboard_menu_language),
        Morse(R.string.keyboard_menu), Feedback(R.string.keyboard_menu_feedback),
        Accents(R.string.keyboard_menu_accents), Clipboard(R.string.keyboard_menu_clipboard),
    }
    private val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private var page = Page.Home
    /** Labs › Keyboard › Clipboard history's page; [direct]: opened from the strip's tool, so going back leaves the menu. */
    private val clipboard = ClipboardPage(context, body, paste = { close(); ime.pasteCopied(it) }, redraw = { show(Page.Clipboard) })
    private var direct = false
    private val prefs get() = ime.preferences
    init { addView(body); isFillViewport = true }
    private fun dp(n: Int) = (resources.displayMetrics.density * n).roundToInt()
    private fun s(id: Int) = context.getString(id)
    private fun more(value: String) = context.getString(R.string.keyboard_menu_more_value, value)
    private fun onOff(on: Boolean) = s(if (on) R.string.keyboard_on else R.string.keyboard_off)
    private val chosen get() = s(R.string.keyboard_menu_chosen)
    fun home() = show(Page.Home)
    fun tools() = show(Page.Tools)
    fun refreshTools() {
        if (visibility == VISIBLE && page == Page.Tools) tools()
    }
    fun language() = show(Page.Language)
    fun accents(values: List<String>, pick: (String) -> Unit) {
        page = Page.Accents; title(s(page.title), false); body.removeAllViews(); scrollTo(0, 0)
        values.forEach { v -> row(v, "") { pick(v) } }
    }
    /** Automatic with the language it dictates in now, in that language's own name ("Automatic · English"): it
     * follows the keyboard layout or the phone, never the speech, so the menu says which one it is. With Labs › Automatic
     * listens for the language choosing among several, it names none ("Automatic"), and its entry in the list names
     * them all ([choices]: "Automatic · English, Español"). */
    private fun automatic(choices: Boolean = false): String {
        return (if (prefs.detectSpeech) "Detect · fallback " else "Device / layout · ") + prefs.automaticLanguage.label
    }
    /** More characters came from a key, so going back leaves the menu. */
    fun back() {
        when {
            page == Page.Editing -> tools()
            page == Page.Tools || page == Page.Home || page == Page.Accents || page == Page.Clipboard && direct -> close()
            else -> home()
        }
    }
    fun clipboardPage(direct: Boolean) {
        this.direct = direct; clipboard.holding = null; clipboard.clearing = false; show(Page.Clipboard)
    }

    private fun show(next: Page) {
        // The Clipboard page redraws in place after a hold, Pin or Clear: it keeps its scroll.
        val again = next == Page.Clipboard && page == Page.Clipboard
        page = next; title(s(next.title), next == Page.Tools); body.removeAllViews(); if (!again) scrollTo(0, 0)
        when (next) {
            Page.Tools -> {
                if (ime.engine.secure) return home()
                val history = ime.feedback.clipboardHistory
                val first = toolRow()
                tile(first, R.drawable.ic_emoji, R.string.keyboard_emoji, ime.engine.emojiAvailable) { emoji() }
                tile(first, R.drawable.ic_clipboard, R.string.keyboard_menu_clipboard, history,
                    if (history) R.string.keyboard_menu_clipboard else R.string.quick_history_off) {
                    if (ime.feedback.clipboardHistory) clipboardPage(direct = true)
                }
                tile(first, R.drawable.ic_paste, R.string.keyboard_tool_paste, ime.hasClipboard()) {
                    close()
                    ime.pasteClipboard()
                }
                val second = toolRow()
                tile(second, R.drawable.ic_undo, R.string.quick_undo, ime.engine.canUndoAutocorrection, R.string.keyboard_tool_undo) {
                    ime.engine.undoAutocorrection()
                    close()
                }
                tile(second, R.drawable.ic_settings, R.string.quick_settings) { close(); ime.openKeyboardSettings() }
                tile(second, R.drawable.ic_edit_text, R.string.quick_text) { show(Page.Editing) }
            }
            Page.Editing -> {
                if (ime.engine.secure) return home()
                fun movement(label: Int, step: Int, select: Boolean = false) = row(s(label), "") {
                    if (!ime.engine.secure) ime.engine.cursorSlide().moveTo(step, select)
                }
                movement(R.string.quick_left, -1)
                movement(R.string.quick_right, 1)
                movement(R.string.quick_select_left, -1, true)
                movement(R.string.quick_select_right, 1, true)
                row(s(R.string.quick_select_all), "") {
                    if (!ime.engine.secure) ime.currentInputConnection?.performContextMenuAction(android.R.id.selectAll)
                    close()
                }
            }
            Page.Home -> {
                // Labs › Keyboard › Clipboard history; never in a password field.
                if (ime.feedback.clipboardHistory && !ime.engine.secure)
                    row(s(R.string.keyboard_menu_clipboard), s(R.string.keyboard_menu_arrow)) { clipboardPage(direct = false) }
                row(s(R.string.keyboard_menu_style), more(s(prefs.style.label))) { show(Page.Style) }
                row(s(R.string.keyboard_menu_language), more(prefs.language?.label ?: automatic())) { show(Page.Language) }
                if (!ime.engine.secure) row("Morse code", "›") { show(Page.Morse) }
                row("Keyboard settings", "›") { close(); ime.openKeyboardSettings() }
                row(s(R.string.keyboard_menu_feedback), s(R.string.keyboard_menu_arrow)) { show(Page.Feedback) }
                // Cleanup repairs English, Spanish, German, Norwegian and Indonesian: another language says so rather
                // than an On that would never run (SpokenCleanup.supports).
                if ((prefs.language?.let { listOf(it) } ?: prefs.automaticCandidates).all { SpokenCleanup.supports(it.code) })
                    row(s(R.string.keyboard_menu_clean), onOff(prefs.clean)) { prefs.clean = !prefs.clean; home() }
                else row(s(R.string.keyboard_menu_clean), s(R.string.keyboard_menu_clean_unavailable)) {}
                // Labs › Keyboard › Volume in the Hex menu: Android's own volume panel, as a volume key shows it. The
                // volume stays as it is until the person moves a slider; the keyboard and its field stay open.
                if (ime.feedback.volumeInMenu) row(s(R.string.keyboard_menu_volume), "") { close(); showVolumePanel() }
                // Labs › Keyboard › Voice bar from the Hex menu: the keys collapse into a dictation bar in this field.
                if (ime.feedback.voiceBarFromMenu && !ime.engine.secure)
                    row(s(R.string.voice_only), "") { close(); ime.collapseKeys() }
                // The system's own switcher sits in the navigation bar; this reaches the next keyboard without it.
                row(s(R.string.keyboard_next), "") { close(); ime.nextIme() }
            }
            Page.Feedback -> {
                val f = ime.feedback
                row(s(R.string.keyboard_menu_popups), onOff(f.popups)) { f.popups = !f.popups; show(next) }
                row(s(R.string.keyboard_menu_haptics), onOff(f.haptics)) { f.haptics = !f.haptics; show(next) }
            }
            Page.Style -> Style.entries.filterNot { it == Style.Verbatim }.forEach { value -> row(s(value.label), if (prefs.style == value) chosen else "") {
                prefs.style = value; home()
            } }
            // Labs › Keyboard › Recent languages first: the last languages picked here lead, after Automatic. Off, the
            // order is fixed and nothing is recorded.
            Page.Language -> {
                val recent = ime.feedback.recentLanguagesFirst
                val languages = if (recent) DictationLanguage.recentFirst(prefs.recentLanguages) else DictationLanguage.entries
                (listOf(null) + languages.filter { it.code in ly.anoma.hex.speech.TinyAsr.languages }).forEach { value ->
                    row(value?.label ?: automatic(choices = true), if (prefs.language == value) chosen else "") {
                        prefs.language = value; ime.nextEnglish = null
                        if (recent && value != null) prefs.recentLanguages = DictationLanguage.recorded(prefs.recentLanguages, value)
                        close()
                    }
                }
            }
            Page.Morse -> {
                title("Morse code", false)
                body.addView(MorsePanel(context, ime, close))
            }
            Page.Accents -> Unit
            Page.Clipboard -> clipboard.fill()
        }
    }

    /** Android chooses the stream (media while something plays, else its default), as a volume key would; ADJUST_SAME
     * changes nothing, so it needs no permission or Do Not Disturb access. */
    private fun showVolumePanel() {
        context.getSystemService(AudioManager::class.java)?.adjustSuggestedStreamVolume(
            AudioManager.ADJUST_SAME, AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI)
    }

    private fun toolRow() = LinearLayout(context).also {
        body.addView(it, LinearLayout.LayoutParams(-1, -2, 1f))
    }

    private fun tile(parent: LinearLayout, icon: Int, label: Int, enabled: Boolean = true,
                     description: Int = label, action: () -> Unit) {
        val tile = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            minimumHeight = dp(56)
            isFocusable = true
            contentDescription = s(description)
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(context.getColor(R.color.key))
            }
            addView(android.widget.ImageView(context).apply {
                setImageResource(icon)
                setColorFilter(context.getColor(R.color.ink))
            }, LinearLayout.LayoutParams(dp(23), dp(23)))
            addView(TextView(context).apply {
                text = s(label)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(dp(3), dp(4), dp(3), 0)
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
                setTextColor(context.getColor(R.color.ink))
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                useInter(500)
            })
            isEnabled = enabled
            alpha = if (enabled) 1f else .45f
            setOnClickListener {
                if (isEnabled && isShown && !ime.engine.secure) {
                    tap(context, ime.feedback.haptics, Tap.Release, ime.feedback.vibrationPercent)
                    action()
                }
            }
        }
        parent.addView(tile, LinearLayout.LayoutParams(0, -1, 1f).apply {
            setMargins(dp(4), dp(4), dp(4), dp(4))
        })
    }

    private fun row(label: String, value: String, click: () -> Unit) {
        val line = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(4), dp(16), dp(4))
            minimumHeight = dp(44); isFocusable = true
            contentDescription = if (value.isEmpty()) label else label + ", " + value.trimEnd(' ', '›')
            setOnClickListener { click() }
        }
        fun text(s: String, weight: Int, color: Int) = TextView(context).apply {
            text = s; setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f); useInter(weight); includeFontPadding = false
            setTextColor(context.getColor(color)); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        line.addView(text(label, 500, R.color.ink), LinearLayout.LayoutParams(0, -2, 1f))
        line.addView(text(value, 450, R.color.quiet))
        body.addView(line)
    }
}
