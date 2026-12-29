package app.dayiplayer.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.InfoBarPlace
import app.dayiplayer.data.VodElement
import app.dayiplayer.data.VodPlay
import app.dayiplayer.data.soundLanguages
import app.dayiplayer.data.textLanguages
import app.dayiplayer.player.PlaybackState
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.components.Clock
import app.dayiplayer.ui.components.NameText
import app.dayiplayer.ui.components.RemoteImage
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.components.formatTime
import app.dayiplayer.ui.player.BarGrid
import app.dayiplayer.ui.player.BarLine
import app.dayiplayer.ui.player.Placed
import app.dayiplayer.ui.player.languagesBadge
import app.dayiplayer.ui.player.ofLanguages
import app.dayiplayer.ui.player.resolutionLabel
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.ThemeState
import app.dayiplayer.ui.theme.Tokens

/** What a film or episode is, beyond its stream: the words its player's layout can show. */
internal data class VodFacts(
    /** A film's or a series' name, and which episode with its name. */
    val title: String,
    val episode: String? = null,
    val episodeName: String? = null,
    val playlist: String? = null,
    val group: String? = null,
    val poster: String? = null,
    /** Year, genre and rating. */
    val info: String? = null,
    /** The episode after this one. */
    val nextEpisode: String? = null,
)

/** The name apart from the episode, as far as what is playing says it. */
internal fun vodNames(item: VodPlay, season: (Int) -> String, episode: (Int) -> String): VodFacts {
    val series = item.seriesName
    val s = item.season
    val e = item.episode
    if (series == null || s == null || e == null) return VodFacts(item.title, poster = item.poster)
    val name = item.title.removePrefix("$series · S$s E$e").removePrefix(" · ").takeIf { it != item.title && it.isNotBlank() }
    return VodFacts(series, "${season(s)} · ${episode(e)}", name, poster = item.poster)
}

internal fun vodInfo(year: String?, genre: String?, rating: String?): String? = listOfNotNull(
    year?.trim()?.takeIf { it.isNotEmpty() && it != "0" },
    genre?.trim()?.takeIf { it.isNotEmpty() },
    rating?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it > 0 }?.let { "★ %.1f".format(it) },
).joinToString(" · ").ifEmpty { null }

/** [item]'s facts from the library; the next episode is asked for only when the layout shows it. */
@Composable
internal fun rememberVodFacts(item: VodPlay, withNext: Boolean): VodFacts {
    val graph = LocalGraph.current
    val names = remember(item) { vodNames(item, { tf("Season %d", it) }, { tf("Episode %d", it) }) }
    val facts by produceState(names, item) {
        value = names
        val playlist = graph.db.playlists().get(item.playlistId)?.name
        val (series, id) = titleOf(item) ?: run { value = names.copy(playlist = playlist); return@produceState }
        value = if (series) {
            val show = graph.db.vod().seriesItem(item.playlistId, id)
            // The series' cover: an episode's own picture is a still, not a poster.
            names.copy(playlist = playlist, group = show?.category, poster = show?.cover ?: item.poster, info = vodInfo(show?.year, show?.genre, show?.rating))
        } else {
            val film = graph.db.vod().movie(item.playlistId, id)
            names.copy(playlist = playlist, group = film?.category, info = vodInfo(null, graph.db.vod().genreOfFilm(item.playlistId, id), film?.rating))
        }
    }
    val next by produceState<String?>(null, item, withNext) {
        value = null
        if (!withNext || item.seriesId == null) return@produceState
        val play = runCatching { graph.library.nextEpisode(item) }.getOrNull() ?: return@produceState
        val of = vodNames(play, { tf("Season %d", it) }, { tf("Episode %d", it) })
        // The season is said only when it changes.
        val which = if (play.season == item.season) play.episode?.let { tf("Episode %d", it) } else of.episode
        value = listOfNotNull(which, of.episodeName).joinToString(" · ").ifEmpty { of.title }
    }
    return facts.copy(nextEpisode = next)
}

/** What one frame of the film player's bar shows. */
internal class VodBarModel(
    val facts: VodFacts,
    val playback: PlaybackState,
    val settings: AppSettings,
    /** "12 Mbit/s", when the network speed is turned on. */
    val netSpeed: String?,
    /** When it will have played to its end, and the minutes until then; null until the length is known. */
    val endsAtMs: Long?,
    val minutesLeft: Int?,
    /** The touch options: smaller. */
    val compact: Boolean,
)

