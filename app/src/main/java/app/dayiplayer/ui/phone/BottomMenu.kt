package app.dayiplayer.ui.phone

import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.BarSide
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.DisposableEffect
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
import app.dayiplayer.ui.home.RoundButton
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
    // The bar floats over the page. Pages with a list of their own go on under it, and end their list with [LocalBarRoom];
    // the others stop above it.
    var barHeight by remember { mutableIntStateOf(0) }
    val covers = remember { mutableIntStateOf(0) }
    val room = if (menu) with(LocalDensity.current) { barHeight.toDp() } else 0.dp
    val under = goesUnderBar(nav.current)
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().padding(bottom = if (under) 0.dp else room)) {
            CompositionLocalProvider(
                LocalPhoneAccounts provides { accounts = true },
                LocalBarRoom provides if (under) room else 0.dp,
                LocalBarCovers provides covers,
            ) { screen() }
        }
        // Not over a sheet or a drawer of the page ([CoversBar]).
        if (menu && covers.intValue == 0) Box(Modifier.align(Alignment.BottomCenter).onSizeChanged { barHeight = it.height }) {
            // A page without a tab of its own (recordings, a person…) keeps the tab it was opened from.
            CompositionLocalProvider(LocalPhoneAccounts provides { accounts = true }) {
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

/** The room the floating bar takes at the foot of the page: a list that goes on under the bar ends with it. */
internal val LocalBarRoom = compositionLocalOf { 0.dp }

private val LocalBarCovers = staticCompositionLocalOf<MutableIntState?> { null }

/** Hides the bar while this is on the screen: a sheet or a drawer drawn inside the page would be under it. */
@Composable
internal fun CoversBar() {
    val covers = LocalBarCovers.current ?: return
    DisposableEffect(covers) {
        covers.intValue++
        onDispose { covers.intValue-- }
    }
}

private fun goesUnderBar(screen: Screen) = when (screen) {
    Screen.Player, Screen.Guide, Screen.Home, Screen.Search, Screen.Radar, Screen.Settings, Screen.Library, Screen.Recordings,
    is Screen.LibraryAll, is Screen.MovieDetails, is Screen.SeriesDetails -> true
    else -> false
}

/** Opens the accounts window, which is drawn over the page and the bottom bar ([BottomMenu]). */
internal val LocalPhoneAccounts = staticCompositionLocalOf<() -> Unit> { {} }

/** The buttons a phone has at the top: what the viewer put there ([phoneTop]), in the menu's order. */
@Composable
private fun topTabs(current: PhoneTab): List<PhoneTab> {
    val graph = LocalGraph.current
    val settings by graph.settings.screenSettings.collectAsState(initial = graph.settings.latest)
    val above = phoneTop(settings)
    return menuTabs(settings, top = false, current).filter { it in above }
}

/**
 * The top buttons of a phone, round like the header's. Only the home page has them ([PhoneTopRow]); with the home page
 * turned off, the Live screen does ([PhoneLiveTitle]). They scroll sideways when they don't fit, and keep to [side] of their
 * room. [button] gives each one its focus.
 */
@Composable
private fun PhoneButtons(tabs: List<PhoneTab>, upright: Boolean, size: Dp, side: BarSide, modifier: Modifier, button: (String) -> Modifier) {
    val open = tabOpener(upright)
    val graph = LocalGraph.current
    val settings by graph.settings.screenSettings.collectAsState(initial = graph.settings.latest)
    val at = when (side) {
        BarSide.LEFT -> Alignment.CenterStart
        BarSide.CENTER -> Alignment.Center
        BarSide.RIGHT -> Alignment.CenterEnd
    }
    Box(modifier, contentAlignment = at) {
        Row(Modifier.horizontalScroll(rememberScrollState()).testTag("phone_top_bar"), horizontalArrangement = Arrangement.spacedBy(gap(size))) {
            tabs.forEach { tab ->
                val tag = tabTag(tab)
                RoundButton(tabIcon(tab), tabLabel(tab, settings.libraryTogether), button(tag).testTag(tag), { open(tab) }, size = size)
            }
        }
    }
}

private fun gap(size: Dp) = if (size < 44.dp) 4.dp else 8.dp

/** The width [count] buttons of [size] take side by side. */
private fun buttonsWidth(count: Int, size: Dp) = if (count == 0) 0.dp else size * count + gap(size) * (count - 1)

/**
 * The top of the home page on phones, in its scrolling header: the logo, the top buttons, the weather and the date. More
 * buttons than fit beside the date get a row of their own.
 */
@Composable
internal fun PhoneTopRow(onAccounts: () -> Unit, modifier: Modifier = Modifier, button: (String) -> Modifier = { Modifier }) {
    val graph = LocalGraph.current
    val settings by graph.settings.screenSettings.collectAsState(initial = graph.settings.latest)
    val tabs = topTabs(PhoneTab.HOME)
    val side = settings.menu.phoneTopSide ?: BarSide.LEFT
    val upright = LocalConfiguration.current.orientation != Configuration.ORIENTATION_LANDSCAPE
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // A narrow phone: smaller entries, so the weather and date keep their room.
        val narrow = maxWidth < 360.dp
        val size = if (narrow) 38.dp else 44.dp
        val logo = if (narrow) 32.dp else 40.dp
        val oneRow = logo + gap(size) * 2 + buttonsWidth(tabs.size, size) + 100.dp <= maxWidth
        val dayRoom = maxWidth - logo - gap(size) * 2 - buttonsWidth(tabs.size, size)
        val buttons: @Composable (Modifier) -> Unit = { room ->
            CompositionLocalProvider(LocalPhoneAccounts provides onAccounts) { PhoneButtons(tabs, upright, size, side, room, button) }
        }
        val withDay = !settings.menu.dayBottom
        // Unset: on the side away from the buttons.
        val dayLeft = (settings.menu.daySide ?: if (side == BarSide.RIGHT) BarSide.LEFT else BarSide.RIGHT) == BarSide.LEFT
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap(size))) {
                Image(painterResource(app.dayiplayer.R.mipmap.logo_round), contentDescription = app.dayiplayer.branded("Dayı Player"), modifier = Modifier.size(logo))
                if (!oneRow) {
                    if (withDay) PhoneDay(settings, Modifier.weight(1f), if (settings.menu.daySide == BarSide.LEFT) Alignment.Start else Alignment.End)
                } else {
                    // The day takes no more than the buttons leave it.
                    if (withDay && dayLeft) PhoneDay(settings, Modifier.widthIn(max = dayRoom), Alignment.Start)
                    buttons(Modifier.weight(1f))
                    if (withDay && !dayLeft) PhoneDay(settings, Modifier.widthIn(max = dayRoom), Alignment.End)
                }
            }
            if (!oneRow) buttons(Modifier.fillMaxWidth())
        }
    }
}

