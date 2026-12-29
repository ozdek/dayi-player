package app.dayiplayer.data

import app.dayiplayer.core.xtream.XtreamEpisode
import app.dayiplayer.data.db.WatchProgressEntity

/*
 * Continue watching with Simkl connected: what was watched elsewhere moves it on. Only what Simkl saw after this
 * device last did counts, so what is being watched (or rewatched) here stays as it is.
 */

/** A film or episode stopped here is told to Simkl as it happens, so the two times are this close for the same viewing. */
internal const val SAME_VIEWING_MS = 10 * 60_000L

/** Simkl saw it watched ([at]) after [last], what this device has. */
internal fun watchedSince(at: Long, last: WatchProgressEntity?) = at > (last?.updatedAt ?: 0) + SAME_VIEWING_MS

/**
 * The episode a series goes on with, Simkl having [watched] (season, episode) since this device's [last] one: the
 * first not watched after the latest one watched there (the one stopped in here, if it still is that). Null when
 * nothing is left. Specials (season 0) aren't offered.
 */
internal fun simklNext(episodes: List<XtreamEpisode>, last: WatchProgressEntity?, watched: Set<Pair<Int, Int>>): XtreamEpisode? {
    val sorted = episodes.sortedWith(compareBy({ it.season }, { it.episode }))
    val i = last?.let { l -> sorted.indexOfFirst { LibraryRepository.episodeKey(it.id) == l.itemKey } } ?: -1
    val from = when {
        i < 0 -> 0
        last?.finished == true -> i + 1
        else -> i
    }
    val latest = watched.filter { it.first > 0 }.maxOfOrNull { TrackerState.code(it.first, it.second) } ?: 0
    return sorted.drop(from).firstOrNull { it.season > 0 && TrackerState.code(it.season, it.episode) > latest && (it.season to it.episode) !in watched }
}

/** Where Simkl says a series goes on: the episode (null: nothing is left), from where, and when that was seen there. */
internal data class SimklPoint(val episode: XtreamEpisode?, val atMs: Long, val at: Long, val paused: Boolean = false)

/** How far [percent] of [durationSec] is; 0 when the length isn't known. */
internal fun pausedMs(percent: Float, durationSec: Int?): Long = (percent.coerceIn(0f, 100f) * (durationSec ?: 0) * 10).toLong()

/**
 * Where a series goes on by Simkl, when it saw more since this device's [last]: an episode [paused] there after
 * anything else, else the one after those [watched] (the last of them at [seenAt]). Null: this device knows best.
 */
internal fun simklPoint(episodes: List<XtreamEpisode>, last: WatchProgressEntity?, watched: Set<Pair<Int, Int>>, seenAt: Long, paused: Paused?): SimklPoint? {
    if (paused != null && paused.at >= seenAt && watchedSince(paused.at, last)) {
        episodes.firstOrNull { it.season == paused.season && it.episode == paused.episode }?.let { e ->
            return SimklPoint(e, pausedMs(paused.percent, e.durationSec), paused.at, paused = true)
        }
    }
    if (watched.isEmpty() || !watchedSince(seenAt, last)) return null
    val e = simklNext(episodes, last, watched)
    val here = e != null && last?.finished == false && last.itemKey == LibraryRepository.episodeKey(e.id)
    return SimklPoint(e, if (here) last!!.positionMs else 0, seenAt)
}
