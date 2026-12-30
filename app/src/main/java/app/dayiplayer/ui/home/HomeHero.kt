package app.dayiplayer.ui.home

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dayiplayer.core.xtream.XtreamDetails
import app.dayiplayer.data.LibraryRepository
import app.dayiplayer.data.Parental
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.SeriesEntity
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.components.HeroDots
import app.dayiplayer.ui.components.PosterCrop
import app.dayiplayer.ui.components.uprightArtHeight
import app.dayiplayer.ui.components.heroKeys
import app.dayiplayer.ui.components.pageKey
import app.dayiplayer.ui.library.onSwipe
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.RemoteImage
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.library.MetaLine
import app.dayiplayer.ui.library.filmParts
import app.dayiplayer.ui.library.heroPicture
import app.dayiplayer.ui.library.shownInfo
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.ThemeState
import app.dayiplayer.ui.theme.Tokens
import app.dayiplayer.ui.theme.fadeIntoPage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val TURN_MS = 8_000L

/** The pictures of the title the banner shows. They lie behind the page, not in a frame of the banner's own. */
internal data class HeroArt(val name: String, val poster: String?, val wide: String?)

/**
 * The banner's picture, as wide as the page and from its top down to the banner's foot, fading into the background
 * like the pictures of the Movies and Series pages. Held upright it is the poster.
 */
@Composable
internal fun HomeHeroArt(art: HeroArt, phone: Boolean, modifier: Modifier) {
    val upright = uprightArtHeight() != null
    val page = Tokens.Background
    val clear = page.copy(alpha = 0f)
    Crossfade(art, modifier.testTag("home_hero_art"), animationSpec = if (ThemeState.animations) tween(500) else snap(), label = "home banner art") { shown ->
        Box(Modifier.fillMaxSize().fadeIntoPage(0.45f)) {
            if (upright) {
                if (shown.poster == null && shown.wide == null) Text(shown.name.take(1), Modifier.align(Alignment.Center), style = TextStyle(color = Tokens.TextSecondary, fontSize = 72.sp, fontWeight = FontWeight.Bold))
                RemoteImage(shown.poster ?: shown.wide, Modifier.fillMaxSize().testTag("hero_art"), alignment = PosterCrop)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to clear, 0.72f to page.copy(alpha = 0.82f), 1f to page)))
            } else {
                // A wide picture fills the space; without one the poster stands on the right, its left side fading out.
                // Cut at the foot only, as on the Movies and Series pages.
                if (shown.wide != null) RemoteImage(shown.wide, Modifier.fillMaxSize(), alignment = Alignment.TopCenter)
                else RemoteImage(
                    shown.poster,
                    Modifier.align(Alignment.CenterEnd).fillMaxHeight().aspectRatio(2f / 3f)
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent { drawContent(); drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.5f to Color.Black), blendMode = BlendMode.DstIn) },
                )
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to page, 0.38f to page.copy(alpha = 0.85f), 1f to page.copy(alpha = 0.15f))))
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to clear, 1f to page)))
            }
            // The page's header lies over the picture's top.
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to page.copy(alpha = 0.65f), 0.3f to clear)))
        }
    }
}

/**
 * The banner of the home page: the newest films and series, one at a time, with Watch now and More info.
 * The buttons stay where they are while the titles change, so the remote's focus stays on them.
 * A viewer turns it too: a swipe, or a remote's Left on the first button and Right on the last one.
 */
