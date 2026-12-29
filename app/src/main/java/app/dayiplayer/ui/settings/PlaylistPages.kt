// Settings pages: Playlists, and Channels and favorites.
package app.dayiplayer.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.Icon
import app.dayiplayer.BuildConfig
import app.dayiplayer.core.xtream.XtreamAccount
import app.dayiplayer.data.ChannelSort
import app.dayiplayer.data.OpenOn
import app.dayiplayer.data.Parental
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.data.db.RecordingStatus
import app.dayiplayer.data.db.accountKey
import app.dayiplayer.data.sync.SyncScheduler
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.GroupedRow
import app.dayiplayer.ui.components.InfoChip
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.components.ToggleRow
import app.dayiplayer.ui.components.TvTextField
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import app.dayiplayer.ui.theme.glassEdge

/** One country's groups: live TV's, and those of Movies and Series (films came back from every country). */
private data class CountryGroups(
    val live: List<String> = emptyList(), val liveShown: Boolean = false,
    val movies: List<String?> = emptyList(), val moviesShown: Boolean = false,
    val series: List<String?> = emptyList(), val seriesShown: Boolean = false,
) {
    val size get() = live.size + movies.size + series.size
    val shown get() = liveShown || moviesShown || seriesShown
}

private suspend fun countryGroups(graph: app.dayiplayer.AppGraph, playlistId: Long): Map<String, CountryGroups> {
    val out = HashMap<String, CountryGroups>()
    fun country(name: String?) = name?.let(app.dayiplayer.core.match.GroupCountry::of)
    for (g in graph.channels.allGroups(playlistId).first()) {
        val c = country(g.name) ?: continue
        val e = out[c] ?: CountryGroups()
        out[c] = e.copy(live = e.live + g.name, liveShown = e.liveShown || !g.hidden)
    }
    for (g in graph.library.groups(playlistId, series = false).first()) {
        val c = country(g.name) ?: continue
        val e = out[c] ?: CountryGroups()
        out[c] = e.copy(movies = e.movies + g.name, moviesShown = e.moviesShown || !g.hidden)
    }
    for (g in graph.library.groups(playlistId, series = true).first()) {
        val c = country(g.name) ?: continue
        val e = out[c] ?: CountryGroups()
        out[c] = e.copy(series = e.series + g.name, seriesShown = e.seriesShown || !g.hidden)
    }
    return out
}

/**
 * Choose countries: the groups of the countries left out are hidden (and shown again when picked), in live TV, Movies
 * and Series; groups with no country stay. Closing the list (Back, a tap above it) keeps the choice as Done does.
 */
@Composable
private fun CountriesDialog(playlistId: Long, countries: Map<String, CountryGroups>, onDone: () -> Unit) {
    val graph = LocalGraph.current
    val initial = remember(countries) { countries.filterValues { it.shown }.keys }
    var picked by remember(countries) { mutableStateOf(initial) }
    fun finish() {
        val choice = picked
        if (choice != initial) graph.appScope.launch {
            countries.forEach { (country, g) ->
                val hidden = country !in choice
                graph.channels.setGroupsHidden(playlistId, g.live, hidden)
                if (g.movies.isNotEmpty()) graph.library.setGroupsHidden(playlistId, false, g.movies, hidden)
                if (g.series.isNotEmpty()) graph.library.setGroupsHidden(playlistId, true, g.series, hidden)
            }
        }
        onDone()
    }
    app.dayiplayer.ui.player.ChoiceDialog(
        t("Choose countries"),
        listOf(app.dayiplayer.ui.player.Choice(tf("Done (%d chosen)", picked.size), false) { finish() }) + countries.keys.sorted().map { c ->
            app.dayiplayer.ui.player.Choice(tf("%s · %d groups", c, countries.getValue(c).size), c in picked) { picked = if (c in picked) picked - c else picked + c }
        },
        message = t("The groups of the countries you leave out are hidden. Groups without a country stay as they are."),
        tag = "countries_dialog", onDismiss = ::finish,
    )
}

