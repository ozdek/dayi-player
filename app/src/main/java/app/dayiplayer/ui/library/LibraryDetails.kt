package app.dayiplayer.ui.library

import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.height
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.graphicsLayer
import app.dayiplayer.ui.behindTopBar
import app.dayiplayer.ui.TopBarState
import app.dayiplayer.ui.ReturnTo
import app.dayiplayer.ui.components.BalancedRow
import app.dayiplayer.ui.components.roomForFocus
import app.dayiplayer.ui.components.FocusRoom
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import app.dayiplayer.ui.components.Text
import app.dayiplayer.core.meta.Kind
import app.dayiplayer.data.sentTitle
import app.dayiplayer.data.Tracker
import app.dayiplayer.data.simklPoint
import app.dayiplayer.data.Paused
import app.dayiplayer.data.watchedSince
import app.dayiplayer.core.meta.Ratings
import app.dayiplayer.core.meta.TmdbCast
import app.dayiplayer.core.meta.TmdbDetails
import app.dayiplayer.core.xtream.XtreamDetails
import app.dayiplayer.core.xtream.XtreamEpisode
import app.dayiplayer.core.xtream.XtreamSeriesInfo
import app.dayiplayer.core.meta.TitleCleaner
import app.dayiplayer.data.Follows
import app.dayiplayer.data.LibraryRepository
import app.dayiplayer.data.Media
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.SeriesEntity
import app.dayiplayer.data.db.WatchProgressEntity
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.components.PosterCrop
import app.dayiplayer.ui.components.uprightArtHeight
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.ProgressLine
import app.dayiplayer.ui.components.RemoteImage
import app.dayiplayer.ui.organise.TextInputDialog
import app.dayiplayer.ui.player.clock
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.rememberReturnTo
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import app.dayiplayer.ui.theme.fadeIntoPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

/** A film: backdrop and poster, its facts and story, Play / Resume, Trailer, My list and Favorite, the cast and more like it. */
@Composable
fun MovieDetailsScreen(playlistId: Long, streamId: Long) {
    val sources = rememberSources(series = false, playlistId, streamId) ?: return
    // Another source is another title: everything on the page is loaded for it.
    key(sources.shown.key) { MovieDetails(sources.shown.playlistId, sources.shown.id, sources) }
}

@Composable
private fun MovieDetails(playlistId: Long, streamId: Long, sources: Sources) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val playlist by produceState<PlaylistEntity?>(null, playlistId) { value = graph.playlists.get(playlistId) }
    val movie by produceState<MovieEntity?>(null, playlistId, streamId) { value = graph.db.vod().movie(playlistId, streamId) }
    val details by produceState<XtreamDetails?>(null, playlist) { playlist?.let { value = graph.library.movieDetails(it, streamId) } }
    val key = LibraryRepository.movieKey(streamId)
    val match = handMatch(playlistId, key)
    var matching by remember { mutableStateOf(false) }
    val matchButton = remember { FocusRequester() }
    val progress by remember(playlistId) { graph.library.progressFor(playlistId, listOf(key)) }.collectAsStateWithLifecycle(emptyList())
    val downloads by remember { graph.settings.screenSettings.map { it.downloads } }.collectAsStateWithLifecycle(false)
    val category = movie?.category
    val alike by remember(playlistId, category, movie != null) {
        if (movie == null) kotlinx.coroutines.flow.flowOf(emptyList()) else graph.db.vod().moviesIn(playlistId, category, 21)
    }.collectAsStateWithLifecycle(emptyList())
    val context = LocalContext.current
    val m = movie ?: return
    if (pinFirst(playlistId, series = false, m.category)) return
    val p = playlist ?: return
    val own = details ?: XtreamDetails()
    // Looked up once the provider's details (with the year) are in, so the right film is found.
    val (tmdb, ratings, looked) = onlineInfo(Kind.MOVIE, m.name.takeIf { details != null }, own.lookupYear(), own.tmdbId, own.originalName, match)
    val d = tmdb?.over(own, graph.meta.image(tmdb.backdrop, "w780")) ?: own
    if (ageFirst(tmdb?.certification, looked)) return
    // Simkl: watched elsewhere counts as watched here.
    val year = d.year?.take(4)?.toIntOrNull() ?: TitleCleaner.year(m.name)
    val trackerStates by remember { graph.trackers.states }.collectAsStateWithLifecycle(emptyMap())
    val tmdbId = match?.takeIf { it > 0 } ?: tmdb?.id ?: own.tmdbId
    val sent = sentTitle(m.name, own.originalName, tmdbId)
    val watchedThere by produceState(false, trackerStates, sent, year, tmdbId) {
        value = withContext(Dispatchers.Default) { trackerStates.values.any { it.movieWatched(sent, year, tmdbId, tmdb?.imdbId) } }
    }
    val seen = watchedThere || progress.firstOrNull()?.finished == true
    // Where it was stopped here, or paused elsewhere since (Simkl).
    val here = progress.firstOrNull()
    val pause = trackerStates[Tracker.SIMKL]?.pausedAt(false, sent, year, tmdbId, tmdb?.imdbId)?.takeIf { watchedSince(it.at, here) }
    val length = here?.durationMs?.takeIf { it > 1 } ?: ((d.durationSec ?: 0) * 1000L)
    val stopped = if (pause != null && length > 0) WatchProgressEntity(playlistId, key, m.name, null, (length * pause.percent / 100).toLong(), length, pause.at, null, false)
    else here?.takeIf { !it.finished && it.positionMs > 0 }
    val resumeAt = stopped?.positionMs
    DetailsLayout(
        title = m.name,
        kicker = m.category,
        poster = graph.meta.image(tmdb?.poster, "w500") ?: m.poster,
        backdrop = d.backdrop,
        parts = filmParts(d),
        rating = d.rating ?: m.rating,
        badges = ageBadge(tmdb?.certification) + ratingBadges(ratings, tmdb?.score) + listOfNotNull(if (seen) "details_watched" to t("Watched") else null),
        plot = d.plot,
        director = d.director,
        castNames = d.cast,
        cast = tmdb?.cast.orEmpty(),
        onPerson = { nav.push(Screen.Person(playlistId, it)) },
        watched = stopped?.let { (it.positionMs.toFloat() / it.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f) to tf("%s left", clock(it.durationMs - it.positionMs)) },
        actions = { first ->
            // Phones: Play across the width, in the thumb's reach. TV and tablets: it leads the other buttons.
            val phone = LocalFormFactor.current == FormFactor.PHONE
            val plays = @Composable { share: Modifier ->
                if (resumeAt != null) {
                    ActionButton(tf("Resume from %s", clock(resumeAt)), { nav.push(Screen.VodPlayer(graph.library.moviePlay(p, m, resumeAt))) }, first.then(share), primary = true, tag = "movie_resume", icon = Icons.Rounded.PlayArrow)
                    ActionButton(t("From the start"), { nav.push(Screen.VodPlayer(graph.library.moviePlay(p, m, 0))) }, share, tag = "movie_play", icon = Icons.Rounded.Replay)
                } else {
                    ActionButton(t("Play"), { nav.push(Screen.VodPlayer(graph.library.moviePlay(p, m, 0))) }, first.then(share), primary = true, tag = "movie_play", icon = Icons.Rounded.PlayArrow)
                }
            }
            if (phone) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) { plays(Modifier.weight(1f)) }
            // A portal's link is made at play time (and expires): no download for its films.
            ExtraButtons(playlistId, key, d.trailer, m.name, if (downloads && p.type != app.dayiplayer.data.db.PlaylistType.STALKER) ({ startDownload(context, graph, graph.library.moviePlay(p, m, 0)) }) else null, watched = seen,
                toggleWatched = {
                    val film = Media(sent, year, tmdbId, tmdb?.imdbId)
                    val length = ((d.durationSec ?: 0) * 1000L).coerceAtLeast(1)
                    graph.appScope.launch {
                        if (seen) {
                            graph.library.forgetProgress(playlistId, key)
                            graph.trackers.markUnwatched(listOf(film))
                        } else {
                            graph.library.saveProgress(graph.library.moviePlay(p, m, 0), length, length)
                            graph.trackers.markWatched(listOf(film))
                        }
                    }
                },
                matched = (match ?: 0) > 0, match = { matching = true }, matchButton = matchButton, sources = sources,
                lead = { if (!phone) plays(Modifier) },
            )
        },
        more = alike.filter { it.streamId != streamId }.take(20),
        onMore = { nav.push(if (it is MovieEntity) Screen.MovieDetails(playlistId, it.streamId) else Screen.SeriesDetails(playlistId, (it as SeriesEntity).seriesId)) },
    )
    Matching(matching, matchButton, playlistId, key, m.name, own.originalName, Kind.MOVIE, current = tmdbId, byHand = (match ?: 0) > 0) { matching = false }
    SourcesDialog(sources)
}

