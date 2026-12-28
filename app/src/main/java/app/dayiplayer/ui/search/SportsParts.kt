package app.dayiplayer.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.SportsBaseball
import androidx.compose.material.icons.rounded.SportsBasketball
import androidx.compose.material.icons.rounded.SportsCricket
import androidx.compose.material.icons.rounded.SportsFootball
import androidx.compose.material.icons.rounded.SportsGolf
import androidx.compose.material.icons.rounded.SportsHockey
import androidx.compose.material.icons.rounded.SportsMma
import androidx.compose.material.icons.rounded.SportsMotorsports
import androidx.compose.material.icons.rounded.SportsRugby
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.SportsTennis
import androidx.compose.material.icons.rounded.SportsVolleyball
import androidx.compose.material.icons.rounded.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import app.dayiplayer.core.match.Seen
import app.dayiplayer.core.sports.GameState
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.BoardGame
import app.dayiplayer.data.DisplayMode
import app.dayiplayer.data.QuietLeague
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.RecordingEntity
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.NameText
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.player.VideoSlot
import app.dayiplayer.ui.player.tryFocus
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/** The sport of a league, from its ESPN path ("soccer/tur.1"), in English. */
internal fun sportOf(league: String): String = when (league.substringBefore('/')) {
    "soccer" -> "Football"
    "football" -> "American football"
    "basketball" -> "Basketball"
    "hockey" -> "Ice hockey"
    "baseball" -> "Baseball"
    "cricket" -> "Cricket"
    "racing" -> "Motorsport"
    "mma" -> "Fighting"
    "tennis" -> "Tennis"
    "golf" -> "Golf"
    "volleyball" -> "Volleyball"
    "lacrosse" -> "Lacrosse"
    "australian-football" -> "Australian football"
    else -> "Rugby"
}

internal fun sportIcon(sport: String): ImageVector = when (sport) {
    "Football" -> Icons.Rounded.SportsSoccer
    "American football" -> Icons.Rounded.SportsFootball
    "Basketball" -> Icons.Rounded.SportsBasketball
    "Ice hockey" -> Icons.Rounded.SportsHockey
    "Baseball" -> Icons.Rounded.SportsBaseball
    "Cricket" -> Icons.Rounded.SportsCricket
    "Motorsport" -> Icons.Rounded.SportsMotorsports
    "Fighting" -> Icons.Rounded.SportsMma
    "Tennis" -> Icons.Rounded.SportsTennis
    "Golf" -> Icons.Rounded.SportsGolf
    "Volleyball" -> Icons.Rounded.SportsVolleyball
    // The set has no lacrosse stick or Australian ball: hockey's stick, and the oval ball.
    "Lacrosse" -> Icons.Rounded.SportsHockey
    "Australian football" -> Icons.Rounded.SportsFootball
    else -> Icons.Rounded.SportsRugby
}

/** The channel [c] is the one playing. */
internal fun sameChannel(c: ChannelEntity, current: ChannelEntity?) = current != null && c.stableKey == current.stableKey && c.playlistId == current.playlistId

/** [current] is one of the game's channels: it is the game on the small picture. */
internal fun playsOn(g: BoardGame, current: ChannelEntity?) = g.game.state == GameState.LIVE && g.channels.any { sameChannel(it.channel, current) }

/** "Formula 1: next Bahrain Grand Prix, 12 Mar". */
internal fun quietText(q: QuietLeague): String = q.next?.let {
    tf("%s: next %s, %s", t(q.league.name), eventName(it), SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(it.startMs)))
} ?: tf("%s: nothing in these days", t(q.league.name))

/** Entering a strip goes to the chosen item, not to whichever is nearest. */
@OptIn(ExperimentalComposeUiApi::class)
internal fun Modifier.entersAt(chosen: FocusRequester): Modifier = focusProperties {
    // Moving the focus here is enough: cancelling as well would send the arrow on past the strip.
    onEnter = { if (requestedFocusDirection != FocusDirection.Enter) chosen.tryFocus() }
}.focusGroup()

