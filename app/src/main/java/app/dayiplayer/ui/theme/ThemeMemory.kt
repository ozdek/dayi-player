package app.dayiplayer.ui.theme

import android.content.Context
import app.dayiplayer.data.AccentColor
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.AppTheme

/**
 * The theme as last shown, kept beside the settings because those load in the background: the first picture after a start
 * is drawn before they are there, and would flash in the default colours.
 */
object ThemeMemory {
    private fun prefs(context: Context) = context.getSharedPreferences("theme", Context.MODE_PRIVATE)

    /** What to draw with until the settings are read. */
    fun settings(context: Context): AppSettings {
        val p = prefs(context)
        val defaults = AppSettings()
        return defaults.copy(
            theme = AppTheme.entries.find { it.name == p.getString("theme", null) } ?: defaults.theme,
            accent = AccentColor.entries.find { it.name == p.getString("accent", null) } ?: defaults.accent,
        )
    }

    fun save(context: Context, theme: AppTheme, accent: AccentColor) {
        prefs(context).edit().putString("theme", theme.name).putString("accent", accent.name).apply()
    }
}
