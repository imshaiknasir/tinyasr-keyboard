package ly.anoma.hex.keyboard

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.speech.SpeechPhase
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** Labs › Keyboard › Voice-only mode: the whole keyboard while its voice subtype is current. The well,
 * waveform and round keys are the strip's, so dictating from another keyboard's voice key looks the same:
 * the status and level while it records, ✓ to finish (or to start again), ✕ to go back without it.
 * Streaming partials sit above the bar as display-only preview text, as on the full keyboard.
 * [collapsed]: Labs › Keyboard › Voice bar from the Hex menu's bar in the full keyboard's place instead. It waits
 * idle with the circular microphone to start, and its first key is Show keyboard, which brings the keys back in the same field. */
internal class VoiceBarView(context: Context, private val tap: () -> Unit, private val cancel: () -> Unit,
                            val collapsed: Boolean = false) : LinearLayout(context) {
    private val density = resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).roundToInt()
    private fun px(value: Float) = (value * density).roundToInt()
    val nightMode = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
    private val ink = context.getColor(R.color.ink)
    private val pill = px(KeyboardMetrics.PILL)
    private val scope = DotScopeView(context)
    private val statusText = TextView(context)
    private val transcript = TextView(context)
    private val check = ImageView(context)
    private val spinner = ProgressBar(context, null, 0, android.R.style.Widget_Material_ProgressBar_Small)
    private var phase = SpeechPhase.Idle
    private val cancelKey = FrameLayout(context).apply {
        contentDescription = context.getString(voiceBarCancelName(collapsed))
        isFocusable = true
        addView(View(context).apply { isDuplicateParentStateEnabled = true; background = pressable(R.color.modifier) },
            FrameLayout.LayoutParams(pill, pill, Gravity.CENTER))
        addView(icon(if (collapsed) R.drawable.ic_keyboard else R.drawable.ic_cancel),
            FrameLayout.LayoutParams(dp(19), dp(19), Gravity.CENTER))
        setOnClickListener { cancel() }
    }
    private val doneKey = FrameLayout(context).apply {
        contentDescription = context.getString(R.string.keyboard_finish_dictation); isFocusable = true
        addView(View(context).apply { isDuplicateParentStateEnabled = true; background = pressable(R.color.key) },
            FrameLayout.LayoutParams(pill, pill, Gravity.CENTER))
        check.setImageResource(R.drawable.ic_check); check.imageTintList = ColorStateList.valueOf(ink)
        addView(check, FrameLayout.LayoutParams(dp(19), dp(19), Gravity.CENTER))
        spinner.indeterminateTintList = ColorStateList.valueOf(ink)
        spinner.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        spinner.visibility = GONE
        addView(spinner, FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER))
        setOnClickListener { tap() }
    }

    init {
        orientation = VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        setBackgroundColor(context.getColor(R.color.keyboard))
        setPadding(dp(12), dp(12), dp(12), dp(12))
        // The system's back and switcher buttons and gesture handle sit at the bottom of the IME window.
        setOnApplyWindowInsetsListener { _, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            setPadding(dp(12) + bars.left, dp(12), dp(12) + bars.right, dp(12) + bars.bottom)
            insets
        }
        transcript.apply {
            setTextColor(ink)
            setBackgroundColor(context.getColor(R.color.keyboard))
            textSize = 16f
            setLines(2)
            isSaveEnabled = false
            importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO
            importantForContentCapture = IMPORTANT_FOR_CONTENT_CAPTURE_NO
            visibility = GONE
        }
        statusText.apply {
            useInter(500); setTextColor(context.getColor(R.color.quiet)); textSize = 14f
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END; includeFontPadding = false
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), 0, dp(6), 0)
            isSaveEnabled = false
            importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO
            importantForContentCapture = IMPORTANT_FOR_CONTENT_CAPTURE_NO
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        scope.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        scope.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        val well = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = shape(R.color.sheet, pill / 2f)
            clipToOutline = true
        }
        well.addView(statusText, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        well.addView(scope, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(8) })
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(cancelKey, LayoutParams(dp(40), pill))
        row.addView(well, LayoutParams(0, pill, 1f).apply { marginStart = dp(8); marginEnd = dp(8) })
        row.addView(doneKey, LayoutParams(dp(40), pill))
        addView(transcript, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        status(SpeechPhase.Idle, context.getString(if (collapsed) R.string.voice_bar_hint else R.string.voice_only_hint))
    }

    /** [message] in the well, with the level while [phase] records and a spinner while it transcribes.
     * ✓ waits only while transcribing: idle it starts a dictation, so a blocked or failed start can retry. */
    fun status(phase: SpeechPhase, message: String) {
        this.phase = phase
        if (phase != SpeechPhase.Listening) preview("")
        statusText.ellipsize = TextUtils.TruncateAt.END
        statusText.text = message
        statusText.contentDescription = message
        val meter = voiceBarMeter(phase)
        if (meter.clear) scope.clear()
        scope.transcribing(meter.quiet)
        scope.visibility = if (meter.visible) VISIBLE else GONE
        val state = context.getString(if (meter.quiet) R.string.keyboard_transcribing else R.string.keyboard_recording)
        scope.contentDescription = voiceBarMeterName(phase, state)
        check.visibility = if (phase == SpeechPhase.Transcribing) GONE else VISIBLE
        // The collapsed bar starts nothing by itself: idle, its key is the microphone that starts a dictation.
        check.setImageResource(if (voiceBarIdleMic(collapsed, phase)) R.drawable.ic_mic else R.drawable.ic_check)
        doneKey.contentDescription = context.getString(voiceBarDoneName(phase))
        spinner.visibility = if (phase == SpeechPhase.Transcribing) VISIBLE else GONE
    }

    fun preview(partial: String) {
        transcript.text = partial.takeLast(72)
        transcript.visibility = if (!voiceBarShowsPartial(partial) || phase != SpeechPhase.Listening) GONE else VISIBLE
    }

    fun setLevel(value: Float) = scope.push(value)

    private fun icon(res: Int) = ImageView(context).apply { setImageResource(res); imageTintList = ColorStateList.valueOf(ink) }
    private fun shape(fill: Int, radius: Float) = GradientDrawable().apply { setColor(context.getColor(fill)); cornerRadius = radius }
    private fun pressable(fill: Int) = android.graphics.drawable.StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(context.getColor(R.color.pressed)) })
        addState(intArrayOf(), GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(context.getColor(fill)) })
    }
}

