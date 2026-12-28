package app.dayiplayer.ui.guide

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.LivePrefs
import app.dayiplayer.data.Parental
import app.dayiplayer.data.db.CategoryRow
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.liveListIds
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.NameText
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.player.Choice
import app.dayiplayer.ui.player.ChoiceDialog
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.launch

/** One playlist's part of the combined group list on Live TV. A [locked] one shows its title only, until the PIN. */
data class LiveList(val playlist: PlaylistEntity, val groups: List<CategoryRow>, val locked: Boolean)

/** The playlists Live TV lists the groups of; empty: the one in use alone, as always. */
@Composable
fun rememberLiveLists(settings: AppSettings, playlists: List<PlaylistEntity>, activeId: Long?): List<LiveList> {
    val graph = LocalGraph.current
    val unlocked by graph.player.unlocked.collectAsStateWithLifecycle()
    val ids = if (settings.favoritesOnly) emptyList() else liveListIds(settings.menu.live, playlists, activeId)
    val lists = ids.mapNotNull { id ->
        key(id) {
            val groups by remember(id) { graph.channels.groups(id) }.collectAsStateWithLifecycle(emptyList<CategoryRow>())
            playlists.firstOrNull { it.id == id }?.let { p ->
                LiveList(p, groups, locked = id != activeId && !unlocked && Parental.playlistLocked(settings, id))
            }
        }
    }
    return remember(lists) { lists }
}

/** The colour a playlist's title is marked with, by its place in the list. */
private fun listColor(index: Int): Color = listOf(Color(0xFF2EC4B6), Color(0xFFF4A62A), Color(0xFFEC6A9C), Color(0xFF7C9CFF), Color(0xFF8FD16A))[index.mod(5)]

/** What the button above the groups says: which playlists they come from. */
fun liveChipLabel(lists: List<LiveList>, settings: AppSettings, activeName: String?): String = when {
    lists.isEmpty() -> activeName ?: t("Playlists")
    settings.menu.live.allPlaylists -> t("All lists") + " (${lists.size})"
    else -> tf("%s playlists", lists.size)
}

/** The button above the groups; OK chooses which playlists are listed. */
@Composable
internal fun ListsChip(label: String, kind: String?, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FocusSurface(onClick = onClick, modifier = modifier.fillMaxWidth().testTag(tag), container = Tokens.CellRaised, shape = Tokens.PillShape, scale = 1.02f) {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(34.dp).background(Tokens.BrandGradient, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.PlaylistPlay, contentDescription = null, tint = Tokens.Text, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                NameText(label, twoLines = app.dayiplayer.ui.theme.ThemeState.twoLineGroups, scroll = app.dayiplayer.ui.components.LocalSurfaceFocused.current.value, style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.ExtraBold))
                kind?.let { Text(it, maxLines = 1, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize)) }
            }
            Icon(Icons.Rounded.ExpandMore, contentDescription = null, tint = Tokens.TextSecondary, modifier = Modifier.size(20.dp))
        }
    }
}

/** A playlist's title row in the combined list: colour, letter, name, how many groups, open or closed (or locked). */
@Composable
internal fun ListHeaderContent(header: GroupEntry.ListHeader) {
    val color = listColor(header.index)
    Row(
        Modifier.fillMaxWidth().padding(start = 2.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.width(4.dp).height(26.dp).background(color, Tokens.PillShape))
        Box(Modifier.size(26.dp).background(color.copy(alpha = 0.22f), Tokens.SmallShape), contentAlignment = Alignment.Center) {
            Text(header.playlist.name.trim().take(1).uppercase(), style = TextStyle(color = color, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.ExtraBold))
        }
        Column(Modifier.weight(1f)) {
            NameText(header.playlist.name, twoLines = app.dayiplayer.ui.theme.ThemeState.twoLineGroups, scroll = app.dayiplayer.ui.components.LocalSurfaceFocused.current.value, style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.ExtraBold))
            if (header.locked) Text(t("Opens with the PIN"), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = 11.sp))
        }
        if (header.locked) {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = Tokens.TextSecondary, modifier = Modifier.size(18.dp))
        } else {
            Text(
                "${header.groups}",
                style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Bold),
                modifier = Modifier.background(Tokens.Background.copy(alpha = 0.45f), Tokens.PillShape).padding(horizontal = 9.dp, vertical = 2.dp),
            )
        }
        Icon(if (header.open && !header.locked) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null, tint = Tokens.TextSecondary, modifier = Modifier.size(20.dp))
    }
}

/** Which playlists' groups Live TV lists: the one in use, all of them, or the ticked ones (the one in use is always among them). */
@Composable
fun LivePlaylistDialog(settings: AppSettings, onDismiss: () -> Unit) {
    val graph = LocalGraph.current
    val all by graph.playlists.playlists.collectAsStateWithLifecycle(emptyList())
    val on = all.filter { it.enabled }
    val activeId = on.firstOrNull { it.id == settings.activePlaylistId }?.id ?: on.firstOrNull()?.id
    val prefs = settings.menu.live
    val alone = !prefs.allPlaylists && liveListIds(prefs, on, activeId).isEmpty()
    fun save(change: (LivePrefs) -> LivePrefs) {
        graph.appScope.launch { graph.settings.update { it.copy(menu = it.menu.copy(live = change(it.menu.live))) } }
    }
    androidx.activity.compose.BackHandler(onBack = onDismiss)
    ChoiceDialog(
        t("Playlists for Live TV"),
        listOf(
            Choice(t("The playlist in use"), alone) { save { it.copy(allPlaylists = false, playlists = emptySet()) }; onDismiss() },
            Choice(t("All playlists"), prefs.allPlaylists) { save { it.copy(allPlaylists = true, playlists = emptySet()) }; onDismiss() },
        ) + on.map { p ->
            val ticked = prefs.allPlaylists || p.id == activeId || p.id.toString() in prefs.playlists
            Choice(p.name, ticked) {
                if (p.id == activeId) return@Choice
                val toggle = {
                    // What is ticked besides the one in use, with this one turned over.
                    val now = (if (prefs.allPlaylists) on.map { it.id.toString() }.toSet() else prefs.playlists) - activeId.toString()
                    val id = p.id.toString()
                    save { it.copy(allPlaylists = false, playlists = if (id in now) now - id else now + id) }
                }
                if (ticked || !graph.player.needsPlaylistPin(p.id, toggle)) toggle()
            }
        },
        message = t("The one in use is always shown. Tick others to show beside it."),
        tag = "live_playlist_dialog", onDismiss = onDismiss, keepFocus = true,
    )
}
