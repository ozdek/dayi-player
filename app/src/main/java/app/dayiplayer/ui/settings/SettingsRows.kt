// The building blocks of every Settings page: the column of grouped panels, the row kinds and their captions.
package app.dayiplayer.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Key
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.GroupedRow
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.components.ToggleRow
import app.dayiplayer.ui.components.captionBesideOrIn
import app.dayiplayer.ui.components.describedRow
import app.dayiplayer.ui.components.leftTo
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Where the grouped panels and the lines between rows go; set while laying out, read while drawing. */
private class PanelGeometry {
    var panels by mutableStateOf(emptyList<Pair<Float, Float>>())
    var lines by mutableStateOf(emptyList<Float>())
}

/** Set inside a [MergedPage]: where its parts' own lists and dialogs go, over the whole page. */
internal val LocalPageOverlays = androidx.compose.runtime.compositionLocalOf<androidx.compose.runtime.snapshots.SnapshotStateList<@Composable () -> Unit>?> { null }

/**
 * Two pages shown as one, each under its own name. Both keep their rows (their [SectionColumn] adds to this one's);
 * what a page draws over itself is wrapped in [PageOverlay], so it still covers the page and doesn't scroll with it.
 */
@Composable
internal fun MergedPage(firstTitle: String, first: @Composable () -> Unit, secondTitle: String, second: @Composable () -> Unit) {
    val overlays = remember { androidx.compose.runtime.mutableStateListOf<@Composable () -> Unit>() }
    Box(Modifier.fillMaxSize()) {
        SectionColumn {
            androidx.compose.runtime.CompositionLocalProvider(LocalPageOverlays provides overlays) {
                PartHeading(firstTitle)
                first()
                PartHeading(secondTitle)
                second()
            }
        }
        overlays.forEach { it() }
    }
}

/** A page's list or dialog drawn over the page: in a [MergedPage] it is moved out of the scrolling column. */
@Composable
internal fun PageOverlay(content: @Composable () -> Unit) {
    val overlays = LocalPageOverlays.current ?: return content()
    val current by androidx.compose.runtime.rememberUpdatedState(content)
    val entry: @Composable () -> Unit = remember { { current() } }
    androidx.compose.runtime.DisposableEffect(overlays) {
        overlays.add(entry)
        onDispose { overlays.remove(entry) }
    }
}

/** The name of one half of a [MergedPage], above its rows and sub-headings. */
@Composable
private fun PartHeading(text: String) = Text(text, Modifier.padding(start = 4.dp, top = 18.dp, bottom = 2.dp), style = TextStyle(color = Tokens.Cyan, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold))

/**
 * A section's content, scrolling. Rows next to each other (ToggleRow, ValueRow, NavRow: marked [GroupedRow]) share one
 * rounded panel with thin lines between them (design A); headings, help lines and buttons sit between panels.
 * Padding is inside the scroll: the top room keeps the first focused row's ring whole (a scroll clips at its edge),
 * the bottom room lets the last row scroll clear of the screen edge.
 */
