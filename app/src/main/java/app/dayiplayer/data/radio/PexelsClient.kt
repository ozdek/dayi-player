package app.dayiplayer.data.radio

import app.dayiplayer.ui.radio.scenery.SceneryItem
import com.squareup.moshi.JsonReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import java.io.File
import java.net.URLEncoder

/** The parts of Pexels' answers the Scenery tab uses. Parsing is separate from the network so it can be tested. */
internal object Pexels {
    /** What Pexels asks for next to every picture and video: a link back to them and the photographer's name. */
    const val ATTRIBUTION = "Photos provided by Pexels"

    /** (search words, video?) in the order scenes rotate: a fireplace video first, then pictures and calm nature loops. */
    val queries = listOf("fireplace" to true, "forest landscape" to false, "calm nature" to true, "mountains lake" to false)

    fun credit(kind: String, name: String) = "$ATTRIBUTION · $kind: $name"

    fun parsePhotos(json: String): List<SceneryItem> = parse(json, "photos") { r, out ->
        var who = ""; var url = ""; var large = ""
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "photographer" -> who = r.nextStringOrEmpty()
                "src" -> {
                    r.beginObject()
                    while (r.hasNext()) { val k = r.nextName(); val v = r.nextStringOrEmpty(); if (k == "large2x") url = v; if (k == "large") large = v }
                    r.endObject()
                }
                else -> r.skipValue()
            }
        }
        r.endObject()
        if (url.isEmpty()) url = large
        if (url.startsWith("https://")) out += SceneryItem(url, credit("Photo", who), video = false)
    }

    /** Videos: the mp4 closest to 1280 px wide (sharp enough for a TV, light enough to stream), never above 1920. */
    fun parseVideos(json: String): List<SceneryItem> = parse(json, "videos") { r, out ->
        var who = ""
        var best: String? = null; var bestW = 0
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "user" -> { r.beginObject(); while (r.hasNext()) { if (r.nextName() == "name") who = r.nextStringOrEmpty() else r.skipValue() }; r.endObject() }
                "video_files" -> {
                    r.beginArray()
                    while (r.hasNext()) {
                        var link = ""; var type = ""; var w = 0
                        r.beginObject()
                        while (r.hasNext()) when (r.nextName()) {
                            "link" -> link = r.nextStringOrEmpty()
                            "file_type" -> type = r.nextStringOrEmpty()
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
        best?.let { out += SceneryItem(it, credit("Video", who), video = true) }
    }

    /** The scenes of several searches taken in turn, so fire, pictures and nature loops alternate. */
    fun interleave(lists: List<List<SceneryItem>>): List<SceneryItem> {
        val out = ArrayList<SceneryItem>()
        var i = 0
        while (lists.any { i < it.size }) { lists.forEach { l -> if (i < l.size) out += l[i] }; i++ }
        return out.distinctBy { it.url }
    }

    private fun JsonReader.nextStringOrEmpty(): String =
        if (peek() == JsonReader.Token.STRING) nextString() else { skipValue(); "" }

    private fun parse(json: String, field: String, item: (JsonReader, MutableList<SceneryItem>) -> Unit): List<SceneryItem> {
        val out = ArrayList<SceneryItem>()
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

/**
 * Pexels (free API, the viewer's own key). Four searches in all, answers kept for 12 hours on disk, so a few requests a
 * day against the limit of 200 an hour. When a search fails (offline, bad key, rate limit) its last saved answer is used
 * even if old; with none, that search gives nothing and the bundled pictures remain. The key is only sent to api.pexels.com
 * as the Authorization header and is never logged.
 */
internal class PexelsClient(private val http: OkHttpClient, private val dir: File, private val base: String = "https://api.pexels.com") {
    suspend fun scenes(key: String): List<SceneryItem> = withContext(Dispatchers.IO) {
        Pexels.interleave(Pexels.queries.map { (q, video) ->
            val body = answer(key, q, video) ?: return@map emptyList()
            runCatching { if (video) Pexels.parseVideos(body) else Pexels.parsePhotos(body) }.getOrDefault(emptyList())
        })
    }

    private fun answer(key: String, query: String, video: Boolean): String? {
        val file = File(dir, "pexels_${if (video) "v" else "p"}_${query.hashCode()}.json")
        if (file.isFile && System.currentTimeMillis() - file.lastModified() < TTL_MS) return runCatching { file.readText() }.getOrNull()
        if (System.currentTimeMillis() - (failedAt[file.name] ?: 0L) < RETRY_MS) return if (file.isFile) runCatching { file.readText() }.getOrNull() else null
        val path = if (video) "/videos/search" else "/v1/search"
        val url = "$base$path?query=${URLEncoder.encode(query, "UTF-8")}&per_page=${if (video) 8 else 12}&orientation=landscape"
        val fresh = runCatching {
            http.newCall(Request.Builder().url(url).header("Authorization", key).header("Accept", "application/json").build()).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull()
        if (fresh != null) { runCatching { dir.mkdirs(); file.writeText(fresh) }; return fresh }
        failedAt[file.name] = System.currentTimeMillis()
        return if (file.isFile) runCatching { file.readText() }.getOrNull() else null
    }

    companion object {
        const val TTL_MS = 12L * 3600 * 1000
        /** After a failed request the same search isn't tried again for this long (a bad key or the rate limit would only repeat). */
        const val RETRY_MS = 10L * 60 * 1000
        private val failedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    }
}
