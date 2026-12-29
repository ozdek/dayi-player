package app.dayiplayer.ui.theme

import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.dayiplayer.data.BackgroundPlacement
import kotlin.math.roundToInt

/**
 * A light behind the panels: its centre and radius as shares of the screen's width and height. A [disc] has a clear edge,
 * which a [glassPanel] over it blurs.
 */
data class Glow(val color: Color, val x: Float, val y: Float, val radius: Float, val disc: Boolean = false)

/** What stands behind a theme's pages: colours that run from the top left to the bottom right, and lights on them. */
data class Backdrop(
    val wash: List<Color>, val glows: List<Glow>,
    /** The viewer's own picture instead (see [Palette.on]), with [shade] (0 to 1) of black over it. */
    val picture: BackgroundPicture? = null, val placement: BackgroundPlacement = BackgroundPlacement.CENTRE, val shade: Float = 0f,
) {
    /** Darkens the picture while it is drawn, so that no second layer covers the screen. */
    internal val filter: ColorFilter? by lazy { if (shade <= 0f) null else ColorFilter.tint(Color.White.darker(shade), BlendMode.Modulate) }
}

/** The backdrop without its screen: also the small picture in the theme picker. [frosted]: as seen through a pane of glass. */
fun DrawScope.drawBackdrop(backdrop: Backdrop, frosted: Boolean = false) {
    if (backdrop.picture != null) return drawPhoto(backdrop, backdrop.picture, Offset.Zero, size, frosted)
    drawRect(Brush.linearGradient(backdrop.wash, Offset.Zero, Offset(size.width, size.height)))
    backdrop.glows.forEach { g ->
        val center = Offset(g.x * size.width, g.y * size.height)
        val radius = g.radius * size.maxDimension
        if (g.disc) {
            if (!frosted) return@forEach drawCircle(g.color, radius, center)
            // Blurred by drawing, not by a filter: Android has none before 12, and it is slow on a TV.
            val out = radius * 1.25f
            return@forEach drawCircle(Brush.radialGradient(0f to g.color, 0.55f to g.color, 0.8f to g.color.copy(alpha = 0.5f), 1f to g.color.copy(alpha = 0f), center = center, radius = out), out, center)
        }
        // Fades to nothing well before its edge, so there is nothing sharp to blur under a see-through panel.
        drawCircle(Brush.radialGradient(0f to g.color, 0.5f to g.color.copy(alpha = 0.45f), 1f to g.color.copy(alpha = 0f), center = center, radius = radius), radius, center)
    }
}

/** The viewer's picture over [screen] points from [at]; a pane of glass shows its blurred copy. */
private fun DrawScope.drawPhoto(backdrop: Backdrop, picture: BackgroundPicture, at: Offset, screen: Size, frosted: Boolean) {
    fun draw(image: ImageBitmap, from: Rect, to: Rect) = drawImage(
        image, IntOffset(from.left.roundToInt(), from.top.roundToInt()), IntSize(from.width.roundToInt().coerceAtLeast(1), from.height.roundToInt().coerceAtLeast(1)),
        IntOffset((at.x + to.left).roundToInt(), (at.y + to.top).roundToInt()), IntSize(to.width.roundToInt().coerceAtLeast(1), to.height.roundToInt().coerceAtLeast(1)),
        colorFilter = backdrop.filter,
    )
    fun ImageBitmap.size() = Size(width.toFloat(), height.toFloat())
    val all = Rect(Offset.Zero, screen)
    val image = if (frosted) picture.frosted else picture.sharp
    if (backdrop.placement != BackgroundPlacement.WHOLE) return draw(image, BackgroundPicture.cover(image.size(), screen, backdrop.placement), all)
    // The bars beside a photo of another shape show it blurred.
    val place = BackgroundPicture.whole(image.size(), screen)
    if (place.width < screen.width - 1 || place.height < screen.height - 1) draw(picture.frosted, BackgroundPicture.cover(picture.frosted.size(), screen, BackgroundPlacement.CENTRE), all)
    draw(image, Rect(Offset.Zero, image.size()), place)
}

