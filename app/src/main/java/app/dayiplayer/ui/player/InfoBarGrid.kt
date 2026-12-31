package app.dayiplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.dayiplayer.data.InfoBarAlign
import app.dayiplayer.data.InfoBarElement
import app.dayiplayer.data.InfoBarItem
import app.dayiplayer.data.InfoBarPlace
import app.dayiplayer.data.InfoBarPrefs
import app.dayiplayer.data.NowNext
import app.dayiplayer.player.PlaybackState
import app.dayiplayer.player.PlayerController
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.ui.components.ChannelLogo
import app.dayiplayer.ui.components.Clock
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.components.formatTime
import app.dayiplayer.ui.components.minutesLeft
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens

/** The playlist's and the group's name. [note]: the playlist's place says where the channel plays from, which always shows. */
data class SourceNames(val playlist: String?, val group: String?, val note: Boolean = false)

/**
 * The info bar's words, logo and clock, each element with what draws it and where [layout] puts it. Elements with
 * nothing to say are left out.
 */
@Composable
internal fun infoBarPlaced(
    channel: ChannelEntity,
    info: NowNext?,
    playback: PlaybackState,
    showNumber: Boolean,
    now: Long,
    source: SourceNames?,
    catchup: PlayerController.CatchupPlay?,
    number: Int?,
    pixels: Boolean,
    speed: String?,
    state: LiveState,
    layout: InfoBarPrefs,
    /** The touch options: smaller. */
    compact: Boolean = false,
    /** The progress bar, when [layout] puts it between the lines. */
    progress: (@Composable () -> Unit)? = null,
): List<Placed<InfoBarElement>> {
    // On touch the line under the bar has the times, so the clock and the time left stay out of it until the viewer
    // has laid things out around the screen.
    val thin = compact && !layout.usesScreen
    val badges = app.dayiplayer.ui.theme.ThemeState.showStreamBadges
    val current = info?.now
    val next = info?.next?.takeIf { catchup == null }
    val secondary = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize)

    fun detail(element: InfoBarElement): String? = when (element) {
        InfoBarElement.RESOLUTION -> playback.videoHeight.takeIf { it > 0 }?.let { if (pixels && playback.videoWidth > 0) "${playback.videoWidth}×$it" else resolutionLabel(it) }
        InfoBarElement.FPS -> playback.frameRate?.let { "${"%.0f".format(it)} fps" }
        InfoBarElement.VIDEO -> playback.videoCodecLabel
        InfoBarElement.AUDIO -> playback.audioLabel
        InfoBarElement.SPEED -> speed
        InfoBarElement.LANGUAGES -> listOfNotNull(
            playback.audioLanguages.takeIf { it.size >= 2 }?.let { "${t("Audio")}: ${languagesBadge(it)}" },
            playback.subtitleLanguages.takeIf { it.isNotEmpty() }?.let { "${t("Subtitles")}: ${languagesBadge(it)}" },
        ).joinToString("  ").ifEmpty { null }
        else -> null
    }

    /** Null: nothing to show for it now. */
    @Composable
    fun content(element: InfoBarElement): (@Composable () -> Unit)? {
        fun words(text: String?, style: TextStyle): (@Composable () -> Unit)? =
            text?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = style) } }
        return when (element) {
            InfoBarElement.LOGO -> ({ ChannelLogo(channel, if (compact) 40.dp else 64.dp) })
            InfoBarElement.PLAYLIST -> words(source?.playlist?.ifEmpty { null }, secondary)
            InfoBarElement.GROUP -> words(source?.group?.ifEmpty { null }, secondary)
            InfoBarElement.NUMBER -> words(
                if (showNumber) "${number ?: channel.number}" else null,
                TextStyle(color = Tokens.Cyan, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.Bold),
            )
            InfoBarElement.NAME -> ({
                app.dayiplayer.ui.components.MarkedName(channel.playlistId) { m ->
                    Text(channel.name, modifier = m, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = if (compact) Tokens.HeadingSize else Tokens.TitleSize, fontWeight = FontWeight.SemiBold))
                }
            })
            InfoBarElement.LIVE -> ({ LiveStateLabel(state) })
            InfoBarElement.NOW -> {
                // GitHub #229 (upstream): from the archive, the programme being watched, not the one on air now.
                val title = if (catchup != null) catchup.title ?: t("Catch-up") else current?.title
                val style = TextStyle(color = if (title != null) Tokens.Text else Tokens.TextSecondary, fontSize = Tokens.BodySize, fontWeight = FontWeight.Medium)
                // Discussion #212: a channel with no guide linked at all never gets one: nothing is said there.
                words(title ?: if (compact || channel.epgRef == null) null else t("No programme information"), style)
            }
            InfoBarElement.NEXT -> words(next?.let { tf("Next: %s  %s", formatTime(it.startMs), it.title) }, secondary)
            InfoBarElement.CLOCK -> if (thin) null else ({ Clock(TextStyle(color = Tokens.Text, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.Medium)) })
            InfoBarElement.TIME_LEFT -> words(
                current?.takeIf { catchup == null && !thin }?.let { tf("%d min left", minutesLeft(it.stopMs, now)) },
                secondary,
            )
            InfoBarElement.PROGRESS -> progress
            else -> detail(element)?.takeIf { badges }?.let { label ->
                {
                    Text(
                        label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = secondary.copy(fontWeight = FontWeight.Medium),
                        modifier = Modifier.testTag("detail_${element.name.lowercase()}").background(Tokens.Raised, Tokens.SmallShape).padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }

    // A note about where the channel plays from shows even with the playlist's name off.
    val items = layout.layout().map {
        if (source?.note == true && it.element == InfoBarElement.PLAYLIST && it.place == InfoBarPlace.OFF) it.copy(place = InfoBarPlace.LINE1) else it
    }
    return items.filter { it.place != InfoBarPlace.OFF }
        .mapNotNull { item -> content(item.element)?.let { item to it } }
}

/** Which elements share a row where they stand under each other: the details, and the two names. */
internal fun liveGroup(element: InfoBarElement): Int? = if (element.isDetail) 1 else if (element.isSource) 2 else null

/** The bar of [infoBarPlaced]'s edges and lines. A line or column with nothing in it is not there. */
@Composable
internal fun InfoBarGrid(placed: List<Placed<InfoBarElement>>, modifier: Modifier = Modifier, compact: Boolean = false) {
    BarGrid(
        placed, picture = InfoBarElement.LOGO, progress = InfoBarElement.PROGRESS, whole = InfoBarElement.NAME,
        modifier.testTag("infobar_fields"), gap = if (compact) 12.dp else 16.dp,
    )
}

/** An element where it is, with what draws it. */
internal typealias Placed<E> = Pair<InfoBarItem<E>, @Composable () -> Unit>

/**
 * A bar's edges and lines. [picture] (the logo, the poster) stands at the outer end of its edge; [progress] goes under
 * its line's words, as wide as the lines; [whole] is the name others make way for.
 */
@Composable
internal fun <E> BarGrid(placed: List<Placed<E>>, picture: E, progress: E, whole: E, modifier: Modifier = Modifier, gap: Dp = 16.dp) {
    @Composable
    fun edge(place: InfoBarPlace, end: Boolean) {
        val here = placed.filter { it.first.place == place }
        val image = here.firstOrNull { it.first.element == picture }
        val rest = here.filter { it !== image }
        if (!end) image?.let { sizedContent(it.first.size, it.second)() }
        if (rest.isNotEmpty()) {
            Column(Modifier.widthIn(max = 220.dp), horizontalAlignment = if (end) Alignment.End else Alignment.Start, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                rest.forEach { sizedContent(it.first.size, it.second)() }
            }
        }
        if (end) image?.let { sizedContent(it.first.size, it.second)() }
    }

    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
        edge(InfoBarPlace.LEFT_EDGE, end = false)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            InfoBarPlace.entries.filter { it.isLine }.forEach { line ->
                val here = placed.filter { it.first.place == line }
                BarLine(here.filter { it.first.element != progress }, whole)
                // As wide as the lines, so it goes under what shares its line.
                here.firstOrNull { it.first.element == progress }?.second?.invoke()
            }
        }
        edge(InfoBarPlace.RIGHT_EDGE, end = true)
    }
}