/** A title of a locked group (Settings → Parental control; Reddit, WillingObscurity): the PIN first, Cancel goes back. */
@Composable
private fun pinFirst(playlistId: Long, series: Boolean, group: String?): Boolean {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val settings by graph.settings.screenSettings.collectAsStateWithLifecycle<app.dayiplayer.data.AppSettings?>(null)
    val unlocked by graph.player.unlocked.collectAsStateWithLifecycle()
    val s = settings ?: return true
    if (unlocked || !app.dayiplayer.data.Parental.libraryLocked(s, playlistId, series, group)) return false
    app.dayiplayer.ui.components.PinDialog(t("Enter the PIN"), onPin = { pin ->
        app.dayiplayer.data.Parental.matches(s, pin).also { if (it) graph.player.unlock() }
    }, onCancel = { nav.back() })
    return true
}

/** Downloads [play] with the recordings (they list, play and delete it), and says so. */
private fun startDownload(context: android.content.Context, graph: app.dayiplayer.AppGraph, play: app.dayiplayer.data.VodPlay) {
    graph.appScope.launch { app.dayiplayer.data.record.Recordings.download(context, play) }
    android.widget.Toast.makeText(context, tf("Downloading %s. It's in Recordings.", play.title), android.widget.Toast.LENGTH_LONG).show()
}

/** Where a series goes on: the episode stopped in (resume), the one after the last watched, else the first. */
internal data class SeriesStart(val episode: XtreamEpisode, val atMs: Long, val resume: Boolean, val next: Boolean)

internal fun seriesStart(episodes: List<XtreamEpisode>, progress: List<WatchProgressEntity>, simklWatched: Set<Pair<Int, Int>> = emptySet(), simklAt: Long = 0, paused: Paused? = null): SeriesStart? {
    val first = episodes.firstOrNull() ?: return null
    val last = progress.maxByOrNull { it.updatedAt }
    // Simkl saw more since this device did: on from there (nothing left: the first again).
    simklPoint(episodes, last, simklWatched, simklAt, paused)?.let { there ->
        val e = there.episode ?: return SeriesStart(first, 0, resume = false, next = false)
        return SeriesStart(e, there.atMs, resume = there.atMs > 0, next = there.atMs == 0L && e != first)
    }
    if (last == null) return SeriesStart(first, 0, resume = false, next = false)
    val i = episodes.indexOfFirst { LibraryRepository.episodeKey(it.id) == last.itemKey }
    if (i < 0) return SeriesStart(first, 0, resume = false, next = false)
    if (!last.finished && last.positionMs > 0) return SeriesStart(episodes[i], last.positionMs, resume = true, next = false)
    // The last one watched to the end: the next, or (all seen) the first again.
    return episodes.getOrNull(i + 1)?.let { SeriesStart(it, 0, resume = false, next = true) } ?: SeriesStart(first, 0, resume = false, next = false)
}

/** A series: backdrop and poster, its facts, Play (where the viewer goes on), Trailer / My list / Favorite, its seasons and episodes, more like it. */
@Composable
fun SeriesDetailsScreen(playlistId: Long, seriesId: Long) {
    val sources = rememberSources(series = true, playlistId, seriesId) ?: return
    key(sources.shown.key) { SeriesDetails(sources.shown.playlistId, sources.shown.id, sources) }
}