/** The town's weather over the date, on a phone's home page. */
@Composable
private fun PhoneDay(settings: AppSettings, modifier: Modifier, align: Alignment.Horizontal) {
    val place = remember(settings.menu.weatherPlace) { WeatherPlace.decode(settings.menu.weatherPlace) }
    val weather = weatherNow(place)
    val date = app.dayiplayer.ui.formatDate("EEEdMMMM", rememberNow(15_000))
    Column(modifier.testTag("phone_day"), horizontalAlignment = align) {
        weather?.let { WeatherLine(it, place?.name) }
        Text(date, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
    }
}

/** The weather and date under the home page, for a viewer who moved them to the bottom; above the bottom bar. */
@Composable
internal fun PhoneDayFooter() {
    val graph = LocalGraph.current
    val settings by graph.settings.screenSettings.collectAsState(initial = graph.settings.latest)
    PhoneDay(
        settings, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 6.dp + LocalBarRoom.current),
        if (settings.menu.daySide == BarSide.LEFT) Alignment.Start else Alignment.End,
    )
}

/** The Live screen's name over its video on phones; without a home page, the top buttons sit beside it. */
@Composable
internal fun PhoneLiveTitle() {
    val graph = LocalGraph.current
    val settings by graph.settings.screenSettings.collectAsState(initial = graph.settings.latest)
    val tabs = if (settings.showHome) emptyList() else topTabs(PhoneTab.LIVE)
    val side = settings.menu.phoneTopSide ?: BarSide.RIGHT
    val right = side == BarSide.RIGHT
    BoxWithConstraints(
        Modifier.fillMaxWidth()
            // With the status bar hidden this screen reaches the top: the title still keeps clear of a camera cut-out.
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
            .padding(horizontal = 16.dp, vertical = 8.dp).testTag("phone_live_header"),
    ) {
        val size = 40.dp
        val oneRow = buttonsWidth(tabs.size, size) + 130.dp <= maxWidth
        val title: @Composable (Modifier) -> Unit = { room ->
            Text(
                t("Live TV"), modifier = room.testTag("phone_live_title"), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(color = Tokens.Text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                title(if (oneRow && !right) Modifier else Modifier.weight(1f))
                if (oneRow && tabs.isNotEmpty()) PhoneButtons(tabs, upright = true, size, side, if (right) Modifier else Modifier.weight(1f)) { Modifier }
            }
            if (!oneRow) PhoneButtons(tabs, upright = true, size, side, Modifier.fillMaxWidth()) { Modifier }
        }
    }
}

/** Opens a section of the menu over the Live screen (without a playlist: over the page that says so). */
internal fun openSection(nav: Navigator, screen: Screen) {
    if (nav.current == screen) return
    nav.replaceAll(if (nav.entries.first() == Screen.NoPlaylist) Screen.NoPlaylist else Screen.Player)
    nav.push(screen)
    nav.openedFromMenu()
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
    Screen.Settings, Screen.BarPlaces, Screen.SettingsOrder, Screen.RailOrder, Screen.HomeSections, Screen.InfoBarLayout, Screen.RemoteButtonSettings -> PhoneTab.SETTINGS
    else -> null
}

private fun libraryTab(series: Boolean) = if (series) PhoneTab.SERIES else PhoneTab.LIBRARY
