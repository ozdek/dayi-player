// Settings pages: Language and start-up, Remote control, Search and history, and Phone.
package app.dayiplayer.ui.settings

import androidx.compose.material.icons.rounded.Lock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.AutoStart
import app.dayiplayer.BuildConfig
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.Parental
import app.dayiplayer.data.UpDownMode
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.components.ToggleRow
import app.dayiplayer.ui.t
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Composable
internal fun GeneralSection() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    var pickLanguage by remember { mutableStateOf(false) }
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }
    if (pickLanguage) {
        androidx.activity.compose.BackHandler { pickLanguage = false }
        app.dayiplayer.ui.player.ChoiceDialog(
            title = t("Language"),
            choices = listOf(app.dayiplayer.ui.player.Choice(t("TV's language"), settings.language == null) { pickLanguage = false; update { it.copy(language = null) } }) +
                app.dayiplayer.ui.I18n.LANGUAGES.map { (tag, name) ->
                    app.dayiplayer.ui.player.Choice(name, settings.language == tag) { pickLanguage = false; update { it.copy(language = tag) } }
                },
            tag = "language_dialog",
            onDismiss = { pickLanguage = false },
        )
        return
    }
    SectionColumn {
        ValueRow(t("Language"), settings.language?.let { tag -> app.dayiplayer.ui.I18n.LANGUAGES.firstOrNull { it.first == tag }?.second } ?: t("TV's language"), "setting_language") { pickLanguage = true }
        Heading(t("When Dayı Player starts"))
        ToggleRow(t("Open last channel fullscreen on start"), settings.startFullscreen, { update { it.copy(startFullscreen = !it.startFullscreen) } }, tag = "setting_start_fullscreen", caption = t("When off, Dayı Player starts on the TV guide; OK on a channel plays it."))
        ToggleRow(t("Show the home page"), settings.showHome, { update { it.copy(showHome = !it.showHome) } }, tag = "setting_show_home", caption = t("Home in the menu: what's on now, soon and tonight on your favourites and the channels you watched last, and films to go on with."))
        if (settings.showHome) ToggleRow(t("Start on the home page"), settings.startOnHome, { update { it.copy(startOnHome = !it.startOnHome) } }, tag = "setting_start_home")
        // Phones upright (GitHub discussion #42): the last channel plays below the list; a TV always resumes it.
        if (LocalFormFactor.current != FormFactor.TV) {
            ToggleRow(t("Play the last channel when Dayı Player opens"), settings.resumeOnPhone, { update { it.copy(resumeOnPhone = !it.resumeOnPhone) } }, tag = "setting_resume_phone")
        }
        ToggleRow(
            t("Show the TV guide"), settings.guideScreen, { update { it.copy(guideScreen = !it.guideScreen) } }, tag = "setting_guide_screen",
            caption = t("When off, Dayı Player opens fullscreen, Right opens the channel list and Back leaves the app.") +
                (if (!settings.guideScreen) " " + t("The TV guide is still in the player's options when your playlist has one.") else ""),
        )
        val context = androidx.compose.ui.platform.LocalContext.current
        // Google Play builds leave out starting with the TV: it needs "Display over other apps", which Play restricts.
        if (!BuildConfig.PLAY) {
            ToggleRow(t("Start Dayı Player when the TV turns on"), settings.autoStartOnBoot, {
                val turningOn = !settings.autoStartOnBoot
                update { it.copy(autoStartOnBoot = turningOn) }
                if (turningOn) AutoStart.askPermissionIfNeeded(context)
            }, tag = "setting_autostart", caption = t("On Android 10 and newer, allow \"Display over other apps\" for Dayı Player when asked — the TV needs it to open Dayı Player at start-up."))
        }
        Heading(t("Back"))
        // GitHub #63 (trmdi): Back from the guide back to the channel, not out of Dayi Player.
        ToggleRow(t("Back in the TV guide returns to the channel"), settings.guideBackToVideo, { update { it.copy(guideBackToVideo = !it.guideBackToVideo) } }, tag = "setting_guide_back_to_video", caption = t("Back then goes between the channel and the TV guide; leave Dayı Player with Exit Dayı Player in the options."))
        ToggleRow(t("Confirm exit with a second Back"), settings.confirmExit, { update { it.copy(confirmExit = !it.confirmExit) } }, tag = "setting_confirm_exit")
        ToggleRow(t("Keep the channel playing in Settings"), settings.playInSettings, { update { it.copy(playInSettings = !it.playInSettings) } }, tag = "setting_play_in_settings", caption = t("To lock Settings with a PIN: Parental control → Lock Settings too."))
    }
}

