package app.dayiplayer.ui.organise

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.BAR_LIMIT
import app.dayiplayer.data.DEFAULT_OPTION_CARDS
import app.dayiplayer.data.PlayerButtons
import app.dayiplayer.data.playerButtons
import app.dayiplayer.data.with
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.player.Choice
import app.dayiplayer.ui.player.ChoiceDialog
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.player.optionIcon
import app.dayiplayer.ui.player.touchPills
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.launch

/** What the player's bar held when it was last on the screen: where this screen starts if nobody chose yet. */
internal var lastShownBar: List<String>? = null

private const val BAR = 0
private const val MORE = 1
private const val HIDDEN = 2

/** A button being dragged by a finger: where it was picked up, and where the finger is (both in the window). */
private data class Drag(val tag: String, val from: Offset, val at: Offset)

private fun PlayerButtons.list(section: Int) = when (section) { BAR -> bar; MORE -> more; else -> hidden }

private fun PlayerButtons.sectionOf(tag: String) = if (tag in bar) BAR else if (tag in more) MORE else HIDDEN

/**
 * Which of the live player's buttons are in the bar, which under "More" and which nowhere, and in what order. The remote
 * picks a button up with OK and carries it with the arrows; a finger holds and drags it, or taps it for the choices.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OptionCardsScreen() {
    val graph = LocalGraph.current
    val tv = LocalFormFactor.current == FormFactor.TV
    var settings by remember { mutableStateOf(graph.settings.latest) }
    var buttons by remember { mutableStateOf(settings.playerButtons(lastShownBar)) }
    var picked by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf<String?>(null) }
    var drag by remember { mutableStateOf<Drag?>(null) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val focuses = remember { DEFAULT_OPTION_CARDS.associateWith { FocusRequester() } }
    val tileBounds = remember { mutableStateMapOf<String, Rect>() }
    val sectionBounds = remember { mutableStateMapOf<Int, Rect>() }
    val haptics = LocalHapticFeedback.current

    fun save(next: PlayerButtons) {
        buttons = next
        settings = settings.with(next)
        graph.appScope.launch { graph.settings.update { it.with(next) } }
    }

    LaunchedEffect(Unit) { (buttons.bar + buttons.more + buttons.hidden).firstOrNull()?.let { focuses[it] }?.let { focusSoon(it) } }
    // The focus goes with the button being carried.
    LaunchedEffect(buttons) { picked?.let { focuses[it] }?.let { focusSoon(it) } }

    fun drop(d: Drag) {
        val section = sectionBounds.entries.firstOrNull { it.value.contains(d.at) }?.key ?: return
        val list = buttons.list(section)
        // Onto a button: its place. Onto the empty part: the end.
        val over = list.indexOfFirst { it != d.tag && tileBounds[it]?.contains(d.at) == true }
        save(buttons.place(d.tag, section, if (over >= 0) over else list.size))
    }

    @Composable
    fun tile(tag: String) = key(tag) {
        var at by remember { mutableStateOf(Offset.Zero) }
        val place = Modifier
            .width(108.dp).height(76.dp)
            .onGloballyPositioned { at = it.positionInRoot(); tileBounds[tag] = it.boundsInRoot() }
            .testTag("button_$tag")
        val face = @Composable { TileFace(cardTitle(tag, settings), tag) }
        if (tv) {
            FocusSurface(
                onClick = { picked = if (picked == tag) null else tag },
                modifier = place.focusRequester(focuses.getValue(tag))
                    .then(if (picked == tag) Modifier.border(2.dp, Tokens.Cyan, Tokens.SmallShape) else Modifier),
                shape = Tokens.SmallShape,
                scale = 1.04f,
            ) { face() }
        } else {
            Box(
                place.background(Tokens.Cell, Tokens.SmallShape).alpha(if (drag?.tag == tag) 0.35f else 1f)
                    .clickable { menu = tag }
                    // After clickable, so it hears the finger first and a drag isn't a tap too.
                    .pointerInput(tag) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { start -> haptics.performHapticFeedback(HapticFeedbackType.LongPress); drag = Drag(tag, at + start, at + start) },
                            onDrag = { change, amount -> change.consume(); drag = drag?.let { it.copy(at = it.at + amount) } },
                            onDragEnd = { drag?.let { if ((it.at - it.from).getDistance() > 8f) drop(it) }; drag = null },
                            onDragCancel = { drag = null },
                        )
                    },
            ) { face() }
        }
    }

    ManagerFrame(
        t("Player buttons"),
        if (tv) t("OK picks up a button, the arrows move it, OK again puts it down.") else t("Hold a button and drag it where you want it, or tap it for the choices."),
        "option_cards",
        actions = {
            ActionButton(t("Restore defaults"), {
                picked = null
                val standard = settings.copy(optionCards = DEFAULT_OPTION_CARDS, hiddenOptionCards = AppSettings().hiddenOptionCards)
                settings = standard
                buttons = standard.playerButtons()
                graph.appScope.launch { graph.settings.update { it.copy(optionCards = standard.optionCards, hiddenOptionCards = standard.hiddenOptionCards) } }
            }, tag = "cards_reset")
        },
    ) {
        // Registered after the screen's own Back, so a carried button is put down first.
        BackHandler(enabled = picked != null) { picked = null }
        Box(
            Modifier.onGloballyPositioned { origin = it.positionInRoot() }.onPreviewKeyEvent { event ->
                val tag = picked ?: return@onPreviewKeyEvent false
                val step = when (event.key) {
                    Key.DirectionLeft -> -1 to 0
                    Key.DirectionRight -> 1 to 0
                    Key.DirectionUp -> 0 to -1
                    Key.DirectionDown -> 0 to 1
                    else -> return@onPreviewKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown) {
                    val section = buttons.sectionOf(tag)
                    val i = buttons.list(section).indexOf(tag)
                    val (dx, dy) = step
                    when {
                        dx != 0 -> if (i + dx in buttons.list(section).indices) save(buttons.place(tag, section, i + dx))
                        section + dy in BAR..HIDDEN -> save(buttons.place(tag, section + dy, if (section + dy == BAR) buttons.bar.size else 0))
                    }
                }
                true
            },
        ) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState(), enabled = drag == null).padding(4.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                listOf(
                    Triple(BAR, t("Bottom bar"), tf("%s of %s, shown from left to right in this order", buttons.bar.size, BAR_LIMIT)),
                    Triple(MORE, t("More"), t("Behind \"More\" in the player")),
                    Triple(HIDDEN, t("Hidden"), t("Not shown anywhere")),
                ).forEach { (section, title, hint) ->
                    Column(
                        Modifier.fillMaxWidth().onGloballyPositioned { sectionBounds[section] = it.boundsInRoot() }.testTag("buttons_section_$section"),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(title, style = TextStyle(color = Tokens.Text, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.SemiBold))
                        Text(hint, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
                        if (section == BAR && !tv && touchPills()) {
                            Text(tf("On a phone the bar shows at most %s.", BAR_LIMIT - 2), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
                        }
                        FlowRow(
                            Modifier.fillMaxWidth().heightIn(min = 76.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            buttons.list(section).forEach { tile(it) }
                            // Always the bar's last: not one to move.
                            if (section == BAR) Box(Modifier.width(108.dp).height(76.dp).alpha(0.4f).background(Tokens.Cell, Tokens.SmallShape)) { TileFace(t("More"), "option_more") }
                        }
                    }
                }
            }
            drag?.let { d ->
                Box(
                    Modifier.offset { IntOffset((d.at.x - origin.x - 54.dp.toPx()).toInt(), (d.at.y - origin.y - 76.dp.toPx()).toInt()) }
                        .width(108.dp).height(76.dp).background(Tokens.Raised, Tokens.SmallShape).border(2.dp, Tokens.Cyan, Tokens.SmallShape),
                ) { TileFace(cardTitle(d.tag, settings), d.tag) }
            }
        }
    }

    menu?.let { tag ->
        val section = buttons.sectionOf(tag)
        val list = buttons.list(section)
        val i = list.indexOf(tag)
        fun move(to: Int, index: Int) { save(buttons.place(tag, to, index)); menu = null }
        ChoiceDialog(
            title = cardTitle(tag, settings),
            choices = listOfNotNull(
                Choice(t("Add to the bar"), false) { move(BAR, buttons.bar.size) }.takeIf { section != BAR },
                Choice(t("Move to More"), false) { move(MORE, buttons.more.size) }.takeIf { section != MORE },
                Choice(t("Move left"), false) { move(section, i - 1) }.takeIf { section != HIDDEN && i > 0 },
                Choice(t("Move right"), false) { move(section, i + 1) }.takeIf { section != HIDDEN && i < list.lastIndex },
                Choice(t("Hide"), false) { move(HIDDEN, buttons.hidden.size) }.takeIf { section != HIDDEN },
            ),
            tag = "button_menu", onDismiss = { menu = null },
        )
    }
}

@Composable
private fun TileFace(title: String, tag: String) {
    Column(
        Modifier.width(108.dp).height(76.dp).padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(if (tag == "option_more") Icons.Rounded.MoreHoriz else optionIcon(tag), contentDescription = null, tint = Tokens.Cyan, modifier = Modifier.size(22.dp))
        Text(title, maxLines = 2, style = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize, textAlign = TextAlign.Center))
    }
}