@Composable
private fun SeriesDetails(playlistId: Long, seriesId: Long, sources: Sources) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val playlist by produceState<PlaylistEntity?>(null, playlistId) { value = graph.playlists.get(playlistId) }
    val series by produceState<SeriesEntity?>(null, playlistId, seriesId) { value = graph.db.vod().seriesItem(playlistId, seriesId) }
    var info by remember { mutableStateOf<XtreamSeriesInfo?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(playlist, attempt) {
        val p = playlist ?: return@LaunchedEffect
        failed = false
        // A cancelled load (the page left, or loading again) is not a failure: runCatching took it for one, and a page
        // that loaded twice said "couldn't be loaded" over its episodes.
        try { info = graph.library.seriesInfo(p, seriesId) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("Dayi Player", "Series $seriesId: episodes not loaded", e); failed = true }
    }
    // Opening the page counts as having seen what's new ("New episodes" goes away).
    LaunchedEffect(seriesId) { graph.library.markSeen(playlistId, seriesId); Follows.seen(graph.settings, playlistId, seriesId) }
    val seriesKey = LibraryRepository.seriesKey(seriesId)
    val match = handMatch(playlistId, seriesKey)
    var matching by remember { mutableStateOf(false) }
    val matchButton = remember { FocusRequester() }
    val context = LocalContext.current
    val following by remember(playlistId, seriesId) { graph.settings.screenSettings.map { Follows.following(it, playlistId, seriesId) } }.collectAsStateWithLifecycle(false)
    val askNotifications = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {}
    val episodes = info?.episodes.orEmpty()
    val keys = remember(episodes) { episodes.map { LibraryRepository.episodeKey(it.id) } }
    val progress by remember(playlistId, keys) { graph.library.progressFor(playlistId, keys) }.collectAsStateWithLifecycle(emptyList())
    val seasons = remember(episodes) { episodes.map { it.season }.distinct() }
    val category = series?.category
    val alike by remember(playlistId, category, series != null) {
        if (series == null) kotlinx.coroutines.flow.flowOf(emptyList()) else graph.db.vod().seriesIn(playlistId, category, 21)
    }.collectAsStateWithLifecycle(emptyList())
    val s = series ?: return
    if (pinFirst(playlistId, series = true, s.category)) return
    val p = playlist ?: return
    val provider = s.details(info?.details)
    // Waits for the provider's answer (it may name the TMDB number), so the page isn't looked up twice.
    val (tmdb, ratings, looked) = onlineInfo(Kind.TV, s.name.takeIf { info != null || failed }, provider.lookupYear(), provider.tmdbId, provider.originalName, match)
    val d = tmdb?.over(provider, graph.meta.image(tmdb.backdrop, "w780")) ?: provider
    if (ageFirst(tmdb?.certification, looked)) return
    // Simkl: episodes watched elsewhere count as watched here, and marks made here go there.
    val year = d.year?.take(4)?.toIntOrNull() ?: TitleCleaner.year(s.name)
    val trackers by remember { graph.trackers.connected }.collectAsStateWithLifecycle(emptySet())
    val trackerStates by remember { graph.trackers.states }.collectAsStateWithLifecycle(emptyMap())
    val tmdbId = match?.takeIf { it > 0 } ?: tmdb?.id ?: provider.tmdbId
    val sent = sentTitle(s.name, provider.originalName, tmdbId)
    val watchedThere by produceState(emptySet<Pair<Int, Int>>(), trackerStates, sent, year, tmdbId) {
        value = withContext(Dispatchers.Default) { trackerStates.values.flatMapTo(HashSet()) { it.episodesWatched(sent, year, tmdbId, tmdb?.imdbId) } }
    }
    val simklAt = trackerStates[Tracker.SIMKL]?.seen?.filter { it.media.show && it.media.matches(sent, year, tmdbId, tmdb?.imdbId) }?.maxOfOrNull { it.at } ?: 0
    val pausedThere = trackerStates[Tracker.SIMKL]?.pausedAt(true, sent, year, tmdbId, tmdb?.imdbId)
    val start = remember(episodes, progress, watchedThere, simklAt, pausedThere) { seriesStart(episodes, progress, watchedThere, simklAt, pausedThere) }
    val show = if (trackers.isEmpty()) null else Media(sent, year, tmdbId, tmdb?.imdbId, show = true)
    DetailsLayout(
        title = s.name,
        kicker = s.category,
        poster = graph.meta.image(tmdb?.poster, "w500") ?: s.cover,
        backdrop = d.backdrop,
        badges = ageBadge(tmdb?.certification) + ratingBadges(ratings, tmdb?.score),
        cast = tmdb?.cast.orEmpty(),
        onPerson = { nav.push(Screen.Person(playlistId, it)) },
        parts = listOfNotNull(d.year, d.genre, if (seasons.isNotEmpty()) tf("%d seasons", seasons.size) else null),
        rating = d.rating,
        plot = d.plot,
        director = d.director,
        castNames = d.cast,
        // The focus waits for the episodes: Play goes where the viewer stopped.
        focusKey = info != null || failed,
        actions = { first ->
            val phone = LocalFormFactor.current == FormFactor.PHONE
            var play: (@Composable (Modifier) -> Unit)? = null
            when {
                failed -> {
                    Text(t("The episodes couldn't be loaded."), style = TextStyle(color = Tokens.Danger, fontSize = Tokens.BodySize))
                    play = { ActionButton(t("Try again"), { attempt++ }, first.then(it), tag = "series_retry") }
                }
                info == null -> Text(t("Loading episodes…"), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize))
                start != null -> {
                    val e = start.episode
                    val label = when {
                        start.resume -> tf("Resume from %s", clock(start.atMs))
                        start.next -> t("Next episode")
                        else -> t("Play")
                    } + " · S${e.season} E${e.episode}"
                    play = {
                        val wide = if (phone) Modifier.fillMaxWidth() else Modifier
                        ActionButton(label, { nav.push(Screen.VodPlayer(graph.library.episodePlay(p, s.seriesId, s.name, e, s.cover, start.atMs))) }, first.then(it).then(wide), primary = true, tag = "series_play", icon = Icons.Rounded.PlayArrow)
                    }
                }
            }
            if (phone) play?.invoke(Modifier)
            // No episodes listed (no Play): the first focus goes to My list.
            ExtraButtons(playlistId, seriesKey, d.trailer, s.name, null, if (info != null && start == null) first else Modifier, notify = following to {
                if (!following && android.os.Build.VERSION.SDK_INT >= 33 &&
                    context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                ) askNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                graph.appScope.launch { Follows.toggle(context, graph.settings, playlistId, seriesId, s.name, info?.episodes) }
            }, matched = (match ?: 0) > 0, match = { matching = true }, matchButton = matchButton, sources = sources, series = true,
                lead = { if (!phone) play?.invoke(Modifier) })
        },
        below = if (info == null || episodes.isEmpty()) null else ({ returnTo -> Episodes(p, s, episodes, seasons, progress, watchedThere, show, returnTo) }),
        more = alike.filter { it.seriesId != seriesId }.take(20),
        onMore = { nav.push(if (it is SeriesEntity) Screen.SeriesDetails(playlistId, it.seriesId) else Screen.MovieDetails(playlistId, (it as MovieEntity).streamId)) },
    )
    Matching(matching, matchButton, playlistId, seriesKey, s.name, provider.originalName, Kind.TV, current = tmdbId, byHand = (match ?: 0) > 0) { matching = false }
    SourcesDialog(sources)
}

