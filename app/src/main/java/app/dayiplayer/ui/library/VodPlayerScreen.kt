package app.dayiplayer.ui.library

import android.app.Activity
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import app.dayiplayer.ui.player.rememberNetSpeed
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.tv.material3.Icon
import app.dayiplayer.ui.player.DOUBLE_TAP_SEEK_MS
import app.dayiplayer.ui.player.DoubleTapSeekHint
import app.dayiplayer.ui.player.rememberDoubleTapSeek
import app.dayiplayer.ui.player.seekTaps
import app.dayiplayer.ui.components.FocusSurface
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.ui.components.Text
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.InfoBarAlign
import app.dayiplayer.data.InfoBarPlace
import app.dayiplayer.data.soundLanguages
import app.dayiplayer.data.textLanguages
import app.dayiplayer.data.LibraryRepository
import app.dayiplayer.data.Media
import app.dayiplayer.data.MetaRepository
import app.dayiplayer.data.SubQuery
import app.dayiplayer.core.meta.EpisodeSegments
import app.dayiplayer.core.meta.SkipKind
import app.dayiplayer.core.meta.SkipOffer
import app.dayiplayer.core.meta.SubHit
import app.dayiplayer.core.meta.skipOffer
import app.dayiplayer.player.ExternalSubtitle
import app.dayiplayer.player.TrackOption
import androidx.compose.runtime.rememberCoroutineScope
import java.io.File
import java.util.Locale
import app.dayiplayer.data.db.TitlePrefEntity
import app.dayiplayer.data.VodPlay
import app.dayiplayer.data.VodElement
import app.dayiplayer.data.mediaOf
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.Spinner
import app.dayiplayer.ui.player.Choice
import app.dayiplayer.ui.player.ChoiceDialog
import app.dayiplayer.ui.player.SeekBar
import app.dayiplayer.ui.player.clock
import app.dayiplayer.ui.player.rememberSeekScrub
import app.dayiplayer.ui.player.ofLanguages
import app.dayiplayer.ui.player.StatsOverlay
import app.dayiplayer.ui.player.ZOOM_STEPS
import app.dayiplayer.ui.player.SLEEP_STEPS
import app.dayiplayer.ui.player.AUDIO_SYNC_STEPS
import app.dayiplayer.ui.player.audioSyncLabel
import app.dayiplayer.data.DisplayMode
import app.dayiplayer.player.ExternalPlayer
import app.dayiplayer.ui.player.SubtitleSyncDialog
import app.dayiplayer.ui.player.ToggleChoice
import app.dayiplayer.ui.player.VideoSlot
import app.dayiplayer.ui.player.sideSwipes
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch

private const val STEP_MS = 10_000L
private val SEEK_KEYS = setOf(
    AndroidKeyEvent.KEYCODE_DPAD_LEFT, AndroidKeyEvent.KEYCODE_DPAD_RIGHT,
    AndroidKeyEvent.KEYCODE_MEDIA_REWIND, AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
)

/**
 * A film or episode, fullscreen. Remote: Left/Right move 10 s, OK shows the controls (seek bar, pause,
 * sound, subtitles), Play/Pause and rewind/fast-forward keys work; Back leaves. Touch: tap for the
 * controls. Where it stopped is saved every few seconds, so it can carry on later.
 */
