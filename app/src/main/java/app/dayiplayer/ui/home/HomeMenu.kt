package app.dayiplayer.ui.home

import android.app.Activity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.MenuShown
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.guide.NavRail
import app.dayiplayer.ui.guide.RailItem
import app.dayiplayer.ui.library.onSwipe
import app.dayiplayer.ui.player.Choice
import app.dayiplayer.ui.player.ChoiceDialog
import app.dayiplayer.ui.phone.PhoneHomeView
import app.dayiplayer.ui.phone.PhoneView
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.ThemeState
import app.dayiplayer.ui.theme.Tokens

/**
 * The side menu over the home page: Left past the first entry of a row, a swipe towards the end of the line, or Back. There
 * is no channel list here, so it is the main menu at once. Right, a tap beside it or a swipe back closes it; Back asks
 * whether to exit the app, and closes it on yes.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun HomeMenu(onClose: () -> Unit) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val tv = LocalFormFactor.current == FormFactor.TV
    val settings by graph.settings.screenSettings.collectAsStateWithLifecycle(graph.settings.latest)
    val pid = settings.activePlaylistId
    val hasGuide by remember(pid) { pid?.let { graph.db.channels().hasGuide(it) } ?: kotlinx.coroutines.flow.flowOf(false) }.collectAsStateWithLifecycle(false)
    val library by remember(pid) { graph.library.showsEntry(pid) }.collectAsStateWithLifecycle(false)
    val kids by graph.profiles.kidsOn.collectAsStateWithLifecycle(false)
    val profiles by graph.profiles.observe().collectAsStateWithLifecycle(emptyList())
    val menu = MenuShown(settings, hasGuide, library, kids)
    val close by rememberUpdatedState(onClose)
    fun go(screen: Screen) { close(); nav.push(screen) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // By touch it slides in, as the finger does.
    val away = remember { Animatable(if (!tv && ThemeState.animations) 1f else 0f) }
    LaunchedEffect(Unit) { away.animateTo(0f, tween(180)) }
    var asking by remember { mutableStateOf(false) }
    if (asking) {
        // In place of the menu, which holds on to the focus. No, or Back again: the page, as it was.
        val context = LocalContext.current
        androidx.activity.compose.BackHandler(onBack = onClose)
        ChoiceDialog(
            t("Exit Dayı Player?"),
            listOf(
                Choice(t("Exit Dayı Player"), false) { (context as? Activity)?.finish() },
                Choice(t("Cancel"), false) { close() },
            ),
            tag = "home_exit", onDismiss = onClose,
        )
        return
    }
    androidx.activity.compose.BackHandler { asking = true }
    Box(
        Modifier.fillMaxSize().background(Tokens.Scrim)
            .onSwipe(enabled = !tv, towardsStart = true, onSwipe = onClose)
            .pointerInput(Unit) { detectTapGestures { close() } }
            .onPreviewKeyEvent {
                // Towards the page closes; the other way there is nothing, and the focus stays in the menu.
                val out = if (rtl) Key.DirectionLeft else Key.DirectionRight
                if (it.key != Key.DirectionLeft && it.key != Key.DirectionRight) false
                else { if (it.type == KeyEventType.KeyDown && it.key == out) close(); true }
            }
            .focusProperties { onExit = { cancelFocusChange() } }.focusGroup()
            .testTag("home_menu_beside"),
    ) {
        Box(
            Modifier.fillMaxHeight().graphicsLayer { translationX = (if (rtl) 1f else -1f) * away.value * size.width }
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            NavRail(
                onSearch = { go(Screen.Search) },
                onTv = {
                    close()
                    PhoneHomeView.current = PhoneView.CHANNELS
                    nav.replaceAll(if (nav.entries.first() == Screen.NoPlaylist) Screen.NoPlaylist else Screen.Player)
                },
                onSettings = { go(Screen.Settings) },
                onLibrary = if (menu.library) ({ go(Screen.Library) }) else null,
                onRecordings = if (menu.recordings) ({ go(Screen.Recordings) }) else null,
                onSports = if (menu.sports) ({ go(Screen.Sports) }) else null,
                onRadar = if (menu.radar) ({ go(Screen.Radar) }) else null,
                onRadio = if (menu.radio) ({ go(Screen.Radio) }) else null,
                onHome = onClose,
                onAssistant = if (menu.assistant) ({ go(Screen.Assistant) }) else null,
                profileName = if (settings.profiles) profiles.firstOrNull { it.id == settings.activeProfileId }?.name ?: t("Profiles") else null,
                onProfile = { close(); graph.askProfile.value = true },
                here = RailItem.HOME, focusFirst = RailItem.HOME,
            )
        }
    }
}