/**
 * Gives the focus to the first of [targets] that takes it, and keeps asking for about a second: a row that was just made
 * (or a page under a closing dialog) refuses at first, and then nothing would have the focus.
 */
internal suspend fun focusFirst(vararg targets: FocusRequester) {
    repeat(60) {
        if (targets.any { it.tryFocus() }) return
        delay(16)
    }
}

/** Draws nothing while [covered], so the video shows through the page that lies over it. */
internal fun Modifier.hiddenWhile(covered: () -> Boolean): Modifier = drawWithContent { if (!covered()) drawContent() }

/** A sport (or a league) to choose: a pill with its icon. */
@Composable
internal fun SportChip(label: String, icon: ImageVector?, selected: Boolean, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FocusSurface(onClick = onClick, modifier = modifier.testTag(tag), shape = Tokens.PillShape, scale = 1.04f, container = if (selected) Tokens.Selected else Tokens.Cell) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val color = if (selected) Tokens.Cyan else Tokens.Text
            icon?.let { Icon(it, contentDescription = null, tint = color, modifier = Modifier.size(16.dp)) }
            Text(label, maxLines = 1, style = TextStyle(color = color, fontSize = Tokens.BodySize, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium))
        }
    }
}

/** A round button with only an icon ([label] is read out). */
@Composable
internal fun RoundButton(icon: ImageVector, label: String, tag: String, modifier: Modifier = Modifier, on: Boolean = false, onClick: () -> Unit) {
    FocusSurface(onClick = onClick, modifier = modifier.testTag(tag), shape = Tokens.PillShape, scale = 1.06f, container = if (on) Tokens.Selected else Tokens.Cell) {
        Icon(icon, contentDescription = label, tint = if (on) Tokens.Cyan else Tokens.Text, modifier = Modifier.padding(9.dp).size(18.dp))
    }
}

/** One part of a [Segments] switch. */
internal class Segment(val label: String, val icon: ImageVector?, val tag: String)

/** A switch of a few parts side by side in one bar. [chosenFocus] sits on the chosen part; [fill]: as wide as its place, in equal parts. */
@Composable
internal fun Segments(parts: List<Segment>, chosen: Int, chosenFocus: FocusRequester, modifier: Modifier = Modifier, fill: Boolean = false, onPick: (Int) -> Unit) {
    Row(
        modifier.then(if (fill) Modifier.fillMaxWidth() else Modifier).background(Tokens.Cell, Tokens.corners(RoundedCornerShape(14.dp))).padding(3.dp).entersAt(chosenFocus),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        parts.forEachIndexed { i, p ->
            val on = i == chosen
            FocusSurface(
                onClick = { onPick(i) }, shape = Tokens.corners(RoundedCornerShape(11.dp)), scale = 1.03f, container = if (on) Tokens.Selected else Color.Transparent,
                modifier = (if (fill) Modifier.weight(1f) else Modifier).then(if (on) Modifier.focusRequester(chosenFocus) else Modifier).testTag(p.tag),
            ) {
                Row(
                    (if (fill) Modifier.fillMaxWidth() else Modifier).padding(horizontal = if (fill) 4.dp else 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
                ) {
                    val color = if (on) Tokens.Cyan else Tokens.Text
                    p.icon?.let { Icon(it, contentDescription = null, tint = color, modifier = Modifier.size(16.dp)) }
                    Text(p.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = color, fontSize = Tokens.BodySize, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium))
                }
            }
        }
    }
}

