package app.dayiplayer.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dayiplayer.core.match.Seen
import app.dayiplayer.core.sports.GameState
import app.dayiplayer.core.sports.Side
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.BoardGame
import app.dayiplayer.data.GameChannel
import app.dayiplayer.data.GameDetails
import app.dayiplayer.data.SportsScores
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.NameText
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import app.dayiplayer.ui.theme.pageBackground
import kotlinx.coroutines.delay

/** What the buttons of a game's page do; null: that button isn't there. */
internal class GamePageActions(
    val play: (ChannelEntity) -> Unit,
    val pick: (GameChannel) -> Unit,
    val choose: (() -> Unit)?,
    val remind: (() -> Unit)?,
    val reminded: Boolean,
    val record: (() -> Unit)?,
    val booked: Boolean,
    val multiView: (() -> Unit)?,
    val follow: (Side) -> Unit,
    val showScore: () -> Unit,
)

private enum class GamePart { SUMMARY, STATS, LINE_UPS, TABLE }

/**
 * A game's page: its picture (once one of its channels plays; [picture]: this place can show one), the score, what can be
 * done with it, and ESPN's details, loaded now and every minute while the game is on. With its score hidden (spoiler-free)
 * what tells it (the score by period, the moments, the stats, the table) is left out.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun GamePage(
    g: BoardGame, scoreHidden: Boolean, current: ChannelEntity?, settings: AppSettings, actions: GamePageActions,
    /** The button the focus starts on, and comes back to. */
    first: FocusRequester,
    /** A dialog lies over the page: it may take the focus. */
    dialog: Boolean, picture: Boolean, onClose: () -> Unit,
) {
    val graph = LocalGraph.current
    val details by produceState<GameDetails?>(null, g.game.id, g.game.state) {
        while (true) {
            value = graph.scores.details(g.game) ?: value ?: GameDetails()
            if (g.game.state != GameState.LIVE) break
            delay(60_000)
        }
    }
    val hole = remember { mutableStateOf(Rect.Zero) }
    val playing = g.channels.firstOrNull { sameChannel(it.channel, current) }
    val showPicture = picture && playing != null
    var part by rememberSaveable(g.game.id) { mutableStateOf(GamePart.SUMMARY) }
    val chosenPart = remember { FocusRequester() }

    val watchable = playing != null || (g.game.state != GameState.POST && g.channels.isNotEmpty() && (g.game.state == GameState.LIVE || g.game.allDay || g.game.startMs - System.currentTimeMillis() <= 10 * 60_000L))
    // Which button is the first one: a game that starts or ends swaps it, and the focus must not vanish with the old one.
    val lead = when {
        scoreHidden -> "score"
        watchable -> "watch"
        actions.remind != null -> "remind"
        else -> "back"
    }
    LaunchedEffect(lead) { focusFirst(first) }
    fun lead(name: String) = if (lead == name) Modifier.focusRequester(first) else Modifier

    val d = details
    val parts = buildList {
        add(GamePart.SUMMARY to Segment(t("Summary"), null, "game_part_summary"))
        if (!scoreHidden && d != null && (d.stats.isNotEmpty() || d.lineScore.isNotEmpty())) add(GamePart.STATS to Segment(t("Stats"), null, "game_part_stats"))
        if (d != null && (d.lineUps.isNotEmpty() || d.injuries.isNotEmpty())) add(GamePart.LINE_UPS to Segment(t("Line-ups"), null, "game_part_line_ups"))
        if (!scoreHidden && SportsScores.hasStandings(g.league)) add(GamePart.TABLE to Segment(t("Standings"), null, "game_part_table"))
    }
    val shown = part.takeIf { p -> parts.any { it.first == p } } ?: GamePart.SUMMARY

    val buttons: List<@Composable () -> Unit> = buildList {
        if (scoreHidden) add { ActionButton(t("Show score"), actions.showScore, lead("score"), primary = true, tag = "game_show_score", icon = Icons.Rounded.Visibility) }
        if (watchable) add {
            ActionButton(
                if (playing != null) t("Full screen") else t("Watch"), { actions.play((playing ?: g.channels.first()).channel) }, lead("watch"), primary = !scoreHidden,
                tag = "game_watch", icon = if (playing != null) Icons.Rounded.Fullscreen else Icons.Rounded.PlayArrow,
            )
        }
        actions.remind?.let { add { ActionButton(if (actions.reminded) t("Cancel reminder") else t("Remind me"), it, lead("remind"), tag = "game_remind", icon = if (actions.reminded) Icons.Rounded.NotificationsActive else Icons.Rounded.Notifications) } }
        actions.choose?.let { add { ActionButton(t("Choose a channel"), it, tag = "game_choose", icon = Icons.Rounded.Tv) } }
        actions.record?.let { add { ActionButton(if (actions.booked) t("Recording scheduled") else t("Record"), it, tag = "game_record", icon = Icons.Rounded.FiberManualRecord) } }
        actions.multiView?.let { add { ActionButton(t("Watch in multi-view"), it, tag = "game_multi_view", icon = Icons.Rounded.GridView) } }
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }
            .pageBackground({ hole.value.takeIf { showPicture && it != Rect.Zero } })
            .focusProperties { onExit = { if (!dialog) cancelFocusChange() } }.focusGroup().testTag("game_details"),
    ) {
        val wide = maxWidth >= 700.dp
        // A phone on its side: the page scrolls as a whole, and the details keep a readable height.
        val low = maxHeight < 480.dp
        Column(
            Modifier.fillMaxSize().then(if (low) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(start = Tokens.SafeMargin, end = Tokens.SafeMargin, top = if (wide) 18.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RoundButton(Icons.AutoMirrored.Rounded.ArrowBack, t("Back"), "game_back", lead("back"), onClick = onClose)
                Text(gameName(g), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f), style = TextStyle(color = Tokens.Text, fontSize = if (wide) Tokens.TitleSize else Tokens.HeadingSize, fontWeight = FontWeight.ExtraBold))
                if (wide) Text(t(g.league.name), maxLines = 1, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize, fontWeight = FontWeight.Medium))
            }
            val image: @Composable (Modifier) -> Unit = { m ->
                playing?.let { PagePicture(it.channel, shortScore(g)?.takeUnless { scoreHidden }, m, { r -> hole.value = r }) { actions.play(it.channel) } }
            }
            if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (showPicture) image(Modifier.width(336.dp).aspectRatio(16f / 9f))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ScorePanel(g, scoreHidden, actions.follow)
                        ButtonRow(buttons)
                    }
                }
            } else {
                if (showPicture) image(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                ScorePanel(g, scoreHidden, actions.follow)
                ButtonRow(buttons)
            }
            if (parts.size > 1) Segments(parts.map { it.second }, parts.indexOfFirst { it.first == shown }, chosenPart, fill = true) { part = parts[it].first }
            val body = if (low) Modifier.fillMaxWidth().height(320.dp) else Modifier.fillMaxWidth().weight(1f)
            when {
                shown == GamePart.TABLE -> LeagueTable(g.league, settings, body, setOfNotNull(g.game.home?.id, g.game.away?.id))
                shown == GamePart.STATS && d != null -> Panels(body, wide, listOf(statsPanel(d, Int.MAX_VALUE), periodsPanel(d)))
                shown == GamePart.LINE_UPS && d != null -> Panels(
                    body, wide,
                    d.lineUps.map { (team, players) -> Panel(team, players.map { p -> { DetailLine(p) } }) } +
                        d.injuries.map { (team, players) -> Panel(t("Injuries") + " · " + team, players.map { p -> { DetailLine(injuredWords(p)) } }) },
                )
                else -> Panels(body, wide, summary(g, d, scoreHidden, current, wide, actions))
            }
        }
    }
}

