package app.dayiplayer.data

import androidx.room.withTransaction
import app.dayiplayer.core.xtream.XtreamCredentials
import app.dayiplayer.core.xtream.XtreamDetails
import app.dayiplayer.core.xtream.XtreamEpisode
import app.dayiplayer.core.xtream.XtreamSeriesInfo
import app.dayiplayer.core.xtream.XtreamUrls
import app.dayiplayer.core.xtream.XtreamVodJson
import app.dayiplayer.core.xtream.xtreamCredentialsFromM3uUrl
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.data.db.SeriesEntity
import app.dayiplayer.data.db.DayiPlayerDatabase
import app.dayiplayer.data.db.TitlePrefEntity
import app.dayiplayer.data.db.VodMarkEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import app.dayiplayer.core.meta.Kind
import app.dayiplayer.core.meta.TitleCleaner
import app.dayiplayer.core.meta.TmdbTitle
import kotlin.math.abs
import app.dayiplayer.data.db.WatchProgressEntity
import app.dayiplayer.data.sync.getOrThrow
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/** A film or an episode to play (Movies & Series). */
data class VodPlay(
    val playlistId: Long,
    /** "movie:<streamId>" or "episode:<episodeId>", the key of its watch progress. */
    val itemKey: String,
    val title: String,
    val poster: String?,
    val url: String,
    val seriesId: Long? = null,
    val startAtMs: Long = 0,
    val userAgent: String? = null,
    val seriesName: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    /** Episodes in a row that came on by themselves before this one ("Still watching?"). */
    val autoPlays: Int = 0,
)

/** A Continue watching card: where the viewer stopped, or ([next]) the episode after the one they finished. */
data class Resume(val progress: WatchProgressEntity, val next: VodPlay? = null)

/** Which of Movies and Series have an entry of their own ([LibraryRepository.shownKinds]). */
data class LibraryKinds(val movies: Boolean = true, val series: Boolean = true)

