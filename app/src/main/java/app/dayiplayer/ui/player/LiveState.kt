package app.dayiplayer.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.dayiplayer.player.PlaybackEngine
import app.dayiplayer.player.PlayerController
import app.dayiplayer.player.SeekInfo
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.delay

/** Whether the picture is live: [behindMin] minutes behind it, null at the live edge (or, from the archive, when it can't be told). */
data class LiveState(val archive: Boolean = false, val behindMin: Int? = null) {
    val live get() = !archive && behindMin == null
}

/** Further back than this, "x min behind" says nothing: the archive then only says that it is the archive. */
private const val LONGEST_BEHIND_MIN = 180L

/** The state of what plays: [positionMs] and [durationMs] of the engine's window, [archiveStartMs] when it is an archived programme. */
internal fun liveState(info: SeekInfo?, archiveStartMs: Long?, nowMs: Long): LiveState {
    if (archiveStartMs != null) {
        val minutes = info?.let { (nowMs - archiveStartMs - it.positionMs) / 60_000 }
        return LiveState(archive = true, behindMin = minutes?.takeIf { it in 1..LONGEST_BEHIND_MIN }?.toInt())
    }
    if (info == null || !behindLive(info, archive = false)) return LiveState()
    return LiveState(behindMin = ((info.durationMs - info.positionMs) / 60_000).coerceAtLeast(1).toInt())
}

/** [liveState], kept up to date; it only changes with the minute, so little is drawn again. */
@Composable
internal fun rememberLiveState(engine: PlaybackEngine, catchup: PlayerController.CatchupPlay?): LiveState {
    fun read() = liveState(engine.seekInfo(), catchup?.startMs, System.currentTimeMillis())
    var state by remember(engine, catchup) { mutableStateOf(read()) }
    LaunchedEffect(engine, catchup) {
        while (true) { state = read(); delay(1_000) }
    }
    return state
}

/** "● Live" in green, or in amber how far behind the picture is. */
@Composable
internal fun LiveStateLabel(state: LiveState, modifier: Modifier = Modifier) {
    val color = if (state.live) Tokens.Live else Tokens.Time
    val text = when {
        state.live -> t("Live")
        state.archive -> state.behindMin?.let { tf("Archive · %d min behind", it) } ?: t("Archive")
        else -> tf("%d min behind", state.behindMin ?: 1)
    }
    Row(modifier.testTag("live_state"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Text(text, maxLines = 1, softWrap = false, style = TextStyle(color = color, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold))
    }
}
