package ly.anoma.hex.keyboard

import android.content.Context
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import androidx.core.view.children
import androidx.core.view.doOnPreDraw
import ly.anoma.hex.R
import ly.anoma.hex.speech.SpeechPhase
import ly.anoma.hex.typing.Suggestion

/** The keyboard's root view: the strip, then the keys or the Hex menu in their place. [compact] is Labs › Keyboard ›
 * Hardware keyboard: the strip alone, the keys left out, while a Bluetooth or USB keyboard is attached. */
internal class KeyboardView(context: Context, private val ime: HexKeyboard, val compact: Boolean = false) : LinearLayout(context), KeyboardSurface {
    private val appearance = ime.feedback.keyAppearance(ime.resources.configuration.uiMode)
    val paints = KeyPaints(appearance, context::getColor)
    private val feedback = LetterFeedback(this, paints)
    /** The rows' height these keys were built at (Settings › Keyboard › Height, or Labs › Keyboard › Custom height,
     * on this screen). */
    private val size = KeySize.of(resources, ime.feedback.heightShare)
    private val transcript = VoiceDraft(context, ime.voiceModel, ime::editVoice, ime::discardDraft, ime::draftOwner, ime::insertDraft)
    val hasManualDraft: Boolean get() { transcript.syncDraft(); return transcript.hasManualDraft }
    fun syncDraft() = transcript.syncDraft()
    fun preview(value: String) {
        transcript.partial(value)
        strip.voiceEditable(!transcript.editing && value.isNotBlank() && ime.canEditVoice)
    }
    fun editPartial() = transcript.editPartial()
    fun editVoice() {
        flushRollover()
        cancelGestures()
        strip.voiceEditable(false)
        ime.engine.editDraft(transcript)
    }
    fun detachDraft() = transcript.detach()
    fun showReview(reviews: VoiceReviewController, field: Int, connected: Boolean, shown: Boolean): Boolean {
        syncDraft()
        return reviews.show(ime.voiceModel, field, connected, ime.engine.secure, shown, ime.engine, transcript) {
            cancelGestures()
            strip.voiceEditable(false)
            transcript.render()
            if (transcript.ready) strip.visibility = GONE
        }
    }
    fun clearVoice() {
        cancelGestures()
        ime.engine.editDraft(null)
        transcript.clear()
        if (!keys.emojiOpen) strip.visibility = VISIBLE
    }
    private val strip = StripView(context, ime, this, compact)
    private val keys = KeyPlaneView(context, ime, this, feedback, size)
    private val menu: SpeechMenu
    private var phase = SpeechPhase.Idle
    /** Where the key held for More characters was, so TalkBack's focus can go back to it. */
    private var heldAt: IntArray? = null