/** Movies & Series of Xtream accounts: details and episodes on demand, and where the viewer stopped. */
class LibraryRepository(
    private val db: DayiPlayerDatabase,
    private val http: OkHttpClient,
    private val stalker: app.dayiplayer.data.stalker.StalkerPortal = app.dayiplayer.data.stalker.StalkerPortal(http),
    /** What Simkl has; null while it isn't connected. */
    private val simkl: Flow<TrackerState?> = flowOf(null),
) {

    val copies = LibraryCopies(db)

    /**
     * The playlists Movies & Series put together: every one with titles, or those the viewer picked, or else the one
     * [libraryPlaylist] names. A locked playlist joins the others only once the PIN was entered ([open]). Empty: none has any.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun libraryLists(settings: AppSettings, open: Boolean): Flow<List<Long>> {
        val one = libraryPlaylist(settings.activePlaylistId).map { listOfNotNull(it) }
        if (!settings.library.allPlaylists && settings.library.playlists.isEmpty()) return one
        return db.vod().libraryPlaylists().flatMapLatest { all ->
            val picked = all.filter { id ->
                (settings.library.allPlaylists || id.toString() in settings.library.playlists) &&
                    (open || id == settings.activePlaylistId || !Parental.playlistLocked(settings, id))
            }
            if (picked.isEmpty()) one else flowOf(picked)
        }.distinctUntilChanged()
    }

    fun count(playlistId: Long) = db.vod().libraryCount(playlistId)
    fun seriesCount(playlistId: Long) = db.vod().seriesCount(playlistId)

    /**
     * The playlist Movies & Series show: the one in use when it has films or series, otherwise the first enabled one that
     * does (Reddit, n8th8n: live TV from an M3U link, films from an Xtream account beside it). Null: none has any.
     */
    fun libraryPlaylist(activeId: Long?): Flow<Long?> = activeId?.let { db.vod().libraryPlaylist(it).distinctUntilChanged() } ?: flowOf(null)

    /** How many films and series Movies & Series show for [activeId] ([libraryPlaylist]'s). */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun shownCount(activeId: Long?): Flow<Int> = libraryPlaylist(activeId).flatMapLatest { it?.let(::count) ?: flowOf(0) }

    /**
     * Whether the Movies & Series entry shows: there are films or series, or the playlist in use has an Xtream login and
     * is set to load them. A list that has not loaded (yet) or failed to load keeps its entry, so the viewer reaches the
     * empty tab, which says why and offers Try again; hiding it left no sign that Movies & Series existed at all.
     */
    fun showsEntry(activeId: Long?): Flow<Boolean> = kotlinx.coroutines.flow.combine(shownCount(activeId), db.playlists().observeAll()) { count, all ->
        count > 0 || all.any { p ->
            p.id == activeId && p.enabled && (p.loadMovies || p.loadSeries) && (p.type == PlaylistType.STALKER || runCatching { libraryCreds(p) }.getOrNull() != null)
        }
    }.distinctUntilChanged()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun shownSeriesCount(activeId: Long?): Flow<Int> = libraryPlaylist(activeId).flatMapLatest { it?.let(::seriesCount) ?: flowOf(0) }

    /**
     * Movies and Series as entries of their own: which of the two show. One with nothing in it is left out, unless neither
     * has anything (loading, or it failed: the empty page says why) or [failed] says its list could not be loaded.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun shownKinds(activeId: Long?, failed: Flow<Set<Long>> = flowOf(emptySet())): Flow<LibraryKinds> = libraryPlaylist(activeId).flatMapLatest { id ->
        if (id == null) flowOf(LibraryKinds())
        else kotlinx.coroutines.flow.combine(count(id), seriesCount(id), failed) { all, series, broken ->
            LibraryKinds(movies = all > series || series == 0 || id in broken, series = series > 0 || all == 0 || id in broken)
        }
    }.distinctUntilChanged()

    /** With [offline], only what was kept before (nothing: empty details), the provider isn't asked. */
    suspend fun movieDetails(p: PlaylistEntity, streamId: Long, offline: Boolean = false): XtreamDetails = withContext(Dispatchers.IO) {
        // shortcut: a portal's film list has no separate details call here; the page shows what the list gave.
        if (p.type == PlaylistType.STALKER) return@withContext XtreamDetails()
        // Kept a week (a film on My list: for good): the home's large picture and the film's page show at once.
        val key = "${p.id}|$streamId"
        val now = System.currentTimeMillis()
        val saved = db.vod().isMarked(p.id, movieKey(streamId), MY_LIST).first()
        runCatching { db.vod().cached(VOD_INFO, key) }.getOrNull()?.takeIf { saved || offline || now - it.fetchedAt < VOD_INFO_MS }
            ?.let { runCatching { XtreamVodJson.movieDetails(okio.Buffer().writeUtf8(it.json)) }.getOrNull() }
            ?.let { return@withContext it }
        if (offline) return@withContext XtreamDetails()
        runCatching {
            val body = http.getOrThrow(XtreamUrls.api(creds(p), "get_vod_info") + "&vod_id=$streamId", p.userAgent, "Film").use { it.body.string() }
            XtreamVodJson.movieDetails(okio.Buffer().writeUtf8(body)).also {
                // An answer with nothing in it isn't kept: the provider may just have hiccuped.
                it.genre?.let { genre -> db.vod().upsertFilmGenres(listOf(app.dayiplayer.data.db.FilmGenreEntity(p.id, streamId, genre))) }
                if (it != XtreamDetails() && body.length < SERIES_INFO_MAX) db.withTransaction {
                    db.vod().cache(app.dayiplayer.data.db.MetaCacheEntity(VOD_INFO, key, body, now))
                    db.vod().dropOldFilmDetails(now - VOD_INFO_MS) // every film looked at leaves one: those of a week ago go
                }
            }
        }.getOrDefault(XtreamDetails())
    }

    /**
     * Asks the provider for the genres of every film that has none yet, one film at a time with [pauseMs] between, so
     * it isn't flooded. Stops at the tenth failure in a row (it may be refusing us); the next call goes on from there.
     * Portals give genres in their film list only, so they aren't asked.
     */
    suspend fun fillFilmGenres(pauseMs: Long = FILM_GENRE_PAUSE_MS) = withContext(Dispatchers.IO) {
        for (p in db.playlists().all().filter { it.enabled && it.loadMovies && it.type != PlaylistType.STALKER }) {
            val url = runCatching { XtreamUrls.api(creds(p), "get_vod_info") }.getOrNull() ?: continue
            val found = ArrayList<app.dayiplayer.data.db.FilmGenreEntity>()
            var before = Long.MAX_VALUE
            var failures = 0
            try {
                while (failures < 10) {
                    val ids = db.vod().filmsWithoutGenre(p.id, before, 50)
                    if (ids.isEmpty()) break
                    for (id in ids) {
                        before = id
                        val genre = runCatching {
                            val body = http.getOrThrow("$url&vod_id=$id", p.userAgent, "Film").use { it.body.string() }
                            check("\"info\"" in body) // an error page is not "no genre"
                            XtreamVodJson.movieDetails(okio.Buffer().writeUtf8(body)).genre.orEmpty()
                        }.getOrElse { if (it is CancellationException) throw it else null }
                        if (genre == null) { if (++failures >= 10) break } else {
                            failures = 0
                            found += app.dayiplayer.data.db.FilmGenreEntity(p.id, id, genre)
                        }
                        // Saved some at a time: each save reloads the lists on screen.
                        if (found.size >= 25) { db.vod().upsertFilmGenres(found.toList()); found.clear() }
                        delay(pauseMs)
                    }
                }
            } finally {
                if (found.isNotEmpty()) withContext(NonCancellable) { db.vod().upsertFilmGenres(found.toList()) }
            }
        }
    }

    /**
     * Throws when the provider can't be reached (the page then offers to try again). A series on My list keeps its
     * episodes in the database until the provider adds new ones, so it is asked once per change.
     */
    suspend fun seriesInfo(p: PlaylistEntity, seriesId: Long, client: OkHttpClient = http): XtreamSeriesInfo = withContext(Dispatchers.IO) {
        val saved = p.type != PlaylistType.STALKER && db.vod().isMarked(p.id, seriesKey(seriesId), MY_LIST).first()
        val prefix = "${p.id}|$seriesId|"
        val lastModified = db.vod().seriesItem(p.id, seriesId)?.lastModified
        val key = prefix + lastModified
        val now = System.currentTimeMillis()
        // A provider that doesn't say when it adds episodes: the kept list is asked again after a day.
        val stored = if (!saved) null else runCatching { db.vod().cached(SERIES_INFO, key) }.onFailure { db.vod().uncache(SERIES_INFO, prefix) }.getOrNull()
            ?.takeIf { lastModified != null || now - it.fetchedAt < SERIES_INFO_UNDATED_MS }
            ?.let { runCatching { XtreamVodJson.seriesInfo(okio.Buffer().writeUtf8(it.json)) }.getOrNull() }
        val info = stored ?: if (p.type == PlaylistType.STALKER) portalSeriesInfo(p, seriesId)
        else client.getOrThrow(XtreamUrls.api(creds(p), "get_series_info") + "&series_id=$seriesId", p.userAgent, "Series").use { r ->
            // Too big to keep: read as it comes, as for any series (not held in memory whole, as a kept one is).
            if (!saved || r.body.contentLength() >= SERIES_INFO_MAX) return@use XtreamVodJson.seriesInfo(r.body.source())
            val body = okio.Buffer().also { it.writeAll(r.body.source()) }
            val bytes = body.size
            val json = body.readUtf8()
            XtreamVodJson.seriesInfo(okio.Buffer().writeUtf8(json)).also {
                // shortcut: lists over 1 MB are not kept (a database row is read in one 2 MB window); split them if a series needs it.
                if (it.episodes.isNotEmpty() && bytes < SERIES_INFO_MAX) db.withTransaction {
                    db.vod().uncache(SERIES_INFO, prefix)
                    db.vod().cache(app.dayiplayer.data.db.MetaCacheEntity(SERIES_INFO, key, json, now))
                }
            }
        }
        // Some providers list an episode twice in a season: the season's list closed Tiviate (report #251) and "next" replayed it.
        info.copy(episodes = info.episodes.distinctBy { it.season to it.id })
    }

    fun moviePlay(p: PlaylistEntity, m: MovieEntity, startAtMs: Long) =
        if (p.type == PlaylistType.STALKER) {
            // A portal film keeps the portal's command where an Xtream film keeps its file type (GitHub #108).
            VodPlay(p.id, movieKey(m.streamId), m.name, m.poster, app.dayiplayer.data.stalker.StalkerLinks.vod(p.id, m.extension), null, startAtMs, portalAgent(p))
        } else {
            VodPlay(p.id, movieKey(m.streamId), m.name, m.poster, XtreamUrls.movie(creds(p), m.streamId, m.extension), null, startAtMs, p.userAgent)
        }

    fun episodePlay(p: PlaylistEntity, seriesId: Long, seriesName: String, e: XtreamEpisode, poster: String?, startAtMs: Long) = VodPlay(
        p.id, episodeKey(e.id), "$seriesName · S${e.season} E${e.episode} · ${e.title}", e.image ?: poster,
        if (p.type == PlaylistType.STALKER) app.dayiplayer.data.stalker.StalkerLinks.vod(p.id, e.extension, e.episode) else XtreamUrls.episode(creds(p), e.id, e.extension),
        seriesId, startAtMs, if (p.type == PlaylistType.STALKER) portalAgent(p) else p.userAgent,
        seriesName = seriesName, season = e.season, episode = e.episode,
    )

    /** A portal's streams want the MAG box's User-Agent when the playlist sets none (as its channels). */
    private fun portalAgent(p: PlaylistEntity) = p.userAgent ?: app.dayiplayer.data.stalker.StalkerPortal.MAG_AGENT

    /**
     * A portal series' episodes, from its seasons (GitHub #108): each season's command plays its episodes by number. The
     * episode ids are made from the series, season and number (the portal has none), unique within the playlist.
     */
    private fun portalSeriesInfo(p: PlaylistEntity, seriesId: Long): XtreamSeriesInfo {
        val portal = p.url ?: throw java.io.IOException("No portal address")
        val mac = p.xtreamUser ?: throw java.io.IOException("No MAC address")
        val seasons = stalker.seasons(portal, mac, p.userAgent, p.xtreamPass, seriesId.toString())
        if (seasons.isEmpty()) throw java.io.IOException("The portal sent no seasons for this series")
        val episodes = seasons.flatMap { s ->
            s.episodes.map { n ->
                XtreamEpisode(seriesId * 1_000_000 + s.number * 1_000L + n, s.number, n, app.dayiplayer.ui.tf("Episode %d", n), s.cmd, null, null, null)
            }
        }
        return XtreamSeriesInfo(XtreamDetails(), episodes)
    }

    suspend fun progress(playlistId: Long, key: String): WatchProgressEntity? = db.vod().progress(playlistId, key)
    /** In parts: Android 9's SQLite takes at most 999 values in one query, and a long series has more episodes. */
    /** When a film, or any episode of a series, was last watched. */
    suspend fun lastWatched(playlistId: Long, series: Boolean, id: Long): Long? =
        db.vod().lastWatched(playlistId, if (series) "" else movieKey(id), id.takeIf { series })

    fun progressFor(playlistId: Long, keys: List<String>): kotlinx.coroutines.flow.Flow<List<app.dayiplayer.data.db.WatchProgressEntity>> =
        if (keys.size <= 900) db.vod().progressFor(playlistId, keys)
        else kotlinx.coroutines.flow.combine(keys.chunked(900).map { db.vod().progressFor(playlistId, it) }) { parts -> parts.flatMap { it } }
    /** The episode after [item] (by season, then number), from where the viewer stopped in it; null after the last. */
    suspend fun nextEpisode(item: VodPlay): VodPlay? {
        val seriesId = item.seriesId ?: return null
        val p = db.playlists().get(item.playlistId) ?: return null
        val series = db.vod().seriesItem(p.id, seriesId) ?: return null
        return episodeAfter(p, seriesId, item.itemKey, http)?.let { playFrom(p, series, it) }
    }

    private suspend fun episodeAfter(p: PlaylistEntity, seriesId: Long, itemKey: String, client: OkHttpClient): XtreamEpisode? {
        val episodes = seriesInfo(p, seriesId, client).episodes.sortedWith(compareBy({ it.season }, { it.episode }))
        val i = episodes.indexOfFirst { episodeKey(it.id) == itemKey }
        return if (i < 0) null else episodes.getOrNull(i + 1)
    }

    /** [e], from where the viewer stopped in it. */
    private suspend fun playFrom(p: PlaylistEntity, series: SeriesEntity, e: XtreamEpisode): VodPlay {
        val at = db.vod().progress(p.id, episodeKey(e.id))?.takeIf { !it.finished }?.positionMs ?: 0
        return episodePlay(p, series.seriesId, series.name, e, series.cover, at)
    }

    /** Every episode of [item]'s series (by season, then number), each from where the viewer stopped: the player's Episodes list. */
    suspend fun episodesOf(item: VodPlay): List<VodPlay> {
        val seriesId = item.seriesId ?: return emptyList()
        val p = db.playlists().get(item.playlistId) ?: return emptyList()
        val series = db.vod().seriesItem(p.id, seriesId) ?: return emptyList()
        val episodes = seriesInfo(p, seriesId).episodes.sortedWith(compareBy({ it.season }, { it.episode }))
        val progress = progressFor(p.id, episodes.map { episodeKey(it.id) }).first().associateBy { it.itemKey }
        return episodes.map { e -> episodePlay(p, seriesId, series.name, e, series.cover, progress[episodeKey(e.id)]?.takeIf { !it.finished }?.positionMs ?: 0) }
    }

    /** "Mark season watched": each of [episodes] counts as watched, in order, so the next one comes after the last. */
    suspend fun markWatched(p: PlaylistEntity, s: SeriesEntity, episodes: List<XtreamEpisode>, now: Long = System.currentTimeMillis()) {
        episodes.sortedWith(compareBy({ it.season }, { it.episode })).forEachIndexed { i, e ->
            val play = episodePlay(p, s.seriesId, s.name, e, s.cover, 0)
            db.vod().saveProgress(WatchProgressEntity(p.id, play.itemKey, play.title, play.poster, 0, (e.durationSec ?: 0) * 1000L, now + i, s.seriesId, true))
        }
    }

    /** "Mark unwatched": takes [episodes] off the watched list (and forgets where the viewer stopped in them). */
    suspend fun markUnwatched(p: PlaylistEntity, episodes: List<XtreamEpisode>) {
        // In parts: Android 9's SQLite takes at most 999 values in one query.
        episodes.map { episodeKey(it.id) }.chunked(900).forEach { db.vod().deleteProgress(p.id, it) }
    }

    /** A film "Mark unwatched": not watched any more, nor stopped anywhere. */
    suspend fun forgetProgress(playlistId: Long, itemKey: String) = db.vod().deleteProgress(playlistId, listOf(itemKey))

    /** What "Watch now" plays for a series: where the viewer stopped, the episode after a finished one, or the first. */
    suspend fun seriesPlay(p: PlaylistEntity, s: app.dayiplayer.data.db.SeriesEntity): VodPlay? {
        val info = seriesInfo(p, s.seriesId)
        val episodes = info.episodes.sortedWith(compareBy({ it.season }, { it.episode }))
        if (episodes.isEmpty()) return null
        val last = db.vod().lastProgressOfSeries(p.id, s.seriesId)
        val i = last?.let { l -> episodes.indexOfFirst { episodeKey(it.id) == l.itemKey } } ?: -1
        val there = simkl.first()?.let { point(it, s, info, last) }
        val (episode, at) = when {
            there != null -> (there.episode ?: episodes.first()) to there.atMs
            last == null || i < 0 -> episodes.first() to 0L
            !last.finished -> episodes[i] to last.positionMs
            else -> (episodes.getOrNull(i + 1) ?: episodes[i]) to 0L
        }
        return episodePlay(p, s.seriesId, s.name, episode, s.cover, at)
    }

    /** Where [series] goes on by Simkl; it is found there the way its page tells Simkl about it: by the TMDB number, else by name and year. */
    private suspend fun point(state: TrackerState, series: SeriesEntity, info: XtreamSeriesInfo, last: WatchProgressEntity?): SimklPoint? {
        val tmdb = db.vod().match(series.playlistId, seriesKey(series.seriesId)).first()?.takeIf { it > 0 } ?: info.details.tmdbId
        val name = sentTitle(series.name, info.details.originalName, tmdb)
        val year = series.year?.take(4)?.toIntOrNull() ?: info.details.year?.take(4)?.toIntOrNull() ?: TitleCleaner.year(series.name)
        val seenAt = state.seen.filter { it.media.show && it.media.matches(name, year, tmdb, null) }.maxOfOrNull { it.at } ?: 0
        return simklPoint(info.episodes, last, state.episodesWatched(name, year, tmdb, null), seenAt, state.pausedAt(true, name, year, tmdb, null))
    }

    /*
     * Simkl drops a pause after 7 days on a free account (30 PRO, 90 VIP). One that was seen is kept as this device's
     * own progress, so it stays, and goes on to the viewer's other devices with sync and backup. The copy is dated
     * SAME_VIEWING_MS early: it isn't a viewing here, so a pause made there any time later still replaces it.
     */
    private suspend fun keepPause(there: SimklPoint, play: VodPlay) {
        val length = (there.episode?.durationSec ?: 0) * 1000L
        if (there.paused) saveProgress(play, there.atMs, length, there.at - SAME_VIEWING_MS)
    }

    /**
     * A film's card after Simkl: [p] as it is, moved to where it was paused elsewhere since, or null when it was
     * watched to the end there since.
     */
    private suspend fun filmElsewhere(state: TrackerState, p: WatchProgressEntity): WatchProgressEntity? {
        if (state.seen.none { !it.media.show && watchedSince(it.at, p) } && state.paused.none { !it.media.show && watchedSince(it.at, p) }) return p
        val streamId = p.itemKey.removePrefix("movie:").toLongOrNull() ?: return p
        val movie = db.vod().movie(p.playlistId, streamId) ?: return p
        val playlist = db.playlists().get(p.playlistId) ?: return p
        // Only what is already here: the row mustn't ask the provider about every film.
        val own = runCatching { movieDetails(playlist, streamId, offline = true) }.getOrNull()
        val tmdb = db.vod().match(p.playlistId, p.itemKey).first()?.takeIf { it > 0 } ?: own?.tmdbId
        val name = sentTitle(movie.name, own?.originalName, tmdb)
        val year = own?.year?.take(4)?.toIntOrNull() ?: TitleCleaner.year(movie.name)
        val seenAt = state.seen.filter { !it.media.show && it.media.matches(name, year, tmdb, null) }.maxOfOrNull { it.at } ?: 0
        val paused = state.pausedAt(false, name, year, tmdb, null)?.takeIf { it.at >= seenAt && watchedSince(it.at, p) }
        return when {
            paused != null -> {
                val length = p.durationMs.takeIf { it > 1 } ?: ((own?.durationSec ?: 0) * 1000L)
                if (length <= 0) p
                else p.copy(positionMs = (length * paused.percent / 100).toLong(), durationMs = length, updatedAt = paused.at - SAME_VIEWING_MS, finished = false)
                    .also { db.vod().saveProgress(it) }
            }
            watchedSince(seenAt, p) -> null
            else -> p
        }
    }

    /** [series]' episodes for Continue watching, asked once per change in a run; null when the provider can't be reached. */
    private suspend fun episodesForSimkl(p: PlaylistEntity, series: SeriesEntity): XtreamSeriesInfo? = nextUpLock.withLock {
        val key = "${p.id}:${series.seriesId}:${series.lastModified}:${libraryCreds(p).hashCode()}:${p.userAgent}"
        infoFound[key] ?: runCatching { seriesInfo(p, series.seriesId, quick) }.getOrNull()?.also { infoFound[key] = it }
    }

    private val infoFound = java.util.concurrent.ConcurrentHashMap<String, XtreamSeriesInfo>()

    /** The series of [playlistId] that Simkl's [show] is: the one the viewer matched with it, else by name and year. */
    private suspend fun seriesOf(playlistId: Long, show: Media): SeriesEntity? =
        matchedId(playlistId, "series:", show.tmdb)?.let { db.vod().shownSeries(playlistId, it) }
            ?: db.vod().seriesNamedLike(listOf(playlistId), SearchText.glob(show.title))
                .firstOrNull { show.matches(it.name, it.year?.take(4)?.toIntOrNull(), null, null) }

    private suspend fun filmOf(playlistId: Long, film: Media): MovieEntity? =
        matchedId(playlistId, "movie:", film.tmdb)?.let { db.vod().shownMovie(playlistId, it) }
            ?: db.vod().moviesNamedLike(listOf(playlistId), SearchText.glob(film.title))
                .firstOrNull { film.matches(it.name, TitleCleaner.year(it.name), null, null) }

    /** What the viewer matched with TMDB number [tmdb] by hand. */
    private suspend fun matchedId(playlistId: Long, kind: String, tmdb: Long?): Long? = tmdb?.let {
        db.vod().marks(playlistId, MATCH).first().firstOrNull { m -> m.addedAt == tmdb && m.itemKey.startsWith(kind) }?.itemKey?.removePrefix(kind)?.toLongOrNull()
    }

    /** A title watched or paused on Simkl; [at] when it last was. */
    private class Followed(val media: Media, val at: Long)

    /**
     * Cards for what Simkl has and this device has no card for: series being watched there (the next episode, when
     * the playlist has one; a newly added one brings its series to the front) and films and episodes paused there.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun followed(lists: List<Long>, now: Long, early: Boolean): Flow<List<Resume>> {
        var last = emptyList<Resume>()
        val rows = combine(lists.map { watched(it, now - NEXT_UP_MS) }) { each -> each.flatMap { it } }
        return combine(rows, simkl) { r, s -> r to s }.transformLatest { (rows, state) ->
            if (state == null) {
                last = emptyList()
                emit(last)
                return@transformLatest
            }
            val here = rows.mapTo(HashSet()) { p -> p.playlistId to (p.seriesId?.let { seriesKey(it) } ?: p.itemKey) }
            // The cards found last time stay while they are looked up again.
            if (early) emit(last.filterNot { r -> (r.progress.playlistId to (r.progress.seriesId?.let { seriesKey(it) } ?: r.progress.itemKey)) in here })
            val titles = (state.seen.filter { it.media.show && it.watching }.map { Followed(it.media, it.at) } + state.paused.map { Followed(it.media, it.at) })
                .sortedByDescending { it.at }.distinctBy { listOf(it.media.show, it.media.tmdb ?: it.media.imdb ?: it.media.title) }.take(FOLLOWED_TITLES)
            val found = ArrayList<Pair<Long, suspend () -> Resume?>>() // when it goes in the row → its card
            val taken = HashSet<Pair<Long, String>>()
            for (t in titles) {
                if (t.media.show) {
                    val copies = lists.mapNotNull { seriesOf(it, t.media) }
                    val series = copies.firstOrNull() ?: continue
                    val keys = copies.map { it.playlistId to seriesKey(it.seriesId) }
                    if (keys.any { it in here } || !taken.add(keys.first()) || removedSince(keys, t.at)) continue
                    val sortAt = maxOf(t.at, series.lastModified ?: 0)
                    found += sortAt to suspend { seriesCard(state, t.media, series, sortAt) }
                } else {
                    val copies = lists.mapNotNull { filmOf(it, t.media) }
                    val movie = copies.firstOrNull() ?: continue
                    val keys = copies.map { it.playlistId to movieKey(it.streamId) }
                    if (keys.any { it in here } || !taken.add(keys.first()) || removedSince(keys, t.at)) continue
                    found += t.at to suspend { filmCard(state, t.media, movie) }
                }
            }
            last = found.sortedByDescending { it.first }.take(NEXT_UP_LOOKUPS).mapNotNull { it.second() }
            emit(last)
        }
    }

    /** Taken off the row ([keys]: the title in each playlist that has it): gone until watched again. */
    private suspend fun removedSince(keys: List<Pair<Long, String>>, at: Long) =
        keys.any { (pid, key) -> db.vod().marks(pid, REMOVED_FROM_RESUME).first().any { it.itemKey == key && it.addedAt >= at } }

    private suspend fun seriesCard(state: TrackerState, show: Media, series: SeriesEntity, sortAt: Long): Resume? {
        val p = db.playlists().get(series.playlistId) ?: return null
        val info = episodesForSimkl(p, series) ?: return null
        val episodes = info.episodes.sortedWith(compareBy({ it.season }, { it.episode }))
        val mine = db.vod().lastProgressOfSeries(p.id, series.seriesId)
        val watched = state.episodesWatched(show.title, show.year, show.tmdb, show.imdb)
        val seenAt = state.seen.filter { it.media.show && it.media.matches(show.title, show.year, show.tmdb, show.imdb) }.maxOfOrNull { it.at } ?: 0
        val there = simklPoint(episodes, mine, watched, seenAt, state.pausedAt(true, show.title, show.year, show.tmdb, show.imdb))
        // Nothing newer there: after this device's last one (finished long ago).
        val e = if (there != null) there.episode ?: return null
        else episodes.getOrNull(episodes.indexOfFirst { episodeKey(it.id) == mine?.itemKey }.let { if (it < 0) episodes.size else it + 1 }) ?: return null
        val play = playFrom(p, series, e).copy(startAtMs = there?.atMs ?: 0)
        if (there != null) keepPause(there, play)
        return Resume(WatchProgressEntity(p.id, play.itemKey, play.title, series.cover, 0, 0, sortAt, series.seriesId, true), play)
    }

    /** A film paused elsewhere and never played here. */
    private suspend fun filmCard(state: TrackerState, film: Media, movie: MovieEntity): Resume? {
        val paused = state.pausedAt(false, film.title, film.year, film.tmdb, film.imdb) ?: return null
        val seenAt = state.seen.filter { !it.media.show && it.media.matches(film.title, film.year, film.tmdb, film.imdb) }.maxOfOrNull { it.at } ?: 0
        if (paused.at < seenAt) return null
        // Finished here since: this device knows best.
        val mine = db.vod().progress(movie.playlistId, movieKey(movie.streamId))
        if (!watchedSince(paused.at, mine)) return null
        val p = db.playlists().get(movie.playlistId) ?: return null
        val length = (runCatching { movieDetails(p, movie.streamId) }.getOrNull()?.durationSec ?: 0) * 1000L
        if (length <= 0) return null
        val row = WatchProgressEntity(p.id, movieKey(movie.streamId), movie.name, movie.poster, (length * paused.percent / 100).toLong(), length, paused.at - SAME_VIEWING_MS, null, false)
        db.vod().saveProgress(row)
        return Resume(row)
    }

    /** The rows Continue watching is made from (here and on the home screen), without films and series for adults while those are hidden. */
    fun watched(playlistId: Long, finishedSince: Long): Flow<List<WatchProgressEntity>> =
        db.vod().continueWatching(playlistId, finishedSince).map { rows ->
            val hidden = db.vod().hiddenAdultWatched(playlistId).toHashSet()
            if (hidden.isEmpty()) rows else rows.filterNot { it.itemKey in hidden }
        }

    /** [continueWatching] of several playlists, the latest first. */
    fun continueWatching(lists: List<Long>, early: Boolean = true, now: Long = System.currentTimeMillis()): Flow<List<Resume>> =
        if (lists.isEmpty()) flowOf(emptyList())
        else combine(lists.map { resumeCards(it, now, early) } + followed(lists, now, early)) { each ->
            each.flatMap { it }.sortedByDescending { it.progress.updatedAt }.take(RESUME_CARDS)
        }

    fun continueWatching(playlistId: Long, now: Long = System.currentTimeMillis(), early: Boolean = true): Flow<List<Resume>> =
        continueWatching(listOf(playlistId), early, now)

    /**
     * The cards for what was watched here: a series whose latest episode was finished offers the next one (none: no
     * card; the provider not answering: a card that opens the series). With [early], what is known at once (titles in
     * progress, next episodes found before, also before a restart) shows first, the rest once looked up. With Simkl
     * connected, what was watched elsewhere since then moves a series on and takes a finished film off.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun resumeCards(playlistId: Long, now: Long, early: Boolean): Flow<List<Resume>> =
        combine(watched(playlistId, now - NEXT_UP_MS), simkl) { rows, state -> rows to state }.transformLatest { (rows, state) ->
            val next = HashMap<String, VodPlay?>() // itemKey → the episode after it, once known
            val unknown = HashSet<String>() // the provider didn't answer: the card opens the series
            val movedAt = HashMap<String, Long>() // itemKey → when Simkl saw its series go further
            val films = HashMap<String, WatchProgressEntity?>() // itemKey → the film's card after Simkl; null: none
            fun cards() = rows.mapNotNull { p ->
                val at = movedAt[p.itemKey]
                when {
                    p.itemKey in films -> films[p.itemKey]?.let { Resume(it) }
                    at != null -> next[p.itemKey]?.let { Resume(p.copy(positionMs = 0, updatedAt = at, finished = true), it) }
                    !p.finished || p.itemKey in unknown -> Resume(p)
                    else -> next[p.itemKey]?.let { Resume(p, it) }
                }
            }.sortedByDescending { it.progress.updatedAt }.take(RESUME_CARDS)
            if (state != null) for (p in rows) if (p.seriesId == null && !p.finished) films[p.itemKey] = filmElsewhere(state, p)
            // Series Simkl may have gone further in than this device.
            val elsewhere = if (state == null) emptyList() else
                rows.filter { p -> p.seriesId != null && (state.seen.any { it.media.show && watchedSince(it.at, p) } || state.paused.any { it.media.show && watchedSince(it.at, p) }) }.take(NEXT_UP_LOOKUPS)
            val asks = rows.filter { it.finished }.take(NEXT_UP_LOOKUPS).mapNotNull { nextUpAsk(it) }
            for (a in asks) savedNextUp(a)?.let { next[a.itemKey] = it.episode?.let { e -> playFrom(a.playlist, a.series, e) } }
            if (early && (elsewhere.isNotEmpty() || asks.any { it.itemKey !in next })) emit(cards())
            for (p in elsewhere) {
                val playlist = db.playlists().get(p.playlistId) ?: continue
                val series = db.vod().seriesItem(p.playlistId, p.seriesId ?: continue) ?: continue
                val info = episodesForSimkl(playlist, series) ?: continue
                val there = point(state ?: continue, series, info, p) ?: continue
                val e = there.episode
                // Still the one stopped in here, at the same place: the card stays as it is.
                if (e != null && !p.finished && episodeKey(e.id) == p.itemKey && there.atMs == p.positionMs) continue
                next[p.itemKey] = e?.let { playFrom(playlist, series, it).copy(startAtMs = there.atMs) }
                next[p.itemKey]?.let { keepPause(there, it) }
                movedAt[p.itemKey] = there.at
            }
            for (a in asks.filter { it.itemKey !in next }) {
                val found = nextUp(a)
                if (found == null) unknown += a.itemKey else next[a.itemKey] = found.episode?.let { playFrom(a.playlist, a.series, it) }
            }
            emit(cards())
        }

    // Xtream panels ban addresses that flood them: one series at a time, cut short, asked again only once the series changes.
    private val nextUpLock = Mutex()
    private val quick = http.newBuilder().callTimeout(5, TimeUnit.SECONDS).build()

    /** The episode after a finished one; null [episode]: it was the last. */
    private class NextUp(val episode: XtreamEpisode?)

    private class NextUpAsk(val playlist: PlaylistEntity, val series: SeriesEntity, val itemKey: String, val key: String, val watchedAt: Long)

    /** This run's answers; the database keeps those of the [NEXT_UP_KEPT] series watched last. */
    private val nextUpFound = java.util.concurrent.ConcurrentHashMap<String, NextUp>()

    /** What looking up the episode after the finished [p] needs; null when its series is gone. */
    private suspend fun nextUpAsk(p: WatchProgressEntity): NextUpAsk? {
        val playlist = db.playlists().get(p.playlistId) ?: return null
        val series = db.vod().seriesItem(p.playlistId, p.seriesId ?: return null) ?: return null
        // A new login or user agent changes the links: asked again.
        val key = "${p.playlistId}:${series.seriesId}:${p.itemKey}:${series.lastModified}:${libraryCreds(playlist).hashCode()}:${playlist.userAgent}"
        return NextUpAsk(playlist, series, p.itemKey, key, p.updatedAt)
    }

    /** The episode after [a]'s, remembered; null when the provider can't be reached (asked again later). */
    private suspend fun nextUp(a: NextUpAsk): NextUp? = nextUpLock.withLock {
        savedNextUp(a)?.let { return it }
        val e = runCatching { episodeAfter(a.playlist, a.series.seriesId, a.itemKey, quick) }.getOrElse { return null }
        val json = e?.let {
            org.json.JSONObject().put("id", it.id).put("season", it.season).put("episode", it.episode).put("title", it.title)
                .put("ext", it.extension).put("image", it.image).toString()
        }.orEmpty()
        nextUpFound[a.key] = NextUp(e)
        // "The last one" from a provider that doesn't say when it adds episodes: asked again in the next run.
        if (e == null && a.series.lastModified == null) return NextUp(null)
        // fetchedAt holds when the episode was watched: the series watched last stay.
        db.withTransaction {
            db.vod().cache(app.dayiplayer.data.db.MetaCacheEntity(NEXT_UP, a.key, json, a.watchedAt))
            db.vod().keepNewest(NEXT_UP, NEXT_UP_KEPT)
        }
        NextUp(e)
    }

    /** What [nextUp] found for [a] before; null: not asked yet. */
    private suspend fun savedNextUp(a: NextUpAsk): NextUp? {
        nextUpFound[a.key]?.let { return it }
        val json = db.vod().cached(NEXT_UP, a.key)?.json ?: return null
        if (json.isEmpty()) return NextUp(null)
        return runCatching {
            val o = org.json.JSONObject(json)
            NextUp(XtreamEpisode(o.getLong("id"), o.getInt("season"), o.getInt("episode"), o.getString("title"), o.getString("ext"), null, o.optString("image").ifEmpty { null }, null))
        }.getOrNull()
    }

    /** Takes a card off Continue watching (a series: all its episodes) until the viewer watches it again. */
    suspend fun removeFromContinueWatching(p: WatchProgressEntity, now: Long = System.currentTimeMillis()) =
        db.vod().addMark(VodMarkEntity(p.playlistId, p.seriesId?.let { seriesKey(it) } ?: p.itemKey, REMOVED_FROM_RESUME, now))

    /** The TMDB titles (Top 10, recommendations, a person's films, a watchlist) that this playlist has, in their order. */
    suspend fun findInLibrary(playlistId: Long, titles: List<TmdbTitle>, limit: Int = 40): List<Any> = findInLibrary(listOf(playlistId), titles, limit)

    /** [enough]: stops once this many are found (each name looked up is a search through every film or series). */
    suspend fun findInLibrary(lists: List<Long>, titles: List<TmdbTitle>, limit: Int = 40, enough: Int = Int.MAX_VALUE): List<Any> {
        fun yearFits(a: Int?, b: Int?) = a == null || b == null || abs(a - b) <= 1
        val found = LinkedHashMap<String, Any>()
        // A title comes once for each name it goes by: found under one, the others aren't looked up.
        val done = HashSet<Pair<Kind, Long>>()
        for (t in titles.take(limit)) {
            if (found.size >= enough) break
            if ((t.kind to t.id) in done) continue
            when (t.kind) {
                Kind.MOVIE -> db.vod().moviesNamedLike(lists, SearchText.glob(t.title))
                    .firstOrNull { TitleCleaner.same(it.name, t.title) && yearFits(TitleCleaner.year(it.name), t.year) }
                    ?.let { found.getOrPut("m${it.playlistId}:${it.streamId}") { it }; done += t.kind to t.id }
                Kind.TV -> db.vod().seriesNamedLike(lists, SearchText.glob(t.title))
                    .firstOrNull { TitleCleaner.same(it.name, t.title) && yearFits(it.year?.toIntOrNull() ?: TitleCleaner.year(it.name), t.year) }
                    ?.let { found.getOrPut("s${it.playlistId}:${it.seriesId}") { it }; done += t.kind to t.id }
            }
        }
        return found.values.toList()
    }

    /** What a home page row from TMDB showed last, kept so that it is there at once when the app is opened again. */
    suspend fun saveHomeRow(lists: List<Long>, section: String, items: List<Any>) {
        val array = org.json.JSONArray()
        for (item in items) {
            val (series, playlist, id, name) = when (item) {
                is MovieEntity -> Saved(false, item.playlistId, item.streamId, item.name)
                is SeriesEntity -> Saved(true, item.playlistId, item.seriesId, item.name)
                else -> continue
            }
            array.put(org.json.JSONArray().put(series).put(playlist).put(id).put(name))
        }
        db.vod().cache(app.dayiplayer.data.db.MetaCacheEntity(HOME_ROW, homeRowKey(lists, section), array.toString(), System.currentTimeMillis()))
    }

    /** [saveHomeRow]'s titles that these playlists still show (not gone, hidden or for adults). */
    suspend fun savedHomeRow(lists: List<Long>, section: String): List<Any> {
        val json = db.vod().cached(HOME_ROW, homeRowKey(lists, section))?.json ?: return emptyList()
        val array = runCatching { org.json.JSONArray(json) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val row = array.optJSONArray(i) ?: return@mapNotNull null
            val playlist = row.optLong(1)
            val id = row.optLong(2)
            // The name too: a library update may give an id to another title.
            if (row.optBoolean(0)) db.vod().shownSeries(playlist, id)?.takeIf { it.name == row.optString(3) }
            else db.vod().shownMovie(playlist, id)?.takeIf { it.name == row.optString(3) }
        }
    }

    private data class Saved(val series: Boolean, val playlist: Long, val id: Long, val name: String)

    private fun homeRowKey(lists: List<Long>, section: String) = "$section|${lists.joinToString(",")}"

    // --- My list and favorites ([kind] MY_LIST or FAVORITE)
    fun isMarked(playlistId: Long, itemKey: String, kind: Int) = db.vod().isMarked(playlistId, itemKey, kind)
    fun marks(playlistId: Long, kind: Int) = db.vod().marks(playlistId, kind)
    suspend fun toggleMark(playlistId: Long, itemKey: String, kind: Int) {
        val on = !db.vod().isMarked(playlistId, itemKey, kind).first()
        if (!on) db.vod().removeMark(playlistId, itemKey, kind)
        else db.vod().addMark(VodMarkEntity(playlistId, itemKey, kind, System.currentTimeMillis()))
        if (kind != MY_LIST) return
        // My list keeps a series' episodes and a film's details in the database (the My list tab asks no provider).
        val seriesId = itemKey.removePrefix("series:").takeIf { it != itemKey }?.toLongOrNull()
        val streamId = itemKey.removePrefix("movie:").takeIf { it != itemKey }?.toLongOrNull()
        if (!on) { seriesId?.let { db.vod().uncache(SERIES_INFO, "$playlistId|$it|") }; return }
        val p = db.playlists().get(playlistId) ?: return
        if (p.type == PlaylistType.STALKER) return // a portal's aren't kept
        if (seriesId != null) runCatching { seriesInfo(p, seriesId) }
        // Kept for when the provider is away; a provider that doesn't answer now mustn't undo the mark or close Dayi Player.
        if (streamId != null) runCatching { movieDetails(p, streamId) }
    }

    /**
     * Takes a title off My list or Favorites ([kind]) in every one of its [copies] (playlist, item key), or marks the
     * one the viewer is at: with copies shown as one, a mark on any of them is the title's mark.
     */
    suspend fun toggleMark(playlistId: Long, itemKey: String, kind: Int, copies: List<Pair<Long, String>>) {
        val marked = copies.filter { db.vod().isMarked(it.first, it.second, kind).first() }
        if (marked.isEmpty()) toggleMark(playlistId, itemKey, kind) else marked.forEach { toggleMark(it.first, it.second, kind) }
    }

    // --- A title matched by hand ("Match" on its page): its TMDB number, for the details and for Simkl
    fun match(playlistId: Long, titleKey: String): Flow<Long?> = db.vod().match(playlistId, titleKey)
    /** null: automatic again. */
    suspend fun setMatch(playlistId: Long, titleKey: String, tmdbId: Long?) {
        if (tmdbId == null) db.vod().removeMark(playlistId, titleKey, MATCH)
        else db.vod().addMark(VodMarkEntity(playlistId, titleKey, MATCH, tmdbId))
    }

    // --- Groups the viewer hid: gone from the rows, the grid and search; My list, Favorites and Continue watching keep their titles
    fun groups(playlistId: Long, series: Boolean) = if (series) db.vod().seriesGroups(playlistId) else db.vod().movieGroups(playlistId)
    suspend fun setGroupsHidden(playlistId: Long, series: Boolean, names: List<String?>, hidden: Boolean, now: Long = System.currentTimeMillis()) =
        db.withTransaction {
            for (name in names) {
                val key = groupKey(series, name)
                if (hidden) db.vod().addMark(VodMarkEntity(playlistId, key, HIDDEN_GROUP, now)) else db.vod().removeMark(playlistId, key, HIDDEN_GROUP)
            }
        }

    /** Groups in the viewer's order (Manage groups → Reorder groups); a group the provider adds later goes last. */
    suspend fun reorderGroups(playlistId: Long, series: Boolean, ordered: List<String?>) = db.withTransaction {
        ordered.forEachIndexed { i, name -> db.vod().addMark(VodMarkEntity(playlistId, groupKey(series, name), GROUP_POSITION, i.toLong())) }
    }
    suspend fun resetGroupOrder(playlistId: Long, series: Boolean) = db.vod().removeMarks(playlistId, GROUP_POSITION, groupKey(series, ""))
    private fun groupKey(series: Boolean, name: String?) = (if (series) "scat:" else "mcat:") + name.orEmpty()

    // --- What Dayi Player remembers per film or series
    suspend fun pref(playlistId: Long, titleKey: String): TitlePrefEntity? = db.vod().pref(playlistId, titleKey)
    suspend fun updatePref(playlistId: Long, titleKey: String, change: (TitlePrefEntity) -> TitlePrefEntity) =
        db.vod().savePref(change(db.vod().pref(playlistId, titleKey) ?: TitlePrefEntity(playlistId, titleKey)))
    /** The series' page was opened: what was new until now has been seen. */
    suspend fun markSeen(playlistId: Long, seriesId: Long) = updatePref(playlistId, seriesKey(seriesId)) { it.copy(seenAt = System.currentTimeMillis()) }

    /** Saves where playback is; near the end counts as watched (it then starts from the beginning again). */
    suspend fun saveProgress(item: VodPlay, positionMs: Long, durationMs: Long, now: Long = System.currentTimeMillis()) {
        if (durationMs <= 0 || positionMs <= 0) return // left before it started: where it stopped last time stays
        val finished = positionMs >= durationMs * 95 / 100 || (durationMs > 20 * 60_000L && positionMs >= durationMs - FINISHED_MARGIN_MS)
        db.vod().saveProgress(
            WatchProgressEntity(item.playlistId, item.itemKey, item.title, item.poster, if (finished) 0 else positionMs, durationMs, now, item.seriesId, finished),
        )
    }

    /**
     * D#176: [playlistId]'s films and series that [person] played in or directed (TMDB's credits matched by title), as the
     * search lists them (hidden groups and hidden adult titles stay out).
     */
    suspend fun titlesWith(playlistId: Long, person: app.dayiplayer.core.meta.TmdbPerson): List<Any> = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val credits = person.credits.take(MAX_CREDITS)
        // Only the names the credits ask about are kept, read a page at a time: big lists don't fit in memory at once.
        fun matches(kind: Kind, page: (Long, Int) -> List<app.dayiplayer.data.db.TitleName>): Map<String, app.dayiplayer.data.db.TitleName> {
            val wanted = credits.filter { it.kind == kind }.mapTo(HashSet()) { TitleCleaner.matchKey(it.title) }
            val out = HashMap<String, app.dayiplayer.data.db.TitleName>()
            var after = Long.MIN_VALUE
            while (wanted.isNotEmpty()) {
                val rows = page(after, ADULT_PAGE)
                for (r in rows) TitleCleaner.matchKey(r.name).let { if (it in wanted) out.getOrPut(it) { r } }
                if (rows.size < ADULT_PAGE) break
                after = rows.last().id
            }
            return out
        }
        val movies = matches(Kind.MOVIE) { after, n -> db.vod().movieNamesBlocking(playlistId, after, n) }
        val series = matches(Kind.TV) { after, n -> db.vod().seriesNamesBlocking(playlistId, after, n) }
        val found = ArrayList<Any>()
        for (credit in credits) {
            val match = (if (credit.kind == Kind.MOVIE) movies else series)[TitleCleaner.matchKey(credit.title)] ?: continue
            val visible: Any? = if (credit.kind == Kind.MOVIE) db.vod().findMovies(playlistId, match.name, 5).firstOrNull { it.streamId == match.id }
                else db.vod().findSeries(playlistId, match.name, 5).firstOrNull { it.seriesId == match.id }
            visible?.let(found::add)
        }
        found.distinct()
    }

    /**
     * Parental control's "Hide adult films and series", as the film and series lists read it: a row of its own.
     * Turned on, what the names show is marked at once; the provider's own marks come with each library update.
     */
    suspend fun hideAdult(on: Boolean) {
        if (!on) return db.vod().removeMark(0, ADULT_HIDDEN_KEY, ADULT)
        withContext(Dispatchers.IO) { db.playlists().all().forEach { markAdult(db, it.id, null, null, System.currentTimeMillis()) } }
        db.vod().addMark(VodMarkEntity(0, ADULT_HIDDEN_KEY, ADULT, 0))
    }

    companion object {
        /**
         * Marks the films, series and groups for adults of [playlistId]: the ones the provider marks ([flaggedMovies],
         * [flaggedSeries]; null, when that list didn't load, keeps the marks there are) and the ones whose names say so
         * ([app.dayiplayer.core.match.Adult]). Written at each library update whatever the setting, so turning it on hides them at once.
         */
        fun markAdult(db: DayiPlayerDatabase, playlistId: Long, flaggedMovies: Set<Long>?, flaggedSeries: Set<Long>?, stamp: Long) {
            fun scan(title: String, group: String, flagged: Set<Long>?, page: (Long, Int) -> List<app.dayiplayer.data.db.TitleName>) {
                val marks = ArrayList<VodMarkEntity>()
                val groups = HashSet<String>()
                var after = Long.MIN_VALUE
                while (true) {
                    val rows = page(after, ADULT_PAGE)
                    for (r in rows) {
                        r.category?.let { if (groups.add(it) && app.dayiplayer.core.match.Adult.group(it)) marks += VodMarkEntity(playlistId, group + it, ADULT, stamp) }
                        if ((flagged != null && r.id in flagged) || app.dayiplayer.core.match.Adult.title(r.name)) marks += VodMarkEntity(playlistId, title + r.id, ADULT, stamp)
                    }
                    if (rows.size < ADULT_PAGE) break
                    after = rows.last().id
                }
                db.runInTransaction {
                    if (flagged != null) db.vod().clearAdultBlocking(playlistId, title, group)
                    if (marks.isNotEmpty()) db.vod().addMarksBlocking(marks)
                }
            }
            scan("movie:", "mcat:", flaggedMovies) { after, n -> db.vod().movieNamesBlocking(playlistId, after, n) }
            scan("series:", "scat:", flaggedSeries) { after, n -> db.vod().seriesNamesBlocking(playlistId, after, n) }
        }

        private const val ADULT_PAGE = 5_000

        const val SERIES_INFO = "xtream_series_info"
        private const val SERIES_INFO_UNDATED_MS = 24 * 3_600_000L
        private const val SERIES_INFO_MAX = 1_000_000
        const val VOD_INFO = "xtream_vod_info"
        private const val FILM_GENRE_PAUSE_MS = 1_500L
        private const val VOD_INFO_MS = 7 * 24 * 3_600_000L

        /** A title or group for adults (see [VodMarkEntity]); also the "hide them" switch, on playlist 0. */
        const val ADULT = 5
        /** A person's credits looked at in their library (D#176): enough for the busiest actors. */
        private const val MAX_CREDITS = 150
        const val ADULT_HIDDEN_KEY = "adult:hidden"
        private const val FINISHED_MARGIN_MS = 3 * 60_000L
        /** shortcut: a finished series offers its next episode for 60 days, however often the viewer watches; make it a setting if asked. */
        private const val NEXT_UP_MS = 60 * 24 * 3_600_000L
        private const val NEXT_UP_LOOKUPS = 10
        private const val RESUME_CARDS = 30 // the query reads 40: finished series without a next episode leave room
        const val NEXT_UP = "next_up"
        private const val HOME_ROW = "tmdb_home_row"
        private const val NEXT_UP_KEPT = 5
        private const val FOLLOWED_TITLES = 40 // Simkl's series being watched that are looked for in the playlists
        fun movieKey(streamId: Long) = "movie:$streamId"
        fun episodeKey(episodeId: Long) = "episode:$episodeId"
        fun seriesKey(seriesId: Long) = "series:$seriesId"
        /** Episodes share their series' memory (sound, subtitles, intro). */
        fun titleKey(item: VodPlay) = item.seriesId?.let { seriesKey(it) } ?: item.itemKey
        const val MY_LIST = 0
        const val FAVORITE = 1
        const val HIDDEN_GROUP = 2
        const val REMOVED_FROM_RESUME = 3
        const val GROUP_POSITION = 4
        /** See [setMatch]. */
        const val MATCH = 6

        fun creds(p: PlaylistEntity) = requireNotNull(libraryCreds(p))

        /**
         * The Xtream login behind Movies & Series: the account's, or the one in an Xtream panel's M3U link
         * (…/get.php?username=…&password=…; that playlist stays M3U). Null when the playlist has none.
         */
        fun libraryCreds(p: PlaylistEntity): XtreamCredentials? = when (p.type) {
            PlaylistType.XTREAM -> XtreamCredentials(
                XtreamUrls.normalizeServer(requireNotNull(p.xtreamServer)), requireNotNull(p.xtreamUser), requireNotNull(p.xtreamPass),
            )
            PlaylistType.M3U_URL -> p.url?.let(::xtreamCredentialsFromM3uUrl)
            PlaylistType.M3U_FILE, PlaylistType.STALKER -> null
        }
    }
}
