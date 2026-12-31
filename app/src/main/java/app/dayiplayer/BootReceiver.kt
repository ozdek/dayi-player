package app.dayiplayer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * "Start Dayi Player when the TV turns on". Works on Fire TV and Android TV up to Android 9; newer
 * Android versions may block apps from opening themselves at boot.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? DayiPlayerApp ?: return
        // The settings are read off the main thread: right after boot that first read can take over 5 seconds.
        val pending: PendingResult? = goAsync() // null when a test calls onReceive itself
        app.graph.appScope.launch(Dispatchers.Default) {
            try {
                startIfWanted(app, context)
            } finally {
                pending?.finish()
            }
        }
    }

    internal suspend fun startIfWanted(app: DayiPlayerApp, context: Context) {
        val enabled = app.graph.settings.settings.first().autoStartOnBoot
        // Google Play builds don't start with the TV (it needs "Display over other apps"; a Dayi Player backup may have it on).
        if (!enabled || BuildConfig.PLAY) return
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
