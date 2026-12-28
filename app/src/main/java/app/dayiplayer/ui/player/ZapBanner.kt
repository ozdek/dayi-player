package app.dayiplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dayiplayer.ui.components.Text
import app.dayiplayer.data.DetailsPlace
import app.dayiplayer.data.InfoBarDetail
import app.dayiplayer.data.InfoBarLine
import app.dayiplayer.data.InfoBarPrefs
import app.dayiplayer.data.LivePlace
import app.dayiplayer.data.NumberPlace
import app.dayiplayer.data.ProgressPlace
import app.dayiplayer.data.SidePlace
import app.dayiplayer.data.NowNext
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.player.PlaybackState
import app.dayiplayer.ui.components.ChannelLogo
import app.dayiplayer.ui.components.Clock
import app.dayiplayer.ui.components.formatTime
import app.dayiplayer.ui.components.minutesLeft
import app.dayiplayer.ui.components.rememberNow
import app.dayiplayer.ui.theme.Tokens
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf

/** Bottom info bar shown while zapping: channel, now/next, progress and stream badges. */
@Composable
fun ZapBanner(
    channel: ChannelEntity,
    info: NowNext?,
    playback: PlaybackState,
    showNumber: Boolean,
    requestInfo: (String) -> Unit,
    modifier: Modifier = Modifier,
    source: String? = null,
    catchup: app.dayiplayer.player.PlayerController.CatchupPlay? = null,
    /** The channel's place in a group that counts from 1 (discussion #56); null shows its own number. */
    number: Int? = null,
    /** Settings: the real size (1920×1080) in the badge; the network speed text, when shown. */
    pixels: Boolean = false,
    speed: String? = null,
    /** The one line of the banner, under the channel's details as in the options, so opening them moves nothing. */
    line: @Composable () -> Unit = {},
    state: LiveState = LiveState(),
    layout: InfoBarPrefs = InfoBarPrefs(),
) {
    LaunchedEffect(channel.epgRef) { channel.epgRef?.let(requestInfo) }
    val now = rememberNow()
    Box(
        modifier
            .fillMaxWidth()
            .background(if (app.dayiplayer.ui.theme.ThemeState.solidInfoBar) Brush.verticalGradient(listOf(Color.Black, Color.Black)) else Brush.verticalGradient(0f to Color.Transparent, 0.3f to Tokens.Scrim, 1f to Tokens.Scrim))
            // ↑ Dark behind all the words, fading only above them: the even fade left the channel name on its faintest part (Reddit, Tokyotree).
            .padding(start = Tokens.SafeMargin, end = Tokens.SafeMargin, top = 64.dp, bottom = 36.dp)
            .testTag("zap_banner"),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (layout.progress == ProgressPlace.TOP) line()
            ChannelInfo(channel, info, playback, showNumber, now, source, catchup, number, pixels, speed, state, layout)
            if (layout.progress == ProgressPlace.BOTTOM) line()
        }
    }
}

/** Narrower than this, the badges would leave the channel's name no room. */
private const val BADGES_FROM_DP = 600

/**
 * Logo, number and name, whether it is live, stream badges, the programme and the one after it, and the clock with what is left
 * of the programme, each where [layout] puts it. When it starts and ends is on the line under or over it.
 */
