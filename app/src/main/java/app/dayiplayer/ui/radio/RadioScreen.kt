package app.dayiplayer.ui.radio

import androidx.compose.ui.input.key.key
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextStyle
import app.dayiplayer.ui.components.NameText
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.tv.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.ui.components.Text
import app.dayiplayer.core.radio.RadioBrowser
import app.dayiplayer.core.radio.RadioDetector
import app.dayiplayer.core.radio.RadioStation
import app.dayiplayer.data.radio.RadioBrowserClient
import androidx.compose.ui.text.input.KeyboardType
import app.dayiplayer.ui.components.TvTextField
import app.dayiplayer.data.Category
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.components.ChannelLogo
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens
import app.dayiplayer.ui.theme.pageBackground
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The radio stations of the playlists (found by name, group and link) and a rhythm-driven visualiser while one plays. */
@Composable
fun RadioScreen() {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    // Full screen: only the visualiser, the radio keeps playing. Any key press or touch brings the list and controls back.
    var full by remember { mutableStateOf(false) }
    val fullFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val fullButton = remember { androidx.compose.ui.focus.FocusRequester() }
    // Full-screen Scenery: up/down step through the scenes like Next/Previous.
    val steps = remember { kotlinx.coroutines.flow.MutableSharedFlow<Boolean>(extraBufferCapacity = 1) }
    BackHandler(enabled = full || !app.dayiplayer.ui.TopBarState.present) { if (full) full = false else nav.leave() }
    androidx.compose.runtime.DisposableEffect(full) {
        app.dayiplayer.ui.phone.radioFullScreen = full
        onDispose { app.dayiplayer.ui.phone.radioFullScreen = false }
    }
    var wasFull by remember { mutableStateOf(false) }
    LaunchedEffect(full) {
        if (full) { wasFull = true; runCatching { fullFocus.requestFocus() } } else if (wasFull) { kotlinx.coroutines.delay(100); runCatching { fullButton.requestFocus() } }
    }
    var stations by remember { mutableStateOf<List<ChannelEntity>?>(null) }
    val current by graph.player.current.collectAsStateWithLifecycle()
    // -1 = none: with the background video on, only the video shows until a visualiser (or Scenery) is switched on.
    var effect by remember { mutableIntStateOf(-1) }
    // Second tab: the radio-browser.info directory (country, search words, page by page).
    var tab by remember { mutableIntStateOf(0) }
    var country by remember { mutableStateOf("TR") }
    var query by remember { mutableStateOf("") }
    var browser by remember { mutableStateOf<List<RadioStation>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    val client = remember { RadioBrowserClient(graph.http) }
    suspend fun load(reset: Boolean) {
        loading = true; failed = false
        val offset = if (reset) 0 else browser.size
        client.search(country, query, "", offset)
            .onSuccess { page -> browser = if (reset) page else browser + page.filter { n -> browser.none { it.uuid == n.uuid } }; more = page.size >= RadioBrowser.PAGE }
            .onFailure { failed = true; if (reset) browser = emptyList(); more = false }
        loading = false
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(tab, country) {
        if (tab == 1) { kotlinx.coroutines.delay(100); load(true) }
    }

    LaunchedEffect(Unit) {
        val pid = graph.settings.settings.first().activePlaylistId
        if (pid == null) tab = 1 // no playlist ("Set up later"): straight to Radio Browser
        val all = if (pid == null) emptyList() else graph.channels.list(pid, Category.All)
        // Off the main thread: a big playlist takes seconds to go through (a freeze, reports 89 and 90).
        stations = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            all.filter { RadioDetector.isRadio(it.name, it.groupName, it.streamUrl) }
        }
    }

    // Silent background video while a radio station plays: not on Scenery (it is its own picture), only with the screen in
    // front (the player is released when it isn't), and only if the setting is on.
    val engineState by graph.player.engine.state.collectAsStateWithLifecycle()
    val bgSetting by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val lifecycleState by lifecycleOwner.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    // With the setting on, each visualiser button is a toggle: pressing the one that is on turns it off, leaving the video alone.
    val videoMode = bgSetting.radioBackgroundVideo
    // Without the background video one visualiser shows from the start; pressing the one that is on switches it off (visOff), as with the video.
    var visOff by remember { mutableStateOf(false) }
    val shownEffect = if (!videoMode && effect < 0 && !visOff) 0 else effect
    var videoSkip by remember { mutableIntStateOf(0) }
    // The search field and the country list are folded behind their buttons, to leave the room to the stations.
    var searching by remember { mutableStateOf(false) }
    var focusSearch by remember { mutableStateOf(false) }
    val searchFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    var choosingCountry by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().pageBackground()) {
    // A narrow screen (a phone upright): the player is a small card above the stations, and has its own full screen
    // with the pictures and all the buttons.
    val narrow = maxWidth < 700.dp
    val compact = !full && narrow
    // The card draws no scenery, so there the background video may run with Scenery chosen too.
    val bgVideo = videoMode && engineState.isPlaying && current != null &&
        (compact || shownEffect != app.dayiplayer.ui.radio.calm.SCENERY_MODE) && lifecycleState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
    if (bgVideo) app.dayiplayer.ui.radio.bgvideo.RadioBackgroundVideo(current?.let { "${it.playlistId}:${it.stableKey}" }, videoSkip)
    val listPane: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            if (!narrow) Text(t("Radio"), color = Tokens.Text, fontSize = 28.sp)
            // One row: where the stations come from, and for the directory its country and search.
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp, top = if (narrow) 0.dp else 8.dp),
            ) {
                listOf(t("My playlist"), "Radio Browser").forEachIndexed { i, n ->
                    FocusSurface(onClick = { tab = i }, modifier = Modifier.weight(1f, fill = false), container = if (i == tab) Tokens.Selected else Tokens.Cell) {
                        Text(n, color = Tokens.Text, fontSize = 13.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp))
                    }
                }
                if (tab == 1) {
                    androidx.compose.foundation.layout.Spacer(Modifier.weight(0.01f))
                    FocusSurface(onClick = { choosingCountry = true }, modifier = Modifier.testTag("radio_country")) {
                        Row(Modifier.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(country.ifEmpty { t("All") }, color = Tokens.Text, fontSize = 13.sp, maxLines = 1)
                            Icon(Icons.Rounded.ArrowDropDown, null, tint = Tokens.Text, modifier = Modifier.size(20.dp))
                        }
                    }
                    FocusSurface(
                        onClick = {
                            // Closing it drops the words that were searched.
                            if (searching || query.isNotEmpty()) {
                                searching = false
                                if (query.isNotEmpty()) { query = ""; scope.launch { load(true) } }
                            } else { searching = true; focusSearch = true }
                        },
                        modifier = Modifier.testTag("radio_search_toggle"),
                        container = if (searching || query.isNotEmpty()) Tokens.Selected else Tokens.Cell,
                    ) {
                        Icon(Icons.Rounded.Search, t("Search stations"), tint = Tokens.Text, modifier = Modifier.padding(6.dp).size(22.dp))
                    }
                }
            }
            if (tab == 1 && (searching || query.isNotEmpty())) {
                TvTextField(
                    "", query, { query = it }, Modifier.fillMaxWidth().focusRequester(searchFocus), tag = "radio_search",
                    hint = t("Search stations"), keyboardType = KeyboardType.Text, imeAction = androidx.compose.ui.text.input.ImeAction.Search,
                    onSearch = { scope.launch { load(true) } }, clearable = true,
                )
                androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
                LaunchedEffect(focusSearch) {
                    if (focusSearch) { app.dayiplayer.ui.player.focusSoon(searchFocus); focusSearch = false }
                }
            }
            // The count is left out on a narrow screen; what is wrong or still loading is always said.
            val status = if (tab == 0) {
                val found = stations
                when {
                    found == null -> t("Looking for radio stations…")
                    found.isEmpty() -> t("No radio stations found in this playlist.")
                    else -> if (narrow) null else "${found.size} " + t("stations")
                }
            } else when {
                loading && browser.isEmpty() -> t("Loading…")
                failed -> t("Couldn't reach radio-browser.info")
                else -> if (narrow && browser.isNotEmpty()) null else "${browser.size} " + t("stations")
            }
            if (status != null) Text(status, color = Tokens.TextSecondary, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
            if (tab == 0) {
                LazyColumn(Modifier.testTag("radio_list"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(stations.orEmpty(), key = { it.id }) { c -> StationRow(c, c.stableKey == current?.stableKey && c.playlistId == current?.playlistId) { graph.player.tune(c, null) } }
                }
            } else {
                LazyColumn(Modifier.testTag("radio_list"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(browser, key = { it.uuid }) { st ->
                        val c = remember(st.uuid) { RadioBrowserClient.asChannel(st) }
                        StationRow(c, c.stableKey == current?.stableKey) { graph.player.tune(c, null) }
                    }
                    if (more) item(key = "more") {
                        FocusSurface(onClick = { if (!loading) scope.launch { load(false) } }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (loading) t("Loading…") else t("Load more"), color = Tokens.Text, fontSize = 15.sp, modifier = Modifier.padding(12.dp))
                        }
                    }
                }
            }
        }
    }
    // The station that was on last, so that Play can bring it back after Stop.
    var last by remember { mutableStateOf<ChannelEntity?>(null) }
    val onAir = current?.takeIf { RadioDetector.isRadio(it.name, it.groupName, it.streamUrl) || it.playlistId == -1L }
    LaunchedEffect(onAir) { if (onAir != null) last = onAir }
    // Previous (-1) or next (1) station in the list it is in (else in the list shown), round at both ends.
    fun skip(step: Int) {
        val at = onAir ?: last ?: return
        val mine = stations.orEmpty()
        val found = browser.map { RadioBrowserClient.asChannel(it) }
        fun List<ChannelEntity>.place() = indexOfFirst { it.stableKey == at.stableKey && it.playlistId == at.playlistId }
        val list = when {
            mine.place() >= 0 -> mine
            found.place() >= 0 -> found
            tab == 0 -> mine
            else -> found
        }
        if (list.isNotEmpty()) graph.player.tune(list[if (list.place() < 0) 0 else (list.place() + step).mod(list.size)], null)
    }
    val station = onAir
    // The song the station names (its ICY title); nothing when it sends none or only its own name.
    val song = if (station != null) app.dayiplayer.player.songOf(engineState.song, station.name) else null
    // The cover of that song (iTunes), when the setting is on.
    val coverClient = graph.covers
    var cover by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(song, bgSetting.radioCovers) {
        cover = null
        if (song != null && bgSetting.radioCovers) cover = coverClient.find(song)
    }
    // No song: said plainly, so that the empty line doesn't look like a fault. (Why is in the log.)
    val songLine = song ?: if (station != null && engineState.isPlaying && engineState.songInfo != null) t("No song information") else null
    val stationName: @Composable (Float) -> Unit = { size ->
        app.dayiplayer.ui.components.MarkedName((station ?: last)?.playlistId) { m ->
            NameText((station ?: last)?.name ?: t("Pick a station"), twoLines = false, scroll = true, modifier = m, style = TextStyle(color = Tokens.Text, fontSize = size.sp))
        }
    }
    val playing = station != null && !engineState.isPaused
    val playPause = { if (station != null) graph.player.engine.togglePause() else last?.let { graph.player.tune(it, null) }; Unit }
    val transport: @Composable () -> Unit = {
        if ((station ?: last) != null) Row(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        ) {
            TransportButton(Icons.Rounded.SkipPrevious, t("Previous channel"), "radio_previous") { skip(-1) }
            TransportButton(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) t("Pause") else t("Play"), "radio_play_pause", onClick = playPause)
            TransportButton(Icons.Rounded.Stop, t("Stop"), "radio_stop") { if (station != null) graph.player.stop() }
            TransportButton(Icons.Rounded.SkipNext, t("Next channel"), "radio_next") { skip(1) }
        }
    }
    val visualisers: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState())) {
            // On Scenery the button sits beside Pin, over the picture.
            if (!full && effect != app.dayiplayer.ui.radio.calm.SCENERY_MODE) FocusSurface(onClick = { full = true }, modifier = Modifier.focusRequester(fullButton)) {
                Text("⛶  " + t("Full screen"), color = Tokens.Text, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
            }
            app.dayiplayer.ui.radio.calm.CALM_MODES.forEachIndexed { i, n ->
                FocusSurface(onClick = { if (i == shownEffect) { effect = -1; visOff = true } else { effect = i; visOff = false } }, container = if (i == shownEffect) Tokens.Selected else Tokens.Cell) {
                    Text(t(n), color = Tokens.Text, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                }
            }
        }
    }
    // The picture: the cover, the visualiser or the scenery. [bare] is the wide screen's full screen, without any controls.
    val stage: @Composable (Modifier, Boolean) -> Unit = { m, bare ->
        val scenery = effect == app.dayiplayer.ui.radio.calm.SCENERY_MODE
        // Plain visualiser screen: the big cover (the station's logo when the song has none) over a blurred copy of itself, as in Dayı Radyo.
        val art = cover ?: station?.logoUrl
        val panel = !bare && !scenery && !bgVideo && station != null && art != null
        Box(m.then(if (panel) Modifier.clip(RoundedCornerShape(16.dp)) else Modifier)) {
            if (panel) {
                app.dayiplayer.ui.components.RemoteImage(art, Modifier.fillMaxSize().blur(48.dp).alpha(0.7f))
                Box(Modifier.fillMaxSize().background(Color(0x99000000)))
            }
            if (scenery) {
                val saved by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
                app.dayiplayer.ui.radio.scenery.SceneryVisualizer(saved.sceneryUrls, saved.pixabayKey, saved.pexelsKey, saved.sceneryKeywords ?: app.dayiplayer.core.scenery.Pexels.defaultKeywords, saved.sceneryMedia, Modifier.fillMaxSize(), controls = !bare,
                    onFullScreen = if (full) null else ({ full = true }), fullScreenFocus = fullButton, steps = steps)
            } else if (shownEffect >= 0) app.dayiplayer.ui.radio.calm.CalmVisualizer(shownEffect, Modifier.fillMaxSize(), transparent = bgVideo || panel)
            if (panel) androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                val side = minOf(maxWidth, maxHeight)
                app.dayiplayer.ui.components.RemoteImage(art, Modifier.size(side).clip(RoundedCornerShape(12.dp)).background(Color(0x33FFFFFF)))
            }
            // A small card in the corner (also full screen): the cover, the song and the station, never the whole picture.
            if (!panel && song != null && (cover != null || bare)) NowPlayingCard(song, station?.name, cover, Modifier.align(Alignment.BottomStart).padding(16.dp))
        }
    }
    val nowPane: @Composable (Modifier) -> Unit = { m ->
        Column(m, verticalArrangement = Arrangement.spacedBy(if (full) 0.dp else 14.dp)) {
            if (!full) {
                stationName(22f)
                if (songLine != null) Text(songLine, color = Tokens.TextSecondary, fontSize = if (song != null) 16.sp else 13.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            stage(Modifier.weight(1f).fillMaxWidth(), full)
            if (!full) {
                transport()
                visualisers()
            }
        }
    }
    // The narrow screen's player: the station and its main buttons in one card; Stop and the pictures are in its full screen.
    val card: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().background(Tokens.Cell, RoundedCornerShape(16.dp)).padding(8.dp).testTag("radio_card"),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val shown = station ?: last
            if (cover != null) app.dayiplayer.ui.components.RemoteImage(cover, Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)))
            else if (shown != null) ChannelLogo(shown, 48.dp)
            Column(Modifier.weight(1f)) {
                stationName(16f)
                if (songLine != null) NameText(songLine, twoLines = false, scroll = true, style = TextStyle(color = Tokens.TextSecondary, fontSize = 12.sp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (shown != null) {
                    CardButton(Icons.Rounded.SkipPrevious, t("Previous channel"), "radio_previous") { skip(-1) }
                    CardButton(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) t("Pause") else t("Play"), "radio_play_pause", onClick = playPause)
                    CardButton(Icons.Rounded.SkipNext, t("Next channel"), "radio_next") { skip(1) }
                }
                CardButton(Icons.Rounded.Fullscreen, t("Full screen"), "radio_full", Modifier.focusRequester(fullButton)) { full = true }
            }
        }
    }
    val fullPane: @Composable (Modifier) -> Unit = { m ->
        Column(m, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    stationName(22f)
                    if (songLine != null) Text(songLine, color = Tokens.TextSecondary, fontSize = 14.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                CardButton(Icons.Rounded.FullscreenExit, t("Close"), "radio_full_exit") { full = false }
            }
            stage(Modifier.weight(1f).fillMaxWidth(), false)
            transport()
            visualisers()
        }
    }
    val rootMod = Modifier.fillMaxSize().padding(if (narrow) 12.dp else if (full) 0.dp else 32.dp)
            .then(if (full && !narrow) Modifier
                .focusRequester(fullFocus)
                .onPreviewKeyEvent {
                    if (it.type == androidx.compose.ui.input.key.KeyEventType.KeyDown) {
                        val scenery = effect == app.dayiplayer.ui.radio.calm.SCENERY_MODE
                        val next = it.key == androidx.compose.ui.input.key.Key.DirectionUp || it.key == androidx.compose.ui.input.key.Key.DirectionDown || it.key == androidx.compose.ui.input.key.Key.DirectionRight
                        when {
                            // Background video: up, down and right start a new video; only left (or any other key) brings the radio menu back.
                            bgVideo && next -> videoSkip++
                            scenery && it.key == androidx.compose.ui.input.key.Key.DirectionRight -> steps.tryEmit(true)
                            scenery && it.key == androidx.compose.ui.input.key.Key.DirectionUp -> steps.tryEmit(true)
                            scenery && it.key == androidx.compose.ui.input.key.Key.DirectionDown -> steps.tryEmit(false)
                            else -> full = false // left (and any other key) brings the radio menu back
                        }
                    }
                    true
                }
                .focusable()
                .pointerInput(Unit) { detectTapGestures { full = false } } else Modifier)
    when {
        compact -> Column(rootMod, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            card()
            listPane(Modifier.weight(1f).fillMaxWidth())
        }
        narrow -> fullPane(rootMod)
        else -> Row(rootMod, horizontalArrangement = Arrangement.spacedBy(if (full) 0.dp else 28.dp)) {
            if (!full) listPane(Modifier.width(380.dp).fillMaxHeight())
            nowPane(Modifier.weight(1f).fillMaxHeight())
        }
    }
    }
    if (choosingCountry) androidx.compose.ui.window.Dialog(
        { choosingCountry = false },
        androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(app.dayiplayer.ui.components.LocalRowLeft provides null) {
            app.dayiplayer.ui.player.ChoiceDialog(
                t("Country"),
                listOf("TR", "DE", "US", "GB", "FR", "").map { cc ->
                    app.dayiplayer.ui.player.Choice(cc.ifEmpty { t("All") }, cc == country) { choosingCountry = false; country = cc }
                },
                tag = "radio_country_dialog",
                onDismiss = { choosingCountry = false },
            )
        }
    }
}

