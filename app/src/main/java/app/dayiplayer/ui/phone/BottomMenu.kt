package app.dayiplayer.ui.phone

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dayiplayer.data.WeatherPlace
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.MenuShown
import app.dayiplayer.ui.Navigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.components.rememberNow
import app.dayiplayer.ui.home.HomeAccount
import app.dayiplayer.ui.home.WeatherLine
import app.dayiplayer.ui.home.weatherNow
import app.dayiplayer.ui.library.LibraryTab
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens

/** The radio's own full screen (its visualizer) takes the menu's room too. */
internal var radioFullScreen by mutableStateOf(false)

/**
 * A screen with the menu under it on phones (TVs and tablets: [app.dayiplayer.ui.TopBarFrame]): every screen has it, Settings and the pages under the tabs
 * included, except full-screen video ([video]) and setting up. It gives its room to the keyboard. [upright]: the Live
 * screen has its list under the video.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BottomMenu(upright: Boolean, video: Boolean, screen: @Composable BoxScope.() -> Unit) {
    val nav = LocalNavigator.current
    if (LocalFormFactor.current != FormFactor.PHONE) return app.dayiplayer.ui.TopBarFrame(upright, video, screen)
    val graph = LocalGraph.current
    val settings by graph.settings.screenSettings.collectAsState(initial = graph.settings.latest)
    var accounts by rememberSaveable { mutableStateOf(false) }
    val menu = !video && !(radioFullScreen && nav.current == Screen.Radio) && hasMenu(nav.current, nav.entries.first()) && !WindowInsets.isImeVisible
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                CompositionLocalProvider(LocalPhoneAccounts provides { accounts = true }) { screen() }
            }
            if (menu) {
                // A page without a tab of its own (recordings, a person…) keeps the tab it was opened from.
                PhoneBottomBar(nav.entries.asReversed().firstNotNullOfOrNull { tabOf(it) } ?: PhoneTab.LIVE, upright)
            }
        }
        if (accounts) {
            HomeAccount(settings, onClose = { accounts = false }) { add ->
                accounts = false
                app.dayiplayer.ui.settings.settingsOpenPlaylists(add)
                if (nav.current != Screen.Settings) nav.push(Screen.Settings)
            }
        }
    }
}

/** Opens the accounts window, which is drawn over the page and the bottom bar ([BottomMenu]). */
internal val LocalPhoneAccounts = staticCompositionLocalOf<() -> Unit> { {} }

/**
 * Search, Settings, the accounts and the assistant on phones, in a rounded bar like the one at the bottom ([PhoneBottomBar]).
 * Only the home page has them ([PhoneTopRow]); with the home page turned off, the Live screen does ([PhoneLiveTitle]).
 * [button] gives each one its focus.
 */
@Composable
private fun PhoneButtons(onAccounts: () -> Unit, width: Dp, button: (String) -> Modifier) {
    val nav = LocalNavigator.current
    val graph = LocalGraph.current
    val settings by graph.settings.screenSettings.collectAsState(initial = graph.settings.latest)
    val kids by graph.profiles.kidsOn.collectAsState(initial = false)
    val assistant = MenuShown(settings, hasGuide = false, library = false, kids = kids).assistant
    Row(
        Modifier.clip(Tokens.PillShape).background(Tokens.Surface).border(1.dp, Tokens.Raised, Tokens.PillShape)
            .padding(horizontal = 6.dp, vertical = 4.dp).testTag("phone_top_bar"),
    ) {
        BarItem(width, Icons.Rounded.Search, t("Search"), false, "tab_search", button("tab_search")) { openSection(nav, Screen.Search) }
        BarItem(width, Icons.Rounded.Settings, t("Settings"), false, "tab_settings", button("tab_settings")) { openSection(nav, Screen.Settings) }
        if (!kids || settings.profiles) BarItem(width, Icons.Rounded.AccountCircle, t("Account"), false, "home_account", button("home_account"), onAccounts)
        if (assistant) BarItem(width, Icons.Rounded.AutoAwesome, t("Assistant"), false, "tab_assistant", button("tab_assistant")) { openSection(nav, Screen.Assistant) }
    }
}

