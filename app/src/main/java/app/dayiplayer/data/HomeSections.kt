package app.dayiplayer.data

import org.json.JSONArray
import org.json.JSONObject

/** A TMDB list the viewer added to the home page: its number there and its name. */
data class HomeList(val id: Long, val name: String)

/**
 * Which sections the home page shows and in what order (Settings → Menus → Home page sections).
 * The app's own sections are on unless turned [off]; TMDB's and Simkl's lists are off until turned [on]; the
 * viewer's [lists] are on unless turned off. [order]: empty = the default order. The banner stays at the top.
 */
data class HomeSections(
    val order: List<String> = emptyList(),
    val off: Set<String> = emptySet(),
    val on: Set<String> = emptySet(),
    val lists: List<HomeList> = emptyList(),
) {
    /** Every section under the banner, in the viewer's order; one added later sits where it does by default. */
    fun ids(): List<String> = mergeCardOrder(order, APP + TMDB + SIMKL + lists.map { listId(it.id) })

    fun isOn(id: String): Boolean = if (optIn(id)) id in on else id !in off

    fun shown(): List<String> = ids().filter(::isOn)

    fun toggle(id: String): HomeSections = when {
        optIn(id) -> copy(on = if (id in on) on - id else on + id)
        else -> copy(off = if (id in off) off - id else off + id)
    }

    /** [id] one place up ([by] -1) or down (1). */
    fun move(id: String, by: Int): HomeSections {
        val now = ids().toMutableList()
        val from = now.indexOf(id)
        val to = from + by
        if (from < 0 || to !in now.indices) return this
        now.removeAt(from)
        now.add(to, id)
        return copy(order = now)
    }

    fun add(list: HomeList): HomeSections = copy(lists = lists.filterNot { it.id == list.id } + list, off = off - listId(list.id))

    fun remove(id: Long): HomeSections = copy(lists = lists.filterNot { it.id == id }, order = order - listId(id), off = off - listId(id))

    fun list(id: String): HomeList? = lists.firstOrNull { listId(it.id) == id }

    companion object {
        const val BANNER = "banner"
        const val CONTINUE = "continue"
        const val FAVORITES = "favorites"
        const val NEW_FILMS = "new_films"
        const val NEW_SERIES = "new_series"
        const val RECENT = "recent"
        const val SPORTS = "sports"
        const val SOON = "soon"
        const val TONIGHT = "tonight"
        const val TRENDING = "tmdb_trending"
        const val NOW_PLAYING = "tmdb_now_playing"
        const val POPULAR_FILMS = "tmdb_popular_films"
        const val POPULAR_SERIES = "tmdb_popular_series"
        const val TOP_FILMS = "tmdb_top_films"
        const val TOP_SERIES = "tmdb_top_series"
        const val ON_AIR = "tmdb_on_air"
        const val SIMKL_FILMS = "simkl_watchlist_films"
        const val SIMKL_SERIES = "simkl_watchlist_series"
        const val SIMKL_TRENDING_FILMS = "simkl_trending_films"
        const val SIMKL_TRENDING_SERIES = "simkl_trending_series"
        const val SIMKL_TRENDING_ANIME = "simkl_trending_anime"

        val APP = listOf(CONTINUE, FAVORITES, NEW_FILMS, NEW_SERIES, RECENT, SPORTS, SOON, TONIGHT)
        val TMDB = listOf(TRENDING, NOW_PLAYING, POPULAR_FILMS, POPULAR_SERIES, TOP_FILMS, TOP_SERIES, ON_AIR)
        /** The connected account's "Plan to watch". */
        val SIMKL_WATCHLIST = listOf(SIMKL_FILMS, SIMKL_SERIES)
        val SIMKL = SIMKL_WATCHLIST + listOf(SIMKL_TRENDING_FILMS, SIMKL_TRENDING_SERIES, SIMKL_TRENDING_ANIME)

        private fun optIn(id: String) = id in TMDB || id in SIMKL

        fun listId(id: Long) = "list:$id"

        /** Whether the section's titles come from TMDB (they need the viewer's key). */
        fun fromTmdb(id: String) = id in TMDB || id.startsWith("list:")

        private val LINK = Regex("""themoviedb\.org/(?:[a-z]{2}(?:-[A-Z]{2})?/)?list/(\d{1,18})(?!\d)""")

        /** The list's number from what the viewer typed: its link at themoviedb.org, or the number itself. */
        fun listNumber(text: String): Long? {
            val t = text.trim()
            return (LINK.find(t)?.groupValues?.get(1) ?: t.takeIf { it.length in 1..18 && it.all(Char::isDigit) })?.toLongOrNull()?.takeIf { it > 0 }
        }

        fun encodeLists(lists: List<HomeList>): String? =
            if (lists.isEmpty()) null else JSONArray(lists.map { JSONObject().put("id", it.id).put("name", it.name) }).toString()

        fun decodeLists(json: String?): List<HomeList> = runCatching {
            val a = JSONArray(json ?: return emptyList())
            (0 until a.length()).map { a.getJSONObject(it).let { o -> HomeList(o.getLong("id"), o.getString("name")) } }
        }.getOrDefault(emptyList())
    }
}
