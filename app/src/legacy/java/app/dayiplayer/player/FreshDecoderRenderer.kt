package app.dayiplayer.player

import android.content.Context
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.video.VideoRendererEventListener

/** Fire OS 5 keeps Media3's own picture renderer: the failures behind the one in src/modern were on an Android 14 box. */
@OptIn(UnstableApi::class)
@Suppress("UNUSED_PARAMETER")
internal fun freshDecoderRenderer(
    context: Context, codecs: MediaCodecAdapter.Factory, selector: MediaCodecSelector, decoderFallback: Boolean,
    handler: Handler, listener: VideoRendererEventListener, joiningTimeMs: Long, stuck: () -> Boolean = { false },
    newDecoder: () -> Boolean = { false }, refreshNs: () -> Long = { 0L },
): Renderer? = null
