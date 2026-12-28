package ly.anoma.hex

import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper

internal enum class KeyboardTheme(val key: String, val label: String) {
    System("system", "System"),
    Light("light", "Light"),
    Dark("dark", "Dark");

    fun nightMode(uiMode: Int) = when (this) {
        System -> uiMode and Configuration.UI_MODE_NIGHT_MASK
        Light -> Configuration.UI_MODE_NIGHT_NO
        Dark -> Configuration.UI_MODE_NIGHT_YES
    }

    // Pin only the night bits for this view's lifetime. Always resolve against the host,
    // so returning from an override to System sees the current Android configuration.
    fun context(host: Context, style: Int): Context {
        val night = nightMode(host.resources.configuration.uiMode)
        return ContextThemeWrapper(host, style).apply {
            applyOverrideConfiguration(Configuration().apply { uiMode = night })
        }
    }

    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key } ?: System
    }
}
