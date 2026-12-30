package ly.anoma.hex.keyboard

import ly.anoma.hex.speech.SpeechOptions

internal data class MergeResult(val text: String, val conflict: String?)

private data class DraftToken(val text: String, val start: Int, val end: Int, val boundary: Boolean = false)

private fun hasCombiningMark(text: String): Boolean {
    var i = 0
    while (i < text.length) {
        val cp = text.codePointAt(i)
        when (Character.getType(cp)) {
            Character.NON_SPACING_MARK.toInt(),
            Character.COMBINING_SPACING_MARK.toInt(),
            Character.ENCLOSING_MARK.toInt() -> return true
        }
        i += Character.charCount(cp)
    }
    return false
}

private fun draftTokens(text: String): List<DraftToken> {
    val tokens = ArrayList<DraftToken>()
    val matcher = graphemes.matcher(text)
    var start = -1
    var end = -1
    fun flush() {
        if (start >= 0) tokens.add(DraftToken(text.substring(start, end), start, end))
        start = -1
        end = -1
    }
    while (matcher.find()) {
        val cluster = matcher.start()
        val cp = text.codePointAt(cluster)
        if (Character.isLetterOrDigit(cp) || cp == '_'.code) {
            if (start < 0) start = cluster
            end = matcher.end()
        } else {
            flush()
            // Non-word material is owned too. Keep each symbol intact, including
            // ZWJ sequences. Whitespace remains verbatim in the gaps between tokens.
            val symbol = matcher.group()
            if (!symbol.isBlank()) tokens.add(DraftToken(symbol, cluster, matcher.end(), boundary = true))
        }
    }
    flush()
    return tokens
}

private fun sameToken(a: DraftToken, b: DraftToken) = a.text.equals(b.text, ignoreCase = true)

private fun sharesLeadingToken(a: String, b: String): Boolean {
    val ta = draftTokens(a)
    val tb = draftTokens(b)
    return ta.isNotEmpty() && tb.isNotEmpty() && sameToken(ta[0], tb[0])
}

private fun isGraphemePrefix(prefix: String, text: String): Boolean {
    if (prefix.isEmpty()) return true
    if (text.length < prefix.length || !text.startsWith(prefix)) return false
    if (prefix.length == text.length) return true
    val matcher = graphemes.matcher(text)
    while (matcher.find()) {
        if (matcher.end() == prefix.length) return draftBreak(text, prefix.length)
        if (matcher.end() > prefix.length) return false
    }
    return false
}

private fun alignEditedTokens(oldTokens: List<DraftToken>, editedTokens: List<DraftToken>): Pair<Int, Int>? {
    var next = 0
    var lastOld = -1
    var lastEdited = -1
    for (i in oldTokens.indices) {
        var j = next
        while (j < editedTokens.size && !sameToken(oldTokens[i], editedTokens[j])) j++
        if (j < editedTokens.size) {
            lastOld = i
            lastEdited = j
            next = j + 1
        }
    }
    return if (lastOld >= 0) lastOld to lastEdited else null
}