/** One line's elements, each on its side; nothing when there are none. */
@Composable
internal fun <E> BarLine(words: List<Placed<E>>, whole: E) {
    if (words.isNotEmpty()) InfoLine { words.forEach { (item, show) -> Box(Modifier.layoutId(Slot(item.align, whole = item.element == whole))) { sizedContent(item.size, show)() } } }
}

/** An element's side; [whole]: the channel's name, which others make way for before it is cut. */
internal data class Slot(val align: InfoBarAlign, val whole: Boolean = false)

private fun slot(m: androidx.compose.ui.layout.Measurable) = m.layoutId as Slot

/** Narrower than this, a text cut short says too little: it goes on a line of its own. */
private val MIN_TEXT = 120.dp

/**
 * Elements beside each other, each on its side ([layoutId]: a [Slot]). When they don't all fit, the widest are cut
 * short; when that would leave less than [MIN_TEXT] of one, as on an upright phone, the rest goes on another line.
 */
@Composable
internal fun InfoLine(
    /** Its pieces hang from the top; else they are centred on each other. */
    top: Boolean = false,
    content: @Composable () -> Unit,
) {
    Layout(content) { measurables, constraints ->
        val width = constraints.maxWidth
        val gap = 10.dp.roundToPx()
        val least = MIN_TEXT.roundToPx()
        val wanted = measurables.map { it.maxIntrinsicWidth(Constraints.Infinity) }
        val rows = mutableListOf<MutableList<Int>>()
        var used = 0
        // Left, middle, right, so what wraps is what stood furthest right.
        for (i in measurables.indices.filter { wanted[it] > 0 }.sortedBy { slot(measurables[it]).align.ordinal }) {
            val need = minOf(wanted[i], if (slot(measurables[i]).whole) width else least, width)
            if (rows.isEmpty() || used + gap + need > width) {
                rows += mutableListOf(i)
                used = need
            } else {
                rows.last() += i
                used += gap + need
            }
        }
        val laid = rows.map { row ->
            // Room is shared from the narrowest up: each takes what it wants or an equal share of what is left.
            var room = width - gap * (row.size - 1)
            var left = row.size
            val widths = HashMap<Int, Int>()
            // The one kept whole takes its room first.
            row.sortedWith(compareBy({ !slot(measurables[it]).whole }, { wanted[it] })).forEach { i ->
                val w = if (slot(measurables[i]).whole) minOf(wanted[i], room - row.filter { it != i }.sumOf { minOf(wanted[it], least) }) else minOf(wanted[i], room / left)
                widths[i] = w
                room -= w
                left--
            }
            row.map { i -> slot(measurables[i]).align to measurables[i].measure(Constraints(maxWidth = widths.getValue(i))) }
        }
        val between = 3.dp.roundToPx()
        val heights = laid.map { row -> row.maxOf { it.second.height } }
        val height = heights.sum() + between * (laid.size - 1).coerceAtLeast(0)
        layout(width, height.coerceAtLeast(0)) {
            var y = 0
            laid.forEachIndexed { n, row ->
                fun widthOf(align: InfoBarAlign) = row.filter { it.first == align }.let { g -> g.sumOf { it.second.width } + gap * (g.size - 1).coerceAtLeast(0) }
                val leftEnd = widthOf(InfoBarAlign.LEFT).let { if (it > 0) it + gap else 0 }
                val rightStart = width - widthOf(InfoBarAlign.RIGHT)
                val middle = widthOf(InfoBarAlign.MIDDLE)
                val xs = mutableMapOf(
                    InfoBarAlign.LEFT to 0,
                    InfoBarAlign.MIDDLE to ((width - middle) / 2).coerceAtMost(rightStart - gap - middle).coerceAtLeast(leftEnd),
                    InfoBarAlign.RIGHT to rightStart,
                )
                row.forEach { (align, item) ->
                    val x = xs.getValue(align)
                    item.placeRelative(x, y + if (top) 0 else (heights[n] - item.height) / 2)
                    xs[align] = x + item.width + gap
                }
                y += heights[n] + between
            }
        }
    }
}
