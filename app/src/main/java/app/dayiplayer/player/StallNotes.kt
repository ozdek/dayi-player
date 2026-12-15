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