internal fun mergeTranscriptResult(old: String, edited: String, incoming: String,
                                   manual: Boolean = edited != old): MergeResult {
    if (incoming.isEmpty()) return MergeResult(edited, null)
    if (incoming == edited) return MergeResult(edited, null)
    if (!manual && edited == old) {
        return if (sharesLeadingToken(old, incoming)) MergeResult(incoming, null)
        else MergeResult(edited, incoming)
    }
    if (old == incoming) return MergeResult(edited, null)
    if (edited.isEmpty()) {
        return if (old.isEmpty()) MergeResult(incoming, null) else MergeResult(edited, incoming)
    }
    if (old.isEmpty()) return MergeResult(edited, incoming)
    if (hasCombiningMark(old) || hasCombiningMark(incoming)) {
        if (!isGraphemePrefix(old, edited) || !isGraphemePrefix(old, incoming))
            return MergeResult(edited, incoming)
    }
    val oldTokens = draftTokens(old)
    val freshTokens = draftTokens(incoming)
    val editedTokens = draftTokens(edited)
    if (oldTokens.isEmpty() || oldTokens.size > freshTokens.size ||
        oldTokens.indices.any { !sameToken(oldTokens[it], freshTokens[it]) }) {
        return MergeResult(edited, incoming)
    }
    val suffix = freshTokens.subList(oldTokens.size, freshTokens.size)
    if (suffix.isEmpty()) return MergeResult(edited, null)
    // A change inside the recognized prefix may overlap a manually replaced
    // separator. Do not silently reinterpret an existing edit at that boundary.
    for (i in 1 until oldTokens.size) {
        val was = old.substring(oldTokens[i - 1].end, oldTokens[i].start)
        val now = incoming.substring(freshTokens[i - 1].end, freshTokens[i].start)
        if (was != now) return MergeResult(edited, incoming)
    }
    // Reappearance of a removed or replaced word could be intentional repetition.
    // Do not guess which occurrence to keep, even for deletions before the last anchor.
    val remaining = editedTokens.groupingBy { it.text.lowercase() }.eachCount()
    val baseline = oldTokens.groupingBy { it.text.lowercase() }.eachCount()
    fun missing(token: DraftToken): Boolean {
        val key = token.text.lowercase()
        return (baseline[key] ?: 0) > (remaining[key] ?: 0)
    }
    if (oldTokens.any { it.boundary && missing(it) } || suffix.any(::missing))
        return MergeResult(edited, incoming)
    val alignment = alignEditedTokens(oldTokens, editedTokens)
    val lastOld = alignment?.first ?: -1
    val lastEdited = alignment?.second ?: -1
    val manualTail = if (lastEdited >= 0) editedTokens.subList(lastEdited + 1, editedTokens.size) else editedTokens
    fun appendRemaining(consumed: Int): MergeResult {
        // Only the unmatched suffix can create a duplicate. Preserve an
        // insertion before a surviving anchor, including a moved symbol.
        // An agreed manual tail has already consumed its own occurrence.
        val established = oldTokens.take(lastOld + 1).groupingBy { it.text.lowercase() }.eachCount()
        val interior = editedTokens.take(lastEdited + 1).groupingBy { it.text.lowercase() }.eachCount()
        for (i in consumed until suffix.size) {
            val key = suffix[i].text.lowercase()
            if ((interior[key] ?: 0) > (established[key] ?: 0))
                return MergeResult(edited, incoming)
        }
        val next = oldTokens.size + consumed
        val gap = incoming.substring(freshTokens[next - 1].end, freshTokens[next].start)
        val tail = edited.substring(editedTokens.lastOrNull()?.end ?: 0)
        // A typed line break, tab or run of spaces already separates the next
        // word. Consume only the recognizer's separator, never trim the edit.
        if (tail.isNotEmpty() && (gap.isEmpty() || freshTokens[next].boundary))
            return MergeResult(edited, incoming)
        val separator = if (tail.isEmpty()) gap else ""
        return MergeResult(edited + separator + incoming.substring(freshTokens[next].start), null)
    }
    if (lastOld == oldTokens.size - 1) {
        if (manualTail.isEmpty()) return appendRemaining(0)
        var common = 0
        while (common < suffix.size && common < manualTail.size && sameToken(suffix[common], manualTail[common])) common++
        if (common == suffix.size) return MergeResult(edited, null)
        if (common < manualTail.size) return MergeResult(edited, incoming)
        return appendRemaining(common)
    }
    val removed = oldTokens.size - lastOld - 1
    if (manualTail.isEmpty()) return appendRemaining(0)
    // A single corrected token can take a clean continuation. Extra manual
    // words beyond that correction have no unique insertion point.
    if (removed == 1 && manualTail.size == 1) {
        if (manualTail.single().boundary || oldTokens.last().boundary) return MergeResult(edited, incoming)
        if (!sameToken(manualTail.single(), suffix.first())) return appendRemaining(0)
        return if (suffix.size == 1) MergeResult(edited, null) else MergeResult(edited, incoming)
    }
    return MergeResult(edited, incoming)
}

