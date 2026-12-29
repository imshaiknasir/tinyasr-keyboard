package ly.anoma.hex.keyboard

import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import ly.anoma.hex.R

/** Local key destination. No InputConnection, prediction, clipboard or learning. */
internal interface DraftInput {
    fun type(value: String)
    fun delete()
}

/** Keep manual changes when the recognizer revises the unfinished tail. If the
 * same words changed on both sides, keep the user's version and expose the
 * complete recognition separately for review. Never insert a guess automatically. */
internal fun mergeTranscript(old: String, edited: String, incoming: String): String {
    if (edited == old) return incoming
    if (incoming == old || incoming.isEmpty()) return edited
    val shared = old.commonPrefixWith(incoming).length
    val tail = old.length - shared
    if (tail <= edited.length && edited.regionMatches(edited.length - tail, old, shared, tail))
        return edited.dropLast(tail) + incoming.substring(shared)
    // Capitalization or punctuation can change at finalization. Reconcile new
    // words only if the original tokens are still a prefix of the new result.
    val tokens = Regex("[\\p{L}\\p{N}]+")
    val prior = tokens.findAll(old).iterator()
    val fresh = tokens.findAll(incoming).iterator()
    var end = 0
    while (prior.hasNext()) {
        if (!fresh.hasNext()) return edited
        val word = fresh.next()
        if (!word.value.equals(prior.next().value, ignoreCase = true)) return edited
        end = word.range.last + 1
    }
    return if (end > 0 && fresh.hasNext()) edited.trimEnd() + incoming.substring(end) else edited
}

internal class VoiceDraft(context: Context, private val startEdit: () -> Boolean,
                          private val discard: () -> Unit, private val insert: (String) -> Unit) :
    LinearLayout(context), DraftInput {
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private val ink = context.getColor(R.color.ink)
    private var original = ""
    private var alternate: String? = null
    var editing = false
        private set
    var ready = false
        private set
    private fun action(label: String, click: () -> Unit) = TextView(context).apply {
        text = label
        gravity = Gravity.CENTER
        setTextColor(ink)
        textSize = 15f
        minHeight = dp(44)
        setPadding(dp(10), 0, dp(10), 0)
        setOnClickListener { click() }
    }
    private val live = TextView(context).apply {
        setTextColor(ink)
        textSize = 16f
        maxLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
        setPadding(dp(12), dp(6), 0, dp(6))
    }
    private val edit = action("Edit") {
        if (original.isNotEmpty() && startEdit()) begin()
    }
    private val field = EditText(context).apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        showSoftInputOnFocus = false
        isSaveEnabled = false
        isLongClickable = false
        contentDescription = "Dictation draft"
        setTextColor(ink)
        setHintTextColor(context.getColor(R.color.quiet))
        hint = "Edit dictation"
        textSize = 16f
        minLines = 2
        maxLines = if (resources.configuration.orientation == 2) 2 else 4
        setPadding(dp(12), dp(6), dp(12), dp(6))
    }
    private val preview = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(live, LayoutParams(0, -2, 1f))
        addView(edit)
    }
    private val compare = action("Original") { swap() }
    private val actions = LinearLayout(context).apply {
        addView(action("Discard", discard), LayoutParams(0, -2, 1f))
        addView(compare, LayoutParams(0, -2, 1f))
        addView(action("Insert") { if (ready) insert(field.text.toString()) }, LayoutParams(0, -2, 1f))
    }
    init {
        orientation = VERTICAL
        visibility = GONE
        setBackgroundColor(context.getColor(R.color.keyboard))
        isSaveFromParentEnabled = false
        importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        importantForContentCapture = IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
        addView(preview)
        addView(field)
        addView(actions)
        clear()
    }
    fun partial(value: String, editable: Boolean) {
        if (ready || (editing && value.isEmpty())) return
        if (editing) update(value) else {
            original = value
            live.text = value.takeLast(72)
            edit.visibility = if (editable) VISIBLE else GONE
            visibility = if (value.isBlank()) GONE else VISIBLE
        }
    }
    private fun begin() {
        editing = true
        preview.visibility = GONE
        visibility = VISIBLE
        field.visibility = VISIBLE
        field.setText(original)
        field.setSelection(original.length)
        field.requestFocus()
    }
    private fun update(value: String) {
        val shown = field.text.toString()
        val merged = mergeTranscript(original, shown, value)
        original = value
        if (shown == merged) return
        val cursor = field.selectionEnd
        field.setText(merged)
        field.setSelection(if (cursor == shown.length && shown.isEmpty()) merged.length else cursor.coerceIn(0, merged.length))
    }
    fun review(value: String) {
        if (!editing) { original = value; begin() } else update(value)
        ready = true
        actions.visibility = VISIBLE
        compare.visibility = if (field.text.toString() == original) INVISIBLE else VISIBLE
    }
    private fun swap() {
        val current = field.text.toString()
        field.setText(alternate ?: original)
        alternate = current
        field.setSelection(field.length())
        compare.text = if (compare.text == "Original") "Edited" else "Original"
    }
    override fun type(value: String) {
        if (!editing) return
        val start = minOf(field.selectionStart, field.selectionEnd).coerceAtLeast(0)
        val end = maxOf(field.selectionStart, field.selectionEnd).coerceAtLeast(start)
        field.text.replace(start, end, value)
        field.setSelection(start + value.length)
    }
    override fun delete() {
        if (!editing) return
        if (field.selectionStart != field.selectionEnd) { type(""); return }
        val end = field.selectionEnd
        if (end > 0) {
            val start = end - DeleteSlide.lastCharacter(field.text.substring(0, end))
            field.text.delete(start, end)
            field.setSelection(start)
        }
    }
    fun clear() {
        original = ""
        alternate = null
        editing = false
        ready = false
        visibility = GONE
        field.clearFocus()
        field.setText("")
        live.text = ""
        field.visibility = GONE
        actions.visibility = GONE
        preview.visibility = VISIBLE
        compare.text = "Original"
    }
}
