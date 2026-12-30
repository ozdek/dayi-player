package app.dayiplayer.ui.home

import app.dayiplayer.data.BarSide
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Dehaze
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Thunderstorm
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.tv.material3.Icon
import app.dayiplayer.data.Sky
import app.dayiplayer.data.Weather
import app.dayiplayer.data.WeatherNow
import app.dayiplayer.data.WeatherPlace
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.components.formatTime
import app.dayiplayer.ui.components.rememberNow
import app.dayiplayer.ui.phone.PhoneTab
import app.dayiplayer.ui.phone.headerButtons
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The weather in the viewer's town while the page is on screen; null without a town, or before an answer. */
@Composable
internal fun weatherNow(place: WeatherPlace?): WeatherNow? {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    var weather by remember(place) { mutableStateOf<WeatherNow?>(null) }
    LifecycleStartEffect(place) {
        val job = scope.launch {
            while (place != null) {
                weather = Weather.now(graph.http, place)
                delay(if (weather == null) 60_000L else 10 * 60_000L)
            }
        }
        onStopOrDispose { job.cancel() }
    }
    return weather
}

/**
 * The top of a TV's or tablet's pages: the app's name on the left; settings, search, the accounts, the weather and the clock on the right
 * (a phone's: [app.dayiplayer.ui.phone.PhoneTopRow]). [button] gives each button its tag and focus. The [menu] of sections sits between the logo and the buttons,
 * and the weather (without the town) goes beside the time to leave it room; [selected] is the button of the page on view.
 */
@Composable
internal fun HomeHeader(
    weather: WeatherNow?, town: String?, accounts: Boolean,
    onSettings: () -> Unit, onSearch: () -> Unit, onAccounts: () -> Unit, button: (String) -> Modifier,
    menu: (@Composable () -> Unit)? = null, selected: String? = null,
    /** False for a button the viewer moved to the bottom bar. */
    settings: Boolean = true, search: Boolean = true,
    /** The viewer's order of the three buttons ([headerButtons]). */
    order: List<PhoneTab> = headerButtons(emptyList()),
    /** The [menu] and the buttons together on this side; null: the menu in the middle, the buttons after it. */
    side: BarSide? = null,
    /** The weather, clock and date: [BarSide.LEFT] beside the logo, else at the right end; false [day]: they are elsewhere. */
    daySide: BarSide? = null, day: Boolean = true,
) {
    val dayLeft = daySide == BarSide.LEFT
    val dayBlock: @Composable () -> Unit = { HomeDay(weather, town.takeIf { menu == null }, if (dayLeft) Alignment.Start else Alignment.End) }
    Column(Modifier.testTag("home_header"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Image(painterResource(app.dayiplayer.R.mipmap.logo_round), contentDescription = null, modifier = Modifier.size(42.dp))
            if (day && dayLeft) dayBlock()
            // With the sections in the header there is no room for the name beside the logo.
            if (menu == null) Text(
                app.dayiplayer.branded("Dayı Player"), modifier = Modifier.weight(1f), maxLines = 1,
                style = TextStyle(color = Tokens.Text, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold),
            )
            val buttons: @Composable () -> Unit = {
                order.forEach { tab ->
                    androidx.compose.runtime.key(tab) {
                        when {
                            tab == PhoneTab.SETTINGS && settings -> RoundButton(Icons.Rounded.Settings, t("Settings"), button("home_settings"), onSettings, selected == "home_settings")
                            tab == PhoneTab.SEARCH && search -> RoundButton(Icons.Rounded.Search, t("Search"), button("home_search"), onSearch, selected == "home_search")
                            tab == PhoneTab.ACCOUNT && accounts -> RoundButton(Icons.Rounded.AccountCircle, t("Account details"), button("home_account"), onAccounts, menu != null && app.dayiplayer.ui.components.newVersion() != null)
                        }
                    }
                }
            }
            when {
                menu == null -> buttons()
                side == null -> {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { menu() }
                    buttons()
                }
                else -> Box(
                    Modifier.weight(1f),
                    contentAlignment = when (side) {
                        BarSide.LEFT -> Alignment.CenterStart
                        BarSide.CENTER -> Alignment.Center
                        BarSide.RIGHT -> Alignment.CenterEnd
                    },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        // The buttons are measured first: a long menu scrolls in what they leave.
                        Box(Modifier.weight(1f, fill = false)) { menu() }
                        buttons()
                    }
                }
            }
            if (day && !dayLeft) dayBlock()
        }
    }
}

/** The weather, the clock and the date of a TV's or tablet's page. With a [town] the weather stands on its own, else beside the time. */
@Composable
internal fun HomeDay(weather: WeatherNow?, town: String?, align: Alignment.Horizontal) {
    val now = rememberNow(15_000)
    Row(Modifier.testTag("home_day"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        if (town != null) weather?.let { WeatherLine(it, town) }
        Column(horizontalAlignment = align) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (town == null) weather?.let { WeatherLine(it, null) }
                Text(formatTime(now), style = TextStyle(color = Tokens.Text, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.Bold))
            }
            Text(app.dayiplayer.ui.formatDate("EEEdMMMM", now), maxLines = 1, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
        }
    }
}

@Composable
internal fun RoundButton(icon: ImageVector, name: String, modifier: Modifier, onClick: () -> Unit, lit: Boolean = false, size: androidx.compose.ui.unit.Dp = 44.dp) {
    // As the menu's entries: the accent's colour alone shows the focus, without a fill or a frame.
    FocusSurface(onClick = onClick, modifier = modifier, shape = CircleShape, scale = 1.08f, ring = false, focusedContainer = Tokens.Cell) {
        val focused = app.dayiplayer.ui.components.LocalSurfaceFocused.current.value
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = name, tint = if (lit || focused) Tokens.Cyan else Tokens.Text, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
internal fun WeatherLine(w: WeatherNow, town: String?) {
    val icon = when (w.sky) {
        Sky.CLEAR -> if (w.day) Icons.Rounded.WbSunny else Icons.Rounded.Bedtime
        Sky.CLOUDY -> Icons.Rounded.Cloud
        Sky.FOG -> Icons.Rounded.Dehaze
        Sky.RAIN -> Icons.Rounded.Grain
        Sky.SNOW -> Icons.Rounded.AcUnit
        Sky.STORM -> Icons.Rounded.Thunderstorm
    }
    Row(Modifier.testTag("home_weather").padding(start = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, contentDescription = null, tint = Tokens.Cyan, modifier = Modifier.size(20.dp))
        Text("${w.degrees}°", style = TextStyle(color = Tokens.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold))
        town?.let { Text(it, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize)) }
    }
}
