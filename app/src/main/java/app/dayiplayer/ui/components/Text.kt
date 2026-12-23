package app.dayiplayer.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.tv.material3.LocalTextStyle
import app.dayiplayer.ui.theme.ThemeState

/**
 * The TV library's Text in the theme's font. Most texts bring a whole TextStyle of their own, which leaves out any font
 * set around them, so it is put in here.
 */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    style: TextStyle = LocalTextStyle.current,
) = androidx.tv.material3.Text(
    text, modifier, color = color, fontSize = fontSize, fontWeight = fontWeight, textAlign = textAlign, overflow = overflow,
    softWrap = softWrap, maxLines = maxLines, minLines = minLines, style = style.inThemeFont(),
)

@Composable
fun Text(text: AnnotatedString, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current) =
    androidx.tv.material3.Text(text, modifier, style = style.inThemeFont())

/** Also for text fields, which don't go through [Text]. */
fun TextStyle.inThemeFont(): TextStyle {
    val font = ThemeState.palette.font ?: return this
    return if (fontFamily != null) this else copy(fontFamily = font)
}
