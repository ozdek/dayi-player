package app.dayiplayer.ui.radio.bgvideo

import kotlin.random.Random

/** One silent background clip. [night] is true for the "night" ones, false for "day"; null when the source doesn't say. */
internal data class BackgroundVideo(val url: String, val night: Boolean?)

/** Where the radio's background videos come from. Swap the implementation in [BackgroundVideos.source] to use another source. */
internal fun interface BackgroundVideoSource {
    fun load(): List<BackgroundVideo>
}

internal object BackgroundVideos {
    /** The one place that names the source. */
    fun source(context: android.content.Context): BackgroundVideoSource = AppleAerialSource.fromAssets(context)

    /** 07:00 up to 19:00 counts as day, any other hour as night. */
    fun isDayHour(hour: Int): Boolean = hour in 7 until 19

    /** Failed videos in a row after which the background gives up and shows the plain screen. */
    const val MAX_FAILURES = 5
    /** Wait before the next video is tried after one failed. */
    const val RETRY_DELAY_MS = 4_000L
}

/**
 * Picks the next video at random: the ones that fit the time of day first (any video when none fit), and never the same one
 * twice in a row unless it is the only one.
 */
internal class BackgroundVideoPicker(
    private val all: List<BackgroundVideo>,
    private val hour: () -> Int,
    private val random: Random = Random.Default,
) {
    private var last: String? = null

    fun next(): BackgroundVideo? {
        if (all.isEmpty()) return null
        val night = !BackgroundVideos.isDayHour(hour())
        val preferred = all.filter { it.night == night }
        val pool = preferred.filter { it.url != last }.ifEmpty { all.filter { it.url != last } }.ifEmpty { all }
        val pick = pool[random.nextInt(pool.size)]
        last = pick.url
        return pick
    }
}
