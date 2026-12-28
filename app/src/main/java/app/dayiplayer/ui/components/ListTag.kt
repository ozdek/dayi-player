package app.dayiplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.ui.theme.Tokens

/** The short name a channel carries where several playlists' channels are listed together. */
data class ListTag(val short: String, val place: Int, val name: String)

/** The colour a playlist is marked with, by its place among the playlists that are on. */
fun listColor(place: Int): Color = listOf(Color(0xFF2EC4B6), Color(0xFFF4A62A), Color(0xFFEC6A9C), Color(0xFF7C9CFF), Color(0xFF8FD16A))[place.mod(5)]

/** Up to three letters: the words' initials ("Ev Listesi" → EL), or the start of a single word. */
private fun shortName(name: String): String {
    val words = name.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
    val short = if (words.size > 1) words.take(3).joinToString("") { it.take(1) } else words.firstOrNull().orEmpty().take(3)
    return short.uppercase().ifEmpty { "?" }
}

/** A tag for every playlist that is on; none with one playlist alone. Two that would read the same are numbered. */
fun listTags(playlists: List<PlaylistEntity>): Map<Long, ListTag> {
    val on = playlists.filter { it.enabled }
    if (on.size < 2) return emptyMap()
    val used = mutableSetOf<String>()
    return on.mapIndexed { place, p ->
        var short = shortName(p.name)
        var n = 2
        while (!used.add(short)) short = shortName(p.name).take(2) + n++
        p.id to ListTag(short, place, p.name)
    }.toMap()
}

@Composable
fun ListTagBadge(tag: ListTag, modifier: Modifier = Modifier) {
    val color = listColor(tag.place)
    Box(modifier.background(color.copy(alpha = 0.22f), Tokens.SmallShape).semantics { contentDescription = tag.name }.testTag("list_tag").padding(horizontal = 5.dp, vertical = 1.dp)) {
        Text(tag.short, maxLines = 1, softWrap = false, style = TextStyle(color = color, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold))
    }
}
