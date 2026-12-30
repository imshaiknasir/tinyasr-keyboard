package ly.anoma.hex.keyboard

import java.io.File
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.speech.SpeechOptions
import ly.anoma.hex.speech.Style
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceDraftMergeTest {
    @Test fun editedBoundariesSurvivePartialsAgreementAndReview() {
        fun verify(old: String, edit: String, fresh: String, expected: String, ambiguous: Boolean,
                   agree: Boolean = false) {
            val model = VoiceDraftModel()
            model.partial(old)
            model.beginEditing()
            model.syncWidget(edit, edit.length, edit.length)
            if (agree) {
                model.updateRecognizer(edit)
                assertEquals(edit, model.displayText)
                assertNull(model.conflict)
            }
            repeat(2) { model.updateRecognizer(fresh) }
            model.review(fresh)
            assertEquals(old, expected, model.displayText)
            assertEquals(fresh, model.original)
            assertEquals(if (ambiguous) fresh else null, model.conflict)
            assertEquals(expected != fresh, model.compareVisible)
            if (model.compareVisible) {
                model.swap()
                assertEquals(fresh, model.displayText)
                model.swap()
                assertEquals(expected, model.displayText)
            }
        }
        for (symbol in listOf("👩‍💻", "👍🏾", "🇮🇳", "🚀", "।")) {
            val full = "call Ram $symbol"
            for (agree in listOf(false, true))
                verify(full, "call Ram", "$full now", "call Ram", true, agree)
            verify("call Ram", full, "$full now", "$full now", false)
            verify("call Ram", full, "call Ram ? now", full, true)
            verify(full, "call Pam $symbol", "$full now", "call Pam $symbol now", false)
        }
        verify("call Ram,", "call Pam,", "call Ram, now", "call Pam, now", false)
        verify("call Ram.", "call Ram?", "call Ram. now", "call Ram?", true)
        verify("call Ram", "call Ram?", "call Ram, now", "call Ram?", true)
        verify("call Ram ", "call Ram", "call Ram now", "call Ram", true, true)
        for (separator in listOf("\n", "\n\n", "\t", "  ")) {
            for (agree in listOf(false, true))
                verify("call Ram", "call Ram$separator", "call Ram now", "call Ram${separator}now", false, agree)
        }
        verify("call Ram now", "call Ram", "call Ram now now", "call Ram", true)
        verify("call Ram now", "call Ram", "call Ram now", "call Ram", true, true)
        verify("call Ram", "call Ram today", "call Ram today today", "call Ram today today", false)
        verify("नमस्ते", "नमस्ते", "नमस्ते दुनिया", "नमस्ते दुनिया", false)
    }

    @Test fun onlyOwnedModifiedNonblankDraftCanRecover() {
        val options = SpeechOptions(Style.Verbatim, DictationLanguage.English, false, false, learnFixes = true)
        for (edit in listOf("call Anna", "  ", "call Ana")) {
            val model = VoiceDraftModel()
            val controller = VoiceReviewController()
            controller.begin(1, 19, options, true)
            assertTrue(controller.keepOnLeave(false, false, 1, false, false))
            assertFalse(controller.keepOnLeave(true, false, 1, false, false))
            assertFalse(controller.keepForView(true, 1, false, false))
            model.partial("call Anna")
            model.beginEditing()
            model.syncWidget(edit, 1, 1)
            assertEquals(FinalDisposition.IGNORED, controller.onIncomplete(1, 18, options, true, model))
            assertEquals(FinalDisposition.IGNORED, controller.onIncomplete(2, 19, options, true, model))
            val outcome = controller.onIncomplete(1, 19, options, true, model)
            assertEquals(if (edit == "call Ana") FinalDisposition.APPLIED else FinalDisposition.DISCARDED, outcome)
            assertEquals(edit == "call Ana", model.ready)
            assertEquals(FinalDisposition.IGNORED, controller.onIncomplete(1, 19, options, true, model))
            controller.discard()
            assertEquals(FinalDisposition.IGNORED, controller.onIncomplete(1, 19, options, true, model))
        }
    }

    @Test fun rejectedCommitCannotRestoreAcrossDetachDisconnectOrSecureTransition() {
        val options = SpeechOptions(Style.Verbatim, DictationLanguage.English, false, false)
        val safe = DraftDestination(7, true, false, true, true)
        for (changed in listOf(safe.copy(secure = true), safe.copy(connected = false), safe.copy(field = 8), safe)) {
            val controller = VoiceReviewController()
            val model = VoiceDraftModel().apply { review("Riya") }
            controller.begin(7, 20, options, true)
            controller.onFinal(7, 20, "Riya", options, 1, "Riya", true, false, true, true)
            var current = safe
            var commits = 0
            controller.insert(controller.currentOwner()!!, model, { current },
                { model.syncWidget("Priya", 2, 2) }, controller::discard) { text, _, _ ->
                commits++
                assertEquals("Priya", text)
                current = changed
                if (changed == safe) controller.detach()
                false
            }
            assertEquals(1, commits)
            assertFalse(controller.reviewing)
            assertNull(controller.draftContext)
            assertNull(controller.finalReview)
        }
    }

    @Test fun agreedDeletionIsNotRestoredByALaterExtension() {
        val model = VoiceDraftModel()
        model.partial("call Ram now")
        model.beginEditing()
        model.delete(8, 12)
        model.updateRecognizer("call Ram")
        model.review("call Ram now")
        assertEquals("call Ram", model.displayText)
        assertEquals("call Ram now", model.conflict)
    }

    @Test fun competingTailsAndDeletedWordsRemainExplicitThroughFinal() {
        for ((before, edit, incoming) in listOf(
            Triple("call Riya", "call Priya today", "call Riya tomorrow"),
            Triple("call Riya", "call Priya today please", "call Riya today"),
            Triple("call Ram now", "call Ram", "call Ram now now"),
            Triple("call Ram now", "call now", "call Ram now Ram"),
            Triple("call Ram Ram", "call Ram", "call Ram Ram Ram"),
            Triple("क", "X", "कि"),
            Triple("गो कि", "गो X", "गो कि कल")
        )) {
            val model = VoiceDraftModel()
            model.partial(before)
            model.beginEditing()
            model.syncWidget(edit, 0, edit.length)
            repeat(2) { model.updateRecognizer(incoming) }
            model.review(incoming)
            assertEquals(edit, model.displayText)
            assertEquals(incoming, model.conflict)
            model.swap()
            assertEquals(incoming, model.displayText)
            model.swap()
            assertEquals(edit, model.displayText)
        }
    }

    @Test fun prefixRewriteAndReversedSelectionFollowUnchangedWord() {
        val model = VoiceDraftModel()
        model.partial("call Ram")
        model.beginEditing()
        model.syncWidget("call Ram", 5, 5)
        model.updateRecognizer("please call Ram")
        assertEquals(12, model.selectionStart)
        model.syncWidget(model.text, 15, 12)
        model.review("please call Ram today")
        assertEquals(15, model.selectionStart)
        assertEquals(12, model.selectionEnd)
        model.type("राज")
        assertEquals("please call राज today", model.displayText)
    }

    @Test fun widgetAndDirectInteriorMutationUseWholeClusters() {
        for (cluster in listOf("कि", "क्‍षि", "क्ष", "😀", "e\u0301", "👩‍💻")) {
            val text = "a $cluster b"
            for (offset in 3 until 2 + cluster.length) {
                fun ready() = VoiceDraftModel().apply { review(text) }
                val direct = ready().apply { delete(offset, offset) }
                val synced = ready().apply { syncWidget(text, offset, offset); delete() }
                assertEquals("a  b", synced.text)
                assertEquals(direct.text, synced.text)
                assertEquals("a  b", ready().apply { delete(2, offset) }.text)
                assertEquals("a " + cluster + "x b", ready().apply { type("x", offset, offset) }.text)
                assertEquals(cluster, previewTail("prefix$cluster", 1))
            }
        }
    }

    @Test fun widgetChangeWhileOnOriginalReplacesOnlyEditedVersion() {
        val m = VoiceDraftModel().apply { review("Riya") }
        m.syncWidget("Priya", 1, 1)
        assertTrue(m.compareVisible)
        m.swap()
        m.syncWidget("Ria", 2, 2)
        m.swap()
        assertEquals("Riya", m.displayText)
        m.swap()
        assertEquals("Ria", m.displayText)
        assertEquals("Riya", m.original)
        val widget = File("src/main/java/ly/anoma/hex/keyboard/VoiceDraft.kt").readText()
        assertTrue(widget.substringAfter("field.doAfterTextChanged").substringBefore("fun syncDraft")
            .contains("refreshActions()"))
    }

    @Test fun divergentNamesDoNotSpliceIntoANewName() {
        val result = mergeTranscriptResult("call Riya", "call Priya", "call Rina")
        assertEquals("call Priya", result.text)
        assertEquals("call Rina", result.conflict)
        assertEquals("call Priya", mergeTranscript("call Riya", "call Priya", "call Rina"))
        assertFalse(mergeTranscript("call Riya", "call Priya", "call Rina").contains("Prina"))
    }

    @Test fun duplicatedTailIsNotAppendedTwiceAndRepeatedWordsStillWork() {
        val same = mergeTranscriptResult("call Ram", "call Ram today", "call Ram today")
        assertEquals("call Ram today", same.text)
        assertNull(same.conflict)
        assertEquals("call Ram today", mergeTranscript("call Ram", "call Ram today", "call Ram today"))
        assertEquals("call Ram Ram", mergeTranscript("call Ram", "call Ram", "call Ram Ram"))
        assertEquals("call Ram today today",
            mergeTranscript("call Ram", "call Ram today", "call Ram today today"))
        assertEquals("call Ram today today",
            mergeTranscript("call Ram today", "call Ram today today", "call Ram today today"))
    }

    @Test fun combiningMarksKeepTheirSyllablesAndSurfaceTheIncomingRecognition() {
        val first = mergeTranscriptResult("Call कि", "Call Ravi", "call कि now")
        assertEquals("Call Ravi", first.text)
        assertEquals("call कि now", first.conflict)
        assertFalse(first.text.contains("Raviि"))
        val second = mergeTranscriptResult("go कि", "go X", "Go कि now")
        assertEquals("go X", second.text)
        assertEquals("Go कि now", second.conflict)
        assertFalse(second.text.contains("Xि"))
        val third = mergeTranscriptResult("क", "X", "कि")
        assertEquals("X", third.text)
        assertEquals("कि", third.conflict)
        assertFalse(third.text.contains("Xि"))
    }

    @Test fun cleanDevanagariTailAppendKeepsMarksWithTheirSyllables() {
        val tail = mergeTranscriptResult("नमस्ते", "नमस्ते", "नमस्ते दुनिया")
        assertEquals("नमस्ते दुनिया", tail.text)
        assertNull(tail.conflict)
        assertEquals("नमस्ते दुनिया", mergeTranscript("नमस्ते", "नमस्ते", "नमस्ते दुनिया"))
        val prefixed = mergeTranscriptResult("नमस्ते Riya", "नमस्ते Riya", "नमस्ते Riya दुनिया")
        assertEquals("नमस्ते Riya दुनिया", prefixed.text)
        assertNull(prefixed.conflict)
        val running = VoiceDraftModel()
        running.partial("नमस्ते")
        running.beginEditing()
        running.updateRecognizer("नमस्ते दुनिया")
        assertEquals("नमस्ते दुनिया", running.displayText)
        assertNull(running.conflict)
        val migrated = mergeTranscriptResult("नमस्ते Riya", "नमस्ते Priya", "नमस्ते Riya दुनिया")
        assertEquals("नमस्ते Priya", migrated.text)
        assertEquals("नमस्ते Riya दुनिया", migrated.conflict)
        assertFalse(migrated.text.contains("Priyaदुनिया"))
    }

    @Test fun statelessHelperDoesNotReplaceACorrectionAfterAgreement() {
        val afterAgreement = mergeTranscriptResult("Priya", "Priya", "Priti")
        assertEquals("Priya", afterAgreement.text)
        assertEquals("Priti", afterAgreement.conflict)
        assertEquals("Priya", mergeTranscript("Priya", "Priya", "Priti"))
        assertEquals("go home", mergeTranscript("go now", "go now", "go home"))
        val draft = VoiceDraftModel()
        draft.partial("Riya")
        draft.beginEditing()
        draft.type("Priya", 0, 4)
        draft.updateRecognizer("Priya")
        draft.updateRecognizer("Priti")
        assertEquals("Priya", draft.displayText)
        assertEquals("Priti", draft.conflict)
        val state = File("src/main/java/ly/anoma/hex/keyboard/VoiceDraftState.kt").readText()
        val core = state.substringAfter("internal class VoiceDraftModel")
        assertTrue(core.contains("merger.update(incoming, before)"))
        assertFalse(core.contains("mergeTranscript("))
    }

    @Test fun transientHideAndReconstructionKeepCompletedReviewForSameSafeEditor() {
        val draft = VoiceDraftModel()
        draft.partial("call Anna")
        draft.beginEditing()
        draft.type("Ana", 5, 9)
        draft.review("call Anna today")
        assertTrue(draft.ready)
        assertEquals("call Ana today", draft.displayText)
        val sameField = true
        assertTrue(retainDraftOnLeave(fieldGone = false, secure = false, reviewing = true,
            sameField = sameField, finalReviewPresent = true, editing = draft.editing, ready = draft.ready))
        assertTrue(retainDraft(reviewing = true, secure = false, sameField = sameField,
            finalReviewPresent = true, editing = draft.editing, ready = draft.ready))
        assertEquals("call Ana today", draft.displayText)
        assertTrue(draft.ready)
        assertTrue(draft.hasManualDraft)
        // Actual field leave, secure-field entry, and a different destination discard.
        assertFalse(retainDraftOnLeave(fieldGone = true, secure = false, reviewing = true, sameField = sameField,
            finalReviewPresent = true, editing = draft.editing, ready = draft.ready))
        assertFalse(retainDraftOnLeave(fieldGone = false, secure = true, reviewing = true, sameField = sameField,
            finalReviewPresent = true, editing = draft.editing, ready = draft.ready))
        assertFalse(retainDraftOnLeave(fieldGone = false, secure = false, reviewing = true, sameField = false,
            finalReviewPresent = true, editing = draft.editing, ready = draft.ready))
        assertFalse(retainDraft(reviewing = true, secure = false, sameField = false,
            finalReviewPresent = true, editing = draft.editing, ready = draft.ready))
        // Back and explicit Discard clear the model and leave nothing to retain.
        draft.clear()
        assertFalse(draft.editing || draft.ready || draft.hasManualDraft)
        assertFalse(retainDraftOnLeave(fieldGone = false, secure = false, reviewing = true, sameField = sameField,
            finalReviewPresent = false, editing = draft.editing, ready = draft.ready))
        val manual = VoiceDraftModel()
        manual.partial("call Riya")
        manual.beginEditing()
        manual.type("Priya", 5, 9)
        assertNull(manual.conflict)
        assertTrue(manual.hasManualDraft)
        assertTrue(retainDraftOnLeave(fieldGone = false, secure = false, reviewing = true, sameField = true,
            finalReviewPresent = false, editing = manual.editing, ready = manual.ready))
        val ime = File("src/main/java/ly/anoma/hex/keyboard/HexKeyboard.kt").readText()
        assertTrue(ime.contains("reviews.keepOnLeave(fieldGone, engine.secure, field.current, voiceModel.editing, voiceModel.ready)"))
        assertTrue(ime.contains("reviews.keepForView(engine.secure, field.current, voiceModel.editing, voiceModel.ready)"))
        assertTrue(ime.contains("keyCode == KeyEvent.KEYCODE_BACK -> discardDraft()"))
        assertTrue(ime.contains("internal fun discardDraft()"))
    }

    @Test fun manualOwnershipSurvivesAgreementAndLaterRevision() {
        val draft = VoiceDraftModel()
        draft.partial("Riya")
        draft.beginEditing()
        draft.type("Priya", 0, 4)
        assertEquals("Priya", draft.displayText)
        draft.updateRecognizer("Priya")
        assertEquals("Priya", draft.displayText)
        assertNull(draft.conflict)
        assertTrue(draft.hasManualDraft)
        draft.updateRecognizer("Priti")
        assertEquals("Priya", draft.displayText)
        assertEquals("Priti", draft.conflict)
        assertTrue(draft.hasManualDraft)
        draft.updateRecognizer("Priti")
        assertEquals("Priya", draft.displayText)
        assertEquals("Priti", draft.conflict)
    }

    @Test fun deletionAndInsertionStayOwnedAcrossLaterRevisions() {
        val deleted = VoiceDraftModel()
        deleted.partial("call Anna now")
        deleted.beginEditing()
        deleted.delete(5, 10)
        assertEquals("call now", deleted.displayText)
        deleted.updateRecognizer("call Anna now")
        assertEquals("call now", deleted.displayText)
        assertNull(deleted.conflict)
        deleted.updateRecognizer("call Anna now please")
        assertEquals("call now please", deleted.displayText)
        assertNull(deleted.conflict)

        val inserted = VoiceDraftModel()
        inserted.partial("call Anna")
        inserted.beginEditing()
        inserted.type("big ", 5, 5)
        assertEquals("call big Anna", inserted.displayText)
        inserted.updateRecognizer("call Anna now")
        assertEquals("call big Anna now", inserted.displayText)
        assertNull(inserted.conflict)
    }

    @Test fun failedOrEmptyRecognitionDoesNotWipeAManualDraftUntilExplicitDiscard() {
        val draft = VoiceDraftModel()
        draft.partial("call Riya")
        draft.beginEditing()
        draft.type("Priya", 5, 9)
        assertEquals("call Priya", draft.displayText)
        draft.updateRecognizer("")
        assertTrue(draft.hasManualDraft)
        assertEquals("call Priya", draft.displayText)
        assertTrue(draft.recoverable)
        draft.finishManualReview()
        assertTrue(draft.ready)
        assertEquals("call Priya", draft.displayText)
        draft.clear()
        assertFalse(draft.editing)
        assertFalse(draft.ready)
        assertFalse(draft.hasManualDraft)
        assertEquals("", draft.displayText)

        val unedited = VoiceDraftModel()
        unedited.partial("hello")
        unedited.beginEditing()
        assertFalse(unedited.hasManualDraft)
        assertFalse(unedited.recoverable)
        unedited.clear()
    }

    @Test fun destinationAndSecureFieldRulesStayIsolated() {
        val fields = DictationField()
        fields.started("example")
        val first = fields.current
        fields.started("example")
        val second = fields.current
        assertFalse(first == second)
        assertFalse(fields.takes(first, connected = true, secure = false))
        assertTrue(fields.takes(second, connected = true, secure = false))
        assertFalse(fields.takes(second, connected = false, secure = false))
        assertFalse(fields.takes(second, connected = true, secure = true))
        fields.finished()
        assertFalse(fields.takes(second, connected = true, secure = false))
        assertFalse(reviewDestinationOpen(true, takes = false, viewPresent = true, inputShown = true, secure = false))
        assertFalse(reviewDestinationOpen(true, takes = true, viewPresent = true, inputShown = true, secure = true))
        assertFalse(reviewDestinationOpen(true, takes = true, viewPresent = false, inputShown = true, secure = false))
        assertFalse(reviewDestinationOpen(true, takes = true, viewPresent = true, inputShown = false, secure = false))
        assertTrue(reviewDestinationOpen(true, takes = true, viewPresent = true, inputShown = true, secure = false))
    }

    @Test fun latePartialCannotRewriteAReadyReview() {
        val draft = VoiceDraftModel()
        draft.partial("call Anna")
        draft.beginEditing()
        draft.type("Ana", 5, 9)
        draft.review("call Anna today")
        assertTrue(draft.ready)
        assertEquals("call Ana today", draft.displayText)
        draft.partial("call Anna later")
        draft.updateRecognizer("call Anna later")
        assertEquals("call Ana today", draft.displayText)
        assertEquals("call Anna today", draft.original)
        assertEquals("call Ana today", draft.text)
        assertTrue(draft.ready)
    }

    @Test fun rejectedInsertionRestoresOnlyTheSurvivingReview() {
        val options = SpeechOptions(Style.Verbatim, DictationLanguage.English, false, false)
        val controller = VoiceReviewController()
        val model = VoiceDraftModel().apply { review("call Ana") }
        val destination = { DraftDestination(7, true, false, true, true) }
        controller.begin(7, 11, options, true)
        controller.onFinal(7, 11, "call Ana", options, 1, "call Ana", true, false, true, true)
        val owner = controller.currentOwner()!!
        var attempts = 0
        fun attempt(change: Boolean) {
            controller.insert(owner, model, destination, {}, controller::discard) { _, _, _ ->
                attempts++
                assertNull(controller.finalReview)
                assertNull(controller.draftContext)
                if (change) controller.begin(8, 12, options, true)
                false
            }
        }
        attempt(false)
        assertEquals(11L, controller.finalReview?.job)
        attempt(true)
        assertEquals(12L, controller.contextJob)
        assertNull(controller.finalReview)
        attempt(false)
        assertEquals(2, attempts)
    }

    @Test fun ordinaryPartialEditFinalReviewAndExplicitInsertFlow() {
        val draft = VoiceDraftModel()
        draft.partial("call Anna")
        draft.beginEditing()
        draft.type("Ana", 5, 9)
        draft.review("call Anna today")
        assertTrue(draft.ready)
        assertTrue(draft.editing)
        assertTrue(draft.hasManualDraft)
        assertEquals("call Ana today", draft.displayText)
        assertEquals("call Anna today", draft.original)
        assertTrue(draft.compareVisible)
        assertEquals("Original", draft.compareLabel)
        draft.swap()
        assertEquals("call Anna today", draft.displayText)
        assertEquals("Edited", draft.compareLabel)
        draft.swap()
        assertEquals("call Ana today", draft.displayText)
        assertEquals("Original", draft.compareLabel)
        val view = File("src/main/java/ly/anoma/hex/keyboard/VoiceDraft.kt").readText()
        assertTrue(view.contains("\"Insert anyway\" else \"Insert\") { insert(ticket) }"))
        assertTrue(view.contains("isSaveEnabled = false"))
    }

    @Test fun sameSafeEditorKeepsCompletedReviewButDifferentOrSecureEditorDropsIt() {
        fun same(restarting: Boolean = true, inField: Boolean = true, captureActive: Boolean = false,
                 reviewing: Boolean = true, typeChanged: Boolean = false, samePackage: Boolean = true,
                 sameFieldId: Boolean = true, secure: Boolean = false, selectionMatches: Boolean = true,
                 sameHint: Boolean = true, sameLabel: Boolean = true, sameCapsMode: Boolean = true) =
            sameDraftEditor(restarting, inField, captureActive, reviewing, typeChanged, samePackage,
                sameFieldId, secure, selectionMatches, sameHint, sameLabel, sameCapsMode)
        assertFalse(same(reviewing = false))
        assertTrue(same())
        assertTrue(same(reviewing = false, captureActive = true))
        assertFalse(same(selectionMatches = false))
        assertFalse(same(samePackage = false))
        assertFalse(same(sameFieldId = false))
        assertFalse(same(secure = true))
        assertFalse(same(typeChanged = true))
        assertFalse(same(sameHint = false))
        assertFalse(same(sameLabel = false))
        assertFalse(same(sameCapsMode = false))
        assertFalse(same(inField = false))
        assertFalse(same(restarting = false))
        val ime = File("src/main/java/ly/anoma/hex/keyboard/HexKeyboard.kt").readText()
        assertTrue(ime.contains("if (!keepDraftForView()) discardDraft()"))
        assertTrue(ime.contains("sameHint = attribute.hintText?.toString().orEmpty() == fieldHint"))
        assertTrue(ime.contains("sameLabel = attribute.label?.toString().orEmpty() == fieldLabel"))
        assertTrue(ime.contains("sameCapsMode = attribute.initialCapsMode == fieldCaps"))
        val view = File("src/main/java/ly/anoma/hex/keyboard/KeyboardView.kt").readText()
        assertTrue(view.contains("VoiceDraft(context, ime.voiceModel"))
        assertTrue(view.contains("if (transcript.editing) {"))
        assertTrue(view.contains("ime.engine.editDraft(transcript)"))
    }

    @Test fun selectionRangeIsPreservedAndSnappedToGraphemeBoundaries() {
        val draft = VoiceDraftModel()
        draft.partial("call Anna now")
        draft.beginEditing()
        draft.updateRecognizer("call Anna now please", 2, 4)
        assertEquals("call Anna now please", draft.displayText)
        assertEquals(2, draft.selectionStart)
        assertEquals(4, draft.selectionEnd)

        val marks = VoiceDraftModel()
        marks.partial("a कि b")
        marks.beginEditing()
        marks.updateRecognizer("a कि b", 2, 3)
        assertEquals(2, marks.selectionStart)
        assertEquals(4, marks.selectionEnd)
        assertEquals(2, floorBoundary("a कि b", 3))
        assertEquals(4, ceilBoundary("a कि b", 3))
    }

    @Test fun livePreviewTailNeverStartsInsideAGrapheme() {
        val plain = "a".repeat(80)
        assertEquals("a".repeat(72), previewTail(plain))
        val combining = "a".repeat(71) + "कि"
        val combined = previewTail(combining)
        assertTrue(combined.length <= 72)
        assertTrue(combined.startsWith("a"))
        assertTrue(combined.endsWith("कि"))
        val surrogates = "ab" + "😀".repeat(36) + "a"
        val emojiTail = previewTail(surrogates)
        assertEquals("😀".repeat(35) + "a", emojiTail)
        assertFalse(Character.isLowSurrogate(emojiTail[0]))
        val longCluster = "x" + ("a" + "\u0301".repeat(4)).repeat(20)
        val clusterTail = previewTail(longCluster)
        assertTrue(clusterTail.length <= 72)
        assertTrue(clusterTail.startsWith("a"))
        assertTrue(clusterTail.length % 5 == 0)
        val draft = File("src/main/java/ly/anoma/hex/keyboard/VoiceDraft.kt").readText()
        val bar = File("src/main/java/ly/anoma/hex/keyboard/VoiceBarView.kt").readText()
        assertTrue(draft.contains("live.text = previewTail(model.original)"))
        assertTrue(bar.contains("transcript.text = previewTail(partial)"))
        assertFalse(draft.contains("takeLast(72)"))
        assertFalse(bar.contains("takeLast(72)"))
    }

    @Test fun compareVisibilityRecalculatesAfterLaterEdits() {
        val draft = VoiceDraftModel()
        draft.partial("call Anna")
        draft.review("call Anna")
        assertTrue(draft.ready)
        assertFalse(draft.compareVisible)
        draft.type("s", 9, 9)
        assertEquals("call Annas", draft.displayText)
        assertTrue(draft.compareVisible)
        assertEquals("Original", draft.compareLabel)
        draft.delete(9, 10)
        assertEquals("call Anna", draft.displayText)
        assertFalse(draft.compareVisible)
        draft.type("!", 9, 9)
        assertTrue(draft.compareVisible)
        draft.swap()
        assertEquals("call Anna", draft.displayText)
        assertEquals("Edited", draft.compareLabel)
        draft.swap()
        assertEquals("call Anna!", draft.displayText)
        assertEquals("Original", draft.compareLabel)
    }

    @Test fun latinEditsStayVerbatimAndAreNotReRomanized() {
        val result = mergeTranscriptResult("call Anna", "call Ana", "call Anna today")
        assertEquals("call Ana today", result.text)
        assertNull(result.conflict)
        assertEquals("call Ana today.", mergeTranscript("call Anna", "call Ana", "Call Anna today."))
        val draft = VoiceDraftModel()
        draft.partial("नमस्ते Riya")
        draft.beginEditing()
        val original = draft.displayText
        draft.type("नमस्ते Priya", 0, original.length)
        draft.updateRecognizer("नमस्ते Priya")
        draft.updateRecognizer("नमस्ते Priti")
        assertEquals("नमस्ते Priya", draft.displayText)
        assertEquals("नमस्ते Priti", draft.conflict)
        assertEquals("नमस्ते Priya", mergeTranscriptResult("नमस्ते Riya", "नमस्ते Priya", "नमस्ते Riya").text)
    }

    @Test fun productionWiringSurfacesConflictsAndKeepsLateGuards() {
        val draft = File("src/main/java/ly/anoma/hex/keyboard/VoiceDraft.kt").readText()
        assertTrue(draft.contains("conflictView"))
        assertTrue(draft.contains("conflictView.text = model.reviewNotice"))
        assertFalse(draft.contains("Recognized: "))
        val notice = draft.substringAfter("private val conflictView").substringBefore("private val preview")
        assertTrue(notice.contains("maxLines = 1"))
        assertTrue(notice.contains("TruncateAt.END"))
        assertTrue(draft.contains("compare.visibility = if (model.compareVisible)"))
        assertTrue(draft.contains("field.setSelection(start, end)"))
        assertTrue(draft.contains("if (ready || (editing && value.isEmpty())) return"))
        val ime = File("src/main/java/ly/anoma/hex/keyboard/HexKeyboard.kt").readText()
        val state = File("src/main/java/ly/anoma/hex/keyboard/VoiceDraftState.kt").readText()
        assertTrue(ime.contains("sameDraftEditor("))
        assertTrue(ime.contains("if (!keepDraftForView()) discardDraft()"))
        assertTrue(ime.contains("incomplete = ::incompleteSpeech"))
        assertTrue(ime.contains("reviews.onIncomplete(spokenIn, job, options, takes, voiceModel)"))
        assertTrue(state.contains("reviewDestinationOpen(true, takes, viewPresent, shown, secure)"))
        assertTrue(ime.contains("reconcileReview(shown = true)"))
        assertTrue(ime.contains("reviews.blockVoiceStart(voiceModel.editing, voiceModel.ready)"))
        assertTrue(ime.contains("engine.editDraft(null)"))
        assertTrue(ime.contains("else if (!engine.secure) keep("))
        assertTrue(ime.contains("if (engine.secure) dropKept()"))
        assertFalse(ime.contains("phase == SpeechPhase.Idle && reviewing && finalReview == null) discardDraft()"))
        val capture = File("src/main/java/ly/anoma/hex/speech/MicCapture.kt").readText()
        assertTrue(capture.contains("if (active === ticket && !ticket.left && !ticket.cancelled &&"))
        assertTrue(capture.contains("phase == SpeechPhase.Listening) preview(partial)"))
        assertTrue(capture.contains("if (active !== ticket || !queue.enqueue(ticket)) return@post"))
        assertTrue(capture.contains("reads.capture(ticket, pcm"))
        assertTrue(capture.contains("record.read(buffer, offset, length, AudioRecord.READ_NON_BLOCKING)"))
        assertFalse(capture.contains("AudioRecord.READ_BLOCKING"))
        assertTrue(capture.contains("while (!ticket.cancelled && !ticket.finish && !ticket.streamFailed)"))
        assertTrue(capture.contains("!consume(used)) return"))
        assertTrue(capture.contains("!silenced\n        }, stop ="))
    }
    @Test fun shiftedEditsDoNotDuplicateOrJoinCompetingTailWords() {
        val frontEdit = mergeTranscriptResult("call Ram", "please call Ram today", "call Ram today")
        assertEquals("please call Ram today", frontEdit.text)
        assertNull(frontEdit.conflict)
        val replacedTail = mergeTranscriptResult("call Ram now", "call Ram today", "call Ram now today")
        assertEquals("call Ram today", replacedTail.text)
        assertNull(replacedTail.conflict)
        val competing = mergeTranscriptResult("call Ram", "call Ram today", "call Ram tomorrow")
        assertEquals("call Ram today", competing.text)
        assertEquals("call Ram tomorrow", competing.conflict)
        assertEquals("please call Ram today", mergeTranscript("call Ram", "please call Ram today", "call Ram today"))
        assertEquals("call Ram today", mergeTranscript("call Ram now", "call Ram today", "call Ram now today"))
        assertEquals("call Ram today", mergeTranscript("call Ram", "call Ram today", "call Ram tomorrow"))
    }

    @Test fun unresolvedConflictStaysVisibleAcrossRecognizerExtensions() {
        val draft = VoiceDraftModel()
        draft.partial("call Riya")
        draft.beginEditing()
        draft.type("call Priya", 0, 9)
        assertEquals("call Priya", draft.displayText)
        draft.updateRecognizer("call Rina")
        assertEquals("call Priya", draft.displayText)
        assertEquals("call Rina", draft.conflict)
        assertFalse(draft.displayText.contains("Prina"))
        draft.updateRecognizer("call Rina tomorrow")
        assertEquals("call Priya", draft.displayText)
        assertEquals("call Rina tomorrow", draft.conflict)
        assertFalse(draft.displayText.contains("Prina"))
        assertTrue(draft.compareVisible)
        draft.type("call Rina tomorrow", 0, draft.text.length)
        assertNull(draft.conflict)
        draft.updateRecognizer("call Rina tomorrow please")
        assertEquals("call Rina tomorrow please", draft.displayText)
        assertNull(draft.conflict)
    }

    @Test fun hiddenFinalIsRetainedAndOnlyPromotedOrReconciledOnReshow() {
        val options = SpeechOptions(Style.Verbatim, DictationLanguage.English, false, false)
        val controller = VoiceReviewController()
        val model = VoiceDraftModel()
        model.partial("call Ram")
        model.beginEditing()
        model.type("call Ram today", 0, 8)
        controller.begin(field = 3, job = 21, options = options, review = true)
        val hidden = controller.onFinal(callbackField = 3, callbackJob = 21, heard = "call Ram today",
            options = options, elapsed = 15, text = "call Ram today", takes = true, secure = false,
            viewPresent = true, shown = false)
        assertEquals(FinalDisposition.RETAINED, hidden)
        assertTrue(controller.hasFinal)
        assertTrue(controller.keepOnLeave(false, false, 3, model.editing, model.ready))
        assertNull(controller.reconcileRequired(shown = false))
        val pending = controller.reconcileRequired(shown = true)
        assertTrue(pending != null)
        assertEquals("call Ram today", pending!!.text)
        model.review(pending.text)
        assertEquals("call Ram today", model.displayText)
        assertTrue(model.ready)
        controller.markReconciled(pending.job)
        assertNull(controller.reconcileRequired(shown = true))
        assertEquals(FinalDisposition.IGNORED, controller.onFinal(callbackField = 3, callbackJob = 21,
            heard = "call Ram today", options = options, elapsed = 16, text = "call Ram today",
            takes = true, secure = false, viewPresent = true, shown = true))
        assertNull(controller.reconcileRequired(shown = true))
        val ime = File("src/main/java/ly/anoma/hex/keyboard/HexKeyboard.kt").readText()
        assertTrue(ime.contains("FinalDisposition.APPLIED -> reconcileReview(shown = true)"))
        assertTrue(ime.contains("FinalDisposition.RETAINED -> Unit"))
        assertTrue(ime.contains("target.showReview(reviews, field.current"))
        assertTrue(ime.contains("reviews.blockVoiceStart(voiceModel.editing, voiceModel.ready)"))
    }

    @Test fun voiceBarAndCrossTicketCallbacksCannotReplaceTheOwningReview() {
        val options = SpeechOptions(Style.Verbatim, DictationLanguage.English, false, false)
        val controller = VoiceReviewController()
        val model = VoiceDraftModel()
        model.partial("call Riya")
        model.beginEditing()
        model.type("call Priya", 0, 9)
        controller.begin(field = 4, job = 31, options = options, review = true)
        assertTrue(controller.blockVoiceStart(editing = true, ready = false))
        val cross = controller.onFinal(callbackField = 4, callbackJob = 32, heard = "call Rina",
            options = options, elapsed = 9, text = "call Rina", takes = true, secure = false,
            viewPresent = false, shown = false)
        assertEquals(FinalDisposition.IGNORED, cross)
        assertNull(controller.finalReview)
        assertEquals(31L, controller.draftContext?.job)
        assertEquals("call Priya", model.displayText)
        assertEquals(FinalDisposition.IGNORED, controller.onFinal(callbackField = 5, callbackJob = 31,
            heard = "other", options = options, elapsed = 9, text = "other", takes = false, secure = false,
            viewPresent = true, shown = true))
        assertTrue(controller.draftContext?.job == 31L)
        val kept = controller.onFinal(callbackField = 4, callbackJob = 31, heard = "call Rina tomorrow",
            options = options, elapsed = 10, text = "call Rina tomorrow", takes = true, secure = false,
            viewPresent = false, shown = false)
        assertEquals(FinalDisposition.RETAINED, kept)
        assertEquals("call Rina tomorrow", controller.finalReview?.text)
        assertEquals("call Priya", model.displayText)
        val ime = File("src/main/java/ly/anoma/hex/keyboard/HexKeyboard.kt").readText()
        assertTrue(ime.contains("if (reviews.reviewing) {"))
        assertTrue(ime.contains("if (reviews.blockVoiceStart"))
        assertTrue(ime.contains("engine.editDraft(null)"))
        assertTrue(File("src/main/java/ly/anoma/hex/keyboard/KeyboardEngine.kt").readText().contains("if (draftInput != null) editDraft(null)"))
    }

    @Test fun widgetOnlyTextAndSelectionSyncIntoTheModelBeforeMerge() {
        val draft = VoiceDraftModel()
        draft.partial("call Anna")
        draft.beginEditing()
        draft.syncWidget("please call Anna today", 5, 9)
        assertEquals("please call Anna today", draft.displayText)
        assertTrue(draft.hasManualDraft)
        assertEquals(5, draft.selectionStart)
        assertEquals(9, draft.selectionEnd)
        draft.updateRecognizer("call Anna today", draft.selectionStart, draft.selectionEnd)
        assertEquals("please call Anna today", draft.displayText)
        assertNull(draft.conflict)
        assertEquals(5, draft.selectionStart)
        assertEquals(9, draft.selectionEnd)
        val marks = VoiceDraftModel()
        marks.partial("a कि b")
        marks.beginEditing()
        marks.syncWidget("a कि b", 3, 3)
        assertEquals(4, marks.selectionStart)
        assertEquals(4, marks.selectionEnd)
        val view = File("src/main/java/ly/anoma/hex/keyboard/VoiceDraft.kt").readText()
        assertTrue(view.contains("fun syncDraft()"))
        assertTrue(view.contains("syncEditor()"))
        assertTrue(view.contains("model.syncWidget(field.text.toString(), start, end)"))
        val keyboard = File("src/main/java/ly/anoma/hex/keyboard/KeyboardView.kt").readText()
        assertTrue(keyboard.contains("fun syncDraft() = transcript.syncDraft()"))
        val ime = File("src/main/java/ly/anoma/hex/keyboard/HexKeyboard.kt").readText()
        assertTrue(ime.contains("view?.syncDraft()\n        if (!keepDraftForView()) discardDraft()"))
        assertTrue(ime.contains("sync = target::syncDraft"))
        assertTrue(ime.contains("view?.syncDraft()\n        val takes = field.takes"))
        assertTrue(ime.contains("view?.syncDraft()\n        if (!reviews.keepOnLeave"))
    }

    @Test fun discardClearsTheHiddenEditableWidgetText() {
        val view = File("src/main/java/ly/anoma/hex/keyboard/VoiceDraft.kt").readText()
        val clear = view.substringAfter("fun clear()").substringBefore("private fun render()")
        assertTrue(clear.contains("model.clear()"))
        assertTrue(clear.contains("field.setText(\"\")"))
        val elseBranch = view.substringAfter("} else {", "").substringBefore("live.text = previewTail(model.original)")
        assertTrue(elseBranch.contains("if (field.text.isNotEmpty()) field.setText(\"\")"))
        assertTrue(File("src/main/java/ly/anoma/hex/keyboard/HexKeyboard.kt").readText()
            .contains("engine.editDraft(null)\n        val wasReviewing = reviews.reviewing"))
    }

    @Test fun interiorGraphemeEditsSnapRangesBeforeMutatingText() {
        val deleteRange = VoiceDraftModel()
        deleteRange.partial("कि")
        deleteRange.beginEditing()
        deleteRange.delete(0, 1)
        assertEquals("", deleteRange.displayText)
        val insertCollapsed = VoiceDraftModel()
        insertCollapsed.partial("कि")
        insertCollapsed.beginEditing()
        insertCollapsed.type("x", 1, 1)
        assertEquals("किx", insertCollapsed.displayText)
        assertEquals(3, insertCollapsed.selectionStart)
        val replaceRange = VoiceDraftModel()
        replaceRange.partial("कि")
        replaceRange.beginEditing()
        replaceRange.type("x", 1, 2)
        assertEquals("x", replaceRange.displayText)
        val interior = VoiceDraftModel()
        interior.partial("a कि b")
        interior.beginEditing()
        interior.delete(2, 3)
        assertEquals("a  b", interior.displayText)
        interior.clear()
        interior.partial("a कि b")
        interior.beginEditing()
        interior.delete(3, 3)
        assertEquals("a  b", interior.displayText)
        assertEquals(2, interior.selectionStart)
        val state = File("src/main/java/ly/anoma/hex/keyboard/VoiceDraftState.kt").readText()
        val type = state.substringAfter("fun type(").substringBefore("fun delete(")
        val delete = state.substringAfter("fun delete(").substringBefore("fun clear()")
        assertTrue(type.indexOf("floorBoundary(base, from)") < type.indexOf("base.replaceRange("))
        assertTrue(type.indexOf("ceilBoundary(base, to)") < type.indexOf("base.replaceRange("))
        assertTrue(delete.indexOf("ceilBoundary(base, to)") < delete.indexOf("base.removeRange("))
    }

    @Test fun explicitInsertRequiresShownOwningReadyReviewAndNoRecoveredLearning() {
        val options = SpeechOptions(Style.Verbatim, DictationLanguage.English, false, false, learnFixes = true)
        val controller = VoiceReviewController()
        controller.begin(field = 7, job = 44, options = options, review = true)
        assertEquals(FinalDisposition.APPLIED, controller.onFinal(callbackField = 7, callbackJob = 44,
            heard = "call Ram today", options = options, elapsed = 20, text = "call Ram today",
            takes = true, secure = false, viewPresent = true, shown = true))
        val model = VoiceDraftModel()
        val owner = controller.currentOwner()!!
        val safe = DraftDestination(7, true, false, true, true)
        var commits = 0
        fun attempt(destination: DraftDestination) {
            controller.insert(owner, model, { destination }, {}, controller::discard) { _, candidate, learn ->
                commits++
                assertEquals(44L, candidate.job)
                assertTrue(learn)
                true
            }
        }
        attempt(safe)
        model.review("call Ram today")
        for (invalid in listOf(safe.copy(shown = false), safe.copy(viewPresent = false), safe.copy(secure = true),
            safe.copy(connected = false), safe.copy(field = 8))) attempt(invalid)
        assertEquals(0, commits)
        attempt(safe)
        attempt(safe)
        assertEquals(1, commits)
        controller.begin(7, 45, options, true)
        controller.onFinal(7, 45, "", options, 0, "call Ram", true, false, true, true)
        assertFalse(controller.learnAllowed(controller.finalReview!!))
        val ime = File("src/main/java/ly/anoma/hex/keyboard/HexKeyboard.kt").readText()
        assertTrue(ime.contains("reviews.insert(owner, voiceModel"))
        assertTrue(ime.contains("allowLearn && heard.isNotBlank()"))
        assertTrue(ime.contains("heard.ifBlank { null }, learn"))
        assertTrue(ime.contains("field.takes(owner.field, sameConnection, engine.secure)"))
    }


    @Test fun sixtyWordConflictLeavesFullAlternativeInScrollableOriginalOnly() {
        val draft = VoiceDraftModel()
        draft.partial("call Anna")
        draft.beginEditing()
        draft.syncWidget("call Ana", 8, 8)
        val long = "call Anne " + (1..58).joinToString("\n") { "word$it" }
        draft.review(long)
        assertEquals(long, draft.conflict)
        assertTrue(draft.compareVisible)
        assertEquals("Edit kept — see Original", draft.reviewNotice)
        assertEquals("call Ana", draft.displayText)
        draft.swap()
        assertEquals(long, draft.displayText)
        assertEquals("Original speech", draft.reviewNotice)
        draft.swap()
        assertEquals("call Ana", draft.displayText)
    }
}
