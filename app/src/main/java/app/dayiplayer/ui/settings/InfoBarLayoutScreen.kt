package app.dayiplayer.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.DetailsPlace
import app.dayiplayer.data.InfoBarDetail
import app.dayiplayer.data.InfoBarLine
import app.dayiplayer.data.InfoBarPrefs
import app.dayiplayer.data.LivePlace
import app.dayiplayer.data.NowNext
import app.dayiplayer.data.NumberPlace
import app.dayiplayer.data.ProgressPlace
import app.dayiplayer.data.SidePlace
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.ProgrammeEntity
import app.dayiplayer.player.PlaybackState
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.theme.pageBackground
import app.dayiplayer.ui.components.rememberNow
import app.dayiplayer.ui.organise.ReorderList
import app.dayiplayer.ui.player.ChannelInfo
import app.dayiplayer.ui.player.LiveState
import app.dayiplayer.ui.player.ProgrammeLine
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.launch

/** From this width the two lists stand side by side. */
private const val SIDE_BY_SIDE_DP = 700

/**
 * Settings → Info bar and clock → "Info bar layout": the bar as it will look, the order of its rows (as the other order
 * screens) and where everything else goes.
 */
@Composable
fun InfoBarLayoutScreen() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val nav = LocalNavigator.current
    BackHandler { nav.back() }
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }
    fun place(transform: (InfoBarPrefs) -> InfoBarPrefs) = update { it.copy(infoBar = transform(it.infoBar)) }
    var generation by remember { mutableStateOf(0) }

    BoxWithConstraints(Modifier.fillMaxSize().pageBackground().testTag("infobar_layout")) {
        val wide = maxWidth >= SIDE_BY_SIDE_DP.dp
        Column(
            Modifier.fillMaxSize().then(if (wide) Modifier else Modifier.verticalScroll(rememberScrollState()))
                .padding(horizontal = if (wide) Tokens.SafeMargin else 16.dp, vertical = if (wide) 24.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val title: @Composable () -> Unit = { Text(t("Info bar layout"), style = TextStyle(color = Tokens.Text, fontSize = Tokens.TitleSize, fontWeight = FontWeight.SemiBold)) }
            val reset: @Composable () -> Unit = {
                ActionButton(t("Back to the default order"), {
                    scope.launch {
                        graph.settings.update { it.copy(infoBar = InfoBarPrefs(showSource = it.infoBar.showSource), showStreamBadges = true) }
                        generation++
                    }
                }, tag = "infobar_reset")
            }
            if (wide) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { title() }; reset() }
            else { title(); reset() }
            Preview(settings)
            val order: @Composable () -> Unit = {
                LineOrder(settings, generation) { new -> place { it.copy(order = new) } }
                if (settings.showStreamBadges) DetailOrder(settings.infoBar, generation) { new -> place { it.copy(detailOrder = new) } }
            }
            val places: @Composable () -> Unit = { Places(settings, ::update, ::place) }
            if (wide) {
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) { order() }
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { places() }
                }
            } else {
                order()
                places()
            }
        }
    }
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
    val source = if (layout.showSource) "${t("Playlist")}  ·  ${t("Group")}" else null
    val playback = PlaybackState(videoWidth = 1920, videoHeight = 1080, frameRate = 50f, audioLabel = "AAC 2.0", videoCodecLabel = "H.264")
    Column(
        Modifier.fillMaxWidth().clip(Tokens.SmallShape).background(Color.Black).background(Tokens.Scrim).padding(horizontal = 16.dp, vertical = 10.dp).testTag("infobar_preview"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (layout.progress == ProgressPlace.TOP) ProgrammeLine(start to stop)
        ChannelInfo(channel, info, playback, settings.showChannelNumbers, now, source = source, pixels = settings.showPixelResolution, state = LiveState(), layout = layout)
        if (layout.progress == ProgressPlace.BOTTOM) ProgrammeLine(start to stop)
    }
}

