package app.dayiplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import app.dayiplayer.data.InfoBarAlign
import app.dayiplayer.data.InfoBarElement
import app.dayiplayer.data.InfoBarPrefs
import app.dayiplayer.ui.components.rememberNow
import app.dayiplayer.ui.theme.ThemeState
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.components.formatTime
import app.dayiplayer.data.NowNext
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.player.PlaybackState
import app.dayiplayer.player.PlayerController
import app.dayiplayer.ui.components.ChannelLogo
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.NameText
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens

/** The options that are buttons at the top right of the touch controls; an upright phone has no room there for the favourite. */
private fun cornerOptions(wide: Boolean) = listOfNotNull("option_favorite".takeIf { wide }, "option_pip", "option_channels")

@Composable
internal fun wideScreen(): Boolean = LocalConfiguration.current.screenWidthDp >= 600

/** Narrow or low screens (phones) get a row of pills instead of tiles. */
@Composable
internal fun touchPills(): Boolean = LocalConfiguration.current.let { it.screenWidthDp < 600 || it.screenHeightDp < 480 }

/**
 * [splitOptions] for the touch controls: play and pause is in the middle and the [cornerOptions] are at the top, so neither
 * takes a place in the bar or in "More".
 */
internal fun splitTouchOptions(options: List<OptionItem>, pills: Boolean, wide: Boolean, chosen: Set<String>? = null): Pair<List<OptionItem>, List<OptionItem>> =
    splitOptions(options.filterNot { it.tag == "option_playpause" || it.tag in cornerOptions(wide) }, if (pills) BAR_SLOTS - 2 else BAR_SLOTS, chosen)

/**
 * The options on a touch screen: the way back, the channel and a few buttons at the top, play and the 10-second steps in the
 * middle, and the line with the same short bar as on TV at the bottom. A tap beside them closes them.
 */
@Composable
internal fun TouchControls(
    channel: ChannelEntity?,
    info: NowNext?,
    playback: PlaybackState,
    showNumber: Boolean,
    number: Int?,
    catchup: PlayerController.CatchupPlay?,
    state: LiveState,
    /** All options that show; the corner's are picked from here. */
    options: List<OptionItem>,
    /** What the bar holds, "More" included. */
    bar: List<OptionItem>,
    pixels: Boolean,
    speed: String?,
    source: SourceNames?,
    requestInfo: (String) -> Unit,
    onUse: (String) -> Unit,
    onBack: () -> Unit,
    onPlayPause: () -> Unit,
    /** Null: the channel can't be moved back in. */
    onRewind: (() -> Unit)?,
    /** Null at the live picture. */
    onForward: (() -> Unit)?,
    line: @Composable () -> Unit,
    layout: InfoBarPrefs = InfoBarPrefs(),
    /** A card in the bar was held: its menu. */
    onHold: (String) -> Unit = {},
) {
    LaunchedEffect(channel?.epgRef) { channel?.epgRef?.let(requestInfo) }
    val pills = touchPills()
    val wide = wideScreen()
    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(0f to Tokens.Scrim, 0.3f to Tokens.ScrimSoft, 0.65f to Tokens.ScrimSoft, 1f to Tokens.Scrim))
            .testTag("options_panel")
            .displayCutoutPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        val now = rememberNow()
        // As "Player layout" has it. The bar is at the top until something is laid out around the screen; then the top
        // is that, and the bar sits over the progress line.
        val placed = channel?.let { infoBarPlaced(it, info, playback, showNumber, now, source, catchup, number, pixels, speed, state, layout, compact = true) }.orEmpty()
        val spread = layout.usesScreen
        Row(Modifier.align(Alignment.TopStart).fillMaxWidth(), verticalAlignment = if (spread) Alignment.Top else Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RoundButton(Icons.AutoMirrored.Rounded.ArrowBack, t("Back"), "touch_back", onClick = onBack)
            when {
                spread -> Box(Modifier.weight(1f)) { TopZone(placed, ::liveGroup, InfoBarElement.NAME, Modifier.fillMaxWidth().testTag("zone_top")) }
                channel != null -> InfoBarGrid(placed, Modifier.weight(1f), compact = true)
                else -> Box(Modifier.weight(1f))
            }
            cornerOptions(wide).forEach { tag ->
                options.firstOrNull { it.tag == tag }?.let { o ->
                    RoundButton(o.icon ?: optionIcon(tag), o.title, tag, tint = o.tint ?: Tokens.Text) { onUse(tag); o.onClick() }
                }
            }
        }
        SideZone(placed, InfoBarAlign.LEFT, ::liveGroup, Modifier.align(Alignment.CenterStart))
        SideZone(placed, InfoBarAlign.RIGHT, ::liveGroup, Modifier.align(Alignment.CenterEnd))
        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(36.dp)) {
            // An empty place of the same size keeps the play button in the middle.
            onRewind?.let { RoundButton(Icons.Rounded.Replay10, t("Back 10 seconds"), "seek_back", 52.dp, onClick = it) } ?: Box(Modifier.size(52.dp))
            RoundButton(
                if (playback.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (playback.isPaused) t("Play") else t("Pause"),
                "option_playpause", 68.dp, onClick = onPlayPause,
            )
            onForward?.let { RoundButton(Icons.Rounded.Forward10, t("Forward 10 seconds"), "seek_forward", 52.dp, onClick = it) } ?: Box(Modifier.size(52.dp))
        }
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (pills) 6.dp else 12.dp)) {
            if (spread && channel != null) InfoBarGrid(placed, Modifier.fillMaxWidth(), compact = true)
            line()
            if (pills) OptionPills(bar, onUse, onHold) else OptionTiles(bar, "", onUse, takeFocus = false, onHold = onHold)
        }
    }
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, tag: String, size: Dp = 44.dp, tint: Color = Tokens.Text, onClick: () -> Unit) {
    FocusSurface(onClick = onClick, modifier = Modifier.size(size).testTag(tag), container = Tokens.ScrimSoft, shape = Tokens.PillShape, scale = 1f) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.align(Alignment.Center).size(size * 0.55f))
    }
}

/** The bar on a phone: icon, name and value beside each other, moved sideways when they don't all fit. */
@Composable
private fun OptionPills(options: List<OptionItem>, onUse: (String) -> Unit, onHold: (String) -> Unit) {
    val touch = LocalViewConfiguration.current
    val steady = remember(touch) { SteadyTapConfiguration(touch) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag("options_bar"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            CompositionLocalProvider(LocalViewConfiguration provides steady) {
                FocusSurface(
                    onClick = { onUse(o.tag); o.onClick() }, onLongClick = holdAction(o.tag, onHold), modifier = Modifier.testTag(o.tag),
                    container = Tokens.Raised.copy(alpha = 0.85f), shape = Tokens.PillShape, scale = 1f,
                ) {
                    Row(
                        Modifier.heightIn(min = 44.dp).padding(horizontal = 14.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(o.icon ?: optionIcon(o.tag), contentDescription = null, tint = o.tint ?: Tokens.Text, modifier = Modifier.size(20.dp))
                        Column(Modifier.widthIn(max = 170.dp)) {
                            Text(o.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold))
                            o.value?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = 11.sp)) }
                        }
                    }
                }
            }
        }
    }
}