/** TMDB's page for the title and its ratings (OMDb); both null without keys. The last one: TMDB has been asked. */
@Composable
private fun onlineInfo(kind: Kind, name: String?, year: Int?, providerId: Long?, original: String?, match: Long?): Triple<TmdbDetails?, Ratings?, Boolean> {
    val graph = LocalGraph.current
    val (looked, tmdb) = tmdbInfo(kind, name, year, providerId, original, match)
    val ratings by produceState<Ratings?>(null, tmdb?.imdbId) { tmdb?.imdbId?.let { value = graph.meta.ratings(kind, it) } }
    return Triple(tmdb, ratings, looked)
}

/** The title's age rating (TMDB, the viewer's country first), as a badge. */
private fun ageBadge(rating: String?) = listOfNotNull(rating?.let { "details_age" to it })

/**
 * Settings → Parental control → "Ask for the PIN for titles rated": the PIN first when this title's TMDB rating is at or
 * above it, Cancel goes back. Nothing to press until TMDB has answered. Titles it has no rating for aren't asked about.
 */
@Composable
private fun ageFirst(rating: String?, looked: Boolean): Boolean {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val settings by graph.settings.screenSettings.collectAsStateWithLifecycle<app.dayiplayer.data.AppSettings?>(null)
    val unlocked by graph.player.unlocked.collectAsStateWithLifecycle()
    val s = settings ?: return true
    if (unlocked || !app.dayiplayer.data.Parental.ageGated(s)) return false
    if (!looked) return true
    if (!app.dayiplayer.data.Parental.ageLocked(s, rating)) return false
    app.dayiplayer.ui.components.PinDialog(t("Enter the PIN"), onPin = { pin ->
        app.dayiplayer.data.Parental.matches(s, pin).also { if (it) graph.player.unlock() }
    }, onCancel = { nav.back() })
    return true
}

private fun ratingBadges(r: Ratings?, tmdb: String?): List<Pair<String, String>> {
    if (r == null) return emptyList()
    // With other sites' scores on show, TMDB's says whose it is (alone it is the ★).
    return listOfNotNull(
        r.imdb?.let { "details_imdb" to "IMDb $it" },
        tmdb?.let { "details_tmdb" to "TMDB $it" },
        r.rottenTomatoes?.let { "details_rt" to "Rotten Tomatoes $it" },
        r.audience?.let { "details_audience" to tf("RT audience %s", it) },
        r.metacritic?.let { "details_metacritic" to "Metacritic $it" },
        r.letterboxd?.let { "details_letterboxd" to "Letterboxd $it" },
        r.trakt?.let { "details_trakt" to "Trakt $it" },
    )
}

/** A section's name over its row, as in Search and Settings. */
@Composable
private fun SectionTitle(text: String) {
    Text(text, style = TextStyle(color = Tokens.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold))
}

/** The cast: portrait photos with the name and the part; OK opens a person's page. */
@Composable
private fun CastRow(cast: List<TmdbCast>, returnTo: ReturnTo, onPerson: (Long) -> Unit) {
    val graph = LocalGraph.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(t("Cast"))
        LazyRow(Modifier.roomForFocus(), contentPadding = FocusRoom, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(cast.take(15), key = { _, c -> c.id }) { i, c ->
                FocusSurface(onClick = { onPerson(c.id) }, modifier = Modifier.width(112.dp).then(returnTo.on("cast:${c.id}")).testTag("details_cast_$i"), shape = RoundedCornerShape(14.dp), scale = 1.05f) {
                    Column {
                        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).background(Tokens.Raised), contentAlignment = Alignment.Center) {
                            Text(c.name.take(1), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.TitleSize))
                            RemoteImage(graph.meta.image(c.photo, "w185"), Modifier.fillMaxSize())
                        }
                        Column(Modifier.padding(horizontal = 8.dp, vertical = 7.dp)) {
                            Text(c.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold))
                            c.character?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize)) }
                        }
                    }
                }
            }
        }
    }
}

/** More of the same group: posters, OK opens one's page. */
@Composable
private fun MoreRow(titles: List<Any>, returnTo: ReturnTo, onOpen: (String, Any) -> Unit) {
    if (titles.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(t("More like this"))
        LazyRow(Modifier.roomForFocus().testTag("details_more"), contentPadding = FocusRoom, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(titles, key = { _, it -> if (it is MovieEntity) "m${it.streamId}" else "s${(it as SeriesEntity).seriesId}" }) { i, item ->
                val (name, art) = if (item is MovieEntity) item.name to item.poster else (item as SeriesEntity).name to item.cover
                val key = if (item is MovieEntity) "more:m${item.streamId}" else "more:s${(item as SeriesEntity).seriesId}"
                Box(returnTo.on(key)) { PosterCard(name, art, "details_more_$i", width = 112.dp) { onOpen(key, item) } }
            }
        }
    }
}

