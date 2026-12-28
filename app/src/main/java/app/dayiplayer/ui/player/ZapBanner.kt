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
import app.dayiplayer.data.InfoBarDetail
import app.dayiplayer.data.InfoBarElement
import app.dayiplayer.data.InfoBarPlace
import app.dayiplayer.data.InfoBarPrefs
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
    source: SourceNames? = null,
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
            val progress = layout.item(InfoBarElement.PROGRESS).place
            if (progress == InfoBarPlace.TOP) line()
            InfoBarGrid(channel, info, playback, showNumber, now, source, catchup, number, pixels, speed, state, layout, progress = line.takeIf { progress.isLine })
            if (progress == InfoBarPlace.BOTTOM) line()
        }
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
