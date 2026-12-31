package app.dayiplayer.ui.player

import app.dayiplayer.data.BAR_LIMIT
import app.dayiplayer.data.DEFAULT_OPTION_CARDS
import app.dayiplayer.data.PlayerButtons
import app.dayiplayer.data.chosenBar
import app.dayiplayer.data.playerButtons
import app.dayiplayer.data.with
import app.dayiplayer.ui.organise.cardTitle
import app.dayiplayer.ui.organise.lastShownBar
import app.dayiplayer.ui.library.LibraryTab
import android.app.Activity
import android.os.Build
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import kotlin.math.roundToInt
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.onPreviewKeyEvent
import android.os.SystemClock
import kotlinx.coroutines.delay
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import app.dayiplayer.ui.library.onSwipe
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.paging.compose.collectAsLazyPagingItems
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.Category
import app.dayiplayer.data.DisplayMode
import app.dayiplayer.data.UpDownMode
import app.dayiplayer.ui.organise.ChannelSheet
import app.dayiplayer.ui.organise.SheetTarget
import app.dayiplayer.player.ExternalPlayer
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.LocalScreenActive
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.components.KeyAction
import app.dayiplayer.ui.components.LongPressDetector
import app.dayiplayer.ui.theme.Tokens
import kotlin.math.abs
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf

