package app.dayiplayer.ui.theme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dayiplayer.data.AccentColor
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.AppTheme
import app.dayiplayer.data.ClockSize
import app.dayiplayer.data.LogoStyle

/**
 * Appearance chosen in Settings → Theme and colours. Compose state, so anything reading [Tokens] redraws
 * when the viewer changes a colour, transparency or style — no restart needed.
 */
object ThemeState {
    var palette by mutableStateOf(paletteOf(AppSettings().theme))
    var accent by mutableStateOf(AppSettings().let { accentOf(it.accent, it.theme) })
    /** 0 (solid) … 60 % see-through panels. */
    var transparency by mutableStateOf(0)
    var animations by mutableStateOf(true)
    var logoStyle by mutableStateOf(LogoStyle.ROUNDED)
    var twoLineNames by mutableStateOf(false)
    var twoLineGroups by mutableStateOf(false)
    var twoLineTitles by mutableStateOf(false)
    var clockSize by mutableStateOf(ClockSize.MEDIUM)
    var clockShowDate by mutableStateOf(false)
    var showStreamBadges by mutableStateOf(true)
    var solidInfoBar by mutableStateOf(false)
    var loadingSpinner by mutableStateOf(true)
    var guideLogosFirst by mutableStateOf(false)
    var bigLogos by mutableStateOf(false)

    fun apply(s: AppSettings, picture: BackgroundPicture? = null) {
        loadingSpinner = s.loadingSpinner
        guideLogosFirst = s.guideLogosFirst
        bigLogos = s.bigLogos
        palette = paletteOf(s.theme).on(s, picture)
        accent = accentOf(s.accent, s.theme)
        transparency = s.panelTransparency.coerceIn(0, 60)
        animations = s.animations
        logoStyle = s.logoStyle
        twoLineNames = s.twoLineNames
        twoLineGroups = s.twoLineGroups
        twoLineTitles = s.twoLineTitles
        clockSize = s.clockSize
        clockShowDate = s.clockShowDate
        showStreamBadges = s.showStreamBadges
        solidInfoBar = s.solidInfoBar
    }
}

fun accentOf(accent: AccentColor, theme: AppTheme): Color = if (accent == AccentColor.THEME) paletteOf(theme).accent else Color(accent.argb)

/** A focused row: the accent over the raised surface, with less of a light accent so that the texts stay readable. */
fun focusedOf(accent: Color, palette: Palette): Color {
    fun over(share: Float) = accent.copy(alpha = share).compositeOver(palette.raised)
    var share = palette.focusTint
    if (accent != palette.accent) {
        while (share > 0.2f && (contrastOf(palette.text, over(share)) < 4.5f || contrastOf(palette.textSecondary, over(share)) < 3f)) share -= 0.02f
    }
    return over(share)
}

private fun contrastOf(a: Color, b: Color): Float = (maxOf(a.luminance(), b.luminance()) + 0.05f) / (minOf(a.luminance(), b.luminance()) + 0.05f)

private val Small = RoundedCornerShape(10.dp)
private val Medium = RoundedCornerShape(14.dp)
private val Row = RoundedCornerShape(18.dp)
private val Pill = RoundedCornerShape(50)
private val Straight = RoundedCornerShape(0.dp)

/** Dayi Player's own visual language, derived from the app logo (deep navy, blue → cyan). */
object Tokens {
    val Background: Color get() = ThemeState.palette.background
    val Surface: Color get() = ThemeState.palette.surface
    val Raised: Color get() = ThemeState.palette.raised
    /** Cards and rows that stand on a page, and their stronger tone; a gap between them. See-through over a backdrop. */
    val Cell: Color get() = ThemeState.palette.cell
    val CellRaised: Color get() = ThemeState.palette.cellRaised
    val Gap: Color get() = if (ThemeState.palette.backdrop == null) Background else Color.Transparent
    val Outline: Color get() = ThemeState.palette.outline
    val Text: Color get() = ThemeState.palette.text
    val TextSecondary: Color get() = ThemeState.palette.textSecondary
    val Blue: Color get() = ThemeState.palette.brand

