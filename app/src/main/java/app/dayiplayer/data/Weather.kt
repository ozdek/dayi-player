package app.dayiplayer.data

import app.dayiplayer.data.sync.getOrThrow
import java.net.URLEncoder
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONObject

/** A town the viewer chose for the weather. Stored as one text: "latitude,longitude,name". */
data class WeatherPlace(val name: String, val latitude: Double, val longitude: Double, val area: String = "") {
    fun encode() = String.format(Locale.US, "%.4f,%.4f,", latitude, longitude) + name

    companion object {
        fun decode(text: String?): WeatherPlace? {
            val parts = text?.split(",", limit = 3) ?: return null
            if (parts.size != 3 || parts[2].isBlank()) return null
            return WeatherPlace(parts[2], parts[0].toDoubleOrNull() ?: return null, parts[1].toDoubleOrNull() ?: return null)
        }
    }
}

/** The sky in a few kinds, each with a picture of its own. */
enum class Sky { CLEAR, CLOUDY, FOG, RAIN, SNOW, STORM }

data class WeatherNow(val degrees: Int, val sky: Sky, val day: Boolean)

/**
 * The weather on the home page, from Open-Meteo (https://open-meteo.com: free for non-commercial use, no key, CC BY 4.0,
 * credited where the town is chosen). Only the chosen town's coordinates are sent, and nothing before one is chosen.
 */
object Weather {
    private const val KEEP_MS = 30 * 60_000L
    private var kept: Triple<String, Long, WeatherNow>? = null

    /** Fahrenheit where people read it so. */
    fun fahrenheit(locale: Locale = Locale.getDefault()) = locale.country in setOf("US", "BS", "BZ", "KY", "PW", "LR")

    internal fun sky(code: Int): Sky = when (code) {
        0, 1 -> Sky.CLEAR
        2, 3 -> Sky.CLOUDY
        45, 48 -> Sky.FOG
        in 51..67, in 80..82 -> Sky.RAIN
        in 71..77, 85, 86 -> Sky.SNOW
        in 95..99 -> Sky.STORM
        else -> Sky.CLOUDY
    }

    internal fun parseNow(json: String): WeatherNow? = runCatching {
        val current = JSONObject(json).getJSONObject("current")
        WeatherNow(Math.round(current.getDouble("temperature_2m")).toInt(), sky(current.getInt("weather_code")), current.optInt("is_day", 1) == 1)
    }.getOrNull()

    internal fun parsePlaces(json: String): List<WeatherPlace> {
        val results = runCatching { JSONObject(json).optJSONArray("results") }.getOrNull() ?: return emptyList()
        return (0 until results.length()).mapNotNull { i ->
            val o = results.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("name").ifBlank { return@mapNotNull null }
            val latitude = o.optDouble("latitude").takeUnless { it.isNaN() } ?: return@mapNotNull null
            val longitude = o.optDouble("longitude").takeUnless { it.isNaN() } ?: return@mapNotNull null
            val area = listOf(o.optString("admin1"), o.optString("country")).filter { it.isNotBlank() && it != name }.joinToString(", ")
            WeatherPlace(name, latitude, longitude, area)
        }
    }

    /** Towns called [query]; null when the service could not be asked. */
    suspend fun places(http: OkHttpClient, query: String, language: String = app.dayiplayer.ui.I18n.locale.language): List<WeatherPlace>? = withContext(Dispatchers.IO) {
        val url = "https://geocoding-api.open-meteo.com/v1/search?count=8&name=" + URLEncoder.encode(query.trim(), "UTF-8") + "&language=" + language
        runCatching { http.getOrThrow(url, null, "Weather").use { parsePlaces(it.body.string()) } }.getOrNull()
    }

    /** The weather in [place] now, asked again after half an hour; the last answer while the service can't be reached. */
    suspend fun now(http: OkHttpClient, place: WeatherPlace, fahrenheit: Boolean = fahrenheit()): WeatherNow? = withContext(Dispatchers.IO) {
        val key = place.encode() + fahrenheit
        val last = kept?.takeIf { it.first == key }
        if (last != null && System.currentTimeMillis() - last.second < KEEP_MS) return@withContext last.third
        val url = String.format(Locale.US, "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,weather_code,is_day", place.latitude, place.longitude) +
            if (fahrenheit) "&temperature_unit=fahrenheit" else ""
        val answer = runCatching { http.getOrThrow(url, null, "Weather").use { parseNow(it.body.string()) } }.getOrNull()
        if (answer != null) kept = Triple(key, System.currentTimeMillis(), answer)
        answer ?: last?.third
    }
}
