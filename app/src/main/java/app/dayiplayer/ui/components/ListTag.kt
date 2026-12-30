package app.dayiplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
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

/**
 * The tags to show beside channel names and film and series groups, by playlist id: every playlist's while "Playlist
 * abbreviation beside channel names" is on and two or more playlists are, else none. Provided by AppRoot, so every list
 * reads the same.
 */
val LocalListTags = compositionLocalOf { emptyMap<Long, ListTag>() }

/** The tag of [playlistId], where there is one to show. */
@Composable
fun ListMark(playlistId: Long?, modifier: Modifier = Modifier) {
    LocalListTags.current[playlistId]?.let { ListTagBadge(it, modifier) }
}

/**
 * The marks of the playlists a film or series group comes from ([ids], comma separated: same-named groups are one). The
 * first [MARKS] in the playlists' order, then how many more.
 */
@Composable
fun GroupMarks(ids: String?, modifier: Modifier = Modifier) {
    val all = LocalListTags.current
    val tags = ids?.split(',')?.mapNotNull { id -> id.toLongOrNull()?.let { all[it] } }?.sortedBy { it.place }.orEmpty()
    if (tags.isEmpty()) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        tags.take(MARKS).forEach { ListTagBadge(it) }
        if (tags.size > MARKS) Text("+${tags.size - MARKS}", maxLines = 1, softWrap = false, style = TextStyle(color = Tokens.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold))
    }
}

private const val MARKS = 3

/**
 * A channel's name with its playlist's tag after it. [name] gets the modifier to use: [modifier] itself without a tag, so
 * the layout is as before, or its share of the row beside the tag.
 */
@Composable
fun MarkedName(playlistId: Long?, modifier: Modifier = Modifier, name: @Composable (Modifier) -> Unit) {
    val tag = LocalListTags.current[playlistId]
    if (tag == null) name(modifier)
    else Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        name(Modifier.weight(1f, fill = false))
        ListTagBadge(tag)
    }
}

/** For a line of text that only takes words: "Name [EL]". */
fun markedName(name: String, tag: ListTag?): String = if (tag == null) name else "$name [${tag.short}]"

@Composable
fun ListTagBadge(tag: ListTag, modifier: Modifier = Modifier) {
    val color = listColor(tag.place)
    Box(modifier.background(color.copy(alpha = 0.22f), Tokens.SmallShape).semantics { contentDescription = tag.name }.testTag("list_tag").padding(horizontal = 5.dp, vertical = 1.dp)) {
        Text(tag.short, maxLines = 1, softWrap = false, style = TextStyle(color = color, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold))
    }
}
