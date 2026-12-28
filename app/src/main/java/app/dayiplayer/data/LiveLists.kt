package app.dayiplayer.data

import app.dayiplayer.data.db.PlaylistEntity

/**
 * The playlists whose groups Live TV lists together, in the playlists' order; empty: only the one in use. The one in
 * use is always among them: the guide, favourites and recents are its.
 */
fun liveListIds(prefs: LivePrefs, playlists: List<PlaylistEntity>, activeId: Long?): List<Long> {
    val on = playlists.filter { it.enabled }
    if (on.none { it.id == activeId }) return emptyList()
    val ids = on.filter { prefs.allPlaylists || it.id == activeId || it.id.toString() in prefs.playlists }.map { it.id }
    return if (ids.size < 2) emptyList() else ids
}

/** Those of [liveListIds] whose groups can be opened now: not locked, or unlocked with the PIN. */
fun openListIds(settings: AppSettings, playlists: List<PlaylistEntity>, activeId: Long?, unlocked: (Long) -> Boolean): Set<Long> =
    liveListIds(settings.menu.live, playlists, activeId).filterTo(HashSet()) {
        it == activeId || !Parental.playlistLocked(settings, it) || unlocked(it)
    }
