package app.dayiplayer.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.InfoBarAlign
import app.dayiplayer.data.InfoBarElement
import app.dayiplayer.data.InfoBarItem
import app.dayiplayer.data.InfoBarPlace
import app.dayiplayer.data.InfoBarPrefs
import app.dayiplayer.data.InfoBarSize
import app.dayiplayer.data.LayoutElement
import app.dayiplayer.data.LayoutSpot
import app.dayiplayer.data.LayoutStep
import app.dayiplayer.data.VodElement
import app.dayiplayer.data.VodLayouts
import app.dayiplayer.data.filmsAsLive
import app.dayiplayer.data.item
import app.dayiplayer.data.lineCount
import app.dayiplayer.data.liveAsFilms
import app.dayiplayer.data.moved
import app.dayiplayer.data.put
import app.dayiplayer.data.sized
import app.dayiplayer.data.spot
import app.dayiplayer.data.stepped
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.player.Choice
import app.dayiplayer.ui.player.ChoiceDialog
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import app.dayiplayer.ui.theme.pageBackground
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** One player's layout, as the editor changes it. */
private class Bar<E>(
    /** Every element where it shows now. */
    val shown: List<InfoBarItem<E>>,
    val progress: E,
    val name: (E) -> String,
    val tag: (E) -> String,
    val places: (E) -> List<InfoBarPlace>,
    /** Why it may not show although placed. */
    val caption: (E) -> String?,
    /** In a spot, before another element or at the end of it. */
    val put: (AppSettings, E, LayoutSpot, E?) -> AppSettings,
    val sized: (AppSettings, E, InfoBarSize) -> AppSettings,
    /** Where it is in the ready layout, to show a hidden one again. */
    val home: (E) -> LayoutSpot,
)

/** What a finger holds: the element, where the finger is and what the chip says. */
private data class Drag(val element: Any, val at: Offset, val label: String)

/** Where the chips and their spots are on the screen, to tell what a finger lets go over. */
private class Places {
    val spots = mutableMapOf<LayoutSpot, Rect>()
    val chips = mutableMapOf<Any, Rect>()
    var origin = Offset.Zero
    fun spotAt(at: Offset) = spots.entries.firstOrNull { it.value.contains(at) }?.key
}

/**
 * Settings → Info bar and clock → "Player layout": the screen as the live player or the film player uses it, every
 * element in its place. With the remote OK picks an element up, the arrows move it and OK puts it down; holding OK opens
 * its size and hides it. By touch it is dragged, and a tap opens the same menu.
 */
