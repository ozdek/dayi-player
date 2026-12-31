package app.dayiplayer.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Icon
import app.dayiplayer.AppGraph
import app.dayiplayer.core.meta.Kind
import app.dayiplayer.core.meta.TitleCleaner
import app.dayiplayer.data.LibraryRepository
import app.dayiplayer.data.Media
import app.dayiplayer.data.Parental
import app.dayiplayer.data.Resume
import app.dayiplayer.data.VodPlay
import app.dayiplayer.data.db.WatchProgressEntity
import app.dayiplayer.data.sentTitle
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.ProgressLine
import app.dayiplayer.ui.components.RemoteImage
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.components.panelNoDismiss
import app.dayiplayer.ui.components.scrimDismiss
import app.dayiplayer.ui.player.clock
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** An episode's title as it is kept: "Series · S4 E4 · Name". */
private val EPISODE = Regex("^(.*?) · S(\\d+) E(\\d+)(?: · (.*))?$")

/**
 * A Continue watching card's menu (hold OK, or press and hold), the same on TV, phone and tablet: the card large, then
 * its details, from the start, mark watched and remove. [onOpen]: it goes to a page or the player. [onGone]: the card
 * leaves the row (marked watched or removed).
 */
@Composable
internal fun ResumeMenu(card: Resume, onOpen: () -> Unit, onGone: () -> Unit, onClose: () -> Unit) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current // the window of its own would lose the app's text size
    val p = card.progress
    val next = card.next
    val title = next?.title ?: p.title
    val parts = remember(title) { EPISODE.matchEntire(title) }
    // Next episode not known yet: the card is the series', not the episode already watched.
    val unknownNext = next == null && p.finished
    val name = parts?.groupValues?.get(1) ?: title
    val number = parts?.takeIf { !unknownNext }?.let { "S${it.groupValues[2]} E${it.groupValues[3]}" }
    val episodeName = parts?.takeIf { !unknownNext }?.groupValues?.get(4)?.takeIf { it.isNotBlank() }
    val series = p.seriesId
    fun details() {
        val screen = if (series != null) Screen.SeriesDetails(p.playlistId, series)
        else Screen.MovieDetails(p.playlistId, p.itemKey.removePrefix("movie:").toLongOrNull() ?: return)
        onOpen()
        onClose()
        nav.push(screen)
    }
    fun fromStart() {
        scope.launch {
            val play = fromTheStart(graph, card)
            // Locked, or the provider doesn't answer: its details, which ask for the PIN or say what is wrong.
            if (play == null) { details(); return@launch }
            onOpen()
            onClose()
            nav.push(Screen.VodPlayer(play))
        }
    }
    val first = remember { FocusRequester() }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        LaunchedEffect(Unit) { focusSoon(first) }
        CompositionLocalProvider(LocalDensity provides density) {
            Box(Modifier.fillMaxSize().background(Tokens.Scrim).scrimDismiss(onClose).safeDrawingPadding(), contentAlignment = Alignment.Center) {
                Column(
                    Modifier.widthIn(max = 360.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp)
                        .panelNoDismiss().testTag("library_resume_menu"),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val round = Tokens.corners(RoundedCornerShape(18.dp))
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(round).background(Tokens.Raised)) {
                        RemoteImage(next?.poster ?: p.poster, Modifier.fillMaxSize())
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))))
                        val left = if (next != null || p.finished) t("Next episode") else tf("%s left", clock(p.durationMs - p.positionMs))
                        Text(
                            left, Modifier.align(Alignment.TopEnd).padding(10.dp).background(Color.Black.copy(alpha = 0.65f), Tokens.SmallShape).padding(horizontal = 8.dp, vertical = 3.dp),
                            style = TextStyle(color = Color.White, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Medium),
                        )
                        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                            number?.let { Text(it, style = TextStyle(color = Color.White.copy(alpha = 0.8f), fontSize = Tokens.CaptionSize)) }
                            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold))
                            episodeName?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Color.White.copy(alpha = 0.8f), fontSize = Tokens.CaptionSize)) }
                        }
                        if (next == null && !p.finished) ProgressLine((p.positionMs.toFloat() / p.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f), Modifier.align(Alignment.BottomCenter))
                    }
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Color.White, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center))
                        listOfNotNull(number, episodeName).takeIf { it.isNotEmpty() }?.let {
                            Text(it.joinToString(" • "), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Color.White.copy(alpha = 0.75f), fontSize = Tokens.BodySize, textAlign = TextAlign.Center))
                        }
                    }
                    Column(Modifier.fillMaxWidth().clip(round).background(Tokens.Surface)) {
                        MenuRow(t("Go to details"), Icons.Rounded.Info, "resume_menu_details", Modifier.focusRequester(first)) { details() }
                        Divider()
                        MenuRow(t("From the start"), Icons.Rounded.Replay, "resume_menu_start") { fromStart() }
                        Divider()
                        MenuRow(t("Mark watched"), Icons.Rounded.CheckCircle, "resume_menu_watched") {
                            // A finished film leaves the row; a series moves on to its next episode.
                            onGone()
                            graph.appScope.launch { markWatched(graph, card) }
                            onClose()
                        }
                        Divider()
                        MenuRow(t("Remove"), Icons.Rounded.Delete, "resume_menu_remove", danger = true) {
                            onGone()
                            graph.appScope.launch { graph.library.removeFromContinueWatching(p) }
                            onClose()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(Tokens.Outline))

@Composable
private fun MenuRow(label: String, icon: ImageVector, tag: String, modifier: Modifier = Modifier, danger: Boolean = false, onClick: () -> Unit) {
    val color = if (danger) Tokens.Danger else Tokens.Text
    FocusSurface(
        onClick, modifier.fillMaxWidth().testTag(tag), shape = Tokens.SmallShape, container = Color.Transparent, scale = 1f,
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = TextStyle(color = color, fontSize = Tokens.BodySize, fontWeight = FontWeight.Medium))
            Icon(icon, null, Modifier.size(22.dp), tint = color)
        }
    }
}