/**
 * The backdrop as one small picture, stretched over the screen: drawing it costs what a plain background does, which is
 * what low-end TVs can afford (no blur and no layers of see-through circles in each frame).
 */
private object BackdropPicture {
    private var key: Pair<Backdrop, Boolean>? = null
    private val pictures = arrayOfNulls<ImageBitmap>(2)

    fun of(backdrop: Backdrop, upright: Boolean, frosted: Boolean): ImageBitmap {
        if (key != backdrop to upright) pictures.fill(null)
        key = backdrop to upright
        val slot = if (frosted) 1 else 0
        pictures[slot]?.let { return it }
        // The clear edge of a disc needs more points than a soft light does.
        val short = if (!frosted && backdrop.glows.any { it.disc }) 540 else 180
        val (w, h) = (short * 16 / 9).let { long -> if (upright) short to long else long to short }
        val image = ImageBitmap(w, h)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(w.toFloat(), h.toFloat())) { drawBackdrop(backdrop, frosted) }
        pictures[slot] = image
        return image
    }
}

/**
 * A page's background: the theme's colour or its backdrop. The backdrop is placed by the screen, not by the element, so
 * pages, bars and menus side by side show one picture. [hole] is left open for the video behind the page; it is given
 * in screen coordinates (`boundsInRoot()`), wherever the page sits.
 */
fun Modifier.pageBackground(hole: (() -> Rect?)? = null, holeRadius: Dp = 0.dp): Modifier = composed {
    val palette = ThemeState.palette
    val backdrop = palette.backdrop
    if (backdrop == null && hole == null) return@composed background(palette.background)
    val view = LocalView.current
    var at by remember { mutableStateOf(Offset.Zero) }
    // Every move counts for the hole: the top bar comes and goes over the page without the page being placed again.
    val placed = when {
        hole != null -> onGloballyPositioned { at = it.positionInRoot() }
        backdrop != null -> onPlaced { at = it.positionInRoot() }
        else -> this
    }
    placed.drawBehind {
        fun fill() {
            if (backdrop == null) return drawRect(palette.background)
            clipRect { drawPicture(backdrop, view, at, frosted = false) }
        }
        val open = hole?.invoke()?.translate(-at)
        if (open == null) fill() else {
            val r = holeRadius.toPx()
            clipPath(Path().apply { addRoundRect(RoundRect(open, CornerRadius(r, r))) }, ClipOp.Difference) { fill() }
        }
    }
}

private fun DrawScope.drawPicture(backdrop: Backdrop, view: View, at: Offset, frosted: Boolean) {
    val screen = IntSize(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1))
    if (backdrop.picture != null) return drawPhoto(backdrop, backdrop.picture, -at, Size(screen.width.toFloat(), screen.height.toFloat()), frosted)
    val picture = BackdropPicture.of(backdrop, upright = screen.height > screen.width, frosted = frosted)
    drawImage(picture, dstOffset = IntOffset(-at.x.toInt(), -at.y.toInt()), dstSize = screen)
}

/**
 * A panel of glass: over a backdrop its blurred picture, a white [tint] and a bright edge, elsewhere the plain [solid] colour.
 * It must stand on the page itself, as what is between them doesn't show through.
 */
fun Modifier.glassPanel(shape: Shape, solid: Color, tint: Color = ThemeState.palette.cell): Modifier = composed {
    val palette = ThemeState.palette
    val backdrop = palette.backdrop ?: return@composed background(solid, shape)
    val view = LocalView.current
    var at by remember { mutableStateOf(Offset.Zero) }
    onPlaced { at = it.positionInRoot() }.clip(shape).drawBehind {
        drawPicture(backdrop, view, at, frosted = true)
        drawRect(tint)
    }.glassEdge(shape)
}

/** The thin bright edge of a pane of glass, brighter at the top where the light falls. Nothing in a theme without glass. */
fun Modifier.glassEdge(shape: Shape): Modifier {
    val edge = ThemeState.palette.edge ?: return this
    return border(1.dp, Brush.verticalGradient(listOf(edge.copy(alpha = (edge.alpha * 1.6f).coerceAtMost(1f)), edge)), shape)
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