internal fun mergeTranscript(old: String, edited: String, incoming: String): String =
    mergeTranscriptResult(old, edited, incoming).text

internal class TranscriptMerger {
    private var base: String? = null
    private var manual = false
    // An agreed deletion disappears from the next baseline. Keep its ownership
    // for the lifetime of this draft, including repeated words and corrections.
    private val removed = mutableSetOf<String>()
    // A removed trailing separator has no token after recognition agrees.
    private var separatorDeleted = false
    private var conflict: String? = null
    val hasManual get() = manual

    fun reset(baseline: String? = null) {
        base = baseline
        manual = false
        removed.clear()
        separatorDeleted = false
        conflict = null
    }

    fun baseline(value: String) {
        if (!manual) {
            base = value
            conflict = null
        }
    }

    fun markManual(before: String, after: String) {
        if (before == after) return
        manual = true
        // Keep a deletion across agreement and edits elsewhere without retaining
        // copies of the draft. A new explicit separator releases the boundary.
        if (after.isEmpty() || after.last().isWhitespace()) {
            separatorDeleted = false
        } else if (before.lastOrNull()?.isWhitespace() == true) {
            separatorDeleted = true
        }
        val counts = draftTokens(after).groupingBy { it.text.lowercase() }.eachCount()
        draftTokens(before).groupingBy { it.text.lowercase() }.eachCount().forEach { (word, count) ->
            if ((counts[word] ?: 0) < count) removed.add(word)
        }
    }

    fun resolve() { conflict = null }

    fun update(incoming: String, edited: String): MergeResult {
        val old = base
        if (old == null) {
            if (incoming.isNotEmpty()) base = incoming
            conflict = null
            return MergeResult(incoming, null)
        }
        if (incoming.isEmpty()) return MergeResult(edited, conflict)
        if (incoming == edited) {
            if (edited != old) manual = true
            base = incoming
            conflict = null
            return MergeResult(edited, null)
        }
        if (conflict != null) {
            base = incoming
            conflict = incoming
            return MergeResult(edited, conflict)
        }
        if (!manual && edited == old) {
            base = incoming
            conflict = null
            return MergeResult(incoming, null)
        }
        if (old == incoming) return MergeResult(edited, null)
        val resurrected = removed.isNotEmpty() && draftTokens(incoming).drop(draftTokens(old).size)
            .any { it.text.lowercase() in removed }
        val result = if (resurrected || separatorDeleted) MergeResult(edited, incoming)
            else mergeTranscriptResult(old, edited, incoming, manual || edited != old)
        if (edited != old) manual = true
        base = incoming
        conflict = result.conflict
        return MergeResult(result.text, conflict)
    }
}

internal fun previewTail(value: String, limit: Int = 72): String {
    if (value.length <= limit || limit <= 0) return value
    val starts = ArrayList<Int>()
    val matcher = graphemes.matcher(value)
    while (matcher.find()) if (draftBreak(value, matcher.start())) starts.add(matcher.start())
    if (starts.isEmpty()) return value.takeLast(limit)
    val target = value.length - limit
    var start = starts.last()
    for (s in starts) {
        if (s >= target) {
            start = s
            break
        }
    }
    return value.substring(start)
}

internal class VoiceDraftModel {
    private val merger = TranscriptMerger()
    var original = ""
        private set
    var text = ""
        private set
    var editing = false
        private set
    var ready = false
        private set
    var conflict: String? = null
        private set
    var selectionStart = 0
        private set
    var selectionEnd = 0
        private set
    var incomplete = false
        private set
    private var showingOriginal = false