/**
 * Trailer (when the provider has one), My list, Favorite, Download (when Settings → Recording allows it), for a
 * film Mark watched ([toggleWatched]) and, for a series, Notify me ([notify]: on or off, and its toggle); last, Match
 * ([match]: pick the title by hand; [matched]: it was).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ExtraButtons(
    playlistId: Long, itemKey: String, trailer: String?, title: String, download: (() -> Unit)?, first: Modifier = Modifier, watched: Boolean = false,
    toggleWatched: (() -> Unit)? = null, notify: Pair<Boolean, () -> Unit>? = null, matched: Boolean, match: () -> Unit, matchButton: FocusRequester, sources: Sources, series: Boolean = false,
    lead: @Composable () -> Unit = {},
) {
    val graph = LocalGraph.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Marked in any copy counts: the button then takes the mark off all of them.
    val marks = sources.marks(series)
    val onList by remember(marks) { markedAny(graph.library, marks, LibraryRepository.MY_LIST) }.collectAsStateWithLifecycle(false)
    val favorite by remember(marks) { markedAny(graph.library, marks, LibraryRepository.FAVORITE) }.collectAsStateWithLifecycle(false)
    if (LocalFormFactor.current == FormFactor.PHONE) {
        // Phones: icons with their names under them, side by side, as video apps on phones have them; a second line when they don't fit.
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            if (sources.all.size > 1) IconAction(Icons.Rounded.Layers, tf("Sources (%s)", sources.all.size), "details_sources") { sources.open = true }
            if (trailer != null) IconAction(Icons.Rounded.Movie, t("Trailer"), "details_trailer") { Trailer.open(context, trailer, title) }
            IconAction(if (onList) Icons.Rounded.Check else Icons.Rounded.Add, if (onList) t("On my list") else t("My list"), "details_mylist") {
                scope.launch { graph.library.toggleMark(playlistId, itemKey, LibraryRepository.MY_LIST, sources.marks(series)) }
            }
            IconAction(if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (favorite) t("In favorites") else t("Favorite"), "details_favorite") {
                scope.launch { graph.library.toggleMark(playlistId, itemKey, LibraryRepository.FAVORITE, sources.marks(series)) }
            }
            if (download != null) IconAction(Icons.Rounded.Download, t("Download"), "movie_download", download)
            if (toggleWatched != null) IconAction(Icons.Rounded.CheckCircle, if (watched) t("Mark unwatched") else t("Mark watched"), "movie_mark_watched", toggleWatched)
            notify?.let { (on, toggle) -> IconAction(if (on) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone, if (on) t("Notifications on") else t("Notify me"), "details_notify", toggle) }
            IconAction(Icons.Rounded.Link, if (matched) t("Matched") else t("Match"), "details_match", match)
        }
        return
    }
    // TV and tablets: every button in sight, on two lines of about the same length when one isn't enough.
    BalancedRow(10.dp) {
        lead()
        if (sources.all.size > 1) {
            ActionButton(tf("Sources (%s)", sources.all.size), { sources.open = true }, Modifier.focusRequester(sources.button), tag = "details_sources", icon = Icons.Rounded.Layers)
        }
        if (trailer != null) ActionButton(t("Trailer"), { Trailer.open(context, trailer, title) }, tag = "details_trailer", icon = Icons.Rounded.Movie)
        ActionButton(
            if (onList) t("On my list") else t("My list"), { scope.launch { graph.library.toggleMark(playlistId, itemKey, LibraryRepository.MY_LIST, sources.marks(series)) } }, first,
            tag = "details_mylist", icon = if (onList) Icons.Rounded.Check else Icons.Rounded.Add,
        )
        ActionButton(
            if (favorite) t("In favorites") else t("Favorite"), { scope.launch { graph.library.toggleMark(playlistId, itemKey, LibraryRepository.FAVORITE, sources.marks(series)) } },
            tag = "details_favorite", icon = if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
        )
        if (download != null) ActionButton(t("Download"), download, tag = "movie_download", icon = Icons.Rounded.Download)
        if (toggleWatched != null) ActionButton(if (watched) t("Mark unwatched") else t("Mark watched"), toggleWatched, tag = "movie_mark_watched", icon = Icons.Rounded.CheckCircle)
        notify?.let { (on, toggle) ->
            ActionButton(if (on) t("Notifications on") else t("Notify me"), toggle, tag = "details_notify", icon = if (on) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone)
        }
        ActionButton(if (matched) t("Matched") else t("Match"), match, Modifier.focusRequester(matchButton), tag = "details_match", icon = Icons.Rounded.Link)
    }
}

private fun markedAny(library: LibraryRepository, marks: List<Pair<Long, String>>, kind: Int) =
    kotlinx.coroutines.flow.combine(marks.map { library.isMarked(it.first, it.second, kind) }) { marked -> marked.any { it } }

/** A phone's action: its icon over its name, a wide touch target. */
@Composable
private fun IconAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tag: String, onClick: () -> Unit) {
    FocusSurface(onClick = onClick, modifier = Modifier.widthIn(min = 72.dp, max = 96.dp).testTag(tag), container = androidx.compose.ui.graphics.Color.Transparent, shape = RoundedCornerShape(14.dp), scale = 1f) {
        Column(Modifier.align(Alignment.Center).padding(vertical = 8.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = null, tint = Tokens.Text, modifier = Modifier.size(26.dp))
            Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Medium))
        }
    }
}

/**
 * Seasons and the chosen season's episodes. TV: the seasons as tabs (moving onto one shows it), the episodes as a row of
 * cards with their pictures; phones: season chips and a list. Go to episode for long seasons.
 * [elsewhere]: the episodes (season, number) watched according to Simkl; [show]: the series as it takes it, null when not connected.
 */