/** The top of the home page on phones, in its scrolling header: the logo, [PhoneButtons], then the weather and the date. */
@Composable
internal fun PhoneTopRow(onAccounts: () -> Unit, modifier: Modifier = Modifier, button: (String) -> Modifier = { Modifier }) {
    val graph = LocalGraph.current
    val settings by graph.settings.screenSettings.collectAsState(initial = graph.settings.latest)
    val place = remember(settings.menu.weatherPlace) { WeatherPlace.decode(settings.menu.weatherPlace) }
    val weather = weatherNow(place)
    val date = app.dayiplayer.ui.formatDate("EEEdMMMM", rememberNow(15_000))
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // A narrow phone: smaller entries, so the weather and date keep their room.
        val narrow = maxWidth < 360.dp
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (narrow) 4.dp else 8.dp)) {
            Image(painterResource(app.dayiplayer.R.mipmap.logo_round), contentDescription = app.dayiplayer.branded("Dayı Player"), modifier = Modifier.size(if (narrow) 30.dp else 38.dp))
            PhoneButtons(onAccounts, if (narrow) 44.dp else 50.dp, button)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                weather?.let { WeatherLine(it, place?.name) }
                Text(date, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
            }
        }
    }
}

/** The Live screen's name over its video on phones; without a home page, [PhoneButtons] sit beside it. */
@Composable
internal fun PhoneLiveTitle() {
    val graph = LocalGraph.current
    val settings by graph.settings.screenSettings.collectAsState(initial = graph.settings.latest)
    Row(
        Modifier.fillMaxWidth()
            // With the status bar hidden this screen reaches the top: the title still keeps clear of a camera cut-out.
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
            .padding(horizontal = 16.dp, vertical = 8.dp).testTag("phone_live_header"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            t("Live TV"), modifier = Modifier.weight(1f).testTag("phone_live_title"), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(color = Tokens.Text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold),
        )
        if (!settings.showHome) PhoneButtons(LocalPhoneAccounts.current, 48.dp) { Modifier }
    }
}

/** Opens a section of the menu over the Live screen (without a playlist: over the page that says so). */
internal fun openSection(nav: Navigator, screen: Screen) {
    if (nav.current == screen) return
    nav.replaceAll(if (nav.entries.first() == Screen.NoPlaylist) Screen.NoPlaylist else Screen.Player)
    nav.push(screen)
}

/** Not while the app is being set up ([first]: the screen at the bottom of the stack) or a playlist is loading. */
internal fun hasMenu(screen: Screen, first: Screen): Boolean = first != Screen.Welcome && when (screen) {
    Screen.Loading, Screen.Welcome, Screen.NoPlaylist, is Screen.Syncing, is Screen.VodPlayer, Screen.MultiView -> false
    is Screen.AddPlaylist -> first == Screen.Player
    else -> true
}

internal fun tabOf(screen: Screen): PhoneTab? = when (screen) {
    Screen.Player -> if (PhoneHomeView.current == PhoneView.GUIDE) PhoneTab.GUIDE else PhoneTab.LIVE
    Screen.Guide -> PhoneTab.GUIDE
    Screen.Home -> PhoneTab.HOME
    Screen.Radio -> PhoneTab.RADIO
    Screen.Library -> libraryTab(LibraryTab.series)
    is Screen.LibraryAll -> libraryTab(screen.series)
    is Screen.ManageLibraryGroups -> libraryTab(screen.series)
    is Screen.MovieDetails -> PhoneTab.LIBRARY
    is Screen.SeriesDetails -> PhoneTab.SERIES
    Screen.Search -> PhoneTab.SEARCH
    Screen.Sports -> PhoneTab.SPORTS
    Screen.Radar -> PhoneTab.RADAR
    Screen.Recordings -> PhoneTab.RECORDINGS
    Screen.Assistant -> PhoneTab.ASSISTANT
    Screen.Settings, Screen.SettingsOrder, Screen.RailOrder, Screen.InfoBarLayout, Screen.RemoteButtonSettings -> PhoneTab.SETTINGS
    else -> null
}

private fun libraryTab(series: Boolean) = if (series) PhoneTab.SERIES else PhoneTab.LIBRARY
