package app.dayiplayer.ui.radio.scenery

/** One picture or short video loop of the Scenery tab. [credit] is shown in a corner when a licence asks for it. */
internal data class SceneryItem(val url: String, val credit: String? = null, val video: Boolean? = null) {
    val isVideo: Boolean get() = video ?: Scenery.isVideo(url)
}

internal object Scenery {
    /** Slow crossfade between two scenes: opacity moves at most 1/3 per second, far under WCAG 2.3.1's 3 changes a second. */
    const val FADE_MS = 3_000
    /** How long a picture stays before the next one fades in. */
    const val HOLD_MS = 45_000L
    /** Never change scene faster than this, even when several in a row fail to load. */
    const val MIN_CHANGE_MS = 4_000L
    /** Previous/Next pressed again sooner than this is ignored: at most ~0.7 changes a second, each one a slow crossfade. */
    const val MIN_MANUAL_MS = 1_500L

    /** Pictures that ship inside the app (generated for it, no licence attached): the offline fallback. */
    val bundled = listOf("dusk_hills", "misty_lake", "forest_dawn", "fireplace_embers")
        .map { SceneryItem("file:///android_asset/scenery/$it.webp") }

    /**
     * Online scenery built into the app. Empty until verified, openly licensed links (with their credit text) are added
     * here; until then the viewer's own links (Settings → Appearance) and the bundled pictures are used.
     */
    val online: List<SceneryItem> = emptyList()

    private val videoEnds = listOf(".mp4", ".webm", ".m3u8", ".mkv")

    fun isVideo(url: String): Boolean {
        val path = url.substringBefore('#').substringBefore('?').lowercase()
        return videoEnds.any { path.endsWith(it) }
    }

    /** A link the viewer typed: only https with a host is accepted (null otherwise); surrounding spaces go. */
    fun parseUrl(raw: String): String? {
        val u = raw.trim()
        if (u.length > 2000 || u.any { it.isWhitespace() }) return null
        if (!u.startsWith("https://", ignoreCase = true)) return null
        val host = u.substring(8).substringBefore('/').substringBefore('?').substringBefore('#')
        if (host.isEmpty() || host.startsWith('.') || host.startsWith(':')) return null
        return u
    }

    /** [url] added once to [list] (any case of the same link counts as the same); null when it isn't a valid link. */
    fun add(list: List<String>, raw: String): List<String>? {
        val u = parseUrl(raw) ?: return null
        return if (list.any { it.equals(u, ignoreCase = true) }) list else list + u
    }
}

/**
 * The order scenes follow: the viewer's own links, then the built-in online ones, with the bundled pictures last.
 * A link that fails to load is skipped from then on; the bundled pictures cannot fail, so there is always something to show.
 */
internal class SceneryPlaylist(user: List<String>, online: List<SceneryItem> = Scenery.online, private val bundled: List<SceneryItem> = Scenery.bundled) {
    private val remote = user.map { SceneryItem(it) } + online
    private val bad = HashSet<String>()
    private var index = -1

    private fun usable(): List<SceneryItem> = remote.filter { it.url !in bad } + bundled

    /** True when the last [markFailed] call came after the last [next]: the scene on screen is broken. */
    var lastFailed = false
        private set

    fun markFailed(url: String) { bad += url; lastFailed = true }

    /** The next scene in turn, starting with the first. Interleaves nothing: user links and online items come before the bundled ones. */
    fun next(): SceneryItem {
        lastFailed = false
        val list = usable()
        index = (index + 1) % list.size
        return list[index]
    }

    /** The scene before the current one (wrapping round); the first call before any [next] gives the last scene. */
    fun previous(): SceneryItem {
        lastFailed = false
        val list = usable()
        index = ((index - 1) % list.size + list.size) % list.size
        return list[index]
    }
}
