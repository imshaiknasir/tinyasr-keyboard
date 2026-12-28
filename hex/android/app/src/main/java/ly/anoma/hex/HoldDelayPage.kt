package ly.anoma.hex

import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import ly.anoma.hex.keyboard.HoldDelay
import ly.anoma.hex.typing.TypingPreferences


@Composable
internal fun HoldDelayPage(typing: TypingPreferences, revision: Int, chosen: HoldDelay, done: () -> Unit) {
    // Saved when the drag ends, so the settings listener doesn't recompose the page at every step.
    var custom by remember(revision) { mutableIntStateOf(typing.holdDelayCustom) }
    Card {
        HoldDelay.entries.forEachIndexed { i, it ->
            if (i != 0) Rule()
            val millis = it.keys(custom)
            Entry(stringResource(it.label), stringResource(R.string.hold_delay_millis, millis),
                value = if (it == chosen) "✓" else "",
                action = { typing.holdDelay = it; if (it != HoldDelay.Custom) done() })
        }
        if (chosen == HoldDelay.Custom) {
            StepSlider(stringResource(R.string.hold_delay_custom), stringResource(R.string.hold_delay_millis, custom),
                custom, HoldDelay.CUSTOM_MIN, HoldDelay.CUSTOM_MAX, HoldDelay.CUSTOM_STEP,
                change = { custom = it }, done = { typing.holdDelayCustom = custom })
        }
    }
}
