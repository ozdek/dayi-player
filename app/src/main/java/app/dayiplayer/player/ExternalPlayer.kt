package app.dayiplayer.player

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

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
        if (!open(context, url, title)) onMissing()
        return true
    }

    @Suppress("DEPRECATION")
    private fun hasPlayer(context: Context, intent: Intent): Boolean =
        context.packageManager.queryIntentActivities(intent, 0).any { it.activityInfo?.packageName != context.packageName }

    fun open(context: Context, url: String, title: String): Boolean {
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse(url), "video/*")
            .putExtra("title", title)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // A chooser never throws ActivityNotFoundException (it shows "no apps" itself, or nothing at all on Android TV),
        // so ask the system whether any player can take the stream before opening it.
        if (!hasPlayer(context, intent)) return false
        return try {
            context.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            handedOff = true
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }
}
