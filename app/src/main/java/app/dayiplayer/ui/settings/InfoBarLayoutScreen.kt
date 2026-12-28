package app.dayiplayer.ui.settings

import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.FormFactor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.data.AppSettings
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import app.dayiplayer.ui.library.vodTopLine
import app.dayiplayer.ui.library.VodFacts
import app.dayiplayer.ui.library.VodBarModel
import app.dayiplayer.ui.library.VodBarGrid
import app.dayiplayer.data.shifted
import app.dayiplayer.data.moved
import app.dayiplayer.data.aligned
import app.dayiplayer.data.VodLayouts
import app.dayiplayer.data.VodElement
import app.dayiplayer.data.InfoBarItem
import app.dayiplayer.data.InfoBarAlign
import app.dayiplayer.data.InfoBarElement
import app.dayiplayer.data.InfoBarPlace
import app.dayiplayer.data.InfoBarPrefs
import app.dayiplayer.data.NowNext
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.ProgrammeEntity
import app.dayiplayer.player.PlaybackState
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.components.rememberNow
import app.dayiplayer.ui.player.Choice
import app.dayiplayer.ui.player.ChoiceDialog
import app.dayiplayer.ui.player.InfoBarGrid
import app.dayiplayer.ui.player.LiveState
import app.dayiplayer.ui.player.ProgrammeLine
import app.dayiplayer.ui.player.SourceNames
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import app.dayiplayer.ui.theme.pageBackground
import kotlinx.coroutines.launch

/** Lower than this, the preview scrolls away with the list instead of staying on top. */
private const val FIXED_PREVIEW_DP = 480

/**
 * Settings → Info bar and clock → "Player layout": live TV's info bar or the film player as it will look, a few ready
 * layouts, and every element with its place. OK on an element opens its line, its side and its order; all of it works with
 * the remote and by touch.
 */
