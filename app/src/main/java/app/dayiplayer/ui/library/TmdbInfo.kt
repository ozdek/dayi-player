package app.dayiplayer.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import app.dayiplayer.core.meta.Kind
import app.dayiplayer.core.meta.TmdbDetails
import app.dayiplayer.core.xtream.XtreamDetails
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.SeriesEntity
import app.dayiplayer.ui.LocalGraph
import kotlinx.coroutines.delay

/**
 * TMDB's page for a title, looked up after [pauseMs] once [name] is known; the flag: TMDB has been asked. An answer for
 * the title shown before is never handed out for this one.
 */
@Composable
internal fun tmdbInfo(kind: Kind, name: String?, year: Int?, providerId: Long?, pauseMs: Long = 0): Pair<Boolean, TmdbDetails?> {
    val graph = LocalGraph.current
    val asked = listOf(kind, name, year, providerId)
    val found by produceState<Pair<List<Any?>, TmdbDetails?>?>(null, asked) {
        if (name == null) return@produceState
        delay(pauseMs)
        value = asked to graph.meta.titleInfo(kind, name, year, providerId)
    }
    val answer = found?.takeIf { it.first == asked }
    return (answer != null) to answer?.second
}

/** What a film or series list says about a title: its picture, facts and story. */
internal data class Shown(val poster: String?, val details: XtreamDetails)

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
    val tmdb = tmdbInfo(if (series != null) Kind.TV else Kind.MOVIE, name, own.lookupYear(), own.tmdbId, pauseMs = 300).second
    val merged = tmdb?.over(own, graph.meta.image(tmdb.backdrop, "w780")) ?: own
    val rating = merged.rating ?: movie?.rating
    return Shown(graph.meta.image(tmdb?.poster, "w500") ?: poster, merged.copy(rating = rating))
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