@Composable
private fun TransportButton(icon: ImageVector, label: String, tag: String, onClick: () -> Unit) {
    FocusSurface(onClick = onClick, modifier = Modifier.testTag(tag)) {
        Icon(icon, label, tint = Tokens.Text, modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp).size(28.dp))
    }
}

/** A button of the narrow screen's card: smaller than [TransportButton], still a finger's height. */
@Composable
private fun CardButton(icon: ImageVector, label: String, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FocusSurface(onClick = onClick, modifier = modifier.testTag(tag)) {
        Icon(icon, label, tint = Tokens.Text, modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp).size(24.dp))
    }
}

@Composable
private fun StationRow(c: ChannelEntity, playing: Boolean, onPlay: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    FocusSurface(onClick = { if (!playing) onPlay() }, modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.hasFocus }, container = if (playing) Tokens.Selected else Tokens.Cell) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ChannelLogo(c, 36.dp)
            app.dayiplayer.ui.components.MarkedName(c.playlistId, Modifier.weight(1f)) { m -> NameText(c.name, twoLines = false, scroll = focused, modifier = m, style = TextStyle(color = Tokens.Text, fontSize = 15.sp)) }
            if (playing) Icon(Icons.Rounded.Equalizer, null, tint = Tokens.Text, modifier = Modifier.size(20.dp))
        }
    }
}

/** The song, its station and (when found) its cover on a small translucent card; it covers only a corner of the screen. */
@Composable
private fun NowPlayingCard(song: String, station: String?, cover: String?, modifier: Modifier) {
    Row(
        modifier.widthIn(max = 360.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xB3000000)).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (cover != null) coil3.compose.AsyncImage(cover, null, Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        Column {
            Text(song, color = Tokens.Text, fontSize = 16.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (station != null) Text(station, color = Tokens.TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
}
