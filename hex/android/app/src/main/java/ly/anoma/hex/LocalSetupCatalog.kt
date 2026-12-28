package ly.anoma.hex

/** The previous LocalSetup page’s controls, grouped onto the hub and its subpages. */
internal enum class SetupPage(val title: String) {
    Hub("Hex+"),
    Layout("Languages & layout"),
    Typing("Typing & glide"),
    Dictation("Voice dictation"),
    Tools("Clipboard, emoji & tools"),
    Hardware("Hardware keyboard"),
    Words("Words & spellings"),
    Privacy("Privacy"),
    Backup("Backup & restore"),
    Updates("App updates"),
    History("What’s new"),
}

internal data class SetupControl(val page: SetupPage, val label: String)

internal object LocalSetupCatalog {
    /** Every action and preference the old one-page LocalSetup exposed. */
    val previousControls = listOf(
        SetupControl(SetupPage.Hub, "Enable keyboard"),
        SetupControl(SetupPage.Hub, "Choose keyboard"),
        SetupControl(SetupPage.Layout, "Keyboard layout"),
        SetupControl(SetupPage.Layout, "Key height"),
        SetupControl(SetupPage.Typing, "Swipe typing"),
        SetupControl(SetupPage.Typing, "Show swipe trail"),
        SetupControl(SetupPage.Typing, "Delete a swiped word letter by letter"),
        SetupControl(SetupPage.Typing, "Autocorrect"),
        SetupControl(SetupPage.Typing, "Auto-capitalize"),
        SetupControl(SetupPage.Typing, "Password manager suggestions"),
        SetupControl(SetupPage.Layout, "Hex+ key on the left"),
        SetupControl(SetupPage.Layout, "Local currency on symbols"),
        SetupControl(SetupPage.Hardware, "Hardware keyboard mode"),
        SetupControl(SetupPage.Hardware, "Hardware shortcut"),
        SetupControl(SetupPage.Hardware, "Hold hardware shortcut to talk"),
        SetupControl(SetupPage.Tools, "Offer copied text"),
        SetupControl(SetupPage.Tools, "Clipboard keys"),
        SetupControl(SetupPage.Tools, "Keyboard tools"),
        SetupControl(SetupPage.Tools, "Emoji search"),
        SetupControl(SetupPage.Tools, "Emoji favorites"),
        SetupControl(SetupPage.Tools, "Local clipboard history"),
        SetupControl(SetupPage.Words, "Remember spellings I keep"),
        SetupControl(SetupPage.Words, "Forget a saved spelling"),
        SetupControl(SetupPage.Words, "Forget all saved spellings"),
        SetupControl(SetupPage.Words, "Import words and shortcuts"),
        SetupControl(SetupPage.Words, "Clear imported words"),
        SetupControl(SetupPage.Dictation, "Allow microphone"),
        SetupControl(SetupPage.Dictation, "Detect spoken language on device · keyboard only (experimental)"),
        SetupControl(SetupPage.Dictation, "Speech cleanup · English and Spanish"),
        SetupControl(SetupPage.Dictation, "Learn dictation fixes on this device"),
        SetupControl(SetupPage.Dictation, "End with a period"),
        SetupControl(SetupPage.Dictation, "Lowercase dictation"),
        SetupControl(SetupPage.Dictation, "Format spoken lists"),
        SetupControl(SetupPage.Dictation, "Spoken punctuation"),
        SetupControl(SetupPage.Dictation, "Add a dictation signature"),
        SetupControl(SetupPage.Dictation, "Signature on the same line"),
        SetupControl(SetupPage.Dictation, "Edit signature"),
        SetupControl(SetupPage.Dictation, "Review learned fixes"),
        SetupControl(SetupPage.Dictation, "Clear learned fixes"),
        SetupControl(SetupPage.Dictation, "Voice-only input option"),
        SetupControl(SetupPage.Dictation, "Show voice bar in menu"),
        SetupControl(SetupPage.Dictation, "Speech recognizer for apps"),
    )

    val hubPages = listOf(
        SetupPage.Layout, SetupPage.Typing, SetupPage.Tools, SetupPage.Hardware,
        SetupPage.Dictation, SetupPage.Words, SetupPage.Privacy, SetupPage.Backup, SetupPage.Updates, SetupPage.History,
    )

    fun back(page: SetupPage): SetupPage? = if (page == SetupPage.Hub) null else SetupPage.Hub

    fun controlsOn(page: SetupPage) = previousControls.filter { it.page == page }
}