    val displayText get() = if (showingOriginal) original else text
    val compareVisible get() = editing && (showingOriginal || text != original)
    val compareLabel get() = if (showingOriginal) "Edited" else "Original"
    // The full alternative belongs in the scrollable editor via Original, never above the actions.
    val reviewNotice get() = when {
        incomplete -> "Incomplete — check draft"
        conflict == null -> ""
        !ready -> "Edit kept"
        showingOriginal -> "Original speech"
        else -> "Edit kept — see Original"
    }
    val hasManualDraft get() = editing && merger.hasManual
    val recoverable get() = hasManualDraft && !ready && text.isNotBlank() && text != original

    fun partial(value: String) {
        if (editing || ready) return
        original = value
        merger.baseline(value)
    }

    fun beginEditing() {
        if (editing) return
        editing = true
        ready = false
        text = original
        merger.baseline(original)
        selectionStart = text.length
        selectionEnd = text.length
        showingOriginal = false
        conflict = null
    }

    fun updateRecognizer(incoming: String, start: Int = selectionStart, end: Int = selectionEnd) {
        if (!editing || ready || incoming.isEmpty()) return
        val before = text
        val result = merger.update(incoming, before)
        text = result.text
        original = incoming
        conflict = result.conflict
        if (!showingOriginal) {
            val offset = text.indexOf(before)
            // Keep the caret relative to unchanged text across prefix rewrites.
            fun map(position: Int): Int {
                val p = position.coerceIn(0, before.length)
                if (offset >= 0) return p + offset
                val suffix = before.commonSuffixWith(text).length
                if (p >= before.length - suffix && suffix > 0) return p + text.length - before.length
                return p.coerceAtMost(text.length)
            }
            setSnappedSelection(text, map(start), map(end))
        } else {
            setSnappedSelection(original, start, end)
        }
    }

    fun review(incoming: String) {
        if (!editing) {
            original = incoming
            merger.baseline(incoming)
            editing = true
            text = incoming
            ready = false
            selectionStart = text.length
            selectionEnd = text.length
            showingOriginal = false
            conflict = null
        } else {
            updateRecognizer(incoming)
        }
        ready = true
    }

    fun finishManualReview() {
        if (!recoverable) return
        showingOriginal = false
        incomplete = true
        ready = true
        setSnappedSelection(text, selectionStart, selectionEnd)
    }

    fun swap() {
        if (!editing || !compareVisible) return
        showingOriginal = !showingOriginal
        val shown = displayText
        selectionStart = shown.length
        selectionEnd = shown.length
    }

    fun syncWidget(value: String, start: Int, end: Int) {
        if (!editing) return
        val shown = displayText
        if (value != shown) {
            text = value
            showingOriginal = false
            merger.markManual(shown, text)
            if (text == original || text == conflict) {
                conflict = null
                merger.resolve()
            }
            setSnappedSelection(text, start, end)
        } else {
            setSnappedSelection(shown, start, end)
        }
    }

    fun type(value: String, start: Int = selectionStart, end: Int = selectionEnd) {
        if (!editing) return
        val base = if (showingOriginal) original else text
        val s = start.coerceIn(0, base.length)
        val e = end.coerceIn(0, base.length)
        val from = minOf(s, e)
        val to = maxOf(s, e)
        val replaceFrom: Int
        val replaceTo: Int
        if (from == to) {
            replaceFrom = ceilBoundary(base, from)
            replaceTo = replaceFrom
        } else {
            replaceFrom = floorBoundary(base, from)
            replaceTo = ceilBoundary(base, to)
        }
        text = base.replaceRange(replaceFrom, replaceTo, value)
        showingOriginal = false
        merger.markManual(base, text)
        if (text == original || text == conflict) {
            conflict = null
            merger.resolve()
        }
        val collapsed = (replaceFrom + value.length).coerceIn(0, text.length)
        val snapped = ceilBoundary(text, collapsed)
        selectionStart = snapped
        selectionEnd = snapped
    }

