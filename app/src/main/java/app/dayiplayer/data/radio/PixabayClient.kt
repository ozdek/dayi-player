package app.dayiplayer.data.radio

import app.dayiplayer.core.scenery.Pixabay
import app.dayiplayer.core.scenery.SceneryWords
import app.dayiplayer.ui.radio.scenery.SceneryItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URLEncoder

/** What Pixabay asks to be shown next to its results: where they come from, and who made them. */
internal const val PIXABAY_ATTRIBUTION = "Pixabay"

/**
 * Pixabay (free API, the viewer's own key; https://pixabay.com/api/docs/). Each keyword is searched in Turkish (Pixabay reads
 * `lang=tr`) and, when it has an English form, in English too, for pictures and for videos; the results are merged. Answers are
 * kept 24 hours on disk as Pixabay requires (the limit is 100 requests a minute), and a failed search falls back to its last
 * saved answer. Only the search words and the key go to pixabay.com; the key is never logged.
 */
internal class PixabayClient(
    private val http: OkHttpClient,
    private val dir: File,
    private val translator: Translator = Translator(http, dir),
    private val base: String = "https://pixabay.com",
) {
    suspend fun scenes(key: String, keywords: List<String>, media: String = "both"): List<SceneryItem> = coroutineScope {
        val jobs = keywords.take(MAX_KEYWORDS).flatMap { word ->
            // A lookup online only for words the built-in dictionary lacks; it is cached for good.
            val searches = SceneryWords.searches(word, translator.english(word))
            searches.flatMap { s ->
                listOf(true, false).filter { media == "both" || (media == "videos") == it }.map { video ->
                    async(Dispatchers.IO) {
                        val body = answer(key, s.query, s.lang, video) ?: return@async emptyList<SceneryItem>()
                        runCatching { (if (video) Pixabay.parseVideos(body) else Pixabay.parsePhotos(body)).map { it.asItem() } }.getOrDefault(emptyList())
                    }
                }
            }
        }
        interleave(jobs.awaitAll())
    }

    private fun answer(key: String, query: String, lang: String, video: Boolean): String? {
        val file = File(dir, "pixabay_${if (video) "v" else "p"}_${lang}_${query.hashCode()}.json")
        fun stale() = if (file.isFile) runCatching { file.readText() }.getOrNull() else null
        if (file.isFile && System.currentTimeMillis() - file.lastModified() < TTL_MS) return stale()
        if (System.currentTimeMillis() - (failedAt[file.name] ?: 0L) < RETRY_MS) return stale()
        if (System.currentTimeMillis() < limitedUntil) return stale()
        val path = if (video) "/api/videos/" else "/api/"
        val url = "$base$path?key=${URLEncoder.encode(key, "UTF-8")}&q=${URLEncoder.encode(query.take(MAX_QUERY), "UTF-8")}&lang=$lang" +
            "&per_page=${if (video) 5 else 8}&safesearch=true" + if (video) "" else "&image_type=photo&orientation=horizontal"
        val fresh = runCatching {
            http.newCall(Request.Builder().url(url).header("Accept", "application/json").build()).execute().use { resp ->
                if (resp.code == 429) {
                    // Over the limit (100 a minute per key): stop asking until the window resets (X-RateLimit-Reset, seconds).
                    val wait = resp.header("X-RateLimit-Reset")?.toLongOrNull()?.coerceIn(1, 120) ?: 60L
                    limitedUntil = System.currentTimeMillis() + wait * 1000
                    null
                } else if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull()
        if (fresh != null) { runCatching { dir.mkdirs(); file.writeText(fresh) }; return fresh }
        failedAt[file.name] = System.currentTimeMillis()
        return stale()
    }

    companion object {
        /** Pixabay requires answers to be cached for 24 hours. */
        const val TTL_MS = 24L * 3600 * 1000
        const val RETRY_MS = 10L * 60 * 1000
        const val MAX_KEYWORDS = 12
        /** Pixabay accepts at most 100 characters in `q`. */
        const val MAX_QUERY = 100
        @Volatile private var limitedUntil = 0L
        private val failedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    }
}

internal fun app.dayiplayer.core.scenery.PixabayScene.asItem() =
    SceneryItem(url, "$PIXABAY_ATTRIBUTION · ${if (video) "Video" else "Photo"}: $user", video = video)

/**
 * Turkish → English for words the built-in dictionary lacks, from MyMemory's free keyless service (only the search word is
 * sent, no key or account). Each answer is kept on disk for good, so a word is looked up once; a failure is not retried for
 * ten minutes and gives null (the word is then searched as typed).
 */
internal class Translator(private val http: OkHttpClient, private val dir: File, private val base: String = "https://api.mymemory.translated.net") {
    private val file get() = File(dir, "translations.tsv")

    fun english(word: String): String? {
        val w = word.trim().lowercase(java.util.Locale.forLanguageTag("tr"))
        if (!SceneryWords.needsTranslation(w) || w.length > 60) return null
        synchronized(lock) {
            known(w)?.let { return it.ifEmpty { null } }
            if (System.currentTimeMillis() - (failedAt[w] ?: 0L) < RETRY_MS) return null
        }
        val text = runCatching {
            val url = "$base/get?q=${URLEncoder.encode(w, "UTF-8")}&langpair=tr%7Cen"
            http.newCall(Request.Builder().url(url).header("Accept", "application/json").build()).execute().use { resp ->
                if (resp.code == 429) {
                    // Over the limit (100 a minute per key): stop asking until the window resets (X-RateLimit-Reset, seconds).
                    val wait = resp.header("X-RateLimit-Reset")?.toLongOrNull()?.coerceIn(1, 120) ?: 60L
                    limitedUntil = System.currentTimeMillis() + wait * 1000
                    null
                } else if (!resp.isSuccessful) null else resp.body?.string()?.let { SceneryWords.parseTranslation(it) }
            }
        }.getOrNull()
        synchronized(lock) {
            if (text == null) { failedAt[w] = System.currentTimeMillis(); return null }
            val en = if (text.equals(w, ignoreCase = true)) "" else text.lowercase()
            runCatching { dir.mkdirs(); file.appendText("$w\t$en\n") }
            return en.ifEmpty { null }
        }
    }

    private fun known(w: String): String? = runCatching {
        if (!file.isFile) null else file.readLines().asReversed().firstNotNullOfOrNull { l -> l.split('\t').takeIf { it.size == 2 && it[0] == w }?.get(1) }
    }.getOrNull()

    companion object {
        const val RETRY_MS = 10L * 60 * 1000
        private val lock = Any()
        private val failedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    }
}