@Composable
fun VodPlayerScreen(item: VodPlay) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val engine = graph.player.engine
    val context = LocalContext.current
    val touch = LocalFormFactor.current != FormFactor.TV
    val settings by graph.settings.screenSettings.collectAsStateWithLifecycle(graph.settings.latest)
    val playback by engine.state.collectAsStateWithLifecycle()
    app.dayiplayer.ui.player.MatchRefreshRate(settings.matchRefreshRate, playback.frameRate) // GitHub #231: it was for live TV only
    val ended by graph.player.vodEnded.collectAsState()
    var controls by remember { mutableStateOf(true) }
    var touchedAt by remember { mutableLongStateOf(0L) }
    var picker by remember { mutableStateOf<String?>(null) }
    // The name of the icon that has the focus (or was long-pressed): icons carry no text.
    var hint by remember { mutableStateOf("") }
    // The same Stats overlay as live TV (top left), and the compact info bar (picture size, frame rate, sound, Mb/s) with the controls.
    var showStats by remember { mutableStateOf(false) }
    val netSpeed = rememberNetSpeed(engine, settings.showNetworkSpeed || showStats)
    val sleepMinutes by graph.player.sleepMinutes.collectAsStateWithLifecycle()
    fun saveSettings(change: (AppSettings) -> AppSettings) { graph.appScope.launch { graph.settings.update(change) } }
    val facts = rememberVodFacts(item, settings.infoBar.vodItem(VodElement.NEXT_EPISODE).place != InfoBarPlace.OFF)
    // The controls' height, for the Skip button to stand above them.
    var barHeight by remember { mutableIntStateOf(0) }
    val root = remember { FocusRequester() }
    val pause = remember { FocusRequester() }
    fun touched() { touchedAt = android.os.SystemClock.uptimeMillis() }
    // Still watching?: any key or touch during this episode shows someone is there. Per item: this screen stays
    // the same composable from one episode to the next.
    var hadInput by remember(item) { mutableStateOf(false) }
    var stillWatching by remember(item) { mutableStateOf<VodPlay?>(null) }

    // The same film or series in other playlists or qualities, to change over to from here.
    val lists = rememberLibraryLists(settings)
    val unlocked by graph.player.unlocked.collectAsStateWithLifecycle()
    val sources by produceState(emptyList<Source>(), item, lists, unlocked) {
        val (series, id) = titleOf(item) ?: return@produceState
        val on = lists ?: return@produceState
        fun offered(all: List<Source>) = all.filter {
            // A locked group asks for the PIN on its page, not here: it isn't offered.
            unlocked || it.playlistId == item.playlistId && it.id == id || !app.dayiplayer.data.Parental.libraryLocked(settings, it.playlistId, series, it.group)
        }
        // A new look for copies waits until the film is left: what the last one found is offered meanwhile.
        value = offered(knownSources(graph, on, series, item.playlistId, id))
        value = offered(sourcesOf(graph, on, series, item.playlistId, id))
    }
    // Declared before anything here can start a look: effects run in this order.
    DisposableEffect(Unit) {
        graph.library.copies.filmPlaying.value = true
        onDispose { graph.library.copies.filmPlaying.value = false }
    }
    // For problem reports: how long the player was open and what closed it.
    val closedBy = remember(item) { arrayOf("another screen") }
    fun leave(why: String) { closedBy[0] = why; nav.back() }

    // Phones and tablets: a film plays as the device is held, upright too (the rotate button turns it); the system bars hide (AppRoot).
    if (touch) {
        DisposableEffect(Unit) {
            val activity = context as? Activity
            activity?.let { app.dayiplayer.ui.phone.Rotation.reset(it) }
            onDispose { activity?.let { app.dayiplayer.ui.phone.Rotation.reset(it) } }
        }
    }
    // Upright, the buttons take two rows and the text keeps clear of a camera notch.
    val upright = touch && androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
    // A car's screen never turns upright (GitHub #155): no rotate button there.
    val canRotate = touch && (upright || app.dayiplayer.ui.phone.Rotation.canTurnUpright(context))

    fun save() {
        if (item.itemKey.startsWith("recording:")) return // recordings aren't in Continue watching
        val info = engine.seekInfo() ?: return
        graph.appScope.launch { graph.library.saveProgress(item, info.positionMs, info.durationMs) }
    }
    // Simkl, once an account is connected: start, pause and stop with how far it got (films and episodes only).
    val tracked by produceState<Media?>(null, item) {
        value = null
        if (graph.trackers.connected.first().isNotEmpty()) value = runCatching { mediaOf(item, graph.db, graph.library, graph.meta) }
            .onFailure { app.dayiplayer.data.EventLog.note("Scrobble", "title not looked up: ${it.message}") }.getOrNull()
    }
    var told by remember(item) { mutableStateOf(false) } // it played to its end and they know
    fun scrobble(action: String, atEnd: Boolean = false) {
        val m = tracked ?: return
        if (told) return
        val percent = if (atEnd) 100f else engine.seekInfo()?.takeIf { it.durationMs > 0 }?.let { it.positionMs * 100f / it.durationMs }
            ?: if (action == "start") 0f else return // not known yet: it has only begun
        told = atEnd
        graph.appScope.launch { graph.trackers.scrobble(action, m, percent) }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, item) {
        // Leaving the app stops the film (MainActivity.onStop, after this): coming back and playing on counts from there.
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) scrobble("pause") }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    // Each play and pause by the viewer is one call: the services count on from there.
    LaunchedEffect(tracked, playback.isPaused) { onMain {
        if (tracked == null) return@onMain
        withTimeoutOrNull(30_000) { while ((engine.seekInfo()?.durationMs ?: 0) <= 0) delay(500) }
        scrobble(if (playback.isPaused) "pause" else "start")
    } }
    // The player lives on the main thread; the lookup below may resume elsewhere (it did in tests).
    val remembers = !item.itemKey.startsWith("recording:")
    val titleKey = LibraryRepository.titleKey(item)
    var titleSubtitleOffset by remember(item) { mutableStateOf<Int?>(null) }
    LaunchedEffect(item) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
        // A subtitle chosen from the internet (and any subtitle sync) for this title comes back with it.
        val pref = if (remembers) graph.library.pref(item.playlistId, titleKey) else null
        val saved = pref?.subtitlePath?.let(::File)?.takeIf { it.exists() }
        val offset = titleSubtitleOffset ?: pref?.subtitleOffsetMs
        titleSubtitleOffset = offset
        graph.player.playVod(
            item.url, item.itemKey, item.startAtMs, item.userAgent,
            saved?.let { ExternalSubtitle(it.path, null, ONLINE_LABEL) },
            subtitleOffsetMs = offset,
            titleRef = if (remembers) item.playlistId to titleKey else null,
        )
        while (true) { delay(10_000); save() }
    } }
    DisposableEffect(item) {
        val opened = android.os.SystemClock.elapsedRealtime()
        onDispose {
            app.dayiplayer.data.EventLog.note("Player", "film player closed after ${(android.os.SystemClock.elapsedRealtime() - opened) / 1000} s: ${closedBy[0]}")
            save(); scrobble("stop"); graph.player.stopVod()
        }
    }
    LaunchedEffect(ended) { onMain {
        if (!ended) return@onMain
        scrobble("stop", atEnd = true)
        if (!item.itemKey.startsWith("recording:")) engine.seekInfo()?.let { graph.library.saveProgress(item, it.durationMs, it.durationMs) }
        // A series goes on with its next episode (unless turned off in Settings).
        val next = if (item.seriesId != null && graph.settings.settings.first().autoNextEpisode) runCatching { graph.library.nextEpisode(item) }.getOrNull() else null
        graph.player.vodEnded.value = false // the next screen mustn't see this end as its own
        when {
            next == null -> leave("it played to the end")
            // Episodes nobody touched came on one after another: ask before playing on all night.
            stillWatchingDue(item.autoPlays, hadInput) -> stillWatching = next
            else -> { leave("next episode by itself"); nav.push(Screen.VodPlayer(next.copy(autoPlays = (if (hadInput) 0 else item.autoPlays) + 1))) }
        }
    } }
    // Per film or series (episodes share it): the sound and subtitles chosen last time, and where the intro ends.
    fun rememberChoice(change: (TitlePrefEntity) -> TitlePrefEntity) {
        if (remembers) graph.appScope.launch { graph.library.updatePref(item.playlistId, titleKey, change) }
    }
    val services by remember { graph.meta.services }.collectAsStateWithLifecycle(emptySet())
    var introEnd by remember(item) { mutableStateOf<Long?>(null) }
    LaunchedEffect(item) { onMain {
        if (!remembers) return@onMain
        val pref = graph.library.pref(item.playlistId, titleKey) ?: return@onMain
        if (item.seriesId != null) introEnd = pref.introEndMs
        if (pref.audioLang == null && pref.textLang == null && pref.subtitlePath == null) return@onMain
        // shortcut: polls until the stream's tracks are known (at most 15 s); a "tracks changed" signal from the engine would be neater.
        withTimeoutOrNull(15_000) { while (engine.audioTracks().isEmpty() && engine.textTracks().isEmpty()) delay(300) }
        pref.audioLang?.let { lang -> engine.audioTracks().firstOrNull { it.language == lang && !it.selected }?.let(engine::selectAudio) }
        val online = pref.subtitlePath?.let { engine.textTracks().firstOrNull { it.label.contains(ONLINE_LABEL) } }
        if (online != null) {
            if (!online.selected) engine.selectText(online)
        } else when (val lang = pref.textLang) {
            null -> Unit
            "off" -> engine.selectText(null)
            else -> engine.textTracks().firstOrNull { it.language == lang && !it.selected }?.let(engine::selectText)
        }
    } }
    // IntroDB's times for this episode (Settings → Viewing, off by default).
    var segments by remember(item) { mutableStateOf<EpisodeSegments?>(null) }
    LaunchedEffect(item, settings.playback.introDb) {
        val seriesId = item.seriesId
        val name = item.seriesName
        if (!settings.playback.introDb || seriesId == null || name == null || item.season == null || item.episode == null) return@LaunchedEffect
        val year = graph.db.vod().seriesItem(item.playlistId, seriesId)?.year?.toIntOrNull()
        val matched = graph.library.match(item.playlistId, LibraryRepository.seriesKey(seriesId)).first()
        segments = graph.meta.episodeSegments(name, year, item.season, item.episode, matched)
    }
    // Skip intro / Skip recap while they play (the viewer's own intro end first), Next episode at the credits.
    var offer by remember(item) { mutableStateOf<SkipOffer?>(null) }
    var hadSkip by remember(item) { mutableStateOf(false) }
    val skip = remember { FocusRequester() }
    LaunchedEffect(item, introEnd, segments) { onMain {
        offer = null
        if (introEnd == null && segments == null) return@onMain
        while (true) {
            offer = engine.seekInfo()?.positionMs?.let { skipOffer(it, introEnd, segments) }
            delay(500)
        }
    } }
    var nextUp by remember(item) { mutableStateOf<VodPlay?>(null) }
    val atCredits = offer?.kind == SkipKind.CREDITS
    LaunchedEffect(atCredits) { if (atCredits && nextUp == null) nextUp = runCatching { graph.library.nextEpisode(item) }.getOrNull() }
    // The credits offer Next episode only when there is one.
    val shown = offer?.takeIf { it.kind != SkipKind.CREDITS || nextUp != null }
    LaunchedEffect(shown?.kind) {
        if (shown != null) { hadSkip = true; focusSoon(skip) } else if (hadSkip) { hadSkip = false; focusSoon(root) }
    }
    LaunchedEffect(controls, touchedAt, picker) {
        if (controls && picker == null) { delay(4_000); controls = false }
    }
    // Seeking keeps the focus on the picture (so Left/Right go on seeking); OK, Up and Down move it to the buttons.
    var toButtons by remember { mutableIntStateOf(0) }
    var rootFocused by remember { mutableStateOf(false) }
    // Left/Right and the remote's rewind keys: held, they run through the film, and it moves on release.
    val scrub = rememberSeekScrub(engine)
    fun press(direction: Int): Boolean {
        scrub.press(direction) { controls = true; touched() }
        return true
    }
    LaunchedEffect(controls) { if (!controls && stillWatching == null) focusSoon(root) }
    LaunchedEffect(toButtons) { if (toButtons > 0) focusSoon(pause) }
    LaunchedEffect(item) { focusSoon(root) } // per item: the next episode comes on in this same screen
    BackHandler(enabled = picker == null) { leave("Back") }
    // Brightness and volume swipes, as on live TV (sofiane, 11 Dec).
    var sideLevel by remember { mutableStateOf<Pair<Int, Float>?>(null) }
    LaunchedEffect(sideLevel) { if (sideLevel != null) { kotlinx.coroutines.delay(900); sideLevel = null } }

    // Phones/tablets: a double tap at either side moves 10 seconds.
    val taps = rememberDoubleTapSeek(
        canSeek = { touch && picker == null && stillWatching == null && engine.seekInfo() != null },
        onSeek = { forward -> engine.seekBy(if (forward) DOUBLE_TAP_SEEK_MS else -DOUBLE_TAP_SEEK_MS); touched(); true },
        onTap = { controls = !controls; touched() },
    )

    Box(
        Modifier.fillMaxSize().testTag("vod_player")
            .onPreviewKeyEvent { hadInput = true; false }
            .pointerInput(item) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); hadInput = true } }
            .focusRequester(root)
            .onFocusChanged { if (rootFocused && !it.isFocused) scrub.release(); rootFocused = it.isFocused }
            .onKeyEvent { e ->
                val code = e.nativeKeyEvent.keyCode
                if (e.type == KeyEventType.KeyUp && code in SEEK_KEYS) scrub.release()
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (code) {
                    AndroidKeyEvent.KEYCODE_MEDIA_REWIND -> press(-1)
                    AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> press(1)
                    AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, AndroidKeyEvent.KEYCODE_MEDIA_PLAY, AndroidKeyEvent.KEYCODE_MEDIA_PAUSE -> { engine.togglePause(); controls = true; touched(); true }
                    // Left/Right seek while the picture has the focus; on the buttons they move between them.
                    AndroidKeyEvent.KEYCODE_DPAD_LEFT -> if (rootFocused) press(-1) else { touched(); false }
                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> if (rootFocused) press(1) else { touched(); false }
                    AndroidKeyEvent.KEYCODE_DPAD_CENTER, AndroidKeyEvent.KEYCODE_ENTER, AndroidKeyEvent.KEYCODE_DPAD_UP, AndroidKeyEvent.KEYCODE_DPAD_DOWN,
                    AndroidKeyEvent.KEYCODE_MENU -> if (rootFocused) { controls = true; touched(); toButtons++; true } else { touched(); false }
                    else -> false
                }
            }
            .focusable()
            .seekTaps(taps)
            .sideSwipes(settings.touchSideGestures, onLevel = { sideLevel = it; touched() }),
    ) {
        VideoSlot(settings.displayModeFor(VOD_DISPLAY), settings.zoomPercent, Modifier.fillMaxSize())
        DoubleTapSeekHint(taps)
        // A layout without the progress line: the place a held arrow has reached is said over the picture.
        scrub.targetMs?.takeIf { settings.infoBar.vodItem(VodElement.PROGRESS).place == InfoBarPlace.OFF }?.let {
            Text(
                clock(it), style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold),
                modifier = Modifier.align(Alignment.Center).background(Tokens.Scrim, Tokens.Shape).padding(horizontal = 16.dp, vertical = 10.dp).testTag("vod_scrub"),
            )
        }
        sideLevel?.let { (zone, level) -> app.dayiplayer.ui.player.SideLevelIndicator(zone, level, Modifier.align(if (zone < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 48.dp).testTag("vod_side_level")) }
        when {
            playback.issue != null -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(t(playback.issue!!.title), style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize))
                ActionButton(t("Try again"), { engine.retryNow() }, tag = "vod_retry")
            }
            playback.isBuffering && !playback.isPaused -> Box(Modifier.align(Alignment.Center)) { Spinner(48.dp) }
        }
        if (settings.clockOnVod) {
            val align = when (settings.clockCorner) {
                app.dayiplayer.data.ClockCorner.TOP_LEFT -> Alignment.TopStart
                app.dayiplayer.data.ClockCorner.BOTTOM_LEFT -> Alignment.BottomStart
                app.dayiplayer.data.ClockCorner.BOTTOM_RIGHT -> Alignment.BottomEnd
                else -> Alignment.TopEnd
            }
            Box(Modifier.fillMaxSize().padding(28.dp).testTag("vod_clock"), contentAlignment = align) {
                app.dayiplayer.ui.components.VideoClock(settings)
            }
        }
        if (showStats) StatsOverlay(engine, netSpeed, Modifier.fillMaxSize().testTag("vod_stats"))
        if (controls && picker != "subtitle_sync") {
            // Where the layout (Settings → "Player layout") puts each thing; when it ends is counted from where it is.
            val times by produceState<Pair<Long, Int>?>(null, item, playback.isPaused) { onMain {
                while (true) {
                    val speed = engine.speed.takeIf { it > 0f } ?: 1f
                    value = engine.seekInfo()?.takeIf { it.durationMs > 0 }?.let {
                        val left = ((it.durationMs - it.positionMs).coerceAtLeast(0) / speed).toLong()
                        System.currentTimeMillis() + left to ((left + 59_999) / 60_000).toInt()
                    }
                    delay(1_000)
                }
            } }
            val model = VodBarModel(
                facts, playback, settings, netSpeed?.takeIf { settings.showNetworkSpeed },
                times?.first, times?.second, compact = touch,
            )
            val zones = vodZones(model)
            val sideMargin = if (upright) 16.dp else Tokens.SafeMargin
            val atTop = zones.any { it.first.place == InfoBarPlace.SCREEN }
            // Modern icon controls: a soft gradient instead of a solid band; the name of the focused (or long-pressed) icon shows above the row.
            if (atTop || touch) {
                Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent))).then(if (upright) Modifier.windowInsetsPadding(WindowInsets.displayCutout) else Modifier).padding(horizontal = sideMargin, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.weight(1f).testTag("vod_top_line")) { app.dayiplayer.ui.player.TopZone(zones, ::vodGroup, VodElement.TITLE, Modifier.fillMaxWidth()) }
                        if (canRotate) IconControl(Icons.Rounded.ScreenRotation, t("Rotate screen"), { (context as? Activity)?.let { app.dayiplayer.ui.phone.Rotation.turn(it) }; touched() }, tag = "vod_rotate", onHint = { hint = it })
                        if (touch) IconControl(Icons.Rounded.Close, t("Close"), { leave("Close button") }, tag = "vod_close", onHint = { hint = it })
                    }
                }
            }
            app.dayiplayer.ui.player.SideZone(zones, InfoBarAlign.LEFT, ::vodGroup, Modifier.align(Alignment.CenterStart).padding(start = Tokens.SafeMargin, bottom = 72.dp))
            app.dayiplayer.ui.player.SideZone(zones, InfoBarAlign.RIGHT, ::vodGroup, Modifier.align(Alignment.CenterEnd).padding(end = Tokens.SafeMargin, bottom = 72.dp))
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .onSizeChanged { barHeight = it.height }
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))))
                    .then(if (upright) Modifier.windowInsetsPadding(WindowInsets.displayCutout) else Modifier)
                    .padding(horizontal = sideMargin).padding(top = 28.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                VodBarGrid(model) { SeekBar(engine, scrub, onUse = ::touched, stepButtons = false) }
                Text(hint, modifier = Modifier.fillMaxWidth().height(18.dp).testTag("vod_hint"), style = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center))
                // Upright there is no room for one row: the play buttons on top, the rest wrapping below.
                val sound: @Composable () -> Unit = {
                    IconControl(Icons.AutoMirrored.Rounded.VolumeUp, t("Audio"), { picker = "audio" }, tag = "vod_audio", onHint = { hint = it })
                    IconControl(Icons.Rounded.Subtitles, t("Subtitles"), { picker = "subtitles" }, tag = "vod_subtitles", onHint = { hint = it })
                }
                val transport: @Composable () -> Unit = {
                    IconControl(Icons.Rounded.Replay10, t("Back 10 seconds"), { engine.seekBy(-STEP_MS); touched() }, tag = "vod_back10", onHint = { hint = it })
                    IconControl(
                        if (playback.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (playback.isPaused) t("Play") else t("Pause"),
                        { engine.togglePause(); touched() }, Modifier.focusRequester(pause), big = true, tag = "vod_pause", onHint = { hint = it },
                    )
                    IconControl(Icons.Rounded.Forward10, t("Forward 10 seconds"), { engine.seekBy(STEP_MS); touched() }, tag = "vod_forward10", onHint = { hint = it })
                }
                val others: @Composable () -> Unit = {
                    if (settings.filmSpeed) IconControl(Icons.Rounded.Speed, tf("Speed %s", speedLabel(engine.speed)), { picker = "speed" }, tag = "vod_speed", onHint = { hint = it })
                    // Any episode of the series, without leaving the player.
                    if (sources.size > 1) IconControl(Icons.Rounded.Layers, t("Sources"), { picker = "sources" }, tag = "vod_sources", onHint = { hint = it })
                    if (item.seriesId != null) IconControl(Icons.Rounded.VideoLibrary, t("Episodes"), { picker = "episodes" }, tag = "vod_episodes", onHint = { hint = it })
                    if (item.seriesId != null) {
                        IconControl(Icons.Rounded.Flag, t("Intro ends here"), {
                            engine.seekInfo()?.positionMs?.let { at -> introEnd = at; rememberChoice { it.copy(introEndMs = at) } }
                            touched()
                        }, tag = "vod_intro_set", onHint = { hint = it })
                    }
                    IconControl(Icons.Rounded.MoreHoriz, t("More"), { picker = "more" }, tag = "vod_more", onHint = { hint = it })
                }
                if (upright) {
                    Row(Modifier.align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) { transport() }
                    FlowRow(Modifier.fillMaxWidth().testTag("vod_more_buttons"), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) { sound(); others() }
                } else {
                    // Box instead of SpaceBetween: the transport row stays at the exact horizontal centre whatever the side groups' widths.
                    Box(Modifier.fillMaxWidth()) {
                        Row(Modifier.align(Alignment.CenterStart), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { sound() }
                        Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) { transport() }
                        Row(Modifier.align(Alignment.CenterEnd), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { others() }
                    }
                }
            }
        }
        shown?.let { o ->
            ActionButton(
                when (o.kind) { SkipKind.INTRO -> t("Skip intro"); SkipKind.RECAP -> t("Skip recap"); SkipKind.CREDITS -> t("Next episode") },
                {
                    val next = nextUp
                    if (o.kind == SkipKind.CREDITS && next != null) { leave("next episode button"); nav.push(Screen.VodPlayer(next.copy(autoPlays = 0))) } else engine.seekTo(o.toMs)
                    offer = null
                },
                Modifier.align(Alignment.BottomEnd).padding(end = Tokens.SafeMargin, bottom = if (controls && picker != "subtitle_sync") with(LocalDensity.current) { barHeight.toDp() } else Tokens.SafeMargin).focusRequester(skip),
                primary = true, tag = when (o.kind) { SkipKind.INTRO -> "vod_skip_intro"; SkipKind.RECAP -> "vod_skip_recap"; SkipKind.CREDITS -> "vod_next_episode" },
            )
        }
        stillWatching?.let { next -> StillWatchingDialog(onNext = { leave("next episode after Still watching"); nav.push(Screen.VodPlayer(next.copy(autoPlays = 0))) }, onClose = { leave("closed at Still watching") }) }
        when (picker) {
            "more" -> ChoiceDialog(
                t("More"),
                listOf(
                    Choice(t("Quality"), false) { picker = "quality" },
                    Choice(t("Display"), false) { picker = "display" },
                    Choice(t("Zoom"), false) { picker = "zoom" },
                    Choice(t("Audio sync"), false) { picker = "audio_sync" },
                    Choice((titleSubtitleOffset ?: settings.subtitleOffsetMs).let { ms -> if (ms == 0) t("Subtitle sync") else "${t("Subtitle sync")}  ·  ${app.dayiplayer.ui.player.subtitleSyncDeltaLabel(ms)}" }, false) { picker = "subtitle_sync" },
                    Choice(t("Stats"), showStats) { showStats = !showStats; picker = null; touched() },
                    Choice(t("Decoder"), false) { picker = "decoder" },
                    Choice(t("Sleep timer"), sleepMinutes != null) { picker = "sleep" },
                    Choice(t("Reload"), false) { engine.retryNow(); picker = null; touched() },
                    Choice(t("Other player"), false) {
                        picker = null
                        if (!ExternalPlayer.open(context, item.url, item.title)) android.widget.Toast.makeText(context, t("No other video player is installed"), android.widget.Toast.LENGTH_SHORT).show()
                    },
                ),
                tag = "vod_more_picker", onDismiss = { picker = null },
            )
            "online" -> OnlineSubtitles(item, onDone = { picker = null }) { file, hit ->
                rememberChoice { it.copy(subtitlePath = file.path) }
                val at = engine.seekInfo()?.positionMs ?: 0
                graph.player.playVod(
                    item.url, item.itemKey, at, item.userAgent,
                    ExternalSubtitle(file.path, hit.language, ONLINE_LABEL),
                    subtitleOffsetMs = titleSubtitleOffset,
                    titleRef = if (remembers) item.playlistId to titleKey else null,
                )
                // Shown as soon as the player knows it.
                graph.appScope.launch {
                    withTimeoutOrNull(15_000) { while (engine.textTracks().none { it.label.contains(ONLINE_LABEL) }) delay(300) }
                    engine.textTracks().firstOrNull { it.label.contains(ONLINE_LABEL) && !it.selected }?.let(engine::selectText)
                }
            }
            "sources" -> {
                val now = titleOf(item)
                ChoiceDialog(
                    t("Sources"),
                    sources.map { source ->
                        val current = source.playlistId == item.playlistId && source.id == now?.second
                        Choice(source.name, current, source.playlist) {
                            picker = null
                            if (!current) graph.appScope.launch(kotlinx.coroutines.Dispatchers.Main) {
                                val at = engine.seekInfo()?.positionMs ?: item.startAtMs
                                val other = runCatching { playFrom(graph, item, source, at) }.getOrNull()
                                if (other == null) android.widget.Toast.makeText(context, t("This source can't be played."), android.widget.Toast.LENGTH_LONG).show()
                                else if (nav.current == Screen.VodPlayer(item)) { leave("another source picked"); nav.push(Screen.VodPlayer(other)) }
                            }
                        }
                    },
                    tag = "vod_sources_picker", onDismiss = { picker = null },
                )
            }
            "episodes" -> {
                val all by androidx.compose.runtime.produceState<List<VodPlay>?>(null, item) { value = runCatching { graph.library.episodesOf(item) }.getOrDefault(emptyList()) }
                ChoiceDialog(
                    t("Episodes"),
                    all.orEmpty().map { e ->
                        Choice(e.title.removePrefix("${e.seriesName} · "), e.itemKey == item.itemKey) {
                            picker = null
                            if (e.itemKey != item.itemKey) { leave("another episode picked"); nav.push(Screen.VodPlayer(e)) }
                        }
                    },
                    empty = if (all == null) t("Loading episodes…") else t("The episodes couldn't be loaded."),
                    tag = "vod_episodes_picker", onDismiss = { picker = null },
                )
            }
            "quality" -> {
                val tracks = remember(picker, playback.channelKey) { engine.videoTracks() }
                val auto = remember(picker) { engine.isAutoQuality() }
                ChoiceDialog(
                    t("Quality"),
                    listOf(Choice(t("Automatic"), auto) { engine.selectVideo(null); picker = null; touched() }) +
                        tracks.map { o -> Choice(o.label, !auto && o.selected) { engine.selectVideo(o); picker = null; touched() } },
                    tag = "vod_quality_picker", onDismiss = { picker = null },
                )
            }
            "display" -> ChoiceDialog(
                t("Display"),
                DisplayMode.entries.map { m -> Choice(m.label, m == settings.displayModeFor(VOD_DISPLAY)) { saveSettings { it.copy(channelDisplayModes = it.channelDisplayModes + (VOD_DISPLAY to m)) }; picker = null; touched() } },
                tag = "vod_display_picker", onDismiss = { picker = null },
            )
            "zoom" -> ChoiceDialog(
                t("Zoom (all channels)"),
                ZOOM_STEPS.map { z -> Choice("$z%", z == settings.zoomPercent) { saveSettings { it.copy(zoomPercent = z) }; picker = null; touched() } },
                tag = "vod_zoom_picker", onDismiss = { picker = null },
            )
            "audio_sync" -> ChoiceDialog(
                t("Audio sync (all channels)"),
                AUDIO_SYNC_STEPS.map { ms -> Choice(audioSyncLabel(ms), ms == settings.audioOffsetMs) { saveSettings { it.copy(audioOffsetMs = ms) }; picker = null; touched() } },
                tag = "vod_audio_sync_picker", onDismiss = { picker = null },
            )
            // The video decoder: hardware (the device's chip) or software; the player restarts where it was.
            "decoder" -> ChoiceDialog(
                t("Decoder"),
                listOf(
                    Choice(t("Hardware (default)"), !settings.preferSoftwareDecoder) { saveSettings { it.copy(preferSoftwareDecoder = false) }; picker = null; touched() },
                    Choice(t("Prefer software video decoder"), settings.preferSoftwareDecoder) { saveSettings { it.copy(preferSoftwareDecoder = true) }; picker = null; touched() },
                ),
                tag = "vod_decoder_picker", onDismiss = { picker = null },
            )
            "sleep" -> ChoiceDialog(
                t("Sleep timer"),
                listOf(Choice(t("Off"), sleepMinutes == null) { graph.player.setSleepTimer(null); picker = null; touched() }) +
                    SLEEP_STEPS.map { m -> Choice(tf("%d min", m), false) { graph.player.setSleepTimer(m); picker = null; touched() } },
                tag = "vod_sleep_picker", onDismiss = { picker = null },
            )
            "speed" -> ChoiceDialog(
                t("Speed"),
                SPEEDS.map { v -> Choice(speedLabel(v), v == engine.speed) { engine.setSpeed(v); picker = null; touched() } },
                tag = "vod_speed_picker", onDismiss = { picker = null },
            )
            "audio" -> {
                val tracks = engine.audioTracks()
                var all by remember(item) { mutableStateOf(false) }
                val shown = if (all) tracks else preferredTracks(tracks, settings.soundLanguages)
                ChoiceDialog(
                    t("Audio"),
                    shown.map { o -> Choice(o.label, o.selected) { engine.selectAudio(o); picker = null; rememberChoice { it.copy(audioLang = o.language) } } } +
                        (if (shown.size < tracks.size) listOf(Choice(tf("All audio tracks (%d)", tracks.size), false) { all = true }) else emptyList()),
                    empty = t("This stream has one sound track."), onDismiss = { picker = null },
                )
            }
            "subtitles" -> {
                val tracks = engine.textTracks()
                var all by remember(item) { mutableStateOf(false) }
                val shown = if (all) tracks else preferredTracks(tracks, settings.textLanguages)
                ChoiceDialog(
                    t("Subtitles"),
                    listOf(Choice(t("Off"), tracks.none { it.selected }) { engine.selectText(null); picker = null; rememberChoice { it.copy(textLang = "off") } }) +
                        shown.map { o -> Choice(o.label, o.selected) { engine.selectText(o); picker = null; rememberChoice { it.copy(textLang = o.language) } } } +
                        // The tracks left out, also the ones without a language or with a wrong one.
                        (if (shown.size < tracks.size) listOf(Choice(tf("All subtitles (%d)", tracks.size), false) { all = true }) else emptyList()) +
                        // Without the viewer's OpenSubtitles key it says where to set it up.
                        listOf(Choice(t("Search online…"), false) { picker = if (MetaRepository.Service.OPENSUBTITLES in services) "online" else "online_setup" }),
                    onDismiss = { picker = null },
                )
            }
            "online_setup" -> ChoiceDialog(
                t("Subtitles from the internet"), emptyList(),
                empty = t("Set up OpenSubtitles in Settings → Player → Audio and subtitles."),
                tag = "vod_online_setup", onDismiss = { picker = null },
            )
            "subtitle_sync" -> {
                var applyAll by remember(picker) { mutableStateOf(titleSubtitleOffset == null && settings.subtitleOffsetMs != 0) }
                val effective = titleSubtitleOffset ?: settings.subtitleOffsetMs
                // Each step only moves the subtitles; saved once when the dialog closes (as on live channels).
                var pending by remember(picker) { mutableStateOf<Int?>(null) }
                val all by rememberUpdatedState(applyAll)
                DisposableEffect(picker) {
                    onDispose {
                        val ms = pending
                        if (ms != null && all) {
                            titleSubtitleOffset = null
                            graph.player.setVodSubtitleOffset(null)
                            rememberChoice { it.copy(subtitleOffsetMs = null) }
                        } else if (ms != null) {
                            titleSubtitleOffset = ms
                            graph.player.setVodSubtitleOffset(ms)
                            rememberChoice { it.copy(subtitleOffsetMs = ms) }
                        }
                        graph.appScope.launch {
                            if (ms != null && all) graph.settings.update { it.withSubtitleOffsets(ms) }
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { graph.player.trySubtitleOffset(null) }
                        }
                    }
                }
                SubtitleSyncDialog(
                    offsetMs = effective,
                    onOffsetChange = { ms ->
                        pending = ms
                        graph.player.trySubtitleOffset(ms)
                        touched()
                    },
                    toggle = ToggleChoice(t("Apply to all"), applyAll) { on ->
                        applyAll = on
                        // On: the value shown now goes for every title (this one's own isn't thrown away).
                        if (on) {
                            val now = pending ?: titleSubtitleOffset ?: settings.subtitleOffsetMs
                            pending = null
                            titleSubtitleOffset = null
                            graph.player.setVodSubtitleOffset(null)
                            rememberChoice { it.copy(subtitleOffsetMs = null) }
                            graph.appScope.launch { graph.settings.update { it.withSubtitleOffsets(now) } }
                        }
                    },
                    tag = "vod_subtitle_sync_picker",
                    onDismiss = { picker = null; touched(); if (controls) toButtons++ },
                )
            }
        }
        if (picker != null) BackHandler { picker = null }
    }
}

