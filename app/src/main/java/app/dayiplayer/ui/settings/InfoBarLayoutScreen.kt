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
 * Settings → Info bar and clock → "Info bar layout": the bar as it will look, a few ready layouts, and every element with
 * its place. OK on an element opens its line, its side and its order; all of it works with the remote and by touch.
 */
@Composable
fun InfoBarLayoutScreen() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val nav = LocalNavigator.current
    BackHandler { nav.back() }
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }

    /** The element whose controls are open, the one being asked "Where", and the control to focus next. */
    var open by remember { mutableStateOf<InfoBarElement?>(null) }
    var asking by remember { mutableStateOf<InfoBarElement?>(null) }
    var refocus by remember { mutableStateOf<Pair<String, Int>?>(null) }
    val focuses = remember { mutableMapOf<String, FocusRequester>() }
    fun focusOf(tag: String) = focuses.getOrPut(tag) { FocusRequester() }
    fun focus(tag: String) { refocus = tag to ((refocus?.second ?: 0) + 1) }
    LaunchedEffect(Unit) { focus(rowTag(settings.places().first().element)) }
    LaunchedEffect(refocus) { refocus?.let { focusSoon(focusOf(it.first)) } }
    /** The control that changed a place: its row may move down the list, so it is focused and scrolled to once it has. */
    var moving by remember { mutableStateOf<String?>(null) }
    val views = remember { mutableMapOf<String, BringIntoViewRequester>() }
    fun held(tag: String) = Modifier.focusRequester(focusOf(tag)).bringIntoViewRequester(views.getOrPut(tag) { BringIntoViewRequester() })
    LaunchedEffect(settings.places()) {
        val tag = moving ?: return@LaunchedEffect
        moving = null
        withFrameNanos {}
        focusSoon(focusOf(tag))
        views[tag]?.bringIntoView()
    }

    Box(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().pageBackground().testTag("infobar_layout")) {
            val fixed = maxHeight >= FIXED_PREVIEW_DP.dp
            val side = if (maxWidth >= 700.dp) Tokens.SafeMargin else 16.dp
            val scroll = Modifier.verticalScroll(rememberScrollState())
            Column(Modifier.fillMaxSize().then(if (fixed) Modifier else scroll).padding(horizontal = side, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t("Info bar layout"), style = TextStyle(color = Tokens.Text, fontSize = Tokens.TitleSize, fontWeight = FontWeight.SemiBold))
                Preview(settings)
                Column(Modifier.fillMaxWidth().then(if (fixed) Modifier.weight(1f).verticalScroll(rememberScrollState()) else Modifier).padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Layouts(::update)
                    Caption(t("OK on an item sets its line, side and order, or turns it off."))
                    val shown = settings.places()
                    // One flat list of keyed rows and headings: a row that moves to another line stays the same row.
                    shown.forEachIndexed { at, item ->
                        val element = item.element
                        if (at == 0 || shown[at - 1].place != item.place) key(item.place) { Heading(placeName(item.place)) }
                        key(element) {
                                val sided = item.place.isLine && element != InfoBarElement.PROGRESS
                                ValueRow(
                                    elementName(element), if (sided) "${placeName(item.place)} · ${alignName(item.align)}" else placeName(item.place), rowTag(element),
                                    modifier = held(rowTag(element)),
                                ) { open = element.takeIf { it != open } }
                                if (open == element) {
                                    Column(Modifier.padding(start = 32.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        ValueRow(t("Where"), placeName(item.place), "infobar_where", modifier = held("infobar_where")) { asking = element }
                                        if (element == InfoBarElement.NUMBER && !settings.showChannelNumbers) Caption(t("Channel numbers are turned off in Settings."))
                                        if (element == InfoBarElement.SPEED && !settings.showNetworkSpeed) Caption(t("Shows when the network speed is turned on in Settings."))
                                        if (sided) {
                                            ValueRow(t("Side"), alignName(item.align), "infobar_side", modifier = held("infobar_side")) {
                                                update { s -> s.copy(infoBar = s.infoBar.aligned(element, InfoBarAlign.entries.after(item.align))) }
                                                moving = "infobar_side"
                                            }
                                        }
                                        val beside = shown.filter { it.place == item.place && (!item.place.isLine || it.align == item.align) }
                                        if (item.place != InfoBarPlace.OFF && beside.size > 1) {
                                            Buttons {
                                                listOf(-1 to "infobar_earlier", 1 to "infobar_later").forEach { (step, tag) ->
                                                    ActionButton(if (step < 0) t("Move earlier") else t("Move later"), {
                                                        update { s -> s.copy(infoBar = s.infoBar.shifted(element, step)) }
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
            }
        }
        asking?.let { element ->
            fun done() { asking = null; focus("infobar_where") }
            BackHandler { done() }
            val at = settings.places().first { it.element == element }.place
            ChoiceDialog(
                title = elementName(element),
                choices = element.places.map { place ->
                    Choice(placeName(place), place == at) {
                        if (place != at) moving = "infobar_where"
                        update { it.placed(element, place) }
                        done()
                    }
                },
                tag = "infobar_places", onDismiss = { done() },
            )
        }
    }
}

private fun rowTag(element: InfoBarElement) = "infobar_${element.name.lowercase()}"

/** Turned off by a setting of its own, which the element's place here goes with. */
private fun AppSettings.isOff(element: InfoBarElement) = element.isDetail && !showStreamBadges || element.isSource && !infoBar.showSource

/** Every element where it shows now, line by line and each line from left to right. */
private fun AppSettings.places() = infoBar.layout()
    .map { if (isOff(it.element)) it.copy(place = InfoBarPlace.OFF) else it }
    .sortedWith(compareBy({ it.place.ordinal }, { if (it.place.isLine) it.align.ordinal else 0 }))

/**
 * [element] in [place]. Putting one back that its setting had off turns that setting on, and leaves the others it covers
 * off, as they looked here.
 */
private fun AppSettings.placed(element: InfoBarElement, place: InfoBarPlace): AppSettings {
    var bar = infoBar
    var next = this
    if (place != InfoBarPlace.OFF && isOff(element)) {
        InfoBarElement.entries.filter { it != element && it.isDetail == element.isDetail && it.isSource == element.isSource }.forEach { bar = bar.moved(it, InfoBarPlace.OFF) }
        if (element.isDetail) next = next.copy(showStreamBadges = true) else bar = bar.copy(showSource = true)
    }
    return next.copy(infoBar = bar.moved(element, place))
}

/** Ready layouts to start from. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Layouts(update: ((AppSettings) -> AppSettings) -> Unit) {
    Buttons {
        ActionButton(t("Two lines"), { update { it.copy(infoBar = it.infoBar.copy(items = InfoBarPrefs.TWO_LINES)) } }, tag = "infobar_two_lines")
        ActionButton(t("Three lines"), { update { it.copy(infoBar = it.infoBar.copy(items = InfoBarPrefs.THREE_LINES)) } }, tag = "infobar_three_lines")
        ActionButton(t("Back to the default order"), {
            update { it.copy(infoBar = InfoBarPrefs(showSource = it.infoBar.showSource), showStreamBadges = true) }
        }, tag = "infobar_reset")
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

private fun placeName(place: InfoBarPlace) = when (place) {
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
