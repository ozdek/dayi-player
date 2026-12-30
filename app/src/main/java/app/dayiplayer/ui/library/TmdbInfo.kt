package app.dayiplayer.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import app.dayiplayer.core.meta.Kind
import app.dayiplayer.core.meta.TmdbDetails
import app.dayiplayer.core.xtream.XtreamDetails
import app.dayiplayer.data.LibraryRepository
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.SeriesEntity
import app.dayiplayer.ui.LocalGraph
import kotlinx.coroutines.delay

/**
 * TMDB's page for a title, looked up after [pauseMs] once [name] is known; the flag: TMDB has been asked. An answer for
 * the title shown before is never handed out for this one. [match]: see [handMatch]; asked once it's read.
 */
@Composable
internal fun tmdbInfo(kind: Kind, name: String?, year: Int?, providerId: Long?, original: String?, match: Long?, pauseMs: Long = 0): Pair<Boolean, TmdbDetails?> {
    val graph = LocalGraph.current
    val asked = listOf(kind, name, year, providerId, original, match)
    val found by produceState<Pair<List<Any?>, TmdbDetails?>?>(null, asked) {
        if (name == null || match == null) return@produceState
        delay(pauseMs)
        value = asked to graph.meta.titleInfo(kind, name, year, providerId, original, match.takeIf { it > 0 })
    }
    val answer = found?.takeIf { it.first == asked }
    return (answer != null) to answer?.second
}

/** The TMDB number the viewer matched a title with by hand: 0 for none, null until it's read. */
@Composable
internal fun handMatch(playlistId: Long, titleKey: String): Long? {
    val graph = LocalGraph.current
    val match by produceState<Pair<String, Long>?>(null, playlistId, titleKey) {
        graph.library.match(playlistId, titleKey).collect { value = "$playlistId|$titleKey" to (it ?: 0L) }
    }
    return match?.takeIf { it.first == "$playlistId|$titleKey" }?.second
}

/** What a film or series list says about a title: its picture, facts and story. */
internal data class Shown(val poster: String?, val details: XtreamDetails, /** Nothing better is still being looked up. */ val settled: Boolean)

/**
 * The highlighted title's information for the home's large card and the panel beside the lists: TMDB's when there is a
 * key and the title is found, else the provider's. [film]: the provider's details of a film, null until they're in.
 */
@Composable
internal fun shownInfo(item: Any?, film: XtreamDetails?): Shown {
    val graph = LocalGraph.current
    val series = item as? SeriesEntity
    val movie = item as? MovieEntity
    val own = series?.details(null) ?: film ?: XtreamDetails()
    val poster = movie?.poster ?: series?.cover
    val name = series?.name ?: movie?.name?.takeIf { film != null }
    val match = handMatch(
        series?.playlistId ?: movie?.playlistId ?: 0,
        series?.let { LibraryRepository.seriesKey(it.seriesId) } ?: movie?.let { LibraryRepository.movieKey(it.streamId) }.orEmpty(),
    )
    val (asked, tmdb) = tmdbInfo(if (series != null) Kind.TV else Kind.MOVIE, name, own.lookupYear(), own.tmdbId, own.originalName, match, pauseMs = 300)
    val merged = tmdb?.over(own, graph.meta.image(tmdb.backdrop, "w780")) ?: own
    val rating = merged.rating ?: movie?.rating
    return Shown(graph.meta.image(tmdb?.poster, "w500") ?: poster, merged.copy(rating = rating), asked && (movie == null || film != null))
}

/** How long a banner waits for a title's better picture before it takes the one there is. */
private const val HERO_WAIT_MS = 1_500L

/**
 * The banner's picture, one for each [title]: the playlist's picture, then TMDB's a moment later, looked like the banner
 * was drawn twice. So the picture before stays until [settled] (or for [HERO_WAIT_MS]), and the first one of a title is
 * kept. A title that had none takes the one that comes.
 */
@Composable
internal fun <T : Any> heroPicture(title: Any?, picture: T?, settled: Boolean): T? {
    var held by remember { mutableStateOf<Pair<Any?, T?>?>(null) }
    var late by remember(title) { mutableStateOf(false) }
    LaunchedEffect(title) { delay(HERO_WAIT_MS); late = true }
    val kept = held?.takeIf { it.first == title }?.second
    if (kept == null && (settled || late)) SideEffect { held = title to picture }
    return held?.second
}

/** A series' information from the playlist, else from the provider's page [info]. */
internal fun SeriesEntity.details(info: XtreamDetails?): XtreamDetails {
    val d = info ?: XtreamDetails()
    return d.copy(
        plot = plot ?: d.plot, genre = genre ?: d.genre, cast = castNames ?: d.cast, director = director ?: d.director,
        year = year ?: d.year, backdrop = backdrop ?: d.backdrop, rating = rating ?: d.rating, trailer = trailer ?: d.trailer,
    )
}

/** The year to look a title up with: its year, else its release date's. */
internal fun XtreamDetails.lookupYear(): Int? = (year ?: releaseDate)?.take(4)?.toIntOrNull()