@Composable
internal fun SectionColumn(content: @Composable () -> Unit) {
    // A page inside a merged one (MergedPage): its rows go straight into the merged page's column.
    if (LocalPageOverlays.current != null) return content()
    val geometry = remember { PanelGeometry() }
    // See-through rows bring their own glass; a panel under them would show twice.
    val panel = if (app.dayiplayer.ui.theme.ThemeState.palette.backdrop == null) Tokens.Cell else Color.Transparent
    val line = Tokens.Background
    val top = LocalSectionTop.current
    androidx.compose.runtime.CompositionLocalProvider(
        app.dayiplayer.ui.components.LocalRowIcon provides ::settingIcon,
        app.dayiplayer.ui.components.LocalRowLeft provides LocalOpenPill.current,
    ) { Layout(
        { top?.invoke(); content() },
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 6.dp, bottom = 48.dp + app.dayiplayer.ui.phone.LocalBarRoom.current).drawBehind {
            val corner = CornerRadius(if (app.dayiplayer.ui.theme.ThemeState.palette.square) 0f else 24.dp.toPx())
            geometry.panels.forEach { (top, bottom) -> drawRoundRect(panel, Offset(0f, top), Size(size.width, bottom - top), corner) }
            val inset = 22.dp.toPx()
            geometry.lines.forEach { y -> drawLine(line, Offset(inset, y), Offset(size.width - inset, y), 1.dp.toPx()) }
        },
    ) { measurables, constraints ->
        val pad = 6.dp.roundToPx()
        val gap = 6.dp.roundToPx()
        val seam = 1.dp.roundToPx().coerceAtLeast(1)
        val width = constraints.maxWidth
        val grouped = measurables.map { it.layoutId == GroupedRow }
        val placeables = measurables.mapIndexed { i, m ->
            val w = if (grouped[i]) (width - 2 * pad).coerceAtLeast(0) else width
            m.measure(Constraints(minWidth = if (grouped[i]) w else 0, maxWidth = w))
        }
        val ys = IntArray(placeables.size)
        val panels = mutableListOf<Pair<Float, Float>>()
        val lines = mutableListOf<Float>()
        var y = 0
        var top = 0
        placeables.forEachIndexed { i, p ->
            if (grouped[i]) {
                if (i == 0 || !grouped[i - 1]) {
                    if (i > 0) y += gap
                    top = y
                    y += pad
                } else {
                    lines += y + seam / 2f
                    y += seam
                }
                ys[i] = y
                y += p.height
                if (i == placeables.lastIndex || !grouped[i + 1]) {
                    y += pad
                    panels += top.toFloat() to y.toFloat()
                }
            } else {
                if (i > 0) y += gap
                ys[i] = y
                y += p.height
            }
        }
        // At least the screen's height, content at the top: a shorter layout would be centred (blank space above a short section).
        layout(width, maxOf(y, constraints.minHeight)) {
            geometry.panels = panels
            geometry.lines = lines
            placeables.forEachIndexed { i, p -> p.place(if (grouped[i]) pad else 0, ys[i]) }
        }
    } }
}

@Composable
internal fun Caption(text: String) = Text(text, Modifier.padding(horizontal = 16.dp), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize, lineHeight = 17.sp))

/** A setting showing its current value in a pill; OK moves to the next choice. Its help line, if any, sits under the name. */
@Composable
internal fun ValueRow(label: String, value: String, tag: String, caption: String? = null, swatch: androidx.compose.ui.graphics.Color? = null, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val badge = app.dayiplayer.ui.components.LocalRowIcon.current(tag)
    FocusSurface(onClick = onClick, modifier = modifier.describedRow(tag, label, caption, value).leftTo(app.dayiplayer.ui.components.LocalRowLeft.current).fillMaxWidth().heightIn(min = 56.dp).layoutId(GroupedRow).testTag(tag), shape = Tokens.RowShape, scale = 1.01f) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            badge?.let { app.dayiplayer.ui.components.RowIcon(it) }
            SideOrUnder(Modifier.weight(1f), { app.dayiplayer.ui.components.RowText(label, captionBesideOrIn(caption)) }) {
                Row(
                    Modifier.widthIn(max = 280.dp).background(Tokens.Cyan.copy(alpha = 0.16f).compositeOver(Tokens.Surface), Tokens.PillShape).padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    swatch?.let { Box(Modifier.size(14.dp).background(it, CircleShape)) }
                    Text(value, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Cyan, fontSize = 14.sp, fontWeight = FontWeight.Bold))
                }
            }
        }
    }
}

/**
 * A setting's name and what sits on its right (a value, buttons): side by side while the name keeps [minText] of room,
 * else the right-hand part goes under the name. On a phone a long value ("Up: next channel · Down: options") squeezed
 * the name into a column one word wide.
 */
