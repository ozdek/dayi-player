package app.dayiplayer.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * The icon of the account button: a bulleted list with a play mark, for the playlists and account details behind it.
 * Drawn here because the Material set has no list with both dots and a play mark.
 */
val AccountListIcon: ImageVector by lazy {
    ImageVector.Builder("AccountList", 24.dp, 24.dp, 24f, 24f).apply {
        // The three dots: round caps on strokes of no length to speak of.
        line(2.5f) { for (y in listOf(6.5f, 11.5f, 16.5f)) { moveTo(4.25f, y); horizontalLineToRelative(0.01f) } }
        line(1.9f) {
            moveTo(8.25f, 6.5f); horizontalLineTo(19.5f)
            moveTo(8.25f, 11.5f); horizontalLineTo(11.75f)
            moveTo(8.25f, 16.5f); horizontalLineTo(11.75f)
        }
        // The play mark; its outline rounds the corners.
        path(
            fill = SolidColor(Color.Black), stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.6f, strokeLineJoin = StrokeJoin.Round,
        ) { moveTo(15.2f, 11.8f); lineTo(20.6f, 15.1f); lineTo(15.2f, 18.4f); close() }
    }.build()
}

private fun ImageVector.Builder.line(width: Float, draw: PathBuilder.() -> Unit) =
    path(stroke = SolidColor(Color.Black), strokeLineWidth = width, strokeLineCap = StrokeCap.Round, pathBuilder = draw)
