package app.dayiplayer.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import app.dayiplayer.AppGraph
import app.dayiplayer.core.xtream.XtreamAccount
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.Parental
import app.dayiplayer.data.Profiles
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.data.db.ProfileEntity
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.NameText
import app.dayiplayer.ui.components.PinDialog
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.organise.DialogFrame
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.profiles.switchProfile
import app.dayiplayer.ui.settings.connectionsInUse
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import java.text.NumberFormat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The window's Refresh: it goes on when the window is closed, and what the rows say is read again after it. */
private object AccountRefresh {
    var running by mutableStateOf(false)
    var done by mutableIntStateOf(0)

    fun start(graph: AppGraph) {
        if (running) return
        running = true
        graph.appScope.launch {
            try {
                graph.playlists.syncAll()
            } finally {
                running = false
                done++
            }
        }
    }
}

/**
 * The account button's window: who is watching (with profiles on), which playlists are shown (all of them, or one with
 * its account's state, connections, expiry and what it holds), a new version of the app, Refresh and the way to
 * [onPlaylists] in Settings (true: to add one). A kids profile only gets the profiles.
 */
@Composable
internal fun HomeAccount(settings: AppSettings, onClose: () -> Unit, onPlaylists: (add: Boolean) -> Unit) {
    val graph = LocalGraph.current
    val playlists by produceState<List<PlaylistEntity>?>(null) { value = graph.db.playlists().all() }
    val profiles by graph.profiles.observe().collectAsState(initial = emptyList())
    val kids by graph.profiles.kidsOn.collectAsState(initial = false)
    val active = profiles.firstOrNull { it.id == settings.activeProfileId }
    var pinFor by remember { mutableStateOf<ProfileEntity?>(null) }
    val update = app.dayiplayer.ui.components.newVersion()
    val first = remember { FocusRequester() }
    BackHandler(enabled = pinFor == null, onBack = onClose)
    fun watch(p: ProfileEntity) {
        onClose()
        graph.appScope.launch { switchProfile(graph, p) }
    }
    pinFor?.let { p ->
        PinDialog(
            if (active?.kids == true) t("Enter the PIN to leave the kids profile") else tf("Enter the PIN for %s", p.name),
            onPin = { pin -> Parental.matches(settings, pin).also { ok -> if (ok) watch(p) } }, onCancel = { pinFor = null },
        )
        return
    }
    // Read here, not inside the frame: a phone's sheet composes its content while it is being measured, and a list that
    // arrived just then was sometimes never drawn, leaving the sheet without its rows and buttons.
    val showProfiles = settings.profiles && profiles.isNotEmpty()
    val lists = playlists
    DialogFrame(t("Account details"), "home_account_dialog", width = 640, onDismiss = onClose) {
        val canAll = lists.orEmpty().count { it.enabled } > 1
        val all = canAll && settings.menu.live.allPlaylists && settings.library.allPlaylists
        // The focus starts on what is ticked.
        val ticked = if (all) 0 else lists.orEmpty().indexOfFirst { it.id == settings.activePlaylistId }.coerceAtLeast(0) + if (canAll) 1 else 0
        LaunchedEffect(lists != null) { focusSoon(first) }
        // One column, so the list takes only what the other rows leave: the buttons stay on screen with many playlists.
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (showProfiles) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    profiles.forEachIndexed { i, p ->
                        ActionButton(
                            if (p.kids) p.name + " · " + t("Kids") else p.name,
                            {
                                when {
                                    p.id == active?.id -> onClose()
                                    Profiles.needsPin(settings, active, p) -> pinFor = p
                                    else -> watch(p)
                                }
                            },
                            // A kids profile has no playlists here: its own button is where the focus starts.
                            if (kids && (p.id == active?.id || (active == null && i == 0))) Modifier.focusRequester(first) else Modifier,
                            primary = p.id == active?.id, tag = "home_account_profile_${p.id}",
                        )
                    }
                }
            }
            if (!kids && lists != null) {
                if (lists.isNotEmpty()) {
                    val state = rememberLazyListState((ticked - 2).coerceAtLeast(0))
                    // Room round the rows, so the focus frame is not cut at the edges.
                    LazyColumn(Modifier.weight(1f, fill = false), state, contentPadding = PaddingValues(3.dp)) {
                        if (canAll) item(key = "all") {
                            AllRow(lists.count { it.enabled }, all, if (ticked == 0) Modifier.focusRequester(first) else Modifier) {
                                onClose()
                                showAll(graph)
                            }
                        }
                        itemsIndexed(lists, key = { _, p -> p.id }) { i, p ->
                            val inUse = !all && p.id == settings.activePlaylistId
                            val here = ticked == i + if (canAll) 1 else 0
                            AccountRow(p, inUse, if (here) Modifier.focusRequester(first) else Modifier) {
                                if (p.enabled && !inUse) {
                                    onClose()
                                    if (p.id != settings.activePlaylistId) usePlaylist(graph, p.id) else showOne(graph)
                                }
                            }
                        }
                    }
                }
                if (update != null) {
                    ActionButton(
                        t("New version") + " " + update.version,
                        { onClose(); app.dayiplayer.ui.components.UpdatePrompt.release = update },
                        Modifier.fillMaxWidth(), primary = true, tag = "home_account_update", icon = Icons.Rounded.SystemUpdate,
                    )
                }
                if (lists.isNotEmpty()) {
                    ActionButton(
                        if (AccountRefresh.running) t("Updating…") else t("Refresh"),
                        { AccountRefresh.start(graph) }, Modifier.fillMaxWidth(), tag = "home_account_refresh",
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton(
                        t("Add list"), { onPlaylists(true) },
                        Modifier.weight(1f).then(if (lists.isEmpty()) Modifier.focusRequester(first) else Modifier),
                        tag = "home_account_add",
                    )
                    ActionButton(t("Edit lists"), { onPlaylists(false) }, Modifier.weight(1f), tag = "home_account_edit")
                }
            }
        }
    }
}