/** A day of the strip: its name over its date and number of games. */
@Composable
internal fun DayPill(offset: Int, games: Int?, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val date = remember(offset) { java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_MONTH, offset) }.time }
    val name = when (offset) {
        -1 -> t("Yesterday")
        0 -> t("Today")
        1 -> t("Tomorrow")
        else -> SimpleDateFormat("EEEE", Locale.getDefault()).format(date)
    }
    val line = SimpleDateFormat("d MMM", Locale.getDefault()).format(date) + games?.let { " · $it" }.orEmpty()
    FocusSurface(
        onClick = onClick, modifier = modifier.testTag("schedule_day_$offset"), container = if (selected) Tokens.Selected else Tokens.Cell,
        shape = Tokens.corners(RoundedCornerShape(14.dp)), scale = 1.04f,
    ) {
        Column(Modifier.widthIn(min = 82.dp).padding(horizontal = 10.dp, vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(name, maxLines = 1, style = TextStyle(color = if (selected) Tokens.Cyan else Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.Bold))
            Text(line, maxLines = 1, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
        }
    }
}

/** Above a league's games: its name (a star for My teams) and how many there are. */
@Composable
internal fun GamesHeader(name: String, count: Int, star: Boolean) {
    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        if (star) Icon(Icons.Rounded.Star, contentDescription = null, tint = Tokens.Cyan, modifier = Modifier.size(16.dp))
        Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false), style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.Bold))
        Text(
            "$count", modifier = Modifier.background(Tokens.Outline, Tokens.PillShape).padding(horizontal = 8.dp),
            style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Bold),
        )
    }
}

/** What waits on a game: a reminder set for it, or a recording booked on one of its channels. */
internal fun reminded(g: BoardGame, reminders: Set<String>) = g.game.state == GameState.PRE && "${g.game.league}|${g.game.id}" in reminders

internal fun booked(g: BoardGame, recordings: List<RecordingEntity>) = g.game.state != GameState.POST && recordings.any { r ->
    r.startMs <= g.game.startMs + 30 * 60_000L && r.stopMs > g.game.startMs && g.channels.any { it.channel.stableKey == r.stableKey && it.channel.playlistId == r.playlistId }
}

/** The state a row needs beside its game. */
internal class RowNotes(val current: ChannelEntity?, val reminders: Set<String>, val recordings: List<RecordingEntity>)

/**
 * A game in one row: when (or how it stands), its sides with their scores (an event: its name), and the channel that has it
 * with what OK does there. [narrow]: the channel goes under the sides (phones, Sports Mode's list).
 */
@Composable
internal fun MatchRow(g: BoardGame, hideScore: Boolean, notes: RowNotes, settings: AppSettings, modifier: Modifier, narrow: Boolean, onClick: () -> Unit, onHold: () -> Unit) {
    val game = g.game
    FocusSurface(
        onClick = onClick, onLongClick = onHold, modifier = modifier.fillMaxWidth().testTag("schedule_game_${game.id}"),
        shape = Tokens.corners(RoundedCornerShape(16.dp)), scale = 1.02f,
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val live = game.state == GameState.LIVE
            Row(Modifier.width(62.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (live) Box(Modifier.size(7.dp).background(Tokens.Live, CircleShape))
                Text(
                    statusText(g, mine = false, hideScore = hideScore).orEmpty(), maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        color = when (game.state) { GameState.LIVE -> Tokens.Live; GameState.PRE -> Tokens.Text; GameState.POST -> Tokens.TextSecondary },
                        fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Bold,
                    ),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                val sides = sides(g)
                if (sides.isEmpty()) Text(eventName(game), maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.Medium))
                val decided = game.state == GameState.POST && sides.any { it.winner == true }
                sides.forEach { side ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TeamLogo(side.logo, side.short, 20.dp)
                        val dim = decided && !hideScore && side.winner != true
                        val color = if (dim) Tokens.TextSecondary else Tokens.Text
                        NameText(
                            side.name, twoLines = false, scroll = false, modifier = Modifier.weight(1f),
                            style = TextStyle(color = color, fontSize = Tokens.BodySize, fontWeight = if (side.id in g.followed) FontWeight.Bold else FontWeight.Medium),
                        )
                        if (game.state != GameState.PRE && !hideScore) Text(side.score.orEmpty(), maxLines = 1, style = TextStyle(color = color, fontSize = Tokens.BodySize, fontWeight = FontWeight.ExtraBold))
                    }
                }
                if (narrow && game.state != GameState.POST) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { RowChannel(g, notes, settings) }
                }
            }
            if (!narrow && game.state != GameState.POST) {
                Column(Modifier.width(112.dp), horizontalAlignment = Alignment.End) { RowChannel(g, notes, settings) }
            }
        }
    }
}