    fun delete(start: Int = selectionStart, end: Int = selectionEnd) {
        if (!editing) return
        val base = if (showingOriginal) original else text
        val s = start.coerceIn(0, base.length)
        val e = end.coerceIn(0, base.length)
        val from = minOf(s, e)
        val to = maxOf(s, e)
        val cutFrom: Int
        val cutTo: Int
        if (from != to) {
            cutFrom = floorBoundary(base, from)
            cutTo = ceilBoundary(base, to)
        } else {
            if (to <= 0) return
            cutTo = ceilBoundary(base, to)
            cutFrom = floorBoundary(base, cutTo - 1)
        }
        if (cutFrom >= cutTo) return
        text = base.removeRange(cutFrom, cutTo)
        showingOriginal = false
        merger.markManual(base, text)
        if (text == original || text == conflict) {
            conflict = null
            merger.resolve()
        }
        selectionStart = cutFrom
        selectionEnd = cutFrom
    }

    fun clear() {
        merger.reset()
        incomplete = false
        original = ""
        text = ""
        editing = false
        ready = false
        conflict = null
        selectionStart = 0
        selectionEnd = 0
        showingOriginal = false
    }

    private fun setSnappedSelection(value: String, start: Int, end: Int) {
        val a = start.coerceIn(0, value.length)
        val b = end.coerceIn(0, value.length)
        if (a == b) {
            val p = ceilBoundary(value, a)
            selectionStart = p
            selectionEnd = p
        } else {
            val s = floorBoundary(value, minOf(a, b))
            val e = ceilBoundary(value, maxOf(a, b))
            selectionStart = if (a < b) s else e
            selectionEnd = if (a < b) e else s
        }
    }
}

// Some Unicode versions break a Devanagari conjunct just after virama or virama + ZWJ.
private fun draftBreak(text: String, at: Int): Boolean {
    if (at <= 0 || at >= text.length || text[at] !in '\u0915'..'\u0939' && text[at] !in '\u0958'..'\u095f') return true
    val previous = if (text[at - 1] == '\u200d') at - 2 else at - 1
    return previous < 0 || text[previous] != '\u094d'
}

private fun boundaries(text: String): IntArray {
    val out = ArrayList<Int>()
    out.add(0)
    val matcher = graphemes.matcher(text)
    while (matcher.find()) if (draftBreak(text, matcher.end())) out.add(matcher.end())
    return out.toIntArray()
}

internal fun floorBoundary(text: String, position: Int): Int {
    val pos = position.coerceIn(0, text.length)
    var result = 0
    for (b in boundaries(text)) if (b <= pos) result = b else break
    return result
}

internal fun ceilBoundary(text: String, position: Int): Int {
    val pos = position.coerceIn(0, text.length)
    for (b in boundaries(text)) if (b >= pos) return b
    return text.length
}

internal fun sameDraftEditor(restarting: Boolean, inField: Boolean, captureActive: Boolean, reviewing: Boolean,
                             typeChanged: Boolean, samePackage: Boolean, sameFieldId: Boolean, secure: Boolean,
                             selectionMatches: Boolean, sameHint: Boolean, sameLabel: Boolean,
                             sameCapsMode: Boolean): Boolean =
    restarting && inField && !typeChanged && samePackage && sameFieldId && sameHint && sameLabel && sameCapsMode &&
        !secure && (captureActive || reviewing) && selectionMatches

internal fun retainDraft(reviewing: Boolean, secure: Boolean, sameField: Boolean,
                         finalReviewPresent: Boolean, editing: Boolean, ready: Boolean): Boolean =
    reviewing && !secure && sameField && (finalReviewPresent || editing || ready)

internal fun retainDraftOnLeave(fieldGone: Boolean, secure: Boolean, reviewing: Boolean, sameField: Boolean,
                                finalReviewPresent: Boolean, editing: Boolean, ready: Boolean): Boolean =
    !fieldGone && retainDraft(reviewing, secure, sameField, finalReviewPresent, editing, ready)

internal fun reviewDestinationOpen(reviewing: Boolean, takes: Boolean, viewPresent: Boolean,
                                   inputShown: Boolean, secure: Boolean): Boolean =
    reviewing && takes && viewPresent && inputShown && !secure

