package app.dayiplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dayiplayer.player.PlayerController
import app.dayiplayer.ui.components.Spinner
import app.dayiplayer.ui.components.formatTime
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens

/**
 * What is opening, between live TV and the archive: shown at once instead of a bare spinner, which joins it only when
 * the wait gets long. [small] for a phone's video box.
 */
@Composable
fun ArchiveSwitchCard(switch: PlayerController.ArchiveSwitch, small: Boolean = false) {
    var slow by remember(switch.id) { mutableStateOf(false) }
    LaunchedEffect(switch.id) { kotlinx.coroutines.delay(3_000); slow = true }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(16.dp).widthIn(max = 520.dp).background(Tokens.Scrim, Tokens.Shape)
                .padding(horizontal = if (small) 14.dp else 24.dp, vertical = if (small) 8.dp else 14.dp).testTag("archive_switch_card"),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (small) 4.dp else 8.dp),
        ) {
            val heading = TextStyle(color = Tokens.Text, fontSize = if (small) Tokens.BodySize else Tokens.HeadingSize, fontWeight = FontWeight.SemiBold)
            Text(if (switch.toLive) t("Back to live") else t("Opening from the archive"), style = heading)
            if (!switch.toLive) {
                val times = "${formatTime(switch.startMs)} – ${formatTime(switch.stopMs)}"
                Text(
                    listOfNotNull(switch.title, times).joinToString("  ·  "), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(color = Tokens.TextSecondary, fontSize = if (small) Tokens.CaptionSize else Tokens.BodySize),
                )
            }
            if (slow) Spinner(if (small) 24.dp else 32.dp)
        }
    }
}
