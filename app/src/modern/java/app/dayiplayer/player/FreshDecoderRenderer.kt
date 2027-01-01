package app.dayiplayer.player

import android.content.Context
import android.os.Handler
import android.view.Surface
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.FormatHolder
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.video.VideoRendererEventListener

/**
 * Opens a new decoder for every channel on Amlogic boxes and XGIMI projectors (see [isXgimi]), instead of handing the running one the next channel. On the onn
 * 4K Pro every "decoding failed" (reports #48, #50, #53, #54, #59) came on a change from a 1080p to a 720p channel, where
 * Media3 keeps the decoder, and the box restarted right after a kept decoder was given another 1080p channel (#54, #60).
 * That the kept decoder is the cause is the likely reading, not a proven one: the fault is in the box's driver.
 * A picture size that changes within a channel (automatic quality) still keeps the decoder.
 *
 * It also takes a decoder that refuses to move its picture to another surface. Android 9 boxes (reports #41, #55, #56, #57,
 * #62, #65) refuse it when the video leaves the screen. Media3 then never tells the app's main thread, which waits for the
 * whole detach timeout (8 s): the app froze and playback ended with "Detaching surface timed out". Such a decoder is now
 * closed and, once there is a screen again, opened anew; from then on it is not asked to move again.
 *
 * The renderer is used on every box, because a decoder of any make can get stuck: see [onDisabled]. The two cases above
 * only touch the devices and decoders they name.
 *
 * On every box, too: each picture gets a refresh of the screen of its own ([OwnRefresh]; [refreshNs] is how long one
 * takes), and a late picture is still shown now and then. With [newDecoder] each channel gets a decoder of its own: on
 * some boxes the handed-on one takes pictures in and gives none out.
 */
@OptIn(UnstableApi::class)
private class FreshDecoderRenderer(
    builder: Builder,
    private val stuck: () -> Boolean,
    private val newDecoder: () -> Boolean,
    private val refreshNs: () -> Long,
) : MediaCodecVideoRenderer(builder) {
    private val ownRefresh = OwnRefresh()

    /** Until the channel's first format: another size after that is another quality of the same stream. */
    private var channelStarts = false

    override fun onEnabled(joining: Boolean, mayRenderStartOfStream: Boolean) {
        channelStarts = true
        super.onEnabled(joining, mayRenderStartOfStream)
    }

    override fun onInputFormatChanged(formatHolder: FormatHolder): DecoderReuseEvaluation? =
        super.onInputFormatChanged(formatHolder).also { channelStarts = false }

    // A stuck decoder can hang in flush() for good (report #113). Media3 flushes when the player lets go of the picture
    // or jumps, so the decoder is closed first and there is nothing left to flush.
    override fun onDisabled() {
        if (stuck()) releaseCodec()
        super.onDisabled()
        if (newDecoder()) releaseCodec()
    }

    override fun onPositionReset(positionUs: Long, joining: Boolean, sampleStreamIsResetToKeyFrame: Boolean) {
        if (stuck()) releaseCodec()
        // After a seek, a pause or on another surface the first picture is shown at once: what was before doesn't count.
        ownRefresh.reset()
        super.onPositionReset(positionUs, joining, sampleStreamIsResetToKeyFrame)
    }

    override fun onStarted() {
        ownRefresh.reset()
        super.onStarted()
    }

    override fun handleMessage(messageType: Int, message: Any?) {
        if (messageType == Renderer.MSG_SET_VIDEO_OUTPUT) ownRefresh.reset()
        super.handleMessage(messageType, message)
    }

    /** Media3 would leave out a picture that falls on the refresh of the one before. */
    override fun shouldSkipBuffersWithIdenticalReleaseTime(): Boolean = false

    override fun renderOutputBufferV21(codec: MediaCodecAdapter, index: Int, presentationTimeUs: Long, releaseTimeNs: Long) {
        val at = ownRefresh.place(releaseTimeNs, refreshNs())
        if (at == null) skipOutputBuffer(codec, index, presentationTimeUs) else super.renderOutputBufferV21(codec, index, presentationTimeUs, at)
    }

    override fun shouldForceRenderOutputBuffer(earlyUs: Long, elapsedSinceLastRenderUs: Long): Boolean =
        super.shouldForceRenderOutputBuffer(earlyUs, elapsedSinceLastRenderUs) || showThoughLate(earlyUs, elapsedSinceLastRenderUs)

    override fun codecNeedsSetOutputSurfaceWorkaround(name: String): Boolean =
        name in REFUSED_SURFACE || super.codecNeedsSetOutputSurfaceWorkaround(name)

    override fun setOutputSurfaceV23(codec: MediaCodecAdapter, surface: Surface) {
        try {
            super.setOutputSurfaceV23(codec, surface)
        } catch (e: IllegalArgumentException) {
            val name = codecInfo?.name ?: throw e
            REFUSED_SURFACE += name
            app.dayiplayer.data.EventLog.note("Player", "$name can't move to another surface: opening it anew instead")
            releaseCodec()
            maybeInitCodecOrBypass() // does nothing while there is no screen: this decoder gets no placeholder any more
        }
    }

    override fun canReuseCodec(codecInfo: MediaCodecInfo, oldFormat: Format, newFormat: Format, isAdaptiveFormatChange: Boolean): DecoderReuseEvaluation {
        val newSize = channelStarts && (oldFormat.width != newFormat.width || oldFormat.height != newFormat.height)
        if ((!isAdaptiveFormatChange && needsNewDecoderPerChannel(codecInfo.name)) || (newSize && needsNewDecoderForSize(codecInfo.name))) {
            return DecoderReuseEvaluation(
                codecInfo.name, oldFormat, newFormat,
                DecoderReuseEvaluation.REUSE_RESULT_NO, DecoderReuseEvaluation.DISCARD_REASON_APP_OVERRIDE,
            )
        }
        return super.canReuseCodec(codecInfo, oldFormat, newFormat, isAdaptiveFormatChange)
    }

    private companion object {
        /** Decoders that refused another surface, for as long as the app runs: a new player doesn't have to find out again. */
        val REFUSED_SURFACE: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    }
}

/** The app's picture renderer, set up as [DefaultRenderersFactory] does its own; null leaves that one in place. */
@OptIn(UnstableApi::class)
internal fun freshDecoderRenderer(
    context: Context, codecs: MediaCodecAdapter.Factory, selector: MediaCodecSelector, decoderFallback: Boolean,
    handler: Handler, listener: VideoRendererEventListener, joiningTimeMs: Long, stuck: () -> Boolean = { false },
    newDecoder: () -> Boolean = { false }, refreshNs: () -> Long = { 0L },
): Renderer? = FreshDecoderRenderer(
    MediaCodecVideoRenderer.Builder(context)
        .setCodecAdapterFactory(codecs)
        .setMediaCodecSelector(selector)
        .setAllowedJoiningTimeMs(joiningTimeMs)
        .setEnableDecoderFallback(decoderFallback)
        .setEventHandler(handler)
        .setEventListener(listener)
        .setMaxDroppedFramesToNotify(DefaultRenderersFactory.MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY),
    stuck,
    newDecoder,
    refreshNs,
)