internal data class VoiceReview(
    val field: Int,
    val job: Long,
    val heard: String,
    val options: SpeechOptions,
    val elapsed: Long,
    val text: String = "",
)

internal enum class FinalDisposition { IGNORED, DISCARDED, APPLIED, RETAINED }

/** Object identity is the current attachment capability. Rotate on every hide/rebuild. */
internal class DraftOwner(val field: Int, val job: Long)

internal data class DraftDestination(val field: Int, val connected: Boolean, val secure: Boolean,
                                     val viewPresent: Boolean, val shown: Boolean) {
    fun accepts(owner: DraftOwner) = field == owner.field && connected && !secure && viewPresent && shown
}

private data class InsertSnapshot(
    val finalReview: VoiceReview?,
    val draftContext: VoiceReview?,
    val owner: DraftOwner,
    val epoch: Long,
)

internal class VoiceReviewController {
    var reviewing = false
        private set
    var finalReview: VoiceReview? = null
        private set
    var draftContext: VoiceReview? = null
        private set
    private var reconciledJob = 0L
    private var captureJob = 0L
    private var captureField = 0
    private var terminalJob = 0L
    private var epoch = 0L
    private var activeOwner: DraftOwner? = null

    fun begin(field: Int, job: Long, options: SpeechOptions, review: Boolean) {
        require(job != 0L)
        epoch++
        captureJob = job
        captureField = field
        reviewing = review
        finalReview = null
        draftContext = if (review) VoiceReview(field, job, "", options, 0) else null
        activeOwner = if (review) DraftOwner(field, job) else null
        reconciledJob = 0L
        terminalJob = 0L
    }

    fun edit(field: Int, options: SpeechOptions): Boolean {
        if (captureJob == 0L || captureField != field || terminalJob != 0L) return false
        epoch++
        reviewing = true
        if (draftContext == null) {
            draftContext = VoiceReview(field, captureJob, "", options.copy(learnFixes = false), 0)
        }
        activeOwner = DraftOwner(field, captureJob)
        return true
    }

    fun discard() {
        epoch++
        reviewing = false
        finalReview = null
        draftContext = null
        activeOwner = null
        reconciledJob = 0L
        captureJob = 0L
        terminalJob = 0L
    }

    fun endTicket(job: Long) {
        if (captureJob == job) captureJob = 0L
    }

    fun ownsCapture(field: Int) = captureJob != 0L && terminalJob == 0L && captureField == field

    val hasFinal get() = finalReview != null
    val contextField get() = draftContext?.field
    val contextJob get() = draftContext?.job
    fun currentOwner(): DraftOwner? = activeOwner?.takeIf { draftContext != null }

    fun detach() {
        activeOwner = draftContext?.let { DraftOwner(it.field, it.job) }
    }

    fun keepForView(secure: Boolean, field: Int, editing: Boolean, ready: Boolean): Boolean {
        if (!secure && ownsCapture(field)) return true
        val context = draftContext ?: return false
        return retainDraft(reviewing, secure, context.field == field, finalReview != null, editing, ready)
    }

    fun keepOnLeave(fieldGone: Boolean, secure: Boolean, field: Int, editing: Boolean, ready: Boolean): Boolean {
        if (!fieldGone && !secure && ownsCapture(field)) return true
        val context = draftContext
        val sameField = context != null && context.field == field
        return retainDraftOnLeave(fieldGone, secure, reviewing, sameField, finalReview != null, editing, ready)
    }

    fun blockVoiceStart(editing: Boolean, ready: Boolean): Boolean =
        reviewing || finalReview != null || editing || ready

