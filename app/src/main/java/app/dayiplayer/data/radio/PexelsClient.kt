package app.dayiplayer.data.radio

import app.dayiplayer.core.scenery.Pexels
import app.dayiplayer.core.scenery.PexelsScene
import app.dayiplayer.ui.radio.scenery.SceneryItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URLEncoder

/** What Pexels asks for next to every picture and video: a link back to them and the photographer's name. */
internal const val PEXELS_ATTRIBUTION = "Photos provided by Pexels"

internal fun PexelsScene.asItem() = SceneryItem(url, "$PEXELS_ATTRIBUTION · ${if (video) "Video" else "Photo"}: $photographer", video = video)

/** The scenes of several searches taken in turn, so the viewer's words alternate. */
internal fun interleave(lists: List<List<SceneryItem>>): List<SceneryItem> {
    val out = ArrayList<SceneryItem>()
    var i = 0
    while (lists.any { i < it.size }) { lists.forEach { l -> if (i < l.size) out += l[i] }; i++ }
    return out.distinctBy { it.url }
}

/**
 * Pexels (free API, the viewer's own key). Each keyword makes two searches (videos, pictures), answers kept for 12 hours
 * on disk, so a handful of requests a day against the limit of 200 an hour. When a search fails (offline, bad key, rate
 * limit) its last saved answer is used even if old; with none, that search gives nothing and the bundled pictures remain.
 * The key is only sent to api.pexels.com as the Authorization header and is never logged.
 */
internal class PexelsClient(
    private val http: OkHttpClient,
    private val dir: File,
    private val translator: Translator = Translator(http, dir),
    private val base: String = "https://api.pexels.com",
) {
    suspend fun scenes(key: String, keywords: List<String>, media: String = "both"): List<SceneryItem> = coroutineScope {
        val jobs = keywords.take(MAX_KEYWORDS).flatMap { word ->
            // Pexels reads English: the dictionary, else a cached online translation, else the word as typed.
            val q = Pexels.query(word).let { if (it == word.trim()) translator.english(word) ?: it else it }
            listOf(true, false).filter { media == "both" || (media == "videos") == it }.map { video ->
                async(Dispatchers.IO) {
                    val body = answer(key, q, video) ?: return@async emptyList<SceneryItem>()
                    runCatching { (if (video) Pexels.parseVideos(body) else Pexels.parsePhotos(body)).map { it.asItem() } }.getOrDefault(emptyList())
                }
            }
        }
        interleave(jobs.awaitAll())
    }

    private fun answer(key: String, query: String, video: Boolean): String? {
        val file = File(dir, "pexels_${if (video) "v" else "p"}_${query.hashCode()}.json")
        fun stale() = if (file.isFile) runCatching { file.readText() }.getOrNull() else null
        if (file.isFile && System.currentTimeMillis() - file.lastModified() < TTL_MS) return stale()
        if (System.currentTimeMillis() - (failedAt[file.name] ?: 0L) < RETRY_MS) return stale()
        val path = if (video) "/videos/search" else "/v1/search"
        val url = "$base$path?query=${URLEncoder.encode(query, "UTF-8")}&per_page=${if (video) 5 else 8}&orientation=landscape"
        val fresh = runCatching {
            http.newCall(Request.Builder().url(url).header("Authorization", key).header("Accept", "application/json").build()).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull()
        if (fresh != null) { runCatching { dir.mkdirs(); file.writeText(fresh) }; return fresh }
        failedAt[file.name] = System.currentTimeMillis()
        return stale()
    }

    companion object {
        const val TTL_MS = 12L * 3600 * 1000
        /** After a failed request the same search isn't tried again for this long (a bad key or the rate limit would only repeat). */
        const val RETRY_MS = 10L * 60 * 1000
        const val MAX_KEYWORDS = 12
        private val failedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    }
}
