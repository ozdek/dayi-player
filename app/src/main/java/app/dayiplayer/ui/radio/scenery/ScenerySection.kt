package app.dayiplayer.ui.radio.scenery

import androidx.compose.ui.focus.focusRequester
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.radio.calm.CalmPalette
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay

/**
 * The radio's calm scenery: pictures (and short muted video loops) of fires and landscapes that dissolve into each other
 * slowly. Photosensitive-safe by construction: scenes only ever change through a [Scenery.FADE_MS] crossfade, no more often
 * than every [Scenery.MIN_CHANGE_MS], and the only other motion is a zoom of a few percent over the whole hold time.
 * A picture or video that fails to load is skipped and the bundled pictures take over, so it also works offline.
 */
@Composable
fun SceneryVisualizer(userUrls: List<String>, pixabayKey: String?, pexelsKey: String?, keywords: List<String>, media: String, modifier: Modifier = Modifier, controls: Boolean = true,
    onFullScreen: (() -> Unit)? = null, fullScreenFocus: androidx.compose.ui.focus.FocusRequester? = null, steps: kotlinx.coroutines.flow.Flow<Boolean>? = null) {
    val context = LocalContext.current
    val graph = app.dayiplayer.ui.LocalGraph.current
    // With the viewer's own Pixabay and/or Pexels key: fireplace and nature scenes from there, mixed; without a key, or when a
    // search fails, nothing is added and the bundled pictures stay.
    var pexels by remember(pixabayKey, pexelsKey, keywords, media) { mutableStateOf<List<SceneryItem>>(emptyList()) }
    val uiLang = app.dayiplayer.ui.I18n.current
    LaunchedEffect(pixabayKey, pexelsKey, keywords, media, uiLang) {
        val dir = java.io.File(context.cacheDir, "scenery")
        val translator = app.dayiplayer.data.radio.Translator(graph.http, dir)
        val lists = kotlinx.coroutines.coroutineScope {
            listOf(
                pixabayKey?.trim().orEmpty().takeIf { it.isNotEmpty() }?.let { k -> async { app.dayiplayer.data.radio.PixabayClient(graph.http, dir, translator).scenes(k, keywords, media, uiLang) } },
                pexelsKey?.trim().orEmpty().takeIf { it.isNotEmpty() }?.let { k -> async { app.dayiplayer.data.radio.PexelsClient(graph.http, dir, translator).scenes(k, keywords, media) } },
            ).filterNotNull().awaitAll()
        }
        pexels = app.dayiplayer.data.radio.interleave(lists)
    }
    val playlist = remember(userUrls, pexels, media) { SceneryPlaylist(userUrls.filter { media == "both" || (media == "videos") == Scenery.isVideo(it) }, (Scenery.online + pexels).filter { media == "both" || (media == "videos") == it.isVideo }) }
    var scene by remember(playlist) { mutableStateOf(playlist.next()) }
    // The pinned scene stays on screen for good (a video keeps looping); null = the normal cycle. It lives outside the playlist,
    // so it survives the online scenes arriving late and rebuilding the playlist.
    var pinned by remember { mutableStateOf<SceneryItem?>(null) }
    // Bumped when the scene on screen failed, so the next one comes without waiting out the hold time.
    var failures by remember(playlist) { androidx.compose.runtime.mutableIntStateOf(0) }
    var manual by remember(playlist) { androidx.compose.runtime.mutableIntStateOf(0) }
    LaunchedEffect(playlist, failures, manual, pinned) {
        if (pinned != null) return@LaunchedEffect
        delay(if (failures > 0 && playlist.lastFailed) Scenery.MIN_CHANGE_MS else Scenery.HOLD_MS)
        scene = playlist.next()
    }
    // A pinned scene that cannot load is unpinned, so the cycle carries on instead of leaving a black screen.
    val onFail: (String) -> Unit = { url -> if (pinned?.url == url) pinned = null; playlist.markFailed(url); failures++ }
    // Manual previous/next: still goes through the slow crossfade, is ignored when pressed again within MIN_MANUAL_MS, and
    // restarts the hold timer (the auto-advance effect above is keyed on [manual]). While pinned they move the pin to the new scene.
    var lastManual by remember(playlist) { androidx.compose.runtime.mutableLongStateOf(0L) }
    val step: (Boolean) -> Unit = { forward ->
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastManual >= Scenery.MIN_MANUAL_MS) {
            lastManual = now
            val to = if (forward) playlist.next() else playlist.previous()
            scene = to
            if (pinned != null) pinned = to
            manual++
        }
    }
    // Remote steps (the full screen's up/down keys), same path as the Previous/Next buttons.
    val stepNow by androidx.compose.runtime.rememberUpdatedState(step)
    if (steps != null) LaunchedEffect(steps) { steps.collect { stepNow(it) } }
    val shown = pinned ?: scene
    Box(modifier.background(CalmPalette.Background).clipToBounds()) {
        Crossfade(shown, Modifier.fillMaxSize(), animationSpec = tween(Scenery.FADE_MS, easing = LinearEasing), label = "scenery") { item ->
            Box(Modifier.fillMaxSize()) {
                if (item.isVideo) VideoLoop(item.url, onFail) else Picture(item.url, onFail)
                item.credit?.let { Text(it, color = CalmPalette.Label, fontSize = 11.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)) }
            }
        }
        if (controls) Row(Modifier.align(Alignment.BottomStart).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FocusSurface(onClick = { step(false) }) {
                Text("‹  " + t("Previous"), color = Tokens.Text, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
            }
            FocusSurface(onClick = { step(true) }) {
                Text(t("Next") + "  ›", color = Tokens.Text, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
            }
            // A toggle: highlighted and "Pinned" while on, "Pin" while off. Unpinning keeps the picture and restarts the cycle from it.
            FocusSurface(
                onClick = { if (pinned != null) { scene = pinned!!; pinned = null } else pinned = scene },
                container = if (pinned != null) Tokens.Selected else Tokens.Cell,
            ) {
                Text((if (pinned != null) "● " else "○ ") + t(if (pinned != null) "Pinned" else "Pin"), color = Tokens.Text, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
            }
            if (onFullScreen != null) FocusSurface(onClick = onFullScreen, modifier = if (fullScreenFocus != null) Modifier.focusRequester(fullScreenFocus) else Modifier) {
                Text("⛶  " + t("Full screen"), color = Tokens.Text, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }
    }
}

@Composable
private fun Picture(url: String, onFail: (String) -> Unit) {
    val context = LocalContext.current
    // A slow zoom of 6 % over the hold time keeps a still picture alive without any change of brightness.
    val zoom by androidx.compose.animation.core.rememberInfiniteTransition(label = "zoom")
        .animateFloat(1f, 1.06f, androidx.compose.animation.core.infiniteRepeatable(tween(Scenery.HOLD_MS.toInt() + Scenery.FADE_MS, easing = LinearEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "z")
    AsyncImage(
        model = ImageRequest.Builder(context).data(url).build(),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        onError = { onFail(url) },
        modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom },
    )
}

/** A muted, looping video. It takes no audio focus, so the radio keeps playing undisturbed. */
@Composable
private fun VideoLoop(url: String, onFail: (String) -> Unit) {
    val context = LocalContext.current
    val player = remember(url) {
        ExoPlayer.Builder(context).setHandleAudioBecomingNoisy(false).build().apply {
            volume = 0f
            repeatMode = Player.REPEAT_MODE_ALL
            setMediaItem(MediaItem.fromUri(url))
            addListener(object : Player.Listener { override fun onPlayerError(error: PlaybackException) { onFail(url) } })
            playWhenReady = true
            prepare()
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    AndroidView(
        factory = { c -> PlayerView(c).apply { useController = false; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM; this.player = player } },
        modifier = Modifier.fillMaxSize(),
    )
}