@Composable
internal fun PlaylistsSection() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val playlists by graph.playlists.playlists.collectAsStateWithLifecycle(emptyList())
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    var confirm by remember { mutableStateOf<PlaylistEntity?>(null) }
    // Playlists being deleted: hidden at once, so a delete that waits for a running load doesn't look like it did nothing.
    var deleting by remember { mutableStateOf(emptySet<Long>()) }

    val pending = confirm
    if (pending != null) {
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { focusSoon(first) }
        Column(Modifier.fillMaxWidth().background(Tokens.Surface, Tokens.Shape).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tf("Delete “%s”?", pending.name), style = TextStyle(color = Tokens.Text, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.SemiBold))
            Caption(t("Its channels, favorites and history on this device are removed."))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionButton(t("Delete"), {
                    confirm = null
                    deleting = deleting + pending.id
                    // On the app's scope: leaving Settings right away must not stop a delete halfway.
                    graph.appScope.launch {
                        try {
                            graph.player.stop()
                            graph.playlists.delete(pending.id)
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            app.dayiplayer.data.EventLog.note("Playlist", "${pending.id} delete failed: ${e.message ?: e.javaClass.simpleName}")
                        } finally {
                            deleting = deleting - pending.id
                        }
                        graph.settings.update { it.copy(pin = it.pin.copy(lockedPlaylists = it.pin.lockedPlaylists - pending.id.toString())) }
                        val remaining = graph.db.playlists().all()
                        if (remaining.isEmpty()) {
                            graph.settings.update { it.copy(activePlaylistId = null, lastChannelKey = null, lastGroup = null) }
                            nav.replaceAll(Screen.Welcome)
                        } else if (settings.activePlaylistId == pending.id) {
                            val next = remaining.firstOrNull { p -> p.enabled } ?: remaining.first().also { graph.playlists.setEnabled(it.id, true) }
                            graph.settings.update { it.copy(activePlaylistId = next.id, lastChannelKey = null, lastGroup = null) }
                        }
                    }
                }, Modifier.focusRequester(first), primary = true, tag = "confirm_delete")
                ActionButton(t("Cancel"), { confirm = null })
            }
        }
        return
    }

    SectionColumn {
        // Your playlists first: most come here to manage them; the options follow, grouped.
        // The same player model the Live screen uses: switching here plays the new playlist there.
        val player: app.dayiplayer.ui.player.PlayerViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = app.dayiplayer.ui.player.PlayerViewModel.factory(graph))
        // The streams this app has open on each account: the panel's count can lag behind them.
        val ownStreams = rememberOwnStreams(graph, playlists)
        playlists.filter { it.id !in deleting }.forEachIndexed { i, p ->
            // Keyed: after Move up / down the focused button travels with its playlist.
            androidx.compose.runtime.key(p.id) {
                PlaylistCard(i, p, ownStreams = ownStreams[p.accountKey] ?: 0, active = p.id == settings.activePlaylistId, movable = playlists.size > 1,
                    others = playlists.filter { it.id != p.id && it.enabled && it.id !in deleting }, onDelete = { confirm = p }, onUse = { player.switchPlaylist(p.id); nav.replaceAll(Screen.Player) })
            }
        }
        if (playlists.any { !it.enabled }) Caption(t("A playlist that is off stays saved: its channels, movies, series and guide are not shown or updated until you turn it on."))
        if (playlists.size > 1) {
            var updatingAll by remember { mutableStateOf(false) }
            NavRow(if (updatingAll) t("Updating…") else t("Update all playlists"), {
                if (!updatingAll) {
                    updatingAll = true
                    graph.appScope.launch { graph.playlists.syncAll(); updatingAll = false }
                }
            }, tag = "playlist_update_all")
        }
        // Rows, not a line of buttons: Down walks through them like the settings (design A); same words as the welcome screen.
        Heading(t("Add another playlist"))
        NavRow(t("M3U link"), { nav.push(Screen.AddPlaylist(PlaylistType.M3U_URL)) }, tag = "add_m3u", caption = t("Paste a playlist web address"), icon = Icons.Rounded.Link)
        NavRow(t("Xtream Codes"), { nav.push(Screen.AddPlaylist(PlaylistType.XTREAM)) }, tag = "add_xtream", caption = t("Server, username and password"), icon = Icons.Rounded.Key)
        NavRow(t("Stalker portal"), { nav.push(Screen.AddPlaylist(PlaylistType.STALKER)) }, tag = "add_stalker", caption = t("Portal address and MAC"))
        NavRow(t("Local file"), { nav.push(Screen.AddPlaylist(PlaylistType.M3U_FILE)) }, tag = "add_file", caption = t("An .m3u file on this device"), icon = Icons.Rounded.FolderOpen)
        // Organise from your phone (0.7.4): the page is served only while this panel is open.
        val active = settings.activePlaylistId
        if (active != null) {
            var organising by remember { mutableStateOf(false) }
            NavRow(
                if (organising) t("Stop organising from your phone") else t("Organise from your phone"), { organising = !organising }, tag = "setting_organise_phone",
                caption = t("Hide, rename and move groups and channels from a phone on the same Wi-Fi, or copy this TV's setup to another TV."),
            )
            if (organising) {
                val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
                val organiser = remember(active) {
                    app.dayiplayer.data.PhoneOrganiser(
                        graph.channels, active,
                        backup = { app.dayiplayer.data.backup.Backup(graph.db, graph.settings, BuildConfig.VERSION_NAME).toJson() },
                        restore = { json ->
                            require(org.json.JSONObject(json).optString("app") in app.dayiplayer.APP_NAMES) { "Not a ${app.dayiplayer.APP_NAME} backup" }
                            graph.appScope.launch {
                                restoreJson(graph, json)
                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { activity?.recreate() }
                            }
                        },
                        addGuide = { url -> graph.playlists.addEpgSource(url) },
                    )
                }
                // On a TV the panel opened below the screen, and Down had nothing to move to (Reddit, Tokyotree, 5 Dec 2026):
                // it scrolls into view, again as it grows (the code shows once its server is up).
                val inView = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
                var panelHeight by remember { mutableIntStateOf(0) }
                LaunchedEffect(panelHeight) { if (panelHeight > 0) inView.bringIntoView() }
                app.dayiplayer.ui.components.PhonePanel(
                    app.dayiplayer.data.PhoneLink.Form.ORGANISE, onReceive = {},
                    Modifier.fillMaxWidth().bringIntoViewRequester(inView).onSizeChanged { panelHeight = it.height },
                    onAsk = organiser::answer,
                )
            }
        }
        Heading(t("Updates"))
        ValueRow(t("Update playlists"), settings.playlistUpdate.label, "setting_playlist_update") {
            val next = app.dayiplayer.data.PlaylistUpdate.entries.after(settings.playlistUpdate)
            scope.launch { graph.settings.update { it.copy(playlistUpdate = next) } }
            graph.appScope.launch(kotlinx.coroutines.Dispatchers.IO) { SyncScheduler.schedulePeriodic(context, settings.updateIntervalHours, next.hours) }
        }
        ToggleRow(t("Update a playlist when switching to it"), settings.updateOnSwitch, { scope.launch { graph.settings.update { it.copy(updateOnSwitch = !it.updateOnSwitch) } } }, tag = "setting_update_on_switch")
        ToggleRow(t("Don't load hidden groups"), settings.skipHiddenGroups, {
            scope.launch {
                graph.settings.update { it.copy(skipHiddenGroups = !it.skipHiddenGroups) }
                graph.appScope.launch { graph.playlists.syncAll() } // the change shows after a reload
            }
        }, tag = "setting_skip_hidden", caption = t("Hidden groups are left out when a playlist loads, guide included: much faster with very big playlists. Showing a group again reloads the playlist."))
    }
}