/** Null: nothing to show for it now. */
@Composable
private fun content(model: VodBarModel, element: VodElement): (@Composable () -> Unit)? {
    val facts = model.facts
    val p = model.playback
    val settings = model.settings
    val compact = model.compact
    val secondary = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize)
    val body = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.Medium)
    fun words(text: String?, style: TextStyle, tag: String? = null): (@Composable () -> Unit)? = text?.takeIf { it.isNotEmpty() }?.let {
        { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = style, modifier = Modifier.testTag(tag ?: vodTag(element))) }
    }
    fun name(text: String?, style: TextStyle): (@Composable () -> Unit)? = text?.takeIf { it.isNotEmpty() }?.let { { NameText(it, twoLines = false, scroll = false, modifier = Modifier.testTag(vodTag(element)), style = style) } }
    fun chip(text: String?): (@Composable () -> Unit)? = text?.takeIf { ThemeState.showStreamBadges }?.let {
        {
            Text(
                it, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = secondary.copy(fontWeight = FontWeight.Medium),
                modifier = Modifier.testTag(vodTag(element)).background(Tokens.Raised, Tokens.SmallShape).padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
    return when (element) {
        VodElement.POSTER -> ({ PosterArt(facts.poster, facts.title, if (compact) 48.dp else 80.dp) })
        VodElement.PLAYLIST -> name(facts.playlist, secondary)
        VodElement.GROUP -> name(facts.group, secondary)
        // The clock of "clock on movies and series" is on screen already.
        VodElement.CLOCK -> if (settings.clockOnVod) null else ({ Clock(TextStyle(color = Tokens.Text, fontSize = if (compact) Tokens.BodySize else Tokens.HeadingSize, fontWeight = FontWeight.Medium)) })
        VodElement.TITLE -> words(facts.title, TextStyle(color = Tokens.Text, fontSize = if (compact) Tokens.BodySize else Tokens.HeadingSize, fontWeight = FontWeight.SemiBold))
        VodElement.EPISODE -> words(facts.episode, body)
        VodElement.EPISODE_NAME -> words(facts.episodeName, body)
        VodElement.INFO -> words(facts.info, secondary)
        VodElement.ENDS_AT -> words(model.endsAtMs?.let { tf("Ends at %s", formatTime(it)) }, secondary)
        VodElement.TIME_LEFT -> words(model.minutesLeft?.let { tf("%d min left", it) }, secondary)
        VodElement.RESOLUTION -> chip(p.videoHeight.takeIf { it > 0 }?.let { if (settings.showPixelResolution && p.videoWidth > 0) "${p.videoWidth}×$it" else resolutionLabel(it) })
        VodElement.FPS -> chip(p.frameRate?.let { "${"%.0f".format(it)} fps" })
        VodElement.VIDEO -> chip(p.videoCodecLabel)
        VodElement.AUDIO -> chip(p.audioLabel)
        VodElement.SPEED -> chip(model.netSpeed)
        // The viewer's own languages, when some of them are there.
        VodElement.LANGUAGES -> chip(
            listOfNotNull(
                p.audioLanguages.takeIf { it.size >= 2 }?.let { all -> "${t("Audio")}: ${languagesBadge(ofLanguages(all, settings.soundLanguages) { it }.ifEmpty { all })}" },
                p.subtitleLanguages.takeIf { it.isNotEmpty() }?.let { all -> "${t("Subtitles")}: ${languagesBadge(ofLanguages(all, settings.textLanguages) { it }.ifEmpty { all })}" },
            ).joinToString("  ").ifEmpty { null },
        )
        VodElement.NEXT_EPISODE -> words(facts.nextEpisode?.let { tf("Next: %s", it) }, secondary)
        VodElement.PROGRESS -> null
    }
}

private fun vodTag(element: VodElement) = "vodfield_${element.name.lowercase()}"

/** What the layout shows in [places] now, the progress bar apart. */
@Composable
private fun placed(model: VodBarModel, progress: (@Composable () -> Unit)?, places: (InfoBarPlace) -> Boolean): List<Placed<VodElement>> =
    model.settings.infoBar.vodLayout().filter { places(it.place) }.mapNotNull { item ->
        val show = if (item.element == VodElement.PROGRESS) progress else content(model, item.element)
        show?.let { item to it }
    }

/** What the layout puts on the screen apart from the bar. */
@Composable
internal fun vodZones(model: VodBarModel): List<Placed<VodElement>> = placed(model, null) { it.onScreen }

/** Which elements share a row where they stand under each other: the details, and the two names. */
internal fun vodGroup(element: VodElement): Int? = if (element.isDetail) 1 else if (element == VodElement.PLAYLIST || element == VodElement.GROUP) 2 else null

/** The bar: the progress bar above it, among its lines or below it, as the layout says. */
@Composable
internal fun VodBarGrid(model: VodBarModel, progress: @Composable () -> Unit) {
    val at = model.settings.infoBar.vodItem(VodElement.PROGRESS).place
    if (at == InfoBarPlace.TOP) progress()
    val words = placed(model, progress.takeIf { at.isLine }) { it.isLine || it == InfoBarPlace.LEFT_EDGE || it == InfoBarPlace.RIGHT_EDGE }
    if (words.isNotEmpty()) {
        BarGrid(words, picture = VodElement.POSTER, progress = VodElement.PROGRESS, whole = VodElement.TITLE, Modifier.testTag("vod_fields"), gap = if (model.compact) 12.dp else 16.dp)
    }
    if (at == InfoBarPlace.BOTTOM) progress()
}

/** The poster at the bar's edge, with the title's first letter until (or without) the picture. */
@Composable
private fun PosterArt(poster: String?, title: String, width: Dp) {
    val shape = RoundedCornerShape(if (width < 64.dp) 10.dp else 18.dp)
    Box(
        Modifier.width(width).aspectRatio(2f / 3f).clip(shape).background(Tokens.Raised).border(1.dp, Tokens.Outline, shape).testTag("vod_poster"),
        contentAlignment = Alignment.Center,
    ) {
        Text(title.take(1), style = TextStyle(color = Tokens.TextSecondary, fontSize = if (width < 64.dp) 28.sp else 48.sp, fontWeight = FontWeight.Bold))
        RemoteImage(poster, Modifier.fillMaxSize())
    }
}
