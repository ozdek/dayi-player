package app.dayiplayer.player

/**
 * Two pictures on one refresh of the screen: only one is ever seen. Media3 puts each on the refresh nearest its time and
 * leaves out the second, which is right when there are more pictures than refreshes. But an interlaced channel comes as two
 * pictures with (nearly) the same time, on Amlogic boxes above all, and there it left out what the screen had room for:
 * every second picture (report 634: 1,121 of 2,244), or one in a hundred, a small jerk every few seconds (622, 625; also
 * 538, 580, 615 and SileC in discussion #208). None of them counted as late.
 *
 * Such a picture goes on the next refresh, when that one is free. Never later, so the picture stays with the sound.
 */
internal class OwnRefresh {
    /** The refresh the last picture went to. */
    private var takenNs: Long? = null
    private var leftOut = false

    fun reset() {
        takenNs = null
        leftOut = false
    }

    /** When to show the picture meant for [wantedNs], or null when the screen has no refresh for it. [refreshNs] 0: not known. */
    fun place(wantedNs: Long, refreshNs: Long): Long? {
        // How long after its own time the first free refresh comes. Compared in halves: the times are the screen's only roughly.
        val waitNs = takenNs?.let { it + refreshNs - wantedNs } ?: 0
        val at = when {
            refreshNs <= 0 -> wantedNs.takeIf { it != takenNs }
            waitNs <= refreshNs / 2 -> wantedNs
            waitNs <= refreshNs * 3 / 2 -> wantedNs + refreshNs
            // Never two in a row: a time far back is another place in the stream.
            else -> wantedNs.takeIf { leftOut }
        }
        leftOut = at == null
        if (at != null) takenNs = at
        return at
    }
}

/**
 * Report 507 (Google RT-X3): "on some channels the remote hangs, then no other channel can be chosen". A box's decoder that
 * never returns holds Media3's playback thread, and every next channel was handed to that same thread. It is asked
 * once a tick; without an answer for [limitMs] the player is a new one.
 */
class AnswerWatch(private val limitMs: Long = 6_000) {
    private var askedAtMs = 0L
    @Volatile private var answered = true

    fun reset() { answered = true }

    /** How long the thread owes an answer. */
    fun silentMs(nowMs: Long): Long = if (answered) 0 else nowMs - askedAtMs

    /** [ask] has the thread call back. True when it didn't in time (then it starts afresh). */
    fun onSample(nowMs: Long, ask: (answer: () -> Unit) -> Unit): Boolean {
        if (answered) {
            answered = false
            askedAtMs = nowMs
            ask { answered = true }
            return false
        }
        if (nowMs - askedAtMs < limitMs) return false
        reset()
        return true
    }
}
