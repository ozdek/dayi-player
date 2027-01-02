package app.dayiplayer.ui.search

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.AppGraph
import app.dayiplayer.core.sports.GameState
import app.dayiplayer.core.sports.Side
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.BoardGame
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.record.SportsRecordings
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.player.Choice
import app.dayiplayer.ui.player.ChoiceDialog
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import kotlinx.coroutines.launch

/** What a screen of games has open, and the scores it was asked to show. */
internal class GameActionsState {
    /** A game's channels: each with why, the pick remembered for the game or (the switch) its team. */
    var choosing by mutableStateOf<BoardGame?>(null)
    var forTeam by mutableStateOf(false)
    var menu by mutableStateOf<BoardGame?>(null)
    /** Spoiler-free: the games whose score the viewer asked to see (this visit only). */
    var revealed by mutableStateOf(emptySet<String>())
    /** A game's page (OK on a finished game, or hold OK → Game details), and its first button. */
    var detailsFor by mutableStateOf<BoardGame?>(null)
    val pageFocus = androidx.compose.ui.focus.FocusRequester()

    companion object {
        /** Keeps the open page and the scores shown while a game plays fullscreen; [find] a game by its [gameKey]. */
        fun saver(find: (String) -> BoardGame?) = androidx.compose.runtime.saveable.listSaver<GameActionsState, String>(
            save = { listOf(it.detailsFor?.let(::gameKey).orEmpty()) + it.revealed },
            restore = { saved -> GameActionsState().apply { detailsFor = find(saved.first()); revealed = saved.drop(1).toSet() } },
        )
    }
}

/** A game's own name in lists, reminders and what is saved. */
internal fun gameKey(g: BoardGame) = "${g.game.league}|${g.game.id}"

/**
 * OK and held OK on a game, the same on the Sports page and under the phone's empty search. [play] a channel, [toast] a line,
 * [changed]: a pick or a follow was saved, [refocus]: a dialog closed and the focus goes back to its game.
 */
internal class GameActions(
    val state: GameActionsState,
    val graph: AppGraph,
    val context: Context,
    val play: (ChannelEntity) -> Unit,
    val toast: (String) -> Unit,
    val changed: () -> Unit,
    val refocus: () -> Unit,
) {
    fun hidden(g: BoardGame) = scoreHidden(g, graph.settings.latest.sportsHideScores, state.revealed)

    /**
     * OK: a game on now (or starting within 10 minutes) plays, a later one gets a reminder, a finished one shows its
     * hidden score (spoiler-free), else its page.
     */
    fun open(g: BoardGame) {
        val game = g.game
        if (game.state == GameState.POST) {
            if (hidden(g)) state.revealed = state.revealed + game.id else state.detailsFor = g
            return
        }
        val best = g.channels.firstOrNull()
        when {
            // On now with nothing found: any channel can still be picked.
            best == null && (game.state == GameState.LIVE || game.allDay || game.startMs - System.currentTimeMillis() <= 10 * 60_000L) -> {
                state.forTeam = false
                state.choosing = g
            }
            best == null -> toast(noChannelText(g) ?: t("None of your channels lists this game yet"))
            // A tournament's start is only a date: no reminder at midnight in New York, its channels play.
            // The viewer's pick plays at once.
            game.state == GameState.LIVE || game.allDay || game.startMs - System.currentTimeMillis() <= 10 * 60_000L ->
                if (best.why == app.dayiplayer.data.Why.PICKED || g.channels.size == 1) play(best.channel) else { state.forTeam = false; state.choosing = g }
            else -> graph.appScope.launch { toast(toggleReminder(context, graph, best.channel, gameName(g), game.startMs, "${game.league}|${game.id}")) }
        }
    }
}

/** Sets or cancels the reminder, and says which. */
internal suspend fun toggleReminder(context: Context, graph: AppGraph, channel: ChannelEntity, title: String, startMs: Long, game: String?): String {
    val set = app.dayiplayer.data.Reminders.toggle(context, graph.settings, channel, title, startMs, game)
    return if (set) tf("Reminder set for %s", app.dayiplayer.ui.guide.dayLabel(startMs, System.currentTimeMillis()) + " " + app.dayiplayer.ui.clockTime(context, startMs)) else t("Reminder cancelled")
}

/**
 * The channel choice, the hold menu (show a hidden score, follow teams, the game's page, record) and the game's page.
 * [fresh]: a game as the last loading has it, for the open page; [picture]: that page may show the video.
 */