/** The channel of a row, and what OK does or what waits on it. */
@Composable
private fun RowChannel(g: BoardGame, notes: RowNotes, settings: AppSettings) {
    val best = g.channels.firstOrNull()
    if (best == null) {
        noChannelText(g)?.let { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize)) }
        return
    }
    val playing = g.channels.firstOrNull { sameChannel(it.channel, notes.current) }
    val shown = playing ?: best
    app.dayiplayer.ui.components.MarkedName(shown.channel.playlistId) { m -> NameText(shown.channel.name, twoLines = settings.twoLineNames, scroll = false, modifier = m, style = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Medium)) }
    val remote = LocalFormFactor.current == FormFactor.TV
    val soon = g.game.state == GameState.LIVE
    val (icon, text, color) = when {
        playing != null && soon -> Triple(null, if (remote) t("OK: full screen") else t("Playing"), Tokens.Cyan)
        booked(g, notes.recordings) -> Triple(Icons.Rounded.FiberManualRecord, t("Recording scheduled"), Tokens.Danger)
        reminded(g, notes.reminders) -> Triple(Icons.Rounded.Notifications, t("Reminder set"), Tokens.Cyan)
        shown.seen != Seen.SURE -> Triple(null, t("Maybe"), Tokens.TextSecondary)
        soon -> Triple(null, if (remote) t("OK: watch") else t("Watch"), Tokens.Live)
        else -> Triple(null, t("Showing it"), Tokens.Live)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        icon?.let { Icon(it, contentDescription = null, tint = color, modifier = Modifier.size(12.dp)) }
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = color, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold))
    }
}

/**
 * The channel playing, in a picture that never takes the focus (a touch opens it fullscreen): the arrows only ever go between
 * the page's own parts. [score] of its game on top, the channel's name at the bottom.
 */
@Composable
internal fun PagePicture(current: ChannelEntity, score: String?, modifier: Modifier, onBounds: (Rect) -> Unit, onTap: () -> Unit) {
    Box(modifier.testTag("sports_picture").pointerInput(onTap) { detectTapGestures { onTap() } }) {
        VideoSlot(DisplayMode.FIT, 100, Modifier.matchParentSize(), onBounds = onBounds)
        score?.let { PicturePill(it, FontWeight.Bold, Modifier.align(Alignment.TopStart)) }
        PicturePill(app.dayiplayer.ui.components.markedName(current.name, app.dayiplayer.ui.components.LocalListTags.current[current.playlistId]), FontWeight.Medium, Modifier.align(Alignment.BottomStart))
    }
}

@Composable
private fun PicturePill(text: String, weight: FontWeight, modifier: Modifier) {
    Box(modifier.padding(7.dp).background(Color.Black.copy(alpha = 0.62f), Tokens.PillShape).padding(horizontal = 9.dp, vertical = 2.dp)) {
        NameText(text, twoLines = false, scroll = false, style = TextStyle(color = Color.White, fontSize = Tokens.CaptionSize, fontWeight = weight))
    }
}

/** "GAL 2 – 1 FEN" for the picture; null when it is hidden or not a game of two sides. */
internal fun shortScore(g: BoardGame): String? = sides(g).takeIf { it.size == 2 && it.all { s -> s.score != null } }?.let { (a, b) -> "${a.short} ${a.score} – ${b.score} ${b.short}" }

/** The page's title with its icon. */
@Composable
internal fun RowScope.SportsTitle(modifier: Modifier = Modifier) {
    Icon(Icons.Rounded.SportsSoccer, contentDescription = null, tint = Tokens.Cyan, modifier = Modifier.size(24.dp))
    Text(t("Sports"), modifier = modifier, maxLines = 1, style = TextStyle(color = Tokens.Text, fontSize = Tokens.TitleSize, fontWeight = FontWeight.ExtraBold))
}