@Composable
fun InfoBarLayoutScreen() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val nav = LocalNavigator.current
    BackHandler { nav.back() }
    val stored by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }
    val touch = LocalInputModeManager.current.inputMode == InputMode.Touch

    /** The film and series player's layout instead of live TV's. */
    var films by remember { mutableStateOf(false) }
    /** The element the remote holds, and the settings as they are while it is moved. */
    var held by remember { mutableStateOf<Any?>(null) }
    var draft by remember { mutableStateOf<AppSettings?>(null) }
    LaunchedEffect(stored) { if (held == null) draft = null }
    val settings = draft ?: stored
    /** The element whose menu is open, the one being asked where to go, and whether the ready layouts are listed. */
    var menu by remember { mutableStateOf<Any?>(null) }
    var asking by remember { mutableStateOf<Any?>(null) }
    var presets by remember { mutableStateOf(false) }
    var drag by remember { mutableStateOf<Drag?>(null) }
    val places = remember { Places() }

    val focuses = remember { mutableMapOf<String, FocusRequester>() }
    val views = remember { mutableMapOf<String, BringIntoViewRequester>() }
    fun focusOf(tag: String) = focuses.getOrPut(tag) { FocusRequester() }
    var refocus by remember { mutableStateOf<Pair<String, Int>?>(null) }
    fun focus(tag: String) { refocus = tag to ((refocus?.second ?: 0) + 1) }
    LaunchedEffect(Unit) { focus(liveBar(stored).let { it.tag(it.shown.first().element) }) }
    LaunchedEffect(refocus) {
        refocus?.let {
            withFrameNanos {}
            focusSoon(focusOf(it.first))
            views[it.first]?.bringIntoView()
        }
    }
    val holder = remember { FocusRequester() }

    /** The editor of one player: its canvas, its menus and the keys that move what is held. */
    @Composable
    fun <E : LayoutElement> Editor(bar: Bar<E>) {
        @Suppress("UNCHECKED_CAST")
        fun <T> element(of: Any?) = bar.shown.firstOrNull { it.element == of }?.element as T?
        val current by rememberUpdatedState(bar)
        val lines = bar.shown.lineCount()

        fun drop(keep: Boolean) {
            val tag = element<E>(held)?.let(bar.tag)
            val next = draft
            held = null
            if (keep && next != null) update { it.copy(infoBar = next.infoBar, showStreamBadges = next.showStreamBadges) } else draft = null
            tag?.let(::focus)
        }

        // Takes the remote's keys while something is held.
        var pressed by remember { mutableStateOf(false) }
        Box(
            Modifier.size(1.dp).focusRequester(holder).focusProperties { canFocus = held != null }.onPreviewKeyEvent { e ->
                val moving = element<E>(held) ?: return@onPreviewKeyEvent false
                val step = when (e.key) {
                    Key.DirectionLeft -> LayoutStep.LEFT
                    Key.DirectionRight -> LayoutStep.RIGHT
                    Key.DirectionUp -> LayoutStep.UP
                    Key.DirectionDown -> LayoutStep.DOWN
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (e.type == KeyEventType.KeyDown) pressed = true
                        else if (pressed) { pressed = false; drop(keep = true) }
                        return@onPreviewKeyEvent true
                    }
                    else -> return@onPreviewKeyEvent false
                }
                if (e.type == KeyEventType.KeyDown) {
                    bar.shown.stepped(moving, step, bar.places(moving))?.let { (spot, before) -> draft = bar.put(settings, moving, spot, before) }
                }
                true
            }.focusable().testTag("layout_holder"),
        )
        BackHandler(enabled = held != null) { drop(keep = false) }

        fun pick(element: E) {
            if (touch) {
                menu = element
            } else {
                pressed = false
                draft = stored
                held = element
                scope.launch { focusSoon(holder) }
            }
        }

        fun letGo() {
            val dragged = drag ?: return
            drag = null
            val latest = current
            val item = latest.shown.firstOrNull { it.element == dragged.element } ?: return
            val spot = places.spotAt(dragged.at)?.takeIf { it.place in latest.places(item.element) } ?: return
            // Before the first element of the spot that the finger is still ahead of.
            val before = latest.shown.filter { it.spot == spot && it.element != item.element }.firstOrNull { other ->
                val box = places.chips[other.element as Any] ?: return@firstOrNull false
                dragged.at.y < box.top || dragged.at.y <= box.bottom && dragged.at.x < box.center.x
            }?.element
            update { latest.put(it, item.element, spot, before) }
        }

        @Composable
        fun Chip(item: InfoBarItem<E>) {
            val element = item.element
            val tag = bar.tag(element)
            val label = bar.name(element)
            val lifted = held == element || drag?.element == element
            val style = TextStyle(color = Tokens.Text, fontSize = (12 * item.size.scale).sp)
            val base = Modifier.focusRequester(focusOf(tag)).bringIntoViewRequester(views.getOrPut(tag) { BringIntoViewRequester() })
                .onGloballyPositioned { places.chips[element as Any] = it.boundsInRoot() }
                .testTag(tag)
            val edge = if (lifted) Modifier.border(Tokens.FocusBorder, Tokens.Cyan, Tokens.SmallShape) else Modifier
            val text: @Composable () -> Unit = { Text(label, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = style, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            if (touch) {
                var from by remember { mutableStateOf(Offset.Zero) }
                Box(
                    base.then(edge).clip(Tokens.SmallShape).background(if (lifted) Tokens.Focused else Tokens.Cell)
                        .onGloballyPositioned { from = it.positionInRoot() }
                        .pointerInput(element, films) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { drag = Drag(element as Any, from + it, label) },
                                onDrag = { change, by -> change.consume(); drag = drag?.let { it.copy(at = it.at + by) } },
                                onDragEnd = { letGo() },
                                onDragCancel = { drag = null },
                            )
                        }
                        .clickable { pick(element) },
                ) { text() }
            } else {
                FocusSurface(
                    onClick = { pick(element) }, modifier = base.then(edge), onLongClick = { menu = element }, shape = Tokens.SmallShape,
                    container = if (lifted) Tokens.Focused else Tokens.Cell,
                ) { text() }
            }
        }

        /** One spot of the screen: its elements, or its name while it has none. */
        @OptIn(ExperimentalLayoutApi::class)
        @Composable
        fun Spot(spot: LayoutSpot, modifier: Modifier) {
            val here = bar.shown.filter { it.spot == spot }
            val over = drag?.let { places.spotAt(it.at) == spot } == true
            val side = when (if (spot.place.sided) spot.align else InfoBarAlign.MIDDLE) {
                InfoBarAlign.LEFT -> Alignment.Start
                InfoBarAlign.MIDDLE -> Alignment.CenterHorizontally
                InfoBarAlign.RIGHT -> Alignment.End
            }
            Box(
                modifier.heightIn(min = 30.dp).clip(Tokens.SmallShape).background(Color.White.copy(alpha = if (over) 0.18f else 0.05f))
                    .onGloballyPositioned { places.spots[spot] = it.boundsInRoot() }.padding(3.dp).testTag("spot_${spot.place.name}_${spot.align.name}"),
                contentAlignment = if (here.isEmpty()) Alignment.Center else Alignment.TopStart,
            ) {
                if (here.isEmpty()) {
                    Text(spotName(spot), style = TextStyle(color = Tokens.TextSecondary, fontSize = 10.sp, textAlign = TextAlign.Center), maxLines = 2)
                } else {
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp, side), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        // Above and below each other where the player stacks them.
                        here.forEach { androidx.compose.runtime.key(it.element) { if (spot.place.onScreen) Box(Modifier.fillMaxWidth(), contentAlignment = sideOf(spot.align)) { Chip(it) } else Chip(it) } }
                    }
                }
            }
        }

        @Composable
        fun Band(place: InfoBarPlace) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                place.aligns.forEach { Spot(LayoutSpot(place, it), Modifier.weight(1f).fillMaxHeight()) }
            }
        }

        Column(
            Modifier.fillMaxWidth().clip(Tokens.Shape).background(Color.Black).background(Tokens.Scrim).padding(8.dp).testTag("layout_canvas"),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Band(InfoBarPlace.SCREEN)
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Spot(LayoutSpot(InfoBarPlace.SIDES, InfoBarAlign.LEFT), Modifier.weight(1f))
                // The middle of the screen is the picture's.
                Box(Modifier.weight(1.4f))
                Spot(LayoutSpot(InfoBarPlace.SIDES, InfoBarAlign.RIGHT), Modifier.weight(1f))
            }
            Spot(LayoutSpot(InfoBarPlace.TOP), Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Spot(LayoutSpot(InfoBarPlace.LEFT_EDGE), Modifier.weight(0.6f))
                Column(Modifier.weight(3f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    InfoBarPlace.entries.filter { it.isLine }.take(lines).forEach { Band(it) }
                }
                Spot(LayoutSpot(InfoBarPlace.RIGHT_EDGE), Modifier.weight(0.6f))
            }
            Spot(LayoutSpot(InfoBarPlace.BOTTOM), Modifier.fillMaxWidth())
        }
        Text(t("Hidden"), style = TextStyle(color = Tokens.TextSecondary, fontSize = 12.sp))
        Spot(LayoutSpot(InfoBarPlace.OFF), Modifier.fillMaxWidth())
        Caption(
            if (touch) t("Touch and hold an item and drag it where you want it. Tap it for its size or to hide it.")
            else t("OK picks an item up, the arrows move it, OK puts it down, Back cancels. Hold OK for its size or to hide it."),
        )
        bar.shown.filter { it.place != InfoBarPlace.OFF }.mapNotNull { bar.caption(it.element) }.distinct().forEach { Caption(it) }
    }

    /** The menus of one element: over the whole screen, so outside what scrolls. */
    @Composable
    fun <E : LayoutElement> Menus(bar: Bar<E>) {
        @Suppress("UNCHECKED_CAST")
        fun <T> element(of: Any?) = bar.shown.firstOrNull { it.element == of }?.element as T?
        val lines = bar.shown.lineCount()

        element<E>(menu)?.let { chosen ->
            val item = bar.shown.item(chosen)
            fun done() { menu = null; focus(bar.tag(chosen)) }
            BackHandler { done() }
            val sizes = if (chosen == bar.progress) emptyList() else InfoBarSize.entries.map { size ->
                Choice(sizeName(size), size == item.size) { update { bar.sized(it, chosen, size) }; done() }
            }
            ChoiceDialog(
                title = bar.name(chosen),
                choices = sizes + Choice(t("Move to…"), false) { menu = null; asking = chosen } +
                    if (item.place == InfoBarPlace.OFF) Choice(t("Show"), false) { update { bar.put(it, chosen, bar.home(chosen), null) }; done() }
                    else Choice(t("Hide"), false) { update { bar.put(it, chosen, LayoutSpot(InfoBarPlace.OFF), null) }; done() },
                tag = "element_menu", onDismiss = { done() },
            )
        }

        element<E>(asking)?.let { chosen ->
            val item = bar.shown.item(chosen)
            fun done() { asking = null; focus(bar.tag(chosen)) }
            BackHandler { done() }
            val spots = bar.places(chosen).filter { !it.isLine || it.ordinal - InfoBarPlace.LINE1.ordinal < lines }
                .flatMap { place -> place.aligns.map { LayoutSpot(place, it) } }
            ChoiceDialog(
                title = bar.name(chosen),
                choices = spots.map { spot -> Choice(spotName(spot), spot == item.spot) { if (spot != item.spot) update { bar.put(it, chosen, spot, null) }; done() } },
                tag = "infobar_places", onDismiss = { done() },
            )
        }
    }

    Box(Modifier.fillMaxSize().onGloballyPositioned { places.origin = it.positionInRoot() }) {
        BoxWithConstraints(Modifier.fillMaxSize().pageBackground().testTag("infobar_layout")) {
            val side = if (maxWidth >= 700.dp) Tokens.SafeMargin else 16.dp
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = side, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(t("Player layout"), style = TextStyle(color = Tokens.Text, fontSize = Tokens.TitleSize, fontWeight = FontWeight.SemiBold))
                Buttons {
                    ActionButton(t("Live TV"), { films = false }, primary = !films, tag = "layout_live")
                    ActionButton(t("Films and series"), { films = true }, primary = films, tag = "layout_vod")
                    ActionButton(t("Ready layouts"), { presets = true }, Modifier.focusRequester(focusOf("layout_presets")), tag = "layout_presets")
                    ActionButton(if (films) t("Copy from live TV") else t("Copy from films and series"), {
                        update { if (films) it.copyLive() else it.copyFilms() }
                    }, tag = "layout_copy")
                    ActionButton(t("Reset"), {
                        update { it.copy(infoBar = if (films) it.infoBar.copy(vodItems = emptyList()) else it.infoBar.copy(items = emptyList()), showStreamBadges = true) }
                    }, tag = "layout_reset")
                }
                if (films) Editor(vodBar(settings)) else Editor(liveBar(settings))
            }
        }
        drag?.let { dragged ->
            val at = dragged.at - places.origin
            Box(
                Modifier.offset { IntOffset(at.x.roundToInt() - 40.dp.roundToPx(), at.y.roundToInt() - 40.dp.roundToPx()) }
                    .clip(Tokens.SmallShape).background(Tokens.Focused).border(Tokens.FocusBorder, Tokens.Cyan, Tokens.SmallShape),
            ) { Text(dragged.label, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = TextStyle(color = Tokens.Text, fontSize = 13.sp)) }
        }
        if (films) Menus(vodBar(settings)) else Menus(liveBar(settings))
        if (presets) {
            fun done() { presets = false; focus("layout_presets") }
            BackHandler { done() }
            val ready: List<Pair<String, (InfoBarPrefs) -> InfoBarPrefs>> = if (films) {
                listOf(
                    t("Default") to VodLayouts.DEFAULT, t("As before") to VodLayouts.CLASSIC, t("All at the bottom") to VodLayouts.ALL_BELOW,
                    t("With poster") to VodLayouts.POSTER, t("Simple") to VodLayouts.SIMPLE,
                ).map { (label, items) -> label to { bar: InfoBarPrefs -> bar.copy(vodItems = items) } }
            } else {
                listOf(t("Default") to InfoBarPrefs.DEFAULT, t("Two lines") to InfoBarPrefs.TWO_LINES, t("Three lines") to InfoBarPrefs.THREE_LINES)
                    .map { (label, items) -> label to { bar: InfoBarPrefs -> bar.copy(items = items) } }
            }
            ChoiceDialog(
                title = t("Ready layouts"),
                choices = ready.map { (label, apply) -> Choice(label, false) { update { it.copy(infoBar = apply(it.infoBar), showStreamBadges = true) }; done() } },
                tag = "layout_ready", onDismiss = { done() },
            )
        }
    }
}

