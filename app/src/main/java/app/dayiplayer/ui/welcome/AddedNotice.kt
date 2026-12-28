package app.dayiplayer.ui.welcome

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.dayiplayer.data.PlaylistRepository.M3uAdded
import app.dayiplayer.ui.t

/** What an M3U link was added as (Xtream or M3U, and why): shown while the channels load and a few seconds after. */
object AddedNotice {
    var text by mutableStateOf<String?>(null)

    fun show(added: M3uAdded) {
        text = when (added) {
            M3uAdded.XTREAM -> t("Added as Xtream: your provider accepted this login.")
            M3uAdded.NOT_A_PANEL_LINK -> t("Added as M3U: this link has no Xtream login.")
            M3uAdded.OWN_GUIDE -> t("Added as M3U because you entered a TV guide address. You can convert it to Xtream in the playlist's Edit page.")
            M3uAdded.PANEL_REFUSED -> t("Added as M3U: the provider didn't accept an Xtream login, or didn't answer in time. You can try again in the playlist's Edit page.")
        }
    }
}