/** Voice-bar meter: live while recording, frozen and quiet while transcribing, cleared when idle. */
internal data class VoiceBarMeter(val visible: Boolean, val quiet: Boolean, val clear: Boolean)

internal fun voiceBarMeter(phase: SpeechPhase) = when (phase) {
    SpeechPhase.Idle -> VoiceBarMeter(visible = false, quiet = false, clear = true)
    SpeechPhase.Opening, SpeechPhase.Listening -> VoiceBarMeter(visible = true, quiet = false, clear = false)
    SpeechPhase.Transcribing -> VoiceBarMeter(visible = true, quiet = true, clear = false)
}

/** A streaming partial is display-only text above the bar. */
internal fun voiceBarShowsPartial(partial: String) = partial.isNotEmpty()

internal fun voiceBarMeterName(phase: SpeechPhase, state: String) =
    if (voiceBarMeter(phase).visible) state else null

internal fun voiceBarIdleMic(collapsed: Boolean, phase: SpeechPhase) =
    collapsed && phase == SpeechPhase.Idle

internal fun voiceBarDoneName(phase: SpeechPhase) = when (phase) {
    SpeechPhase.Opening, SpeechPhase.Listening -> R.string.keyboard_finish_dictation
    SpeechPhase.Transcribing -> R.string.keyboard_transcribing
    SpeechPhase.Idle -> R.string.keyboard_hex
}

internal fun voiceBarCancelName(collapsed: Boolean) =
    if (collapsed) R.string.voice_bar_show_keyboard else R.string.voice_only_back
