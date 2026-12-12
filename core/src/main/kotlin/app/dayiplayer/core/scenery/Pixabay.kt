package app.dayiplayer.core.scenery

import com.squareup.moshi.JsonReader
import okio.Buffer

/** One picture or video from a Pixabay answer, with the contributor to credit. */
data class PixabayScene(val url: String, val user: String, val video: Boolean)

/** How Pixabay's answers are read (https://pixabay.com/api/docs/). */
object Pixabay {
    /** Pictures: the 1280 px size (`largeImageURL`), else the 640 px one. Only https links are kept. */
    fun parsePhotos(json: String): List<PixabayScene> = parse(json) { r, out ->
        var who = ""; var large = ""; var web = ""
        r.beginObject()
        while (r.hasNext()) when (r.nextName()) {
            "user" -> who = r.str()
            "largeImageURL" -> large = r.str()
            "webformatURL" -> web = r.str()
            else -> r.skipValue()
        }
        r.endObject()
        val url = large.ifEmpty { web }
        if (url.startsWith("https://")) out += PixabayScene(url, who, false)
    }

    /** Videos: the size closest to 1280 px wide (sharp on a TV, light to stream), never above 1920; `large` is often empty. */
    fun parseVideos(json: String): List<PixabayScene> = parse(json) { r, out ->
        var who = ""
        var best: String? = null; var bestW = 0
        r.beginObject()
        while (r.hasNext()) when (r.nextName()) {
            "user" -> who = r.str()
            "videos" -> {
                r.beginObject()
                while (r.hasNext()) {
                    r.nextName()
                    var url = ""; var w = 0
                    r.beginObject()
                    while (r.hasNext()) when (r.nextName()) {
                        "url" -> url = r.str()
                        "width" -> w = if (r.peek() == JsonReader.Token.NUMBER) r.nextInt() else { r.skipValue(); 0 }
                        else -> r.skipValue()
                    }
                    r.endObject()
                    if (url.startsWith("https://") && w in 640..1920 && (best == null || kotlin.math.abs(w - 1280) < kotlin.math.abs(bestW - 1280))) { best = url; bestW = w }
                }
                r.endObject()
            }
            else -> r.skipValue()
        }
        r.endObject()
        best?.let { out += PixabayScene(it, who, true) }
    }

    private fun JsonReader.str(): String = if (peek() == JsonReader.Token.STRING) nextString() else { skipValue(); "" }

    private fun parse(json: String, item: (JsonReader, MutableList<PixabayScene>) -> Unit): List<PixabayScene> {
        val out = ArrayList<PixabayScene>()
        val r = JsonReader.of(Buffer().writeUtf8(json))
        if (r.peek() != JsonReader.Token.BEGIN_OBJECT) return out
        r.beginObject()
        while (r.hasNext()) {
            if (r.nextName() == "hits" && r.peek() == JsonReader.Token.BEGIN_ARRAY) {
                r.beginArray(); while (r.hasNext()) item(r, out); r.endArray()
            } else r.skipValue()
        }
        return out
    }
}