private fun sideOf(align: InfoBarAlign) = when (align) {
    InfoBarAlign.LEFT -> Alignment.CenterStart
    InfoBarAlign.MIDDLE -> Alignment.Center
    InfoBarAlign.RIGHT -> Alignment.CenterEnd
}

private fun liveBar(settings: AppSettings) = Bar(
    shown = settings.places(), progress = InfoBarElement.PROGRESS, name = ::elementName, tag = ::rowTag, places = { it.places },
    caption = {
        when {
            it == InfoBarElement.NUMBER && !settings.showChannelNumbers -> t("Channel numbers are turned off in Settings.")
            it == InfoBarElement.SPEED && !settings.showNetworkSpeed -> t("Shows when the network speed is turned on in Settings.")
            else -> null
        }
    },
    put = { s, e, spot, before ->
        val next = s.placed(e, spot.place)
        next.copy(infoBar = next.infoBar.copy(items = next.infoBar.layout().put(e, spot, before)))
    },
    sized = { s, e, size -> s.copy(infoBar = s.infoBar.copy(items = s.infoBar.layout().sized(e, size))) },
    home = { InfoBarPrefs.DEFAULT.item(it).spot },
)

private fun vodBar(settings: AppSettings) = Bar(
    shown = settings.vodPlaces(), progress = VodElement.PROGRESS, name = ::vodName, tag = ::vodRowTag, places = { it.places },
    caption = {
        when {
            it == VodElement.CLOCK && settings.clockOnVod -> t("\"Also show the clock on movies and series\" is on: the clock is in its own corner.")
            it == VodElement.SPEED && !settings.showNetworkSpeed -> t("Shows when the network speed is turned on in Settings.")
            else -> null
        }
    },
    put = { s, e, spot, before ->
        val next = s.placed(e, spot.place)
        next.copy(infoBar = next.infoBar.copy(vodItems = next.infoBar.vodLayout().put(e, spot, before)))
    },
    sized = { s, e, size -> s.copy(infoBar = s.infoBar.copy(vodItems = s.infoBar.vodLayout().sized(e, size))) },
    // The poster is hidden in the default layout.
    home = { if (it == VodElement.POSTER) LayoutSpot(InfoBarPlace.LEFT_EDGE) else VodLayouts.DEFAULT.item(it).spot },
)

