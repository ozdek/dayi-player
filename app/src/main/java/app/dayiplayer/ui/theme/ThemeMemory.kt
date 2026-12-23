package app.dayiplayer.ui.theme

import android.content.Context
import app.dayiplayer.data.AccentColor
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.AppTheme
import app.dayiplayer.data.BackgroundKind
import app.dayiplayer.data.BackgroundPlacement
import app.dayiplayer.data.BackgroundStyle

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
            backgroundKind = BackgroundKind.entries.find { it.name == p.getString("background", null) } ?: defaults.backgroundKind,
            backgroundColour = p.getInt("background_colour", defaults.backgroundColour),
            backgroundStyle = BackgroundStyle.entries.find { it.name == p.getString("background_style", null) } ?: defaults.backgroundStyle,
            backgroundPhoto = p.getLong("background_photo", 0),
            backgroundPlacement = BackgroundPlacement.entries.find { it.name == p.getString("background_placement", null) } ?: defaults.backgroundPlacement,
            backgroundDarkness = p.getInt("background_darkness", defaults.backgroundDarkness),
            backgroundBlur = p.getInt("background_blur", defaults.backgroundBlur),
            cardTransparency = p.getInt("card_transparency", defaults.cardTransparency),
        )
    }

    fun save(context: Context, s: AppSettings) {
        prefs(context).edit()
            .putString("theme", s.theme.name).putString("accent", s.accent.name)
            .putString("background", s.backgroundKind.name).putInt("background_colour", s.backgroundColour).putString("background_style", s.backgroundStyle.name)
            .putLong("background_photo", s.backgroundPhoto).putString("background_placement", s.backgroundPlacement.name)
            .putInt("background_darkness", s.backgroundDarkness).putInt("background_blur", s.backgroundBlur).putInt("card_transparency", s.cardTransparency)
            .apply()
    }
}
