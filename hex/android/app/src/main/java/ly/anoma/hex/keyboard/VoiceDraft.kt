package ly.anoma.hex.keyboard

import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import ly.anoma.hex.R

/** Local key destination. No InputConnection, prediction, clipboard or learning. */
internal interface DraftInput {
    fun type(value: String)
    fun delete()
}

/** Keep manual changes when the recognizer revises the unfinished tail. If the
 * same words changed on both sides, keep the user's version and expose the
 * complete recognition separately for review. Never insert a guess automatically. */
internal class VoiceDraft(context: Context, private val model: VoiceDraftModel,
                          private val startEdit: () -> Boolean, private val discard: () -> Unit,
                          private val owner: () -> DraftOwner?, private val insert: (DraftOwner) -> Unit) :
    LinearLayout(context), DraftInput {
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private val ink = context.getColor(R.color.ink)
    val editing get() = model.editing
    val ready get() = model.ready
    val hasManualDraft get() = model.hasManualDraft
    private fun action(label: String, click: () -> Unit) = TextView(context).apply {
        text = label
        gravity = Gravity.CENTER
        setTextColor(ink)
        textSize = 15f
        minHeight = dp(48)
        // Allow wrapping on narrow screens and at large system font sizes.
        setPadding(dp(4), dp(4), dp(4), dp(4))
        setOnClickListener { click() }
    }
    private val live = TextView(context).apply {
        setTextColor(ink)
        textSize = 16f
        setOnClickListener { editPartial() }
        maxLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
        setPadding(dp(12), dp(6), 0, dp(6))
    }
    fun editPartial() {
        if (!detached && !editing && !ready && model.original.isNotBlank() && startEdit()) begin()
    }
    private val field = EditText(context).apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        showSoftInputOnFocus = false
        isSaveEnabled = false
        isLongClickable = false
        contentDescription = "Dictation draft"
        // Theme.InputMethod can supply a light EditText even when the IME ink is light.
        backgroundTintList = null
        setBackgroundColor(context.getColor(R.color.key))
        isForceDarkAllowed = false
        highlightColor = android.graphics.Color.argb(56, android.graphics.Color.red(ink),
            android.graphics.Color.green(ink), android.graphics.Color.blue(ink))
        textCursorDrawable = android.graphics.drawable.GradientDrawable().apply {
            setColor(ink)
            setSize(dp(2).coerceAtLeast(1), dp(20))
        }
        gravity = Gravity.START or Gravity.TOP
        isVerticalScrollBarEnabled = true
        setTextColor(ink)
        setHintTextColor(context.getColor(R.color.quiet))
        hint = "Edit dictation"
        textSize = 16f
        minLines = 2
        maxLines = if (resources.configuration.orientation == 2) 2 else 4
        setPadding(dp(12), dp(6), dp(12), dp(6))
    }
    private val conflictView = TextView(context).apply {
        setTextColor(ink)
        textSize = 13f
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        setPadding(dp(12), 0, dp(12), dp(6))
        isSaveEnabled = false
        visibility = GONE
    }
    private val preview = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(live, LayoutParams(0, -2, 1f))
    }
    private val actions = LinearLayout(context).apply {
        orientation = HORIZONTAL
        isBaselineAligned = false
        setBackgroundColor(context.getColor(R.color.keyboard))
    }
    private var bound: DraftOwner? = null
    private var rendering = false
    private var detached = false
    private var compare: TextView? = null

    // Use new controls for a new owner. A posted performClick on an old
    // button must never dispatch through the next review’s listener.
    private fun bindActions() {
        val ticket = owner()?.takeIf { model.ready }
        if (ticket === bound) return
        bound = ticket
        actions.removeAllViews()
        compare = null
        if (ticket == null) return
        fun button(label: String, click: () -> Unit) = action(label) {
            if (!detached && ticket === owner()) click()
        }.also { actions.addView(it, LayoutParams(0, -2, 1f)) }
        button("Discard", discard)
        compare = button("Original") { swap() }
        button(if (model.incomplete) "Insert anyway" else "Insert") { insert(ticket) }
    }

    private fun refreshActions() {
        bindActions()
        compare?.let { compare ->
            compare.visibility = if (model.compareVisible) VISIBLE else GONE
            compare.text = model.compareLabel
        }
        conflictView.text = model.reviewNotice
        conflictView.visibility = if (conflictView.text.isEmpty()) GONE else VISIBLE
    }
    init {
        orientation = VERTICAL
        visibility = GONE
        setBackgroundColor(context.getColor(R.color.keyboard))
        isSaveFromParentEnabled = false
        importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        importantForContentCapture = IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
        addView(preview)
        addView(field, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(conflictView)
        addView(actions, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        field.doAfterTextChanged {
            if (!rendering && !detached && model.editing) {
                syncEditor()
                refreshActions()
            }
        }
        render()
    }
    fun syncDraft() = syncEditor()
    private fun syncEditor() {
        if (detached || !model.editing) return
        val start = field.selectionStart.let { if (it < 0) field.length() else it }
        val end = field.selectionEnd.let { if (it < 0) field.length() else it }
        model.syncWidget(field.text.toString(), start, end)
    }
    fun partial(value: String) {
        if (editing) syncEditor()
        if (ready || (editing && value.isEmpty())) return
        if (editing) {
            model.updateRecognizer(value)
            render()
        } else {
            model.partial(value)
            render()
        }
    }
    private fun begin() {
        model.beginEditing()
        render()
        field.requestFocus()
    }
    fun detach() {
        detached = true
        field.setText("")
        live.text = ""
        conflictView.text = ""
        actions.removeAllViews()
    }

    private fun swap() {
        syncEditor()
        model.swap()
        render()
    }
    override fun type(value: String) {
        if (detached || !editing) return
        syncEditor()
        model.type(value, model.selectionStart, model.selectionEnd)
        render()
    }
    override fun delete() {
        if (detached || !editing) return
        syncEditor()
        model.delete(model.selectionStart, model.selectionEnd)
        render()
    }
    fun clear() {
        model.clear()
        field.setText("")
        render()
    }
    fun render() {
        if (detached) return
        rendering = true
        try {
            renderModel()
        } finally {
            rendering = false
        }
    }

    private fun renderModel() {
        if (model.editing) {
            preview.visibility = GONE
            visibility = VISIBLE
            field.visibility = VISIBLE
            val shown = model.displayText
            if (field.text.toString() != shown) field.setText(shown)
            val start = model.selectionStart.coerceIn(0, shown.length)
            val end = model.selectionEnd.coerceIn(0, shown.length)
            field.setSelection(start, end)
            actions.visibility = if (model.ready) VISIBLE else GONE
            live.text = ""
            refreshActions()
        } else {
            preview.visibility = VISIBLE
            visibility = if (model.original.isBlank()) GONE else VISIBLE
            field.visibility = GONE
            field.clearFocus()
            if (field.text.isNotEmpty()) field.setText("")
            actions.visibility = GONE
            conflictView.visibility = GONE
            conflictView.text = ""
            live.text = previewTail(model.original)
            bindActions()
        }
    }
}