/** The card's film or episode from its beginning; null when it is locked or can't be made now. */
private suspend fun fromTheStart(graph: AppGraph, card: Resume): VodPlay? {
    val p = card.progress
    val settings = graph.settings.latest
    val open = graph.player.unlocked.value
    val playlist = graph.playlists.get(p.playlistId) ?: return null
    val seriesId = p.seriesId
    if (seriesId == null) {
        val movie = graph.db.vod().movie(p.playlistId, p.itemKey.removePrefix("movie:").toLongOrNull() ?: return null) ?: return null
        if (!open && (Parental.ageGated(settings) || Parental.libraryLocked(settings, p.playlistId, false, movie.category))) return null
        return graph.library.moviePlay(playlist, movie, 0)
    }
    val series = graph.db.vod().seriesItem(p.playlistId, seriesId) ?: return null
    if (!open && (Parental.ageGated(settings) || Parental.libraryLocked(settings, p.playlistId, true, series.category))) return null
    card.next?.let { return it.copy(startAtMs = 0) }
    val episode = runCatching { graph.library.seriesInfo(playlist, seriesId) }.getOrNull()
        ?.episodes?.firstOrNull { LibraryRepository.episodeKey(it.id) == p.itemKey } ?: return null
    return graph.library.episodePlay(playlist, seriesId, series.name, episode, series.cover, 0)
}

/** "Mark watched", here and at Simkl, as on the details page: the episode the card shows, or the film. */
private suspend fun markWatched(graph: AppGraph, card: Resume) {
    val p = card.progress
    val next = card.next
    // The next episode unknown: the card's episode is watched already, and is not sent again (seen twice at Simkl).
    val again = next == null && p.finished
    graph.db.vod().saveProgress(
        WatchProgressEntity(
            p.playlistId, next?.itemKey ?: p.itemKey, next?.title ?: p.title, next?.poster ?: p.poster,
            0, if (next != null) 0 else p.durationMs, System.currentTimeMillis(), p.seriesId, true,
        ),
    )
    if (!again && graph.trackers.connected.first().isNotEmpty()) graph.trackers.markWatched(listOfNotNull(trackedAs(graph, card)))
}

/** The card's title as Simkl knows it (matched, provider and TMDB numbers, as its details page sends it). */
private suspend fun trackedAs(graph: AppGraph, card: Resume): Media? {
    val p = card.progress
    val playlist = graph.playlists.get(p.playlistId) ?: return null
    val seriesId = p.seriesId
    if (seriesId == null) {
        val streamId = p.itemKey.removePrefix("movie:").toLongOrNull() ?: return null
        val movie = graph.db.vod().movie(p.playlistId, streamId) ?: return null
        val own = runCatching { graph.library.movieDetails(playlist, streamId) }.getOrNull()
        val year = own?.year?.take(4)?.toIntOrNull() ?: TitleCleaner.year(movie.name)
        val match = graph.library.match(p.playlistId, p.itemKey).first()
        val tmdb = runCatching { graph.meta.titleInfo(Kind.MOVIE, movie.name, year, own?.tmdbId, own?.originalName, match) }.getOrNull()
        val id = match ?: tmdb?.id ?: own?.tmdbId
        return Media(sentTitle(movie.name, own?.originalName, id), year, id, tmdb?.imdbId)
    }
    val series = graph.db.vod().seriesItem(p.playlistId, seriesId) ?: return null
    val own = runCatching { graph.library.seriesInfo(playlist, seriesId).details }.getOrNull()
    val episode = EPISODE.matchEntire(card.next?.title ?: p.title) ?: return null
    val year = own?.year?.take(4)?.toIntOrNull() ?: series.year?.take(4)?.toIntOrNull() ?: TitleCleaner.year(series.name)
    val match = graph.library.match(p.playlistId, LibraryRepository.seriesKey(seriesId)).first()
    val tmdb = runCatching { graph.meta.titleInfo(Kind.TV, series.name, year, own?.tmdbId, own?.originalName, match) }.getOrNull()
    val id = match ?: tmdb?.id ?: own?.tmdbId
    return Media(sentTitle(series.name, own?.originalName, id), year, id, tmdb?.imdbId, show = true, season = episode.groupValues[2].toInt(), episode = episode.groupValues[3].toInt())
}