@Composable
private fun Episodes(p: PlaylistEntity, s: SeriesEntity, episodes: List<XtreamEpisode>, seasons: List<Int>, progress: List<WatchProgressEntity>, elsewhere: Set<Pair<Int, Int>>, show: Media?, returnTo: ReturnTo) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val tv = LocalFormFactor.current == FormFactor.TV
    val context = LocalContext.current
    val downloads by remember { graph.settings.screenSettings.map { it.downloads } }.collectAsStateWithLifecycle(false)
    val byKey = progress.associateBy { it.itemKey }
    fun done(e: XtreamEpisode) = byKey[LibraryRepository.episodeKey(e.id)]?.finished == true || (e.season to e.episode) in elsewhere
    // "Mark watched" and "Mark unwatched", here and at Simkl. Watched ones aren't sent again: that would count as seen twice.
    fun mark(list: List<XtreamEpisode>, watched: Boolean) {
        val there = show?.let { sh -> list.filter { !watched || !done(it) }.map { sh.copy(season = it.season, episode = it.episode) } }.orEmpty()
        graph.appScope.launch {
            if (watched) graph.library.markWatched(p, s, list) else graph.library.markUnwatched(p, list)
            if (watched) graph.trackers.markWatched(there) else graph.trackers.markUnwatched(there)
        }
    }
    // The season of the episode watched last. Where it is known only once the progress has loaded (it comes after the page's first frame).
    val lastSeason = progress.maxByOrNull { it.updatedAt }?.let { last -> episodes.firstOrNull { LibraryRepository.episodeKey(it.id) == last.itemKey }?.season }
    var season by remember(seasons) { mutableIntStateOf(lastSeason ?: seasons.firstOrNull() ?: 1) }
    // Open on it, otherwise the first: once, when the progress arrives, so a later mark or a season the viewer chose isn't overridden.
    LaunchedEffect(lastSeason != null, seasons) { if (lastSeason != null) season = lastSeason }
    val inSeason = remember(episodes, season) { episodes.filter { it.season == season } }
    val requesters = remember(inSeason) { List(inSeason.size) { FocusRequester() } }
    val row = rememberLazyListState()
    // Back from an episode: its season, and its card in view for the focus.
    LaunchedEffect(returnTo.pending, inSeason) {
        val id = returnTo.pending?.removePrefix("episode:")?.takeIf { it != returnTo.pending } ?: return@LaunchedEffect
        val e = episodes.firstOrNull { it.id.toString() == id } ?: return@LaunchedEffect
        if (season != e.season) { season = e.season; return@LaunchedEffect }
        val at = inSeason.indexOf(e)
        if (tv && row.layoutInfo.visibleItemsInfo.none { it.index == at }) row.scrollToItem(at)
    }
    var asking by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(target) {
        val n = target ?: return@LaunchedEffect
        if (inSeason.isEmpty()) return@LaunchedEffect // coerceIn(0, -1) below would throw
        val index = inSeason.indexOfFirst { it.episode == n }.takeIf { it >= 0 } ?: (n - 1).coerceIn(0, inSeason.lastIndex)
        if (tv) row.scrollToItem(index) // a card out of view isn't there to take the focus
        requesters.getOrNull(index)?.let { focusSoon(it) }
        target = null
    }
    val scope = rememberCoroutineScope()
    var downloadAsk by remember { mutableStateOf(false) }
    fun play(e: XtreamEpisode, at: Long) {
        returnTo.opened("episode:${e.id}")
        nav.push(Screen.VodPlayer(graph.library.episodePlay(p, s.seriesId, s.name, e, s.cover, at)))
    }
    // Hold OK (a long press on phones) downloads one, when Settings → Recording allows downloads.
    val canDownload = downloads && p.type != app.dayiplayer.data.db.PlaylistType.STALKER
    // Hold OK (a long press on phones) opens a menu: watched / not watched, the season or series, download. It no longer downloads at once.
    var menuFor by remember { mutableStateOf<XtreamEpisode?>(null) }
    fun downloadOf(e: XtreamEpisode): (() -> Unit)? = { menuFor = e }
    // The whole season watched at once, or downloaded (now, or tonight at 2:00), one episode after another.
    val allWatched = inSeason.isNotEmpty() && inSeason.all { done(it) }
    // The menu's rows for [e].
    fun menuChoices(e: XtreamEpisode): List<app.dayiplayer.ui.player.Choice> {
        val done = done(e)
        return buildList {
            add(app.dayiplayer.ui.player.Choice(if (done) t("Mark unwatched") else t("Mark watched"), false) {
                menuFor = null
                mark(listOf(e), !done)
            })
            add(app.dayiplayer.ui.player.Choice(if (allWatched) t("Mark season unwatched") else t("Mark season watched"), false) {
                menuFor = null
                mark(inSeason, !allWatched)
            })
            if (canDownload) add(app.dayiplayer.ui.player.Choice(t("Download"), false) {
                menuFor = null
                startDownload(context, graph, graph.library.episodePlay(p, s.seriesId, s.name, e, s.cover, 0))
            })
        }
    }
    val allSeriesWatched = episodes.isNotEmpty() && episodes.all { done(it) }
    val seasonActions = @Composable {
        if (inSeason.isNotEmpty()) ActionButton(
            if (allWatched) t("Mark season unwatched") else t("Mark season watched"),
            { mark(inSeason, !allWatched) },
            tag = "series_season_watched", icon = Icons.Rounded.CheckCircle,
        )
        if (seasons.size > 1) ActionButton(
            if (allSeriesWatched) t("Mark series unwatched") else t("Mark series watched"),
            { mark(episodes, !allSeriesWatched) },
            tag = "series_watched", icon = Icons.Rounded.CheckCircle,
        )
        if (downloads && p.type != app.dayiplayer.data.db.PlaylistType.STALKER && inSeason.isNotEmpty()) ActionButton(t("Download season"), { downloadAsk = true }, tag = "series_season_download", icon = Icons.Rounded.Download)
        if (inSeason.size > 30) ActionButton(t("Go to episode"), { asking = true }, tag = "series_goto", icon = Icons.Rounded.Search)
    }
    if (tv) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // The season's actions beside the title: after the tabs, a long series (25 seasons) had them out of sight.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { SectionTitle(t("Episodes")) }
                seasonActions()
            }
            if (seasons.size > 1) LazyRow(Modifier.roomForFocus(), contentPadding = FocusRoom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(seasons, key = { "s$it" }) { n ->
                    // Moving through the seasons shows each one's episodes.
                    SeasonTab(n, episodes.count { it.season == n }, n == season, Modifier.onFocusChanged { if (it.hasFocus) season = n }) { season = n }
                }
            }
            LazyRow(state = row, modifier = Modifier.roomForFocus(), contentPadding = FocusRoom, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                itemsIndexed(inSeason, key = { _, e -> e.id }) { i, e ->
                    val prog = byKey[LibraryRepository.episodeKey(e.id)]
                    val at = prog?.takeIf { !it.finished && it.positionMs > 0 }?.positionMs ?: 0
                    EpisodeCard(e, prog, done(e), at, s.cover, Modifier.focusRequester(requesters[i]).then(returnTo.on("episode:${e.id}")).testTag("series_episode_$i"), downloadOf(e)) { play(e, at) }
                }
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle(t("Episodes"))
            if (seasons.size > 1) {
                LazyRow(Modifier.roomForFocus(), contentPadding = FocusRoom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(seasons, key = { it }) { n -> Chip(tf("Season %d", n), n == season, "series_season_$n") { season = n } }
                }
            }
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { seasonActions() }
            inSeason.forEachIndexed { i, e ->
                val prog = byKey[LibraryRepository.episodeKey(e.id)]
                val at = prog?.takeIf { !it.finished && it.positionMs > 0 }?.positionMs ?: 0
                Box {
                    EpisodeRow(e, prog, done(e), at, s.cover, Modifier.focusRequester(requesters[i]).then(returnTo.on("episode:${e.id}")).testTag("series_episode_$i"), downloadOf(e)) { play(e, at) }
                    if (menuFor == e) androidx.compose.ui.window.Popup(alignment = Alignment.TopEnd, onDismissRequest = { menuFor = null }, properties = androidx.compose.ui.window.PopupProperties(focusable = true)) {
                        Column(
                            Modifier.width(260.dp).background(Tokens.Surface, Tokens.Shape).padding(8.dp).testTag("series_episode_menu"),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            menuChoices(e).forEach { c ->
                                FocusSurface(onClick = c.onClick, modifier = Modifier.fillMaxWidth().testTag("choice_${c.label}"), scale = 1f) {
                                    Text(c.label, modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp), style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    // On a TV: a dialog in the middle. Phones and tablets: a small menu beside the episode (below).
    if (tv) menuFor?.let { e ->
        app.dayiplayer.ui.player.ChoiceDialog("${e.episode}. ${e.title}", menuChoices(e), tag = "series_episode_menu", onDismiss = { menuFor = null })
        androidx.activity.compose.BackHandler { menuFor = null }
    }
    if (downloadAsk) {
        fun queue(at: Long?) {
            downloadAsk = false
            val plays = inSeason.map { graph.library.episodePlay(p, s.seriesId, s.name, it, s.cover, 0) }
            graph.appScope.launch { app.dayiplayer.data.record.Recordings.downloadAll(context, plays, at) }
            android.widget.Toast.makeText(context, tf("Downloading %d episodes. They're in Recordings.", plays.size), android.widget.Toast.LENGTH_LONG).show()
        }
        app.dayiplayer.ui.player.ChoiceDialog(
            t("Download season"),
            listOf(
                app.dayiplayer.ui.player.Choice(t("Now"), false) { queue(null) },
                app.dayiplayer.ui.player.Choice(t("Tonight at 2:00"), false) { queue(app.dayiplayer.data.record.Recordings.tonightAt2(System.currentTimeMillis())) },
            ),
            tag = "series_download_when", onDismiss = { downloadAsk = false },
        )
        // On a TV, Back is the page's: it left the series page with the question still open.
        androidx.activity.compose.BackHandler { downloadAsk = false }
    }
    if (asking) {
        TextInputDialog(
            t("Go to episode"), t("Episode number"), "",
            onSave = { v -> asking = false; target = v.trim().toIntOrNull() },
            onCancel = { asking = false }, tag = "series_goto_dialog",
        )
    }
}

/** A season's tab: its number and how many episodes; the one shown is filled. */
@Composable
private fun SeasonTab(n: Int, count: Int, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    FocusSurface(
        onClick = onClick, modifier = modifier.testTag("series_season_$n"), shape = Tokens.PillShape, scale = 1.04f,
        container = if (selected) Tokens.Selected else Tokens.Cell,
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tf("Season %d", n), maxLines = 1, style = TextStyle(color = if (selected) Tokens.Cyan else Tokens.Text, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold))
            Text("$count", maxLines = 1, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Bold))
        }
    }
}

/** An episode on a TV: its picture (the series' poster without one) with how far it was watched, number and title, length, the start of its story. */
@Composable
private fun EpisodeCard(e: XtreamEpisode, prog: WatchProgressEntity?, watched: Boolean, at: Long, fallback: String?, modifier: Modifier, onLongClick: (() -> Unit)?, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    FocusSurface(
        onClick = onClick, onLongClick = onLongClick,
        modifier = modifier.width(272.dp).zIndex(if (focused) 1f else 0f).onFocusChanged { focused = it.isFocused },
        shape = RoundedCornerShape(16.dp), scale = 1.04f,
    ) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Tokens.Raised), contentAlignment = Alignment.Center) {
                Text("E${e.episode}", style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.TitleSize, fontWeight = FontWeight.Bold))
                RemoteImage(e.image ?: fallback, Modifier.fillMaxSize())
                if (watched) Box(
                    Modifier.align(Alignment.TopEnd).padding(8.dp).size(26.dp).background(Tokens.Background.copy(alpha = 0.8f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Check, contentDescription = t("Watched"), tint = Tokens.Cyan, modifier = Modifier.size(16.dp)) }
                if (at > 0 && prog != null) ProgressLine((at.toFloat() / prog.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f), Modifier.align(Alignment.BottomStart))
            }
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("${e.episode}. ${e.title}", maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold))
                val facts = listOfNotNull(
                    e.airDate,
                    when {
                        watched -> t("Watched")
                        at > 0 && prog != null -> tf("%s left", clock(prog.durationMs - at))
                        else -> e.durationSec?.let { runtime(it) }
                    },
                )
                if (facts.isNotEmpty()) Text(facts.joinToString("  ·  "), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
                Text(e.plot.orEmpty(), maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize, lineHeight = 17.sp))
            }
        }
    }
}

