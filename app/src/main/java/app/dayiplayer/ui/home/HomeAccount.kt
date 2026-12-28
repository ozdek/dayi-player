package app.dayiplayer.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dayiplayer.core.xtream.XtreamAccount
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.Tracker
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.organise.DialogFrame
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.settings.connectionsInUse
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.flow.first

/** Every playlist's account in one window: state, expiry, connections and what it holds. */
@Composable
internal fun HomeAccount(settings: AppSettings, onClose: () -> Unit) {
    val graph = LocalGraph.current
    val playlists by produceState<List<PlaylistEntity>?>(null) { value = graph.db.playlists().all() }
    val first = remember { FocusRequester() }
    BackHandler(onBack = onClose)
    LaunchedEffect(playlists != null) { focusSoon(first) }
    DialogFrame(t("Account details"), "home_account_dialog", width = 640, onDismiss = onClose) {
        // Room round the cards, so the focus frame is not cut at the edges.
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 340.dp), contentPadding = PaddingValues(3.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(playlists.orEmpty(), key = { _, p -> p.id }) { i, p ->
                AccountCard(p, if (i == 0) Modifier.focusRequester(first) else Modifier)
            }
        }
        Tracker.entries.forEach { service ->
            service.account(settings)?.let { account ->
                Text(
                    tf("%s connected", service.label) + account.user?.let { "  ·  $it" }.orEmpty(),
                    style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize),
                )
            }
        }
        ActionButton(t("Close"), onClose, if (playlists?.isEmpty() == true) Modifier.focusRequester(first) else Modifier, tag = "home_account_close")
    }
}

private class Counts(val channels: Int, val films: Int, val series: Int)

@Composable
private fun AccountCard(p: PlaylistEntity, modifier: Modifier) {
    val graph = LocalGraph.current
    val counts by produceState<Counts?>(null, p.id) {
        value = Counts(graph.playlists.channelCount(p.id), graph.db.vod().libraryCount(p.id).first(), graph.db.vod().seriesCount(p.id).first())
    }
    var asked by remember(p.id) { mutableStateOf(false) }
    var account by remember(p.id) { mutableStateOf<XtreamAccount?>(null) }
    var panel by remember(p.id) { mutableStateOf<Int?>(null) }
    LaunchedEffect(p.id) {
        if (p.type == PlaylistType.XTREAM || p.type == PlaylistType.M3U_URL) {
            account = runCatching { graph.playlists.xtreamAccount(p.id) }.getOrNull()
            asked = true
            if (account?.maxConnections != null) panel = runCatching { graph.playlists.panelConnections(p.id) }.getOrNull()
        } else asked = true
    }
    // A stop for the remote, so a long list scrolls; OK does nothing.
    FocusSurface(onClick = {}, modifier = modifier.fillMaxWidth().testTag("home_account_${p.id}"), scale = 1f) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold))
            val type = when (p.type) {
                PlaylistType.M3U_URL -> t("M3U link")
                PlaylistType.M3U_FILE -> t("Local file")
                PlaylistType.XTREAM -> t("Xtream Codes")
                PlaylistType.STALKER -> t("Stalker portal")
            }
            Text(listOfNotNull(type, t("Off").takeIf { !p.enabled }).joinToString("  ·  "), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
            val a = account
            if (a != null) {
                a.status?.let { status ->
                    val good = status.equals("Active", ignoreCase = true)
                    Line(if (good) t("Active") else status, if (good) Tokens.Cyan else Tokens.Danger)
                }
                a.expiresAtMs?.let { end ->
                    val days = ((end - System.currentTimeMillis()) / 86_400_000L).coerceAtLeast(0).toInt()
                    Line(
                        tf("Expires %s", DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(end))) + "  ·  " + tf("%d days left", days),
                        if (days < 7) Tokens.Danger else Tokens.Text,
                    )
                }
                a.maxConnections?.let { max ->
                    Line(tf("Connections: %d of %d", connectionsInUse(listOfNotNull(a.activeConnections, panel).maxOrNull(), 0), max), Tokens.Text)
                }
            } else {
                Line(if (asked) t("No account information") else t("Loading…"), Tokens.TextSecondary)
            }
            counts?.let { c ->
                Line(
                    listOfNotNull(
                        tf("Channels: %d", c.channels), c.films.takeIf { it > 0 }?.let { tf("Films: %d", it) }, c.series.takeIf { it > 0 }?.let { tf("Series: %d", it) },
                    ).joinToString("  ·  "),
                    Tokens.TextSecondary,
                )
            }
            p.lastSyncAt?.let { Line(tf("Updated %s", DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it))), Tokens.TextSecondary) }
        }
    }
}

@Composable
private fun Line(text: String, color: androidx.compose.ui.graphics.Color) =
    Text(text, style = TextStyle(color = color, fontSize = Tokens.CaptionSize))
