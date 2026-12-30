package app.dayiplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import app.dayiplayer.ui.components.Text
import app.dayiplayer.player.PlaybackEngine
import app.dayiplayer.player.SeekInfo
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.ProgressLine
import app.dayiplayer.ui.components.formatTime
import app.dayiplayer.ui.components.progressOf
import app.dayiplayer.ui.components.rememberNow
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.delay
import java.util.Locale

private const val STEP_MS = 10_000L

/**
 * Seek bar for streams that can be moved through (films, live channels with a rewind window). Shows
 * nothing for ordinary live channels. Touch: tap or drag the line, or the 10-second buttons. TV: with the
 * line focused, Left/Right move 10 seconds. [interactive] false only shows where playback is.
 * [span]: the archived programme (start, stop in epoch ms) being watched: the bar then reads as clock
 * times, so it covers the whole programme the guide announced, not just the part the server served.
 * [onLive]: back to the channel live from an archived programme (a "Live" button on touch screens).
 * [programme]: the programme on air (start, stop) on a live channel: the bar then covers that programme. It only shows how
 * far it is, unless the channel has a rewind window: then the bar moves within that window.
 */
@Composable
fun SeekBar(
    engine: PlaybackEngine,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    onUse: () -> Unit = {},
    span: Pair<Long, Long>? = null,
    onLive: (() -> Unit)? = null,
    archiveSkipSec: Int? = null,
    /** The 10-second buttons beside the line on touch screens; false where the screen has its own (the film player). */
    stepButtons: Boolean = true,
    programme: Pair<Long, Long>? = null,
    /** Moved with the arrow keys: TVs, and boxes with a remote that count as a tablet. */
    keys: Boolean = LocalFormFactor.current == FormFactor.TV,
) = SeekBar(engine, rememberSeekScrub(engine), modifier, interactive, onUse, span, onLive, archiveSkipSec, stepButtons, programme, keys)