/** An episode on a phone: its picture (with how far it was watched, or a tick), number and title, length, the start of its story. */
@Composable
private fun EpisodeRow(e: XtreamEpisode, prog: WatchProgressEntity?, watched: Boolean, at: Long, fallback: String?, modifier: Modifier, onLongClick: (() -> Unit)?, onClick: () -> Unit) {
    FocusSurface(onClick = onClick, onLongClick = onLongClick, modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), scale = 1f) {
        Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.width(132.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(Tokens.Raised), contentAlignment = Alignment.Center) {
                Text("E${e.episode}", style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize, fontWeight = FontWeight.Bold))
                RemoteImage(e.image ?: fallback, Modifier.fillMaxSize())
                if (watched) Box(
                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).background(Tokens.Background.copy(alpha = 0.8f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Check, contentDescription = t("Watched"), tint = Tokens.Cyan, modifier = Modifier.size(14.dp)) }
                if (at > 0 && prog != null) ProgressLine((at.toFloat() / prog.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f), Modifier.align(Alignment.BottomStart))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("${e.episode}. ${e.title}", maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold))
                val facts = listOfNotNull(
                    when {
                        watched -> t("Watched")
                        at > 0 && prog != null -> tf("%s left", clock(prog.durationMs - at))
                        else -> e.durationSec?.let { runtime(it) }
                    },
                    e.airDate,
                )
                if (facts.isNotEmpty()) Text(facts.joinToString("  ·  "), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
                e.plot?.takeIf { it.isNotBlank() }?.let { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize, lineHeight = 17.sp)) }
            }
        }
    }
}

/**
 * A details page. TVs and screens held sideways: the backdrop fills the screen behind the text (darkened where the text
 * is), or without one the poster stands full height on the right; episodes, cast and more like it below. Phones, and
 * tablets held upright: the poster heads the page across its width, the rest under it.
 * [actions] get the requester for the first button; the focus goes there once [focusKey] is true. [watched]: how far
 * the film was watched and what is left.
 */