/** The film player laid out as the live bar looks now. */
private fun AppSettings.copyLive() = copy(infoBar = infoBar.copy(vodItems = infoBar.copy(items = places()).filmsAsLive().vodItems))

/** The live bar laid out as the film player looks now; playlist and group names it shows are turned on. */
private fun AppSettings.copyFilms(): AppSettings {
    val bar = infoBar.copy(items = places(), vodItems = vodPlaces()).liveAsFilms()
    val source = bar.items.any { it.element.isSource && it.place != InfoBarPlace.OFF }
    return copy(infoBar = infoBar.copy(items = bar.items, showSource = infoBar.showSource || source))
}

private fun rowTag(element: InfoBarElement) = "infobar_${element.name.lowercase()}"

private fun vodRowTag(element: VodElement) = "vodbar_${element.name.lowercase()}"

/** Turned off by a setting of its own, which the element's place here goes with. */
private fun AppSettings.isOff(element: InfoBarElement) = element.isDetail && !showStreamBadges || element.isSource && !infoBar.showSource

private fun AppSettings.isOff(element: VodElement) = element.isDetail && !showStreamBadges

/** Every element where it shows now, line by line and each line from left to right. */
private fun <E> List<InfoBarItem<E>>.listed(isOff: (E) -> Boolean) = map { if (isOff(it.element)) it.copy(place = InfoBarPlace.OFF) else it }
    .sortedWith(compareBy({ it.place.ordinal }, { if (it.place.sided) it.align.ordinal else 0 }))

