package app.dayiplayer.ui.player

import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.TvOff
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import androidx.tv.material3.Icon
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dayiplayer.ui.components.Text
import app.dayiplayer.data.NowNext
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.player.PlaybackState
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.rememberNow
import app.dayiplayer.ui.theme.Tokens

/** One option: what it is, and its current value (e.g. "Speed" · "1x"). [icon] and [tint] where the usual ones ([optionIcon]) don't say its state. */
data class OptionItem(val tag: String, val title: String, val value: String?, val icon: ImageVector? = null, val tint: Color? = null, val onClick: () -> Unit)

/** The tiles beside "More". */
internal const val BAR_SLOTS = 7

/**
 * The options in the bar and those behind "More": the first [slots] in the viewer's order, of the [chosen] ones if the
 * viewer chose what the bar holds. "Back to live" is always in the bar, and the last channels never are, as one of them
 * ("Last channel") already can be.
 */
internal fun splitOptions(options: List<OptionItem>, slots: Int = BAR_SLOTS, chosen: Set<String>? = null): Pair<List<OptionItem>, List<OptionItem>> {
    val bar = options.filterNot { it.tag.startsWith("option_recent_") }
        // A phone's "Exit fullscreen" goes where the TV guide goes.
        .filter { chosen == null || it.tag == "option_live" || (if (it.tag == "option_exit_fullscreen") "option_guide" else it.tag) in chosen }
        .sortedBy { it.tag != "option_live" }.take(slots).map { it.tag }.toSet()
    return options.partition { it.tag in bar }
}

/**
 * Fullscreen options (Down, Menu or long-press OK): the channel and what's on, one line for how far it is, and a short bar of
 * the options used most; the others are behind "More". Focus starts on [focusTag], the option used last, so a panel that
 * closes hands focus back to the tile that opened it.
 */
@Composable
fun OptionsPanel(
    channel: ChannelEntity?,
    info: NowNext?,
    playback: PlaybackState,
    showNumber: Boolean,
    /** Settings: the real size (1920×1080) in the badge, and the network speed text; as on the banner. */
    pixels: Boolean = false,
    speed: String? = null,
    requestInfo: (String) -> Unit,
    /** What the bar holds, "More" included. */
    options: List<OptionItem>,
    focusTag: String,
    /** Shown between the channel details and the tiles (the seek bar). */
    line: @Composable () -> Unit = {},
    /** Watching a catch-up: the details show that programme, not the one on air now. */
    catchup: app.dayiplayer.player.PlayerController.CatchupPlay? = null,
    /** The channel's place in a group that counts from 1 (discussion #56); null shows its own number. */
    number: Int? = null,
    /** A tile was used (before its own action). */
    onUse: (tag: String) -> Unit = {},
    /** "Loop lists": Right on the last tile goes to the first, Left on the first to the last (Reddit). */
    wrap: Boolean = false,
    /** A card was held (OK or a finger): its menu. */
    onHold: (tag: String) -> Unit = {},
    /** "Show playlist and group name" (Settings): the line over the channel (Reddit). */
    source: SourceNames? = null,
    state: LiveState = LiveState(),
    layout: app.dayiplayer.data.InfoBarPrefs = app.dayiplayer.data.InfoBarPrefs(),
) {
    val now = rememberNow()
    LaunchedEffect(channel?.epgRef) { channel?.epgRef?.let(requestInfo) }
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(0f to Color.Transparent, 0.4f to Color.Transparent, 0.62f to Tokens.ScrimSoft, 1f to Tokens.Scrim))
            .testTag("options_panel"),
        contentAlignment = Alignment.BottomStart,
    ) {
        Column(Modifier.fillMaxWidth().padding(start = Tokens.SafeMargin, end = Tokens.SafeMargin, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // The line stays here even when the info bar has it off: it is what rewinds.
            val progress = layout.item(app.dayiplayer.data.InfoBarElement.PROGRESS).place
            val top = progress == app.dayiplayer.data.InfoBarPlace.TOP
            val between = channel != null && progress.isLine
            if (top) line()
            channel?.let { InfoBarGrid(infoBarPlaced(it, info, playback, showNumber, now, source, catchup, number, pixels, speed, state, layout, progress = line.takeIf { between })) }
            if (!top && !between) line()
            OptionTiles(options, focusTag, onUse, wrap, onHold = onHold)
        }
    }
}

