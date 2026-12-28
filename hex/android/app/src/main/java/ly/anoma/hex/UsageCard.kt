package ly.anoma.hex

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

internal fun savedTime(ms: Long): String {
    val seconds = ms / 1000
    return when {
        seconds < 60 -> "${seconds}s"
        seconds < 3600 -> "${seconds / 60}m"
        else -> "${seconds / 3600}h ${seconds / 60 % 60}m"
    }
}

@Composable
internal fun UsageCard(resumeTick: Int) {
    val app = LocalContext.current.applicationContext
    val stats = remember { UsageStats.get(app) }
    var enabled by remember(resumeTick) { mutableStateOf(stats.enabled) }
    var totals by remember(resumeTick) { mutableStateOf(stats.totals) }
    var details by rememberSaveable { mutableStateOf(false) }
    var reset by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().background(colors.surfaceVariant, RoundedCornerShape(20.dp)).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Your activity", fontWeight = FontWeight.SemiBold, color = colors.onSurface)
                Text(if (enabled) "On this device · All time" else "Off · Stored only on this device",
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            Switch(enabled, { stats.enable(it); enabled = it; totals = stats.totals },
                modifier = Modifier.semantics { contentDescription = "Offline usage statistics" })
        }
        if (enabled || totals != UsageTotals()) {
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val values = listOf((totals.speed?.roundToInt()?.toString() ?: "—") to "Typing WPM",
                    "%,d".format(totals.words) to "Words dictated", savedTime(totals.savedMs) to "Time saved*")
                for ((value, label) in values) Column(Modifier.weight(1f)) {
                    Text(value, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
                    Text(label, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
            Text(if (totals.speed == null) "* Estimated at 35 WPM until you type a few sentences." else "* Estimated using your typing speed.",
                Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        } else {
            Text("See typing speed, words dictated and estimated time saved. Only counts and durations are saved.",
                Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { details = true }) { Text("How it works") }
            if (totals != UsageTotals()) TextButton(onClick = { reset = true }) { Text("Reset") }
        }
    }
    if (details) AlertDialog(onDismissRequest = { details = false }, title = { Text("Offline statistics") },
        text = { Text("Typing speed uses five typed characters per word and starts after 25 timed taps. Pauses over five seconds, pastes, swipes and suggestions are excluded.\n\nOnly inserted dictation counts. Estimated savings compare speaking and processing time with typing the same number of words at your pace, or 35 WPM until measured.\n\nPasswords and private fields are skipped. No text, audio or app names are saved by statistics. Turn off to pause or reset to erase totals.", Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { details = false }) { Text("Done") } })
    if (reset) AlertDialog(onDismissRequest = { reset = false }, title = { Text("Reset statistics?") },
        text = { Text("This permanently clears your activity totals on this device.") },
        dismissButton = { TextButton(onClick = { reset = false }) { Text("Cancel") } },
        confirmButton = { TextButton(onClick = { stats.reset(); totals = stats.totals; reset = false }) { Text("Reset") } })
}