    init {
        orientation = VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        // On edge-to-edge IME windows the system draws its back and switcher buttons and the
        // gesture handle over the bottom of our window: 48 dp, which Android 14 and later report
        // as the caption bar inside systemBars (navigationBars alone is the 24 dp handle). Keys stay
        // above it. Where the window already ends above the navigation bar (Android 12) it is 0.
        setOnApplyWindowInsetsListener { _, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            if (paddingLeft != bars.left || paddingRight != bars.right || paddingBottom != bars.bottom) {
                setPadding(bars.left, 0, bars.right, bars.bottom)
                // Insets can arrive inside the layout pass that sized the window without them (a new view after
                // a rotation): measure again after it, or the window keeps that height and clips the bottom row.
                post { requestLayout() }
            }
            insets
        }
        setBackgroundColor(context.getColor(R.color.keyboard))
        addView(transcript, LayoutParams(-1,-2))
        addView(strip, LayoutParams(LayoutParams.MATCH_PARENT, strip.stripHeight))
        addView(keys, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        if (compact) keys.visibility = GONE
        menu = SpeechMenu(context, ime, strip::title, ::closeMenu, ::openEmoji).apply { visibility = GONE }
        addView(menu, LayoutParams(-1, keys.menuHeight))
        status(SpeechPhase.Idle, if (compact) ime.feedback.hardwareShortcut.hint(context)
            else context.getString(R.string.keyboard_hint_hold))
        if (transcript.editing) {
            strip.voiceEditable(false)
            if (transcript.ready) strip.visibility = GONE
        }
    }

    /** Whether these keys are still the size Settings asks for: a new height needs a new view. */
    fun splitChanged() = keys.requestLayout()
    fun sized(share: Float) = size.share == share
    fun matchesAppearance() = appearance == ime.feedback.keyAppearance(ime.resources.configuration.uiMode)

    override fun showPage(page: KeyboardPage) {
        keys.showPage(page)
        resizeMenu()

        val title = context.getString(R.string.keyboard_pane, page.language.label)
        if (accessibilityPaneTitle != title) accessibilityPaneTitle = title
    }
    override fun shown(slots: List<Suggestion?>, refinement: WordRefinement?) = strip.suggestions(slots, refinement)
    override fun undoDictation(shown: Boolean) = strip.undo(shown)
    override fun toolsChanged() {
        strip.update()
        menu.refreshTools()
    }
    fun notice(notice: StripNotice?) = strip.notice(notice)
    /** The strip's notice showing now, if any. */
    val shownNotice get() = strip.shownNotice
    /** Android's inline autofill suggestions (the service's own views) in the strip's word slots. */
    fun inlineSuggestions(unpinned: List<View>, pinned: List<View>) =
        strip.inlineSuggestions(unpinned, pinned)


    fun openEmoji() {
        if (compact || strip.recording || transcript.editing) return
        closeMenu(); ime.engine.clearForDictation()
        strip.visibility = GONE; keys.openEmoji(strip.stripHeight)
    }
    /** Labs › Keyboard › Emoji search is open: Back leaves it. */
    val searchingEmoji get() = keys.emojiOpen && keys.searching
    fun closeEmoji() {
        if (!keys.emojiOpen) return
        keys.closeEmoji(); strip.visibility = VISIBLE; strip.update()
    }
    /** The menu takes the keys' height for the page, the number row included: opening it never resizes. */
    private fun resizeMenu() {
        val params = menu.layoutParams ?: return
        if (params.height == keys.menuHeight) return
        params.height = keys.menuHeight
        menu.layoutParams = params
    }
    fun openTools() = showMenu(tools = !ime.engine.secure)
    fun openMenu() = showMenu(tools = false)
    private fun showMenu(tools: Boolean) {
        if (compact || strip.recording || transcript.editing) return
        closeEmoji()
        resizeMenu()
        keys.visibility = GONE; menu.visibility = VISIBLE
        strip.choosing = true
        strip.menuOpened()
        if (tools) menu.tools() else menu.home()
        strip.update()
    }
    fun openLanguageMenu() { openMenu(); menu.language() }
    /** The strip's Clipboard tool: the menu's Clipboard page, which going back closes. */
    fun openClipboard() { openMenu(); if (menu.visibility == VISIBLE) menu.clipboardPage(direct = true) }
    fun openAccents(accents: List<String>, from: View) {
        openMenu(); if (menu.visibility != VISIBLE) return
        heldAt = IntArray(2).also(from::getLocationInWindow).let { intArrayOf(it[0] + from.width / 2, it[1] + from.height / 2) }
        menu.accents(accents) { accent -> closeMenu(); ime.engine.type(accent) }
    }
    fun backInMenu() { if (menu.visibility == VISIBLE) menu.back() }
    /** [configure] false: the caller sets typing up next (a new field), so the keys are drawn once. */
    fun closeMenu(configure: Boolean = true) {
        if (menu.visibility != VISIBLE) return
        menu.visibility = GONE; keys.visibility = VISIBLE
        strip.choosing = false; strip.menuClosed(); keys.refreshSpace()
        if (configure) ime.engine.configureTyping(keepWord = true)
        strip.update()

        val at = heldAt ?: return
        heldAt = null
        keys.doOnPreDraw {
            fun find(v: View): View? = if (v is KeyCap && v.isShown && Rect().also { v.getGlobalVisibleRect(it) }.contains(at[0], at[1])) v
                else (v as? ViewGroup)?.children?.firstNotNullOfOrNull(::find)
            find(keys)?.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
        }
    }
    /** [note]: [hint] is a dictation's note, not the idle hint. */
    fun status(phase: SpeechPhase, hint: String, note: Boolean = false) {
        cue(this.phase, phase); this.phase = phase
        val idle = phase == SpeechPhase.Idle
        strip.prepare(phase, hint)
        if (!idle) { heldAt = null; closeMenu() }
        strip.status(phase, hint, menu.visibility == VISIBLE, note)
        // Keep the snapshotted paste language visible until this dictation has finished.
        if (idle) keys.refreshSpace()
        strip.update()
    }
    /** iPhone Hex's light tap as dictation starts; as the microphone closes (done, cancelled or failed), a
     * lighter tick that iPhone Hex doesn't have, so someone using TalkBack, which is quiet while Hex records,
     * feels both ends: a click and a tick, as Android's own pair for a gesture's start and end. */
    private fun cue(from: SpeechPhase, to: SpeechPhase) {
        fun recording(p: SpeechPhase) = p == SpeechPhase.Opening || p == SpeechPhase.Listening
        val cue = when {
            !recording(from) && recording(to) -> Tap.Start
            recording(from) && !recording(to) -> Tap.End
            else -> return
        }
        tap(context, ime.feedback.haptics, cue)
    }
    /** Labs › Keyboard › Hex key on the left changed: the strip moves its Hex key to that end. */
    fun hexKeySideChanged() = strip.placeHexKey()
    fun setLevel(value: Float) = strip.setLevel(value)
    fun flushRollover() = keys.flushRollover()
    fun cancelGestures() { strip.cancelGestures(); keys.cancelGestures() }
    /** The editor went away: the next one starts on the letters. */
    fun reset() { preview(""); heldAt = null; closeMenu(); closeEmoji() }
}