@Composable
private fun DetailsLayout(
    title: String, kicker: String?, poster: String?, backdrop: String?, parts: List<String>, rating: String?, plot: String?,
    director: String?, castNames: String?,
    actions: @Composable (Modifier) -> Unit,
    below: (@Composable (ReturnTo) -> Unit)? = null,
    badges: List<Pair<String, String>> = emptyList(),
    cast: List<TmdbCast> = emptyList(),
    onPerson: (Long) -> Unit = {},
    focusKey: Boolean = true,
    watched: Pair<Float, String>? = null,
    more: List<Any> = emptyList(),
    onMore: (Any) -> Unit = {},
) {
    val first = remember { FocusRequester() }
    // Back from a title, a person or an episode opened here: the page is where it was, not up at Play again.
    val returnTo = rememberReturnTo()
    LaunchedEffect(focusKey) { if (focusKey) { if (returnTo.pending != null) returnTo.focus(first) else focusSoon(first) } }
    var scrolledTo by rememberSaveable { mutableIntStateOf(0) }
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val noTmdb by remember { graph.settings.screenSettings.map { it.tmdbKey.isNullOrBlank() } }.collectAsStateWithLifecycle(false)
    BoxWithConstraints(Modifier.fillMaxSize().testTag("library_details")) {
        val narrow = maxWidth < 600.dp
        // Phones, and tablets held upright: the picture heads the page.
        val upright = uprightArtHeight()
        val firstAction = Modifier.focusRequester(first)
        // A TV's and a tablet's header is over the page: the picture reaches up behind it.
        val over = if (LocalFormFactor.current == FormFactor.PHONE) 0 else TopBarState.height
        val heading = @Composable {
            // The group, unless the facts already say it (a group named after the genre).
            kicker?.takeIf { k -> k.isNotBlank() && parts.none { it.equals(k, ignoreCase = true) } }?.let {
                Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Bold))
            }
            Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = if (narrow) Tokens.TitleSize else 34.sp, fontWeight = FontWeight.ExtraBold, lineHeight = if (narrow) 30.sp else 40.sp, letterSpacing = (-0.3).sp))
            MetaLine(parts, if (badges.any { it.first == "details_imdb" || it.first == "details_tmdb" }) null else rating, badges)
        }
        val body = @Composable {
            plot?.let { Text(it, maxLines = if (narrow) 6 else 3, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, lineHeight = 22.sp)) }
            director?.takeIf { it.isNotBlank() }?.let { Text(tf("Director: %s", it), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize)) }
            castNames?.takeIf { it.isNotBlank() }?.let { Text(tf("Cast: %s", it), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize)) }
            watched?.let { (part, left) ->
                Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ProgressLine(part, Modifier.width(180.dp), height = 4.dp)
                    Text(left, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold))
                }
            }
            Box(Modifier.padding(top = 4.dp)) { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { actions(firstAction) } }
            // TMDB was there all along but hard to find (sofiane, 11 Dec): without a key, say what it adds and go there.
            if (noTmdb) FocusSurface(
                onClick = { app.dayiplayer.ui.settings.settingsOnApiKeys(); nav.push(Screen.Settings) },
                container = androidx.compose.ui.graphics.Color.Transparent, shape = Tokens.SmallShape, scale = 1f,
                modifier = Modifier.testTag("details_tmdb_hint"),
            ) {
                Text(
                    t("More details, pictures and cast: add a free TMDB key") + "  ›",
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold),
                )
            }
        }
        val text = @Composable { heading(); body() }
        val phoneScroll = rememberScrollState()
        val extras = @Composable {
            below?.invoke(returnTo)
            if (cast.isNotEmpty()) CastRow(cast, returnTo) { scrolledTo = phoneScroll.value; returnTo.opened("cast:$it"); onPerson(it) }
            MoreRow(more, returnTo) { key, item -> scrolledTo = phoneScroll.value; returnTo.opened(key); onMore(item) }
        }
        if (narrow || upright != null) {
            // The poster across the top fading into the page, Back and the name on it; then Play, the actions, the story
            // and the rest.
            // By touch there is no focus to bring it back: the place itself, once the page is as long again.
            val back = remember { scrolledTo.takeIf { returnTo.pending != null } }
            LaunchedEffect(Unit) {
                if (back == null || back == 0) return@LaunchedEffect
                kotlinx.coroutines.withTimeoutOrNull(3_000) { snapshotFlow { phoneScroll.maxValue }.first { it != Int.MAX_VALUE && it >= back } }
                phoneScroll.scrollTo(back)
            }
            // A narrow window on its side (split screen) has no upright height: a shorter head.
            val head = upright ?: 312.dp
            // The picture lies behind the page and leaves with the head as the page scrolls.
            val headPx = with(LocalDensity.current) { head.roundToPx() }
            Box(Modifier.fillMaxWidth().height(head).behindTopBar(over).graphicsLayer {
                val gone = phoneScroll.value.toFloat()
                translationY = -gone
                alpha = (1f - gone / headPx).coerceIn(0f, 1f)
            }.fadeIntoPage(0.6f)) {
                RemoteImage(poster ?: backdrop, Modifier.fillMaxSize().testTag(if (backdrop != null) "details_backdrop" else "details_art"), alignment = PosterCrop)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Tokens.Background.copy(alpha = 0f), 0.75f to Tokens.Background.copy(alpha = 0.8f), 1f to Tokens.Background)))
                if (over > 0) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Tokens.Background.copy(alpha = 0.65f), 0.3f to Tokens.Background.copy(alpha = 0f))))
            }
            Column(Modifier.fillMaxSize().verticalScroll(phoneScroll)) {
                Box(Modifier.fillMaxWidth().height(head)) {
                    val back = t("Back")
                    FocusSurface(
                        onClick = { nav.back() },
                        modifier = Modifier.padding(12.dp).size(44.dp).testTag("details_back").semantics { contentDescription = back },
                        container = Tokens.Background.copy(alpha = 0.65f), shape = CircleShape, scale = 1f,
                    ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = Tokens.Text, modifier = Modifier.align(Alignment.Center).size(22.dp)) }
                    Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { heading() }
                }
                Column(Modifier.padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 28.dp + app.dayiplayer.ui.phone.LocalBarRoom.current), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    body()
                    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) { extras() }
                }
            }
            return@BoxWithConstraints
        }
        if (backdrop != null || poster != null) Box(Modifier.fillMaxSize().behindTopBar(over)) {
            if (backdrop != null) RemoteImage(backdrop, Modifier.fillMaxSize().testTag("details_backdrop"))
            else RemoteImage(poster, Modifier.align(Alignment.CenterEnd).fillMaxHeight().aspectRatio(2f / 3f).testTag("details_art"))
            // Dark on the left (where the text is) and at the bottom (the rows), so both stay readable on any picture.
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Tokens.Background.copy(alpha = 0.97f), 0.5f to Tokens.Background.copy(alpha = 0.82f), 1f to Tokens.Background.copy(alpha = 0.3f))))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Tokens.Background.copy(alpha = 0f), 0.75f to Tokens.Background.copy(alpha = 0.92f), 1f to Tokens.Background)))
            if (over > 0) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Tokens.Background.copy(alpha = 0.65f), 0.3f to Tokens.Background.copy(alpha = 0f))))
        }
        val listState = rememberLazyListState()
        val scope = rememberCoroutineScope()
        // The rows below the head load again: there first, or the card to focus isn't laid out.
        LaunchedEffect(Unit) { if (returnTo.pending != null) listState.scrollToItem(1) }
        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(start = 40.dp, end = 40.dp, top = 36.dp, bottom = 36.dp + app.dayiplayer.ui.phone.LocalBarRoom.current),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            item(key = "head") {
                // Up from the cast or the rows below reached Play with the title and the story still above the screen's top:
                // the focus on anything in here shows the top of the page again.
                Column(
                    Modifier.onFocusChanged { if (it.hasFocus) scope.launch { kotlinx.coroutines.delay(60); listState.animateScrollToItem(0) } }.widthIn(max = 680.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) { text() }
            }
            item(key = "extras") { Column(verticalArrangement = Arrangement.spacedBy(28.dp)) { extras() } }
        }
    }
}