    /** The accent colour (named Cyan for its default). */
    val Cyan: Color get() = ThemeState.accent
    val Danger = Color(0xFFFF5A6E)
    /** The playing ("live") channel: its own colour, different from the focus. */
    val Live: Color get() = ThemeState.palette.live
    /** The playing channel's outline: a light tone of it, so the yellow selection stands out over it. */
    val LiveSoft: Color get() = ThemeState.palette.liveSoft.copy(alpha = 0.6f)
    /** The channel the viewer is moving through with Up/Down in the guide: yellow, noticed at once. */
    val Selector: Color get() = ThemeState.palette.selector
    /** The TV guide's programme on air, and the part of it that has played. */
    val OnAir: Color get() = ThemeState.palette.onAir
    val Elapsed: Color get() = ThemeState.palette.elapsed
    /** The guide's clock times and descriptions. */
    val Time: Color get() = ThemeState.palette.time
    val Description: Color get() = ThemeState.palette.description
    /** The selected programme in the guide: filled with the selection colour in a text page theme, else a tint of it. */
    val FilledSelection: Boolean get() = ThemeState.palette.textPage
    /** One frame around the whole selected row; glass and text pages frame the channel and the programme each. */
    val RowFrame: Boolean get() = !FilledSelection && ThemeState.palette.edge == null

    /** Panel backgrounds over video; "UI transparency" makes them more see-through. */
    // Neutral black (not the navy background) so panels over the video never tint the picture blue.
    val Scrim: Color get() = Color.Black.copy(alpha = 0.86f * (1f - ThemeState.transparency / 100f))
    val ScrimSoft: Color get() = Color.Black.copy(alpha = 0.58f * (1f - ThemeState.transparency / 100f))

    val BrandGradient: Brush get() = Brush.horizontalGradient(listOf(Blue, if (Cyan.luminance() > 0.7f) lerp(Cyan, Blue, 0.5f) else Cyan)) // white text stands on it

    /** TVs draw Dayi Player at 960 × 540 dp (2× on a 1080p panel), so margins stay small: 24 dp = 48 px. */
    val SafeMargin = 24.dp
    val Shape: RoundedCornerShape get() = corners(Medium)
    val SmallShape: RoundedCornerShape get() = corners(Small)
    /** Settings rows and other list rows (Expressive look: rounder than cards' content). */
    val RowShape: RoundedCornerShape get() = corners(Row)
    val PillShape: RoundedCornerShape get() = corners(Pill)
    /** [round], or straight corners in a theme that has them. */
    fun corners(round: RoundedCornerShape): RoundedCornerShape = if (ThemeState.palette.square) Straight else round

    /** Focused rows and cards: a glow of the accent over the raised surface (white text stays readable). */
    val Focused: Color get() = focusedOf(Cyan, ThemeState.palette)
    /** The selected (current) item when not focused: a faint accent tint. */
    val Selected: Color get() = Cyan.copy(alpha = 0.12f).compositeOver(Cell)

    val LogoShape: Shape get() = when (ThemeState.logoStyle) {
        LogoStyle.ROUNDED -> SmallShape
        LogoStyle.SQUARE -> RectangleShape
        LogoStyle.CIRCLE -> CircleShape
    }

    /** Focused items grow slightly; "Animations" off keeps them still. */
    val FocusScale: Float get() = if (ThemeState.animations) 1.03f else 1f
    val FocusBorder = 2.dp

    /** All UI motion stays short and simple so TV GPUs never drop frames. */
    const val MotionMs = 140
    fun <T> motion(): FiniteAnimationSpec<T> = if (ThemeState.animations) tween(durationMillis = MotionMs, easing = FastOutSlowInEasing) else snap()

    val TitleSize = 24.sp
    val HeadingSize = 18.sp
    val BodySize = 15.sp
    val CaptionSize = 12.sp
}
