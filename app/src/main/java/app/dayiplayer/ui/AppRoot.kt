package app.dayiplayer.ui

import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.Alignment
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.dayiplayer.data.sync.SyncScheduler
import app.dayiplayer.ui.guide.GuideScreen
import app.dayiplayer.ui.player.PlayerScreen
import app.dayiplayer.ui.search.SearchScreen
import app.dayiplayer.ui.settings.SettingsScreen
import app.dayiplayer.ui.theme.Tokens
import app.dayiplayer.ui.theme.pageBackground
import app.dayiplayer.ui.welcome.AddPlaylistScreen
import app.dayiplayer.ui.welcome.SyncingScreen
import app.dayiplayer.ui.welcome.WelcomeScreen
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The screens a kids profile reaches without the PIN. */
private val KIDS_SCREENS = setOf(Screen.Loading, Screen.Player, Screen.Guide, Screen.Search, Screen.Sports, Screen.Home)

@Composable
fun AppRoot() {
    val graph = LocalGraph.current
    val context = LocalContext.current
    val nav = remember { Navigator(Screen.Loading) }
    // Which layouts to use: TV, or the touch layouts on phones and upright tablets.
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val formFactor = forcedFormFactor ?: remember(config.smallestScreenWidthDp) { formFactorOf(isTvDevice(context), config.smallestScreenWidthDp) }
    val portrait = config.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
    val phoneLayout = usesPhoneLayout(formFactor, portrait)
    // Live TV as the phone's upright screen with the list; "Fullscreen stays upright" fills that screen with the video.
    val liveWithList = phoneLayout && portrait && !app.dayiplayer.ui.phone.Rotation.uprightFullscreen.value
    // Seen upright once: this device can leave fullscreen by turning (a car's screen never does, GitHub #155).
    LaunchedEffect(portrait) { if (portrait) app.dayiplayer.ui.phone.Rotation.markUpright(context) }
    // Fullscreen video on a phone or tablet (the Live screen held sideways): no system bars.
    val immersive = formFactor != FormFactor.TV &&
        ((nav.current == Screen.Player && !liveWithList) || nav.current is Screen.VodPlayer || nav.current == Screen.MultiView)
    // "Show the status bar when the phone is upright" off (GitHub #73, Sofiane by email): hidden on every screen, kept hidden
    // after fullscreen video too (showing all bars on the way back brought it back).
    val statusBar by remember { graph.settings.settings.map { it.statusBarUpright } }.collectAsState(true)
    // The owner, 25 Dec: now and then the time and battery stayed over a film held sideways. The bars were hidden once, as
    // the player opened; whatever brought them back (Home and back, the notification shade, a call, an app on top, the
    // window losing focus) left them there. They are hidden again on every return and every turn of the screen.
    var barsAgain by remember { mutableStateOf(0) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle, context) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) barsAgain++ }
        lifecycle.addObserver(observer)
        val decor = (context as? android.app.Activity)?.window?.decorView
        val focus = android.view.ViewTreeObserver.OnWindowFocusChangeListener { has -> if (has) barsAgain++ }
        decor?.viewTreeObserver?.addOnWindowFocusChangeListener(focus)
        onDispose {
            lifecycle.removeObserver(observer)
            decor?.viewTreeObserver?.takeIf { it.isAlive }?.removeOnWindowFocusChangeListener(focus)
        }
    }
    LaunchedEffect(immersive, formFactor, statusBar, config.orientation, barsAgain) {
        if (formFactor == FormFactor.TV) return@LaunchedEffect
        val window = (context as? android.app.Activity)?.window ?: return@LaunchedEffect
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            val bars = androidx.core.view.WindowInsetsCompat.Type.systemBars()
            val status = androidx.core.view.WindowInsetsCompat.Type.statusBars()
            when {
                immersive -> hide(bars)
                statusBar -> show(bars)
                else -> { show(bars and status.inv()); hide(status) }
            }
        }
    }

    LaunchedEffect(Unit) {
        val opening = graph.openChannel.value != null // started from a channel on the TV home screen
        val playlists = graph.db.playlists().all()
        if (playlists.isEmpty()) {
            // "Set up later" was chosen: no question at every start, the home with Radio and an Add a playlist button.
            nav.replaceAll(if (graph.settings.settings.first().setupSkipped) Screen.NoPlaylist else Screen.Welcome)
            return@LaunchedEffect
        }
        val settings = graph.settings.settings.first()
        val active = playlists.firstOrNull { it.id == settings.activePlaylistId } ?: playlists.first()
        if (settings.activePlaylistId != active.id) graph.settings.update { it.copy(activePlaylistId = active.id) }
        nav.replaceAll(Screen.Player)
        // TV: start on the guide (Back goes fullscreen). Phones open on their Live screen (video and list).
        // Settings → Sports → Open Dayı Player in Sports Mode: Sports is the home (Back from it leaves for the usual start).
        val sportsMode = !opening && settings.sports.mode && settings.showSports
        if (!opening && !sportsMode && !settings.startFullscreen && settings.guideScreen && !phoneLayout) nav.push(Screen.Guide)
        app.dayiplayer.ui.search.SportsMode.on = sportsMode
        // A sports notification tapped: Sports, on its game (over the usual start screen).
        if (sportsMode || (!opening && app.dayiplayer.ui.search.SportsMode.pendingGame != null)) nav.push(Screen.Sports)
        // Phones and tablets: "Show the TV guide" off starts the Live screen on the channels (not the guide
        // it remembered), and "Open last channel fullscreen on start" really turns to fullscreen.
        if (!opening && phoneLayout) {
            if (!settings.guideScreen) app.dayiplayer.ui.phone.PhoneHomeView.current = app.dayiplayer.ui.phone.PhoneView.CHANNELS
            app.dayiplayer.ui.phone.Rotation.keepUpright = settings.menu.fullscreenUpright
            if (settings.startFullscreen && !(settings.startOnHome && settings.showHome)) (context as? android.app.Activity)?.let { app.dayiplayer.ui.phone.Rotation.fullscreen(it, on = true) }
        }
        // Over the guide or the player: Back goes there.
        if (!opening && !sportsMode && app.dayiplayer.ui.search.SportsMode.pendingGame == null && settings.startOnHome && settings.showHome) nav.push(Screen.Home)
        if (graph.playlists.needsStartSync(settings.playlistUpdate, settings.updateOnStart)) {
            // A playlist that never loaded goes now; a routine refresh waits until the viewer has settled in.
            SyncScheduler.syncNow(context, atStart = true, delaySec = if (playlists.any { it.lastSyncAt == null }) 0 else 45)
        }
    }

    // After an update (not a first install), once: what's new, and on a TV the invitation to the Telegram channel.
    LaunchedEffect(Unit) {
        val version = app.dayiplayer.BuildConfig.VERSION_NAME
        val seen = graph.settings.settings.first().seenVersion
        if (seen != version) {
            graph.settings.update { it.copy(seenVersion = version) }
            // A build from before this setting existed has no seen_version, but it has playlists (or "set up later"): that is an update too.
            val used = seen != null || graph.db.playlists().all().isNotEmpty() || graph.settings.settings.first().setupSkipped
            if (used && graph.settings.settings.first().menu.whatsNew) {
                app.dayiplayer.ui.components.UpdatePrompt.whatsNew = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.dayiplayer.data.update.WhatsNew.of(context, version) }
            }
            if (used && formFactor == FormFactor.TV) app.dayiplayer.ui.components.UpdatePrompt.telegramInvite = true
        }
    }

    // Each time Dayi Player comes to the front: is there a newer one on GitHub Releases? (At most every three hours.)
    if (app.dayiplayer.BuildConfig.SELF_UPDATE) androidx.lifecycle.compose.LifecycleStartEffect(Unit) {
        val job = graph.appScope.launch { graph.updates.look()?.let { app.dayiplayer.ui.components.UpdatePrompt.release = it } }
        onStopOrDispose { job.cancel() }
    }

    // A sync code scanned with the phone's camera: Settings → Sync, filled in, for the viewer to press Connect.
    LaunchedEffect(Unit) {
        graph.pairRequest.collect { pick ->
            if (pick == null) return@collect
            app.dayiplayer.ui.settings.settingsOnSync()
            if (nav.current == Screen.Settings) nav.back()
            nav.push(Screen.Settings)
        }
    }
    // A film or episode picked in the home screen's Watch Next row: its page (Resume is there).
    LaunchedEffect(Unit) {
        graph.openTitle.collect { pick ->
            val (playlistId, key) = pick ?: return@collect
            graph.openTitle.value = null
            val screen = when {
                key.startsWith("movie:") -> key.removePrefix("movie:").toLongOrNull()?.let { Screen.MovieDetails(playlistId, it) }
                // From a "new episode" notification (Follows).
                key.startsWith("series:") -> key.removePrefix("series:").toLongOrNull()?.let { Screen.SeriesDetails(playlistId, it) }
                else -> graph.library.progress(playlistId, key)?.seriesId?.let { Screen.SeriesDetails(playlistId, it) }
            } ?: return@collect
            if (graph.player.needsPlaylistPin(playlistId) { graph.openTitle.value = pick }) return@collect
            if (graph.settings.settings.first().activePlaylistId != playlistId) graph.settings.update { it.copy(activePlaylistId = playlistId) }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) { nav.push(screen) }
        }
    }

    // A channel picked on the TV home screen: play it fullscreen.
    LaunchedEffect(Unit) {
        graph.openChannel.collect { pick ->
            val (playlistId, key) = pick ?: return@collect
            graph.openChannel.value = null
            val channel = graph.db.channels().byKey(playlistId, key) ?: return@collect
            val playlist = graph.playlists.get(playlistId) ?: return@collect
            if (graph.player.needsPlaylistPin(playlistId) { graph.openChannel.value = pick }) return@collect
            if (graph.settings.settings.first().activePlaylistId != playlistId) graph.settings.update { it.copy(activePlaylistId = playlistId) }
            // The player lives on the main thread; the lookups above may have resumed elsewhere.
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
                graph.player.tune(channel, playlist.userAgent)
                nav.replaceAll(Screen.Player)
            }
        }
    }

    // Back on phones and tablets: a section of the menu and the Live screen lead to the home page, and leaving always
    // asks (unless turned off), also from a first screen with no Back of its own. Composed before the screens: whatever
    // they close or walk back with Back comes first.
    var exit by remember { mutableStateOf(false) }
    val backSettings by graph.settings.screenSettings.collectAsState(initial = graph.settings.latest)
    SideEffect { nav.backToHome = formFactor != FormFactor.TV && backSettings.showHome }
    val liveToHome = nav.backToHome && nav.current == Screen.Player
    BackHandler(enabled = !nav.canGoBack && nav.current != Screen.Loading && (backSettings.confirmExit || liveToHome)) {
        // Sound that is to go on in the background: the home page would stop it, so the question comes right here.
        val soundGoesOn = (context as? app.dayiplayer.DayiPlayerActivity)?.soundGoesOn() == true
        when {
            liveToHome && !soundGoesOn -> nav.home()
            backSettings.confirmExit -> exit = true
            else -> leaveApp(context)
        }
    }
    BackHandler(enabled = nav.canGoBack) { nav.leave() }
    // HD, FHD and 4K copies as one channel: the copies are found when it is turned on, here or by a synced device.
    LaunchedEffect(Unit) {
        graph.settings.settings.map { it.mergeQualities }.distinctUntilChanged().collect { on -> if (on) graph.appScope.launch { graph.playlists.findCopies() } }
    }
    // Films' genres, when asked for (Settings → Rewind, films and series): the films a playlist update adds are picked up later.
    LaunchedEffect(Unit) {
        graph.settings.settings.map { it.menu.filmGenres }.distinctUntilChanged().collectLatest { on ->
            while (on) {
                kotlinx.coroutines.delay(30_000) // the app's start comes first
                runCatching { graph.library.fillFilmGenres() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                kotlinx.coroutines.delay(10 * 60_000L)
            }
        }
    }
    // Sports and Radar loaded in the background once the channel has started, so they open at once (a user's request).
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(20_000)
        val s = graph.settings.settings.first()
        s.activePlaylistId?.let { graph.channels.warmSportsAndRadar(it, s.showSports, s.showRadar) }
        // With scores on, the online games and their channels too, so the page doesn't start with looking them up.
        if (s.showSports) s.activePlaylistId?.let { runCatching { graph.scores.warm(it) }.onFailure { e -> if (e is kotlinx.coroutines.CancellationException) throw e } }
    }
    // The menus' entries asked ahead: after live TV their first bar then has them all at once.
    LaunchedEffect(Unit) {
        graph.settings.settings.map { it.activePlaylistId }.distinctUntilChanged().collectLatest { pid ->
            kotlinx.coroutines.delay(3_000) // the app's start comes first
            runCatching { graph.menuMemory.warm(pid) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
        }
    }
    LaunchedEffect(Unit) {
        graph.longBack.collect { if (nav.current != Screen.Player && nav.current !is Screen.Welcome && nav.current != Screen.NoPlaylist && nav.current !is Screen.AddPlaylist) nav.replaceAll(Screen.Player) }
    }
    LaunchedEffect(Unit) {
        graph.openScreen.collect { screen -> if (nav.current != screen) nav.push(screen) }
    }

    val videoLayout = remember { app.dayiplayer.ui.player.VideoLayout() }
    // Each screen fades in quickly; the video under it never moves layers, so this stays cheap.
    val fade = remember { androidx.compose.animation.core.Animatable(1f) }
    // No fade into Settings with the channel playing: the half-drawn screen let the picture show through where the
    // previous screen had it, until Settings moved it into its corner (Reddit, Cool_Preference4053).
    // The screen as drawn: read again inside the effect, the list could be empty by then (a restore), and that closed Dayi Player.
    val shown = nav.current
    LaunchedEffect(shown) {
        fadeInScreen(fade, app.dayiplayer.ui.theme.ThemeState.animations && !(shown == Screen.Settings && graph.settings.latest.playInSettings))
    }
    // The playlists' short marks beside channel names, everywhere (Settings → Appearance → Logos and names).
    val allLists by graph.playlists.playlists.collectAsState(emptyList())
    val listNames by remember { graph.settings.settings.map { it.menu.listNames } }.collectAsState(graph.settings.latest.menu.listNames)
    val listTags = remember(allLists, listNames) { if (listNames) app.dayiplayer.ui.components.listTags(allLists) else emptyMap() }
    CompositionLocalProvider(LocalNavigator provides nav, app.dayiplayer.ui.player.LocalVideoLayout provides videoLayout, LocalFormFactor provides formFactor, app.dayiplayer.ui.components.LocalListTags provides listTags) {
        Box(Modifier.fillMaxSize().pageBackground()) {
            app.dayiplayer.ui.player.VideoHost(graph.player.engine)
            val playing by graph.player.engine.state.collectAsState()
            // On phones and tablets a radio station lets the screen go off (the sound goes on), except with the radio full screen.
            val onAir by graph.player.current.collectAsState()
            val screenMayRest = formFactor != FormFactor.TV && graph.player.isSoundOnly(onAir, playing.videoHeight) &&
                !(nav.current == Screen.Radio && app.dayiplayer.ui.phone.radioFullScreen)
            app.dayiplayer.ui.player.KeepScreenOn((playing.channelKey != null && !playing.isPaused && !screenMayRest) || nav.current == Screen.MultiView)
            // "Keep the channel playing in Settings": Settings then draws its own background around a small picture.
            val playInSettings by remember { graph.settings.screenSettings.map { it.playInSettings } }.collectAsState(false)
            // Only the player, the guide, search and sports let the video show through; every other screen is opaque.
            val opaque = nav.current != Screen.Player && nav.current != Screen.Guide && nav.current != Screen.Search && nav.current != Screen.Sports && nav.current != Screen.Radar &&
                nav.current !is Screen.VodPlayer && !(nav.current == Screen.Settings && playInSettings)
            // Live TV stops on screens without the video (Settings, Movies & Series…) and plays again back on Live TV or the
            // guide. Search, Sports and Radar only show a channel that is already playing: opening them starts nothing.
            // Films and multi-view play video of their own.
            LaunchedEffect(nav.current) {
                val screen = nav.current
                when {
                    screen is Screen.VodPlayer || screen == Screen.MultiView -> Unit
                    // "Keep the channel playing in Settings" holds for its own screens too (Remote buttons, Option cards…; Reddit).
                    playInSettings && screen.isPartOfSettings() -> Unit
                    // Radio: a station keeps playing under its own screen (the visualiser listens to it), TV stops.
                    screen == Screen.Radio -> graph.player.enterRadio()
                    opaque -> graph.player.pauseForScreen()
                    screen == Screen.Player || screen == Screen.Guide -> graph.player.resumeAfterScreen()
                }
            }
            // Parental control: a locked channel waits for the PIN; locked Settings open only with it.
            val appSettings by graph.settings.settings.collectAsState(initial = app.dayiplayer.data.AppSettings())
            // "Media buttons change channel" (Settings → Remote control, GitHub #76).
            if (appSettings.mediaButtons) {
                val playerVm: app.dayiplayer.ui.player.PlayerViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = app.dayiplayer.ui.player.PlayerViewModel.factory(graph))
                val mediaChannel by graph.player.current.collectAsState()
                app.dayiplayer.ui.player.MediaButtonsSession(channelName = mediaChannel?.name, onNext = { playerVm.zap(forward = true) }, onPrevious = { playerVm.zap(forward = false) }, onPlayPause = { playerVm.togglePause() })
            }
            val pinRequest by graph.player.pinRequest.collectAsState()
            val unlocked by graph.player.unlocked.collectAsState()
            // "Stay unlocked: Ask every time": back on the live screens, the PIN is needed again (Settings' own screens keep it).
            LaunchedEffect(nav.current) {
                if (appSettings.unlockMinutes == app.dayiplayer.data.UNLOCK_EVERY_TIME && (nav.current == Screen.Player || nav.current == Screen.Guide)) graph.player.unlocked.value = false
            }
            // "Stay unlocked" for N minutes: locked again when the time is up.
            LaunchedEffect(unlocked) {
                val until = graph.player.unlockedUntil
                if (unlocked && until > 0) { kotlinx.coroutines.delay((until - System.currentTimeMillis()).coerceAtLeast(0)); graph.player.unlocked.value = false }
            }
            // A kids profile (Settings → Profiles): only live TV, the guide, Search and Sports without the PIN.
            val kids by graph.profiles.kidsOn.collectAsState(initial = false)
            // With no PIN (forgotten and recovered) nothing could open it: the kids profile then asks nothing.
            val grownUpsOnly = kids && !unlocked && appSettings.pinHash != null && nav.current !in KIDS_SCREENS
            val settingsLocked = grownUpsOnly || (nav.current == Screen.Settings && appSettings.lockSettings && appSettings.pinHash != null && !unlocked)
            val reminderDue by graph.reminderDue.collectAsState()
            val restoreUri by graph.restoreRequest.collectAsState()
            // Profiles: "Who's watching?" once when the player first shows (with two or more), and from the account button.
            val askProfile by graph.askProfile.collectAsState()
            var askedAtStart by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(appSettings.profiles, nav.current) {
                if (!askedAtStart && appSettings.profiles && nav.current == Screen.Player) {
                    askedAtStart = true
                    if (graph.db.profiles().all().size > 1) graph.askProfile.value = true
                }
            }
            // Dayi Player closed with a crash last time: offer to send the report, once (an imd-tv idea, 0.7.4).
            val appContext = androidx.compose.ui.platform.LocalContext.current
            var crashOffer by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(app.dayiplayer.data.Logs.lastCrash(appContext.filesDir) != null) }
            // "Send crash and problem reports automatically" (Settings → About): no question, the report goes by itself.
            LaunchedEffect(Unit) {
                if (crashOffer && app.dayiplayer.data.Reports.available && graph.settings.settings.first().autoCrashReports) {
                    crashOffer = false
                    graph.appScope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { app.dayiplayer.data.Reports.send(appContext, graph.http, "crash", "") } }
                }
            }
            val dialogOpen = app.dayiplayer.ui.components.UpdatePrompt.release != null || app.dayiplayer.ui.components.UpdatePrompt.telegramInvite || app.dayiplayer.ui.components.UpdatePrompt.whatsNew.isNotEmpty() || pinRequest != null || settingsLocked || reminderDue != null || askProfile || crashOffer || restoreUri != null
            // The dialog kept the focus away from the screen; when it closes, hand the focus back
            // (otherwise nothing is focused and the first key press is lost).
            val screensFocus = remember { androidx.compose.ui.focus.FocusRequester() }
            var wasOpen by remember { mutableStateOf(false) }
            LaunchedEffect(dialogOpen) {
                if (wasOpen && !dialogOpen) {
                    for (i in 0 until 10) {
                        if (runCatching { screensFocus.requestFocus() }.isSuccess) break
                        kotlinx.coroutines.delay(16)
                    }
                }
                wasOpen = dialogOpen
            }
            Box(
                Modifier.fillMaxSize().then(if (opaque) Modifier.pageBackground() else Modifier).graphicsLayer { alpha = fade.value }
                    // While the update dialog is open the screen behind it gets no focus and no keys.
                    .onPreviewKeyEvent { dialogOpen }
                    .focusProperties { onEnter = { if (dialogOpen) cancelFocusChange() } }
                    .focusRequester(screensFocus)
                    .focusGroup()
                    // Phones and tablets: keep clear of the status bar, navigation bar and camera cut-out. TVs and fullscreen
                    // video: of system bars that can't hide (GitHub #120: a car screen's bar at the top covered the video
                    // and the menu); where bars hide, as on TVs and phones in fullscreen, this is no room at all.
                    .then(
                        when {
                            // Status bar hidden upright: the Live screen's video goes right to the top (Sofiane by email).
                            formFactor != FormFactor.TV && !immersive && !statusBar && nav.current == Screen.Player -> Modifier.windowInsetsPadding(
                                androidx.compose.foundation.layout.WindowInsets.safeDrawing.only(
                                    androidx.compose.foundation.layout.WindowInsetsSides.Horizontal + androidx.compose.foundation.layout.WindowInsetsSides.Bottom,
                                ),
                            )
                            formFactor != FormFactor.TV && !immersive -> Modifier.safeDrawingPadding()
                            else -> Modifier.windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.systemBars)
                        },
                    ),
            ) {
            // The restore question takes Back over the screens behind it (GitHub #45): theirs give way while it is up.
            androidx.compose.runtime.CompositionLocalProvider(LocalScreenActive provides (restoreUri == null)) {
            val places = rememberKeptPlaces(nav)
            app.dayiplayer.ui.phone.BottomMenu(upright = phoneLayout && portrait, video = immersive) {
                val screen = nav.current
                places.Keep(screen) { when (screen) {
                    Screen.Loading -> Unit
                    Screen.Welcome -> WelcomeScreen()
                    Screen.NoPlaylist -> app.dayiplayer.ui.welcome.NoPlaylistScreen()
                    is Screen.AddPlaylist -> AddPlaylistScreen(screen.type, screen.editId, screen.draft)
                    is Screen.Syncing -> SyncingScreen(screen.playlistId, screen.isEdit)
                    Screen.Player -> if (liveWithList) app.dayiplayer.ui.phone.PhoneHome() else PlayerScreen()
                    Screen.Guide -> if (phoneLayout) app.dayiplayer.ui.phone.PhoneGuide() else GuideScreen()
                    Screen.Home -> app.dayiplayer.ui.home.HomeScreen()
                    Screen.Search -> SearchScreen()
                    Screen.Assistant -> app.dayiplayer.ui.assistant.AssistantScreen()
                    // Back from a game: the same tab, day and place as before.
                    Screen.Sports -> app.dayiplayer.ui.search.SportsScreen()
                    Screen.Radar -> SearchScreen(radar = true)
                    Screen.Radio -> app.dayiplayer.ui.radio.RadioScreen()
                    is Screen.ManageChannels -> app.dayiplayer.ui.organise.ManageChannelsScreen(screen.playlistId, screen.category, screen.reorder)
                    is Screen.ManageGroups -> app.dayiplayer.ui.organise.ManageGroupsScreen(screen.playlistId)
                    is Screen.ManageLibraryGroups -> app.dayiplayer.ui.organise.ManageLibraryGroupsScreen(screen.playlistId, screen.series)
                    Screen.OptionCards -> app.dayiplayer.ui.organise.OptionCardsScreen()
                Screen.LeagueOrder -> app.dayiplayer.ui.organise.LeagueOrderScreen()
                Screen.TeamSearch -> app.dayiplayer.ui.organise.TeamSearchScreen()
                Screen.GuideSources -> app.dayiplayer.ui.settings.GuideSourcesPage()
                Screen.SportsLeagues -> app.dayiplayer.ui.settings.SportsLeaguesPage()
                Screen.SportsTeams -> app.dayiplayer.ui.settings.SportsTeamsPage()
                Screen.RadioScenery -> app.dayiplayer.ui.settings.RadioSceneryPage()
                    Screen.SettingsOrder -> app.dayiplayer.ui.settings.SettingsOrderScreen()
                    Screen.RailOrder -> app.dayiplayer.ui.settings.RailOrderScreen()
                    Screen.HomeSections -> app.dayiplayer.ui.settings.HomeSectionsScreen()
                    Screen.BarPlaces -> app.dayiplayer.ui.settings.BarPlacesScreen()
                    Screen.InfoBarLayout -> app.dayiplayer.ui.settings.InfoBarLayoutScreen()
                    Screen.RemoteButtonSettings -> app.dayiplayer.ui.organise.RemoteButtonsScreen()
                    Screen.Settings -> SettingsScreen(playInSettings)
                    Screen.Library -> app.dayiplayer.ui.library.LibraryScreen()
                    is Screen.Person -> app.dayiplayer.ui.library.PersonScreen(screen.playlistId, screen.personId)
                    is Screen.LibraryAll -> app.dayiplayer.ui.library.LibraryAllScreen(screen.series, screen.category, screen.all, screen.newest, screen.genre)
                    is Screen.MovieDetails -> app.dayiplayer.ui.library.MovieDetailsScreen(screen.playlistId, screen.streamId)
                    is Screen.SeriesDetails -> app.dayiplayer.ui.library.SeriesDetailsScreen(screen.playlistId, screen.seriesId)
                    is Screen.VodPlayer -> app.dayiplayer.ui.library.VodPlayerScreen(screen.item)
                    Screen.Recordings -> app.dayiplayer.ui.library.RecordingsScreen()
                    Screen.MultiView -> app.dayiplayer.ui.player.MultiViewScreen()
                } }
            }
            }
            }
            // The channel couldn't play and another playlist's copy took over: said once, when it starts playing
            // (fullscreen, the guide preview and the phone's Live screen alike).
            val from by graph.player.playingFrom.collectAsState()
            var told by remember { mutableStateOf<Long?>(null) }
            var toast by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(from?.channel?.id, playing.isPlaying) {
                val copy = from
                if (copy == null) told = null
                else if (playing.isPlaying && told != copy.channel.id) { told = copy.channel.id; toast = tf("Playing from %s", copy.playlist.name) }
            }
            LaunchedEffect(toast) { if (toast != null) { kotlinx.coroutines.delay(3_000); toast = null } }
            toast?.let { app.dayiplayer.ui.player.Toast(it) }
            // An M3U link just added: Xtream or M3U, and why. Stays while the channels load, then a few seconds more.
            val added = app.dayiplayer.ui.welcome.AddedNotice.text
            val loading = nav.current is Screen.Syncing
            LaunchedEffect(added, loading) { if (added != null && !loading) { kotlinx.coroutines.delay(8_000); app.dayiplayer.ui.welcome.AddedNotice.text = null } }
            added?.let { app.dayiplayer.ui.player.Toast(it, top = true) }
            HdrNotice(playing)
            // Record series: what the next two days bring is booked when Dayi Player opens and every hour while it is open
            // (and by each background update, SyncWorker, while it is closed).
            androidx.lifecycle.compose.LifecycleStartEffect(Unit) {
                val job = graph.appScope.launch {
                    while (true) {
                        runCatching { app.dayiplayer.data.record.SeriesRecordings.bookDue(context) }
                        runCatching { app.dayiplayer.data.record.SportsRecordings.bookDue(context) }
                        kotlinx.coroutines.delay(3_600_000L)
                    }
                }
                onStopOrDispose { job.cancel() }
            }
            // Goal alerts: while Dayi Player is open, a minute's look at the followed teams' live games.
            androidx.lifecycle.compose.LifecycleStartEffect(Unit) {
                val job = graph.appScope.launch { graph.goals.watch() }
                onStopOrDispose { job.cancel() }
            }
            app.dayiplayer.ui.components.GoalToast(graph.goals)
            val whatsNew = app.dayiplayer.ui.components.UpdatePrompt.whatsNew
            if (whatsNew.isNotEmpty() && app.dayiplayer.ui.components.UpdatePrompt.release == null) {
                app.dayiplayer.ui.components.WhatsNewDialog(app.dayiplayer.BuildConfig.VERSION_NAME, whatsNew, onClose = { app.dayiplayer.ui.components.UpdatePrompt.whatsNew = emptyList() }) {
                    app.dayiplayer.ui.components.UpdatePrompt.whatsNew = emptyList()
                    graph.appScope.launch { graph.settings.update { it.copy(menu = it.menu.copy(whatsNew = false)) } }
                }
            }
            if (app.dayiplayer.ui.components.UpdatePrompt.telegramInvite && whatsNew.isEmpty() && app.dayiplayer.ui.components.UpdatePrompt.release == null) {
                app.dayiplayer.ui.components.TelegramInviteDialog { app.dayiplayer.ui.components.UpdatePrompt.telegramInvite = false }
            }
            app.dayiplayer.ui.components.UpdatePrompt.release?.let { r -> app.dayiplayer.ui.components.UpdateDialog(r) { app.dayiplayer.ui.components.UpdatePrompt.release = null } }
            if (exit) app.dayiplayer.ui.components.ExitDialog(
                onLeave = { exit = false; leaveApp(context) },
                onStay = { exit = false },
            )
            fun unlock(pin: String): Boolean {
                if (!app.dayiplayer.data.Parental.matches(appSettings, pin)) return false
                graph.player.unlock()
                return true
            }
            when {
                pinRequest != null -> app.dayiplayer.ui.components.PinDialog(
                    if (graph.player.pinForPlaylist) t("This playlist is locked. Enter the PIN") else t("This channel is locked. Enter the PIN"),
                    onPin = { pin -> unlock(pin).also { ok -> if (ok) { val retry = pinRequest; graph.player.pinRequest.value = null; retry?.invoke() } } },
                    onCancel = { graph.player.pinRequest.value = null },
                )
                askProfile -> app.dayiplayer.ui.profiles.ProfilePicker(onDone = { graph.askProfile.value = false })
                crashOffer -> {
                // Back on TV is the owner's: here it is "Not now" (it went to the screen behind, the dialog stayed). (Upstream 0.9.2.)
                BackHandler { crashOffer = false; app.dayiplayer.data.Logs.forgetCrash(appContext.filesDir) }
                app.dayiplayer.ui.player.ChoiceDialog(
                    t("Dayı Player closed unexpectedly last time"),
                    listOfNotNull(
                        // With the relay running: straight to the developer, now or every time (owner, 4 Dec 2026).
                        if (app.dayiplayer.data.Reports.available) app.dayiplayer.ui.player.Choice(t("Send to the developer"), false) {
                            crashOffer = false
                            graph.appScope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { app.dayiplayer.data.Reports.send(appContext, graph.http, "crash", "") } }
                        } else null,
                        if (app.dayiplayer.data.Reports.available) app.dayiplayer.ui.player.Choice(t("Always send crash and problem reports"), false) {
                            crashOffer = false
                            graph.appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                graph.settings.update { it.copy(autoCrashReports = true) }
                                runCatching { app.dayiplayer.data.Reports.send(appContext, graph.http, "crash", "") }
                            }
                        } else null,
                        app.dayiplayer.ui.player.Choice(if (app.dayiplayer.data.Reports.available) t("Share the log") else t("Send a report"), false) {
                            crashOffer = false
                            graph.appScope.launch(kotlinx.coroutines.Dispatchers.Main) { app.dayiplayer.data.Logs.share(appContext) }
                        },
                        app.dayiplayer.ui.player.Choice(t("Not now"), false) { crashOffer = false; app.dayiplayer.data.Logs.forgetCrash(appContext.filesDir) },
                    ),
                    message = t("A report helps fix it. Logins are taken out of it, and you choose where it goes."),
                    tag = "crash_offer", onDismiss = { crashOffer = false; app.dayiplayer.data.Logs.forgetCrash(appContext.filesDir) },
                )
                }
                grownUpsOnly -> app.dayiplayer.ui.components.PinDialog(t("This is for grown-ups. Enter the PIN"), onPin = ::unlock, onCancel = { nav.back() })
                settingsLocked -> app.dayiplayer.ui.components.PinDialog(t("Enter the PIN to open Settings"), onPin = ::unlock, onCancel = { nav.back() })
                // A restore replaces the settings: with Settings locked, the PIN comes first.
                restoreUri != null && appSettings.lockSettings && appSettings.pinHash != null && !unlocked ->
                    app.dayiplayer.ui.components.PinDialog(t("Enter the PIN to open Settings"), onPin = ::unlock, onCancel = { graph.restoreRequest.value = null })
                restoreUri != null -> restoreUri?.let { uri -> app.dayiplayer.ui.settings.RestoreBackupDialog(uri) { graph.restoreRequest.value = null } }
                reminderDue != null -> reminderDue?.let { r ->
                    app.dayiplayer.ui.components.ReminderPrompt(r, onWatch = {
                        graph.reminderDue.value = null
                        // A game: the best channel found for it now (the viewer's pick first), else the one it was set on.
                        graph.appScope.launch {
                            val best = r.game?.let { runCatching { graph.scores.bestChannel(appSettings.activePlaylistId, it) }.getOrNull() }
                            graph.openChannel.value = best?.let { it.playlistId to it.stableKey } ?: (r.playlistId to r.stableKey) // plays it fullscreen (locked channels ask for the PIN)
                        }
                    }, onDismiss = { graph.reminderDue.value = null }, autoSwitch = appSettings.reminderAutoSwitch)
                }
            }
        }
    }
}