/** [SeekBar] on a screen that seeks with its own keys too: it shows [scrub]'s place. */
@Composable
internal fun SeekBar(
    engine: PlaybackEngine,
    scrub: SeekScrub,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    onUse: () -> Unit = {},
    span: Pair<Long, Long>? = null,
    onLive: (() -> Unit)? = null,
    archiveSkipSec: Int? = null,
    stepButtons: Boolean = true,
    programme: Pair<Long, Long>? = null,
    keys: Boolean = LocalFormFactor.current == FormFactor.TV,
) {
    var info by remember { mutableStateOf(engine.seekInfo()) }
    var dragged by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(engine, scrub.seeks) {
        while (true) { info = engine.seekInfo(); delay(500) }
    }
    val i = info ?: return programme?.let { ProgrammeLine(it, modifier) } ?: Unit
    val haptics = LocalHapticFeedback.current
    val tv = keys
    // An archived programme: the bar measures the programme the guide announced, not the (sometimes
    // shorter, sometimes still growing) window the server chose to serve for it.
    val onAir = programme?.takeIf { span == null && i.live }
    val total = (span ?: onAir)?.let { (it.second - it.first).coerceAtLeast(1L) } ?: i.durationMs
    // Live, measured by the programme on air: the rewind window ends now, somewhere inside the programme.
    val now = rememberNow(1_000)
    val windowStart = now - i.durationMs
    fun placeOf(epochMs: Long, from: Long) = ((epochMs - from).toFloat() / total).coerceIn(0f, 1f)
    fun jump(deltaMs: Long) {
        haptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
        onUse()
        engine.seekBy(deltaMs)
        info = engine.seekInfo()
    }
    fun seekTo(fraction: Float) {
        onUse()
        val to = (fraction.coerceIn(0f, 1f) * total).toLong()
        engine.seekTo(if (onAir == null) to else (onAir.first + to - windowStart).coerceIn(0L, i.durationMs))
        info = engine.seekInfo()
    }
    val seekToNow by rememberUpdatedState(::seekTo) // the gestures outlive a redraw, while the window moves on
    // Holding Left/Right on the remote: the thumb and the time run ahead, and the player follows on release.
    var hadFocus by remember { mutableStateOf(false) }
    val position = scrub.targetMs ?: i.positionMs
    val playing = if (onAir == null) (position.toFloat() / total).coerceIn(0f, 1f) else placeOf(windowStart + position, onAir.first)
    // The part of the programme on air that is already there to be watched ends at the live picture.
    val fraction = dragged?.let { if (onAir == null) it else it.coerceAtMost(placeOf(now, onAir.first)) } ?: playing
    val draggedMs = dragged?.let { (it * total).toLong() }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val (left, right) = when {
        // Clock times at both ends, so 20:00–21:00 is what the bar says; the place itself while it is being moved.
        span != null -> (if (interactive && (!tv || focused || dragged != null)) clockOfDay(span.first + (draggedMs ?: position)) else formatTime(span.first)) to formatTime(span.second)
        onAir != null -> (if (focused || dragged != null) clockOfDay(if (dragged != null) onAir.first + (fraction * total).toLong() else windowStart + position) else formatTime(onAir.first)) to formatTime(onAir.second)
        else -> seekLabels(i, draggedMs ?: scrub.targetMs)
    }
    // Where the live picture is, when it isn't what plays.
    val liveAt = when {
        span != null -> now.takeIf { it > span.first && it < span.second }?.let { placeOf(it, span.first) }
        onAir != null -> if (i.rewound) placeOf(now, onAir.first) else null
        else -> null
    }
    val label = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Medium)

    Row(modifier.fillMaxWidth().testTag("seek_bar"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (interactive && !tv && stepButtons) SeekButton(Icons.Rounded.Replay10, t("Back 10 seconds"), "seek_back") { jump(-STEP_MS) }
        Text(left, style = label)
        BoxWithConstraints(
            Modifier.weight(1f).height(36.dp)
                .then(
                    when {
                        !interactive -> Modifier
                        tv -> Modifier
                            .onKeyEvent { e ->
                                // KeyUp matters here: it is what ends a held arrow's stepping.
                                when (e.key) {
                                    Key.DirectionLeft, Key.DirectionRight -> {
                                        if (e.type == KeyEventType.KeyDown) {
                                            scrub.press(if (e.key == Key.DirectionLeft) -1 else 1, archiveSkipSec.takeIf { span != null }) {
                                                haptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                                onUse()
                                            }
                                        } else if (e.type == KeyEventType.KeyUp) scrub.release()
                                        true
                                    }
                                    // Up/Down leave the line (they go back to changing channel).
                                    Key.DirectionUp, Key.DirectionDown -> {
                                        if (e.type == KeyEventType.KeyDown) scrub.release()
                                        false
                                    }
                                    else -> false
                                }
                            }
                            .onFocusChanged { if (hadFocus && !it.isFocused) scrub.release(); hadFocus = it.isFocused }
                            .focusable(interactionSource = interaction)
                        else -> Modifier
                            .pointerInput(total) { detectTapGestures { seekToNow(it.x / size.width) } }
                            .pointerInput(total) {
                                detectHorizontalDragGestures(
                                    onDragStart = { dragged = (it.x / size.width).coerceIn(0f, 1f); onUse() },
                                    onDragEnd = { dragged?.let { seekToNow(it) }; dragged = null },
                                    onDragCancel = { dragged = null },
                                ) { change, _ ->
                                    change.consume()
                                    dragged = (change.position.x / size.width).coerceIn(0f, 1f)
                                    onUse()
                                }
                            }
                    },
                )
                .then(if (focused) Modifier.border(2.dp, Tokens.Selector, Tokens.SmallShape) else Modifier)
                .padding(horizontal = 8.dp)
                .testTag("seek_line"),
            contentAlignment = Alignment.CenterStart,
        ) {
            ProgressLine(fraction.coerceIn(0f, 1f), height = 4.dp)
            liveAt?.let { Box(Modifier.offset(x = (maxWidth - 3.dp) * it).size(3.dp, 14.dp).background(Tokens.Live).testTag("seek_live_mark")) }
            val thumb = if (dragged != null || focused) 18.dp else 14.dp
            Box(Modifier.offset(x = (maxWidth - thumb) * fraction.coerceIn(0f, 1f)).size(thumb).background(Tokens.Cyan, CircleShape))
        }
        // Live: a tap on "Live" goes back to the live edge; behind it, "Live" is a button (Sofiane: a Go to Live button).
        if (interactive && !tv && span == null && behindLive(i, archive = false)) {
            LiveButton(label) { if (onAir != null) { onUse(); engine.seekTo(i.durationMs); info = engine.seekInfo() } else seekTo(1f) }
        } else {
            Text(
                right, style = label,
                modifier = if (i.live && onAir == null && interactive && !tv) Modifier.testTag("seek_live").pointerInput(Unit) { detectTapGestures { seekTo(1f) } } else Modifier,
            )
        }
        if (interactive && !tv && stepButtons) SeekButton(Icons.Rounded.Forward10, t("Forward 10 seconds"), "seek_forward") { jump(STEP_MS) }
        if (interactive && !tv && span != null && onLive != null) LiveButton(label) { onUse(); onLive() }
    }
}