/** Content → Channels and favorites: names, order and numbers. */
@Composable
internal fun ChannelsPage() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    SectionColumn {
        ToggleRow(t("Tidier channel names"), settings.plainChannelNames, {
            val on = !settings.plainChannelNames
            scope.launch { graph.settings.update { it.copy(plainChannelNames = on) }; graph.playlists.applyPlainNames(on) }
        }, tag = "setting_plain_names", caption = t("Styled letters such as ⓋⒾⓅ or ᴿᴬᵂ become plain, symbols go, and rows like \"##### UK SPORTS #####\" that only separate the list are hidden."))
        ToggleRow(t("Show HD, FHD and 4K copies as one channel"), settings.mergeQualities, { scope.launch { graph.settings.update { it.copy(mergeQualities = !it.mergeQualities) } } }, tag = "setting_merge_qualities", caption = t("Copies of a channel in the same group become one row. The best one plays, the next takes over if it fails, and the player's Sources option picks another."))
        ValueRow(t("Sort channels"), settings.channelSort.label, "setting_channel_sort") {
            scope.launch { graph.settings.update { it.copy(channelSort = ChannelSort.entries.after(it.channelSort)) } }
        }
        ValueRow(t("Open a playlist on"), settings.openPlaylistOn.label, "setting_open_on") {
            scope.launch { graph.settings.update { it.copy(openPlaylistOn = OpenOn.entries.after(it.openPlaylistOn)) } }
        }
        ToggleRow(t("Number every group 1, 2, 3…"), settings.numberEachGroup, { scope.launch { graph.settings.update { it.copy(numberEachGroup = !it.numberEachGroup) } } }, tag = "setting_number_each_group", caption = t("Each group counts its channels from 1, and the number keys pick from the group you are in. All channels keeps the playlist's numbers."))
        ToggleRow(t("Give a channel's repeats one number"), settings.oneNumberForRepeats, { scope.launch { graph.settings.update { it.copy(oneNumberForRepeats = !it.oneNumberForRepeats) } } }, tag = "setting_one_number_repeats")
        // Favorites (Reddit, r/Dayi Player): their own sort, and numbers 1, 2, 3… for the remote's number keys.
        Heading(t("Favorites"))
        ValueRow(t("Sort favorites"), settings.favoritesSort.label, "setting_favorites_sort") {
            scope.launch { graph.settings.update { it.copy(favoritesSort = listOf(ChannelSort.MANUAL, ChannelSort.NAME, ChannelSort.NUMBER).after(it.favoritesSort)) } }
        }
        ToggleRow(t("Number favorites 1, 2, 3…"), settings.numberFavorites, { scope.launch { graph.settings.update { it.copy(numberFavorites = !it.numberFavorites) } } }, tag = "setting_number_favorites", caption = t("In Favorites the list counts from 1, and the number keys pick from it."))
    }
}

