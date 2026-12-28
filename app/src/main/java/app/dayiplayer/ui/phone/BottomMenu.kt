package app.dayiplayer.ui.phone

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.library.LibraryTab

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
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth(), content = screen)
        if (!video && !(radioFullScreen && nav.current == Screen.Radio) && hasMenu(nav.current, nav.entries.first()) && !WindowInsets.isImeVisible) {
            // A page without a tab of its own (recordings, a person…) keeps the tab it was opened from.
            PhoneBottomBar(nav.entries.asReversed().firstNotNullOfOrNull { tabOf(it) } ?: PhoneTab.LIVE, upright)
        }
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