/**
 * One round icon of the film controls (thin outline icons; [big] is the filled Play/Pause). Its name goes to [onHint] while it has
 * the focus (remote) or is long-pressed (touch), and is its accessibility description.
 */
@Composable
private fun IconControl(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, big: Boolean = false, tag: String, onHint: (String) -> Unit) {
    val currentHint by androidx.compose.runtime.rememberUpdatedState(onHint)
    FocusSurface(
        onClick = onClick,
        onLongClick = { currentHint(label) },
        modifier = modifier.testTag(tag).onFocusChanged { if (it.isFocused) currentHint(label) },
        shape = CircleShape,
        container = if (big) Tokens.Cyan else Color.White.copy(alpha = 0.12f),
        focusedContainer = if (big) Tokens.Text else Tokens.Focused,
        scale = 1.08f,
    ) {
        Icon(
            icon, contentDescription = label,
            tint = if (big) Tokens.Background else Tokens.Text,
            modifier = Modifier.padding(if (big) 14.dp else 10.dp).size(if (big) 30.dp else 24.dp),
        )
    }
}

/**
 * The sound or subtitle tracks a film or episode offers first: those in [languages], in that order, then the one that is on
 * and a file from the internet. With no language chosen, or no track in any of them, all [tracks].
 */
internal fun preferredTracks(tracks: List<TrackOption>, languages: List<String>): List<TrackOption> {
    val matching = ofLanguages(tracks, languages) { it.language }
    if (matching.isEmpty()) return tracks
    return matching + tracks.filter { it !in matching && (it.selected || it.label.contains(ONLINE_LABEL)) }
}

