package app.dayiplayer.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.Weather
import app.dayiplayer.data.WeatherPlace
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.organise.TextInputDialog
import app.dayiplayer.ui.player.Choice
import app.dayiplayer.ui.player.ChoiceDialog
import app.dayiplayer.ui.t
import kotlinx.coroutines.launch

/** The town of the home page's weather: typed, then picked from what Open-Meteo knows by that name. */
@Composable
internal fun WeatherCityRow(settings: AppSettings, update: ((AppSettings) -> AppSettings) -> Unit) {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val place = WeatherPlace.decode(settings.menu.weatherPlace)
    var typing by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<WeatherPlace>?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }

    fun keep(chosen: WeatherPlace?) = update { it.copy(menu = it.menu.copy(weatherPlace = chosen?.encode())) }

    ValueRow(
        t("Weather city"), if (searching) t("Loading…") else problem ?: place?.name ?: t("Off"), "setting_weather_city",
        caption = t("Shows the weather at the top of the home page. Only the city's position is sent. Weather data by Open-Meteo.com (CC BY 4.0)."),
    ) { if (!searching) typing = true }

    if (typing) Dialog({ typing = false }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        TextInputDialog(
            t("Weather city"), t("City name (empty: no weather)"), place?.name.orEmpty(),
            onSave = { typed ->
                typing = false
                problem = null
                if (typed.isBlank()) keep(null) else scope.launch {
                    searching = true
                    val places = Weather.places(graph.http, typed)
                    searching = false
                    when {
                        places == null -> problem = t("No connection")
                        places.isEmpty() -> problem = t("City not found")
                        places.size == 1 -> keep(places.first())
                        else -> found = places
                    }
                }
            },
            onCancel = { typing = false }, tag = "setting_weather_dialog", keyboardType = KeyboardType.Text,
        )
    }
    found?.let { places ->
        Dialog({ found = null }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            ChoiceDialog(
                t("Weather city"),
                places.map { p -> Choice(p.name, false, p.area.ifEmpty { null }) { keep(p); found = null } },
                tag = "setting_weather_places", onDismiss = { found = null },
            )
        }
    }
}