@Composable
fun ChannelInfo(
    channel: ChannelEntity, info: NowNext?, playback: PlaybackState, showNumber: Boolean, now: Long, source: String? = null,
    catchup: app.dayiplayer.player.PlayerController.CatchupPlay? = null, number: Int? = null, pixels: Boolean = false, speed: String? = null,
    state: LiveState = LiveState(), layout: InfoBarPrefs = InfoBarPrefs(),
) {
    val wide = LocalConfiguration.current.screenWidthDp >= BADGES_FROM_DP
    val badges = app.dayiplayer.ui.theme.ThemeState.showStreamBadges
    val current = info?.now
    // "Under the clock" without a clock is beside the name.
    val liveByName = layout.live == LivePlace.NAME || layout.live == LivePlace.CLOCK && layout.clock == SidePlace.OFF

    @Composable
    fun clockColumn(end: Boolean) {
        Column(horizontalAlignment = if (end) Alignment.End else Alignment.Start, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Clock(TextStyle(color = Tokens.Text, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.Medium))
            if (catchup == null && current != null) {
                Text(tf("%d min left", minutesLeft(current.stopMs, now)), maxLines = 1, softWrap = false, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
            }
            if (layout.live == LivePlace.CLOCK) LiveStateLabel(state)
        }
    }

    @Composable
    fun channelNumber() {
        Text("${number ?: channel.number}", style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.Bold))
    }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        if (layout.logo == SidePlace.LEFT) ChannelLogo(channel, 64.dp)
        if (layout.clock == SidePlace.LEFT) clockColumn(end = false)
        // The words lean towards the logo.
        Column(Modifier.weight(1f), horizontalAlignment = if (layout.logo == SidePlace.RIGHT) Alignment.End else Alignment.Start, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            layout.lines().forEach { row ->
                when (row) {
                    // "Show playlist and group name"
                    InfoBarLine.SOURCE -> source?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize)) }
                    InfoBarLine.NAME -> {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (showNumber && layout.number == NumberPlace.BEFORE) channelNumber()
                            Text(channel.name, Modifier.weight(1.2f, fill = false), style = TextStyle(color = Tokens.Text, fontSize = Tokens.TitleSize, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (showNumber && layout.number == NumberPlace.AFTER) channelNumber()
                            if (liveByName) LiveStateLabel(state)
                            if (layout.details == DetailsPlace.NAME && wide && badges) Badges(playback, pixels, speed, modifier = Modifier.weight(1f, fill = false), order = layout.details())
                        }
                        // An upright phone has no room beside the name: the details go under it.
                        if (layout.details == DetailsPlace.NAME && !wide && badges) Badges(playback, pixels, speed, order = layout.details(), lines = 2)
                    }
                    InfoBarLine.DETAILS -> if (layout.details == DetailsPlace.LINE && badges) Badges(playback, pixels, speed, order = layout.details())
                    InfoBarLine.NOW -> {
                        val title = if (catchup != null) catchup.title ?: t("Catch-up") else current?.title
                        // GitHub #229 (upstream): from the archive, the programme being watched, not the one on air now.
                        Text(
                            title ?: t("No programme information"),
                            style = TextStyle(color = if (title != null) Tokens.Text else Tokens.TextSecondary, fontSize = Tokens.BodySize, fontWeight = FontWeight.Medium),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    InfoBarLine.NEXT -> info?.next?.takeIf { catchup == null }?.let { next ->
                        Text(tf("Next: %s  %s", formatTime(next.startMs), next.title), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (layout.clock == SidePlace.RIGHT) clockColumn(end = true)
        if (layout.logo == SidePlace.RIGHT) ChannelLogo(channel, 64.dp)
    }
}

/** What the stream is like. Badges that don't fit one line are left out, the last ones first. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Badges(p: PlaybackState, pixels: Boolean, speed: String?, sound: List<String> = emptyList(), text: List<String> = emptyList(), modifier: Modifier = Modifier, order: List<InfoBarDetail> = InfoBarDetail.entries, lines: Int = 1) {
    val labels = buildList {
        order.forEach { detail ->
            when (detail) {
                InfoBarDetail.RESOLUTION -> if (p.videoHeight > 0) add(if (pixels && p.videoWidth > 0) "${p.videoWidth}×${p.videoHeight}" else resolutionLabel(p.videoHeight))
                InfoBarDetail.FPS -> p.frameRate?.let { add("${"%.0f".format(it)} fps") }
                InfoBarDetail.VIDEO -> p.videoCodecLabel?.let { add(it) }
                InfoBarDetail.AUDIO -> p.audioLabel?.let { add(it) }
            }
        }
        speed?.let { add(it) }
        // Which sound tracks and subtitles the channel has.
        if (p.audioLanguages.size >= 2) add("${t("Audio")}: ${languagesBadge(ofLanguages(p.audioLanguages, sound) { it }.ifEmpty { p.audioLanguages })}")
        if (p.subtitleLanguages.isNotEmpty()) add("${t("Subtitles")}: ${languagesBadge(ofLanguages(p.subtitleLanguages, text) { it }.ifEmpty { p.subtitleLanguages })}")
    }
    FlowRow(modifier.testTag("stream_badges"), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp), maxLines = lines) {
        labels.forEach {
            Text(
                it, maxLines = 1,
                style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Medium),
                modifier = Modifier.background(Tokens.Raised, Tokens.SmallShape).padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

/** The [items] in one of [languages], in that order; none when no language is asked for or none matches. */
internal fun <T> ofLanguages(items: List<T>, languages: List<String>, languageOf: (T) -> String?): List<T> {
    fun base(code: String) = java.util.Locale.forLanguageTag(code).language
    val wanted = languages.map(::base)
    fun place(item: T) = languageOf(item)?.let { wanted.indexOf(base(it)) } ?: -1
    return items.filter { place(it) >= 0 }.sortedBy(::place)
}

/** "DE · EN" for tracks' languages, each once; how many tracks there are when none says its language. */
internal fun languagesBadge(languages: List<String?>): String =
    languages.mapNotNull { l -> l?.let { java.util.Locale.forLanguageTag(it).language.uppercase().takeIf { s -> s.length in 2..3 && s != "UND" && s != "MUL" } } }
        .distinct().joinToString(" · ").ifEmpty { languages.size.toString() }

fun resolutionLabel(height: Int) = when {
    height >= 2000 -> "4K"
    height >= 1000 -> "1080p"
    height >= 700 -> "720p"
    height >= 540 -> "576p"
    else -> "${height}p"
}