private const val ACCOUNT_REFRESH_MS = 10_000L

/**
 * Connections shown for an account: the panel's count, but never less than the streams this app has open on it
 * (some panels count late, or not at all while it plays).
 */
internal fun connectionsInUse(panel: Int?, own: Int): Int = maxOf(panel ?: 0, own)

/** Streams this app has open, by account: what is playing (e.g. behind Settings) and the running recordings. */
@Composable
private fun rememberOwnStreams(graph: app.dayiplayer.AppGraph, playlists: List<PlaylistEntity>): Map<String, Int> {
    val current by graph.player.current.collectAsStateWithLifecycle()
    val from by graph.player.playingFrom.collectAsStateWithLifecycle()
    // The player exists once a channel was tuned; asking for it before would create it.
    val playing = current != null && remember(graph) {
        graph.player.engine.state.map { it.channelKey != null && it.error == null }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(false).value
    val recording by remember(graph) { graph.db.recordings().observeActive() }.collectAsStateWithLifecycle(emptyList())
    val now = System.currentTimeMillis()
    val ids = recording.filter { it.status == RecordingStatus.RECORDING && it.stopMs > now }.map { it.playlistId } +
        listOfNotNull(if (playing) from?.playlist?.id ?: current?.playlistId else null)
    return ids.mapNotNull { id -> playlists.firstOrNull { it.id == id }?.accountKey }.groupingBy { it }.eachCount()
}

/** The PIN pad in its own window over Settings: inside the scrolling list of settings it would be cut to the list. */
@Composable
private fun PinWindow(title: String, onPin: (String) -> Boolean, onCancel: () -> Unit) = androidx.compose.ui.window.Dialog(
    onCancel, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
) {
    androidx.compose.runtime.CompositionLocalProvider(app.dayiplayer.ui.components.LocalRowLeft provides null) { app.dayiplayer.ui.components.PinDialog(title, onPin, onCancel) }
}

@Composable
private fun PlaylistCard(index: Int, p: PlaylistEntity, ownStreams: Int, active: Boolean, movable: Boolean, others: List<PlaylistEntity>, onDelete: () -> Unit, onUse: () -> Unit) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    var channels by remember(p.id) { mutableStateOf<Int?>(null) }
    var account by remember(p.id) { mutableStateOf<XtreamAccount?>(null) }
    var panelCount by remember(p.id) { mutableStateOf<Int?>(null) }
    var syncing by remember(p.id) { mutableStateOf(false) }
    var namesEditor by remember(p.id) { mutableStateOf(false) }
    // Choose countries (an imd-tv idea, 0.7.4): offered when the groups name two countries or more.
    var choosingCountries by remember { mutableStateOf(false) }
    // Read again each time the list opens: films and series load after the channels, and the choice changes what is hidden.
    val countries by produceState(emptyMap<String, CountryGroups>(), p.id, p.lastSyncAt, choosingCountries) {
        value = countryGroups(graph, p.id)
    }
    // Its own window over the whole screen: drawn here, inside the scrolling list of settings, the sheet showed only its
    // title and none of the countries.
    if (choosingCountries) androidx.compose.ui.window.Dialog(
        { choosingCountries = false },
        androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(app.dayiplayer.ui.components.LocalRowLeft provides null) { CountriesDialog(p.id, countries) { choosingCountries = false } }
    }
    // The rows used now and then fold away.
    var more by rememberSaveable(p.id) { mutableStateOf(false) }
    // Lock with the PIN: what changes this playlist asks for the PIN first ([pinThen] runs once it is right).
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    val unlocked by graph.player.unlocked.collectAsStateWithLifecycle()
    val locked = Parental.playlistLocked(settings, p.id)
    var pinThen by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun guarded(then: () -> Unit) { if (locked && !unlocked) pinThen = then else then() }
    fun setLocked(lock: Boolean, pinHash: String? = null) = graph.appScope.launch {
        val id = p.id.toString()
        graph.settings.update { it.copy(pinHash = pinHash ?: it.pinHash, pin = it.pin.copy(lockedPlaylists = if (lock) it.pin.lockedPlaylists + id else it.pin.lockedPlaylists - id)) }
    }
    pinThen?.let { then ->
        PinWindow(t("This playlist is locked. Enter the PIN"), { pin -> Parental.matches(settings, pin).also { if (it) { graph.player.unlock(); pinThen = null; then() } } }) { pinThen = null }
    }
    // No PIN yet: it is chosen here. "" = asking for the first time, else the PIN to enter again.
    var newPin by remember { mutableStateOf<String?>(null) }
    var pinNote by remember { mutableStateOf<String?>(null) }
    newPin?.let { firstPin ->
        if (firstPin.isEmpty()) PinWindow(t("Choose a 4-digit PIN"), { pin -> newPin = pin; true }) { newPin = null }
        else PinWindow(t("Enter the same PIN again"), { pin ->
            if (pin == firstPin) {
                setLocked(true, Parental.hash(pin))
                graph.player.unlock()
                pinNote = t("PIN saved")
            } else {
                pinNote = t("The PINs didn't match. Try again.")
            }
            newPin = null
            true
        }) { newPin = null }
    }
    // What to load (an imd-tv idea, 0.7.4): only accounts with films and series offer it.
    var loadChoices by remember { mutableStateOf(false) }
    val hasLibrary = remember(p) { p.type == app.dayiplayer.data.db.PlaylistType.STALKER || runCatching { app.dayiplayer.data.LibraryRepository.libraryCreds(p) }.getOrNull() != null }
    fun setLoad(live: Boolean = p.loadLive, movies: Boolean = p.loadMovies, series: Boolean = p.loadSeries) = graph.appScope.launch {
        graph.playlists.setLoad(p.id, live, movies, series)
        graph.playlists.sync(p.id).collect { }
    }
    var prefixes by remember(p.id, p.namePrefixes) { mutableStateOf(p.namePrefixes.orEmpty()) }
    var suffixes by remember(p.id, p.nameSuffixes) { mutableStateOf(p.nameSuffixes.orEmpty()) }
    LaunchedEffect(p.id, p.lastSyncAt) { channels = graph.playlists.channelCount(p.id) }
    // The panel is asked again while the page is on screen (connections change), and at once when a stream of this account starts or stops.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(p.id, p.lastSyncAt, ownStreams, lifecycle) {
        if (p.type != PlaylistType.XTREAM && p.type != PlaylistType.M3U_URL) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                // A panel that didn't answer leaves the last answer on screen.
                graph.playlists.xtreamAccount(p.id)?.let { account = it }
                graph.playlists.panelConnections(p.id)?.let { panelCount = it }
                kotlinx.coroutines.delay(ACCOUNT_REFRESH_MS)
            }
        }
    }
    val typeIcon = when (p.type) {
        PlaylistType.M3U_URL -> Icons.Rounded.Link
        PlaylistType.M3U_FILE -> Icons.Rounded.FolderOpen
        PlaylistType.XTREAM -> Icons.Rounded.Dns
        PlaylistType.STALKER -> Icons.Rounded.Router
    }
    // Off without deleting. The list in use hands over to another one that is on (one without a PIN first), so
    // nothing of it stays on the screen or playing.
    fun setOn(on: Boolean) = graph.appScope.launch {
        graph.playlists.setEnabled(p.id, on)
        if (on) return@launch
        if (graph.player.current.value?.playlistId == p.id) graph.player.stop()
        if (!active) return@launch
        val next = others.firstOrNull { !Parental.playlistLocked(settings, it.id) } ?: others.firstOrNull() ?: return@launch
        graph.settings.update { it.copy(activePlaylistId = next.id, lastChannelKey = null, lastGroup = null) }
    }
    // Design A: the playlist is one panel of rows in the Settings list (they group by themselves): what it is first,
    // then each action as a row with a › that Down reaches, instead of a block of small buttons.
    // Over a see-through theme no panel is drawn behind the rows: the card's top gets its own, with the rows' edges.
    val glass = app.dayiplayer.ui.theme.ThemeState.palette.backdrop != null
    Column(
        Modifier.fillMaxWidth().layoutId(GroupedRow)
            .then(if (glass) Modifier.background(Tokens.Cell, Tokens.RowShape).glassEdge(Tokens.RowShape) else Modifier)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(48.dp).background(Tokens.BrandGradient, CircleShape), contentAlignment = Alignment.Center) {
                Icon(typeIcon, contentDescription = null, tint = Tokens.Text, modifier = Modifier.size(24.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(p.name, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold))
                    if (active) Text(t("Active"), style = TextStyle(color = Tokens.Background, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Bold), modifier = Modifier.background(Tokens.Cyan, Tokens.PillShape).padding(horizontal = 10.dp, vertical = 2.dp))
                    if (!p.enabled) Text(t("Off"), style = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Bold), modifier = Modifier.background(Tokens.TextSecondary.copy(alpha = 0.35f), Tokens.PillShape).padding(horizontal = 10.dp, vertical = 2.dp).testTag("playlist_off_$index"))
                }
                Text(
                    when (p.type) {
                        PlaylistType.M3U_URL -> t("M3U link")
                        PlaylistType.M3U_FILE -> t("Local file")
                        PlaylistType.XTREAM -> t("Xtream Codes")
                        PlaylistType.STALKER -> t("Stalker portal")
                    },
                    style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize),
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            channels?.let { InfoChip(Icons.Rounded.LiveTv, "$it") }
            p.lastSyncAt?.let { InfoChip(Icons.Rounded.Sync, DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, app.dayiplayer.ui.I18n.locale).format(Date(it))) }
            account?.let { a ->
                a.status?.let { InfoChip(Icons.Rounded.VerifiedUser, it, if (it.equals("Active", ignoreCase = true)) Tokens.Cyan else Tokens.Danger) }
                a.expiresAtMs?.let { exp ->
                    val days = ((exp - System.currentTimeMillis()) / 86_400_000L).coerceAtLeast(0)
                    InfoChip(Icons.Rounded.Event, tf("Expires %s", app.dayiplayer.ui.mediumDate(exp)) + "  ·  $days d", if (days < 7) Tokens.Danger else Tokens.TextSecondary)
                }
                a.maxConnections?.let { InfoChip(Icons.Rounded.Devices, "${connectionsInUse(listOfNotNull(a.activeConnections, panelCount).maxOrNull(), ownStreams)}/$it") }
            }
        }
        p.lastError?.let { Text(it, style = TextStyle(color = Tokens.Danger, fontSize = Tokens.CaptionSize)) }
    }
    if (!active && p.enabled) NavRow(t("Use this playlist"), onUse, tag = "playlist_use_$index", icon = Icons.Rounded.PlayArrow)
    if (p.enabled) NavRow(if (syncing) t("Updating…") else t("Update now"), {
        if (!syncing) {
            syncing = true
            graph.appScope.launch {
                graph.playlists.sync(p.id).collect { }
                syncing = false
            }
        }
    }, tag = "playlist_refresh_$index", icon = Icons.Rounded.Refresh)
    // In sight, not folded away. The only list that is on cannot be turned off: there would be nothing to watch.
    if (!p.enabled || others.isNotEmpty()) ToggleRow(
        t("Playlist on"), p.enabled, { guarded { setOn(!p.enabled) } }, tag = "playlist_enabled_$index", icon = Icons.Rounded.PowerSettingsNew,
        caption = t("Turn it off to hide its channels, movies and series without deleting it."),
    )
    NavRow(if (more) t("Fewer choices") else t("More choices"), { more = !more }, tag = "playlist_more_$index", icon = if (more) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore)
    if (!more) {
        Box(Modifier) // ends this playlist's panel: the next playlist gets its own
        return
    }
    NavRow(t("Edit"), { nav.push(Screen.AddPlaylist(p.type, editId = p.id)) }, tag = "playlist_edit_$index", icon = Icons.Rounded.Edit)
    NavRow(t("Names editor"), { guarded { namesEditor = !namesEditor } }, tag = "playlist_names_$index", icon = Icons.Rounded.TextFields)
    if (namesEditor) {
        Caption(t("Remove these from the start and end of channel names, separated by commas — for example \"UK:, IN |\" and \"| FHD, HEVC\"."))
        TvTextField(t("Prefixes to remove"), prefixes, { prefixes = it }, tag = "names_prefixes_$index")
        TvTextField(t("Suffixes to remove"), suffixes, { suffixes = it }, tag = "names_suffixes_$index")
        ActionButton(t("Apply"), {
            namesEditor = false
            scope.launch { graph.playlists.setNameEditor(p.id, prefixes, suffixes) }
        }, primary = true, tag = "names_apply_$index")
    }
    if (hasLibrary) {
        NavRow(
            t("What to load"), { guarded { loadChoices = !loadChoices } }, tag = "playlist_load_$index", icon = Icons.Rounded.Tune,
            caption = if (loadChoices) t("Turn off what you don't watch from this account: it loads faster and uses less storage. The playlist updates now.") else null,
        )
        if (loadChoices) {
            ToggleRow(t("Live TV"), p.loadLive, { setLoad(live = !p.loadLive) }, tag = "playlist_load_live_$index")
            ToggleRow(t("Movies"), p.loadMovies, { setLoad(movies = !p.loadMovies) }, tag = "playlist_load_movies_$index")
            ToggleRow(t("Series"), p.loadSeries, { setLoad(series = !p.loadSeries) }, tag = "playlist_load_series_$index")
        }
    }
    if (countries.size > 1) NavRow(t("Choose countries"), { guarded { choosingCountries = true } }, tag = "playlist_countries_$index", icon = Icons.Rounded.Public)
    ToggleRow(
        t("Lock with the PIN"), locked,
        {
            when {
                settings.pinHash == null -> newPin = ""
                locked -> guarded { setLocked(false) }
                else -> setLocked(true)
            }
        },
        tag = "playlist_lock_$index", icon = Icons.Rounded.Lock,
        caption = if (settings.pinHash == null) t("You choose a PIN first. Then switching to this playlist, playing its channels and changing it here ask for the PIN.")
        else t("Switching to this playlist, playing its channels and changing it here ask for the PIN."),
    )
    pinNote?.let { Caption(it) }
    if (movable) {
        // Always shown (a no-op at the ends) so the focused row never vanishes on TV.
        NavRow(t("Move up"), { scope.launch { graph.playlists.move(p.id, up = true) } }, tag = "playlist_up_$index", icon = Icons.Rounded.ArrowUpward)
        NavRow(t("Move down"), { scope.launch { graph.playlists.move(p.id, up = false) } }, tag = "playlist_down_$index", icon = Icons.Rounded.ArrowDownward)
    }
    NavRow(t("Delete"), { guarded(onDelete) }, tag = "playlist_delete_$index", icon = Icons.Rounded.Delete, danger = true)
    Box(Modifier) // ends this playlist's panel: the next playlist gets its own
}
