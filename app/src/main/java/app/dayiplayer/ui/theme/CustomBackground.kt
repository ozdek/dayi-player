package app.dayiplayer.ui.theme

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.BackgroundKind
import app.dayiplayer.data.BackgroundPhoto
import app.dayiplayer.data.BackgroundStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The colours offered under Settings → Background; a phone can send any other. */
val BACKGROUND_COLOURS: List<Int> = listOf(
    0xFF0B1220, 0xFF10275C, 0xFF1D3E9A, 0xFF125A94, 0xFF0C5C66, 0xFF0B5B49, 0xFF1E5A2B, 0xFF47540F,
    0xFF6A4A0C, 0xFF7A3A12, 0xFF7F2424, 0xFF7E1F45, 0xFF6B2470, 0xFF4A2A8A, 0xFF33363D, 0xFF000000,
).map { it.toInt() }

/** How see-through the cards of a theme without glass are over a background of the viewer's, while that is "Automatic". */
private const val AUTO_CARDS = 40

/** The white in the raised surfaces of a glass theme over the page's colour. */
private const val RAISED_GLASS = 0.12f

/**
 * The theme on the viewer's own background: its texts and accent stay, the page behind them changes, and cards let it
 * through. The page is never brighter than the theme's light texts can bear, except where the viewer sets the darkness
 * of a picture themselves. [picture]: the chosen picture once it is read; until then the page is one dark colour.
 */
fun Palette.on(s: AppSettings, picture: BackgroundPicture?): Palette {
    val colour = Color(s.backgroundColour).copy(alpha = 1f)
    val own: Backdrop? = when {
        s.backgroundKind == BackgroundKind.THEME || (s.backgroundKind == BackgroundKind.PHOTO && s.backgroundPhoto == 0L) -> null
        s.backgroundKind == BackgroundKind.COLOUR -> colourBackdrop(colour, s.backgroundStyle, discs = panes)
        picture == null -> Backdrop(listOf(background, background), emptyList())
        else -> Backdrop(listOf(picture.average, picture.average), emptyList(), picture, s.backgroundPlacement)
    }
    // Cards of the theme's own backdrop can be made more solid too; a theme with neither has nothing to show through them.
    if (own == null && (backdrop == null || s.cardTransparency < 0)) return this
    val glass = edge != null
    val through = (if (s.cardTransparency < 0) (if (glass) 100 else AUTO_CARDS) else s.cardTransparency.coerceIn(0, 100)) / 100f

    fun cards(p: Palette, solid: Color, solidRaised: Color): Palette = if (glass) p.copy(
        // Glass keeps its white tint and gets colour under it.
        cell = cell.compositeOver(solid.copy(alpha = 1f - through)), cellRaised = cellRaised.compositeOver(solidRaised.copy(alpha = 1f - through)),
    ) else p.copy(
        cell = solid.copy(alpha = 1f - through), cellRaised = solidRaised.copy(alpha = 1f - through),
        onAir = onAir.copy(alpha = 1f - through * 0.6f), elapsed = elapsed.copy(alpha = 1f - through * 0.6f),
    )
    if (own == null) return cards(this, surface, raised)

    val seen = cards(this, surface, raised)
    val shaded = if (own.picture == null) own.copy(wash = own.wash.map(seen::bearable), glows = own.glows.map { it.copy(color = seen.bearable(it.color)) })
    else own.copy(shade = if (s.backgroundDarkness < 0) seen.shadeFor(own.picture.bright) else s.backgroundDarkness.coerceIn(0, 90) / 100f)
    val middle = shaded.wash[shaded.wash.size / 2].darker(shaded.shade)
    // Dialogs and menus of a glass theme are glass of the page's colour, not of the colour the page had.
    fun Color.tinted(white: Float) = Color.White.copy(alpha = white).compositeOver(this)
    // Shades over pictures end in this colour, and it is written on accent buttons, so it also has to be dark enough for that.
    val page = (0..19).map { middle.darker(it * 0.05f) }.firstOrNull {
        val raisedGlass = it.tinted(RAISED_GLASS)
        contrast(accent, it) >= 4.5f && (!glass || contrast(textSecondary, cellRaised.compositeOver(raisedGlass)) >= 4.5f && contrast(text, accent.copy(alpha = focusTint).compositeOver(raisedGlass)) >= 4.5f)
    } ?: Color.Black
    val based = seen.copy(background = page, backdrop = shaded)
    if (!glass) return based
    val solid = page.tinted(0.07f)
    val solidRaised = page.tinted(RAISED_GLASS)
    return cards(based.copy(surface = solid, raised = solidRaised, outline = page.tinted(0.42f)), solid, solidRaised)
}

