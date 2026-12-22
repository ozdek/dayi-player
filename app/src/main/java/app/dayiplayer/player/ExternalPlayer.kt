package app.dayiplayer.player

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.IntentCompat

/** Hands a stream to another installed player (VLC, MX Player…) when the built-in engine can't play it. */
object ExternalPlayer {
    /** A stream was just handed to another player: Dayi Player's own sound must not go on in the background (cleared on return). */
    @Volatile var handedOff = false

    /**
     * "Always open channels in another player": hands [url] to the player chooser and returns true when [always] is on
     * (a missing player is [onMissing]); false when it is off and the caller plays the channel itself.
     */
    fun handOffIfAlways(context: Context, always: Boolean, url: String, title: String, onMissing: () -> Unit): Boolean {
        if (!always) return false
        if (!open(context, url, title, useRemembered = true)) onMissing()
        return true
    }

    @Suppress("DEPRECATION")
    private fun hasPlayer(context: Context, intent: Intent): Boolean =
        context.packageManager.queryIntentActivities(intent, 0).any { it.activityInfo?.packageName != context.packageName }

    // Kept on this device only (not in Settings, which backups and sync copy): another device has other apps.
    private const val PREFS = "external_player"
    private const val KEY = "package"

    /**
     * [useRemembered]: go straight to the player picked last time (switching channels with "Always open channels in another
     * player"), so the chooser shows only the first time. Without it the chooser always shows, and its choice is remembered.
     * (From upstream Tiviate 0.9.2.)
     */
    fun open(context: Context, url: String, title: String, useRemembered: Boolean = false): Boolean {
        // Report 318: a portal channel's link ("stalker://…") means nothing to VLC. The portal's real link is asked for
        // first (a network call: off the main thread), then handed over.
        if (url.startsWith(app.dayiplayer.data.stalker.StalkerLinks.SCHEME + "://")) {
            Thread {
                val real = runCatching { app.dayiplayer.data.stalker.StalkerLinks.resolve(url) }.getOrNull()
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    if (real == null) app.dayiplayer.data.EventLog.note("Player", "Another player: the portal gave no link for $title")
                    else hand(context, real, title, useRemembered, app.dayiplayer.data.stalker.StalkerLinks.headers(url) + ("User-Agent" to app.dayiplayer.data.stalker.StalkerPortal.MAG_AGENT))
                }
            }.start()
            return true
        }
        return hand(context, url, title, useRemembered, emptyMap())
    }

    private fun hand(context: Context, url: String, title: String, useRemembered: Boolean, headers: Map<String, String>): Boolean {
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse(url), "video/*")
            .putExtra("title", title)
            // MX Player and Just Player read headers from here; a portal's stream server may refuse a request without them.
            .apply { if (headers.isNotEmpty()) putExtra("headers", headers.flatMap { listOf(it.key, it.value) }.toTypedArray()) }
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val saved = remembered(context)
        if (useRemembered && saved != null) {
            try {
                context.startActivity(Intent(intent).setPackage(saved))
                handedOff = true
                app.dayiplayer.data.EventLog.note("Player", "Another player ($saved): ${app.dayiplayer.data.Logs.archiveForm(url)}")
                return true
            } catch (e: ActivityNotFoundException) {
                forget(context) // uninstalled: ask again
            }
        }
        // A chooser never throws ActivityNotFoundException (it shows "no apps" itself, or nothing at all on Android TV),
        // so ask the system whether any player can take the stream before opening it.
        if (!hasPlayer(context, intent)) return false
        // Android's chooser tells PlayerChosenReceiver which app was picked; the system fills in the extra, so it must be mutable.
        val chosen = PendingIntent.getBroadcast(
            context, 0, Intent(context, PlayerChosenReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0),
        )
        return try {
            context.startActivity(Intent.createChooser(intent, title, chosen.intentSender).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            handedOff = true
            app.dayiplayer.data.EventLog.note("Player", "Another player (picker): ${app.dayiplayer.data.Logs.archiveForm(url)}")
            true
        } catch (e: ActivityNotFoundException) {
            app.dayiplayer.data.EventLog.note("Player", "Another player: none installed")
            false
        }
    }

    fun remembered(context: Context): String? = prefs(context).getString(KEY, null)

    fun remember(context: Context, packageName: String) {
        if (packageName != context.packageName) prefs(context).edit().putString(KEY, packageName).apply()
    }

    fun forget(context: Context) = prefs(context).edit().remove(KEY).apply()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** Receives the app picked in [ExternalPlayer]'s chooser. */
class PlayerChosenReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        IntentCompat.getParcelableExtra(intent, Intent.EXTRA_CHOSEN_COMPONENT, ComponentName::class.java)
            ?.let { ExternalPlayer.remember(context, it.packageName) }
    }
}