@Composable
fun PlayerScreen() {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val vm: PlayerViewModel = viewModel(factory = PlayerViewModel.factory(graph))
    val engine = graph.player.engine
    // On a phone this screen is the sideways fullscreen view; Back and "Exit fullscreen" turn it upright.
    // (Tablets held sideways work like a TV, unless Dayi Player's fullscreen button turned the screen.)
    val formFactor = app.dayiplayer.ui.LocalFormFactor.current
    val phoneFullscreen = (formFactor == app.dayiplayer.ui.FormFactor.PHONE ||
        (formFactor == app.dayiplayer.ui.FormFactor.TABLET && (app.dayiplayer.ui.phone.Rotation.buttonFullscreen || app.dayiplayer.ui.phone.Rotation.uprightFullscreen.value))) &&
        app.dayiplayer.ui.phone.Rotation.canTurnUpright(context) // a car screen (GitHub #155) gets the TV's fullscreen
    fun leaveFullscreen() { (context as? Activity)?.let { app.dayiplayer.ui.phone.Rotation.fullscreen(it, on = false) } }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    // "Screen off" (Reddit, for music channels): black over everything, the sound goes on; the next key or tap undoes it,
    // and that key's release is swallowed too, so the waking press does nothing else.
    var screenOff by remember { mutableStateOf(false) }
    var wakeKey by remember { mutableStateOf<Int?>(null) }
    // While swiping at the side: which (-1 brightness, 1 volume) and how much (0..1), shown in Dayi Player's own indicator.
    var sideLevel by remember { mutableStateOf<Pair<Int, Float>?>(null) }
    LaunchedEffect(sideLevel) { if (sideLevel != null) { kotlinx.coroutines.delay(900); sideLevel = null } }

    val playback by engine.state.collectAsStateWithLifecycle()
    // Discussion #167: the size each source played at, for the Sources list (keyed as the player names it).
    LaunchedEffect(playback.channelKey, playback.videoHeight, playback.isPlaying) { playback.channelKey?.takeIf { playback.isPlaying && playback.videoHeight > 0 }?.let { vm.seenHeights[it] = playback.videoHeight } }
    val overlay by vm.overlay.collectAsStateWithLifecycle()
    val current by vm.current.collectAsStateWithLifecycle()
    val pending by vm.pending.collectAsStateWithLifecycle()
    val category by vm.category.collectAsStateWithLifecycle()
    val playlist by vm.playlist.collectAsStateWithLifecycle()
    val hasGuide by remember(playlist?.id) { playlist?.id?.let { graph.db.channels().hasGuide(it) } ?: kotlinx.coroutines.flow.flowOf(false) }
        .collectAsStateWithLifecycle(false)
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val listTags = app.dayiplayer.ui.components.LocalListTags.current
    val groups by vm.groups.collectAsStateWithLifecycle()
    val favorites by vm.favoriteKeys.collectAsStateWithLifecycle()
    val catchup by graph.player.catchup.collectAsStateWithLifecycle()
    // Between live TV and the archive: the card that says what is opening.
    val switching by graph.player.switching.collectAsStateWithLifecycle()
    LaunchedEffect(current?.epgRef) { current?.epgRef?.let { vm.loadNowNext(listOf(it)) } }
    val customGroups by vm.customGroups.collectAsStateWithLifecycle()
    app.dayiplayer.ui.guide.FollowCustomGroup(category, customGroups) { vm.selectCategory(it) }
    var sheet by remember { mutableStateOf<SheetTarget?>(null) }
    // Remote buttons → "Programme details": the guide's details window for the programme on air.
    var programmeDetails by remember { mutableStateOf<app.dayiplayer.ui.guide.FocusBlock?>(null) }
    // The channel menu closed over the channel list: focus goes back to the row it was opened on (it was lost).
    var listRefocus by remember { mutableStateOf(0) }
    var pickingLists by remember { mutableStateOf(false) }
    var railRefocus by remember { mutableStateOf(0) }
    var sheetWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(sheet == null) {
        if (sheet != null) sheetWasOpen = true
        else if (sheetWasOpen) { sheetWasOpen = false; if (overlay is Overlay.Panel) listRefocus++ }
    }
    val numberText by vm.numberText.collectAsStateWithLifecycle()
    val toast by vm.toast.collectAsStateWithLifecycle()
    val showStats by vm.showStats.collectAsStateWithLifecycle()
    val sleepMinutes by graph.player.sleepMinutes.collectAsStateWithLifecycle()
    // A recording of the channel on screen (REC badge, and "Stop recording" in the options).
    val activeRecordings by remember { graph.db.recordings().observeActive() }.collectAsStateWithLifecycle(emptyList())
    // The channel couldn't play and plays from another playlist: record and "Other player" use the link that works.
    val playingFrom by graph.player.playingFrom.collectAsStateWithLifecycle()
    val sourceCount by vm.sourceCount.collectAsStateWithLifecycle()
    val served = playingFrom?.channel
    val recordingNow = current?.let { c ->
        activeRecordings.firstOrNull { r ->
            r.status == app.dayiplayer.data.db.RecordingStatus.RECORDING && listOfNotNull(c, served).any { r.playlistId == it.playlistId && r.stableKey == it.stableKey }
        }
    }
    val settings by graph.settings.screenSettings.collectAsStateWithLifecycle(graph.settings.latest)
    val showCatchup = app.dayiplayer.ui.guide.rememberShowCatchup(playlist?.id, settings.showCatchupGroup)

    val rootFocus = remember { FocusRequester() }
    val okPress = remember { LongPressDetector() }
    val presses = remember { HashMap<Int, RemotePress>() } // Remote buttons with a double-press or hold action
    val keyScope = rememberCoroutineScope()
    var panelIndex by remember { mutableIntStateOf(0) }
    // In the channel list, moving through the groups shows that group's channels after a short pause.
    var browsing by remember { mutableStateOf<Category?>(null) }
    LaunchedEffect(browsing) {
        val c = browsing ?: return@LaunchedEffect
        delay(300)
        if (c != category) {
            vm.selectCategory(c, save = false)
            // Start on the playing channel if this group has it, else on the first row.
            panelIndex = current?.let { vm.positionOf(c, it) } ?: 0
        }
    }

    MatchRefreshRate(enabled = settings.matchRefreshRate, frameRate = playback.frameRate)
    LaunchedEffect(Unit) { graph.longBack.collect { vm.close() } }
    val inPip by graph.player.inPip.collectAsStateWithLifecycle()
    LaunchedEffect(inPip) { if (inPip) vm.close() }
    LifecycleStartEffect(Unit) {
        vm.ensurePlaying()
        onStopOrDispose { }
    }

    val inFullscreen = overlay == Overlay.None || overlay == Overlay.Banner
    var videoRect by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    DisposableEffect(inFullscreen) {
        graph.player.fullscreenVisible = inFullscreen
        onDispose { graph.player.fullscreenVisible = false }
    }
    var lastInputAt by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    val menuOpen = overlay == Overlay.Options || overlay == Overlay.More
    // "Close the channel list and options after N s": an idle panel closes by itself.
    LaunchedEffect(overlay, settings.panelTimeoutSec, lastInputAt, playback.isPaused) {
        val seconds = settings.panelTimeoutSec
        if (seconds > 0 && (overlay is Overlay.Panel || menuOpen)) {
            delay(seconds * 1_000L)
            vm.close()
        }
    }
    LaunchedEffect(inFullscreen, playback.error) {
        if (inFullscreen && playback.error == null) focusSoon(rootFocus)
    }

    fun openPanel(categories: Boolean) {
        val ch = current
        if (ch == null) { vm.open(Overlay.Panel(categories)); return }
        graph.appScope.launch {
            panelIndex = vm.positionOf(category, ch)
            vm.open(Overlay.Panel(categories))
        }
    }

    /** Another playlist: its groups open beside the first one's channels, so the other groups are in view too (as in the guide). */
    fun switchPlaylist(id: Long) {
        browsing = null
        vm.close()
        vm.switchPlaylist(id) {
            // Something else was opened meanwhile: leave it up.
            if (vm.overlay.value == Overlay.None || vm.overlay.value == Overlay.Banner) {
                panelIndex = current?.let { vm.positionOf(vm.category.value, it) } ?: 0
                vm.open(Overlay.Panel(categoriesFocused = true))
            }
        }
    }

    // The TV guide, or the channel list when the viewer turned the guide off.
    // Opened from the video (Right, the Guide key, a card or button): Back in the guide comes back here (GitHub #63).
    fun showGuide() { app.dayiplayer.ui.guide.GuideLaunch.fromVideo = true; nav.push(Screen.Guide) }
    fun openGuide() { if (settings.guideScreen) showGuide() else openPanel(categories = false) }

    // The channel list on what was watched last, as picking "Recent" in the groups does.
    fun openRecent() {
        browsing = null
        vm.selectCategory(app.dayiplayer.data.Category.Recent)
        val ch = current
        if (ch == null) { panelIndex = 0; vm.open(Overlay.Panel(categoriesFocused = false)); return }
        graph.appScope.launch {
            panelIndex = vm.positionOf(app.dayiplayer.data.Category.Recent, ch)
            vm.open(Overlay.Panel(categoriesFocused = false))
        }
    }

    // The player options: the cards in the options row, and the actions remote buttons can be given (Settings → Remote buttons).
    // Reddit (AXO831): the channels watched before the previous one, as cards after it (shown and hidden with it).
    val earlier by androidx.compose.runtime.produceState(emptyList<app.dayiplayer.data.db.ChannelEntity>(), current?.id, menuOpen) {
        value = vm.earlierChannels(setOfNotNull(current?.id, graph.player.previous.value?.id))
    }

    val libraryCount by remember(playlist?.id) { graph.library.shownCount(playlist?.id) }.collectAsStateWithLifecycle(0)
    val libraryKinds by remember(playlist?.id) { graph.library.shownKinds(playlist?.id) }.collectAsStateWithLifecycle(app.dayiplayer.data.LibraryKinds())
    // A game on the playing channel: the options show "This game" with its other channels (looked up while they're open).
    val game by produceState<ThisGame?>(null, current?.stableKey, menuOpen) {
        if (menuOpen) value = current?.let { c -> runCatching { thisGame(graph, c) }.getOrNull() }
    }
    val hasRecordings by remember { graph.db.recordings().observeAll() }.collectAsStateWithLifecycle(emptyList())
    val kidsOn by graph.profiles.kidsOn.collectAsStateWithLifecycle(false)

    /** The programme on air when live TV can go back to its beginning in the archive. */
    fun fromStartProgramme(): app.dayiplayer.data.db.ProgrammeEntity? {
        val c = current ?: return null
        if (catchup != null || settings.alwaysExternalPlayer) return null
        return c.epgRef?.let(vm.nowNext::get)?.now?.takeIf { graph.player.canGoBack(c, it.startMs, it.stopMs) }
    }

    /** Live TV into the archive of [p]: from its beginning, or [backMs] back from now (the rewind key). [banner]: the info bar tells where it is. */
    fun intoArchive(p: app.dayiplayer.data.db.ProgrammeEntity, backMs: Long? = null, banner: Boolean = true) {
        val c = current ?: return
        graph.appScope.launch {
            val pl = graph.playlists.get(c.playlistId)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                if (backMs == null) graph.player.playCatchup(c, pl, p.title, p.startMs, p.stopMs)
                else graph.player.rewindFromLive(c, pl, p.title, p.startMs, p.stopMs, backMs)
                if (banner) vm.showBanner()
            }
        }
    }

    // How far behind the live picture is, for the info bar and the options.
    val liveState = if (overlay == Overlay.Banner || menuOpen) rememberLiveState(engine, catchup) else LiveState()
    fun timeOf(ms: Long): String = app.dayiplayer.ui.clockTime(context, ms)

    fun optionItems(subtitle: String): List<OptionItem> {
        fun pick(tag: String, kind: PickerKind) { vm.lastOptionTag = tag; vm.open(Overlay.Picker(kind)) }
        val ch = current
        val chKey = ch?.let { "${it.playlistId}:${it.stableKey}" }
        return listOfNotNull(
            OptionItem("option_channels", t("Channels"), null) { vm.lastOptionTag = "option_channels"; openPanel(categories = false) },
            // With the guide turned off it stays here when the playlist has one: Right and Back keep their guide-less ways,
            // and Back from it returns to the channel (Reddit, Vincenz-G).
            if (settings.guideScreen || hasGuide) OptionItem("option_guide", t("TV guide"), null) { vm.close(); showGuide() } else null,
            // Discussion #15 (MagedShahen-0o0): with the guide turned off, Movies & Series was hard to reach on a TV.
            // One card, or one for each kind (Settings → Menus and groups).
            if (settings.showLibrary && libraryCount > 0 && !kidsOn && (settings.libraryTogether || libraryKinds.movies)) OptionItem("option_library", if (settings.libraryTogether) t("Movies & Series") else t("Movies"), null) {
                vm.close(); LibraryTab.pick(if (settings.libraryTogether) null else false); nav.push(Screen.Library)
            } else null,
            if (settings.showLibrary && libraryCount > 0 && !kidsOn && !settings.libraryTogether && libraryKinds.series) OptionItem("option_series", t("Series"), null) { vm.close(); LibraryTab.pick(true); nav.push(Screen.Library) } else null,
            // Reddit (polfrey1, Realistic-Balance310): recordings were only in the guide's side menu, and people didn't find them.
            if (settings.showRecordings && hasRecordings.isNotEmpty() && !kidsOn) OptionItem("option_recordings", t("Recordings"), null) { vm.close(); nav.push(Screen.Recordings) } else null,
            // Phones: a tap opens this menu straight away (GitHub #48), so leaving fullscreen is one of its first cards.
            if (phoneFullscreen) OptionItem("option_exit_fullscreen", t("Exit fullscreen"), null) { vm.close(); leaveFullscreen() } else null,
            // TVs: the same way out, also for touch screens in the TV layout that have no Back key (discussion #43).
            // On every layout: a car box with a small screen counts as a phone and has no Back key (discussion #43).
            OptionItem("option_exit", t("Exit Dayı Player"), null) { (context as? Activity)?.finish() },
            // The channel's archive in one step (GitHub #16): the guide's "This channel" list, on what aired last.
            // Phones (GitHub #105, Denio-7: the card never showed though it was on): upright, the channel's own programme list.
            ch?.takeIf { settings.guideScreen && app.dayiplayer.core.catchup.Catchup.supported(app.dayiplayer.core.catchup.Catchup.effectiveType(it.catchupType, it.catchupSource, settings.catchupGuess), it.catchupSource) }?.let { c ->
                OptionItem("option_archive", t("Archive"), null) {
                    vm.close()
                    if (phoneFullscreen) { app.dayiplayer.ui.phone.PhoneHomeView.showProgrammes(c); leaveFullscreen() }
                    else { app.dayiplayer.ui.guide.GuideLaunch.archiveOf = c.stableKey; app.dayiplayer.ui.guide.GuideLaunch.fromVideo = true; nav.push(Screen.Guide) }
                }
            },
            OptionItem(
                "option_playpause", if (playback.isPaused) t("Play") else t("Pause"), if (playback.isPaused) t("Paused") else null,
                icon = if (playback.isPaused) Icons.Rounded.PlayArrow else null,
            ) {
                vm.lastOptionTag = "option_playpause"
                vm.togglePause()
            },
            // Also after rewinding live TV and playing on (Sofiane: back to live from the timeline).
            if (playback.isPaused || catchup != null || behindLive(engine.seekInfo(), archive = false)) OptionItem("option_live", t("Back to live"), liveState.behindMin?.let { tf("%d min behind", it) }, tint = Tokens.Live) {
                vm.lastOptionTag = "option_playpause"
                // From an archived programme: the channel live again; after a pause: the live edge.
                if (catchup != null) ch?.let { graph.player.tune(it, playlist?.userAgent) } else engine.goLive()
            } else null,
            fromStartProgramme()?.let { p -> OptionItem("option_from_start", t("Watch from start"), timeOf(p.startMs)) { vm.close(); intoArchive(p) } }
                ?: catchup?.let { c -> OptionItem("option_from_start", t("Watch from start"), timeOf(c.startMs)) { vm.lastOptionTag = "option_from_start"; engine.seekTo(0) } },
            // GitHub #87: a stream that froze starts again from here, without zapping away and back.
            if (ch != null) OptionItem("option_reload", t("Reload"), null) { vm.lastOptionTag = "option_reload"; vm.close(); graph.player.retry() } else null,
            // The first part of the track's name is enough here ("Turkish · Stereo").
            OptionItem("option_sound", t("Audio & subtitles"), (playback.audioLabel ?: t("Default")).substringBefore(" · ") + " · " + subtitle.substringBefore(" · ")) {
                vm.lastOptionTag = "option_sound"; vm.open(Overlay.Sound())
            },
            if (catchup != null) OptionItem("option_speed", t("Speed"), app.dayiplayer.ui.library.speedLabel(engine.speed)) { pick("option_speed", PickerKind.SPEED) } else null,
            graph.player.previous.value?.let { prev ->
                OptionItem("option_previous", t("Last channel"), app.dayiplayer.ui.components.markedName(prev.name, listTags[prev.playlistId])) { vm.lastOptionTag = "option_previous"; vm.close(); vm.previousChannel() }
            },
            *earlier.mapIndexed { i, c ->
                OptionItem("option_recent_${i + 1}", t("Recent"), app.dayiplayer.ui.components.markedName(c.name, listTags[c.playlistId])) { vm.lastOptionTag = "option_recent_${i + 1}"; vm.close(); vm.playEarlier(c) }
            }.toTypedArray(),
            if (app.dayiplayer.pipSupported) OptionItem("option_pip", t("Picture-in-picture"), null) {
                vm.lastOptionTag = "option_pip"
                vm.close()
                if ((context as? app.dayiplayer.MainActivity)?.enterPip() != true) vm.showToast(t("This TV doesn't support picture-in-picture"))
            } else null,
            OptionItem("option_display", t("Display"), settings.displayModeFor(chKey).label) { pick("option_display", PickerKind.DISPLAY) },
            OptionItem("option_zoom", t("Zoom"), "${settings.zoomPercent}%") { pick("option_zoom", PickerKind.ZOOM) },
            OptionItem(
                "option_quality", t("Quality"),
                if (playback.videoHeight > 0) "${playback.videoWidth} × ${playback.videoHeight}" else t("Automatic"),
            ) { pick("option_quality", PickerKind.QUALITY) },
            game?.takeIf { catchup == null }?.let { g -> OptionItem("option_this_game", t("This game"), g.title) { pick("option_this_game", PickerKind.THIS_GAME) } },
            if (catchup == null && (settings.repeatsAsSources || settings.mergeQualities || playlists.count { it.enabled } > 1)) OptionItem("option_sources", t("Sources"), sourceCount.takeIf { it > 1 }?.let { "${vm.currentLine()} / $it" }) {
                pick("option_sources", PickerKind.SOURCES)
            } else null,
            OptionItem("option_stats", t("Stats"), if (showStats) t("On") else t("Off")) { vm.lastOptionTag = "option_stats"; vm.toggleStats() },
            OptionItem("option_sleep", t("Sleep timer"), sleepMinutes?.let { tf("%d min left", it) } ?: t("Off")) { pick("option_sleep", PickerKind.SLEEP) },
            OptionItem("option_screen_off", t("Screen off"), null) { vm.close(); screenOff = true },
            OptionItem("option_multiview", t("Multi-view"), null) { vm.lastOptionTag = "option_multiview"; vm.close(); nav.push(Screen.MultiView) },
            // While an archive plays, Record saves that programme from the archive (#105, Denio-7), not the channel live.
            ch?.takeIf { settings.recordingAllowed && catchup != null && recordingNow == null }?.let {
                OptionItem("option_record", t("Record"), null) {
                    vm.lastOptionTag = "option_record"
                    vm.showToast(if (graph.player.recordArchive()) t("Recording started") else t("Recording failed"))
                }
            },
            ch?.takeIf { settings.recordingAllowed && (catchup == null || recordingNow != null) }?.let { c ->
                OptionItem("option_record", if (recordingNow != null) t("Stop recording") else t("Record"), if (recordingNow != null) "REC" else null, tint = Tokens.Danger.takeIf { recordingNow != null }) {
                    vm.lastOptionTag = "option_record"
                    val running = recordingNow
                    if (running != null) {
                        graph.appScope.launch { app.dayiplayer.data.record.Recordings.stop(context, running.id) }
                        vm.showToast(t("Recording stopped"))
                    } else {
                        // The programme on air (to its end), or an hour when the guide doesn't say.
                        val now = System.currentTimeMillis()
                        val programme = c.epgRef?.let(vm.nowNext::get)?.now
                        val until = programme?.stopMs?.takeIf { it > now + 5 * 60_000 }?.plus(app.dayiplayer.data.record.Recordings.lateMs(settings)) ?: (now + 60 * 60_000)
                        graph.appScope.launch { app.dayiplayer.data.record.Recordings.schedule(context, served ?: c, programme?.title ?: c.name, now, until) }
                        vm.showToast(tf("Recording until %s", app.dayiplayer.ui.clockTime(context, until)))
                    }
                }
            },
            ch?.let {
                OptionItem("option_favorite", t("Favorite"), if (it.stableKey in favorites) t("Added") else t("Not added"), tint = Tokens.Time.takeIf { _ -> it.stableKey in favorites }) {
                    vm.lastOptionTag = "option_favorite"
                    vm.toggleFavorite(it)
                }
            },
            ch?.let {
                OptionItem("option_external", t("Other player"), null) {
                    if (!ExternalPlayer.open(context, (served ?: it).streamUrl, it.name)) vm.showToast(t("No other video player is installed"))
                }
            },
            ch?.let { OptionItem("option_channel", t("Channel options"), null) { vm.lastOptionTag = "option_channel"; vm.close(); sheet = SheetTarget(it.playlistId, it, category, vm.nowNext[it.epgRef]?.now?.title) } },
            OptionItem("option_search", t("Search"), null) { vm.close(); nav.push(Screen.Search) },
            if (!kidsOn && settings.aiService != app.dayiplayer.data.ai.AiService.OFF && settings.menu.assistant) OptionItem("option_assistant", t("Ask Dayı Player"), null) { vm.close(); nav.push(Screen.Assistant) } else null,
            OptionItem("option_settings", t("Settings"), null) { vm.close(); nav.push(Screen.Settings) },
        )
    }

    val kidsProfile by graph.profiles.kidsOn.collectAsStateWithLifecycle(false)
    // Settings → Remote buttons: an action of the viewer's for a button.
    fun runAction(action: String) {
        when (action) {
            RemoteButtons.NOTHING -> Unit
            RemoteButtons.OPTIONS -> vm.open(Overlay.Options)
            RemoteButtons.INFO -> vm.showInfo()
            RemoteButtons.PROGRAMME_DETAILS -> current?.let { c ->
                val now = vm.nowNext[c.epgRef]?.now
                vm.close()
                programmeDetails = app.dayiplayer.ui.guide.FocusBlock(now?.startMs ?: 0L, now?.stopMs ?: 0L, now)
            }
            RemoteButtons.GROUPS -> openPanel(categories = true)
            RemoteButtons.RECENT -> openRecent()
            RemoteButtons.EXIT -> (context as? Activity)?.finish()
            RemoteButtons.LIBRARY -> if (!kidsProfile) { vm.close(); nav.push(Screen.Library) } // a viewer's email: no key went there
            RemoteButtons.CHANNEL_UP -> vm.zap(forward = true)
            RemoteButtons.CHANNEL_DOWN -> vm.zap(forward = false)
            RemoteButtons.NEXT_PLAYLIST, RemoteButtons.PREVIOUS_PLAYLIST -> {
                val enabled = vm.playlists.value.filter { it.enabled }
                RemoteButtons.stepPlaylist(enabled.map { it.id }, settings.activePlaylistId, forward = action == RemoteButtons.NEXT_PLAYLIST)
                    ?.let { id -> switchPlaylist(id); enabled.firstOrNull { it.id == id }?.let { vm.showToast(it.name) } }
                    ?: vm.showToast(t("There is no other playlist"))
            }
            // One panel since the short bar; each button goes to its own part of it.
            "option_audio" -> vm.open(Overlay.Sound(SoundPart.AUDIO))
            "option_subtitles" -> vm.open(Overlay.Sound(SoundPart.SUBTITLES))
            "option_audio_sync" -> vm.open(Overlay.Sound(SoundPart.AUDIO_SYNC))
            "option_subtitle_sync" -> vm.open(Overlay.Sound(SoundPart.SUBTITLE_SYNC))
            "option_guide" -> openGuide() // the channel list when the guide is turned off
            else -> optionItems(subtitle = "").firstOrNull { it.tag == action }?.onClick?.invoke()
        }
    }

    var archiveSkipAt by remember { mutableLongStateOf(0L) }
    var skipPressAt by remember { mutableLongStateOf(-1L) } // when the Left/Right that skips went down
    // Watching the past (the archive, or live TV paused or rewound): Left/Right skip instead of opening the list and guide.
    fun canSkip() = engine.seekInfo().let { it != null && behindLive(it, archive = catchup != null) }
    // Held until it reached the live picture: the rest of that press opens nothing.
    fun skipStillHeld(native: AndroidKeyEvent) = native.repeatCount > 0 && native.downTime == skipPressAt
    // A held Left/Right: a few steps a second whatever the remote's repeat rate, growing while held (GitHub #81).
    fun archiveSkip(native: AndroidKeyEvent, back: Boolean) {
        skipPressAt = native.downTime
        if (native.repeatCount > 0 && native.eventTime - archiveSkipAt < 250) return
        archiveSkipAt = native.eventTime
        val step = archiveStepSec(native.eventTime - native.downTime, settings.archiveSkipSec) * 1_000L
        engine.seekBy(if (back) -step else step)
        vm.showBanner()
    }

    fun defaultKey(native: AndroidKeyEvent): Boolean {
        val down = native.action == AndroidKeyEvent.ACTION_DOWN
        // The error card's buttons sit in a row: Left/Right move between them (Up/Down still zap).
        if (playback.issue != null && (native.keyCode == AndroidKeyEvent.KEYCODE_DPAD_LEFT || native.keyCode == AndroidKeyEvent.KEYCODE_DPAD_RIGHT)) return false
        when (native.keyCode) {
            AndroidKeyEvent.KEYCODE_DPAD_CENTER, AndroidKeyEvent.KEYCODE_ENTER, AndroidKeyEvent.KEYCODE_NUMPAD_ENTER -> {
                when (okPress.onKey(native)) {
                    // "OK opens the channel list" (Settings): the list on the playing channel, as TiviMate has it.
                    KeyAction.Short -> if (!vm.commitPeek()) {
                        when {
                            settings.okOpensChannelList -> openPanel(categories = false)
                            settings.okShowsInfo -> vm.showInfo() // hides by itself (a viewer's email)
                            else -> vm.open(Overlay.Options)
                        }
                    }
                    KeyAction.Long -> vm.open(Overlay.Options)
                    KeyAction.None -> Unit
                }
                return true
            }
            // "Swap channel up and down" (Settings) turns these the other way round.
            AndroidKeyEvent.KEYCODE_DPAD_UP, AndroidKeyEvent.KEYCODE_CHANNEL_UP, AndroidKeyEvent.KEYCODE_PAGE_UP -> {
                if (down && native.repeatCount % 3 == 0) vm.zap(forward = !settings.invertChannelKeys)
                return true
            }
            // Down zaps back, mirroring Up (the default); the "Up: next channel · Down: options" setting makes it open the options.
            AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                if (settings.upDownMode == UpDownMode.ZAP) {
                    if (down && native.repeatCount % 3 == 0) vm.zap(forward = settings.invertChannelKeys)
                } else if (down && native.repeatCount == 0) {
                    vm.open(Overlay.Options)
                }
                return true
            }
            AndroidKeyEvent.KEYCODE_CHANNEL_DOWN, AndroidKeyEvent.KEYCODE_PAGE_DOWN -> {
                if (down && native.repeatCount % 3 == 0) vm.zap(forward = settings.invertChannelKeys)
                return true
            }
            // Info bar opened with Info: Left/Right look at the previous/next channel's programme; OK switches to it.
            AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                when {
                    settings.leftRightZap -> if (down && native.repeatCount % 3 == 0) vm.zap(forward = false)
                    !down -> Unit
                    // In the archive Left/Right skip back and ahead (GitHub #53), as they do behind live; the channel list and
                    // guide are in the options.
                    canSkip() -> archiveSkip(native, back = true)
                    skipStillHeld(native) -> Unit
                    overlay == Overlay.Banner && vm.canPeek -> vm.peek(forward = false)
                    // The channel list first; Left again opens the categories.
                    else -> openPanel(categories = false)
                }
                return true
            }
            AndroidKeyEvent.KEYCODE_LAST_CHANNEL -> { if (down) vm.previousChannel(); return true }
            AndroidKeyEvent.KEYCODE_MEDIA_STOP -> { if (down) { graph.player.stop(); if (settings.guideScreen) nav.push(Screen.Guide) }; return true }
            AndroidKeyEvent.KEYCODE_DPAD_RIGHT, AndroidKeyEvent.KEYCODE_GUIDE, AndroidKeyEvent.KEYCODE_TV_INPUT -> {
                val right = native.keyCode == AndroidKeyEvent.KEYCODE_DPAD_RIGHT
                when {
                    right && settings.leftRightZap -> if (down && native.repeatCount % 3 == 0) vm.zap(forward = true)
                    !down -> Unit
                    right && canSkip() -> archiveSkip(native, back = false)
                    right && skipStillHeld(native) -> Unit
                    right && overlay == Overlay.Banner && vm.canPeek -> vm.peek(forward = true)
                    else -> openGuide()
                }
                return true
            }
            AndroidKeyEvent.KEYCODE_MENU, AndroidKeyEvent.KEYCODE_SETTINGS -> { if (down) vm.open(Overlay.Options); return true }
            AndroidKeyEvent.KEYCODE_INFO -> { if (down) vm.showInfo(); return true }
            AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, AndroidKeyEvent.KEYCODE_MEDIA_PLAY, AndroidKeyEvent.KEYCODE_MEDIA_PAUSE -> {
                if (down) {
                    val paused = playback.isPaused
                    if (native.keyCode == AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
                        (native.keyCode == AndroidKeyEvent.KEYCODE_MEDIA_PLAY && paused) ||
                        (native.keyCode == AndroidKeyEvent.KEYCODE_MEDIA_PAUSE && !paused)
                    ) vm.togglePause()
                }
                return true
            }
            AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD, AndroidKeyEvent.KEYCODE_MEDIA_SKIP_FORWARD,
            AndroidKeyEvent.KEYCODE_MEDIA_REWIND, AndroidKeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD -> {
                if (engine.seekInfo() == null) {
                    // Live TV that can't be rewound: back goes into the archive of the programme on air.
                    val back = native.keyCode == AndroidKeyEvent.KEYCODE_MEDIA_REWIND || native.keyCode == AndroidKeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD
                    val p = if (back) fromStartProgramme() else null
                    if (p == null) return false
                    if (down && native.repeatCount == 0) intoArchive(p, backMs = settings.archiveSkipSec * 1_000L)
                    return true
                }
                if (down) {
                    val forward = native.keyCode == AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD || native.keyCode == AndroidKeyEvent.KEYCODE_MEDIA_SKIP_FORWARD
                    val step = if (catchup != null) settings.archiveSkipSec * 1_000L else 10_000L
                    engine.seekBy(if (forward) step else -step)
                    vm.showBanner()
                }
                return true
            }
            AndroidKeyEvent.KEYCODE_SEARCH -> { if (down) nav.push(Screen.Search); return true }
            in AndroidKeyEvent.KEYCODE_0..AndroidKeyEvent.KEYCODE_9 -> {
                if (down) vm.digit(native.keyCode - AndroidKeyEvent.KEYCODE_0)
                return true
            }
            in AndroidKeyEvent.KEYCODE_NUMPAD_0..AndroidKeyEvent.KEYCODE_NUMPAD_9 -> {
                if (down) vm.digit(native.keyCode - AndroidKeyEvent.KEYCODE_NUMPAD_0)
                return true
            }
        }
        return false
    }

    // A press of a button with no action of its own (but a double-press or hold one): what the button always does.
    fun defaultPress(code: Int) {
        val at = SystemClock.uptimeMillis()
        defaultKey(AndroidKeyEvent(at, at, AndroidKeyEvent.ACTION_DOWN, code, 0))
        defaultKey(AndroidKeyEvent(at, at, AndroidKeyEvent.ACTION_UP, code, 0))
    }

    fun handleKey(native: AndroidKeyEvent): Boolean {
        val down = native.action == AndroidKeyEvent.ACTION_DOWN
        val code = native.keyCode
        // A dialog is up (channel sheet, picker): nothing here may zap behind it. The zapping keys stop here; every other
        // key (arrows, OK) goes on to the dialog's rows, as the focus moves only after this handler lets a key go.
        if (sheet != null || programmeDetails != null || pickingLists || overlay is Overlay.Picker) {
            return when (code) {
                AndroidKeyEvent.KEYCODE_CHANNEL_UP, AndroidKeyEvent.KEYCODE_PAGE_UP,
                AndroidKeyEvent.KEYCODE_CHANNEL_DOWN, AndroidKeyEvent.KEYCODE_PAGE_DOWN,
                in AndroidKeyEvent.KEYCODE_0..AndroidKeyEvent.KEYCODE_9,
                in AndroidKeyEvent.KEYCODE_NUMPAD_0..AndroidKeyEvent.KEYCODE_NUMPAD_9,
                -> true
                else -> false
            }
        }
        // Settings → Remote buttons: a button given its own actions does those; the others work as always.
        // OK, the arrows and CH± only in advanced mode (Back never: holding it brings the normal keys back).
        if (RemoteButtons.KEYS.any { it.first == code } || (settings.remoteAdvanced && RemoteButtons.ADVANCED_KEYS.any { it.first == code })) {
            val single = settings.buttonActions[code]
            val double = settings.buttonDoubleActions[code]
            val long = settings.buttonLongActions[code]
            if (double != null || long != null) {
                val press = presses.getOrPut(code) { RemotePress() }
                fun single() { if (single != null) runAction(single) else defaultPress(code) }
                if (press.expire(native.eventTime) != null) single()
                when (press.onKey(down, native.repeatCount, native.eventTime, hasDouble = double != null, hasLong = long != null)) {
                    RemotePress.Kind.LONG -> runAction(long!!)
                    RemotePress.Kind.DOUBLE -> runAction(double!!)
                    RemotePress.Kind.SINGLE -> single()
                    null -> if (!down && press.waiting) keyScope.launch {
                        delay(RemoteButtons.DOUBLE_PRESS_MS)
                        if (press.expire(SystemClock.uptimeMillis()) != null) single()
                    }
                }
                return true
            }
            if (single != null) {
                if (down && native.repeatCount == 0) runAction(single)
                return true
            }
        }
        return defaultKey(native)
    }

    // Back: close the top overlay, otherwise show the TV guide (the channel keeps playing in its preview).
    // Without the guide, Back leaves the app (after a second press, unless that is turned off).
    var lastBackAt by remember { mutableLongStateOf(0L) }
    // Left goes in (video → channels → groups), Back steps one out.
    fun goHome() { vm.close(); app.dayiplayer.ui.TopBarState.focus(); nav.push(Screen.Guide) }
    // One swipe past the groups: a phone turns upright to the Live screen with its menu, anything
    // that works like a TV opens the guide with its top bar.
    fun toMainScreen() { if (phoneFullscreen) { vm.close(); leaveFullscreen() } else goHome() }
    /** Back from the video itself. */
    fun leaveVideo() {
        val turned = app.dayiplayer.ui.phone.Rotation.buttonFullscreen || app.dayiplayer.ui.phone.Rotation.uprightFullscreen.value
        when {
            // A game or channel started in Sports: back to where it was started, turning an upright phone back on the way.
            nav.previous == Screen.Sports -> {
                if (phoneFullscreen && turned) leaveFullscreen()
                nav.back()
            }
            phoneFullscreen -> leaveFullscreen()
            // Sports Mode: Sports is the home Back returns to.
            app.dayiplayer.ui.search.SportsMode.on -> nav.push(Screen.Sports)
            else -> nav.push(Screen.Guide)
        }
    }
    fun closeMore() { vm.lastOptionTag = "option_more"; vm.open(Overlay.Options) }
    // From the groups back to the channels, by Right, OK or Back.
    fun closeRail() {
        // Straight after moving to a group: show that group (the debounce hadn't fired yet).
        val c = browsing
        browsing = null
        if (c != null && c != category) {
            vm.selectCategory(c)
            val ch = current
            graph.appScope.launch {
                panelIndex = ch?.let { vm.positionOf(c, it) } ?: 0
                vm.open(Overlay.Panel(categoriesFocused = false))
            }
        } else {
            vm.rememberGroup()
            vm.open(Overlay.Panel(categoriesFocused = false))
        }
    }
    // Phones/tablets: a double tap at either side of the picture moves 10 seconds, on live TV and in the archive.
    fun videoUncovered(): Boolean = formFactor != app.dayiplayer.ui.FormFactor.TV && inFullscreen && !screenOff && sheet == null && programmeDetails == null &&
        (overlay == Overlay.None || overlay == Overlay.Banner || overlay == Overlay.Options)
    val taps = rememberDoubleTapSeek(
        canSeek = { forward ->
            videoUncovered() && engine.seekInfo().let { info ->
                if (forward) info != null && behindLive(info, catchup != null) else info != null || fromStartProgramme() != null
            }
        },
        onSeek = { forward ->
            if (engine.seekInfo() != null) { engine.seekBy(if (forward) DOUBLE_TAP_SEEK_MS else -DOUBLE_TAP_SEEK_MS); true }
            else { fromStartProgramme()?.let { intoArchive(it, DOUBLE_TAP_SEEK_MS, banner = true) }; false }
        },
        // A tap opens the options with the programme on now (GitHub #48); another tap on the video closes them.
        onTap = { if (overlay == Overlay.None || overlay == Overlay.Banner) vm.open(Overlay.Options) else vm.close() },
    )

    BackHandler(enabled = LocalScreenActive.current) {
        when {
            programmeDetails != null -> programmeDetails = null
            sheet != null -> sheet = null
            pickingLists -> { pickingLists = false; railRefocus++ }
            overlay is Overlay.Picker || overlay is Overlay.Sound -> vm.backToMenu()
            overlay == Overlay.More -> closeMore()
            (overlay as? Overlay.Panel)?.categoriesFocused == true -> closeRail()
            !inFullscreen -> vm.close()
            overlay == Overlay.Banner -> vm.close()
            else -> leaveVideo()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .backgroundWithHole(Color.Black, { videoRect })
            .testTag("player_screen")
            .focusRequester(rootFocus)
            .onPreviewKeyEvent {
                lastInputAt = SystemClock.uptimeMillis()
                val native = it.nativeKeyEvent
                when {
                    screenOff -> { if (native.action == AndroidKeyEvent.ACTION_DOWN) { screenOff = false; wakeKey = native.keyCode }; true }
                    wakeKey == native.keyCode -> { if (native.action == AndroidKeyEvent.ACTION_UP) wakeKey = null; true }
                    else -> false
                }
            }
            .focusable()
            .onKeyEvent { if (inFullscreen) handleKey(it.nativeKeyEvent) else false }
            // Phones/tablets: tap shows touch controls, vertical swipe zaps. TVs never send these.
            // Any touch, also on a control, counts as use for the idle timers (seen first, never consumed).
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        if (e.changes.any { it.pressed }) lastInputAt = SystemClock.uptimeMillis() // a hovering mouse isn't use
                    }
                }
            }
            .seekTaps(taps)
            // Sideways swipes work as Left does on the remote: from the video the channel list, from the list its
            // groups, from the groups the main screen. A swipe back steps out again.
            .onSwipe(
                enabled = !screenOff && sheet == null && programmeDetails == null && (inFullscreen || overlay is Overlay.Panel),
                onSwipeBack = {
                    (overlay as? Overlay.Panel)?.let { if (it.categoriesFocused) vm.open(Overlay.Panel(categoriesFocused = false)) else vm.close() }
                },
            ) {
                val panel = overlay as? Overlay.Panel
                when {
                    panel == null -> openPanel(categories = false)
                    panel.categoriesFocused -> toMainScreen()
                    else -> vm.open(Overlay.Panel(categoriesFocused = true))
                }
            }
            .sideSwipes(settings.touchSideGestures, onLevel = { sideLevel = it }) { forward ->
                haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.GestureThresholdActivate)
                vm.zap(forward = forward)
            },
    ) {
        val channelKey = current?.let { "${it.playlistId}:${it.stableKey}" }
        // Channel list in preview mode: the video moves into a window at the top right.
        val previewFits = PreviewLayout.fits(androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp, settings.programmesBesideList)
        val preview = settings.listPreview && previewFits && overlay is Overlay.Panel
        val videoModifier = if (preview) {
            Modifier.align(Alignment.TopEnd).padding(Tokens.SafeMargin)
                .width(PreviewLayout.videoWidth(androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp)).aspectRatio(16f / 9f)
        } else {
            Modifier.fillMaxSize()
        }
        VideoSlot(settings.displayModeFor(channelKey), settings.zoomPercent, videoModifier, blackOnSwitch = settings.blackOnSwitch, onBounds = { videoRect = it })
        if (showStats) StatsOverlay(engine, rememberNetSpeed(engine, true))
        sideLevel?.let { (zone, level) -> SideLevelIndicator(zone, level, Modifier.align(if (zone < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 48.dp)) }

        // Switching: the previous channel's picture is still on screen (TextureView), so the spinner waits.
        val holdingLastFrame = settings.videoTextureView && !settings.blackOnSwitch &&
            playback.retrying == 0 && playback.notice == null && ChannelSwitch.holdingRecent()
        // A reconnect or a notice says more than the card does.
        val card = switching?.takeIf { playback.error == null && playback.retrying == 0 && playback.notice == null }
        if (card != null) ArchiveSwitchCard(card)
        else if (playback.isBuffering && !playback.isPaused && playback.error == null && !holdingLastFrame) BufferingIndicator(playback.retrying, playback.notice)
        if (playback.isPaused) PausedBadge()
        if (recordingNow != null && inFullscreen) {
            app.dayiplayer.ui.components.Text(
                "● REC", modifier = Modifier.align(Alignment.TopStart).padding(28.dp).testTag("rec_badge"),
                style = androidx.compose.ui.text.TextStyle(color = Tokens.Danger, fontSize = Tokens.CaptionSize, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
            )
        }
        // Watching a catch-up: with no overlay up, a catch-up looks exactly like live. A badge in the
        // corner opposite the REC one says which one it is.
        if (catchup != null && inFullscreen && settings.catchupBadge) { // GitHub #105 (Denio-7): it can be turned off
            app.dayiplayer.ui.components.Text(
                // On a dark backing: grey text alone vanished on bright pictures (checked on screen).
                t("Catch-up"), modifier = Modifier.align(Alignment.TopEnd).padding(28.dp)
                    .background(Color.Black.copy(alpha = 0.6f), Tokens.SmallShape).padding(horizontal = 10.dp, vertical = 4.dp).testTag("catchup_badge"),
                style = androidx.compose.ui.text.TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
            )
        }

        val bannerChannel = pending ?: current
        // Groups that count from 1 (discussion #56): the banner and the options show the channel's place there too.
        val fromOne = app.dayiplayer.data.numbersFromOne(category, settings.numberEachGroup, settings.numberFavorites)
        val bannerPlace by androidx.compose.runtime.produceState<Int?>(null, bannerChannel?.id, category, fromOne) {
            value = bannerChannel?.takeIf { fromOne }?.let { vm.placeOf(category, it) }
        }
        // Measured only while an info line is on screen (the banner or the options), so the player isn't redrawn
        // every second for nothing; the first reading comes a moment after it opens.
        val bannerSpeed = rememberNetSpeed(engine, settings.showNetworkSpeed && (overlay == Overlay.Banner || overlay == Overlay.Options))
        // The top zones start under what already stands in the top corners: the REC and catch-up badges and the clock.
        val zonesTop = if (recordingNow != null || catchup != null && settings.catchupBadge ||
            settings.clockCorner == app.dayiplayer.data.ClockCorner.TOP_LEFT || settings.clockCorner == app.dayiplayer.data.ClockCorner.TOP_RIGHT
        ) 72.dp else 24.dp
        // The programme on air of a channel, for the line that shows how far it is.
        fun onAir(c: app.dayiplayer.data.db.ChannelEntity?): Pair<Long, Long>? = c?.epgRef?.let(vm.nowNext::get)?.now?.let { it.startMs to it.stopMs }
        when (val o = overlay) {
            Overlay.None -> Unit
            Overlay.Banner -> bannerChannel?.let {
                val from = playingFrom?.takeIf { pending == null }
                if (settings.infoBar.usesScreen) {
                    LiveZones(
                        it, it.epgRef?.let(vm.nowNext::get), playback, settings, now = app.dayiplayer.ui.components.rememberNow(),
                        source = if (from == null && settings.infoBar.showSource) SourceNames(playlist?.name, it.groupName) else null,
                        catchup = catchup, number = bannerPlace, speed = bannerSpeed, state = if (pending != null) LiveState() else liveState, top = zonesTop,
                    )
                }
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                    ZapBanner(
                        it, it.epgRef?.let(vm.nowNext::get), playback, settings.showChannelNumbers, requestInfo = { ref -> vm.loadNowNext(listOf(ref)) },
                        source = playingFrom?.takeIf { pending == null }?.let { from ->
                            // A link of the same channel (multi-source) shows as a line; another playlist keeps its name.
                            SourceNames(
                                if (from.playlist.id == current?.playlistId && sourceCount > 1) tf("Link %d", vm.currentLine())
                                else tf("Playing from %s", from.playlist.name),
                                group = null, note = true,
                            )
                        }
                            ?: if (settings.infoBar.showSource) SourceNames(playlist?.name, it.groupName) else null,
                        line = {
                            // While zapping the engine still plays the channel before.
                            if (pending != null) onAir(it)?.let { p -> ProgrammeLine(p) }
                            else SeekBar(engine, interactive = false, span = catchup?.let { c -> c.startMs to c.stopMs }, programme = onAir(it))
                        },
                        state = if (pending != null) LiveState() else liveState,
                        catchup = catchup,
                        number = bannerPlace,
                        pixels = settings.showPixelResolution,
                        speed = bannerSpeed,
                        layout = settings.infoBar,
                    )
                }
            }
            is Overlay.Panel -> {
                val items = vm.channels.collectAsLazyPagingItems()
                val liveLists = app.dayiplayer.ui.guide.rememberLiveLists(settings, playlists, playlist?.id)
                ChannelPanel(
                    channels = items,
                    category = category,
                    current = current,
                    categoriesFocused = o.categoriesFocused,
                    railEntries = remember(groups, playlists, playlist?.id, customGroups, settings.showAllChannels, settings.showFavoritesGroup, settings.showRecentGroup, hasGuide, settings.sportsScores, settings.showSports, settings.favoritesOnly, showCatchup, settings.playlistSections, settings.allPlaylistsChannels, liveLists, settings.pinHash, settings.lockedGroups, settings.menu.live) {
                        val flat = railEntries(
                            groups, playlists, playlist?.id, customGroups,
                            settings.showAllChannels, settings.showFavoritesGroup, settings.showRecentGroup, sports = settings.showSports && (hasGuide || settings.sportsScores), favoritesOnly = settings.favoritesOnly, showCatchup = showCatchup,
                            allPlaylistsChannels = settings.allPlaylistsChannels,
                        )
                        val listed = when {
                            liveLists.isNotEmpty() -> shownRail(railCombined(flat, liveLists, playlist?.id, if (settings.pinHash != null) settings.lockedGroups else emptySet()), settings.menu.live.closed)
                            settings.playlistSections -> railTree(flat, playlists, playlist?.id)
                            else -> flat
                        }
                        if (playlists.count { it.enabled } > 1 && !settings.favoritesOnly) listOf(RailEntry.Lists(app.dayiplayer.ui.guide.liveChipLabel(liveLists, settings, playlist?.name))) + listed else listed
                    },
                    railRefocus = railRefocus,
                    onRowMenu = { ch -> sheet = SheetTarget(ch.playlistId, ch, category) },
                    onGroupMenu = { c -> playlist?.id?.let { sheet = SheetTarget(graph.channels.playlistOf(c, it), null, c) } },
                    refocus = listRefocus,
                    wrap = settings.wrapLists,
                    favorites = favorites,
                    nowNext = vm.nowNext,
                    showNumbers = settings.showChannelNumbers,
                    numberFromOne = fromOne,
                    showProgramme = settings.listShowProgramme,
                    showDescription = settings.listShowDescription,
                    initialIndex = panelIndex,
                    requestNowNext = vm::loadNowNext,
                    onTune = { ch ->
                        when {
                            ch.stableKey == current?.stableKey && ch.playlistId == current?.playlistId -> vm.close()
                            settings.alwaysExternalPlayer -> { if (!ExternalPlayer.open(context, ch.streamUrl, ch.name, useRemembered = true)) vm.showToast(t("No other video player is installed")) }
                            else -> { vm.tune(ch); if (!settings.stayOnList) vm.close() }
                        }
                    },
                    autoplayDelaySec = settings.autoplayDelaySec,
                    onAutoplay = { ch -> if (ch.stableKey != current?.stableKey || ch.playlistId != current?.playlistId) vm.tune(ch) },
                    onRail = { entry ->
                        when (entry) {
                            RailEntry.Search -> { vm.close(); nav.push(Screen.Search) }
                            RailEntry.Sports -> { vm.close(); nav.push(Screen.Sports) }
                            RailEntry.Settings -> { vm.close(); nav.push(Screen.Settings) }
                            is RailEntry.SwitchPlaylist -> switchPlaylist(entry.playlist.id)
                            is RailEntry.Header -> Unit // the list opens and closes its section itself
                            is RailEntry.Lists -> pickingLists = true
                            is RailEntry.ListHeader -> {
                                val id = entry.header.playlist.id
                                if (entry.header.locked) graph.player.needsPlaylistPin(id) { railRefocus++ }
                                else graph.appScope.launch { graph.settings.update { it.copy(menu = it.menu.copy(live = it.menu.live.copy(closed = app.dayiplayer.ui.guide.toggledList(it.menu.live.closed, id)))) } }
                            }
                            is RailEntry.Pick -> {
                                browsing = null
                                vm.selectCategory(entry.category)
                                val ch = current
                                if (ch == null) panelIndex = 0
                                graph.appScope.launch {
                                    if (ch != null) panelIndex = vm.positionOf(entry.category, ch)
                                    vm.open(Overlay.Panel(categoriesFocused = false))
                                }
                            }
                        }
                    },
                    onOpenRail = { vm.open(Overlay.Panel(categoriesFocused = true)) },
                    onCloseRail = ::closeRail,
                    onBrowse = { browsing = it },
                    // Reports #154 #155: Left on a channel with an archive opens what it aired, as in TiviMate.
                    hasArchive = { c -> settings.leftToArchive && settings.guideScreen && app.dayiplayer.core.catchup.Catchup.supported(app.dayiplayer.core.catchup.Catchup.effectiveType(c.catchupType, c.catchupSource, settings.catchupGuess), c.catchupSource) },
                    onArchive = { c -> vm.close(); app.dayiplayer.ui.guide.GuideLaunch.archiveOf = c.stableKey; app.dayiplayer.ui.guide.GuideLaunch.fromVideo = true; nav.push(Screen.Guide) },
                    programmes = settings.programmesBesideList && PreviewLayout.roomForProgrammes(androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp),
                    details = settings.detailsBesideList,
                    descriptionUnderVideo = settings.listPreview && previewFits,
                    playable = { c, p ->
                        app.dayiplayer.core.catchup.Catchup.available(
                            app.dayiplayer.core.catchup.Catchup.effectiveType(c.catchupType, c.catchupSource, settings.catchupGuess), c.catchupSource, c.catchupDays,
                            p.startMs, p.stopMs, System.currentTimeMillis(),
                        )
                    },
                    // OK on a programme: an aired one plays from the archive, the one on now plays, a later one gets a reminder.
                    onProgramme = { c, p ->
                        val at = System.currentTimeMillis()
                        when {
                            p.stopMs <= at -> graph.appScope.launch {
                                val pl = graph.playlists.get(c.playlistId)
                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { if (graph.player.playCatchup(c, pl, p.title, p.startMs, p.stopMs)) vm.close() }
                            }
                            p.startMs <= at -> {
                                if (!ExternalPlayer.handOffIfAlways(context, settings.alwaysExternalPlayer, c.streamUrl, c.name) { vm.showToast(t("No other video player is installed")) }) vm.tune(c)
                                vm.close()
                            }
                            else -> graph.appScope.launch {
                                val set = app.dayiplayer.data.Reminders.toggle(context, graph.settings, c, p.title, p.startMs)
                                vm.showToast(if (set) tf("Reminder set for %s", app.dayiplayer.ui.guide.dayLabel(p.startMs, at) + " " + app.dayiplayer.ui.clockTime(context, p.startMs)) else t("Reminder cancelled"))
                            }
                        }
                    },
                )
            }
            Overlay.Options, Overlay.More -> {
                val ch = current
                val subtitle = remember(playback.channelKey, overlay, playback.tracksVersion) { engine.textTracks().firstOrNull { it.selected }?.label ?: t("Off") }
                val items = optionItems(subtitle)
                val shown = items.filter { (if (it.tag.startsWith("option_recent_")) "option_previous" else it.tag) !in settings.hiddenOptionCards }
                    .sortedBy { optionOrder(settings.optionCards, it.tag) }
                // A finger opened the options: its own layout. A remote on a box that counts as a tablet gets the TV's.
                val inputMode = androidx.compose.ui.platform.LocalInputModeManager.current
                val touch = remember { formFactor != app.dayiplayer.ui.FormFactor.TV && inputMode.inputMode == androidx.compose.ui.input.InputMode.Touch }
                val chosen = settings.chosenBar()
                val (inBar, rest) = if (touch) splitTouchOptions(shown, touchPills(), wideScreen(), chosen) else splitOptions(shown, chosen = chosen)
                // What the bar holds now, to start from when a card is moved for the first time. Play and pause keeps its
                // place where the finger's layout shows it in the middle.
                val shownBar = inBar.map { it.tag }.filter { it in DEFAULT_OPTION_CARDS } +
                    listOfNotNull("option_playpause".takeIf { p -> touch && shown.any { it.tag == p } })
                androidx.compose.runtime.SideEffect { lastShownBar = shownBar }
                fun hold(tag: String) {
                    if (tag == "option_more") { vm.close(); nav.push(Screen.OptionCards); return }
                    val card = shown.firstOrNull { it.tag == tag } ?: return
                    vm.lastOptionTag = tag
                    val at = rest.indexOfFirst { it.tag == tag }
                    val next = if (at < 0) null else (rest.getOrNull(at + 1) ?: rest.getOrNull(at - 1))?.tag
                    vm.heldCard = HeldCard(tag, card.title, at < 0, shownBar, next)
                    vm.open(Overlay.Picker(PickerKind.BUTTON))
                }
                if (o == Overlay.More) {
                    // Everything was moved out of it.
                    if (rest.isEmpty()) LaunchedEffect(Unit) { closeMore() }
                    else MorePanel(rest, vm.lastOptionTag, onUse = { vm.lastOptionTag = it }, onDismiss = { closeMore() }, onHold = ::hold, touch = touch)
                } else {
                    val bar = if (rest.isEmpty()) inBar else inBar + OptionItem("option_more", t("More"), null) { vm.open(Overlay.More) }
                    val info = ch?.epgRef?.let(vm.nowNext::get)
                    val requestInfo: (String) -> Unit = { ref -> vm.loadNowNext(listOf(ref)) }
                    val number = bannerPlace.takeIf { ch?.id == bannerChannel?.id }
                    val source = if (settings.infoBar.showSource) SourceNames(playlist?.name, ch?.groupName) else null
                    val line: @Composable () -> Unit = {
                        SeekBar(
                            engine, onUse = { lastInputAt = SystemClock.uptimeMillis() }, span = catchup?.let { it.startMs to it.stopMs },
                            archiveSkipSec = settings.archiveSkipSec,
                            onLive = { vm.close(); ch?.let { graph.player.tune(it, playlist?.userAgent) } },
                            stepButtons = false, programme = onAir(ch), keys = !touch,
                        )
                    }
                    if (touch) {
                        val movable = engine.seekInfo() != null
                        TouchControls(
                            channel = ch, info = info, playback = playback, showNumber = settings.showChannelNumbers, number = number,
                            catchup = catchup, state = liveState, options = shown, bar = bar, pixels = settings.showPixelResolution, speed = bannerSpeed, source = source,
                            requestInfo = requestInfo, onUse = { vm.lastOptionTag = it },
                            onBack = { vm.close(); leaveVideo() }, onPlayPause = { vm.togglePause() },
                            onRewind = if (movable) ({ engine.seekBy(-10_000) }) else fromStartProgramme()?.let { p -> { intoArchive(p, 10_000, banner = false) } },
                            onForward = if (movable && !liveState.live) ({ engine.seekBy(10_000) }) else null,
                            line = line, layout = settings.infoBar, onHold = ::hold,
                        )
                    } else {
                        if (ch != null && settings.infoBar.usesScreen) {
                            LiveZones(
                                ch, info, playback, settings, now = app.dayiplayer.ui.components.rememberNow(), source = source, catchup = catchup,
                                number = number, speed = bannerSpeed, state = liveState, top = zonesTop,
                            )
                        }
                        OptionsPanel(
                            channel = ch, info = info, playback = playback, showNumber = settings.showChannelNumbers, pixels = settings.showPixelResolution, speed = bannerSpeed,
                            requestInfo = requestInfo, options = bar, focusTag = vm.lastOptionTag, line = line, catchup = catchup, number = number,
                            onUse = { vm.lastOptionTag = it }, onHold = ::hold, wrap = settings.wrapLists, source = source, state = liveState, layout = settings.infoBar,
                        )
                    }
                }
            }
            is Overlay.Sound -> SoundPanel(o.part, engine, current, settings, onToast = vm::showToast, onDismiss = { vm.backToMenu() })
            is Overlay.Picker -> {
                fun done() = vm.backToMenu()
                fun save(change: (AppSettings) -> AppSettings) { graph.appScope.launch { graph.settings.update(change) } }
                when (o.kind) {
                    PickerKind.BUTTON, PickerKind.BUTTON_REPLACE -> vm.heldCard?.let { held ->
                        val buttons = settings.playerButtons(held.shownBar)
                        fun move(to: PlayerButtons, focus: String?) {
                            // Saved first: the panel comes back with the card already in its new place.
                            graph.appScope.launch {
                                graph.settings.update { it.with(to) }
                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                    vm.lastOptionTag = focus ?: "option_more"
                                    done()
                                }
                            }
                        }
                        if (o.kind == PickerKind.BUTTON_REPLACE) {
                            ChoiceDialog(
                                title = tf("The bar is full. Which one should \"%s\" replace?", held.title),
                                choices = buttons.bar.map { tag -> Choice(cardTitle(tag, settings), false) { move(buttons.toBar(held.tag, tag), held.next) } } +
                                    Choice(t("Cancel"), false) { done() },
                                tag = "button_replace", onDismiss = { done() },
                            )
                        } else {
                            // Left and right among the cards that are on the screen.
                            val beside = held.shownBar.sortedBy { optionOrder(buttons.bar, it) }.filter { it in buttons.bar }
                            val at = beside.indexOf(held.tag)
                            ChoiceDialog(
                                title = held.title,
                                choices = listOfNotNull(
                                    if (held.inBar) Choice(t("Move to More"), false) { move(buttons.toMore(held.tag), "option_more") }
                                    else Choice(t("Add to the bar"), false) {
                                        if (held.tag !in buttons.bar && buttons.bar.size >= BAR_LIMIT) vm.open(Overlay.Picker(PickerKind.BUTTON_REPLACE))
                                        else move(buttons.toBar(held.tag), held.next)
                                    },
                                    beside.getOrNull(at - 1)?.takeIf { held.inBar && at > 0 }?.let { other -> Choice(t("Move left"), false) { move(buttons.swap(held.tag, other), held.tag) } },
                                    beside.getOrNull(at + 1)?.takeIf { held.inBar && at >= 0 }?.let { other -> Choice(t("Move right"), false) { move(buttons.swap(held.tag, other), held.tag) } },
                                    Choice(t("Hide"), false) { move(buttons.hide(held.tag), if (held.inBar) "option_more" else held.next) },
                                    Choice(t("Edit all buttons"), false) { lastShownBar = held.shownBar; vm.close(); nav.push(Screen.OptionCards) },
                                ),
                                tag = "button_menu", onDismiss = { done() },
                            )
                        }
                    }
                    PickerKind.DISPLAY -> {
                        val key = current?.let { "${it.playlistId}:${it.stableKey}" }
                        var applyAll by remember(o) { mutableStateOf(key == null || key !in settings.channelDisplayModes) }
                        val effective = settings.displayModeFor(key)
                        ChoiceDialog(
                            title = t("Display"),
                            choices = DisplayMode.entries.map { m ->
                                Choice(m.label, m == effective) {
                                    save { s ->
                                        if (applyAll || key == null) s.copy(displayMode = m, channelDisplayModes = s.channelDisplayModes - (key ?: ""))
                                        else s.copy(channelDisplayModes = s.channelDisplayModes + (key to m))
                                    }
                                    done()
                                }
                            },
                            toggle = key?.let {
                                ToggleChoice(t("Apply to all channels"), applyAll) { on ->
                                    applyAll = on
                                    if (on) save { s -> s.copy(channelDisplayModes = s.channelDisplayModes - it) }
                                }
                            },
                            tag = "display_dialog", onDismiss = { done() },
                        )
                    }
                    PickerKind.ZOOM -> ChoiceDialog(
                        title = t("Zoom (all channels)"),
                        choices = ZOOM_STEPS.map { z -> Choice("$z%", z == settings.zoomPercent) { save { it.copy(zoomPercent = z) }; done() } },
                        tag = "zoom_dialog", onDismiss = { done() },
                    )
                    PickerKind.QUALITY -> {
                        val tracks = remember(o, playback.channelKey) { engine.videoTracks() }
                        val auto = remember(o) { engine.isAutoQuality() }
                        ChoiceDialog(
                            title = t("Quality"),
                            choices = listOf(Choice(t("Automatic"), auto) { engine.selectVideo(null); done() }) +
                                tracks.map { t -> Choice(t.label, !auto && t.selected) { engine.selectVideo(t); done() } },
                            tag = "quality_dialog", onDismiss = { done() },
                        )
                    }
                    PickerKind.SOURCES -> current?.let { ch ->
                        SourcesPicker(
                            ch, playback.channelKey, canAdd = playlists.any { it.enabled && it.id != ch.playlistId },
                            load = { vm.sources(ch) },
                            heightOf = { vm.seenHeights[it.channel.stableKey] ?: vm.seenHeights["${it.channel.playlistId}:${it.channel.stableKey}"] },
                            allowed = vm::allowed, onPlay = vm::playSource, onClose = { done() },
                        )
                    }
                    PickerKind.SPEED -> ChoiceDialog(
                        title = t("Speed"),
                        choices = app.dayiplayer.ui.library.SPEEDS.map { v -> Choice(app.dayiplayer.ui.library.speedLabel(v), v == engine.speed) { engine.setSpeed(v); done() } },
                        tag = "speed_dialog", onDismiss = { done() },
                    )
                    PickerKind.THIS_GAME -> {
                        val ch = current
                        val game = produceState<ThisGame?>(null, o) { value = ch?.let { runCatching { thisGame(graph, it) }.getOrNull() } ?: ThisGame("", emptyList()) }
                        game.value?.let { g ->
                            ChoiceDialog(
                                title = g.title.ifEmpty { t("This game") },
                                choices = g.channels.map { (c, why) -> Choice(c.name, c.stableKey == ch?.stableKey, detail = why) { if (c.stableKey != ch?.stableKey) vm.tune(c); done() } },
                                empty = t("No other channel shows this game."),
                                tag = "this_game_dialog", onDismiss = { done() },
                            )
                        }
                    }
                    PickerKind.SLEEP -> ChoiceDialog(
                        title = t("Sleep timer"),
                        choices = listOf(Choice(t("Off"), sleepMinutes == null) { graph.player.setSleepTimer(null); done() }) +
                            SLEEP_STEPS.map { m -> Choice(tf("%d min", m), false) { graph.player.setSleepTimer(m); vm.showToast(tf("Dayı Player will stop in %d min", m)); done() } },
                        tag = "sleep_dialog", onDismiss = { done() },
                    )
                }
            }
        }

        playback.issue?.let { issue ->
            ErrorCard(
                issue = issue,
                detail = playback.issueDetail,
                channel = current,
                onRetry = { graph.player.retry() },
                onNext = { vm.zap(forward = true) },
                onExternal = { current?.let { if (!ExternalPlayer.open(context, it.streamUrl, it.name)) vm.showToast(t("No other video player is installed")) } },
            )
        }
        programmeDetails?.let { app.dayiplayer.ui.guide.ProgrammeDetailsDialog(it) { programmeDetails = null } }
        sheet?.let { t -> ChannelSheet(t, onClose = { sheet = null }, onMessage = vm::showToast) }
        if (pickingLists) app.dayiplayer.ui.guide.LivePlaylistDialog(settings) { pickingLists = false; railRefocus++ }
        // "Clock on the video": always visible in fullscreen at the chosen corner.
        if (inFullscreen && settings.clockCorner != app.dayiplayer.data.ClockCorner.OFF && !inPip) {
            val align = when (settings.clockCorner) {
                app.dayiplayer.data.ClockCorner.TOP_LEFT -> Alignment.TopStart
                app.dayiplayer.data.ClockCorner.TOP_RIGHT -> Alignment.TopEnd
                app.dayiplayer.data.ClockCorner.BOTTOM_LEFT -> Alignment.BottomStart
                else -> Alignment.BottomEnd
            }
            Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = align) {
                app.dayiplayer.ui.components.VideoClock(settings)
            }
        }
        if (numberText.isNotEmpty()) NumberBadge(numberText)
        toast?.let { Toast(it) }
        if (screenOff) {
            var hint by remember { mutableStateOf(true) }
            LaunchedEffect(Unit) { kotlinx.coroutines.delay(3_000); hint = false }
            Box(
                Modifier.fillMaxSize().background(Color.Black).testTag("screen_off")
                    .pointerInput(Unit) { detectTapGestures { screenOff = false } },
                contentAlignment = Alignment.Center,
            ) {
                if (hint) app.dayiplayer.ui.components.Text(
                    t("Screen off. Press any button to bring the picture back."),
                    style = androidx.compose.ui.text.TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize),
                )
            }
        }
    }
}

