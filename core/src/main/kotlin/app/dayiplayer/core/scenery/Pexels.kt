package app.dayiplayer.core.scenery

import com.squareup.moshi.JsonReader
import okio.Buffer
import java.util.Locale

/** One picture or video from a Pexels answer, with the photographer to credit. */
data class PexelsScene(val url: String, val photographer: String, val video: Boolean)

/** What the Scenery tab searches Pexels for, and how Pexels' answers are read. */
object Pexels {
    /** Turkish words the viewer may type, and the English search Pexels understands best (Pexels searches English). */
    private val turkish = mapOf(
        "şömine" to "fireplace", "somine" to "fireplace", "ateş" to "fireplace fire", "odun" to "fireplace logs",
        "rakı" to "raki dinner table", "raki" to "raki dinner table", "meze" to "meze table",
        "keyif" to "cozy relax", "sofra" to "dining table meal", "çay" to "tea cozy", "kahve" to "coffee cozy",
        "manzara" to "landscape", "doğa" to "nature calm", "doga" to "nature calm", "orman" to "forest",
        "göl" to "lake", "gol" to "lake", "dağ" to "mountains", "dag" to "mountains", "deniz" to "sea calm",
        "yağmur" to "rain window", "yagmur" to "rain window", "kar" to "snow landscape", "gün batımı" to "sunset",
    )

    /** Out of the box; the viewer can add and remove words in Settings. */
    val defaultKeywords = listOf("şömine", "rakı", "keyif", "sofra", "orman", "göl", "dağ", "deniz")

    /** The English search for [word]: a known Turkish word is translated, anything else is searched as typed. */
    fun query(word: String): String {
        val w = word.trim().lowercase(Locale.forLanguageTag("tr"))
        return turkish[w] ?: word.trim()
    }

    /** [word] added once to [list] (compared without case); blank or very long words are refused (null). */
    fun addKeyword(list: List<String>, word: String): List<String>? {
        val w = word.trim()
        if (w.isEmpty() || w.length > 40) return null
        return if (list.any { it.equals(w, ignoreCase = true) }) list else list + w
    }

    fun parsePhotos(json: String): List<PexelsScene> = parse(json, "photos") { r, out ->
        var who = ""; var url = ""; var large = ""
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "photographer" -> who = r.str()
                "src" -> {
                    r.beginObject()
                    while (r.hasNext()) { val k = r.nextName(); val v = r.str(); if (k == "large2x") url = v; if (k == "large") large = v }
                    r.endObject()
                }
                else -> r.skipValue()
            }
        }
        r.endObject()
        if (url.isEmpty()) url = large
        if (url.startsWith("https://")) out += PexelsScene(url, who, false)
    }

    /** Videos: the mp4 closest to 1280 px wide (sharp enough for a TV, light enough to stream), never above 1920. */
    fun parseVideos(json: String): List<PexelsScene> = parse(json, "videos") { r, out ->
        var who = ""
        var best: String? = null; var bestW = 0
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "user" -> { r.beginObject(); while (r.hasNext()) { if (r.nextName() == "name") who = r.str() else r.skipValue() }; r.endObject() }
                "video_files" -> {
                    r.beginArray()
                    while (r.hasNext()) {
                        var link = ""; var type = ""; var w = 0
                        r.beginObject()
                        while (r.hasNext()) when (r.nextName()) {
                            "link" -> link = r.str()
                            "file_type" -> type = r.str()
                            "width" -> w = if (r.peek() == JsonReader.Token.NUMBER) r.nextInt() else { r.skipValue(); 0 }
                            else -> r.skipValue()
                        }
                        r.endObject()
                        if (type == "video/mp4" && link.startsWith("https://") && w in 640..1920 &&
                            (best == null || kotlin.math.abs(w - 1280) < kotlin.math.abs(bestW - 1280))) { best = link; bestW = w }
                    }
                    r.endArray()
                }
                else -> r.skipValue()
            }
        }
        r.endObject()
        best?.let { out += PexelsScene(it, who, true) }
    }

    private fun JsonReader.str(): String = if (peek() == JsonReader.Token.STRING) nextString() else { skipValue(); "" }

    private fun parse(json: String, field: String, item: (JsonReader, MutableList<PexelsScene>) -> Unit): List<PexelsScene> {
        val out = ArrayList<PexelsScene>()
        val r = JsonReader.of(Buffer().writeUtf8(json))
        if (r.peek() != JsonReader.Token.BEGIN_OBJECT) return out
        r.beginObject()
        while (r.hasNext()) {
            if (r.nextName() == field && r.peek() == JsonReader.Token.BEGIN_ARRAY) {
                r.beginArray(); while (r.hasNext()) item(r, out); r.endArray()
            } else r.skipValue()
        }
        return out
    }
}