@Composable
internal fun GameDialogs(actions: GameActions, current: ChannelEntity?, hidden: (BoardGame) -> Boolean, picture: Boolean, fresh: (BoardGame) -> BoardGame) {
    val state = actions.state
    val graph = actions.graph
    val context = actions.context
    val nav = LocalNavigator.current
    val settings by graph.settings.screenSettings.collectAsStateWithLifecycle(graph.settings.latest)
    val kids by graph.profiles.kidsOn.collectAsStateWithLifecycle(false)
    val scope = rememberCoroutineScope()
    fun closeChoice() {
        state.choosing = null
        if (state.detailsFor != null) scope.launch { focusFirst(state.pageFocus) } else actions.refocus()
    }
    fun closeMenu() {
        state.menu = null
        actions.refocus()
    }
    // Under the channel choice, which its button opens.
    state.detailsFor?.let { opened ->
        val g = fresh(opened)
        fun close() { state.detailsFor = null; closeMenu() }
        val best = g.channels.firstOrNull()
        val recordings by remember { graph.db.recordings().observeActive() }.collectAsStateWithLifecycle(emptyList())
        val reminders = remember(settings.reminders) { app.dayiplayer.data.Reminders.all(settings).mapNotNullTo(HashSet()) { it.game } }
        val booked = booked(g, recordings)
        GamePage(
            g, hidden(g), current, settings,
            GamePageActions(
                play = actions.play,
                pick = { c ->
                    graph.appScope.launch { graph.scores.rememberPick(g.game, null, c.channel); actions.changed() }
                    actions.play(c.channel)
                },
                choose = { state.forTeam = false; state.choosing = g }.takeIf { g.game.state != GameState.POST },
                remind = best?.takeIf { g.game.state == GameState.PRE && !g.game.allDay }?.let {
                    { graph.appScope.launch { actions.toast(toggleReminder(context, graph, it.channel, gameName(g), g.game.startMs, "${g.game.league}|${g.game.id}")) } }
                },
                reminded = reminded(g, reminders),
                record = { if (booked) actions.toast(t("Recording scheduled")) else record(actions, g) }.takeIf { canRecord(g, settings, kids) },
                booked = booked,
                multiView = best?.takeIf { g.game.state != GameState.POST }?.let { { graph.multiViewExtra.value = it.channel; nav.push(Screen.MultiView) } },
                follow = { follow(actions, g, it) },
                showScore = { state.revealed = state.revealed + g.game.id },
            ),
            state.pageFocus, dialog = state.choosing != null, picture, ::close,
        )
        BackHandler { close() }
    }
    state.choosing?.let { g ->
        // "Always use TSN 1 for the Canadiens": the followed side's, else the home side's.
        val team = sides(g).filter { it.id != null }.let { s -> s.firstOrNull { it.id in g.followed } ?: g.game.home?.takeIf { it.id != null } }
        SportsChannelDialog(
            graph, t("Choose a channel"), g.channels.map { c -> Found(channelLabel(c), c.channel, whyText(c)) },
            ticked = { it.stableKey == current?.stableKey },
            onPick = { c ->
                closeChoice()
                val teamId = team?.id?.takeIf { state.forTeam }
                graph.appScope.launch { graph.scores.rememberPick(g.game, teamId, c); actions.changed() }
                actions.play(c)
            },
            onDismiss = ::closeChoice,
            toggle = team?.let { side -> app.dayiplayer.ui.player.ToggleChoice(tf("Always use it for %s", side.name), state.forTeam) { state.forTeam = it } },
            message = if (g.channels.isEmpty()) noChannelText(g) ?: t("None of your channels lists this game yet") else null,
        )
    }
    state.menu?.let { g ->
        ChoiceDialog(
            gameName(g),
            (if (hidden(g)) listOf(Choice(t("Show score"), false) { closeMenu(); state.revealed = state.revealed + g.game.id }) else emptyList()) +
            sides(g).filter { it.id != null }.map { side ->
                Choice(if (side.id in g.followed) tf("Unfollow %s", side.name) else tf("Follow %s", side.name), false) {
                    closeMenu()
                    follow(actions, g, side)
                }
            } + Choice(t("Game details"), false) { state.menu = null; state.detailsFor = g } +
                // A remembered pick plays at once on OK: here it can be changed (or another channel tried).
                (if (g.game.state != GameState.POST) listOf(Choice(t("Choose a channel"), false) { state.menu = null; state.forTeam = false; state.choosing = g }) else emptyList()) +
                // The best channel, from kick-off to its usual end (Settings → Recording's late minutes on top).
                (if (canRecord(g, settings, kids)) listOf(
                    Choice(t("Record this game"), false) {
                        closeMenu()
                        record(actions, g)
                    },
                ) else emptyList()) +
                // An imd-tv idea: the game beside what's playing, in multi-view.
                (g.channels.firstOrNull()?.takeIf { g.game.state != GameState.POST }?.let { best ->
                    listOf(Choice(t("Watch in multi-view"), false) { closeMenu(); graph.multiViewExtra.value = best.channel; nav.push(Screen.MultiView) })
                } ?: emptyList()),
            tag = "sports_game_menu", onDismiss = ::closeMenu,
        )
        BackHandler { closeMenu() }
    }
}

private fun canRecord(g: BoardGame, settings: AppSettings, kids: Boolean) =
    g.channels.isNotEmpty() && SportsRecordings.recordable(g.game) && settings.recordingAllowed && !kids

/** Books the game on its best channel, and says until when. */
private fun record(actions: GameActions, g: BoardGame) {
    actions.graph.appScope.launch {
        val until = SportsRecordings.record(actions.context, g)
        actions.toast(until?.let { tf("Recording until %s", app.dayiplayer.ui.guide.dayLabel(it, System.currentTimeMillis()) + " " + app.dayiplayer.ui.clockTime(actions.context, it)) } ?: t("Recording failed"))
    }
}

private fun follow(actions: GameActions, g: BoardGame, side: Side) {
    actions.graph.appScope.launch {
        actions.toast(if (actions.graph.scores.toggleFollow(g.game, side)) tf("Following %s", side.name) else tf("No longer following %s", side.name))
        actions.changed()
    }
}
