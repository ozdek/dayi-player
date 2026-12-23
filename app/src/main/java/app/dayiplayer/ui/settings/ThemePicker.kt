package app.dayiplayer.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dayiplayer.ui.components.Text
import app.dayiplayer.data.AppTheme
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.theme.Palette
import app.dayiplayer.ui.theme.Tokens
import app.dayiplayer.ui.theme.drawGlows
import app.dayiplayer.ui.theme.paletteOf

/** Every theme as a small TV guide in its own colours; OK puts the whole app in it. */
@Composable
internal fun ThemePicker(current: AppTheme, onPick: (AppTheme) -> Unit) {
    FlowRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AppTheme.entries.forEach { theme ->
            val selected = theme == current
            FocusSurface(
                onClick = { onPick(theme) },
                modifier = Modifier.testTag("theme_${theme.name.lowercase()}")
                    .then(if (selected) Modifier.border(1.5.dp, Tokens.Cyan, Tokens.SmallShape) else Modifier),
                container = if (selected) Tokens.Selected else Tokens.Cell,
                shape = Tokens.SmallShape,
            ) {
                Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val palette = paletteOf(theme)
                    Canvas(Modifier.size(PREVIEW_WIDTH, 72.dp).clip(Tokens.SmallShape)) { miniGuide(palette) }
                    Text(
                        theme.label, modifier = Modifier.width(PREVIEW_WIDTH), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            color = if (selected) Tokens.Cyan else Tokens.Text, fontSize = Tokens.CaptionSize,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        ),
                    )
                }
            }
        }
    }
}

private val PREVIEW_WIDTH = 128.dp

/** Three channels with their programmes: the first plays, the second is selected. */
private fun DrawScope.miniGuide(p: Palette) {
    val u = size.width / 128f
    val round = if (p.square) 0f else 1f
    fun box(color: Color, x: Float, y: Float, w: Float, h: Float, radius: Float = 2f) =
        drawRoundRect(color, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(radius * u * round))
    if (p.backdrop == null) drawRect(p.background) else drawGlows(p.background, p.backdrop)
    box(p.text, 8f, 8f, 40f, 5f)
    box(p.textSecondary, 8f, 16f, 26f, 3f)
    box(p.accent, 100f, 8f, 20f, 8f, 4f)
    for (row in 0..2) {
        val y = 25f + row * 15f
        box(p.cellRaised, 8f, y, 26f, 12f)
        box(if (row == 1) p.selector else p.text, 12f, y + 4.5f, 16f, 3f)
        val split = listOf(44f, 30f, 56f)[row]
        box(p.onAir, 37f, y, split, 12f)
        box(p.cell, 39f + split, y, 81f - split, 12f)
        box(p.textSecondary, 41f, y + 4.5f, split * 0.6f, 3f)
        box(p.textSecondary, 43f + split, y + 4.5f, (81f - split) * 0.5f, 3f)
        if (row == 0) box(p.live, 8f, y, 2f, 12f, 0f)
        if (row == 1) drawRoundRect(p.selector, Offset(37f * u, y * u), Size(split * u, 12f * u), CornerRadius(2f * u * round), style = Stroke(1.2f * u))
    }
}
