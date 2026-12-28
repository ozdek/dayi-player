package app.dayiplayer.ui.home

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
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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
 * The top of the home page: the app's name on the left; settings, search, the accounts, the weather and the clock on the right.
 * A phone has Settings and Search in its bottom bar and a clock in its status bar: only the accounts, the weather and the date.
 * [button] gives each button its tag and focus. On a TV or tablet the [menu] of sections sits between the logo and the buttons,
 * and the weather (without the town) goes beside the time to leave it room; [selected] is the button of the page on view.
 */
@Composable
internal fun HomeHeader(
    phone: Boolean, weather: WeatherNow?, town: String?, accounts: Boolean,
    onSettings: () -> Unit, onSearch: () -> Unit, onAccounts: () -> Unit, button: (String) -> Modifier,
    menu: (@Composable () -> Unit)? = null, selected: String? = null,
) {
    val now = rememberNow(15_000)
    val date = SimpleDateFormat("EEE d MMMM", Locale.getDefault()).format(Date(now))
    Column(Modifier.testTag("home_header"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (phone) 10.dp else 14.dp)) {
            Image(painterResource(app.dayiplayer.R.mipmap.logo_round), contentDescription = null, modifier = Modifier.size(if (phone) 36.dp else 42.dp))
            // With the sections in the header there is no room for the name beside the logo.
            if (menu == null) Text(
                app.dayiplayer.branded("Dayı Player"), modifier = Modifier.weight(1f), maxLines = 1,
                style = TextStyle(color = Tokens.Text, fontSize = if (phone) 22.sp else 24.sp, fontWeight = FontWeight.ExtraBold),
            )
            if (menu != null) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { menu() }
            if (!phone) {
                RoundButton(Icons.Rounded.Settings, t("Settings"), button("home_settings"), onSettings, selected == "home_settings")
                RoundButton(Icons.Rounded.Search, t("Search"), button("home_search"), onSearch, selected == "home_search")
            }
            if (accounts) RoundButton(Icons.Rounded.AccountCircle, t("Account details"), button("home_account"), onAccounts, menu != null && app.dayiplayer.ui.components.newVersion() != null)
            if (!phone) {
                if (menu == null) weather?.let { WeatherLine(it, town) }
                Column(horizontalAlignment = Alignment.End) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (menu != null) weather?.let { WeatherLine(it, null) }
                        Text(formatTime(now), style = TextStyle(color = Tokens.Text, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.Bold))
                    }
                    Text(date, maxLines = 1, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
                }
            }
        }
        if (phone) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            weather?.let { WeatherLine(it, town) }
            Text(date, maxLines = 1, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
        }
    }
}

@Composable
private fun RoundButton(icon: ImageVector, name: String, modifier: Modifier, onClick: () -> Unit, lit: Boolean = false) {
    FocusSurface(onClick = onClick, modifier = modifier, shape = CircleShape, scale = 1.08f) {
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = name, tint = if (lit) Tokens.Cyan else Tokens.Text, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun WeatherLine(w: WeatherNow, town: String?) {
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
        town?.let { Text(it, maxLines = 1, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize)) }
    }
}