/** Each new screen fades in from 60 % (or appears at once with Animations off). */
internal suspend fun fadeInScreen(fade: androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>, animate: Boolean) {
    if (animate) {
        fade.snapTo(0.6f)
        fade.animateTo(1f, androidx.compose.animation.core.tween(160, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    } else {
        // A fade cut short by the previous screen change must not leave everything dimmed.
        fade.snapTo(1f)
    }
}

/** An HDR channel or film on a TV without HDR (report #58): said once per channel while Dayi Player is open, when it starts playing. */
@Composable
private fun HdrNotice(playing: app.dayiplayer.player.PlaybackState) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val tv = remember { isTvDevice(context) }
    val told = remember { HashSet<String>() }
    var shown by remember { mutableStateOf<String?>(null) }
    val key = playing.channelKey
    val due = tv && playing.hdrOnPlainScreen && playing.isPlaying
    LaunchedEffect(key, due) { if (due && key != null && told.add(key)) shown = key }
    // Another channel takes the message away at once.
    if (shown != null && shown == key) {
        app.dayiplayer.ui.player.Toast(t("This video is HDR, but your TV doesn't support HDR: the colours may look wrong. Try the HD version of the channel."))
        LaunchedEffect(shown) { kotlinx.coroutines.delay(8_000); shown = null }
    }
}

/** Out of Dayı Player: with the sound set to go on in the background it goes to the back, as the phone's Home button does. */
private fun leaveApp(context: android.content.Context) {
    val activity = context as? android.app.Activity ?: return
    if ((activity as? app.dayiplayer.DayiPlayerActivity)?.soundGoesOn() == true) activity.moveTaskToBack(true) else activity.finish()
}