private fun AppSettings.places() = infoBar.layout().listed { isOff(it) }

private fun AppSettings.vodPlaces() = infoBar.vodLayout().listed { isOff(it) }

/** Before video and sound details are turned on again: those in [bar] that are off with the setting stay off by place. */
private fun AppSettings.detailsOff(live: (InfoBarElement) -> Boolean, film: (VodElement) -> Boolean): AppSettings {
    var bar = infoBar
    InfoBarElement.entries.filter { it.isDetail && live(it) }.forEach { bar = bar.moved(it, InfoBarPlace.OFF) }
    VodElement.entries.filter { it.isDetail && film(it) }.forEach { bar = bar.copy(vodItems = bar.vodLayout().moved(it, InfoBarPlace.OFF)) }
    return copy(infoBar = bar, showStreamBadges = true)
}

/**
 * [element] in [place]. Putting one back that its setting had off turns that setting on, and leaves the others it covers
 * off, as they looked here.
 */
private fun AppSettings.placed(element: InfoBarElement, place: InfoBarPlace): AppSettings {
    var next = this
    if (place != InfoBarPlace.OFF && isOff(element)) {
        if (element.isDetail) {
            next = detailsOff(live = { it != element }, film = { true })
        } else {
            var bar = infoBar
            InfoBarElement.entries.filter { it != element && it.isSource }.forEach { bar = bar.moved(it, InfoBarPlace.OFF) }
            next = next.copy(infoBar = bar.copy(showSource = true))
        }
    }
    return next.copy(infoBar = next.infoBar.moved(element, place))
}