    fun onFinal(callbackField: Int, callbackJob: Long, heard: String, options: SpeechOptions, elapsed: Long,
                text: String, takes: Boolean, secure: Boolean, viewPresent: Boolean, shown: Boolean): FinalDisposition {
        if (!reviewing) return FinalDisposition.IGNORED
        val context = draftContext ?: return FinalDisposition.IGNORED
        if (context.job == 0L || callbackJob != context.job || callbackField != context.field)
            return FinalDisposition.IGNORED
        if (terminalJob == callbackJob) return FinalDisposition.IGNORED
        terminalJob = callbackJob
        if (secure || !takes || text.isBlank()) return FinalDisposition.DISCARDED
        val review = VoiceReview(callbackField, callbackJob, heard, options, elapsed, text)
        finalReview = review
        draftContext = review
        reconciledJob = 0L
        return if (reviewDestinationOpen(true, takes, viewPresent, shown, secure)) FinalDisposition.APPLIED
        else FinalDisposition.RETAINED
    }

    fun reconcileRequired(shown: Boolean): VoiceReview? {
        val final = finalReview ?: return null
        if (!reviewing || !shown || final.text.isEmpty() || final.job == 0L) return null
        if (reconciledJob == final.job) return null
        return final
    }

    fun markReconciled(job: Long) {
        reconciledJob = job
    }

    // Pending recognition is consumed once. Key routing must be restored on every showing.
    fun show(model: VoiceDraftModel, field: Int, connected: Boolean, secure: Boolean, shown: Boolean,
             engine: KeyboardEngine, input: DraftInput, render: () -> Unit): Boolean {
        if (!shown || !reviewing || draftContext?.field != field || secure || !connected) return false
        reconcileRequired(shown)?.let {
            model.review(it.text)
            markReconciled(it.job)
        }
        if (model.editing) {
            engine.editDraft(input)
            render()
        }
        return true
    }

    fun onIncomplete(field: Int, job: Long, options: SpeechOptions, takes: Boolean,
                     model: VoiceDraftModel): FinalDisposition {
        val context = draftContext ?: return FinalDisposition.IGNORED
        if (!reviewing || context.field != field || job == 0L || context.job != job || terminalJob != 0L)
            return FinalDisposition.IGNORED
        terminalJob = job
        if (!takes || !model.recoverable) return FinalDisposition.DISCARDED
        draftContext = context.copy(heard = "", options = options.copy(learnFixes = false))
        model.finishManualReview()
        return FinalDisposition.APPLIED
    }

    private fun insertCandidate(ready: Boolean, destination: DraftDestination, owner: DraftOwner): VoiceReview? {
        if (!reviewing || !ready || !destination.accepts(owner)) return null
        val context = draftContext ?: return null
        if (owner !== activeOwner || terminalJob != owner.job) return null
        return (finalReview ?: context).takeIf { it.field == owner.field && it.job == owner.job }
    }

    fun learnAllowed(candidate: VoiceReview): Boolean {
        val final = finalReview ?: return false
        return final.field == candidate.field && final.job == candidate.job &&
            final.heard.isNotBlank() && candidate.heard.isNotBlank() && candidate.options.learnFixes && !candidate.options.translate
    }

    /** Drop metadata during the editor call. No reentrant action can claim the same review. */
    fun insert(owner: DraftOwner, model: VoiceDraftModel, destination: () -> DraftDestination,
               sync: () -> Unit, discard: () -> Unit, commit: (String, VoiceReview, Boolean) -> Boolean) {
        if (owner !== currentOwner() || !destination().accepts(owner)) return
        sync()
        val candidate = insertCandidate(model.ready, destination(), owner) ?: return
        val text = model.displayText
        if (text.isBlank()) return
        val learn = learnAllowed(candidate)
        val snapshot = InsertSnapshot(finalReview, draftContext, owner, epoch)
        finalReview = null
        draftContext = null
        var accepted = false
        try {
            accepted = commit(text, candidate, learn)
        } finally {
            if (epoch == snapshot.epoch && reviewing) {
                if (accepted || activeOwner !== snapshot.owner || !destination().accepts(owner)) discard()
                else {
                    finalReview = snapshot.finalReview
                    draftContext = snapshot.draftContext
                }
            }
        }
    }
}
