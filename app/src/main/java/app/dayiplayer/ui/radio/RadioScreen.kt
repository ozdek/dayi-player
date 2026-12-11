package app.dayiplayer.ui.radio

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.dayiplayer.core.radio.RadioBrowser
import app.dayiplayer.core.radio.RadioDetector
import app.dayiplayer.core.radio.RadioStation
import app.dayiplayer.data.radio.RadioBrowserClient
import androidx.compose.ui.text.input.KeyboardType
import app.dayiplayer.ui.components.TvTextField
import app.dayiplayer.data.Category
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.player.AudioLevels
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.components.ChannelLogo
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The radio stations of the playlists (found by name, group and link) and a rhythm-driven visualiser while one plays. */
@Composable
fun RadioScreen() {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    BackHandler { nav.back() }
    var stations by remember { mutableStateOf<List<ChannelEntity>?>(null) }
    val current by graph.player.current.collectAsStateWithLifecycle()
    var effect by remember { mutableIntStateOf(0) }
    // Second tab: the radio-browser.info directory (country, search words, page by page).
    var tab by remember { mutableIntStateOf(0) }
    var country by remember { mutableStateOf("TR") }
    var query by remember { mutableStateOf("") }
    var browser by remember { mutableStateOf<List<RadioStation>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    val client = remember { RadioBrowserClient(graph.http) }
    suspend fun load(reset: Boolean) {
        loading = true; failed = false
        val offset = if (reset) 0 else browser.size
        client.search(country, query, "", offset)
            .onSuccess { page -> browser = if (reset) page else browser + page.filter { n -> browser.none { it.uuid == n.uuid } }; more = page.size >= RadioBrowser.PAGE }
            .onFailure { failed = true; if (reset) browser = emptyList(); more = false }
        loading = false
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(tab, country) {
        if (tab == 1) { kotlinx.coroutines.delay(100); load(true) }
    }

    LaunchedEffect(Unit) {
        val pid = graph.settings.settings.first().activePlaylistId
        val all = if (pid == null) emptyList() else graph.channels.list(pid, Category.All)
        stations = all.filter { RadioDetector.isRadio(it.name, it.groupName, it.streamUrl) }
    }

    Row(Modifier.fillMaxSize().background(Tokens.Background).padding(32.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        Column(Modifier.width(380.dp).fillMaxHeight()) {
            Text(t("Radio"), color = Tokens.Text, fontSize = 28.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                listOf(t("My playlist"), "Radio Browser").forEachIndexed { i, n ->
                    FocusSurface(onClick = { tab = i }, container = if (i == tab) Tokens.Selected else Tokens.Surface) {
                        Text(n, color = Tokens.Text, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                    }
                }
            }
            if (tab == 0) {
                Text(
                    stations?.let { "${it.size} " + t("stations") } ?: t("Looking for radio stations…"),
                    color = Tokens.TextSecondary, fontSize = 14.sp, modifier = Modifier.padding(bottom = 12.dp),
                )
                val list = stations.orEmpty()
                if (stations != null && list.isEmpty()) {
                    Text(t("No radio stations found in this playlist."), color = Tokens.TextSecondary, fontSize = 16.sp)
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(list, key = { it.id }) { c -> StationRow(c, c.stableKey == current?.stableKey && c.playlistId == current?.playlistId) { graph.player.tune(c, null) } }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                    listOf("TR", "DE", "US", "GB", "FR", "").forEach { cc ->
                        FocusSurface(onClick = { country = cc }, container = if (cc == country) Tokens.Selected else Tokens.Surface) {
                            Text(cc.ifEmpty { t("All") }, color = Tokens.Text, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
                        }
                    }
                }
                TvTextField(
                    t("Search stations"), query, { query = it }, Modifier.fillMaxWidth(), tag = "radio_search",
                    keyboardType = KeyboardType.Text, imeAction = androidx.compose.ui.text.input.ImeAction.Search,
                    onSearch = { scope.launch { load(true) } }, clearable = true,
                )
                Text(
                    when { loading && browser.isEmpty() -> t("Loading…"); failed -> t("Couldn't reach radio-browser.info"); else -> "${browser.size} " + t("stations") },
                    color = Tokens.TextSecondary, fontSize = 14.sp, modifier = Modifier.padding(vertical = 8.dp),
                )
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(browser, key = { it.uuid }) { st ->
                        val c = remember(st.uuid) { RadioBrowserClient.asChannel(st) }
                        StationRow(c, c.stableKey == current?.stableKey) { graph.player.tune(c, null) }
                    }
                    if (more) item(key = "more") {
                        FocusSurface(onClick = { if (!loading) scope.launch { load(false) } }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (loading) t("Loading…") else t("Load more"), color = Tokens.Text, fontSize = 15.sp, modifier = Modifier.padding(12.dp))
                        }
                    }
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(current?.takeIf { RadioDetector.isRadio(it.name, it.groupName, it.streamUrl) || it.playlistId == -1L }?.name ?: t("Pick a station"), color = Tokens.Text, fontSize = 22.sp)
            Box(Modifier.weight(1f).fillMaxWidth()) { RadioVisualizer(effect, Modifier.fillMaxSize()) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                EFFECT_NAMES.forEachIndexed { i, n ->
                    FocusSurface(onClick = { effect = i }, container = if (i == effect) Tokens.Selected else Tokens.Surface) {
                        Text(t(n), color = Tokens.Text, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                    }
                }
            }
        }
    }
}




@Composable
private fun StationRow(c: ChannelEntity, playing: Boolean, onPlay: () -> Unit) {
    FocusSurface(onClick = { if (!playing) onPlay() }, modifier = Modifier.fillMaxWidth(), container = if (playing) Tokens.Selected else Tokens.Surface) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ChannelLogo(c, 44.dp)
            Text(c.name, color = Tokens.Text, fontSize = 16.sp, maxLines = 1)
        }
    }
}

private val EFFECT_NAMES = listOf("Bars", "Pulse", "Wave", "Particles", "Aurora")

/** One of five effects, driven by the band levels and beat of the sound being played (a gentle idle animation when none arrives). */
@Composable
fun RadioVisualizer(effect: Int, modifier: Modifier = Modifier) {
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (isActive) androidx.compose.runtime.withFrameMillis { frame = it }
    }
    val accent = Tokens.Cyan
    Canvas(modifier) {
        val ms = frame
        val live = AudioLevels.fresh()
        val bands = if (live) AudioLevels.bands else FloatArray(AudioLevels.BANDS) { i ->
            (0.35f + 0.3f * sin(ms / 420.0 + i * 0.5).toFloat() + 0.15f * sin(ms / 170.0 + i).toFloat()).coerceIn(0f, 1f)
        }
        val beat = if (live) AudioLevels.beat else (if ((ms / 520) % 2L == 0L) 0.4f else 0f)
        when (effect) {
            0 -> bars(bands, accent)
            1 -> pulse(bands, beat, accent, ms)
            2 -> wave(bands, accent, ms)
            3 -> particles(bands, beat, accent, ms)
            else -> aurora(bands, accent, ms)
        }
    }
}

private fun DrawScope.bars(b: FloatArray, accent: Color) {
    val n = b.size
    val gap = size.width / n * 0.25f
    val w = size.width / n - gap
    for (i in 0 until n) {
        val h = (b[i] * size.height * 0.95f).coerceAtLeast(6f)
        val x = i * (w + gap)
        drawRect(
            Brush.verticalGradient(listOf(Color.hsv(i * 360f / n, 0.7f, 1f), accent.copy(alpha = 0.5f)), startY = size.height - h, endY = size.height),
            topLeft = Offset(x, size.height - h), size = Size(w, h),
        )
    }
}

private fun DrawScope.pulse(b: FloatArray, beat: Float, accent: Color, ms: Long) {
    val c = center
    val r0 = size.minDimension * 0.18f
    val bass = (b.take(4).average().toFloat())
    for (k in 0 until 5) {
        val r = r0 + (k * 0.12f + bass * 0.25f + beat * 0.08f) * size.minDimension * 0.6f
        drawCircle(Color.hsv((ms / 30f + k * 40f) % 360f, 0.65f, 1f).copy(alpha = 0.55f - k * 0.09f), radius = r, center = c, style = Stroke(width = 4f + beat * 10f))
    }
    drawCircle(accent.copy(alpha = 0.3f + beat * 0.5f), radius = r0 * (0.7f + bass * 0.6f), center = c)
}

private fun DrawScope.wave(b: FloatArray, accent: Color, ms: Long) {
    for (layer in 0 until 3) {
        val p = Path()
        val steps = 96
        for (s in 0..steps) {
            val t = s / steps.toFloat()
            val band = b[(t * (b.size - 1)).toInt().coerceIn(0, b.size - 1)]
            val y = size.height / 2 + sin(t * 8f * PI + ms / 300.0 * (layer + 1)).toFloat() * band * size.height * (0.32f - layer * 0.07f)
            if (s == 0) p.moveTo(0f, y) else p.lineTo(t * size.width, y)
        }
        drawPath(p, Color.hsv((layer * 90f + ms / 40f) % 360f, 0.6f, 1f).copy(alpha = 0.85f - layer * 0.2f), style = Stroke(width = 5f))
    }
}

private fun DrawScope.particles(b: FloatArray, beat: Float, accent: Color, ms: Long) {
    val n = 90
    for (i in 0 until n) {
        val ang = i * 2 * PI / n + ms / 4000.0
        val band = b[i % b.size]
        val dist = size.minDimension * (0.12f + 0.38f * ((i * 37 % 100) / 100f)) * (0.8f + band * 0.7f + beat * 0.15f)
        val x = center.x + cos(ang).toFloat() * dist
        val y = center.y + sin(ang).toFloat() * dist
        drawCircle(Color.hsv((i * 4f + ms / 25f) % 360f, 0.6f, 1f).copy(alpha = 0.4f + band * 0.6f), radius = 3f + band * 14f + beat * 5f, center = Offset(x, y))
    }
}

private fun DrawScope.aurora(b: FloatArray, accent: Color, ms: Long) {
    val n = b.size
    for (i in 0 until n) {
        val x = size.width * (i + 0.5f) / n
        val h = size.height * (0.25f + b[i] * 0.7f)
        val sway = sin(ms / 900.0 + i * 0.6).toFloat() * size.width * 0.02f
        drawRect(
            Brush.verticalGradient(
                listOf(Color.Transparent, Color.hsv((i * 360f / n + ms / 50f) % 360f, 0.6f, 1f).copy(alpha = 0.25f + b[i] * 0.4f), Color.Transparent),
                startY = size.height / 2 - h / 2, endY = size.height / 2 + h / 2,
            ),
            topLeft = Offset(x - size.width / n * 0.9f + sway, size.height / 2 - h / 2), size = Size(size.width / n * 1.8f, h),
        )
    }
}
