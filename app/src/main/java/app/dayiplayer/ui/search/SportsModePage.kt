package app.dayiplayer.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dayiplayer.core.sports.GameState
import app.dayiplayer.data.BoardGame
import app.dayiplayer.data.GameDetails
import app.dayiplayer.data.SportsGame
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.NameText
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.delay

private const val LIVE_PLACE = "live:"

/**
 * Sports Mode's page: the game playing in a big picture, today's games beside it (under it on an upright phone), and the
 * last moments of that game. [home]: where the focus starts, unless the viewer [moved] already.
 */
@Composable
internal fun SportsModePage(
    view: SportsView, home: FocusRequester, showPicture: Boolean, onBounds: (Rect) -> Unit, liveTv: Boolean, onLiveTv: (Boolean) -> Unit,
    onWholePage: () -> Unit, onLeave: () -> Unit, playlistId: Long?, moved: () -> Boolean,
) {
    val firstGame = remember { FocusRequester() }
    val today = view.schedule?.days?.firstOrNull { it.offset == 0 }
    val games = today?.let(view::leagues).orEmpty().flatMap { it.second }.distinctBy { it.game.id }
    // The followed teams' first.
    val order = compareBy<BoardGame>({ it.followed.isEmpty() }, { it.game.startMs })
    val live = games.filter { it.game.state == GameState.LIVE }.sortedWith(order)
    val next = games.filter { it.game.state == GameState.PRE }.sortedWith(order)

    LaunchedEffect(liveTv) { focusFirst(home) }
    // Live TV has nothing to wait for but the channel the focus was left on.
    val ready = if (liveTv) view.backTo?.startsWith(LIVE_PLACE) == true else today?.loaded == true && (live.isNotEmpty() || next.isNotEmpty())
    LaunchedEffect(ready) { if (ready && !view.phone && !moved()) { delay(50); if (!moved()) focusFirst(view.back, firstGame) } }

    BoxWithConstraints(Modifier.fillMaxSize().padding(start = Tokens.SafeMargin - 4.dp, end = Tokens.SafeMargin - 4.dp, top = if (view.phone) 12.dp else 18.dp).testTag("sports_mode")) {
        val wide = maxWidth >= 600.dp && maxWidth > maxHeight
        val picture: @Composable (Modifier) -> Unit = { m ->
            val current = view.current
            if (current != null && showPicture) PagePicture(current, view.score, m.aspectRatio(16f / 9f), onBounds, view.fullscreen)
            else Box(m.aspectRatio(16f / 9f).background(Tokens.Cell, Tokens.corners(RoundedCornerShape(18.dp))), contentAlignment = Alignment.Center) {
                if (showPicture) Text(t("Pick a game: it plays here."), modifier = Modifier.padding(20.dp), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize, textAlign = TextAlign.Center))
            }
        }
        val list: @Composable (Modifier) -> Unit = { m ->
            if (liveTv) SportsLiveTv(playlistId, view.current, view.play, m, onGames = { onLiveTv(false) }, each = { Modifier.remembersPlace(view, LIVE_PLACE + it.id) }) else ModeGames(view, live, next, today?.loaded == true, firstGame, m)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                SportsTitle(if (wide) Modifier else Modifier.weight(1f))
                if (wide) SportChips(view, Modifier.weight(1f), end = true)
                if (view.phone) RoundButton(Icons.AutoMirrored.Rounded.ExitToApp, t("Leave Sports Mode"), "sports_mode_toggle", on = true, onClick = onLeave)
            }
            val buttons: @Composable () -> Unit = {
                LazyRow(contentPadding = PaddingValues(4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    item { ActionButton(t("All games"), onWholePage, Modifier.focusRequester(home), tag = "sports_mode_all", icon = Icons.Rounded.CalendarMonth) }
                    item { ActionButton(if (liveTv) t("Games") else t("Live TV"), { onLiveTv(!liveTv) }, tag = "sports_mode_live_tv", icon = Icons.Rounded.LiveTv) }
                    if (!view.phone) item { ActionButton(t("Leave Sports Mode"), onLeave, tag = "sports_mode_toggle", icon = Icons.AutoMirrored.Rounded.ExitToApp) }
                }
            }
            if (wide) Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(Modifier.weight(0.6f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // The picture gives way on a low screen; the buttons and the moments keep their place.
                    Box(Modifier.weight(1f, fill = false)) { picture(Modifier) }
                    buttons()
                    ModeMoments(view)
                }
                list(Modifier.weight(0.4f).fillMaxHeight())
            } else {
                picture(Modifier.fillMaxWidth())
                buttons()
                if (view.sports.size > 1 && !liveTv) SportChips(view, Modifier.fillMaxWidth(), end = false)
                list(Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

/** On now, then what comes later today; with scores off, what the TV guide lists. */
@Composable
private fun ModeGames(view: SportsView, live: List<BoardGame>, next: List<BoardGame>, loaded: Boolean, first: FocusRequester, modifier: Modifier) {
    val scores = view.settings.sportsScores
    val guideNow = if (scores) emptyList() else view.now?.onNow.orEmpty()
    val guideLater = if (scores) emptyList() else view.now?.later.orEmpty()
    fun LazyListScope.games(id: String, name: String, list: List<BoardGame>, leads: Boolean) {
        if (list.isEmpty()) return
        item(key = "header|$id") { GamesHeader(name, list.size, star = false) }
        items(list.size, key = { "${list[it].game.league}|${list[it].game.id}" }) { i -> ViewRow(view, list[i], narrow = true, first.takeIf { leads && i == 0 }) }
    }
    fun LazyListScope.guide(id: String, name: String, list: List<SportsGame>, onHold: ((SportsGame) -> Unit)? = null, onClick: (SportsGame) -> Unit) {
        if (list.isEmpty()) return
        item(key = "header|$id") { GamesHeader(name, list.size, star = false) }
        items(list.size, key = { "$id|${list[it].programme.id}" }) { i -> GuideRow(list[i], "${id}_$i", Modifier.remembersPlace(view, "guide:$id:${list[i].programme.id}"), onHold?.let { hold -> { hold(list[i]) } }) { onClick(list[i]) } }
    }
    LazyColumn(modifier.testTag("sports_mode_games"), verticalArrangement = Arrangement.spacedBy(7.dp), contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 2.dp, bottom = Tokens.SafeMargin)) {
        games("live", t("Live now"), live, leads = true)
        games("next", t("Coming up"), next, leads = live.isEmpty())
        guide("sports_now", t("Live now"), guideNow, view.choose, view.watch)
        guide("sports_later", t("Coming up"), guideLater) { view.remind(app.dayiplayer.data.ProgrammeHit(it.programme, it.channels.first())) }
        if (live.isEmpty() && next.isEmpty() && guideNow.isEmpty() && guideLater.isEmpty()) item(key = "empty") {
            Text(
                if (if (scores) !loaded else view.now == null) t("Loading…") else t("No games in your leagues on this day."),
                modifier = Modifier.padding(8.dp).testTag("schedule_empty"), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize),
            )
        }
    }
}

@Composable
private fun GuideRow(g: SportsGame, tag: String, modifier: Modifier, onHold: (() -> Unit)?, onClick: () -> Unit) {
    FocusSurface(onClick = onClick, onLongClick = onHold, modifier = modifier.fillMaxWidth().testTag(tag), shape = Tokens.corners(RoundedCornerShape(16.dp)), scale = 1.02f) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(g.programme.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(app.dayiplayer.ui.components.formatTime(g.programme.startMs), maxLines = 1, style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Bold))
                app.dayiplayer.ui.components.MarkedName(g.channels.first().playlistId) { m -> NameText(g.channels.first().name, twoLines = false, scroll = false, modifier = m, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize)) }
            }
        }
    }
}

/** The last things that happened in the game on the picture; nothing when it is hidden or nothing is known. */
@Composable
private fun ModeMoments(view: SportsView) {
    val graph = LocalGraph.current
    val game = view.playing?.takeUnless(view.hidden)
    val details by produceState<GameDetails?>(null, game?.game?.id) {
        value = null
        while (game != null) {
            value = graph.scores.details(game.game) ?: value
            delay(60_000)
        }
    }
    val last = details?.moments.orEmpty().takeLast(3).asReversed()
    if (game == null || last.isEmpty()) return
    Column(Modifier.padding(horizontal = 6.dp, vertical = 2.dp).testTag("sports_mode_moments"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        last.forEach { m ->
            Text(
                (listOf(m.clock) + momentWords(m).toList()).filter(String::isNotEmpty).joinToString("  ·  "), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize),
            )
        }
    }
}
