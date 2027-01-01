package app.dayiplayer.data

import app.dayiplayer.core.meta.EpisodeSegments
import app.dayiplayer.core.meta.IntroDbJson
import app.dayiplayer.core.meta.Kind
import app.dayiplayer.core.meta.MdbListJson
import app.dayiplayer.core.meta.OmdbJson
import app.dayiplayer.core.meta.OpenSubtitlesJson
import app.dayiplayer.core.meta.Ratings
import app.dayiplayer.core.meta.SubHit
import app.dayiplayer.core.meta.TitleCleaner
import app.dayiplayer.core.meta.TmdbDetails
import app.dayiplayer.core.meta.TmdbHit
import app.dayiplayer.core.meta.TmdbJson
import app.dayiplayer.core.meta.TmdbPerson
import app.dayiplayer.core.meta.TmdbTitle
import app.dayiplayer.data.db.MetaCacheEntity
import app.dayiplayer.data.db.DayiPlayerDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import okio.Buffer
import java.io.File
import java.net.URLEncoder
import java.util.Locale

/** Where the online services live (tests point them at a local server). */
object MetaEndpoints {
    @Volatile var tmdb = "https://api.themoviedb.org/3"
    @Volatile var tmdbImages = "https://image.tmdb.org/t/p"
    @Volatile var omdb = "https://www.omdbapi.com"
    @Volatile var mdblist = "https://api.mdblist.com"
    @Volatile var openSubtitles = "https://api.opensubtitles.com/api/v1"
    /** Dayı Player's own OpenSubtitles key, empty in a build made without it; the viewer's own key goes first. */
    @Volatile var openSubtitlesAppKey: String = app.dayiplayer.BuildConfig.OPENSUBTITLES_KEY
    @Volatile var introDb = "https://api.introdb.app"
}

/** What to look up subtitles for: a film ([season] null) or an episode. [languages]: ISO 639-1, best first. */
data class SubQuery(val title: String, val year: Int?, val season: Int?, val episode: Int?, val languages: List<String>)

/** OpenSubtitles refused the search or the download; the message is for the viewer. */
class SubtitleRefused(message: String) : Exception(message)

/**
 * Movies & Series extras from online services, each with the viewer's own free key (Settings → API keys):
 * TMDB (descriptions, pictures, cast, Top 10, recommendations), OMDb and MDBList (ratings) and
 * OpenSubtitles (with the viewer's sign-in there too, if they enter one, so downloads count on their account).
 * Nothing is sent to a service whose key isn't saved; answers are kept for a while.
 */
