package app.dayiplayer

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * The logos to choose from (Settings → Theme and colours → App icon): the launcher icon, the TV banner and the logo inside the app. Each is an activity-alias in the manifest
 * and exactly one is enabled. The first keeps the launcher name older versions had, so home-screen shortcuts survive.
 *
 * Android closes the app when the alias that started it is switched off, so a choice waits until Dayi Player
 * leaves the screen ([applyPending] from the activity's onStop).
 */
object AppIcons {
    /**
     * [logo] is the picture the screens inside the app show for the choice. The keys and aliases are older than the
     * pictures: they stay, so a choice already made and its home-screen shortcuts survive an update.
     */
    data class Choice(val key: String, val alias: String, val label: String, @DrawableRes val preview: Int, @DrawableRes val logo: Int)

    val all = listOf(
        Choice("classic", "app.dayiplayer.MainActivity", "Classic", R.drawable.icon_preview_classic, R.mipmap.logo_round),
        Choice("tv", "app.dayiplayer.icon.Tv", "Blue ring", R.drawable.icon_preview_tv, R.mipmap.logo_tv),
        Choice("retro", "app.dayiplayer.icon.Retro", "Gold ring", R.drawable.icon_preview_retro, R.mipmap.logo_retro),
        Choice("play", "app.dayiplayer.icon.Play", "Plain blue", R.drawable.icon_preview_play, R.mipmap.logo_play),
        Choice("satellite", "app.dayiplayer.icon.Satellite", "Green ring", R.drawable.icon_preview_satellite, R.mipmap.logo_satellite),
        Choice("mono", "app.dayiplayer.icon.Mono", "Red ring", R.drawable.icon_preview_mono, R.mipmap.logo_mono),
        Choice("blue", "app.dayiplayer.icon.Blue", "Plain gold", R.drawable.icon_preview_blue, R.mipmap.logo_blue),
        Choice("dark", "app.dayiplayer.icon.Dark", "Blue square", R.drawable.icon_preview_dark, R.mipmap.logo_dark),
        Choice("hexagon", "app.dayiplayer.icon.Hexagon", "Purple hexagon", R.drawable.icon_preview_hexagon, R.mipmap.logo_hexagon),
    )

    /** The choice made in this run, so that the screens follow it at once. */
    private var made by mutableStateOf<Choice?>(null)

    /** The choice the viewer sees as theirs: the pending one, else the launcher's. */
    fun selected(context: Context): Choice = pending(context) ?: current(context)

    /** The logo for the screens inside the app. It changes at once, the launcher's once the app is left. */
    @Composable
    fun logo(): Int {
        val context = LocalContext.current
        val choice = made
        return remember(choice) { (choice ?: selected(context)).logo }
    }

    private fun prefs(context: Context) = context.getSharedPreferences("app_icon", Context.MODE_PRIVATE)
    private fun component(context: Context, c: Choice) = ComponentName(context.packageName, c.alias)

    /** The icon the launcher shows now. */
    fun current(context: Context): Choice {
        val pm = context.packageManager
        return all.firstOrNull { c ->
            when (pm.getComponentEnabledSetting(component(context, c))) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> c == all.first() // as the manifest says
                else -> false
            }
        } ?: all.first()
    }

    /** The icon picked but not shown yet (it changes when Dayi Player leaves the screen), or null. */
    fun pending(context: Context): Choice? = prefs(context).getString("pending", null)?.let { k -> all.firstOrNull { it.key == k } }

    fun choose(context: Context, choice: Choice) {
        made = choice
        prefs(context).edit().apply { if (choice == current(context)) remove("pending") else putString("pending", choice.key) }.apply()
    }

    /** Shows the pending icon in the launcher: the new one is switched on first, so there is always one. */
    fun applyPending(context: Context) {
        val choice = pending(context) ?: return
        prefs(context).edit().remove("pending").apply()
        val pm = context.packageManager
        pm.setComponentEnabledSetting(component(context, choice), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        for (other in all) if (other != choice) {
            pm.setComponentEnabledSetting(component(context, other), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        }
    }
}
