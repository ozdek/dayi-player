package app.dayiplayer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Row
import app.dayiplayer.ui.home.HomeDay
import app.dayiplayer.data.BarSide
import androidx.compose.ui.layout.layout
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.dayiplayer.data.WeatherPlace
import app.dayiplayer.ui.home.HomeAccount
import app.dayiplayer.ui.home.HomeHeader
import app.dayiplayer.ui.home.weatherNow
import app.dayiplayer.ui.phone.LocalPhoneAccounts
import app.dayiplayer.ui.phone.PhoneBottomBar
import app.dayiplayer.ui.phone.PhoneTab
import app.dayiplayer.ui.phone.hasMenu
import app.dayiplayer.ui.phone.headerButtons
import app.dayiplayer.ui.phone.radioFullScreen
import app.dayiplayer.ui.phone.tabOf
import app.dayiplayer.ui.phone.tabTag
import app.dayiplayer.ui.phone.tvBottom
import app.dayiplayer.ui.player.tryFocus
import app.dayiplayer.ui.theme.Tokens
import app.dayiplayer.ui.theme.pageBackground
import kotlinx.coroutines.delay

/**
 * The top bar of the TV and the tablet, shared with the screens under it. On a TV a screen opened from the bar asks for
 * the focus as it always did; while the bar [holding] it, that request is kept in [pending] instead of taking the focus,
 * and Down from the bar goes there.
 */
object TopBarState {
    /** The bar, one of the header's buttons or the bottom bar has the focus. */
    var focused: Boolean
        get() = inHeader || inFooter
        internal set(value) { inHeader = value; inFooter = false }

    internal var inHeader by mutableStateOf(false)
    internal var inFooter by mutableStateOf(false)

    /** Set by the guide while it is up: a playlist picked in the account window is shown by the guide itself. */
    var onPlaylist: ((Long) -> Unit)? = null

    /** The focus stays in the header until Down: the screens under it wait. */
    var holding by mutableStateOf(false)
        internal set

    /** The bar is on screen: Back on a section goes to it, not to the screen before. */
    var present by mutableStateOf(false)
        internal set

    /** How tall the header is, in pixels: the home page's picture reaches up behind it. */
    var height by mutableIntStateOf(0)
        internal set

    /** Asked to take the focus and not there yet. */
    internal var asked by mutableStateOf(false)

    /** Counts the asks: one made again before the screen saw the last one end still has to run. */
    internal var asks by mutableIntStateOf(0)
        private set

    /** The bar's entry (or header button) of the screen on view. */
    val bar = FocusRequester()

    private var pending: FocusRequester? = null

    internal var wanted = bar
        private set

    /** The bar takes the focus: on the entry of the screen on view, or on [target] in the header. */
    fun focus(target: FocusRequester = bar) {
        wanted = target
        pending = null
        holding = true
        asked = true
        asks++
    }

    /** A screen wants the focus on [target] while the bar holds it. */
    internal fun note(target: FocusRequester) {
        if (holding && target !== bar) pending = target
    }

    internal fun opening() {
        pending = null
        holding = true
    }

    internal fun takePending(): FocusRequester? = pending.also { pending = null }
}

/** The pages whose picture reaches up behind the header, which then has no background of its own. */
private fun hasArtBehind(screen: Screen) =
    screen == Screen.Home || screen == Screen.Library || screen is Screen.MovieDetails || screen is Screen.SeriesDetails

/** For such a page's picture: it starts [over] pixels higher, behind the header, and keeps its foot where it was. */
internal fun Modifier.behindTopBar(over: Int) = layout { measurable, constraints ->
    val height = constraints.maxHeight + over
    val picture = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
    layout(picture.width, constraints.maxHeight) { picture.place(0, -over) }
}

/** The pages the bar leads to: Back on them goes to the bar, then to the home page, then out. */
private fun isSection(screen: Screen) = when (screen) {
    Screen.Home, Screen.Guide, Screen.Library, Screen.Search, Screen.Sports, Screen.Radar, Screen.Radio,
    Screen.Recordings, Screen.Assistant, Screen.Settings,
    -> true
    else -> false
}

