package app.dayiplayer.ui.welcome

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.dayiplayer.ui.components.Text
import app.dayiplayer.R
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.theme.Tokens
import app.dayiplayer.ui.t

/**
 * The home with no playlist ("Set up later" on the first-run screen). Radio works without one; Live TV, Movies and
 * Series say what they need and lead to the screen that adds it. Settings stays one press away.
 */
@Composable
fun NoPlaylistScreen() {
    val nav = LocalNavigator.current
    val first = remember { FocusRequester() }
    val narrow = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 720
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Tokens.SafeMargin).testTag("no_playlist_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(painterResource(R.mipmap.ic_launcher_foreground), contentDescription = null, modifier = Modifier.size(88.dp))
        Spacer(Modifier.height(12.dp))
        Text(t("No playlist yet"), style = TextStyle(color = Tokens.Text, fontSize = Tokens.TitleSize, fontWeight = FontWeight.SemiBold))
        Spacer(Modifier.height(8.dp))
        Text(
            t("Add the playlist from your TV provider to watch live TV, movies and series. Radio works without one."),
            style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize, textAlign = TextAlign.Center),
            modifier = Modifier.widthIn(max = 560.dp),
        )
        Spacer(Modifier.height(24.dp))
        ActionButton(t("Add a playlist"), { nav.push(Screen.Welcome) }, Modifier.focusRequester(first), primary = true, tag = "no_playlist_add")
        Spacer(Modifier.height(24.dp))
        val cards: @Composable (Modifier) -> Unit = { m ->
            Card(t("Live TV"), t("Needs a playlist"), m.testTag("no_playlist_live")) { nav.push(Screen.Welcome) }
            Card(t("Movies"), t("Needs a playlist"), m.testTag("no_playlist_movies")) { nav.push(Screen.Welcome) }
            Card(t("Series"), t("Needs a playlist"), m.testTag("no_playlist_series")) { nav.push(Screen.Welcome) }
            Card(t("Radio"), t("Listen now, no playlist needed"), m.testTag("no_playlist_radio")) { nav.push(Screen.Radio) }
            Card(t("Settings"), t("Playlists, language and more"), m.testTag("no_playlist_settings")) { nav.push(Screen.Settings) }
        }
        if (narrow) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) { cards(Modifier.fillMaxWidth().height(80.dp)) }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { cards(Modifier.width(176.dp).height(104.dp)) }
        }
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}

@Composable
private fun Card(title: String, subtitle: String, modifier: Modifier, onClick: () -> Unit) {
    FocusSurface(onClick = onClick, modifier = modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = TextStyle(color = Tokens.Text, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.SemiBold))
            Text(subtitle, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
        }
    }
}
