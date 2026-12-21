package app.dayiplayer.player

import android.content.Context
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.video.VideoRendererEventListener

/**
 * Opens a new decoder for every channel on Amlogic boxes, instead of handing the running one the next channel. On the onn
 * 4K Pro every "decoding failed" (reports #48, #50, #53, #54, #59) came on a change from a 1080p to a 720p channel, where
 * Media3 keeps the decoder, and the box restarted right after a kept decoder was given another 1080p channel (#54, #60).
 * That the kept decoder is the cause is the likely reading, not a proven one: the fault is in the box's driver.
 * A picture size that changes within a channel (automatic quality) still keeps the decoder.
 */
@OptIn(UnstableApi::class)
private class FreshDecoderRenderer(builder: Builder) : MediaCodecVideoRenderer(builder) {
    override fun canReuseCodec(codecInfo: MediaCodecInfo, oldFormat: Format, newFormat: Format, isAdaptiveFormatChange: Boolean): DecoderReuseEvaluation {
        if (!isAdaptiveFormatChange && isAmlogicDecoder(codecInfo.name)) {
            return DecoderReuseEvaluation(
                codecInfo.name, oldFormat, newFormat,
                DecoderReuseEvaluation.REUSE_RESULT_NO, DecoderReuseEvaluation.DISCARD_REASON_APP_OVERRIDE,
            )
        }
        return super.canReuseCodec(codecInfo, oldFormat, newFormat, isAdaptiveFormatChange)
    }
}

/** The picture renderer for Amlogic boxes, set up as [DefaultRenderersFactory] does its own; null leaves that one in place. */
@OptIn(UnstableApi::class)
internal fun freshDecoderRenderer(
    context: Context, codecs: MediaCodecAdapter.Factory, selector: MediaCodecSelector, decoderFallback: Boolean,
    handler: Handler, listener: VideoRendererEventListener, joiningTimeMs: Long,
): Renderer? = FreshDecoderRenderer(
    MediaCodecVideoRenderer.Builder(context)
        .setCodecAdapterFactory(codecs)
        .setMediaCodecSelector(selector)
        .setAllowedJoiningTimeMs(joiningTimeMs)
        .setEnableDecoderFallback(decoderFallback)
        .setEventHandler(handler)
        .setEventListener(listener)
        .setMaxDroppedFramesToNotify(DefaultRenderersFactory.MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY),
)