/**
 * A screen with the header and its bar of sections over it: every page of a TV or tablet, except full-screen video and
 * setting up. In the TV guide the bar gives its room to the channels while the focus is down in them.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TopBarFrame(upright: Boolean, video: Boolean, screen: @Composable BoxScope.() -> Unit) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val tv = LocalFormFactor.current == FormFactor.TV
    val active = LocalScreenActive.current
    val current = nav.current
    val settings by graph.settings.screenSettings.collectAsState(initial = graph.settings.latest)
    val kids by remember { graph.menuMemory.kidsOn() }.collectAsState(initial = graph.menuMemory.kids)
    val menu = MenuShown(settings, hasGuide = false, library = false, kids = kids)

    val possible = hasMenu(current, nav.entries.first()) && !video && !(tv && current == Screen.Player) &&
        !(radioFullScreen && current == Screen.Radio) && (tv || !WindowInsets.isImeVisible)
    val shown = possible && !(tv && current == Screen.Guide && !TopBarState.focused && !TopBarState.holding)
    SideEffect {
        TopBarState.present = possible
        if (!shown) { TopBarState.inHeader = false; TopBarState.inFooter = false }
        if (!possible) { TopBarState.holding = false; TopBarState.asked = false }
    }
    LaunchedEffect(TopBarState.asks) {
        if (!TopBarState.asked) return@LaunchedEffect
        // The header can take a frame or more to be there (hidden in the guide, or a screen just opened).
        for (i in 0 until 60) {
            // Not tryFocus: the header's own buttons are not a screen's request to keep for later.
            if (runCatching { TopBarState.wanted.requestFocus(FocusDirection.Enter) }.getOrDefault(false)) break
            delay(16)
        }
        TopBarState.asked = false
    }

    fun go(to: Screen) {
        nav.replaceAll(if (nav.entries.first() == Screen.NoPlaylist) Screen.NoPlaylist else Screen.Player)
        nav.push(to)
        nav.openedFromMenu()
    }

    var accounts by rememberSaveable { mutableStateOf(false) }
    var exit by remember { mutableStateOf(false) }
    val content = remember { FocusRequester() }
    val accountButton = remember { FocusRequester() }

    // Composed before the screen: what the screen itself closes with Back comes first.
    BackHandler(enabled = tv && active && possible && isSection(current) && !TopBarState.focused) { TopBarState.focus() }

    // What the viewer moved to the bottom (Settings → Menus and groups); the rest is in the header.
    val below = tvBottom(settings)
    // The tab of the page on view; a page without one keeps the tab it was opened from.
    val tab = nav.entries.asReversed().firstNotNullOfOrNull { tabOf(it) } ?: PhoneTab.LIVE
    val marked = if (tab == PhoneTab.SERIES && settings.libraryTogether) PhoneTab.LIBRARY else tab
    val entry = when {
        marked == PhoneTab.SEARCH && marked !in below -> "home_search"
        marked == PhoneTab.SETTINGS && marked !in below -> "home_settings"
        else -> tabTag(marked)
    }
    // A value, not a local function: the bars keep the lambda they get until what it captures changes.
    val held: (String) -> Modifier = { if (it == entry) Modifier.focusRequester(TopBarState.bar) else Modifier }

    /** The header, or with [bottom] the bar under the page: how the focus comes into it and leaves it. */
    fun Modifier.barFocus(bottom: Boolean) = this
        // Not holding just for having the focus: a list that drops its focused row leaves the focus
        // here by itself, and the screen has to be able to take it back.
        .onFocusChanged { if (bottom) TopBarState.inFooter = it.hasFocus else TopBarState.inHeader = it.hasFocus }
        .onPreviewKeyEvent {
            val leave = if (bottom) Key.DirectionUp else Key.DirectionDown
            if (it.type != KeyEventType.KeyDown || it.key != leave) return@onPreviewKeyEvent false
            // Back to where the screen wanted the focus, else to where it was.
            TopBarState.holding = false
            if (TopBarState.takePending()?.tryFocus() != true) content.tryFocus()
            true
        }
        .focusProperties {
            // From the page it lands on the page's own entry; Left and Right stop at the bar's ends.
            onEnter = {
                if (requestedFocusDirection == (if (bottom) FocusDirection.Down else FocusDirection.Up)) {
                    if (tv) TopBarState.holding = true
                    if ((marked in below) == bottom) TopBarState.bar.tryFocus()
                }
            }
            onExit = { if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) cancelFocusChange() }
        }
        .focusGroup()

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // The weather and date: in the header, or under the page with what was moved there.
            val dayBottom = settings.menu.dayBottom
            val place = remember(settings.menu.weatherPlace) { WeatherPlace.decode(settings.menu.weatherPlace) }
            val weather = if (shown) weatherNow(place) else null
            if (shown) {
                val side = Tokens.SafeMargin
                Box(
                    Modifier.fillMaxWidth().zIndex(1f).onSizeChanged { TopBarState.height = it.height }
                        // Some pages have their picture behind it.
                        .then(if (hasArtBehind(current)) Modifier else Modifier.pageBackground())
                        .barFocus(bottom = false)
                        .padding(start = side, end = side, top = if (tv) 16.dp else 12.dp),
                ) {
                    HomeHeader(
                        weather = weather, town = place?.name, accounts = (!kids || settings.profiles) && PhoneTab.ACCOUNT !in below,
                        onSettings = {
                            if (current != Screen.Settings) { if (tv) TopBarState.opening(); go(Screen.Settings) }
                            else app.dayiplayer.ui.settings.SettingsPlace.close()
                        },
                        onSearch = { if (current != Screen.Search) { if (tv) TopBarState.opening(); go(Screen.Search) } },
                        onAccounts = { accounts = true },
                        button = { (if (it == "home_account") Modifier.focusRequester(accountButton) else held(it)).testTag(it) },
                        selected = entry,
                        menu = {
                            CompositionLocalProvider(LocalPhoneAccounts provides { accounts = true }) {
                                PhoneBottomBar(
                                    tab, upright, item = held, onOpen = { if (tv) TopBarState.opening() }, top = true,
                                    wrap = settings.menu.tvTopSide != null,
                                )
                            }
                        },
                        settings = PhoneTab.SETTINGS !in below, search = PhoneTab.SEARCH !in below,
                        order = headerButtons(settings.menu.headerOrder),
                        side = settings.menu.tvTopSide, daySide = settings.menu.daySide, day = !dayBottom,
                    )
                }
            }
            Box(
                Modifier.weight(1f).fillMaxWidth()
                    .onFocusChanged { if (it.hasFocus) TopBarState.holding = false }
                    .focusProperties { onEnter = { if (TopBarState.holding && possible) cancelFocusChange() } }
                    .focusRequester(content)
                    .focusRestorer()
                    .focusGroup(),
                content = screen,
            )
            if (shown && (below.isNotEmpty() || dayBottom)) {
                Row(
                    Modifier.fillMaxWidth().pageBackground().barFocus(bottom = true)
                        .padding(start = Tokens.SafeMargin, end = Tokens.SafeMargin, bottom = if (tv) 8.dp else 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    val dayLeft = settings.menu.daySide == BarSide.LEFT
                    if (dayBottom && dayLeft) HomeDay(weather, null, Alignment.Start)
                    Box(Modifier.weight(1f)) {
                        if (below.isNotEmpty()) CompositionLocalProvider(LocalPhoneAccounts provides { accounts = true }) {
                            PhoneBottomBar(
                                tab, upright, onOpen = { if (tv) TopBarState.opening() }, top = true, footer = true,
                                item = { if (it == "home_account") Modifier.focusRequester(accountButton).then(held(it)) else held(it) },
                            )
                        }
                    }
                    if (dayBottom && !dayLeft) HomeDay(weather, null, Alignment.End)
                }
            }
        }
        if (accounts) {
            HomeAccount(settings, onClose = { accounts = false; if (tv && possible) TopBarState.focus(accountButton) }) { add ->
                accounts = false
                app.dayiplayer.ui.settings.settingsOpenPlaylists(add)
                if (current != Screen.Settings) { if (tv) TopBarState.opening(); go(Screen.Settings) }
            }
        }
        if (exit) {
            fun stay() { exit = false; TopBarState.focus() }
            app.dayiplayer.ui.components.ExitDialog(onLeave = { (context as? Activity)?.finish() }, onStay = { stay() })
        }
    }

    // Added as the header gets the focus, so it comes before the screen's own Back.
    if (tv && active && possible && TopBarState.focused && isSection(current) && !accounts && !exit) BackHandler {
        when {
            current != Screen.Home && menu.home -> { TopBarState.opening(); go(Screen.Home); TopBarState.focus() }
            settings.confirmExit -> exit = true
            else -> (context as? Activity)?.finish()
        }
    }
}