@Composable
private fun SideOrUnder(modifier: Modifier, text: @Composable () -> Unit, minText: androidx.compose.ui.unit.Dp = 150.dp, side: @Composable () -> Unit) {
    Layout(contents = listOf(text, side), modifier = modifier) { (textPart, sidePart), c ->
        val gap = 14.dp.roundToPx()
        val under = 8.dp.roundToPx()
        val v = sidePart.first().measure(Constraints(maxWidth = c.maxWidth))
        if (c.maxWidth - v.width - gap >= minText.roundToPx()) {
            val t = textPart.first().measure(Constraints(maxWidth = c.maxWidth - v.width - gap))
            val h = maxOf(t.height, v.height)
            layout(c.maxWidth, h) { t.place(0, (h - t.height) / 2); v.place(c.maxWidth - v.width, (h - v.height) / 2) }
        } else {
            val t = textPart.first().measure(Constraints(maxWidth = c.maxWidth))
            layout(c.maxWidth, t.height + under + v.height) { t.place(0, 0); v.place(0, t.height + under) }
        }
    }
}

/**
 * An action or another screen as a row with a ›, in the same panel as the settings around it: Down reaches it like
 * any setting, instead of a small button found with Left/Right.
 */
@Composable
internal fun NavRow(label: String, onClick: () -> Unit, tag: String? = null, caption: String? = null, danger: Boolean = false, icon: ImageVector? = null, captionInRow: Boolean = false) {
    FocusSurface(
        onClick = onClick,
        modifier = Modifier.describedRow(tag, label, caption, null).leftTo(app.dayiplayer.ui.components.LocalRowLeft.current).fillMaxWidth().heightIn(min = 56.dp).layoutId(GroupedRow).then(if (tag != null) Modifier.testTag(tag) else Modifier),
        shape = Tokens.RowShape,
        scale = 1.01f,
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            (icon ?: app.dayiplayer.ui.components.LocalRowIcon.current(tag))?.let { app.dayiplayer.ui.components.RowIcon(it, danger) }
            app.dayiplayer.ui.components.RowText(label, if (captionInRow) caption else captionBesideOrIn(caption), Modifier.weight(1f), color = if (danger) Tokens.Danger else Tokens.Text)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = Tokens.TextSecondary, modifier = Modifier.size(22.dp))
        }
    }
}

/** A value changed with − and + (a guide's time offset): the name, then two small buttons, inside a settings panel. */
@Composable
internal fun StepperRow(label: String, labelTag: String, minus: String, minusTag: String, onMinus: () -> Unit, plus: String, plusTag: String, onPlus: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).layoutId(GroupedRow).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SideOrUnder(Modifier.weight(1f), { Text(label, Modifier.testTag(labelTag), style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.Medium)) }) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionButton(minus, onMinus, Modifier.leftTo(app.dayiplayer.ui.components.LocalRowLeft.current), tag = minusTag)
                ActionButton(plus, onPlus, tag = plusTag)
            }
        }
    }
}

/** A line of information inside a settings panel (a code, a state, an error): no ›, nothing to press. */
@Composable
internal fun InfoRow(label: String, caption: String? = null, color: androidx.compose.ui.graphics.Color = Tokens.Text, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).layoutId(GroupedRow).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        app.dayiplayer.ui.components.RowText(label, caption, Modifier.weight(1f), color = color)
        trailing?.invoke()
    }
}

/** A short coloured state in a pill (Key works, Key not accepted…). */
@Composable
internal fun StatePill(text: String, color: androidx.compose.ui.graphics.Color, tag: String) {
    Text(
        text,
        Modifier.background(color.copy(alpha = 0.16f).compositeOver(Tokens.Surface), Tokens.PillShape).padding(horizontal = 12.dp, vertical = 5.dp).testTag(tag),
        style = TextStyle(color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold),
    )
}

internal fun <T> List<T>.after(current: T): T = this[(indexOf(current).coerceAtLeast(0) + 1) % size]

@Composable
internal fun Heading(text: String) = Text(text, Modifier.padding(start = 4.dp, top = 14.dp, bottom = 2.dp), style = TextStyle(color = Tokens.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold))

/** A group of options folded away until opened (discussion #83: the rarely needed ones out of the way). */
@Composable
internal fun Folded(title: String, tag: String, content: @Composable () -> Unit) {
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    FocusSurface(onClick = { open = !open }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 56.dp).testTag(tag), container = Color.Transparent, shape = Tokens.RowShape) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, modifier = Modifier.weight(1f), style = TextStyle(color = Tokens.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold))
            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null, tint = Tokens.TextSecondary)
        }
    }
    if (open) content()
}