/** How far a live programme (start, stop) is, between its times: for channels that can't be moved through. */
@Composable
internal fun ProgrammeLine(programme: Pair<Long, Long>, modifier: Modifier = Modifier) {
    val now = rememberNow()
    val label = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Medium)
    Row(modifier.fillMaxWidth().height(36.dp).testTag("programme_line"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(formatTime(programme.first), style = label)
        ProgressLine(progressOf(programme.first, programme.second, now), Modifier.weight(1f).padding(horizontal = 8.dp), height = 4.dp)
        Text(formatTime(programme.second), style = label)
    }
}

/**
 * How far one step of a held Left/Right goes, [heldMs] into holding the key. In the archive
 * ([archiveSkipSec] set) the step is the one chosen in Settings, growing like the player's own Left/Right;
 * elsewhere 10 s growing to 10 minutes, and never more than a fortieth of [durationMs], so that a short
 * episode isn't crossed in a blink.
 */
internal fun holdStepMs(heldMs: Long, archiveSkipSec: Int?, durationMs: Long = Long.MAX_VALUE): Long = when {
    archiveSkipSec != null -> archiveStepSec(heldMs, archiveSkipSec) * 1_000L
    heldMs < 1_500 -> STEP_MS
    heldMs < 4_000 -> 30_000L
    heldMs < 9_000 -> 60_000L
    heldMs < 16_000 -> 3 * 60_000L
    else -> 10 * 60_000L
}.let { if (archiveSkipSec != null) it else it.coerceAtMost(maxOf(STEP_MS, durationMs / 40)) }

/** Behind the live picture: live TV the viewer paused or rewound, or a programme from the archive ([archive]). */
internal fun behindLive(info: SeekInfo?, archive: Boolean): Boolean = archive || (info != null && info.live && info.rewound)

@Composable
private fun LiveButton(style: TextStyle, onClick: () -> Unit) {
    FocusSurface(onClick = onClick, container = Tokens.Scrim, shape = Tokens.PillShape, scale = 1f, modifier = Modifier.testTag("seek_go_live")) {
        Text(t("Live"), modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = style.copy(color = Tokens.Live, fontWeight = FontWeight.SemiBold))
    }
}

@Composable
private fun SeekButton(icon: ImageVector, label: String, tag: String, onClick: () -> Unit) {
    FocusSurface(onClick = onClick, container = Tokens.Scrim, shape = Tokens.PillShape, scale = 1f, modifier = Modifier.testTag(tag)) {
        Icon(icon, contentDescription = label, tint = Tokens.Text, modifier = Modifier.padding(8.dp).size(26.dp))
    }
}

/**
 * The times beside the bar. Films: played and total. Live with a rewind window: how far behind live
 * (empty at the live edge) and "Live". [draggedMs] shows the drag target instead of the playing place.
 */
internal fun seekLabels(info: SeekInfo, draggedMs: Long? = null): Pair<String, String> {
    val at = draggedMs ?: info.positionMs
    if (!info.live) return clock(at) to clock(info.durationMs)
    val behind = info.durationMs - at
    return (if (behind < 10_000) "" else "−" + clock(behind)) to t("Live")
}

internal fun clock(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    val h = s / 3600
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, s % 3600 / 60, s % 60)
    else String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
}

/** An epoch time as the clock reads it to the second (20:05:30), for an archived programme's ends. */
internal fun clockOfDay(epochMs: Long): String {
    // java.util, not java.time: Android 7 boxes have no java.time (GitHub #55).
    val t = java.util.Calendar.getInstance().apply { timeInMillis = epochMs }
    return String.format(Locale.ROOT, "%02d:%02d:%02d", t.get(java.util.Calendar.HOUR_OF_DAY), t.get(java.util.Calendar.MINUTE), t.get(java.util.Calendar.SECOND))
}