private fun AppSettings.placed(element: VodElement, place: InfoBarPlace): AppSettings {
    val next = if (place != InfoBarPlace.OFF && isOff(element)) detailsOff(live = { true }, film = { it != element }) else this
    return next.copy(infoBar = next.infoBar.copy(vodItems = next.infoBar.vodLayout().moved(element, place)))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Buttons(content: @Composable () -> Unit) {
    FlowRow(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

private fun elementName(element: InfoBarElement) = t(
    when (element) {
        InfoBarElement.LOGO -> "Logo"
        InfoBarElement.PLAYLIST -> "Playlist name"
        InfoBarElement.GROUP -> "Group name"
        InfoBarElement.NUMBER -> "Channel number"
        InfoBarElement.NAME -> "Channel name"
        InfoBarElement.LIVE -> "\"Live\" label"
        InfoBarElement.RESOLUTION -> "Resolution"
        InfoBarElement.FPS -> "Frame rate (fps)"
        InfoBarElement.VIDEO -> "Video codec"
        InfoBarElement.AUDIO -> "Audio codec"
        InfoBarElement.LANGUAGES -> "Audio and subtitle languages"
        InfoBarElement.SPEED -> "Network speed"
        InfoBarElement.NOW -> "Programme name"
        InfoBarElement.NEXT -> "Next programme"
        InfoBarElement.CLOCK -> "Clock"
        InfoBarElement.TIME_LEFT -> "Time left"
        InfoBarElement.PROGRESS -> "Progress bar"
    },
)

private fun vodName(element: VodElement) = t(
    when (element) {
        VodElement.POSTER -> "Poster"
        VodElement.PLAYLIST -> "Playlist name"
        VodElement.GROUP -> "Group name"
        VodElement.CLOCK -> "Clock"
        VodElement.TITLE -> "Film or series name"
        VodElement.EPISODE -> "Season and episode"
        VodElement.EPISODE_NAME -> "Episode name"
        VodElement.INFO -> "Year, genre and rating"
        VodElement.ENDS_AT -> "End time"
        VodElement.TIME_LEFT -> "Time left"
        VodElement.RESOLUTION -> "Resolution"
        VodElement.FPS -> "Frame rate (fps)"
        VodElement.VIDEO -> "Video codec"
        VodElement.AUDIO -> "Audio codec"
        VodElement.LANGUAGES -> "Audio and subtitle languages"
        VodElement.SPEED -> "Network speed"
        VodElement.NEXT_EPISODE -> "Next episode"
        VodElement.PROGRESS -> "Progress bar"
    },
)

private fun sizeName(size: InfoBarSize) = when (size) {
    InfoBarSize.SMALL -> t("Small")
    InfoBarSize.NORMAL -> t("Normal")
    InfoBarSize.LARGE -> t("Large")
}

private fun spotName(spot: LayoutSpot): String = when (spot.place) {
    InfoBarPlace.SCREEN -> when (spot.align) {
        InfoBarAlign.LEFT -> t("Top left")
        InfoBarAlign.MIDDLE -> t("Top centre")
        InfoBarAlign.RIGHT -> t("Top right")
    }
    InfoBarPlace.SIDES -> if (spot.align == InfoBarAlign.LEFT) t("Middle left") else t("Middle right")
    InfoBarPlace.TOP -> t("Progress bar above")
    InfoBarPlace.BOTTOM -> t("Progress bar below")
    InfoBarPlace.LEFT_EDGE -> t("Left edge")
    InfoBarPlace.RIGHT_EDGE -> t("Right edge")
    InfoBarPlace.OFF -> t("Off")
    else -> "${tf("Line %d", spot.place.ordinal - InfoBarPlace.LINE1.ordinal + 1)} · ${alignName(spot.align)}"
}

private fun alignName(align: InfoBarAlign) = when (align) {
    InfoBarAlign.LEFT -> t("Left")
    InfoBarAlign.MIDDLE -> t("Middle")
    InfoBarAlign.RIGHT -> t("Right")
}
