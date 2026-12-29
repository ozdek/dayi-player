package app.dayiplayer.player

import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlaybackException

/**
 * Reports #50, #53 and #54 (onn 4K Pro, Amlogic S905X5M): the box's own kernel panicked ("BRK handler: Fatal exception" in
 * the H.264 hardware decoder driver, `h264_slice_header_process`) while channels were changed quickly, after the decoder
 * had started failing or dropping frames. An app can't fix a driver, but it can stay away from the situation that set it off.
 */
internal fun isAmlogicDecoder(name: String?): Boolean = name?.contains("amlogic", ignoreCase = true) == true

/**
 * An XGIMI projector (XR13A, MediaTek decoder) restarted while channels were changed. No crash is in its log and the cause
 * is not known; in case it is the decoder being kept from one channel to the next, these get the Amlogic boxes' care.
 */
internal fun isXgimi(manufacturer: String?): Boolean = manufacturer.equals("XGIMI", ignoreCase = true)

/** Every channel gets a new picture decoder, and no sooner than [zapWaitMs] after the last one started. */
internal fun needsNewDecoderPerChannel(decoder: String?, manufacturer: String? = android.os.Build.MANUFACTURER): Boolean =
    isAmlogicDecoder(decoder) || isXgimi(manufacturer)

/** The decoder of the picture (not the sound) failed to start or to decode. */
internal fun videoDecoderFailed(error: PlaybackException): Boolean =
    error is ExoPlaybackException && error.type == ExoPlaybackException.TYPE_RENDERER &&
        error.rendererFormat?.sampleMimeType?.let(MimeTypes::isVideo) == true &&
        (error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED || error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED)

/** Many frames dropped within a few seconds: a decoder that has lost its way, not a slow stream. */
class DropBurstWatch(private val frames: Int = 300, private val windowMs: Long = 5_000) {
    private var windowStart = 0L
    private var total = 0

    fun reset() { total = 0 }

    /** True when [dropped] frames dropped now bring the last [windowMs] to [frames] or more. */
    fun onDropped(nowMs: Long, dropped: Int): Boolean {
        if (total == 0 || nowMs - windowStart > windowMs) {
            windowStart = nowMs
            total = 0
        }
        total += dropped
        return total >= frames
    }
}

/** How long a new channel must still wait so that the decoder is not rebuilt more often than every [minGapMs]. */
internal fun zapWaitMs(lastStartMs: Long?, nowMs: Long, minGapMs: Long = 1_500): Long =
    if (lastStartMs == null) 0L else (minGapMs - (nowMs - lastStartMs)).coerceIn(0L, minGapMs)

/**
 * Which channels use the software picture decoder. It used to be every channel until the app restarted, after one failure
 * of the hardware one: on an onn 4K Pro the software one then dropped nine of ten frames of every 1080p channel (report #59).
 */
internal class PictureDecoderChoice(private val retryGapMs: Long = 60_000) {
    enum class Next { HARDWARE_AGAIN, SOFTWARE, NOTHING }

    private val software = mutableSetOf<String>()
    private val frozen = mutableSetOf<String>()
    private val restartsAtMs = mutableMapOf<String, ArrayDeque<Long>>()
    private var retriedAtMs: Long? = null

    fun softwareFor(channel: String): Boolean = channel in software || frozen.size >= FROZEN_CHANNELS

    fun onChannelStart() { retriedAtMs = null }

    /** The Amlogic hardware decoder failed: a new one first, then software for this channel if the box can keep up with it. */
    fun onHardwareFailed(channel: String, width: Int, height: Int, nowMs: Long): Next {
        val retried = retriedAtMs
        if (retried == null || nowMs - retried > retryGapMs) {
            retriedAtMs = nowMs
            return Next.HARDWARE_AGAIN
        }
        // 720p at 50 fps played in software without a dropped frame on that box, 1080p did not even at 25 fps.
        if (width <= 0 || height <= 0 || width.toLong() * height > 1280L * 720) return Next.NOTHING
        software += channel
        return Next.SOFTWARE
    }

    /**
     * The picture froze while the sound played. A MediaTek Fire TV did so each time the guide opened, and starting the
     * channel again on the same decoder brought it back (report #104), so that comes first. When it soon freezes again,
     * or keeps doing so (report #240: every channel), software for this channel, and for all once it is not just one
     * channel. Amlogic's decoder has had its fresh start by now (see [onHardwareFailed]).
     */
    fun onFrozenPicture(channel: String, amlogic: Boolean, nowMs: Long): Next {
        if (!amlogic) {
            val restarts = restartsAtMs.getOrPut(channel) { ArrayDeque() }
            while (restarts.isNotEmpty() && nowMs - restarts.first() > RESTARTS_WITHIN_MS) restarts.removeFirst()
            if (restarts.size < MAX_RESTARTS && (restarts.isEmpty() || nowMs - restarts.last() > SOON_MS)) {
                restarts.addLast(nowMs)
                return Next.HARDWARE_AGAIN
            }
            frozen += channel
        }
        software += channel
        return Next.SOFTWARE
    }

    private companion object {
        const val FROZEN_CHANNELS = 3
        const val MAX_RESTARTS = 3
        const val RESTARTS_WITHIN_MS = 600_000L
        /** Seeing that a picture is frozen takes 6 s: within this, it froze again almost at once. */
        const val SOON_MS = 20_000L
    }
}
