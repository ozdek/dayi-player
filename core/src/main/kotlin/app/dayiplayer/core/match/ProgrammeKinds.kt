package app.dayiplayer.core.match

import app.dayiplayer.core.match.SportsDetector.fold

/** What a programme is, for Radar's choices (GitHub #77). */
enum class ProgrammeKind { SPORTS, MOVIES, SERIES, NEWS, KIDS, DOCUMENTARIES }

/**
 * Tells a programme's kinds, offline: from the guide's own categories (several languages; an episode number means a
 * series), and where the guide names none, from the channel's name, else its group.
 */
object ProgrammeKinds {
    private val SERIE_A = fold("serie a")
    /** "Çizgi film" is a cartoon, not a film. */
    private val CARTOON = fold("cizgi film")
    private val CARTOON_AS_KIDS = fold("cizgi")
    private val WORDS = mapOf(
        ProgrammeKind.MOVIES to words("movie", "movies", "film", "films", "filmler", "spielfilm", "pelicula", "peliculas", "cinema", "cine", "kino", "filme", "filmes"),
        ProgrammeKind.SERIES to words("series", "serie", "serien", "sitcom", "soap", "telenovela"),
        ProgrammeKind.NEWS to words("news", "nachrichten", "noticias", "noticiero", "actualites", "actualite", "notizie", "nieuws", "telegiornale", "новости"),
        ProgrammeKind.KIDS to words("kids", "children", "childrens", "kinder", "animation", "animated", "cartoon", "cartoons", "infantil", "enfants", "jeunesse", "bambini", "cizgi", "animasyon"),
        ProgrammeKind.DOCUMENTARIES to words("documentary", "documentaries", "dokumentation", "dokumentarfilm", "doku", "documental", "documentaire", "documentario"),
    )
    /** Turkish words, found at a word's start: it takes endings ("Haberler", "Habertürk", "Çocuklar"). */
    private val STARTS = mapOf(
        ProgrammeKind.SERIES to starts("dizi"),
        ProgrammeKind.NEWS to starts("haber"),
        ProgrammeKind.KIDS to starts("cocuk"),
        ProgrammeKind.DOCUMENTARIES to starts("belgesel"),
        ProgrammeKind.MOVIES to starts("sinema"),
    )

    /** What only a channel's name or group says, on top of [WORDS] and [STARTS]. */
    private val CHANNEL_WORDS = mapOf(
        ProgrammeKind.KIDS to words("minika", "nickelodeon", "nick jr", "disney channel", "disney junior", "disney jr", "baby tv"),
        ProgrammeKind.DOCUMENTARIES to words("nat geo", "national geographic", "discovery", "history"),
        // Not "beIN" alone: it has film and series channels too.
        ProgrammeKind.SPORTS to words("spor", "sport", "sports", "espn", "eurosport", "dazn", "supersport", "tsn", "futbol", "football"),
    )

    /** A channel is one kind, the narrowest its name says: "Kids Movies" is for children. */
    private val NARROWEST_FIRST = listOf(
        ProgrammeKind.KIDS, ProgrammeKind.DOCUMENTARIES, ProgrammeKind.NEWS, ProgrammeKind.SPORTS, ProgrammeKind.SERIES, ProgrammeKind.MOVIES,
    )

    fun of(categories: List<String>, hasEpisode: Boolean, channelName: String? = null, groupName: String? = null): Set<ProgrammeKind> {
        val folded = categories.map { fold(it).replace(SERIE_A, " ").replace(CARTOON, CARTOON_AS_KIDS) }
        val kinds = ProgrammeKind.entries.filterTo(mutableSetOf()) { kind -> folded.any { says(it, kind) } }
        if (SportsDetector.isSportCategory(categories)) kinds += ProgrammeKind.SPORTS
        if (kinds.isEmpty()) (ofChannel(channelName) ?: ofChannel(groupName))?.let { kinds += it }
        if (hasEpisode && ProgrammeKind.MOVIES !in kinds && ProgrammeKind.SPORTS !in kinds) kinds += ProgrammeKind.SERIES
        return kinds
    }

    private fun ofChannel(name: String?): ProgrammeKind? {
        if (name == null) return null
        val folded = fold(name).replace(SERIE_A, " ").replace(CARTOON, CARTOON_AS_KIDS)
        return NARROWEST_FIRST.firstOrNull { says(folded, it) || CHANNEL_WORDS[it].orEmpty().any(folded::contains) }
    }

    private fun says(folded: String, kind: ProgrammeKind) =
        WORDS[kind].orEmpty().any(folded::contains) || STARTS[kind].orEmpty().any(folded::contains)

    private fun words(vararg list: String) = list.map(::fold)

    private fun starts(vararg list: String) = list.map { fold(it).trimEnd() }
}
