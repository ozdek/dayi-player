package app.dayiplayer.ui.theme

import androidx.compose.ui.graphics.Color
import app.dayiplayer.data.AppTheme

/**
 * One theme's colours; screens read them through [Tokens]. Every theme is dark with light text, because most texts name
 * their colour themselves: a light panel or a light focused row would leave them unreadable. Red stays the same in all.
 * PalettesTest checks that the texts are readable and that the colours with a meaning can't be mistaken for each other.
 */
data class Palette(
    val background: Color,
    val surface: Color,
    val raised: Color,
    val outline: Color,
    val text: Color,
    val textSecondary: Color,
    /** The theme's own accent, used while the accent colour is "Theme's colour". */
    val accent: Color,
    /** Where the brand gradient starts; it ends in the accent. */
    val brand: Color,
    /** The TV guide's programme on air, and the part of it that has played. */
    val onAir: Color,
    val elapsed: Color,
    /** How much of the accent a focused row takes: as much as its small text can bear. */
    val focusTint: Float = 0.38f,
    /** The playing ("live") channel: its own colour, different from the focus. */
    val live: Color = Color(0xFF3DDC84),
    val liveSoft: Color = Color(0xFF9BEFC0),
    /** The channel the viewer is moving through in the guide. */
    val selector: Color = Color(0xFFFFD23F),
)

private val DayiDark = Palette(
    background = Color(0xFF05080F), surface = Color(0xFF0B1220), raised = Color(0xFF121C30), outline = Color(0xFF1E2A44),
    text = Color(0xFFEAF2FF),
    // Brighter than the first 0xFF8DA2C0: times, descriptions and past shows were hard to read from the sofa (Reddit, 17 Dec).
    textSecondary = Color(0xFFA9BBD6),
    accent = Color(0xFF2EC5E8), brand = Color(0xFF2D6BFF),
    onAir = Color(0xFF0F1A2E), elapsed = Color(0xFF16263D),
)

private val DayiBlack = DayiDark.copy(
    background = Color(0xFF000000), surface = Color(0xFF0B0B0B), raised = Color(0xFF171717), outline = Color(0xFF282828),
)

private val BlueGrey = DayiDark.copy(
    background = Color(0xFF0F1720), surface = Color(0xFF18232E), raised = Color(0xFF223140), outline = Color(0xFF2E3F50),
)

private val NightBlue = Palette(
    background = Color(0xFF0A1440), surface = Color(0xFF132259), raised = Color(0xFF1D3178), outline = Color(0xFF304A9C),
    text = Color(0xFFF2F5FF), textSecondary = Color(0xFFBECAEE),
    accent = Color(0xFF8FB4FF), brand = Color(0xFF3F6BF0),
    onAir = Color(0xFF192B6C), elapsed = Color(0xFF243B8A), focusTint = 0.24f,
)

private val Forest = Palette(
    background = Color(0xFF07160F), surface = Color(0xFF0F2419), raised = Color(0xFF183526), outline = Color(0xFF28503B),
    text = Color(0xFFEDF7F0), textSecondary = Color(0xFFB2CFBD),
    accent = Color(0xFF5FD39A), brand = Color(0xFF1E8F63),
    onAir = Color(0xFF142E20), elapsed = Color(0xFF1F4431), focusTint = 0.26f,
    // The accent is green here, so what plays is sky blue.
    live = Color(0xFF5AC8FA), liveSoft = Color(0xFFABE3FC),
)

private val Burgundy = Palette(
    background = Color(0xFF1A080D), surface = Color(0xFF2A1017), raised = Color(0xFF3D1A23), outline = Color(0xFF5C2B37),
    text = Color(0xFFFFF0F1), textSecondary = Color(0xFFDDBBC1),
    accent = Color(0xFFF2B8A0), brand = Color(0xFFB0425C),
    onAir = Color(0xFF35161E), elapsed = Color(0xFF4C222D), focusTint = 0.26f,
)

private val Purple = Palette(
    background = Color(0xFF120B26), surface = Color(0xFF1E1440), raised = Color(0xFF2C1F5C), outline = Color(0xFF45337F),
    text = Color(0xFFF4F0FF), textSecondary = Color(0xFFC8BCE8),
    accent = Color(0xFFB79CFF), brand = Color(0xFF7446E8),
    onAir = Color(0xFF261A50), elapsed = Color(0xFF38296F), focusTint = 0.27f,
)

private val Graphite = Palette(
    background = Color(0xFF101216), surface = Color(0xFF1A1D23), raised = Color(0xFF282C35), outline = Color(0xFF3C424E),
    text = Color(0xFFF1F3F6), textSecondary = Color(0xFFBDC4CF),
    accent = Color(0xFF6FD0D8), brand = Color(0xFF2E7F8C),
    onAir = Color(0xFF22262E), elapsed = Color(0xFF323742), focusTint = 0.24f,
)

fun paletteOf(theme: AppTheme): Palette = when (theme) {
    AppTheme.DARK -> DayiDark
    AppTheme.BLACK -> DayiBlack
    AppTheme.BLUE_GREY -> BlueGrey
    AppTheme.NIGHT_BLUE -> NightBlue
    AppTheme.FOREST -> Forest
    AppTheme.BURGUNDY -> Burgundy
    AppTheme.PURPLE -> Purple
    AppTheme.GRAPHITE -> Graphite
}
