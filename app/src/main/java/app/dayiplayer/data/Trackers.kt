package app.dayiplayer.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.dayiplayer.APP_PLAIN_NAME
import app.dayiplayer.core.meta.Kind
import app.dayiplayer.core.meta.TmdbHit
import app.dayiplayer.core.xtream.XtreamDetails
import app.dayiplayer.core.meta.TitleCleaner
import app.dayiplayer.data.db.DayiPlayerDatabase
import app.dayiplayer.core.meta.TmdbTitle
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/** Simkl settings, this device only: the viewer's own client ID and the account connected ([TrackerAccount.encode]). */
data class WatchSync(val simklClientId: String? = null, val simklAccount: String? = null) {
    // AppSettings printed in a log or a crash report mustn't carry the tokens.
    override fun toString() = "WatchSync(simkl=${simklAccount != null})"
}

/** Simkl keeps a list of what the viewer watched; Dayı Player talks to it only once an account is connected (Settings → API keys). */
enum class Tracker(val label: String, private val builtInId: String) {
    // Public ID of a registered app, not a secret.
    SIMKL("Simkl", "d6917c2275ba739dd493c6273043f14baca57c713becfeb04b9db28de42cb453");

    /** The viewer's own client ID (Settings), else Dayı Player's. */
    fun clientId(s: AppSettings): String = ownClientId(s)?.trim()?.ifEmpty { null } ?: builtInId

    fun ownClientId(s: AppSettings) = s.watchSync.simklClientId

    /** The account connected, while it was made with the client ID in use: another ID needs connecting again. */
    fun account(s: AppSettings): TrackerAccount? = stored(s)?.takeIf { it.clientId == clientId(s) }

    internal fun stored(s: AppSettings) = TrackerAccount.decode(s.watchSync.simklAccount)

    fun withAccount(s: AppSettings, a: TrackerAccount?) = s.copy(watchSync = s.watchSync.copy(simklAccount = a?.encode()))

    fun withClientId(s: AppSettings, id: String?) = s.copy(watchSync = s.watchSync.copy(simklClientId = id))
}

/** A connected account: its tokens, when the access token runs out, the account's name and the client ID it was made with. */
data class TrackerAccount(val access: String, val refresh: String?, val expiresAtMs: Long, val user: String?, val clientId: String) {
    fun encode(): String = JSONObject().put("access", access).put("refresh", refresh).put("expires", expiresAtMs).put("user", user).put("client", clientId).toString()

    // An account printed in a log or a crash report mustn't give its tokens away.
    override fun toString() = "TrackerAccount(user=$user)"

    companion object {
        fun decode(json: String?): TrackerAccount? {
            val o = json?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return null
            return TrackerAccount(o.str("access") ?: return null, o.str("refresh"), o.optLong("expires"), o.str("user"), o.optString("client"))
        }
    }
}

/** A code the viewer enters at [url] (or scans: [qrUrl], with the code in it where the service allows); asked every [intervalSec] until [expiresAtMs]. */
data class DeviceCode(val deviceCode: String, val userCode: String, val url: String, val qrUrl: String, val intervalSec: Int, val expiresAtMs: Long)

enum class PollResult { WAITING, SLOW_DOWN, CONNECTED, DENIED, EXPIRED, FAILED }

/** A film, a series (on a watchlist) or an episode ([season] and [episode] set) as Simkl takes it. */
data class Media(
    val title: String, val year: Int?, val tmdb: Long? = null, val imdb: String? = null,
    val show: Boolean = false, val season: Int? = null, val episode: Int? = null,
) {
    /** The library's title [name] ([year], TMDB/IMDb ids when known) is this one: by id, else by name and year (one apart, as Top 10 matches). */
    fun matches(name: String, year: Int?, tmdb: Long?, imdb: String?): Boolean {
        if (tmdb != null && this.tmdb != null) return tmdb == this.tmdb
        if (imdb != null && this.imdb != null) return imdb == this.imdb
        val y = year ?: TitleCleaner.year(name)
        return (y == null || this.year == null || abs(y - this.year) <= 1) && TitleCleaner.same(name, title)
    }

    internal fun json(): JSONObject = JSONObject().put("title", title).apply { year?.let { put("year", it) } }
        .put("ids", JSONObject().apply { tmdb?.let { put("tmdb", it) }; imdb?.let { put("imdb", it) } })

    /** The film, or the series with the episode's season and number, and how far it got (0–100). */
    internal fun scrobbleBody(percent: Float): JSONObject =
        (if (show) JSONObject().put("show", json()).put("episode", JSONObject().put("season", season).put("number", episode)) else JSONObject().put("movie", json()))
            .put("progress", (percent.coerceIn(0f, 100f) * 100).roundToInt() / 100.0)

    internal fun save(): JSONObject = json().put("show", show)

    companion object {
        /** A title from Simkl's answer (it sends TMDB ids as text). */
        internal fun of(o: JSONObject, show: Boolean): Media? {
            val ids = o.optJSONObject("ids")
            return Media(o.str("title") ?: return null, o.optInt("year").takeIf { it > 0 }, ids?.opt("tmdb")?.toString()?.toLongOrNull(), ids?.str("imdb"), show)
        }
    }
}

