package app.dayiplayer.core.radio

import com.squareup.moshi.JsonReader
import okio.Buffer
import java.net.URLEncoder

/** A station from the community directory at radio-browser.info. */
data class RadioStation(
    val uuid: String,
    val name: String,
    /** The playable link (the directory's resolved one when it has it). */
    val url: String,
    val logo: String?,
    val tags: String,
    val country: String,
    val codec: String,
    val bitrate: Int,
    val clicks: Int,
)

/** Requests to and answers from the radio-browser.info API (https://api.radio-browser.info/). No network here: see the app's client. */
object RadioBrowser {
    /** Round-robin name first, then the known servers, in case it doesn't answer. */
    val SERVERS = listOf(
        "https://all.api.radio-browser.info", "https://de1.api.radio-browser.info",
        "https://fi1.api.radio-browser.info", "https://de2.api.radio-browser.info",
    )

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** `/json/stations/search`: the most listened first, broken links left out; [country] is a two-letter code or empty for all. */
    fun searchPath(country: String, text: String, tag: String, offset: Int, limit: Int = PAGE): String = buildString {
        append("/json/stations/search?order=clickcount&reverse=true&hidebroken=true&limit=").append(limit).append("&offset=").append(offset)
        if (country.isNotBlank()) append("&countrycode=").append(enc(country.trim().uppercase()))
        if (text.isNotBlank()) append("&name=").append(enc(text.trim()))
        if (tag.isNotBlank()) append("&tag=").append(enc(tag.trim().lowercase()))
    }

    const val PAGE = 100

    fun parse(json: String): List<RadioStation> {
        val out = ArrayList<RadioStation>()
        val r = JsonReader.of(Buffer().writeUtf8(json))
        if (r.peek() != JsonReader.Token.BEGIN_ARRAY) return out
        r.beginArray()
        while (r.hasNext()) {
            var uuid = ""; var name = ""; var url = ""; var resolved = ""; var logo = ""; var tags = ""; var cc = ""; var codec = ""
            var bitrate = 0; var clicks = 0
            r.beginObject()
            while (r.hasNext()) {
                val k = r.nextName()
                if (r.peek() == JsonReader.Token.NULL) { r.skipValue(); continue }
                when (k) {
                    "stationuuid" -> uuid = r.nextString()
                    "name" -> name = r.nextString()
                    "url" -> url = r.nextString()
                    "url_resolved" -> resolved = r.nextString()
                    "favicon" -> logo = r.nextString()
                    "tags" -> tags = r.nextString()
                    "countrycode" -> cc = r.nextString()
                    "codec" -> codec = r.nextString()
                    "bitrate" -> bitrate = r.nextInt()
                    "clickcount" -> clicks = r.nextInt()
                    else -> r.skipValue()
                }
            }
            r.endObject()
            val link = resolved.ifBlank { url }
            if (uuid.isNotBlank() && link.startsWith("http") && name.isNotBlank()) {
                out += RadioStation(uuid, name.trim(), link, logo.takeIf { it.startsWith("http") }, tags, cc, codec, bitrate, clicks)
            }
        }
        r.endArray()
        return out
    }
}
