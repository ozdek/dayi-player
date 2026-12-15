package app.dayiplayer.player

import java.util.Locale

/**
 * Notes every time a channel that was playing runs out of picture and has to wait (report 25: "raw takılma" came with
 * nothing in the diary to say whether it was the network, the decoder or the buffer). One line per stall: how long it
 * lasted, what was buffered when it began, the speed read during it and the frames dropped. The first buffering of a
 * channel (its start) is not a stall and is not noted.
 */
class StallNotes(private val maxPerChannel: Int = 30, private val minStallMs: Long = 200L) {

    /** What the player showed at one moment. */
    data class Reading(val atMs: Long, val bufferedMs: Long, val networkBytes: Long, val droppedFrames: Int)

    private var played = false
    private var began: Reading? = null
    private var noted = 0

    /** A new channel (or a reconnect that starts over): its first buffering is a start again. */
    fun reset() { played = false; began = null; noted = 0 }

    /** The player is playing frames (the picture moves). */
    fun onPlaying() { played = true }

    /** The player ran out of buffered media. Ignored before the channel first played. */
    fun onBufferingStart(now: Reading) { if (played && began == null) began = now }

    /** Buffering ended (playing again, or the stream ended or failed); returns the diary line, if one is due. */
    fun onBufferingEnd(now: Reading, decoder: String?, width: Int, height: Int): String? {
        val start = began ?: return null
        began = null
        val ms = now.atMs - start.atMs
        if (ms < minStallMs || noted >= maxPerChannel) return null
        noted++
        // bytes x 8 = bits; bits per millisecond / 1,000 = megabits per second
        val mbps = if (ms > 0) (now.networkBytes - start.networkBytes) * 8.0 / 1_000_000.0 / (ms / 1000.0) else 0.0
        val size = if (width > 0 && height > 0) " · ${width}×$height" else ""
        return String.format(
            Locale.US, "Stalled %.1f s · buffer was %.1f s, now %.1f s · %.1f Mb/s during · %d frames dropped%s%s",
            ms / 1000.0, start.bufferedMs / 1000.0, now.bufferedMs / 1000.0, mbps,
            (now.droppedFrames - start.droppedFrames).coerceAtLeast(0), size, decoder?.let { " · $it" } ?: "",
        )
    }
}

/**
 * What a channel's picture did while it played, for the diary (report 25: the picture stutters, yet the player never ran
 * out of buffer). Frame timestamps tell whether the stream hands the decoder an even beat; dropped frames tell whether the
 * decoder or the screen kept up. One summary line every [everyMs], and one when the connection ends.
 */
class WatchStats(private val everyMs: Long = 30_000L, private val maxDropLines: Int = 40) {
    private var startedAtMs = 0L
    private var startBytes = 0L
    private var startDropped = 0
    private var frames = 0
    private var lastPts = Long.MIN_VALUE
    private var lastGap = 0L
    private var gapSum = 0L
    private var gapMax = 0L
    private var uneven = 0
    private var repeated = 0
    private var dropLines = 0
    private var active = false

    /** A channel's first frame was shown: counting starts. */
    @Synchronized
    fun begin(nowMs: Long, bytes: Long, dropped: Int) {
        if (active) return
        active = true
        startedAtMs = nowMs; startBytes = bytes; startDropped = dropped
        clearFrames()
    }

    @Synchronized
    fun reset() { active = false; dropLines = 0; clearFrames() }

    private fun clearFrames() {
        frames = 0; lastPts = Long.MIN_VALUE; lastGap = 0; gapSum = 0; gapMax = 0; uneven = 0; repeated = 0
    }

    /** A frame is shown with this timestamp (the playback thread). */
    @Synchronized
    fun onFrame(ptsUs: Long) {
        if (!active) return
        frames++
        val gap = if (lastPts == Long.MIN_VALUE) null else ptsUs - lastPts
        lastPts = ptsUs
        if (gap == null) return
        if (gap <= 0) { repeated++; return }
        if (gap > JUMP_US) return // a jump in the stream, not a beat
        gapSum += gap
        if (gap > gapMax) gapMax = gap
        // Uneven: this gap is a quarter longer or shorter than the one before.
        if (lastGap > 0 && kotlin.math.abs(gap - lastGap) * 4 > lastGap) uneven++
        lastGap = gap
    }

    /** Decoder or screen dropped frames; true while the diary should still take such lines (a cap against floods). */
    @Synchronized
    fun mayNoteDrop(): Boolean = (dropLines < maxDropLines).also { if (it) dropLines++ }

    /** The summary line, when [force]d or [everyMs] have passed since the last one; null otherwise. */
    @Synchronized
    fun summary(nowMs: Long, bytes: Long, dropped: Int, bufferedMs: Long, decoder: String?, width: Int, height: Int, force: Boolean): String? {
        if (!active) return null
        val ms = nowMs - startedAtMs
        if (ms < (if (force) 3_000L else everyMs)) return null
        val gaps = (frames - 1 - repeated).coerceAtLeast(0)
        val mbps = (bytes - startBytes) * 8.0 / 1_000_000.0 / (ms / 1000.0)
        val line = String.format(
            Locale.US, "Watched %.0f s%s%s · %.1f Mb/s · %d frames shown, %d dropped · frame gap avg %.1f ms, max %.0f ms · %d uneven, %d repeated stamps · buffer %.1f s",
            ms / 1000.0, if (width > 0 && height > 0) " · ${width}×$height" else "", decoder?.let { " · $it" } ?: "", mbps,
            frames, (dropped - startDropped).coerceAtLeast(0),
            if (gaps > 0) gapSum / gaps / 1000.0 else 0.0, gapMax / 1000.0, uneven, repeated, bufferedMs / 1000.0,
        )
        startedAtMs = nowMs; startBytes = bytes; startDropped = dropped
        clearFrames()
        return line
    }

    private companion object { const val JUMP_US = 500_000L }
}