/** The page's buttons in one line that scrolls: every size of screen has room for the first ones. */
@Composable
private fun ButtonRow(buttons: List<@Composable () -> Unit>) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(4.dp), verticalAlignment = Alignment.CenterVertically) {
        items(buttons.size) { buttons[it]() }
    }
}

/** Badge, big score, badge; under it how the game stands. An event (a race) has its name and session instead. */
@Composable
private fun ScorePanel(g: BoardGame, scoreHidden: Boolean, onFollow: (Side) -> Unit) {
    val both = sides(g)
    Column(
        Modifier.fillMaxWidth().background(Tokens.Cell, Tokens.corners(RoundedCornerShape(18.dp))).padding(horizontal = 14.dp, vertical = 10.dp).testTag("game_score"),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (both.size == 2) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val (a, b) = both
            PanelSide(a, g, onFollow, Modifier.weight(1f))
            val told = !scoreHidden && g.game.state != GameState.PRE && a.score != null && b.score != null
            Text(if (told) "${a.score} – ${b.score}" else "–", maxLines = 1, style = TextStyle(color = Tokens.Text, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold))
            PanelSide(b, g, onFollow, Modifier.weight(1f))
        } else Text(eventName(g.game), maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val live = g.game.state == GameState.LIVE
            if (live) Box(Modifier.size(8.dp).background(Tokens.Live, CircleShape))
            val day = if (live) "" else app.dayiplayer.ui.guide.dayLabel(g.dayMs, System.currentTimeMillis()) + " · "
            Text(
                if (scoreHidden) t("Score hidden") else day + statusText(g, mine = false, hideScore = false).orEmpty(), maxLines = 1,
                style = TextStyle(color = if (live) Tokens.Live else Tokens.TextSecondary, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold),
            )
        }
        if (g.channels.isEmpty() && g.game.state != GameState.POST) noChannelText(g)?.let { Text(it, maxLines = 2, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize, textAlign = TextAlign.Center)) }
    }
}