class MetaRepository(
    private val db: DayiPlayerDatabase,
    private val http: OkHttpClient,
    private val settings: SettingsStore,
    private val userAgent: String,
) {
    enum class Service { TMDB, OMDB, MDBLIST, OPENSUBTITLES }

    sealed interface KeyCheck {
        data object Works : KeyCheck
        data object Rejected : KeyCheck
        data object Missing : KeyCheck
        data class Failed(val message: String) : KeyCheck
    }

    /** The services that have a key. */
    val services: Flow<Set<Service>> = settings.settings.map { s ->
        buildSet {
            if (!s.tmdbKey.isNullOrBlank()) add(Service.TMDB)
            if (!s.online.omdbKey.isNullOrBlank()) add(Service.OMDB)
            if (!s.online.mdblistKey.isNullOrBlank()) add(Service.MDBLIST)
            if (!s.openSubtitles.key.isNullOrBlank() || MetaEndpoints.openSubtitlesAppKey.isNotEmpty()) add(Service.OPENSUBTITLES)
        }
    }

    private suspend fun key(service: Service): String? = settings.settings.first().let {
        when (service) {
            Service.TMDB -> it.tmdbKey
            Service.OMDB -> it.online.omdbKey
            Service.MDBLIST -> it.online.mdblistKey
            Service.OPENSUBTITLES -> it.openSubtitles.key?.ifBlank { null } ?: MetaEndpoints.openSubtitlesAppKey
        }
    }?.trim()?.ifEmpty { null }

    private suspend fun appLanguage(): String = settings.settings.first().language ?: Locale.getDefault().toLanguageTag()

    /** The language film and series information is shown in (Settings → Films), by default the app's. */
    private suspend fun language(): String = settings.settings.first().online.infoLanguage ?: appLanguage()

    /** Tries the saved key with a request that costs nothing. */
    suspend fun check(service: Service): KeyCheck = withContext(Dispatchers.IO) {
        val k = key(service) ?: return@withContext KeyCheck.Missing
        val request = when (service) {
            Service.TMDB -> Request.Builder().url("${MetaEndpoints.tmdb}/configuration?api_key=${enc(k)}")
            Service.OMDB -> Request.Builder().url("${MetaEndpoints.omdb}/?apikey=${enc(k)}&i=tt0000001")
            // The account's own page: costs none of the day's lookups.
            Service.MDBLIST -> Request.Builder().url("${MetaEndpoints.mdblist}/user?apikey=${enc(k)}")
            // A file that doesn't exist: a known key gets "invalid file", an unknown one 401/403.
            Service.OPENSUBTITLES -> os(k, "/download").post("""{"file_id":1}""".toRequestBody(JSON))
        }.header("User-Agent", userAgent).build()
        runCatching {
            http.newCall(request).execute().use { r ->
                val body = r.body?.string().orEmpty()
                when {
                    r.code == 401 || r.code == 403 -> KeyCheck.Rejected
                    service == Service.OMDB && body.contains("Invalid API key", ignoreCase = true) -> KeyCheck.Rejected
                    // Today's lookups used up: the key itself is known.
                    service == Service.MDBLIST && r.code == 429 -> KeyCheck.Works
                    r.isSuccessful || service == Service.OPENSUBTITLES && r.code in 400..499 -> KeyCheck.Works
                    else -> KeyCheck.Failed("HTTP ${r.code}")
                }
            }
        }.getOrElse { KeyCheck.Failed(it.message ?: it.javaClass.simpleName) }
    }

    /**
     * The title on TMDB, or null: no key, not found, no network. [providerId] (the provider's TMDB number) is used when
     * its page fits the name or year; otherwise the title is searched by name (same name; year within one when known), then
     * by its [originalName]. [matched]: the number the viewer picked by hand ([LibraryRepository.match]), which wins over all.
     */
    suspend fun titleInfo(
        kind: Kind, name: String, year: Int?, providerId: Long? = null, originalName: String? = null, matched: Long? = null,
    ): TmdbDetails? = withContext(Dispatchers.IO) {
        val k = key(Service.TMDB) ?: return@withContext null
        val lang = language()
        if (matched != null) return@withContext page(k, kind, matched, lang)
        val clean = TitleCleaner.clean(name)
        val y = year ?: TitleCleaner.year(name)
        // Playlists name titles in the viewer's own language, so names are matched in the app's language (then in the
        // information's, when that is another); only the page shown is in the information's.
        val matching = listOf(appLanguage(), lang).distinct()
        providerId?.let { id ->
            for (l in matching) {
                val found = page(k, kind, id, l) ?: continue
                if (TmdbJson.fits(found, clean, y)) return@withContext if (l == lang) found else page(k, kind, id, lang) ?: found
            }
        }
        val names = listOfNotNull(clean, originalName?.let(TitleCleaner::clean)).filter { it.isNotBlank() }.distinct()
        val hit = matching.firstNotNullOfOrNull { l -> names.firstNotNullOfOrNull { n -> hits(k, kind, n, l)?.let { TmdbJson.best(it, n, y) } } }
            ?: return@withContext null
        page(k, kind, hit.id, lang)
    }

    /** What TMDB finds for [query] (the viewer picks one by hand); null without a key or an answer. */
    suspend fun search(kind: Kind, query: String): List<TmdbHit>? = withContext(Dispatchers.IO) {
        val k = key(Service.TMDB) ?: return@withContext null
        hits(k, kind, query.trim(), language())
    }

    private suspend fun hits(k: String, kind: Kind, query: String, lang: String): List<TmdbHit>? {
        val path = if (kind == Kind.MOVIE) "movie" else "tv"
        val body = cached("tmdb_search", "$path|$query|$lang", DAYS_14) {
            get("${MetaEndpoints.tmdb}/search/$path?api_key=${enc(k)}&language=${enc(lang)}&query=${enc(query)}")
        } ?: return null
        return runCatching { TmdbJson.search(buffer(body), kind) }.getOrNull()
    }

    private suspend fun page(k: String, kind: Kind, id: Long, lang: String): TmdbDetails? {
        val path = if (kind == Kind.MOVIE) "movie" else "tv"
        // With the age ratings (films' release_dates, series' content_ratings); a new cache name, so pages kept from before
        // come again with them.
        val ratings = if (kind == Kind.MOVIE) "release_dates" else "content_ratings"
        val body = cached("tmdb_title2", "$path|$id|$lang", DAYS_14) {
            get("${MetaEndpoints.tmdb}/$path/$id?api_key=${enc(k)}&language=${enc(lang)}&append_to_response=credits,recommendations,external_ids,$ratings")
        } ?: return null
        return runCatching { TmdbJson.details(buffer(body), kind, Locale.getDefault().country.ifEmpty { "US" }) }.getOrNull()
    }

    /**
     * IntroDB's intro, recap and credits times for an episode (Settings → Viewing → "Skip intro times from IntroDB", off
     * by default). IntroDB knows series by IMDb id, which TMDB gives: without a TMDB key, or not found, null.
     * [matched]: see [titleInfo].
     */
    suspend fun episodeSegments(seriesName: String, year: Int?, season: Int, episode: Int, matched: Long? = null): EpisodeSegments? = withContext(Dispatchers.IO) {
        if (!settings.settings.first().playback.introDb) return@withContext null
        val imdb = titleInfo(Kind.TV, seriesName, year, matched = matched)?.imdbId?.takeIf { IMDB_ID.matches(it) } ?: return@withContext null
        val body = cached("introdb", "$imdb|$season|$episode", DAYS_3) {
            get("${MetaEndpoints.introDb}/segments?imdb_id=$imdb&season=$season&episode=$episode")
        } ?: return@withContext null
        runCatching { IntroDbJson.segments(buffer(body)) }.getOrNull()
    }

    /**
     * The title's scores for an IMDb id, from OMDb and MDBList (each with the viewer's key); OMDb's go first where both
     * know one. Null without either key or an answer.
     */
    suspend fun ratings(kind: Kind, imdbId: String): Ratings? = withContext(Dispatchers.IO) {
        val omdb = key(Service.OMDB)?.let { k ->
            cached("omdb", imdbId, DAYS_7) { get("${MetaEndpoints.omdb}/?apikey=${enc(k)}&i=${enc(imdbId)}") }
                ?.let { runCatching { OmdbJson.ratings(buffer(it)) }.getOrNull() }
        }
        val mdbList = key(Service.MDBLIST)?.let { k ->
            val type = if (kind == Kind.MOVIE) "movie" else "show"
            cached("mdblist", "$type|$imdbId", DAYS_7) { get("${MetaEndpoints.mdblist}/imdb/$type/${enc(imdbId)}?apikey=${enc(k)}") }
                ?.let { runCatching { MdbListJson.ratings(buffer(it)) }.getOrNull() }
        }
        (omdb?.plus(mdbList) ?: mdbList)?.takeUnless { it.isEmpty }
    }

    suspend fun person(personId: Long): TmdbPerson? = withContext(Dispatchers.IO) {
        val k = key(Service.TMDB) ?: return@withContext null
        val lang = language()
        val body = cached("tmdb_person", "$personId|$lang", DAYS_14) {
            get("${MetaEndpoints.tmdb}/person/$personId?api_key=${enc(k)}&language=${enc(lang)}&append_to_response=combined_credits")
        } ?: return@withContext null
        runCatching { TmdbJson.person(buffer(body)) }.getOrNull()
    }

    /**
     * D#176: the person TMDB finds for [query] (an actor or a director), with what they played in and directed; null
     * without a key, or when nobody is found.
     */
    suspend fun searchPerson(query: String): TmdbPerson? = withContext(Dispatchers.IO) {
        val k = key(Service.TMDB) ?: return@withContext null
        val lang = language()
        val q = query.trim().lowercase()
        val body = cached("tmdb_people", "$q|$lang", DAYS_14) {
            get("${MetaEndpoints.tmdb}/search/person?api_key=${enc(k)}&language=${enc(lang)}&query=${enc(q)}")
        } ?: return@withContext null
        val id = runCatching { TmdbJson.people(buffer(body)) }.getOrNull()?.firstOrNull()?.first ?: return@withContext null
        person(id)
    }

    /** Today's most watched films and series worldwide (TMDB). */
    suspend fun trending(): List<TmdbTitle> = withContext(Dispatchers.IO) {
        val k = key(Service.TMDB) ?: return@withContext emptyList()
        val body = cached("tmdb_trending", "day", HOURS_6) { get("${MetaEndpoints.tmdb}/trending/all/day?api_key=${enc(k)}") } ?: return@withContext emptyList()
        runCatching { TmdbJson.trending(buffer(body)) }.getOrDefault(emptyList())
    }

    /**
     * The films and series of a home page section that comes from TMDB ([HomeSections.TMDB] or a viewer's list),
     * best first. A title comes once for each name it goes by (English, original, the app's language), so that
     * [LibraryRepository.findInLibrary] finds it however the playlist names it.
     */
    suspend fun homeTitles(section: String): List<TmdbTitle> = withContext(Dispatchers.IO) {
        val k = key(Service.TMDB) ?: return@withContext emptyList()
        val lang = language()
        val list = section.removePrefix("list:").takeIf { it != section }?.toLongOrNull()
        val (path, kind) = when (section) {
            HomeSections.TRENDING -> "trending/all/day" to null
            HomeSections.NOW_PLAYING -> "movie/now_playing" to Kind.MOVIE
            HomeSections.POPULAR_FILMS -> "movie/popular" to Kind.MOVIE
            HomeSections.POPULAR_SERIES -> "tv/popular" to Kind.TV
            HomeSections.TOP_FILMS -> "movie/top_rated" to Kind.MOVIE
            HomeSections.TOP_SERIES -> "tv/top_rated" to Kind.TV
            HomeSections.ON_AIR -> "tv/on_the_air" to Kind.TV
            else -> "list/${list ?: return@withContext emptyList()}" to null
        }
        val region = if (section == HomeSections.NOW_PLAYING) Locale.getDefault().country.takeIf { it.length == 2 }?.let { "&region=$it" }.orEmpty() else ""
        suspend fun titles(language: String): List<TmdbTitle> {
            val all = ArrayList<TmdbTitle>()
            for (page in 1..HOME_PAGES) {
                // An old list is better than an empty row while TMDB can't be reached.
                val body = cached("tmdb_home", "$path|$language|$region|$page", HOURS_6, oldWillDo = true) {
                    get("${MetaEndpoints.tmdb}/$path?api_key=${enc(k)}&language=${enc(language)}&page=$page$region")
                } ?: break
                val found = runCatching {
                    when {
                        list != null -> TmdbJson.list(buffer(body)).titles
                        kind == null -> TmdbJson.trending(buffer(body))
                        else -> TmdbJson.titles(buffer(body), kind)
                    }
                }.getOrDefault(emptyList())
                val new = found.filterNot { f -> all.any { it.id == f.id && it.kind == f.kind } }
                if (new.isEmpty()) break
                all += new
            }
            return all
        }
        val english = titles("en-US")
        // The names a playlist may use: also the app's language when the information is shown in another.
        val locals = listOf(appLanguage(), lang).distinct().filterNot { it.startsWith("en") }
            .map { l -> titles(l).associateBy { it.kind to it.id } }
        english.flatMap { t ->
            (listOfNotNull(t.title, t.originalTitle) + locals.mapNotNull { it[t.kind to t.id]?.title }).distinct().map { t.copy(title = it) }
        }
    }

    /**
     * [titles] from elsewhere (Simkl), the first ones also by TMDB's names for them (the app's language and the original),
     * so that a playlist in another language is matched too; as they are without a TMDB key.
     */
    suspend fun withTmdbNames(titles: List<TmdbTitle>): List<TmdbTitle> = withContext(Dispatchers.IO) {
        val k = key(Service.TMDB) ?: return@withContext titles
        val lang = language()
        val turn = Semaphore(4)
        val named = titles.take(NAMED_TITLES).map { t ->
            async {
                if (t.id <= 0) return@async listOf(t)
                val path = (if (t.kind == Kind.MOVIE) "movie/" else "tv/") + t.id
                val body = turn.withPermit {
                    cached("tmdb_name", "$path|$lang", DAYS_14, oldWillDo = true) { get("${MetaEndpoints.tmdb}/$path?api_key=${enc(k)}&language=${enc(lang)}") }
                }
                val o = body?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return@async listOf(t)
                val tv = t.kind == Kind.TV
                // TMDB's year is the show's first: a list may give a later season's.
                val year = o.optString(if (tv) "first_air_date" else "release_date").take(4).toIntOrNull() ?: t.year
                val names = listOf(o.optString(if (tv) "name" else "title"), o.optString(if (tv) "original_name" else "original_title"))
                listOf(t) + names.filter { it.isNotBlank() && it != t.title }.distinct().map { t.copy(title = it, year = year) }
            }
        }.awaitAll().flatten()
        named + titles.drop(NAMED_TITLES)
    }

    /** The name of the TMDB list [id]; null: no key, no such list (or a private one), or no network. */
    suspend fun listName(id: Long): String? = withContext(Dispatchers.IO) {
        val k = key(Service.TMDB) ?: return@withContext null
        val body = get("${MetaEndpoints.tmdb}/list/$id?api_key=${enc(k)}&language=${enc(language())}") ?: return@withContext null
        runCatching { TmdbJson.list(buffer(body)).name }.getOrNull()?.trim()?.ifEmpty { null }
    }

    /** A TMDB picture's address; [size]: "w185" (faces), "w342" (posters), "w780" (backdrops). */
    fun image(path: String?, size: String): String? = path?.let { "${MetaEndpoints.tmdbImages}/$size$it" }

    suspend fun searchSubtitles(q: SubQuery): List<SubHit> = withContext(Dispatchers.IO) {
        val k = key(Service.OPENSUBTITLES) ?: return@withContext emptyList()
        val url = buildString {
            append("${MetaEndpoints.openSubtitles}/subtitles?languages=").append(enc(q.languages.distinct().sorted().joinToString(",")))
            append("&query=").append(enc(TitleCleaner.clean(q.title).lowercase()))
            q.year?.let { append("&year=").append(it) }
            q.season?.let { append("&season_number=").append(it) }
            q.episode?.let { append("&episode_number=").append(it) }
        }
        val body = http.newCall(os(k, url, absolute = true).build()).execute().use {
            if (it.code == 401 || it.code == 403) throw SubtitleRefused("OpenSubtitles didn't accept the API key")
            if (it.isSuccessful) it.body?.string() else null
        } ?: return@withContext emptyList()
        val order = q.languages.distinct()
        runCatching { OpenSubtitlesJson.search(buffer(body)) }.getOrDefault(emptyList())
            .sortedWith(compareBy<SubHit>({ order.indexOf(it.language).let { i -> if (i < 0) order.size else i } }, { -it.downloads }))
    }

    /** Downloads [hit] into [dir] (at most 2 MB); [SubtitleRefused] says why OpenSubtitles refused it. */
    suspend fun downloadSubtitle(hit: SubHit, dir: File): File = withContext(Dispatchers.IO) {
        val k = key(Service.OPENSUBTITLES) ?: throw SubtitleRefused("No OpenSubtitles key")
        var session = signIn(k)
        var (code, answer) = askDownload(k, hit, session)
        // A sign-in lasts a day; an older one is made again, once.
        if (code == 401 && session != null) {
            signedIn = null
            session = signIn(k)
            askDownload(k, hit, session).let { code = it.first; answer = it.second }
        }
        when {
            code == 406 -> throw SubtitleRefused("Today's free downloads are used up")
            (code == 401 || code == 403) && session == null -> throw SubtitleRefused("Set up OpenSubtitles in Settings → Player → Audio and subtitles.")
            code !in 200..299 -> throw SubtitleRefused("HTTP $code")
        }
        val link = OpenSubtitlesJson.downloadLink(buffer(answer)) ?: throw SubtitleRefused("Today's free downloads are used up")
        val file = File(dir.apply { mkdirs() }, "${hit.fileId}.srt")
        http.newCall(Request.Builder().url(link).header("User-Agent", userAgent).build()).execute().use { r ->
            if (!r.isSuccessful) throw SubtitleRefused("HTTP ${r.code}")
            val bytes = r.body?.byteStream()?.use { it.readNBytesCompat(MAX_SUBTITLE) } ?: throw SubtitleRefused("Empty file")
            file.writeBytes(bytes)
        }
        file
    }

    private fun askDownload(key: String, hit: SubHit, session: Session?): Pair<Int, String> {
        val request = os(key, "/download", base = session?.base).post("""{"file_id":${hit.fileId}}""".toRequestBody(JSON))
        session?.let { request.header("Authorization", "Bearer ${it.token}") }
        return http.newCall(request.build()).execute().use { it.code to it.body?.string().orEmpty() }
    }

    /** The viewer's sign-in at opensubtitles.com; [base] is the server their account is to use (VIP has its own). */
    private class Session(val login: String, val token: String, val base: String, val at: Long)

    @Volatile private var signedIn: Session? = null

    /** The sign-in that was turned down: not sent again until it is changed (OpenSubtitles blocks repeated attempts). */
    @Volatile private var refused: String? = null

    /** Null when no user name and password are entered. Throws [SubtitleRefused] when they are turned down. */
    private suspend fun signIn(key: String): Session? {
        val prefs = settings.settings.first().openSubtitles
        val user = prefs.user?.trim()?.ifEmpty { null } ?: return null
        val pass = prefs.pass?.ifEmpty { null } ?: return null
        val login = "$key\n$user\n$pass"
        signedIn?.takeIf { it.login == login && System.currentTimeMillis() - it.at < SESSION_MS }?.let { return it }
        if (refused == login) throw SubtitleRefused(WRONG_SIGN_IN)
        val body = JSONObject().put("username", user).put("password", pass).toString().toRequestBody(JSON)
        return http.newCall(os(key, "/login").post(body).build()).execute().use { r ->
            if (r.code == 400 || r.code == 401) {
                refused = login
                throw SubtitleRefused(WRONG_SIGN_IN)
            }
            if (r.code == 403) throw SubtitleRefused("OpenSubtitles didn't accept the API key")
            if (!r.isSuccessful) throw SubtitleRefused("HTTP ${r.code}")
            val json = runCatching { JSONObject(r.body?.string().orEmpty()) }.getOrNull()
            val token = json?.optString("token").orEmpty().ifEmpty { throw SubtitleRefused(WRONG_SIGN_IN) }
            // Only OpenSubtitles' own servers get the token.
            val host = json?.optString("base_url").orEmpty()
            val base = if (host.matches(Regex("[a-z0-9-]+\\.opensubtitles\\.com"))) "https://$host/api/v1" else MetaEndpoints.openSubtitles
            Session(login, token, base, System.currentTimeMillis()).also { signedIn = it; refused = null }
        }
    }

    /** Signs in with the saved user name and password, to say whether they work. Null: they do; else what is wrong. */
    suspend fun checkSignIn(): String? = withContext(Dispatchers.IO) {
        val k = key(Service.OPENSUBTITLES) ?: return@withContext "Enter your API key first"
        signedIn = null
        refused = null
        runCatching { if (signIn(k) == null) "Enter your username and password first" else null }
            .getOrElse { it.message ?: it.javaClass.simpleName }
    }

    private fun os(key: String, path: String, absolute: Boolean = false, base: String? = null) = Request.Builder()
        .url(if (absolute) path else (base ?: MetaEndpoints.openSubtitles) + path)
        .header("Api-Key", key).header("User-Agent", userAgent).header("Accept", "application/json")

    /** The body of a successful GET, or null (no network, an error answer). */
    private fun get(url: String): String? = runCatching {
        http.newCall(Request.Builder().url(url).header("User-Agent", userAgent).build()).execute().use { if (it.isSuccessful) it.body?.string() else null }
    }.getOrNull()

    /**
     * A stored answer younger than [maxAgeMs], or a fresh one (stored; a failed request isn't). [oldWillDo]: when the
     * request fails, the stored one however old.
     */
    private suspend fun cached(kind: String, query: String, maxAgeMs: Long, oldWillDo: Boolean = false, fetch: suspend () -> String?): String? {
        val now = System.currentTimeMillis()
        val stored = db.vod().cached(kind, query)
        if (stored != null && now - stored.fetchedAt < maxAgeMs) return stored.json
        val body = fetch() ?: return stored?.json?.takeIf { oldWillDo }
        db.vod().cache(MetaCacheEntity(kind, query, body, now))
        return body
    }

    private fun buffer(s: String) = Buffer().writeUtf8(s)

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (out.size() < max) {
            val n = read(buf, 0, minOf(buf.size, max - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private companion object {
        val JSON = "application/json".toMediaType()
        const val HOURS_6 = 6 * 3_600_000L
        /** TMDB gives 20 a page. A playlist has only some of them, so a home row looks at more than it shows. */
        const val HOME_PAGES = 2
        /** Titles from elsewhere whose TMDB names are asked: one request each, kept two weeks. */
        const val NAMED_TITLES = 60
        /** Timings come in from viewers all the time: an episode nobody had timed may have them in a few days. */
        const val DAYS_3 = 3 * 86_400_000L
        const val DAYS_7 = 7 * 86_400_000L
        const val DAYS_14 = 14 * 86_400_000L
        const val MAX_SUBTITLE = 2 * 1024 * 1024
        const val SESSION_MS = 23 * 3_600_000L
        const val WRONG_SIGN_IN = "OpenSubtitles didn't accept the username or password"
        val IMDB_ID = Regex("""^tt[0-9]{7,9}$""")
    }
}