@Composable
internal fun HomeHero(
    titles: List<Any>, phone: Boolean, play: Modifier, info: Modifier,
    /** Held upright: the most the banner may take, so that the row under it is in sight. */
    room: Dp = Dp.Infinity,
    modifier: Modifier = Modifier,
    /** The pictures to draw behind the page ([HomeHeroArt]). */
    onArt: (HeroArt?) -> Unit,
) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    var at by rememberSaveable { mutableIntStateOf(0) }
    val shown = titles[at.mod(titles.size)]
    // The film or series shown is in this playlist.
    val pid = when (shown) { is MovieEntity -> shown.playlistId; is SeriesEntity -> shown.playlistId; else -> 0L }
    val details = remember { mutableStateMapOf<Pair<Long, Long>, XtreamDetails>() }

    // A film's list entry has no description: asked once, for the film that stayed a moment.
    LaunchedEffect(shown) {
        val film = shown as? MovieEntity ?: return@LaunchedEffect
        if (pid to film.streamId in details) return@LaunchedEffect
        delay(300)
        val playlist = graph.playlists.get(pid) ?: return@LaunchedEffect
        runCatching { graph.library.movieDetails(playlist, film.streamId) }.getOrNull()?.let { details[pid to film.streamId] = it }
    }
    LaunchedEffect(titles.size, at) {
        if (titles.size > 1 && ThemeState.animations) { delay(TURN_MS); at = (at + 1).mod(titles.size) }
    }

    fun open() = when (shown) {
        is MovieEntity -> nav.push(Screen.MovieDetails(pid, shown.streamId))
        is SeriesEntity -> nav.push(Screen.SeriesDetails(pid, shown.seriesId))
        else -> Unit
    }
    fun watch() {
        // With an age limit or a lock, the title's page decides: it knows the rating and asks for the PIN.
        val settings = graph.settings.latest
        val series = shown is SeriesEntity
        val category = (shown as? MovieEntity)?.category ?: (shown as? SeriesEntity)?.category
        if (!graph.player.unlocked.value && (Parental.ageGated(settings) || Parental.libraryLocked(settings, pid, series, category))) { open(); return }
        scope.launch {
            val playlist = graph.playlists.get(pid) ?: return@launch
            when (shown) {
                is SeriesEntity -> {
                    val next = runCatching { graph.library.seriesPlay(playlist, shown) }.getOrNull()
                    if (next != null) nav.push(Screen.VodPlayer(next)) else open()
                }
                is MovieEntity -> {
                    val from = graph.db.vod().progress(pid, LibraryRepository.movieKey(shown.streamId))?.takeIf { !it.finished }?.positionMs ?: 0
                    nav.push(Screen.VodPlayer(graph.library.moviePlay(playlist, shown, from)))
                }
            }
        }
    }

    fun turn(step: Int) { at = (at + step).mod(titles.size) }
    val index = at.mod(titles.size)
    val (previousKey, nextKey) = heroKeys()
    val touch = LocalFormFactor.current != FormFactor.TV

    val known = shownInfo(shown, (shown as? MovieEntity)?.let { details[it.playlistId to it.streamId] })
    val art = HeroArt(
        when (shown) { is MovieEntity -> shown.name; is SeriesEntity -> shown.name; else -> "" },
        known.poster, known.details.backdrop,
    )
    val title = when (shown) { is MovieEntity -> "movie:$pid:${shown.streamId}"; is SeriesEntity -> "series:$pid:${shown.seriesId}"; else -> null }
    val picture = heroPicture(title, art.takeIf { it.poster != null || it.wide != null }, known.settled)
    SideEffect { onArt(picture) }
    // Never so short that the words have no picture above them.
    val upright = uprightArtHeight()?.let { minOf(it, maxOf(room, 300.dp)) }
    Box(
        modifier.fillMaxWidth().height(upright ?: if (phone) 320.dp else 300.dp)
            .onSwipe(enabled = touch, onSwipeBack = { if (titles.size > 1) turn(1) }) { if (at.mod(titles.size) > 0) turn(-1) }
            .testTag("home_hero"),
    ) {
        Crossfade(shown, animationSpec = if (ThemeState.animations) tween(500) else snap(), label = "home banner") { item ->
            val known = shownInfo(item, (item as? MovieEntity)?.let { details[it.playlistId to it.streamId] })
            val name = when (item) { is MovieEntity -> item.name; is SeriesEntity -> item.name; else -> "" }
            val series = item is SeriesEntity
            val parts = if (series) listOfNotNull(known.details.year, known.details.genre) else filmParts(known.details)
            Box(Modifier.fillMaxSize()) {
                Column(
                    Modifier.fillMaxSize().padding(top = 16.dp, bottom = 76.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.Bottom),
                ) {
                    Column(Modifier.fillMaxWidth(if (upright != null) 1f else 0.6f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            if (series) t("Newly added series") else t("Newly added film"), maxLines = 1,
                            style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Bold),
                        )
                        Text(
                            name, maxLines = if (phone) 3 else 2, overflow = TextOverflow.Ellipsis,
                            style = TextStyle(color = Tokens.Text, fontSize = if (phone) 22.sp else 32.sp, lineHeight = if (phone) 26.sp else 37.sp, fontWeight = FontWeight.ExtraBold),
                        )
                        MetaLine(if (phone) parts.take(2) else parts, known.details.rating)
                        known.details.plot?.takeIf { it.isNotBlank() }?.let {
                            Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = if (phone) Tokens.CaptionSize else Tokens.BodySize))
                        }
                    }
                }
            }
        }
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(bottom = 18.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val back = Modifier.pageKey(previousKey) { _ -> (at.mod(titles.size) > 0).also { if (it) turn(-1) } }.then(play)
            val on = Modifier.pageKey(nextKey) { _ -> (titles.size > 1).also { if (it) turn(1) } }.then(info)
            ActionButton(t("Watch now"), { watch() }, if (phone) back.weight(1f) else back, primary = true, tag = "hero_play", icon = Icons.Rounded.PlayArrow)
            ActionButton(t("More info"), { open() }, if (phone) on.weight(1f) else on, tag = "hero_info", icon = Icons.Rounded.Info)
            if (!phone) {
                Box(Modifier.weight(1f))
                HeroDots(titles.size, index)
            }
        }
        // A phone's buttons fill their row: the dots go under them.
        if (phone && titles.size > 1) HeroDots(titles.size, index, Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp))
    }
}