private fun colourBackdrop(c: Color, style: BackgroundStyle, discs: Boolean): Backdrop = when (style) {
    BackgroundStyle.PLAIN -> Backdrop(listOf(c, c), emptyList())
    BackgroundStyle.GRADIENT -> Backdrop(listOf(c.turned(-28f), c, c.turned(28f).darker(0.45f)), emptyList())
    BackgroundStyle.LIGHTS -> Backdrop(
        listOf(c.darker(0.35f), c.darker(0.15f), c.darker(0.45f)),
        listOf(
            Glow(c.turned(45f), 0.83f, 0.14f, if (discs) 0.2f else 0.42f, discs),
            Glow(c.turned(-50f), 0.1f, 0.86f, if (discs) 0.15f else 0.36f, discs),
            Glow(c.turned(-20f), 0.5f, 0.98f, if (discs) 0.17f else 0.3f, discs),
        ),
    )
}

internal fun Color.darker(by: Float): Color = lerp(this, Color.Black, by.coerceIn(0f, 1f))

/** The same colour with another hue; a grey has none and becomes a little lighter or darker instead. */
private fun Color.turned(degrees: Float): Color {
    val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(toArgb(), it) }
    if (hsv[1] < 0.12f) hsv[2] = (hsv[2] + degrees / 400f).coerceIn(0f, 1f) else hsv[0] = (hsv[0] + degrees + 360f) % 360f
    return Color(android.graphics.Color.HSVToColor(hsv))
}

internal fun contrast(a: Color, b: Color): Float {
    val x = a.luminance() + 0.05f
    val y = b.luminance() + 0.05f
    return maxOf(x, y) / minOf(x, y)
}

/** How much black (0 to 0.9) a page of this colour needs before every text of the theme can be read on it and on its cards. */
internal fun Palette.shadeFor(page: Color): Float = (0..18).map { it * 0.05f }.firstOrNull { readableOn(page.darker(it)) } ?: 0.9f

private fun Palette.bearable(page: Color): Color = page.darker(shadeFor(page))

private fun Palette.readableOn(page: Color): Boolean = listOf(Color.Transparent, cell, cellRaised, onAir, elapsed).all { panel ->
    val seen = panel.compositeOver(page)
    // A card that is solid looks the same on any page: more black would not help its texts.
    panel.alpha == 1f || (contrast(text, seen) >= 4.5f && contrast(textSecondary, seen) >= 4.5f && contrast(accent, seen) >= 3f)
}

/** The picture behind the pages, read off the main thread; the one before stays until the new one is there. Null = none. */
@Composable
internal fun rememberBackgroundPicture(s: AppSettings): BackgroundPicture? {
    val context = LocalContext.current.applicationContext
    val wanted = PictureKey(s.backgroundKind, s.backgroundPhoto, s.backgroundBlur.coerceIn(0, 3)).takeIf { it.exists }
    var shown by remember { mutableStateOf<BackgroundPicture?>(null) }
    LaunchedEffect(wanted) { shown = wanted?.let { withContext(Dispatchers.IO) { loadPicture(context, it) } } }
    return if (wanted == null) null else shown
}

private data class PictureKey(val kind: BackgroundKind, val photo: Long, val blur: Int) {
    val exists get() = kind.asset != null || (kind == BackgroundKind.PHOTO && photo != 0L)
}

private fun loadPicture(context: Context, key: PictureKey): BackgroundPicture? =
    BackgroundPhoto.read(context, key.kind, key.photo, BackgroundPhoto.screenSide(context))?.let { BackgroundPicture.of(it, key.blur) }