/** History entries: films, and each series once with its seasons' episodes (the shape Simkl takes). */
internal fun historyBody(items: List<Media>): JSONObject {
    val movies = JSONArray()
    val shows = LinkedHashMap<Media, JSONObject>()
    for (m in items) {
        if (!m.show) { movies.put(m.json()); continue }
        val season = m.season ?: continue
        val episode = m.episode ?: continue
        val show = shows.getOrPut(m.copy(season = null, episode = null)) { m.json().put("seasons", JSONArray()) }
        val seasons = show.getJSONArray("seasons")
        val s = seasons.objects().firstOrNull { it.optInt("number") == season } ?: JSONObject().put("number", season).put("episodes", JSONArray()).also { seasons.put(it) }
        s.getJSONArray("episodes").put(JSONObject().put("number", episode))
    }
    return JSONObject().put("movies", movies).put("shows", JSONArray(shows.values))
}

/** A film or a series of the viewer's, not only planned: when it was last watched ([at], 0 unknown) and whether the series is still being watched. */
data class Seen(val media: Media, val at: Long, val watching: Boolean)

/** A film or episode ([season] and [episode] 0 for a film) paused and not finished: how far it got (0–100) and when. */
data class Paused(val media: Media, val season: Int, val episode: Int, val percent: Float, val at: Long)

/** What a service has for the viewer: the watchlist, the films watched, each series' watched episodes. [fingerprint]: its last activity, to skip unchanged data. */
data class TrackerState(
    val fingerprint: String, val watchlist: List<Media>, val watchedMovies: List<Media>, val watchedShows: List<Pair<Media, Set<Int>>>,
    val seen: List<Seen> = emptyList(),
    val paused: List<Paused> = emptyList(),
) {
    /** The title's latest pause. */
    fun pausedAt(show: Boolean, name: String, year: Int?, tmdb: Long?, imdb: String?) =
        paused.filter { it.media.show == show && it.media.matches(name, year, tmdb, imdb) }.maxByOrNull { it.at }
    fun movieWatched(name: String, year: Int?, tmdb: Long?, imdb: String?) = watchedMovies.any { it.matches(name, year, tmdb, imdb) }

    /** The series' episodes watched, as (season, episode). */
    fun episodesWatched(name: String, year: Int?, tmdb: Long?, imdb: String?): Set<Pair<Int, Int>> =
        watchedShows.filter { it.first.matches(name, year, tmdb, imdb) }.flatMapTo(HashSet()) { (_, eps) -> eps.map { it / EPISODES to it % EPISODES } }

    /** The same, with [items] (films and episodes) not watched. */
    fun without(items: List<Media>): TrackerState {
        val films = items.filter { !it.show }
        val episodes = items.filter { it.show }
        return copy(
            watchedMovies = watchedMovies.filter { w -> films.none { w.matches(it.title, it.year, it.tmdb, it.imdb) } },
            watchedShows = watchedShows.map { (show, seen) ->
                show to seen - episodes.filter { show.matches(it.title, it.year, it.tmdb, it.imdb) }.mapNotNullTo(HashSet()) { e -> e.season?.let { s -> e.episode?.let { code(s, it) } } }
            },
            paused = paused.filterNot { p -> items.any { it.show == p.media.show && p.media.matches(it.title, it.year, it.tmdb, it.imdb) && (!it.show || it.season == p.season && it.episode == p.episode) } },
        )
    }

    fun encode(): String = JSONObject().put("fp", fingerprint)
        .put("watchlist", JSONArray(watchlist.map { it.save() }))
        .put("movies", JSONArray(watchedMovies.map { it.save() }))
        .put("shows", JSONArray(watchedShows.map { (m, eps) -> m.save().put("e", JSONArray(eps.sorted())) }))
        .put("seen", JSONArray(seen.map { it.media.save().put("at", it.at).put("watching", it.watching) }))
        .put("paused", JSONArray(paused.map { it.media.save().put("s", it.season).put("e", it.episode).put("percent", it.percent.toDouble()).put("at", it.at) }))
        .toString()

    companion object {
        private const val EPISODES = 100_000
        fun code(season: Int, episode: Int) = season * EPISODES + episode

        fun decode(json: String): TrackerState {
            val o = JSONObject(json)
            fun list(key: String) = o.optJSONArray(key)?.objects().orEmpty()
            fun media(m: JSONObject) = Media.of(m, m.optBoolean("show"))
            return TrackerState(
                // Saved before "seen" and "paused" were kept: fetched again with the next pull.
                if (o.has("paused")) o.optString("fp") else "",
                list("watchlist").mapNotNull(::media),
                list("movies").mapNotNull(::media),
                list("shows").mapNotNull { m -> media(m)?.let { it to (m.optJSONArray("e")?.let { e -> (0 until e.length()).mapTo(HashSet()) { e.getInt(it) } } ?: emptySet()) } },
                list("seen").mapNotNull { m -> media(m)?.let { Seen(it, m.optLong("at"), m.optBoolean("watching")) } },
                list("paused").mapNotNull { m -> media(m)?.let { Paused(it, m.optInt("s"), m.optInt("e"), m.optDouble("percent", 0.0).toFloat(), m.optLong("at")) } },
            )
        }

        /** A series' watched episodes from its "seasons". */
        internal fun episodes(o: JSONObject): Set<Int> = o.optJSONArray("seasons")?.objects().orEmpty()
            .flatMapTo(HashSet()) { s -> s.optJSONArray("episodes")?.objects().orEmpty().map { code(s.optInt("number"), it.optInt("number")) } }
    }
}