/** How a subtitle file from the internet is named in the subtitles list (and found again). */
private const val ONLINE_LABEL = "OpenSubtitles"

/** Settings → Rewind, films and series → "Speed button for films", and an archive programme's Speed: the choices (1.1–1.2 like YouTube, a viewer's email). */
internal val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.1f, 1.15f, 1.2f, 1.25f, 1.5f, 2f)

/** "1×", "1.5×" ("1,5×" where a comma is the decimal mark). */
internal fun speedLabel(speed: Float): String = java.text.NumberFormat.getInstance().format(speed.toDouble()) + "×"

/** Subtitles for this film or episode from OpenSubtitles, in the viewer's language first; [onChosen] gets the downloaded file. */
@Composable
private fun OnlineSubtitles(item: VodPlay, onDone: () -> Unit, onChosen: (File, SubHit) -> Unit) {
    val graph = LocalGraph.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.screenSettings.collectAsStateWithLifecycle(graph.settings.latest)
    var hits by remember { mutableStateOf<List<SubHit>?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(item) {
        // The preferred subtitle languages; with none chosen, the app's language and English.
        val saved = graph.settings.latest
        val langs = saved.textLanguages.ifEmpty { listOf((saved.language ?: Locale.getDefault().language).substringBefore('-').lowercase(), "en").distinct() }
        hits = runCatching { graph.meta.searchSubtitles(SubQuery(item.seriesName ?: item.title, null, item.season, item.episode, langs)) }
            .getOrElse { problem = it.message?.let { m -> t(m) }; emptyList() }
    }
    fun name(code: String) = Locale.forLanguageTag(code).getDisplayLanguage(app.dayiplayer.ui.I18n.locale).ifEmpty { code }
    ChoiceDialog(
        t("Subtitles from the internet"),
        hits.orEmpty().take(30).map { h ->
            Choice("${name(h.language)}   ${h.release}", false) {
                scope.launch {
                    val file = runCatching { graph.meta.downloadSubtitle(h, File(context.filesDir, "subtitles")) }
                    // Back on the main thread before touching the player (it lives there).
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        file.onSuccess { onChosen(it, h); onDone() }
                            .onFailure { problem = t(it.message ?: "The subtitle couldn't be downloaded.") }
                    }
                }
            }
        },
        empty = problem ?: if (hits == null) t("Searching…") else t("No subtitles found for this title."),
        onDismiss = onDone,
    )
}

/** Films and episodes keep their own display mode, apart from live channels' (stored with them, under this key; upstream 0.9.2). */
private const val VOD_DISPLAY = "vod"

/** The player is used on the main thread only; a database read inside an effect may resume elsewhere (it did in tests). */
private suspend fun onMain(block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit) =
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate, block)
