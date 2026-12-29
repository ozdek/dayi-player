package app.dayiplayer.ui.phone

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.home.HomeAccount
import app.dayiplayer.ui.home.RoundButton
import app.dayiplayer.ui.library.LibraryTab
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens
import app.dayiplayer.ui.theme.pageBackground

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
    val kids by graph.profiles.kidsOn.collectAsState(initial = false)
    var accounts by rememberSaveable { mutableStateOf(false) }
    val menu = !video && !(radioFullScreen && nav.current == Screen.Radio) && hasMenu(nav.current, nav.entries.first()) && !WindowInsets.isImeVisible
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // The home page has the button in its own header.
            if (menu && nav.current != Screen.Home && (!kids || settings.profiles)) TopRow { accounts = true }
            Box(Modifier.weight(1f).fillMaxWidth(), content = screen)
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

/** The app's name and the account button, over every page but the home page. */
@Composable
private fun TopRow(onAccounts: () -> Unit) {
    Row(
        // With the status bar hidden the Live screen reaches the top: the row still keeps clear of a camera cut-out.
        Modifier.fillMaxWidth().pageBackground()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
            .padding(horizontal = 16.dp, vertical = 2.dp).testTag("phone_top_row"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Image(painterResource(app.dayiplayer.R.mipmap.logo_round), contentDescription = null, modifier = Modifier.size(28.dp))
        Text(
            app.dayiplayer.branded("Dayı Player"), modifier = Modifier.weight(1f), maxLines = 1,
            style = TextStyle(color = Tokens.Text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold),
        )
        RoundButton(Icons.Rounded.AccountCircle, t("Account details"), Modifier.testTag("home_account"), onAccounts)
    }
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