@Composable
private fun LineOrder(settings: AppSettings, generation: Int, onOrder: (List<InfoBarLine>) -> Unit) {
    val layout = settings.infoBar
    val labels = mapOf(
        InfoBarLine.SOURCE to if (layout.showSource) t("Playlist and group name") else "${t("Playlist and group name")} (${t("Off")})",
        InfoBarLine.NAME to t("Channel name"),
        InfoBarLine.DETAILS to t("Video and sound details"),
        InfoBarLine.NOW to t("Programme name"),
        InfoBarLine.NEXT to t("Next programme"),
    )
    // Beside the name, the details are no row of their own.
    val ownLine = layout.details == DetailsPlace.LINE && settings.showStreamBadges
    val list = remember { mutableStateListOf<Pair<String, String>>() }
    LaunchedEffect(generation, ownLine, layout.showSource) {
        list.clear()
        list.addAll(layout.lines().filter { it != InfoBarLine.DETAILS || ownLine }.map { it.name to labels.getValue(it) })
    }
    Heading(t("Order of the lines"))
    Caption(t("OK picks an item; Up/Down move it; Left/Right send it to the start or end; OK again puts it down."))
    Box(Modifier.heightIn(max = 320.dp)) {
        ReorderList(list, onDrop = { dropped ->
            val order = dropped.map { InfoBarLine.valueOf(it.first) }.toMutableList()
            if (InfoBarLine.DETAILS !in order) order.add(order.indexOf(InfoBarLine.NAME) + 1, InfoBarLine.DETAILS)
            onOrder(order)
        }, tag = "infobar_order")
    }
}

/** The order of the resolution, frame rate and codecs among themselves. */
@Composable
private fun DetailOrder(layout: InfoBarPrefs, generation: Int, onOrder: (List<InfoBarDetail>) -> Unit) {
    val labels = mapOf(
        InfoBarDetail.RESOLUTION to t("Resolution"),
        InfoBarDetail.FPS to t("Frame rate (fps)"),
        InfoBarDetail.VIDEO to t("Video codec"),
        InfoBarDetail.AUDIO to t("Audio codec"),
    )
    val list = remember { mutableStateListOf<Pair<String, String>>() }
    LaunchedEffect(generation) {
        list.clear()
        list.addAll(layout.details().map { it.name to labels.getValue(it) })
    }
    Heading(t("Order of the video and sound details"))
    Box(Modifier.heightIn(max = 260.dp)) {
        ReorderList(list, onDrop = { dropped -> onOrder(dropped.map { InfoBarDetail.valueOf(it.first) }) }, tag = "infobar_detail_order", takeFocus = false)
    }
}

/** Where everything that is not a row of its own goes: OK moves on to the next place. */
@Composable
private fun Places(settings: AppSettings, update: ((AppSettings) -> AppSettings) -> Unit, place: ((InfoBarPrefs) -> InfoBarPrefs) -> Unit) {
    val layout = settings.infoBar
    fun side(s: SidePlace) = when (s) { SidePlace.LEFT -> t("Left"); SidePlace.RIGHT -> t("Right"); SidePlace.OFF -> t("Off") }
    Heading(t("Places"))
    ValueRow(t("Logo"), side(layout.logo), "infobar_logo") { place { it.copy(logo = SidePlace.entries.after(it.logo)) } }
    ValueRow(t("Clock and time left"), side(layout.clock), "infobar_clock") {
        place { it.copy(clock = when (it.clock) { SidePlace.RIGHT -> SidePlace.LEFT; SidePlace.LEFT -> SidePlace.OFF; SidePlace.OFF -> SidePlace.RIGHT }) }
    }
    val number = when (layout.number) { NumberPlace.BEFORE -> t("Before the name"); NumberPlace.AFTER -> t("After the name"); NumberPlace.OFF -> t("Off") }
    ValueRow(t("Channel number"), if (settings.showChannelNumbers) number else t("Off"), "infobar_number") { place { it.copy(number = NumberPlace.entries.after(it.number)) } }
    val live = when (layout.live) { LivePlace.NAME -> t("Next to the name"); LivePlace.CLOCK -> t("Under the clock"); LivePlace.OFF -> t("Off") }
    ValueRow(t("\"Live\" label"), live, "infobar_live") { place { it.copy(live = LivePlace.entries.after(it.live)) } }
    val details = when {
        !settings.showStreamBadges -> t("Off")
        layout.details == DetailsPlace.NAME -> t("Next to the name")
        else -> t("Own line")
    }
    ValueRow(t("Video and sound details"), details, "infobar_details") {
        // Beside the name, its own line, off.
        update {
            when {
                !it.showStreamBadges -> it.copy(showStreamBadges = true, infoBar = it.infoBar.copy(details = DetailsPlace.NAME))
                it.infoBar.details == DetailsPlace.NAME -> it.copy(infoBar = it.infoBar.copy(details = DetailsPlace.LINE))
                else -> it.copy(showStreamBadges = false)
            }
        }
    }
    val progress = when (layout.progress) { ProgressPlace.BOTTOM -> t("Bottom"); ProgressPlace.TOP -> t("Top"); ProgressPlace.OFF -> t("Off") }
    ValueRow(t("Progress bar"), progress, "infobar_progress", caption = t("Off hides it while changing channels; the options menu keeps it for rewinding.")) {
        place { it.copy(progress = ProgressPlace.entries.after(it.progress)) }
    }
}