@Composable
internal fun RemoteSection() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    SectionColumn {
        ValueRow(
            t("Up / Down while watching"),
            if (settings.upDownMode == UpDownMode.UP_NEXT_DOWN_OPTIONS) t("Up: next channel · Down: options") else t("Up and Down: change channel"),
            "setting_updown",
            caption = t("Menu or a long press of OK always opens the options. CH+ and CH− always change channel."),
        ) {
            scope.launch {
                graph.settings.update {
                    it.copy(upDownMode = if (it.upDownMode == UpDownMode.ZAP) UpDownMode.UP_NEXT_DOWN_OPTIONS else UpDownMode.ZAP)
                }
            }
        }
        ToggleRow(t("Swap channel up and down"), settings.invertChannelKeys, {
            scope.launch { graph.settings.update { it.copy(invertChannelKeys = !it.invertChannelKeys) } }
        }, tag = "setting_invert_channel_keys", caption = t("Up and CH+ go to the previous channel, Down and CH− to the next."))
        ToggleRow(t("Left / Right change channel"), settings.leftRightZap, {
            scope.launch { graph.settings.update { it.copy(leftRightZap = !it.leftRightZap) } }
        }, tag = "setting_left_right_zap", caption = t("When on, the channel list and groups are on OK → Channels."))
        ToggleRow(t("OK opens the channel list"), settings.okOpensChannelList, {
            scope.launch { graph.settings.update { it.copy(okOpensChannelList = !it.okOpensChannelList, okShowsInfo = false) } }
        }, tag = "setting_ok_list")
        // A viewer's email: OK shows what's on, and it goes away by itself.
        ToggleRow(t("OK shows the info bar"), settings.okShowsInfo, {
            scope.launch { graph.settings.update { it.copy(okShowsInfo = !it.okShowsInfo, okOpensChannelList = false) } }
        }, tag = "setting_ok_info", caption = t("Hold OK or press Menu for the player options."))
        ToggleRow(t("Loop lists"), settings.wrapLists, {
            scope.launch { graph.settings.update { it.copy(wrapLists = !it.wrapLists) } }
        }, tag = "setting_wrap_lists", caption = t("Down on the last channel or TV guide row goes back to the first. The channel list and the option cards also go round the other way."))
        ToggleRow(t("Media buttons change channel"), settings.mediaButtons, {
            scope.launch { graph.settings.update { it.copy(mediaButtons = !it.mediaButtons) } }
        }, tag = "setting_media_buttons", caption = t("Next and Previous on headphones, Bluetooth remotes and car steering wheels switch channels, and Play/Pause pauses."))
        ToggleRow(t("Left goes back to aired programmes"), settings.leftToArchive, {
            scope.launch { graph.settings.update { it.copy(leftToArchive = !it.leftToArchive) } }
        }, tag = "setting_left_archive", caption = t("Channels with an archive, in the TV guide and the channel list: Left goes to the programmes you can watch again. Hold Left for the groups."))
        val nav = LocalNavigator.current
        NavRow(t("Player buttons (bar, More, hidden)"), { nav.push(Screen.OptionCards) }, tag = "setting_option_cards")
        NavRow(t("Remote buttons"), { nav.push(Screen.RemoteButtonSettings) }, tag = "setting_remote_buttons")
    }
}

