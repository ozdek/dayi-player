package app.dayiplayer.ui.guide

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dayiplayer.ui.components.Clock
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.components.rememberNow
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The Teletext theme's page number and name, the day and the clock, and the blue band with the page's [title] and [group]. */
@Composable
internal fun TextPageTop(title: String, group: String) {
    val now = rememberNow(15_000)
    val line = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize)
    Row(Modifier.fillMaxWidth().padding(start = Tokens.SafeMargin, end = Tokens.SafeMargin, top = 12.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
        Text("P100", style = line)
        Text("DAYI TEXT 100", maxLines = 1, modifier = Modifier.weight(1f), style = line.copy(color = Tokens.Cyan))
        // "Show the date" already puts it in the clock.
        if (!app.dayiplayer.ui.theme.ThemeState.clockShowDate) Text(SimpleDateFormat("EEE dd/MM", Locale.getDefault()).format(Date(now)), maxLines = 1, style = line)
        Clock(line.copy(color = Tokens.Time))
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp).height(32.dp).background(Tokens.Surface).padding(horizontal = 12.dp).testTag("guide_text_band"),
        Arrangement.spacedBy(20.dp), Alignment.CenterVertically,
    ) {
        Text(title.uppercase(Locale.getDefault()), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f), style = TextStyle(color = Tokens.Selector, fontSize = 22.sp, fontWeight = FontWeight.Medium))
        Text(group, maxLines = 1, overflow = TextOverflow.Ellipsis, style = line)
    }
}

/** What the remote's keys do, in the four colours text pages had under them. [list]: the page shows one channel's programmes. */
@Composable
internal fun TextPageKeys(list: Boolean, backToMenu: Boolean) {
    val keys = listOfNotNull(
        if (list) null else Color(0xFFFF4040) to "◄ " + t("Groups"),
        Color(0xFF00FF00) to "OK " + t("Watch"),
        Color(0xFFFFFF00) to t("Hold OK") + " " + t("Options"),
        if (list) Color(0xFF00FFFF) to t("Back") + " " + t("TV guide") else if (backToMenu) Color(0xFF00FFFF) to t("Back") + " " + t("Menu") else null,
    )
    Row(Modifier.fillMaxWidth().padding(start = Tokens.SafeMargin, end = Tokens.SafeMargin, top = 4.dp, bottom = 10.dp).testTag("guide_text_keys"), Arrangement.SpaceBetween) {
        for ((colour, text) in keys) Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false), style = TextStyle(color = colour, fontSize = 13.sp))
    }
}