/** Live TV and Movies & Series both list every playlist. */
private fun showAll(graph: AppGraph) {
    graph.appScope.launch {
        graph.settings.update {
            it.copy(
                menu = it.menu.copy(live = it.menu.live.copy(allPlaylists = true, playlists = emptySet())),
                library = it.library.copy(allPlaylists = true, playlists = emptySet()),
            )
        }
    }
}

/** Back from "all playlists" to the one in use; playlists ticked one by one on a page stay as they are. */
private fun showOne(graph: AppGraph) {
    graph.appScope.launch {
        graph.settings.update {
            it.copy(
                menu = it.menu.copy(live = it.menu.live.copy(allPlaylists = false)),
                library = it.library.copy(allPlaylists = false),
            )
        }
    }
}

/** Shows another playlist from any screen. The channel playing keeps playing; nothing of the new list starts by itself. */
private fun usePlaylist(graph: AppGraph, id: Long) {
    if (graph.player.needsPlaylistPin(id) { usePlaylist(graph, id) }) return
    showOne(graph)
    // The guide on screen switches itself, and keeps its place in the groups.
    app.dayiplayer.ui.TopBarState.onPlaylist?.let { it(id); return }
    graph.appScope.launch {
        val first = graph.channels.firstGroup(id)
        graph.settings.update { it.copy(activePlaylistId = id, lastChannelKey = null, lastGroup = first) }
        if (graph.settings.settings.first().updateOnSwitch) graph.playlists.sync(id).collect { }
    }
}

private class Counts(val channels: Int, val films: Int, val series: Int)

private val RowName get() = TextStyle(color = Tokens.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
private val RowSmall get() = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize)

/** A row of the list: flat until it has the focus. */
@Composable
private fun PickRow(tag: String, modifier: Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    FocusSurface(onClick = onClick, modifier = modifier.fillMaxWidth().testTag(tag), container = Color.Transparent, scale = 1f) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) { content() }
    }
}

@Composable
private fun Tick() = Icon(Icons.Rounded.Check, contentDescription = t("Selected"), tint = Tokens.Text, modifier = Modifier.testTag("home_account_tick").size(20.dp))

@Composable
private fun AllRow(count: Int, ticked: Boolean, modifier: Modifier, onUse: () -> Unit) {
    PickRow("home_account_all", modifier, onUse) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t("All playlists"), style = RowName)
                Text(tf("%s playlists", count), style = RowSmall)
            }
            if (ticked) Tick()
        }
    }
}

/** One playlist in two lines: its name and connection state, then what it holds and when it expires. */
@Composable
private fun AccountRow(p: PlaylistEntity, inUse: Boolean, modifier: Modifier, onUse: () -> Unit) {
    val graph = LocalGraph.current
    val done = AccountRefresh.done
    val counts by produceState<Counts?>(null, p.id, done) {
        val series = graph.db.vod().seriesCount(p.id).first()
        // libraryCount is films and series together.
        value = Counts(graph.playlists.channelCount(p.id), graph.db.vod().libraryCount(p.id).first() - series, series)
    }
    var account by remember(p.id) { mutableStateOf<XtreamAccount?>(null) }
    var panel by remember(p.id) { mutableStateOf<Int?>(null) }
    LaunchedEffect(p.id, done) {
        if (p.type == PlaylistType.XTREAM || p.type == PlaylistType.M3U_URL) {
            account = runCatching { graph.playlists.xtreamAccount(p.id) }.getOrNull()
            if (account?.maxConnections != null) panel = runCatching { graph.playlists.panelConnections(p.id) }.getOrNull()
        }
    }
    PickRow("home_account_${p.id}", modifier, onUse) {
        val a = account
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NameText(p.name, twoLines = false, scroll = app.dayiplayer.ui.components.LocalSurfaceFocused.current.value, modifier = Modifier.weight(1f, fill = false), style = RowName)
                    if (inUse) Tick()
                }
                val good = a?.status?.equals("Active", ignoreCase = true) != false
                val state = when {
                    !p.enabled -> t("Off")
                    a == null -> null
                    else -> listOfNotNull(
                        if (good) t("Connected") else a.status,
                        a.maxConnections?.let { max -> "${connectionsInUse(listOfNotNull(a.activeConnections, panel).maxOrNull(), 0)}/$max" },
                    ).joinToString(" • ")
                }
                state?.let { Text(it, maxLines = 1, style = RowSmall.copy(color = if (!p.enabled) Tokens.TextSecondary else if (good) Tokens.Live else Tokens.Danger)) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    counts?.let { c ->
                        val number = NumberFormat.getIntegerInstance(app.dayiplayer.ui.I18n.locale)
                        listOfNotNull(
                            tf("%s channels", number.format(c.channels)),
                            c.films.takeIf { it > 0 }?.let { tf("%s films", number.format(it)) },
                            c.series.takeIf { it > 0 }?.let { tf("%s series", number.format(it)) },
                        ).joinToString(" • ")
                    } ?: t("Loading…"),
                    // A second line rather than a cut third number, where the screen is narrow.
                    modifier = Modifier.weight(1f), maxLines = 2, style = RowSmall,
                )
                a?.expiresAtMs?.let { end ->
                    val soon = end - System.currentTimeMillis() < 7 * 86_400_000L
                    Text(app.dayiplayer.ui.formatDate("ddMMyyyy", end), maxLines = 1, style = RowSmall.copy(color = if (soon) Tokens.Danger else Tokens.TextSecondary))
                }
            }
        }
    }
}
