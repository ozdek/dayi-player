package app.dayiplayer.ui.theme

import androidx.compose.foundation.background
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** A soft light behind the panels: its centre and radius as shares of the screen's width and height. */
data class Glow(val color: Color, val x: Float, val y: Float, val radius: Float)

/** The backdrop without its screen: also the small picture in the theme picker. */
fun DrawScope.drawGlows(base: Color, glows: List<Glow>) {
    drawRect(base)
    glows.forEach { g ->
        val center = Offset(g.x * size.width, g.y * size.height)
        // Fades to nothing well before its edge, so there is nothing sharp to blur under a see-through panel.
        val radius = g.radius * size.maxDimension
        drawCircle(Brush.radialGradient(0f to g.color, 0.5f to g.color.copy(alpha = 0.45f), 1f to g.color.copy(alpha = 0f), center = center, radius = radius), radius, center)
    }
}

/**
 * The backdrop as one small picture, stretched over the screen: drawing it costs what a plain background does, which is
 * what low-end TVs can afford (no blur and no layers of see-through circles in each frame).
 */
private object BackdropPicture {
    private var key: Pair<Palette, Boolean>? = null
    private var picture: ImageBitmap? = null

    fun of(palette: Palette, glows: List<Glow>, upright: Boolean): ImageBitmap {
        picture?.let { if (key == palette to upright) return it }
        val (w, h) = if (upright) 180 to 320 else 320 to 180
        val image = ImageBitmap(w, h)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(w.toFloat(), h.toFloat())) { drawGlows(palette.background, glows) }
        key = palette to upright
        picture = image
        return image
    }
}

/**
 * A page's background: the theme's colour or its backdrop. The backdrop is placed by the screen, not by the element, so
 * pages, bars and menus side by side show one picture. [hole] is left open for the video behind the page.
 */
fun Modifier.pageBackground(hole: (() -> Rect?)? = null, holeRadius: Dp = 0.dp): Modifier = composed {
    val palette = ThemeState.palette
    val glows = palette.backdrop
    if (glows == null && hole == null) return@composed background(palette.background)
    val view = LocalView.current
    var at by remember { mutableStateOf(Offset.Zero) }
    (if (glows == null) this else onPlaced { at = it.positionInRoot() }).drawBehind {
        fun fill() {
            if (glows == null) return drawRect(palette.background)
            val screen = IntSize(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1))
            val picture = BackdropPicture.of(palette, glows, upright = screen.height > screen.width)
            clipRect { drawImage(picture, dstOffset = IntOffset(-at.x.toInt(), -at.y.toInt()), dstSize = screen) }
        }
        val open = hole?.invoke()
        if (open == null) fill() else {
            val r = holeRadius.toPx()
            clipPath(Path().apply { addRoundRect(RoundRect(open, CornerRadius(r, r))) }, ClipOp.Difference) { fill() }
        }
    }
}

/**
 * Over a backdrop, a picture at the top of a page becomes see-through from [from] down: its shade ends in one colour, which
 * would stop in a straight line against the lights. Other themes need nothing, as the shade ends in the page's own colour.
 */
fun Modifier.fadeIntoPage(from: Float): Modifier {
    if (ThemeState.palette.backdrop == null) return this
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        drawRect(Brush.verticalGradient(from to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
    }
}