/** A side with its badge, its name and the star that follows it. */
@Composable
private fun PanelSide(side: Side, g: BoardGame, onFollow: (Side) -> Unit, modifier: Modifier) {
    val followed = side.id != null && side.id in g.followed
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TeamLogo(side.logo, side.short, 44.dp)
            if (side.id != null) RoundButton(
                if (followed) Icons.Rounded.Star else Icons.Rounded.StarBorder, if (followed) tf("Unfollow %s", side.name) else tf("Follow %s", side.name),
                "game_follow_${side.id}", on = followed,
            ) { onFollow(side) }
        }
        Text(side.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.Bold))
    }
}

/** A titled list; each of its lines takes the focus, so a remote scrolls it. */
private class Panel(val title: String, val lines: List<@Composable () -> Unit>, val empty: String? = null)

/** Side by side where there is room, else one list under the other. */
@Composable
private fun Panels(modifier: Modifier, wide: Boolean, panels: List<Panel>) {
    val full = panels.filter { it.lines.isNotEmpty() || it.empty != null }
    val space = PaddingValues(start = 6.dp, end = 6.dp, top = 4.dp, bottom = Tokens.SafeMargin)
    val title: @Composable (Panel) -> Unit = { p ->
        Text(p.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp, top = 6.dp, bottom = 4.dp), style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.BodySize, fontWeight = FontWeight.Bold))
    }
    val empty: @Composable (Panel) -> Unit = { p -> p.empty?.let { Text(it, modifier = Modifier.padding(horizontal = 10.dp).testTag("game_details_empty"), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize)) } }
    if (wide) Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        full.forEach { p ->
            Column(Modifier.weight(1f).fillMaxHeight().padding(bottom = 12.dp).background(Tokens.Surface, Tokens.corners(RoundedCornerShape(16.dp)))) {
                title(p)
                if (p.lines.isEmpty()) empty(p) else LazyColumn(contentPadding = space, verticalArrangement = Arrangement.spacedBy(3.dp)) { items(p.lines.size) { p.lines[it]() } }
            }
        }
    } else LazyColumn(modifier, contentPadding = space, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        full.forEach { p ->
            item { title(p) }
            if (p.lines.isEmpty()) item { empty(p) } else items(p.lines.size) { p.lines[it]() }
        }
    }
}

@Composable
private fun Line(tag: String? = null, onClick: () -> Unit = {}, content: @Composable () -> Unit) {
    FocusSurface(onClick = onClick, modifier = Modifier.fillMaxWidth().then(if (tag != null) Modifier.testTag(tag) else Modifier), shape = Tokens.SmallShape, scale = 1f) {
        Box(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) { content() }
    }
}

@Composable
private fun DetailLine(text: String, lead: String? = null) = Line {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        lead?.takeIf { it.isNotEmpty() }?.let { Text(it, maxLines = 1, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Bold)) }
        Text(text, style = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize))
    }
}