/**
 * Simkl with the viewer's own account: connecting with a code on a phone (its device sign-in, no
 * secret), scrobbling the film player, "Mark watched", and the watchlist and watched titles for Movies & Series.
 * Tokens stay in this device's settings (never in a backup, a sync or the log).
 */
class Trackers(
    private val http: OkHttpClient,
    private val settings: SettingsStore,
    private val dir: File,
    private val appVersion: String,
    private val simklApi: String = "https://api.simkl.com",
    private val now: () -> Long = System::currentTimeMillis,
    /** How long a service that said "too soon" is left alone: Simkl takes one scrobble in 20 seconds. */
    private val lockMs: Long = 20_500,
    private val simklData: String = "https://data.simkl.in",
) {
    private val userAgent = "$APP_PLAIN_NAME/$appVersion"

    /** The services with an account connected. */
    val connected: Flow<Set<Tracker>> = settings.settings.map { s -> Tracker.entries.filterTo(HashSet()) { it.account(s) != null } }.distinctUntilChanged()

    private suspend fun connectedNow() = settings.settings.first().let { s -> Tracker.entries.filter { it.account(s) != null } }

    private val loaded = MutableStateFlow<Map<Tracker, TrackerState>?>(null)

    /** What each connected service has, as last fetched (kept on this device; [pull] fetches it again). */
    val states: Flow<Map<Tracker, TrackerState>> =
        combine(loaded.onStart { if (loaded.value == null) load() }.filterNotNull(), connected) { all, on -> all.filterKeys { it in on } }.distinctUntilChanged()

    private suspend fun load() = withContext(Dispatchers.IO) {
        File(dir, "trakt.json").delete() // left by versions that had Trakt
        val read = Tracker.entries.mapNotNull { t -> file(t).takeIf { it.exists() }?.let { f -> runCatching { t to TrackerState.decode(f.readText()) }.getOrNull() } }.toMap()
        loaded.compareAndSet(null, read)
    }

    private fun file(t: Tracker) = File(dir, "${t.name.lowercase()}.json")

    // --- Connecting

    /** Asks [t] for a code to connect with; throws an IOException in the service's words when it refuses. */
    suspend fun start(t: Tracker): DeviceCode = withContext(Dispatchers.IO) {
        val id = t.clientId(settings.settings.first())
        val r = send(formPost("$simklApi/oauth2/device", "client_id" to id, "scope" to "media:read media:write"))
        if (r.code != 200) throw IOException(r.problem())
        val o = JSONObject(r.body)
        val url = o.str("verification_url") ?: o.getString("verification_uri")
        DeviceCode(o.getString("device_code"), o.getString("user_code"), url, o.str("verification_uri_complete") ?: url, o.optInt("interval", 5).coerceAtLeast(1), now() + o.optLong("expires_in", 600) * 1000)
    }

    /** One look whether the viewer let Dayı Player in (at the code's interval); [PollResult.CONNECTED] saved the account. Offline counts as waiting. */
    suspend fun poll(t: Tracker, code: DeviceCode): PollResult = withContext(Dispatchers.IO) {
        val id = t.clientId(settings.settings.first())
        val r = try {
            send(formPost("$simklApi/oauth2/token", "grant_type" to DEVICE_GRANT, "client_id" to id, "device_code" to code.deviceCode))
        } catch (e: IOException) {
            return@withContext PollResult.WAITING
        }
        if (r.code == 200) {
            connect(t, id, JSONObject(r.body))
            return@withContext PollResult.CONNECTED
        }
        // Simkl answers with an OAuth error.
        val error = runCatching { JSONObject(r.body).optString("error") }.getOrDefault("")
        when {
            r.code == 429 || error == "slow_down" -> PollResult.SLOW_DOWN
            error == "authorization_pending" -> PollResult.WAITING
            error == "access_denied" -> PollResult.DENIED
            r.code == 410 || error == "expired_token" -> PollResult.EXPIRED
            else -> PollResult.FAILED.also { EventLog.note(t.label, "sign-in refused: ${r.problem()}") }
        }
    }

    private suspend fun connect(t: Tracker, clientId: String, tokens: JSONObject) {
        val account = TrackerAccount(tokens.getString("access_token"), tokens.str("refresh_token"), now() + tokens.optLong("expires_in", WEEK_S) * 1000, null, clientId)
        settings.update { t.withAccount(it, account) }
        EventLog.note(t.label, "connected")
        // The account's name for Settings; without it, "Connected" says enough.
        val user = attempt { api(t, "/users/settings")?.takeIf { it.code == 200 }?.let { JSONObject(it.body).optJSONObject("user") } }.getOrNull()
        val name = user?.let { it.str("name") ?: it.str("username") } ?: return
        settings.update { s -> t.account(s)?.let { t.withAccount(s, it.copy(user = name)) } ?: s }
    }

    /** Ends the sign-in at the service where it can (best effort), then forgets it and what was fetched. */
    suspend fun disconnect(t: Tracker) = withContext(Dispatchers.IO) {
        t.stored(settings.settings.first())?.let { a ->
            attempt {
                // Revoking either Simkl token ends both.
                send(formPost("$simklApi/oauth2/revoke", "client_id" to a.clientId, "token" to (a.refresh ?: a.access)))
            }.onFailure { EventLog.note(t.label, "couldn't end the sign-in at ${t.label}: ${it.message}") }
        }
        settings.update { t.withAccount(it, null) }
        file(t).delete()
        loaded.update { it?.minus(t) }
        _told.update { it - t }
        synchronized(pending) { pending.removeAll { it.tracker == t } }
        EventLog.note(t.label, "disconnected")
    }

    private val locks = Tracker.entries.associateWith { Mutex() }

    /**
     * An access token that works now: refreshed a day before it runs out, or at once after a 401 ([force]). One at a time,
     * as a second refresh of the same token could end the sign-in. Null when not connected (any more).
     */
    private suspend fun token(t: Tracker, force: Boolean = false): String? = locks.getValue(t).withLock {
        val a = t.account(settings.settings.first()) ?: return null
        if (!force && a.expiresAtMs - now() > DAY_MS) return a.access
        val refresh = a.refresh ?: return a.access
        val r = try {
            send(formPost("$simklApi/oauth2/token", "grant_type" to "refresh_token", "client_id" to a.clientId, "refresh_token" to refresh))
        } catch (e: IOException) {
            return a.access // offline: the old token may still do
        }
        if (r.code == 200) {
            val o = JSONObject(r.body)
            val next = a.copy(access = o.getString("access_token"), refresh = o.str("refresh_token") ?: refresh, expiresAtMs = now() + o.optLong("expires_in", WEEK_S) * 1000)
            settings.update { t.withAccount(it, next) }
            return next.access
        }
        if (r.code == 401 || (r.code == 400 && "invalid_grant" in r.body)) {
            // Ended on the website, or unused for months: the old token is no good either.
            EventLog.note(t.label, "the sign-in ended (${r.problem()}); connect again in Settings → Connected services and AI")
            settings.update { t.withAccount(it, null) }
            return null
        }
        a.access
    }

    /** [path] on [t]'s API as the viewer (GET, or POST with [body]); null when not connected. A 401 refreshes the token once. Throws offline. */
    private suspend fun api(t: Tracker, path: String, body: JSONObject? = null): Answer? = withContext(Dispatchers.IO) {
        var token = token(t) ?: return@withContext null
        val id = t.clientId(settings.settings.first())
        val url = simklApi + path + (if ('?' in path) "&" else "?") + "client_id=" + enc(id) + "&app-name=dayi-player&app-version=" + enc(appVersion)
        var answer: Answer? = null
        for (round in 0..1) {
            val b = Request.Builder().url(url).header("Authorization", "Bearer $token").header("User-Agent", userAgent).header("Content-Type", "application/json")
            b.header("simkl-api-key", id)
            if (body != null) b.post(body.toString().toRequestBody(JSON))
            answer = send(b.build())
            if (answer.code != 401 || round == 1) break
            token = token(t, force = true) ?: return@withContext null
        }
        answer
    }

    /**
     * What Simkl finds for [query], for matching a title by hand without a TMDB key (only titles whose TMDB number it
     * knows); null when Simkl isn't connected or doesn't answer.
     */
    suspend fun search(show: Boolean, query: String): List<TmdbHit>? {
        suspend fun hits(type: String): List<TmdbHit>? = attempt {
            api(Tracker.SIMKL, "/search/$type?limit=20&q=" + enc(query.trim()))?.takeIf { it.code in 200..299 }?.let { simklHits(it.body) }
        }.getOrNull()
        if (!show) return hits("movie")
        return hits("tv")?.ifEmpty { hits("anime") }
    }

    /**
     * This week's most watched on Simkl for a home page section ([HomeSections.SIMKL]): a public file, so no account and
     * nothing from the daily allowance. Kept some hours; an old one will do offline. Null when there is none.
     */
    suspend fun trending(section: String): List<TmdbTitle>? = withContext(Dispatchers.IO) {
        val type = when (section) {
            HomeSections.SIMKL_TRENDING_FILMS -> "movies"
            HomeSections.SIMKL_TRENDING_SERIES -> "tv"
            HomeSections.SIMKL_TRENDING_ANIME -> "anime"
            else -> return@withContext null
        }
        val kept = File(dir, "trending_$type.json")
        if (!kept.exists() || now() - kept.lastModified() >= TRENDING_MS) {
            val id = Tracker.SIMKL.clientId(settings.settings.first())
            val url = "$simklData/discover/trending/$type/week_100.json?client_id=${enc(id)}&app-name=dayi-player&app-version=${enc(appVersion)}"
            val fresh = attempt { send(Request.Builder().url(url).header("User-Agent", userAgent).build()) }.getOrNull()?.takeIf { it.code == 200 }
            if (fresh != null && simklTrending(fresh.body, type).isNotEmpty()) {
                dir.mkdirs()
                kept.writeText(fresh.body)
                kept.setLastModified(now())
            }
        }
        kept.takeIf { it.exists() }?.let { simklTrending(it.readText(), type) }?.ifEmpty { null }
    }

    // --- Playing and marking

    private val scrobbling = Mutex()
    private val scrobbles = AtomicInteger()

    /** The title a service was told about last, and whether it knew it. */
    data class Told(val media: Media, val known: Boolean)

    private val _told = MutableStateFlow<Map<Tracker, Told>>(emptyMap())

    /** Per service, what came of the last play, pause or stop since the app started (Settings → API keys shows it). */
    val told: StateFlow<Map<Tracker, Told>> = _told

    /** A film or an episode to mark [watched] (or not) at [tracker]. */
    private data class Pending(val tracker: Tracker, val media: Media, val watched: Boolean)

    /**
     * Films and episodes marked while a service couldn't be reached (offline): sent with the next [pull].
     * shortcut: kept in memory, at most [MAX_PENDING]; a restart before then forgets them. Keep them in a file if that's missed.
     */
    private val pending = ArrayDeque<Pending>()

    /** "start", "pause" or "stop" of [m] at [percent] to each connected service, in order, one at a time. Never throws: playback goes on. */
    suspend fun scrobble(action: String, m: Media, percent: Float) {
        val turn = scrobbles.incrementAndGet()
        scrobbling.withLock { for (t in connectedNow()) scrobble(t, action, m, percent, turn) }
    }

    private suspend fun scrobble(t: Tracker, action: String, m: Media, percent: Float, turn: Int) {
        // Not known when it started: the same title isn't known a moment later either.
        if (action != "start" && _told.value[t] == Told(m, false)) return
        suspend fun send() = attempt { api(t, "/scrobble/$action", m.scrobbleBody(percent)) }
        var r = send()
        if (r.getOrNull()?.tooSoon == true) {
            delay(lockMs)
            // What the viewer did meanwhile says more; a stop counts whatever came after it (the next episode).
            if (action != "stop" && turn != scrobbles.get()) return
            r = send()
        }
        val a = r.getOrNull()
        if (r.isSuccess && a == null) return // not connected any more
        val watched = action == "stop" && percent >= WATCHED_PERCENT
        when {
            // Past 80 % a stop marks it watched: offline, or the service in trouble, that still has to get there.
            watched && (a == null || a.tooSoon || a.code >= 500) -> keep(Pending(t, m, true))
            a == null -> EventLog.note(t.label, "$action not sent: ${r.exceptionOrNull()?.message}")
            // 409: the same title was just scrobbled; 422: stopped under 1 %.
            a.code in 200..299 || a.code == 409 || a.code == 422 -> EventLog.note(t.label, "$action sent (${a.code}), ${percent.roundToInt()} %")
            else -> EventLog.note(t.label, "$action: ${a.problem()}" + if (a.code == 404) ", title not known there (${if (m.tmdb == null && m.imdb == null) "sent without" else "with"} an id)" else "")
        }
        _told.update { old ->
            when {
                a?.code == 404 -> old + (t to Told(m, false))
                a != null && (a.code in 200..299 || a.code == 409 || a.code == 422) -> old + (t to Told(m, true))
                else -> old - t
            }
        }
    }

    /** "Mark watched": [items] go to each connected service's history; offline, with the next [pull]. */
    suspend fun markWatched(items: List<Media>) = mark(items, true)

    /** "Mark unwatched": [items] leave each connected service's history, and what's kept of it here, so they don't show as watched any more. */
    suspend fun markUnwatched(items: List<Media>) {
        if (items.isEmpty()) return
        if (loaded.value == null) load()
        for (t in connectedNow()) {
            val old = loaded.value?.get(t) ?: continue
            val next = old.without(items)
            if (next == old) continue
            loaded.update { (it ?: emptyMap()) + (t to next) }
            attempt { withContext(Dispatchers.IO) { file(t).apply { parentFile?.mkdirs() }.writeText(next.encode()) } }
        }
        mark(items, false)
    }

    private suspend fun mark(items: List<Media>, watched: Boolean) {
        if (items.isEmpty()) return
        for (t in connectedNow()) {
            // What waited to say the opposite is out of date.
            synchronized(pending) { pending.removeAll { it.tracker == t && it.watched != watched && it.media in items } }
            val r = attempt { api(t, historyPath(watched), historyBody(items)) }
            if (r.isFailure) items.forEach { keep(Pending(t, it, watched)) }
            r.getOrNull()?.takeIf { it.code !in 200..299 }?.let { EventLog.note(t.label, "history: ${it.problem()}") }
        }
    }

    private fun historyPath(watched: Boolean) = if (watched) "/sync/history" else "/sync/history/remove"

    private fun keep(p: Pending) = synchronized(pending) {
        if (pending.size >= MAX_PENDING) pending.removeFirst().let { EventLog.note(it.tracker.label, "not sent, dropped: ${it.media.title}") }
        pending.addLast(p)
    }

    private suspend fun flush(t: Tracker) {
        for (watched in listOf(true, false)) {
            val items = synchronized(pending) { pending.filter { it.tracker == t && it.watched == watched } }
            if (items.isEmpty()) continue
            val a = api(t, historyPath(watched), historyBody(items.map { it.media })) ?: return
            if (a.code in 200..299) synchronized(pending) { pending.removeAll(items.toSet()) }
        }
    }

    // --- Fetching the lists

    private val pulling = Mutex()
    private var lastPull = 0L

    /**
     * Each connected service's watchlist and watched titles, fetched again only when its last activity moved (one small
     * call otherwise); at most every 15 minutes unless [force].
     * shortcut: a moved activity fetches the lists whole (not Simkl's date_from deltas); fine for a daily look, switch to deltas if big libraries complain.
     */
    suspend fun pull(force: Boolean = false) = pulling.withLock {
        if (!force && now() - lastPull < PULL_GAP_MS) return@withLock
        lastPull = now()
        if (loaded.value == null) load()
        for (t in connectedNow()) {
            attempt {
                flush(t)
                val act = api(t, "/sync/activities") ?: return@attempt
                if (act.code != 200) throw IOException(act.problem())
                val fp = fingerprint(JSONObject(act.body))
                if (!force && loaded.value?.get(t)?.fingerprint == fp) return@attempt
                val state = fetchSimkl(fp)
                if (t.account(settings.settings.first()) == null) return@attempt // disconnected meanwhile
                withContext(Dispatchers.IO) { file(t).apply { parentFile?.mkdirs() }.writeText(state.encode()) }
                loaded.update { (it ?: emptyMap()) + (t to state) }
            }.onFailure { EventLog.note(t.label, "lists not fetched: ${it.message}") }
        }
    }

    private suspend fun ok(t: Tracker, path: String): Answer {
        val a = api(t, path) ?: throw IOException("not connected")
        if (a.code != 200) throw IOException(a.problem())
        return a
    }

    private suspend fun fetchSimkl(fp: String): TrackerState {
        suspend fun items(path: String, key: String): List<JSONObject> {
            val body = ok(Tracker.SIMKL, path).body
            // A library with nothing in it comes as null.
            return runCatching { JSONObject(body) }.getOrNull()?.optJSONArray(key)?.objects().orEmpty()
        }
        val movies = items("/sync/all-items/movies", "movies")
        // extended=full with include_all_episodes: each series' watched episodes, also of series marked completed at once.
        val shows = items("/sync/all-items/shows?extended=full&include_all_episodes=yes", "shows")
        // Paused and not finished, as a list of its own.
        val playback = ok(Tracker.SIMKL, "/sync/playback").body
        val paused = runCatching { JSONArray(playback).objects() }.getOrDefault(emptyList()) // nothing paused may come as "null"
        fun List<JSONObject>.titles(key: String, show: Boolean) = mapNotNull { it.optJSONObject(key)?.let { m -> Media.of(m, show) } }
        fun List<JSONObject>.planned(yes: Boolean) = filter { (it.optString("status") == "plantowatch") == yes }
        return TrackerState(
            fp,
            movies.planned(true).titles("movie", false) + shows.planned(true).titles("show", true),
            movies.filter { it.optString("status") == "completed" }.titles("movie", false),
            shows.planned(false).mapNotNull { o -> o.optJSONObject("show")?.let { Media.of(it, true) }?.let { it to TrackerState.episodes(o) } },
            movies.filter { it.optString("status") == "completed" }.mapNotNull { seen(it, "movie", false) } + shows.planned(false).mapNotNull { seen(it, "show", true) },
            paused.mapNotNull(::paused),
        )
    }

    private fun seen(o: JSONObject, key: String, show: Boolean): Seen? =
        o.optJSONObject(key)?.let { Media.of(it, show) }?.let { Seen(it, isoTime(o.str("last_watched_at")), o.optString("status") == "watching") }

    private fun paused(o: JSONObject): Paused? {
        val at = isoTime(o.str("paused_at"))
        val percent = o.optDouble("progress", 0.0).toFloat()
        if (o.str("type") == "movie") return o.optJSONObject("movie")?.let { Media.of(it, false) }?.let { Paused(it, 0, 0, percent, at) }
        val show = (o.optJSONObject("show") ?: o.optJSONObject("anime"))?.let { Media.of(it, true) } ?: return null
        val e = o.optJSONObject("episode") ?: return null
        return Paused(show, e.optInt("season"), e.optInt("number"), percent, at)
    }

    // --- Requests

    private class Answer(val code: Int, val body: String) {
        /** Asked again too quickly; Simkl says so with a 400. */
        val tooSoon get() = code == 429 || code == 400 && body.contains("rate_limit", ignoreCase = true)

        /** What went wrong, in the service's words. */
        fun problem(): String = runCatching { JSONObject(body).let { listOfNotNull(it.str("error"), it.str("error_description") ?: it.str("message")) } }
            .getOrNull()?.joinToString(": ")?.ifEmpty { null } ?: "HTTP $code"
    }

    private fun send(r: Request): Answer = http.newCall(r).execute().use { Answer(it.code, it.body?.string().orEmpty()) }

    private fun formPost(url: String, vararg fields: Pair<String, String>) =
        Request.Builder().url(url).header("User-Agent", userAgent).post(FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()).build()

    companion object {
        private val JSON = "application/json".toMediaType()
        private const val DEVICE_GRANT = "urn:ietf:params:oauth:grant-type:device_code"
        private const val WEEK_S = 7 * 24 * 3600L
        private const val TRENDING_MS = 6 * 3_600_000L
        private const val DAY_MS = 24 * 3_600_000L
        private const val PULL_GAP_MS = 15 * 60_000L
        private const val MAX_PENDING = 20
        const val WATCHED_PERCENT = 80f

        /** The parts of the last activity that change what Dayı Player shows: watched titles, the watchlist and pauses. */
        internal fun fingerprint(o: JSONObject): String = listOf("movies", "tv_shows")
            .flatMap { k -> o.optJSONObject(k).let { listOf(it?.str("all"), it?.str("playback")) } }.joinToString("|")

        /** "2026-12-01T10:00:00Z" (UTC, maybe with a fraction) in milliseconds; 0 when missing or unreadable. */
        internal fun isoTime(text: String?): Long = text?.takeIf { it.length >= 19 }?.let {
            runCatching { SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(it.take(19))?.time }.getOrNull()
        } ?: 0L

        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    }
}

