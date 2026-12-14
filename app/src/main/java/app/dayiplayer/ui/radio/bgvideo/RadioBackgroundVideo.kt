package app.dayiplayer.ui.radio.bgvideo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import java.util.Calendar

/**
 * Silent scenery video behind the radio screen, shown as it is (no dimming layer). The player is
 * created only while this is in the composition (the caller shows it while the radio plays, the screen is in front and the
 * app is in the foreground) and is released as soon as it leaves. It takes no audio focus and has volume 0.
 * A new video also starts when the station changes or [skipTick] changes.
 * A video that fails is replaced after a few seconds; after [BackgroundVideos.MAX_FAILURES] failures in a row it stops
 * trying and shows the plain background, and the radio plays on either way.
 */
@Composable
internal fun RadioBackgroundVideo(stationKey: String?, skipTick: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val picker = remember { BackgroundVideoPicker(BackgroundVideos.source(context).load(), { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }) }
    var current by remember { mutableStateOf(picker.next()) }
    var failures by remember { mutableIntStateOf(0) }
    // A new video starts by itself when the station changes (no key press needed) and when [skipTick] is bumped (Next video).
    var lastStation by remember { mutableStateOf(stationKey) }
    var lastSkip by remember { mutableIntStateOf(skipTick) }
    LaunchedEffect(stationKey, skipTick) {
        if (stationKey != lastStation || skipTick != lastSkip) {
            lastStation = stationKey; lastSkip = skipTick
            failures = 0
            current = picker.next()
        }
    }
    // A failed video is replaced after a pause; a finished one right away.
    var retryTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(retryTick) {
        if (retryTick == 0) return@LaunchedEffect
        if (failures in 1 until BackgroundVideos.MAX_FAILURES) { delay(BackgroundVideos.RETRY_DELAY_MS); current = picker.next() }
    }
    Box(modifier.fillMaxSize().background(Color.Black)) {
        val video = current
        if (video != null && failures < BackgroundVideos.MAX_FAILURES) {
            val player = remember(video.url) {
                ExoPlayer.Builder(context).setHandleAudioBecomingNoisy(false).build().apply {
                    volume = 0f // no sound, and (no audio attributes with handleAudioFocus) no audio focus taken from the radio
                    repeatMode = Player.REPEAT_MODE_OFF
                    setMediaItem(MediaItem.fromUri(video.url))
                    addListener(object : Player.Listener {
                        override fun onRenderedFirstFrame() { failures = 0 }
                        override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_ENDED) current = picker.next() }
                        override fun onPlayerError(error: PlaybackException) { failures++; retryTick++ }
                    })
                    playWhenReady = true
                    prepare()
                }
            }
            DisposableEffect(player) { onDispose { player.release() } }
            // The view is built once, so the player must be (re)bound in update: with only the factory the view kept the first,
            // already released player and froze on its last frame whenever the next video came (skip key, station change, end).
            AndroidView(
                factory = { c -> PlayerView(c).apply { useController = false; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM } },
                update = { view -> if (view.player !== player) view.player = player },
                onRelease = { view -> view.player = null },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