@Composable
private fun summary(g: BoardGame, d: GameDetails?, scoreHidden: Boolean, current: ChannelEntity?, wide: Boolean, actions: GamePageActions): List<Panel> {
    val moments = d?.moments.orEmpty().let { if (g.game.state == GameState.LIVE) it.asReversed() else it }
    val told = when {
        d == null -> Panel(t("Moments"), emptyList(), t("Loading…"))
        scoreHidden -> Panel(t("Moments"), emptyList(), t("Score hidden: the score by period, the moments, the stats and the table are left out."))
        moments.isNotEmpty() -> Panel(t("Moments"), moments.map { m -> { DetailLine(momentWords(m).toList().filter(String::isNotEmpty).joinToString("  ·  "), m.clock) } })
        d.isEmpty -> Panel(t("Moments"), emptyList(), t("No details for this game yet."))
        else -> null
    }
    val form = d?.form.orEmpty().takeIf { it.isNotEmpty() }?.let { f -> Panel(t("Recent form"), f.map { (team, results) -> { DetailLine("$team:  ${formWords(results)}") } }) }
    val stats = d?.takeUnless { scoreHidden }?.let { statsPanel(it, 6) }?.takeIf { it.lines.isNotEmpty() }
    val channels = if (g.game.state == GameState.POST) null else Panel(
        t("Channels"),
        g.channels.mapIndexed { i, c -> { ChannelLine(c, sameChannel(c.channel, current), "game_channel_$i") { actions.pick(c) } } },
        noChannelText(g) ?: t("None of your channels lists this game yet"),
    )
    // Three side by side at most; under each other there is room for all, what can be pressed first.
    return if (wide) listOfNotNull(told, stats, form.takeIf { stats == null || told == null || channels == null }, channels) else listOfNotNull(channels, told, stats, form)
}

/** A channel with the game: OK plays it, and it is the game's channel from then on. */
@Composable
private fun ChannelLine(c: GameChannel, plays: Boolean, tag: String, onClick: () -> Unit) = Line(tag, onClick) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            app.dayiplayer.ui.components.MarkedName(c.channel.playlistId) { m -> NameText(c.channel.name, twoLines = false, scroll = false, modifier = m, style = TextStyle(color = if (plays) Tokens.Cyan else Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold)) }
            Text(whyText(c), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
        }
        if (plays) app.dayiplayer.ui.guide.PlayingBars("game_channel_playing")
        else Text(if (c.seen == Seen.SURE) t("Showing it") else t("Maybe"), maxLines = 1, style = TextStyle(color = if (c.seen == Seen.SURE) Tokens.Cyan else Tokens.TextSecondary, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold))
    }
}

private fun periodsPanel(d: GameDetails) = Panel(
    t("Score by period"),
    d.lineScore.map { l -> { DetailLine("${l.team}:  ${l.periods.joinToString("  ")}" + l.total?.let { "   =  $it" }.orEmpty()) } },
)

/** The two sides' values with a bar that shows who has more. */
private fun statsPanel(d: GameDetails, most: Int) = Panel(
    t("Team stats") + d.statTeams?.let { (a, b) -> " · $a – $b" }.orEmpty(),
    d.stats.take(most).map { (label, a, b) -> { StatLine(t(label), a, b) } },
)

/** "54.3%", "12", "1:23" is no number: then there is no bar. */
internal fun share(a: String, b: String): Float? {
    val x = a.trim().removeSuffix("%").toFloatOrNull() ?: return null
    val y = b.trim().removeSuffix("%").toFloatOrNull() ?: return null
    return if (x < 0 || y < 0 || x + y <= 0) null else x / (x + y)
}

@Composable
private fun StatLine(label: String, a: String, b: String) = Line {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val number = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Bold)
            Text(a, maxLines = 1, style = number)
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 6.dp), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize, textAlign = TextAlign.Center))
            Text(b, maxLines = 1, style = number)
        }
        share(a, b)?.let { part ->
            Row(Modifier.fillMaxWidth().height(4.dp).clip(Tokens.PillShape), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                if (part > 0f) Box(Modifier.weight(part).fillMaxHeight().background(Tokens.Cyan))
                if (part < 1f) Box(Modifier.weight(1f - part).fillMaxHeight().background(Tokens.TextSecondary))
            }
        }
    }
}