/** [block] as a result, except a cancellation, which goes on (a closed screen stops its work). */
private inline fun <T> attempt(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}

/** A text value; null for a missing, empty or JSON null one (optString gives "null" for that). */
private fun JSONObject.str(key: String): String? = if (isNull(key)) null else optString(key).ifEmpty { null }

/** Simkl's search answer; titles without a TMDB number are left out (a match is kept by that number). */
private fun simklHits(body: String): List<TmdbHit> = JSONArray(body).objects().mapNotNull { o ->
    val id = o.optJSONObject("ids")?.str("tmdb")?.toLongOrNull() ?: return@mapNotNull null
    TmdbHit(id, o.str("title") ?: return@mapNotNull null, o.optInt("year").takeIf { it > 0 }, poster = null)
}

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }

/**
 * [item] as Simkl takes it; null for anything but a film or an episode of the library (recordings, downloads,
 * live TV). The title matched by hand wins, then TMDB's answer (when the viewer has a key), then the provider's own TMDB
 * number: a translated title alone may not be known there, so without any number the original one is sent when known.
 */
suspend fun mediaOf(item: VodPlay, db: DayiPlayerDatabase, library: LibraryRepository, meta: MetaRepository): Media? {
    val episode = item.itemKey.startsWith("episode:")
    val kind = if (episode) Kind.TV else Kind.MOVIE
    val name: String
    val year: Int?
    var own: XtreamDetails? = null
    when {
        episode -> {
            if (item.season == null || item.episode == null) return null
            val s = item.seriesId?.let { db.vod().seriesItem(item.playlistId, it) } ?: return null
            name = s.name
            year = s.year?.take(4)?.toIntOrNull() ?: TitleCleaner.year(s.name)
        }
        item.itemKey.startsWith("movie:") -> {
            name = item.title
            // The provider's details, as the film's page kept them; asked now when it was started from elsewhere.
            own = item.itemKey.removePrefix("movie:").toLongOrNull()?.let { id -> db.playlists().get(item.playlistId)?.let { library.movieDetails(it, id) } }
            year = TitleCleaner.year(name) ?: own?.year?.take(4)?.toIntOrNull()
        }
        else -> return null
    }
    val matched = library.match(item.playlistId, LibraryRepository.titleKey(item)).first()
    var info = meta.titleInfo(kind, name, year, own?.tmdbId, own?.originalName, matched)
    if (info == null && matched == null && episode) {
        // Only now: a series' answer holds all its episodes.
        val series = item.seriesId
        val p = db.playlists().get(item.playlistId)
        if (series != null && p != null) own = attempt { library.seriesInfo(p, series).details }.getOrNull()
        info = own?.takeIf { it.tmdbId != null || it.originalName != null }?.let { meta.titleInfo(kind, name, year, it.tmdbId, it.originalName) }
    }
    val tmdbId = matched ?: info?.id ?: own?.tmdbId
    return Media(sentTitle(name, own?.originalName, tmdbId), year, tmdbId, info?.imdbId, show = episode, season = item.season, episode = item.episode)
}