/** The brightness (zone -1) or volume (zone 1) level while swiping at the side of the video: an icon, a bar and the percent. */
@Composable
internal fun SideLevelIndicator(zone: Int, level: Float, modifier: Modifier) {
    val icon = when {
        zone < 0 -> androidx.compose.material.icons.Icons.Rounded.LightMode
        level <= 0f -> androidx.compose.material.icons.Icons.AutoMirrored.Rounded.VolumeOff
        else -> androidx.compose.material.icons.Icons.AutoMirrored.Rounded.VolumeUp
    }
    androidx.compose.foundation.layout.Column(
        modifier.background(Tokens.Scrim, Tokens.Shape).padding(horizontal = 14.dp, vertical = 16.dp).testTag("side_level"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
    ) {
        androidx.tv.material3.Icon(icon, contentDescription = null, tint = Tokens.Text, modifier = Modifier.size(26.dp))
        Box(Modifier.width(6.dp).height(140.dp).background(Tokens.Raised, Tokens.PillShape), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(level.coerceIn(0f, 1f)).background(Tokens.Cyan, Tokens.PillShape))
        }
        app.dayiplayer.ui.components.Text("${(level * 100).roundToInt()}%", style = androidx.compose.ui.text.TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize))
    }
}

/** Optional: switch the TV's refresh rate to match the video (e.g. 50 Hz for 25 fps) to remove judder. */
@Composable
internal fun MatchRefreshRate(enabled: Boolean, frameRate: Float?) {
    val activity = LocalContext.current as? Activity ?: return
    LaunchedEffect(enabled, frameRate) {
        if (!enabled || frameRate == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return@LaunchedEffect
        @Suppress("DEPRECATION")
        val display = activity.windowManager.defaultDisplay
        val modes = display.supportedModes.map { DisplayModeInfo(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate) }
        val cur = display.mode.let { DisplayModeInfo(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate) }
        val target = DisplayModeMatcher.pick(modes, cur, frameRate)
        // Discussion #121 (puxxi2003: "never switches between 50 and 60 Hz"): what was found, for the report.
        fun hz(f: Float) = String.format(java.util.Locale.ROOT, "%.2f", f)
        val rates = modes.filter { it.width == cur.width && it.height == cur.height }.map { hz(it.refreshRate) }.distinct().joinToString(", ")
        app.dayiplayer.data.EventLog.note("Player", "Refresh rate: video ${hz(frameRate)} fps, screen ${hz(cur.refreshRate)} Hz at ${cur.width}×${cur.height} (modes: $rates Hz) → ${target?.let { hz(it.refreshRate) + " Hz" } ?: "no match"}")
        target ?: return@LaunchedEffect
        if (target.id != cur.id) {
            val attrs = activity.window.attributes
            attrs.preferredDisplayModeId = target.id
            activity.window.attributes = attrs
        }
    }
    DisposableEffect(activity) {
        onDispose {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return@onDispose // the field isn't there on Android 5.1
            val attrs = activity.window.attributes
            if (attrs.preferredDisplayModeId != 0) {
                attrs.preferredDisplayModeId = 0
                activity.window.attributes = attrs
            }
        }
    }
}

internal val ZOOM_STEPS = listOf(100, 110, 120, 130, 140, 150)
internal val SLEEP_STEPS = listOf(15, 30, 60, 90, 120)
internal val AUDIO_SYNC_STEPS = listOf(-500, -400, -300, -200, -150, -100, -50, 0, 50, 100, 150, 200, 300, 400, 500)

/** "0 ms", "Sound 100 ms later", "Sound 200 ms earlier". */
fun audioSyncLabel(ms: Int): String = when {
    ms == 0 -> "0 ms"
    ms > 0 -> tf("Sound %d ms later", ms)
    else -> tf("Sound %d ms earlier", -ms)
}

/** Compact numeric delta for the − / + readout: "0 ms", "+300 ms", "−1.5 s", "+1m 05.0s". */
fun subtitleSyncDeltaLabel(ms: Int): String {
    if (ms == 0) return "0 ms"
    val sign = if (ms > 0) "+" else "−"
    val absMs = kotlin.math.abs(ms.toLong())
    return when {
        absMs < 1_000L -> "$sign$absMs ms"
        absMs < 60_000L -> {
            val sec = java.text.NumberFormat.getInstance().apply {
                minimumFractionDigits = 1
                maximumFractionDigits = 1
            }.format(absMs / 1_000.0)
            "$sign$sec s"
        }
        else -> {
            val mins = absMs / 60_000L
            val remSec = (absMs % 60_000L) / 1_000.0
            val sec = java.text.NumberFormat.getInstance().apply {
                minimumIntegerDigits = 2
                minimumFractionDigits = 1
                maximumFractionDigits = 1
            }.format(remSec)
            "${sign}${mins}m ${sec}s"
        }
    }
}

/** "0 ms", "Subtitles 200 ms later", "Subtitles 1.5 s earlier". */
fun subtitleSyncLabel(ms: Int): String = when {
    ms == 0 -> "0 ms"
    ms >= 1_000 -> tf("Subtitles %s s later", formatSubtitleOffsetSeconds(ms.toLong()))
    ms > 0 -> tf("Subtitles %d ms later", ms)
    ms <= -1_000 -> tf("Subtitles %s s earlier", formatSubtitleOffsetSeconds(-ms.toLong()))
    else -> tf("Subtitles %d ms earlier", -ms)
}

private fun formatSubtitleOffsetSeconds(absMs: Long): String {
    if (absMs % 1_000L == 0L) return "${absMs / 1_000L}"
    return java.text.NumberFormat.getInstance().apply {
        minimumFractionDigits = 1
        maximumFractionDigits = 1
    }.format(absMs / 1_000.0)
}

/**
 * Position of an option card: the viewer's order; "Back to live" sits right after Pause and a phone's "Exit fullscreen"
 * right after TV guide (GitHub #48); unknown cards go last.
 */
internal fun optionOrder(order: List<String>, tag: String): Double {
    val recent = tag.removePrefix("option_recent_").toIntOrNull() // the earlier channels follow "Previous channel"
    val after = if (recent != null) "option_previous" else mapOf("option_live" to "option_playpause", "option_exit_fullscreen" to "option_guide")[tag]
    val i = order.indexOf(after ?: tag)
    return if (i < 0) Double.MAX_VALUE else i + if (after != null) 0.5 + (recent ?: 0) / 10.0 else 0.0
}

/**
 * Vertical swipes on phones and tablets: with [sides] on (Settings → Phone, like mainstream video apps) the outer
 * quarters change brightness (left) / volume (right); the rest of the screen calls [onMiddle] (zapping) after a clear
 * swipe. Each move adds to where the swipe got to (smooth; reports #137 #139 #143) and [onLevel] shows Dayi Player's own
 * indicator instead of Android's volume panel. Films and episodes have the same (sofiane, 11 Dec).
 */
@Composable
internal fun Modifier.sideSwipes(sides: Boolean, onLevel: (Pair<Int, Float>) -> Unit, onMiddle: ((forward: Boolean) -> Unit)? = null): Modifier {
    val context = LocalContext.current
    val level by rememberUpdatedState(onLevel)
    val middle by rememberUpdatedState(onMiddle)
    return pointerInput(sides) {
        val activity = context as? Activity
        val audio = activity?.let { androidx.core.content.ContextCompat.getSystemService(it, android.media.AudioManager::class.java) }
        val metrics = context.resources.displayMetrics
        var total = 0f
        var zone = 0 // 0 = the middle, -1 = brightness, 1 = volume
        var startBrightness = 0f
        var volumeAt = 0f
        var lastVolume = -1
        detectVerticalDragGestures(
            onDragStart = { pos ->
                total = 0f
                zone = when {
                    sides && pos.x < metrics.widthPixels / 4f -> -1
                    sides && pos.x > metrics.widthPixels * 3f / 4f -> 1
                    else -> 0
                }
                if (zone == -1 && activity != null) startBrightness = activity.window.attributes.screenBrightness.takeIf { it >= 0f } ?: 0.5f
                if (zone == 1 && audio != null) {
                    lastVolume = audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
                    volumeAt = lastVolume.toFloat()
                }
            },
            onDragEnd = { if (zone == 0 && abs(total) > 120f) middle?.invoke(total < 0) },
        ) { _, dy ->
            when (zone) {
                -1 -> if (activity != null) {
                    startBrightness = (startBrightness - dy / metrics.heightPixels * 1.2f).coerceIn(0.02f, 1f)
                    activity.window.attributes = activity.window.attributes.apply { screenBrightness = startBrightness }
                    level(-1 to startBrightness)
                }
                1 -> if (audio != null) {
                    val max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
                    volumeAt = (volumeAt - dy / metrics.heightPixels * max * 1.5f).coerceIn(0f, max.toFloat())
                    val v = kotlin.math.round(volumeAt).toInt()
                    if (v != lastVolume) {
                        lastVolume = v
                        // Report #160: Android 17 on a Samsung refused this with a SecurityException.
                        runCatching { audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, v, 0) }
                    }
                    level(1 to volumeAt / max.coerceAtLeast(1))
                }
                else -> total += dy
            }
        }
    }
}

/** What the layout puts on the screen apart from the info bar, on the TV's banner and options. */
@Composable
private fun LiveZones(
    channel: app.dayiplayer.data.db.ChannelEntity,
    info: app.dayiplayer.data.NowNext?,
    playback: app.dayiplayer.player.PlaybackState,
    settings: AppSettings,
    now: Long,
    source: SourceNames?,
    catchup: app.dayiplayer.player.PlayerController.CatchupPlay?,
    number: Int?,
    speed: String?,
    state: LiveState,
    top: androidx.compose.ui.unit.Dp,
) {
    val placed = infoBarPlaced(channel, info, playback, settings.showChannelNumbers, now, source, catchup, number, settings.showPixelResolution, speed, state, settings.infoBar)
    ScreenZones(placed, ::liveGroup, app.dayiplayer.data.InfoBarElement.NAME, top)
}