/** The bar's tiles, all of one width, with the focus on [focusTag] when they appear ([takeFocus]). */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun OptionTiles(options: List<OptionItem>, focusTag: String, onUse: (String) -> Unit, wrap: Boolean = false, takeFocus: Boolean = true, onHold: (String) -> Unit = {}) {
    val tags = options.map { it.tag }
    val focuses = remember(tags) { tags.associateWith { FocusRequester() } }
    // An option that is behind "More" leaves the focus there.
    val start = focusTag.takeIf { it in tags } ?: "option_more".takeIf { it in tags } ?: tags.firstOrNull()
    var focusedTag by remember { mutableStateOf<String?>(null) }
    // Also when the focused tile goes away (GitHub #82: "Back to live" removes itself): the remote would do nothing.
    LaunchedEffect(focuses) {
        if (takeFocus && (focusedTag == null || focusedTag !in focuses)) focuses[start]?.let { focusSoon(it) }
    }
    Row(
        Modifier.fillMaxWidth()
            .onPreviewKeyEvent { e ->
                val target = when {
                    !wrap || tags.size < 2 || e.type != KeyEventType.KeyDown || e.nativeKeyEvent.repeatCount != 0 -> null
                    e.key == Key.DirectionRight && focusedTag == tags.last() -> tags.first()
                    e.key == Key.DirectionLeft && focusedTag == tags.first() -> tags.last()
                    else -> null
                } ?: return@onPreviewKeyEvent false
                focuses.getValue(target).tryFocus()
                true
            }
            // Down from the line comes back to the tile it was left from, not to the one under the line's middle.
            .focusProperties { onEnter = { if (requestedFocusDirection != FocusDirection.Enter) focuses[focusedTag ?: start]?.tryFocus() } }
            .focusGroup()
            .testTag("options_bar"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { o ->
            // Keyed: the focus goes with a card that was moved.
            androidx.compose.runtime.key(o.tag) {
                OptionTile(
                    o, onUse,
                    Modifier.weight(1f).height(76.dp).focusRequester(focuses.getValue(o.tag)).onFocusChanged { if (it.isFocused) focusedTag = o.tag },
                    onHold,
                )
            }
        }
        // Fewer options keep the width they always have.
        if (options.size <= BAR_SLOTS) Spacer(Modifier.weight((BAR_SLOTS + 1 - options.size).toFloat()))
    }
}

/** One option: its icon, name and current value. */
@Composable
internal fun OptionTile(option: OptionItem, onUse: (String) -> Unit, modifier: Modifier = Modifier, onHold: (String) -> Unit = {}) {
    FocusSurface(
        onClick = { onUse(option.tag); option.onClick() },
        onLongClick = holdAction(option.tag, onHold),
        modifier = modifier.testTag(option.tag),
        container = Tokens.Raised.copy(alpha = 0.85f),
        shape = Tokens.SmallShape,
    ) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        ) {
            Icon(option.icon ?: optionIcon(option.tag), contentDescription = null, tint = option.tint ?: Tokens.Text, modifier = Modifier.size(22.dp))
            // A long name (other languages, the Teletext letters) goes on in a second line.
            Text(option.title, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, style = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold, lineHeight = 14.sp))
            option.value?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, style = TextStyle(color = Tokens.TextSecondary, fontSize = 11.sp)) }
        }
    }
}

/** What holding a card does: a menu for the cards the viewer can move, and for "More" the screen with all of them. */
internal fun holdAction(tag: String, onHold: (String) -> Unit): (() -> Unit)? =
    if (tag == "option_more" || tag in app.dayiplayer.data.DEFAULT_OPTION_CARDS) ({ onHold(tag) }) else null

/** [base] with three times its touch slop: a shaky tap stays a tap (GitHub #155). */
internal class SteadyTapConfiguration(private val base: androidx.compose.ui.platform.ViewConfiguration) : androidx.compose.ui.platform.ViewConfiguration by base {
    override val touchSlop: Float get() = base.touchSlop * 3
}

/** The icon for an options tile, by its tag. */
fun optionIcon(tag: String): ImageVector = when (tag) {
    "option_channels" -> Icons.Rounded.ViewList
    "option_guide" -> Icons.Rounded.CalendarMonth
    "option_exit_fullscreen" -> Icons.Rounded.FullscreenExit
    "option_exit" -> Icons.AutoMirrored.Rounded.ExitToApp
    "option_library" -> Icons.Rounded.Movie
    "option_series" -> Icons.Rounded.Tv
    "option_recordings" -> Icons.Rounded.VideoLibrary
    "option_archive" -> Icons.Rounded.History // the guide's ↺ (GitHub #16)
    "option_playpause" -> Icons.Rounded.Pause
    "option_from_start" -> Icons.Rounded.Replay
    "option_live" -> Icons.Rounded.LiveTv
    "option_reload" -> Icons.Rounded.Refresh
    "option_previous", "option_recent_1", "option_recent_2", "option_recent_3" -> Icons.Rounded.SkipPrevious
    "option_sound" -> Icons.Rounded.Subtitles
    "option_sources" -> Icons.Rounded.Layers
    "option_this_game" -> Icons.Rounded.SportsSoccer
    "option_speed" -> Icons.Rounded.Speed
    "option_pip" -> Icons.Rounded.PictureInPictureAlt
    "option_display" -> Icons.Rounded.AspectRatio
    "option_zoom" -> Icons.Rounded.ZoomIn
    "option_quality" -> Icons.Rounded.HighQuality
    "option_stats" -> Icons.Rounded.QueryStats
    "option_sleep" -> Icons.Rounded.Bedtime
    "option_screen_off" -> Icons.Rounded.TvOff
    "option_record" -> Icons.Rounded.FiberManualRecord
    "option_multiview" -> Icons.Rounded.GridView
    "option_favorite" -> Icons.Rounded.Star
    "option_external" -> Icons.Rounded.OpenInNew
    "option_channel" -> Icons.Rounded.Tune
    "option_search" -> Icons.Rounded.Search
    "option_assistant" -> Icons.Rounded.AutoAwesome
    "option_settings" -> Icons.Rounded.Settings
    else -> Icons.Rounded.MoreHoriz
}