/** System → Phone: phones and tablets only. */
@Composable
internal fun PhonePage() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }
    SectionColumn {
        // Swipes need a touch screen; a TV remote has none (review of PR #60).
        ToggleRow(t("Brightness and volume gestures"), settings.touchSideGestures, { update { it.copy(touchSideGestures = !it.touchSideGestures) } }, tag = "setting_touch_gestures", caption = t("Phones and tablets: swipe up/down in the left quarter of the screen to change brightness and in the right quarter for volume; the middle of the screen still changes channels."))
        // Discussion #69 (AlexYangYH): turning the phone works also with its rotation lock on.
        ToggleRow(t("Turn with the device, even with auto-rotate off"), settings.followTilt, { update { it.copy(followTilt = !it.followTilt) } }, tag = "setting_follow_tilt", caption = t("Sideways goes fullscreen and upright brings back the list and the TV guide, whatever the rotation lock says."))
        ToggleRow(t("Fullscreen stays upright"), settings.menu.fullscreenUpright, { update { it.copy(menu = it.menu.copy(fullscreenUpright = !it.menu.fullscreenUpright)) } }, tag = "setting_fullscreen_upright", caption = t("The fullscreen button fills the upright screen instead of turning it sideways. Back returns to the list."))
        // GitHub #73: the clock and battery stay in view; fullscreen video still hides them.
        ToggleRow(t("Show the status bar when the phone is upright"), settings.statusBarUpright, { update { it.copy(statusBarUpright = !it.statusBarUpright) } }, tag = "setting_status_bar")
    }
}

/** System → Search and history. */
@Composable
internal fun SearchPage() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }
    SectionColumn {
        Heading(t("Search"))
        ToggleRow(t("Favorites first in search"), settings.searchFavoritesFirst, { update { it.copy(searchFavoritesFirst = !it.searchFavoritesFirst) } }, tag = "setting_search_favorites_first")
        ToggleRow(t("Movies and series in search"), settings.searchLibrary, { update { it.copy(searchLibrary = !it.searchLibrary) } }, tag = "setting_search_library")
        ToggleRow(
            t("Also search descriptions, cast and directors"), settings.searchDetails, { update { it.copy(searchDetails = !it.searchDetails) } }, tag = "setting_search_details",
            caption = t("Programme descriptions and series' cast, director and story. Slower on very big guides."),
        )
        ToggleRow(t("Remember recent searches"), settings.searchHistoryOn, {
            update { it.copy(searchHistoryOn = !it.searchHistoryOn, recentSearches = if (it.searchHistoryOn) emptyList() else it.recentSearches) }
        }, tag = "setting_search_history")
        Heading(t("History"))
        ToggleRow(t("Remember watched programmes"), settings.programmeHistoryOn, {
            update { it.copy(programmeHistoryOn = !it.programmeHistoryOn, programmeHistory = if (it.programmeHistoryOn) emptyList() else it.programmeHistory) }
        }, tag = "setting_programme_history", caption = t("Search shows the programmes you watched lately; OK plays one again from catch-up when the channel has it."))
        ValueRow(t("Channels to keep"), "${settings.recentCount}", "setting_recent_count") {
            scope.launch { graph.settings.update { it.copy(recentCount = listOf(20, 50, 100).after(it.recentCount)) } }
        }
        ValueRow(t("Add a channel after watching for"), "${settings.recentDelaySec} s", "setting_recent_delay") {
            scope.launch { graph.settings.update { it.copy(recentDelaySec = listOf(3, 5, 10, 30).after(it.recentDelaySec)) } }
        }
        var done by remember { mutableStateOf(false) }
        NavRow(if (done) t("History cleared") else t("Clear history"), {
            settings.activePlaylistId?.let { pid -> scope.launch { graph.playlists.clearHistory(pid); done = true } }
        }, tag = "clear_history")
    }
}