@Composable
fun InfoBarLayoutScreen() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val nav = LocalNavigator.current
    BackHandler { nav.back() }
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }

    /** The film and series player's layout instead of live TV's. */
    var films by remember { mutableStateOf(false) }
    /** The element whose controls are open, the one being asked "Where", and the control to focus next. */
    var open by remember { mutableStateOf<Any?>(null) }
    var asking by remember { mutableStateOf<Any?>(null) }
    var refocus by remember { mutableStateOf<Pair<String, Int>?>(null) }
    val focuses = remember { mutableMapOf<String, FocusRequester>() }
    fun focusOf(tag: String) = focuses.getOrPut(tag) { FocusRequester() }
    fun focus(tag: String) { refocus = tag to ((refocus?.second ?: 0) + 1) }
    LaunchedEffect(Unit) { focus(liveBar(settings).let { it.tag(it.shown.first().element) }) }
    LaunchedEffect(refocus) { refocus?.let { focusSoon(focusOf(it.first)) } }
    /** The control that changed a place: its row may move down the list, so it is focused and scrolled to once it has. */
    var moving by remember { mutableStateOf<String?>(null) }
    val views = remember { mutableMapOf<String, BringIntoViewRequester>() }
    fun held(tag: String) = Modifier.focusRequester(focusOf(tag)).bringIntoViewRequester(views.getOrPut(tag) { BringIntoViewRequester() })
    val bar: Bar<*> = if (films) vodBar(settings) else liveBar(settings)
    LaunchedEffect(bar.shown) {
        val tag = moving ?: return@LaunchedEffect
        moving = null
        withFrameNanos {}
        focusSoon(focusOf(tag))
        views[tag]?.bringIntoView()
    }

    /** Every element where it is, under its place's heading; the open one with its controls. */
    @Composable
    fun <E : Any> Rows(bar: Bar<E>) {
        val shown = bar.shown
        // One flat list of keyed rows and headings: a row that moves to another line stays the same row.
        shown.forEachIndexed { at, item ->
            val element = item.element
            if (at == 0 || shown[at - 1].place != item.place) key(item.place) { Heading(placeName(item.place)) }
            key(element) {
                val sided = item.place.sided && element != bar.progress
                ValueRow(
                    bar.name(element), if (sided) "${placeName(item.place)} · ${alignName(item.align)}" else placeName(item.place), bar.tag(element),
                    modifier = held(bar.tag(element)),
                ) { open = element.takeIf { it != open } }
                if (open == element) {
                    Column(Modifier.padding(start = 32.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ValueRow(t("Where"), placeName(item.place), "infobar_where", modifier = held("infobar_where")) { asking = element }
                        bar.caption(element)?.let { Caption(it) }
                        if (sided) {
                            ValueRow(t("Side"), alignName(item.align), "infobar_side", modifier = held("infobar_side")) {
                                update { bar.aligned(it, element, InfoBarAlign.entries.after(item.align)) }
                                moving = "infobar_side"
                            }
                        }
                        val beside = shown.filter { it.place == item.place && (!item.place.sided || it.align == item.align) }
                        if (item.place != InfoBarPlace.OFF && beside.size > 1) {
                            Buttons {
                                listOf(-1 to "infobar_earlier", 1 to "infobar_later").forEach { (step, tag) ->
                                    ActionButton(if (step < 0) t("Move earlier") else t("Move later"), {
                                        update { bar.shifted(it, element, step) }
                                        moving = tag
                                    }, held(tag), tag = tag)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /** "Where": the places an element can go. */
    @Composable
    fun <E : Any> Where(bar: Bar<E>) {
        val item = bar.shown.firstOrNull { it.element == asking } ?: return
        fun done() { asking = null; focus("infobar_where") }
        BackHandler { done() }
        ChoiceDialog(
            title = bar.name(item.element),
            choices = bar.places(item.element).map { place ->
                Choice(placeName(place), place == item.place) {
                    if (place != item.place) moving = "infobar_where"
                    update { bar.placed(it, item.element, place) }
                    done()
                }
            },
            tag = "infobar_places", onDismiss = { done() },
        )
    }

    Box(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().pageBackground().testTag("infobar_layout")) {
            val fixed = maxHeight >= FIXED_PREVIEW_DP.dp
            val side = if (maxWidth >= 700.dp) Tokens.SafeMargin else 16.dp
            val scroll = Modifier.verticalScroll(rememberScrollState())
            Column(Modifier.fillMaxSize().then(if (fixed) Modifier else scroll).padding(horizontal = side, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t("Player layout"), style = TextStyle(color = Tokens.Text, fontSize = Tokens.TitleSize, fontWeight = FontWeight.SemiBold))
                Buttons {
                    ActionButton(t("Live TV"), { films = false; open = null }, primary = !films, tag = "layout_live")
                    ActionButton(t("Films and series"), { films = true; open = null }, primary = films, tag = "layout_vod")
                }
                if (films) VodPreview(settings) else Preview(settings)
                Column(Modifier.fillMaxWidth().then(if (fixed) Modifier.weight(1f).verticalScroll(rememberScrollState()) else Modifier).padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (films) VodLayoutButtons(::update) else Layouts(::update)
                    Caption(t("OK on an item sets its line, side and order, or turns it off."))
                    Rows(bar)
                }
            }
        }
        Where(bar)
    }
}

/** One player's layout, as the list edits it. */
private class Bar<E : Any>(
    /** Every element where it shows now. */
    val shown: List<InfoBarItem<E>>,
    val progress: E,
    val name: (E) -> String,
    val tag: (E) -> String,
    val places: (E) -> List<InfoBarPlace>,
    /** Why it may not show although placed. */
    val caption: (E) -> String?,
    val aligned: (AppSettings, E, InfoBarAlign) -> AppSettings,
    val shifted: (AppSettings, E, Int) -> AppSettings,
    val placed: (AppSettings, E, InfoBarPlace) -> AppSettings,
)

private fun liveBar(settings: AppSettings) = Bar(
    shown = settings.places(), progress = InfoBarElement.PROGRESS, name = ::elementName, tag = ::rowTag, places = { it.places },
    caption = {
        when {
            it == InfoBarElement.NUMBER && !settings.showChannelNumbers -> t("Channel numbers are turned off in Settings.")
            it == InfoBarElement.SPEED && !settings.showNetworkSpeed -> t("Shows when the network speed is turned on in Settings.")
            else -> null
        }
    },
    aligned = { s, e, align -> s.copy(infoBar = s.infoBar.aligned(e, align)) },
    shifted = { s, e, step -> s.copy(infoBar = s.infoBar.shifted(e, step)) },
    placed = { s, e, place -> s.placed(e, place) },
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
    aligned = { s, e, align -> s.copy(infoBar = s.infoBar.copy(vodItems = s.infoBar.vodLayout().aligned(e, align))) },
    shifted = { s, e, step -> s.copy(infoBar = s.infoBar.copy(vodItems = s.infoBar.vodLayout().shifted(e, step))) },
    placed = { s, e, place -> s.placed(e, place) },
)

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

/** Ready layouts to start from. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Layouts(update: ((AppSettings) -> AppSettings) -> Unit) {
    Buttons {
        ActionButton(t("Two lines"), { update { it.copy(infoBar = it.infoBar.copy(items = InfoBarPrefs.TWO_LINES)) } }, tag = "infobar_two_lines")
        ActionButton(t("Three lines"), { update { it.copy(infoBar = it.infoBar.copy(items = InfoBarPrefs.THREE_LINES)) } }, tag = "infobar_three_lines")
        ActionButton(t("Back to the default order"), {
            update { it.copy(infoBar = it.infoBar.copy(items = emptyList()), showStreamBadges = true) }
        }, tag = "infobar_reset")
    }
}

@Composable
private fun VodLayoutButtons(update: ((AppSettings) -> AppSettings) -> Unit) {
    Buttons {
        listOf(
            Triple(t("Default"), "vodbar_default", emptyList()),
            Triple(t("As before"), "vodbar_classic", VodLayouts.CLASSIC),
            Triple(t("All at the bottom"), "vodbar_below", VodLayouts.ALL_BELOW),
            Triple(t("With poster"), "vodbar_with_poster", VodLayouts.POSTER),
            Triple(t("Simple"), "vodbar_simple", VodLayouts.SIMPLE),
        ).forEach { (label, tag, items) ->
            ActionButton(label, { update { it.copy(infoBar = it.infoBar.copy(vodItems = items), showStreamBadges = true) } }, tag = tag)
        }
    }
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

private fun placeName(place: InfoBarPlace) = when (place) {
    InfoBarPlace.SCREEN -> t("Top of the screen")
    InfoBarPlace.TOP -> t("Top")
    InfoBarPlace.LEFT_EDGE -> t("Left edge")
    InfoBarPlace.RIGHT_EDGE -> t("Right edge")
    InfoBarPlace.BOTTOM -> t("Bottom")
    InfoBarPlace.OFF -> t("Off")
    else -> tf("Line %d", place.ordinal - InfoBarPlace.LINE1.ordinal + 1)
}

private fun alignName(align: InfoBarAlign) = when (align) {
    InfoBarAlign.LEFT -> t("Left")
    InfoBarAlign.MIDDLE -> t("Middle")
    InfoBarAlign.RIGHT -> t("Right")
}

/** The info bar as it is now, with made-up words. */
@Composable
private fun Preview(settings: AppSettings) {
    val now = rememberNow()
    val layout = settings.infoBar
    val name = t("Channel name")
    val programmeName = t("Programme name")
    val nextName = t("Next programme")
    val channel = remember(name) { ChannelEntity(0, 0, "preview", 1, name, null, null, "", null, null, null, null, null, null, null, 0, 0) }
    fun programme(title: String, from: Long, to: Long) = ProgrammeEntity(sourceId = 0, epgRef = "preview", startMs = from, stopMs = to, title = title, generation = 0)
    val start = now - 30 * 60_000L
    val stop = now + 30 * 60_000L
    val info = NowNext(programme(programmeName, start, stop), programme(nextName, stop, stop + 60 * 60_000L))
    val source = if (layout.showSource) SourceNames(t("Playlist"), t("Group")) else null
    val playback = PlaybackState(videoWidth = 1920, videoHeight = 1080, frameRate = 50f, audioLabel = "AAC 2.0", videoCodecLabel = "H.264", audioLanguages = listOf("en", "de"))
    val speed = "12 Mbit/s".takeIf { settings.showNetworkSpeed }
    Column(
        Modifier.fillMaxWidth().clip(Tokens.SmallShape).background(Color.Black).background(Tokens.Scrim).padding(horizontal = 16.dp, vertical = 8.dp).testTag("infobar_preview"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val progress = layout.item(InfoBarElement.PROGRESS).place
        val line: @Composable () -> Unit = { ProgrammeLine(start to stop) }
        if (progress == InfoBarPlace.TOP) line()
        InfoBarGrid(channel, info, playback, settings.showChannelNumbers, now, source, null, null, settings.showPixelResolution, speed, LiveState(), layout, compact = LocalFormFactor.current != FormFactor.TV, progress = line.takeIf { progress.isLine })
        if (progress == InfoBarPlace.BOTTOM) line()
    }
}

/** The film player as it is now, with made-up words. */
@Composable
private fun VodPreview(settings: AppSettings) {
    val now = rememberNow()
    val episodeName = t("Episode name")
    val facts = VodFacts(
        title = t("Film or series name"), episode = "${tf("Season %d", 2)} · ${tf("Episode %d", 5)}", episodeName = episodeName,
        playlist = t("Playlist"), group = t("Group"), info = "2024 · ★ 7.8", nextEpisode = "${tf("Episode %d", 6)} · $episodeName",
    )
    val playback = PlaybackState(videoWidth = 1920, videoHeight = 1080, frameRate = 24f, audioLabel = "AAC 2.0", videoCodecLabel = "H.264", audioLanguages = listOf("en", "de"))
    val model = VodBarModel(
        facts, playback, settings, "12 Mbit/s".takeIf { settings.showNetworkSpeed },
        now + 45 * 60_000L, 45, compact = LocalFormFactor.current != FormFactor.TV,
    )
    Column(
        Modifier.fillMaxWidth().clip(Tokens.SmallShape).background(Color.Black).background(Tokens.Scrim).padding(horizontal = 16.dp, vertical = 8.dp).testTag("vodbar_preview"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        vodTopLine(model)?.let {
            it()
            // The picture is between the top of the screen and the bar.
            Spacer(Modifier.height(12.dp))
        }
        VodBarGrid(model) { ProgrammeLine(now - 45 * 60_000L to now + 45 * 60_000L) }
    }
}