/** The title Simkl gets: the playlist's, or without a TMDB number to find it by the [original] one when known. */
fun sentTitle(name: String, original: String?, tmdbId: Long?): String =
    TitleCleaner.clean(original.takeIf { tmdbId == null } ?: name)

/** Once a day while an account is connected: the services' watchlists and watched titles (Settings → API keys). */
class TrackerWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        (applicationContext as app.dayiplayer.DayiPlayerApp).graph.trackers.pull()
        return Result.success()
    }

    companion object {
        private const val NAME = "dayiplayer-trackers"

        fun schedule(context: Context, on: Boolean) {
            val wm = WorkManager.getInstance(context)
            if (!on) { wm.cancelUniqueWork(NAME); return }
            val request = PeriodicWorkRequestBuilder<TrackerWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}

private val ADULT_GENRES = setOf("Erotica", "Hentai")

/** Simkl's trending file of [type] (movies, tv, anime), most watched first, without the adult ones. */
internal fun simklTrending(json: String, type: String): List<TmdbTitle> {
    val array = runCatching { org.json.JSONArray(json) }.getOrNull() ?: return emptyList()
    return (0 until array.length()).mapNotNull { i ->
        val o = array.optJSONObject(i) ?: return@mapNotNull null
        val genres = o.optJSONArray("genres")
        if (genres != null && (0 until genres.length()).any { genres.optString(it) in ADULT_GENRES }) return@mapNotNull null
        val title = o.str("title") ?: return@mapNotNull null
        val tmdb = o.optJSONObject("ids")?.str("tmdb")?.toLongOrNull()
        val kind = if (type == "movies" || o.optString("anime_type") == "movie") Kind.MOVIE else Kind.TV
        // "12/26/2026"
        val year = o.str("release_date")?.takeLast(4)?.toIntOrNull()
        TmdbTitle(tmdb ?: -(i + 1L), kind, title, year, o.str("title_romaji"))
    }.flatMap { t -> listOfNotNull(t, t.originalTitle?.takeIf { it != t.title }?.let { t.copy(title = it) }) }
}
