package app.dayiplayer.core.meta

import kotlin.math.roundToInt
import app.dayiplayer.core.xtream.XtreamDetails
import com.squareup.moshi.JsonReader
import okio.BufferedSource
import kotlin.math.abs
import java.util.Locale

enum class Kind { MOVIE, TV }

/** A film or series on TMDB, as lists name it (recommendations, trending, a person's credits). */
data class TmdbTitle(val id: Long, val kind: Kind, val title: String, val year: Int?, val originalTitle: String? = null)

data class TmdbHit(val id: Long, val title: String, val year: Int?, val poster: String?, val originalTitle: String? = null)

data class TmdbCast(val id: Long, val name: String, val character: String?, val photo: String?)

/** A title's TMDB page; image fields are TMDB paths ("/abc.jpg"). */
data class TmdbDetails(
    val id: Long,
    val imdbId: String?,
    val overview: String?,
    val backdrop: String?,
    val poster: String?,
    val cast: List<TmdbCast>,
    val recommendations: List<TmdbTitle>,
    /** The age rating for the viewer's country, else the US one ("PG-13", "16", "TV-MA"); D#177. */
    val certification: String? = null,
    val title: String = "",
    val originalTitle: String? = null,
    val year: Int? = null,
    /** yyyy-MM-dd. */
    val releaseDate: String? = null,
    val genres: List<String> = emptyList(),
    /** A film's length. */
    val runtimeMinutes: Int? = null,
    /** TMDB's viewers' score out of ten ("7.4"); null when nobody has voted. */
    val score: String? = null,
    /** A film's directors, a series' creators. */
    val directors: List<String> = emptyList(),
) {
    /** A page's information: TMDB's wherever it has some, else the provider's [own]. [backdropUrl]: [backdrop]'s address. */
    fun over(own: XtreamDetails, backdropUrl: String?): XtreamDetails = own.copy(
        plot = overview ?: own.plot,
        genre = genres.joinToString(", ").ifEmpty { own.genre },
        cast = cast.take(6).joinToString(", ") { it.name }.ifEmpty { own.cast },
        director = directors.joinToString(", ").ifEmpty { own.director },
        year = year?.toString() ?: own.year,
        releaseDate = releaseDate ?: own.releaseDate,
        durationSec = runtimeMinutes?.let { it * 60 } ?: own.durationSec,
        backdrop = backdropUrl ?: own.backdrop,
        rating = score ?: own.rating,
    )
}

/**
 * the youngest age an age rating allows, as Kodi's and Jellyfin's TMDB scrapers read them: numbers ("12", "16+",
 * "FSK 16"), the US film and TV letters, the UK's U/PG/12A/15/18. Null for a rating it doesn't know.
 */
object Certification {
    private val US = mapOf(
        "G" to 0, "PG" to 8, "PG-13" to 13, "R" to 17, "NC-17" to 18, "NR" to null,
        "TV-Y" to 0, "TV-Y7" to 7, "TV-G" to 0, "TV-PG" to 10, "TV-14" to 14, "TV-MA" to 17,
        "U" to 0, "UC" to 0, "12A" to 12, "AL" to 0, "TP" to 0, "ALL" to 0,
    )
    private val NUMBER = Regex("""(\d{1,2})""")

    fun age(rating: String?): Int? {
        val r = rating?.trim()?.uppercase()?.ifEmpty { null } ?: return null
        if (r in US) return US[r]
        return NUMBER.find(r)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 0..21 }
    }
}

data class TmdbPerson(val id: Long, val name: String, val photo: String?, val biography: String?, val credits: List<TmdbTitle>)

/**
 * A title's scores elsewhere, each as its site writes it ("8.1", "92%", "74"); null where unknown. [audience]: Rotten
 * Tomatoes' viewers (its [rottenTomatoes] is the critics).
 */
data class Ratings(
    val imdb: String? = null, val rottenTomatoes: String? = null, val metacritic: String? = null,
    val audience: String? = null, val letterboxd: String? = null, val trakt: String? = null,
) {
    /** These scores, with [other]'s where these have none. */
    fun plus(other: Ratings?): Ratings = if (other == null) this else Ratings(
        imdb ?: other.imdb, rottenTomatoes ?: other.rottenTomatoes, metacritic ?: other.metacritic,
        audience ?: other.audience, letterboxd ?: other.letterboxd, trakt ?: other.trakt,
    )

    val isEmpty: Boolean get() = this == Ratings()
}

data class SubHit(val fileId: Long, val language: String, val release: String, val downloads: Int, val hearingImpaired: Boolean)

/** TMDB (themoviedb.org) API v3 answers. */
object TmdbJson {

    fun search(src: BufferedSource, kind: Kind): List<TmdbHit> = results(src) { o -> TmdbHit(o.id, o.title, o.year, o.poster, o.originalTitle) }

    /**
     * The hit with the same title (in the app's language or the original one: playlists often keep that) and, when the year
     * is known, a year at most one off. Without one, the search's only hit when its year fits: TMDB found it by another
     * name it knows (a translation). Otherwise none.
     */
    fun best(hits: List<TmdbHit>, name: String, year: Int?): TmdbHit? =
        hits.filter { sameTitle(name, it.title, it.originalTitle) }.firstOrNull { year == null || closeYear(it.year, year) }
            ?: hits.singleOrNull()?.takeIf { year != null && closeYear(it.year, year) }

    /** Whether the page for the provider's TMDB number is this title: the same name or, when the year is known, the same year. */
    fun fits(page: TmdbDetails, name: String, year: Int?): Boolean =
        if (year != null && page.year != null) closeYear(page.year, year) else sameTitle(name, page.title, page.originalTitle)

    private fun sameTitle(name: String, title: String, original: String?) =
        TitleCleaner.same(title, name) || original != null && TitleCleaner.same(original, name)

    private fun closeYear(a: Int?, b: Int) = a != null && abs(a - b) <= 1

    fun details(src: BufferedSource, kind: Kind, country: String = "US"): TmdbDetails {
        val r = reader(src)
        var id = 0L
        var imdb: String? = null
        var overview: String? = null
        var backdrop: String? = null
        var poster: String? = null
        val cast = ArrayList<TmdbCast>()
        val recs = ArrayList<TmdbTitle>()
        val ratings = HashMap<String, String>() // country → rating
        var title = ""
        var original: String? = null
        var date: String? = null
        var runtime: Int? = null
        var score = 0.0
        var votes = 0L
        val genres = ArrayList<String>()
        val directors = ArrayList<String>()
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "id" -> id = long(r) ?: 0
                "title", "name" -> title = string(r).orEmpty()
                "original_title", "original_name" -> original = string(r)
                "release_date", "first_air_date" -> date = string(r)
                "runtime" -> runtime = long(r)?.toInt()?.takeIf { it > 0 }
                "vote_average" -> score = string(r)?.toDoubleOrNull() ?: 0.0
                "vote_count" -> votes = long(r) ?: 0
                "genres" -> array(r) { obj(r) { f -> if (f == "name") { string(r)?.let { genres += it }; true } else false } }
                "created_by" -> array(r) { obj(r) { f -> if (f == "name") { string(r)?.let { directors += it }; true } else false } }
                "imdb_id" -> imdb = string(r)
                // films' ratings per country (release_dates), series' (content_ratings).
                "release_dates", "content_ratings" -> obj(r) { name ->
                    if (name != "results") return@obj false
                    array(r) {
                        var where: String? = null
                        var rating: String? = null
                        obj(r) { field ->
                            when (field) {
                                "iso_3166_1" -> { where = string(r); true }
                                "rating" -> { rating = string(r)?.trim()?.ifEmpty { null } ?: rating; true }
                                "release_dates" -> { array(r) { obj(r) { f -> if (f == "certification") { val c = string(r)?.trim().orEmpty(); if (rating == null && c.isNotEmpty()) rating = c; true } else false } }; true }
                                else -> false
                            }
                        }
                        val w = where
                        val v = rating
                        if (w != null && v != null) ratings[w.uppercase()] = v
                    }
                    true
                }
                "overview" -> overview = string(r)
                "backdrop_path" -> backdrop = string(r)
                "poster_path" -> poster = string(r)
                // Always read a value before keeping an earlier one: an unread value breaks the rest of the answer.
                "external_ids" -> obj(r) { name -> if (name == "imdb_id") { val v = string(r); imdb = imdb ?: v; true } else false }
                "credits" -> obj(r) { name ->
                    when (name) {
                        "cast" -> { array(r) { val o = item(r); cast += TmdbCast(o.id, o.title, o.character, o.profile) }; true }
                        "crew" -> {
                            array(r) {
                                var who: String? = null
                                var job: String? = null
                                obj(r) { f -> when (f) { "name" -> { who = string(r); true }; "job" -> { job = string(r); true }; else -> false } }
                                if (job == "Director") who?.let { directors += it }
                            }
                            true
                        }
                        else -> false
                    }
                }
                "recommendations" -> obj(r) { name ->
                    if (name == "results") { array(r) { val o = item(r); recs += TmdbTitle(o.id, o.kind ?: kind, o.title, o.year) }; true } else false
                }
                else -> r.skipValue()
            }
        }
        r.endObject()
        return TmdbDetails(
            id, imdb, overview, backdrop, poster, cast.filter { it.name.isNotEmpty() }, recs.filter { it.title.isNotEmpty() },
            certification = ratings[country.uppercase()] ?: ratings["US"],
            title = title,
            originalTitle = original,
            year = date?.take(4)?.toIntOrNull(),
            releaseDate = date,
            genres = genres,
            runtimeMinutes = runtime,
            score = if (votes > 0 && score > 0) String.format(Locale.US, "%.1f", score) else null,
            directors = directors.distinct(),
        )
    }

    /** `trending/all/day`: films and series (people left out). */
    fun trending(src: BufferedSource): List<TmdbTitle> = results(src) { o -> o.kind?.let { TmdbTitle(o.id, it, o.title, o.year, o.originalTitle) } }.filterNotNull()

    /** `movie/popular`, `tv/top_rated`…: every item is a [kind]. */
    fun titles(src: BufferedSource, kind: Kind): List<TmdbTitle> =
        results(src) { o -> TmdbTitle(o.id, kind, o.title, o.year, o.originalTitle) }.filter { it.title.isNotEmpty() }

    /** `list/{id}`: a list someone made, with its name; [pages] is 1 where TMDB gives it whole. */
    data class TitleList(val name: String, val titles: List<TmdbTitle>, val pages: Int)

    fun list(src: BufferedSource): TitleList {
        val r = reader(src)
        var name = ""
        var pages = 1
        val titles = ArrayList<TmdbTitle>()
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "name" -> name = string(r).orEmpty()
                "total_pages" -> pages = long(r)?.toInt() ?: 1
                // An item without a media type is a film: the oldest lists held films only.
                "items" -> array(r) { val o = item(r); if (o.title.isNotEmpty()) titles += TmdbTitle(o.id, o.kind ?: Kind.MOVIE, o.title, o.year, o.originalTitle) }
                else -> r.skipValue()
            }
        }
        r.endObject()
        return TitleList(name, titles, pages)
    }

    fun person(src: BufferedSource): TmdbPerson {
        val r = reader(src)
        var id = 0L
        var name = ""
        var photo: String? = null
        var bio: String? = null
        val credits = ArrayList<TmdbTitle>()
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "id" -> id = long(r) ?: 0
                "name" -> name = string(r).orEmpty()
                "profile_path" -> photo = string(r)
                "biography" -> bio = string(r)
                // D#176: what they played in, and what they directed.
                "combined_credits" -> obj(r) { n ->
                    when (n) {
                        "cast" -> { array(r) { val o = item(r); o.kind?.let { credits += TmdbTitle(o.id, it, o.title, o.year) } }; true }
                        "crew" -> { array(r) { val o = item(r); if (o.job == "Director") o.kind?.let { credits += TmdbTitle(o.id, it, o.title, o.year) } }; true }
                        else -> false
                    }
                }
                else -> r.skipValue()
            }
        }
        r.endObject()
        return TmdbPerson(id, name, photo, bio, credits.distinctBy { it.kind to it.id })
    }

    /** `search/person` (D#176): the people found, best match first, as (id, name). */
    fun people(src: BufferedSource): List<Pair<Long, String>> = results(src) { o -> o.id to o.title }.filter { it.first > 0 && it.second.isNotEmpty() }

    /** One object of a TMDB list (a film, a series, a cast member, a person). */
    private class Item(
        val id: Long, val title: String, val year: Int?, val poster: String?, val kind: Kind?, val character: String?, val profile: String?,
        val originalTitle: String?, val job: String?,
    )

    private fun item(r: JsonReader): Item {
        var id = 0L
        var title = ""
        var original: String? = null
        var date: String? = null
        var poster: String? = null
        var kind: Kind? = null
        var character: String? = null
        var profile: String? = null
        var job: String? = null
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "id" -> id = long(r) ?: 0
                "title", "name" -> { val v = string(r).orEmpty(); title = title.ifEmpty { v } }
                "original_title", "original_name" -> original = string(r)
                "release_date", "first_air_date" -> { val v = string(r); date = date ?: v }
                "poster_path" -> poster = string(r)
                "media_type" -> kind = when (string(r)) { "movie" -> Kind.MOVIE; "tv" -> Kind.TV; else -> null }
                "character" -> character = string(r)
                "profile_path" -> profile = string(r)
                "job" -> job = string(r)
                else -> r.skipValue()
            }
        }
        r.endObject()
        return Item(id, title, date?.take(4)?.toIntOrNull(), poster, kind, character, profile, original, job)
    }

    private fun <T> results(src: BufferedSource, map: (Item) -> T): List<T> {
        val r = reader(src)
        val out = ArrayList<T>()
        if (r.peek() != JsonReader.Token.BEGIN_OBJECT) return out
        r.beginObject()
        while (r.hasNext()) {
            if (r.nextName() == "results" && r.peek() == JsonReader.Token.BEGIN_ARRAY) array(r) { out += map(item(r)) } else r.skipValue()
        }
        r.endObject()
        return out
    }
}

/** MDBList (mdblist.com): one title's scores from several sites. */
object MdbListJson {
    /** Null when the answer holds no scores list (an unknown title, an error). */
    fun ratings(src: BufferedSource): Ratings? {
        val r = reader(src)
        val found = HashMap<String, Double>()
        var listed = false
        r.beginObject()
        while (r.hasNext()) {
            if (r.nextName() != "ratings" || r.peek() != JsonReader.Token.BEGIN_ARRAY) { r.skipValue(); continue }
            listed = true
            array(r) {
                var source: String? = null
                var value: Double? = null
                obj(r) { n -> when (n) { "source" -> { source = string(r); true }; "value" -> { value = string(r)?.toDoubleOrNull(); true }; else -> false } }
                // A site without a score comes as null, 0 or -1.
                value?.takeIf { it > 0 }?.let { v -> source?.let { found[it] = v } }
            }
        }
        r.endObject()
        if (!listed) return null
        fun percent(v: Double) = "${v.roundToInt()}%"
        fun one(v: Double) = String.format(Locale.ROOT, "%.1f", v)
        return Ratings(
            imdb = found["imdb"]?.let(::one),
            rottenTomatoes = found["tomatoes"]?.let(::percent),
            metacritic = found["metacritic"]?.let { it.roundToInt().toString() },
            audience = (found["popcorn"] ?: found["tomatoesaudience"])?.let(::percent),
            // Out of 5 in a single title's answer; a number above that is out of 10.
            letterboxd = found["letterboxd"]?.let { one(if (it > 5) it / 2 else it) },
            trakt = found["trakt"]?.let(::percent),
        )
    }
}

/** OMDb (omdbapi.com): IMDb's rating, Rotten Tomatoes' score and Metacritic's. */
object OmdbJson {
    /** Null when OMDb doesn't know the title; "N/A" counts as missing. */
    fun ratings(src: BufferedSource): Ratings? {
        val r = reader(src)
        var ok = false
        var imdb: String? = null
        var rt: String? = null
        var meta: String? = null
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "Response" -> ok = string(r).equals("True", ignoreCase = true)
                "imdbRating" -> imdb = string(r)?.takeIf { it != "N/A" }
                "Ratings" -> array(r) {
                    var source: String? = null
                    var value: String? = null
                    obj(r) { n -> when (n) { "Source" -> { source = string(r); true }; "Value" -> { value = string(r); true }; else -> false } }
                    if (source == "Rotten Tomatoes") rt = value?.takeIf { it != "N/A" }
                    // "74/100"
                    if (source == "Metacritic") meta = value?.substringBefore('/')?.takeIf { it != "N/A" }
                }
                else -> r.skipValue()
            }
        }
        r.endObject()
        return if (ok) Ratings(imdb, rt, meta) else null
    }
}

/** OpenSubtitles.com REST API v1. */
object OpenSubtitlesJson {
    fun search(src: BufferedSource): List<SubHit> {
        val r = reader(src)
        val out = ArrayList<SubHit>()
        r.beginObject()
        while (r.hasNext()) {
            if (r.nextName() != "data" || r.peek() != JsonReader.Token.BEGIN_ARRAY) { r.skipValue(); continue }
            array(r) {
                var language = ""
                var release = ""
                var downloads = 0
                var hi = false
                var fileId: Long? = null
                obj(r) { n ->
                    if (n != "attributes") return@obj false
                    obj(r) { a ->
                        when (a) {
                            "language" -> language = string(r).orEmpty()
                            "release" -> release = string(r).orEmpty()
                            "download_count" -> downloads = long(r)?.toInt() ?: 0
                            "hearing_impaired" -> hi = string(r) == "true"
                            "files" -> array(r) { obj(r) { f -> if (f == "file_id") { val v = long(r); fileId = fileId ?: v; true } else false } }
                            else -> return@obj false
                        }
                        true
                    }
                    true
                }
                fileId?.let { out += SubHit(it, language, release, downloads, hi) }
            }
        }
        r.endObject()
        return out
    }

    /** The file's link from `/download`; null when the day's downloads are used up (or another refusal). */
    fun downloadLink(src: BufferedSource): String? {
        val r = reader(src)
        var link: String? = null
        r.beginObject()
        while (r.hasNext()) if (r.nextName() == "link") link = string(r) else r.skipValue()
        r.endObject()
        return link
    }
}

internal fun reader(src: BufferedSource) = JsonReader.of(src).apply { isLenient = true }

internal fun string(r: JsonReader): String? = when (r.peek()) {
    JsonReader.Token.STRING, JsonReader.Token.NUMBER -> r.nextString().trim().ifEmpty { null }
    JsonReader.Token.BOOLEAN -> r.nextBoolean().toString()
    else -> { r.skipValue(); null }
}

internal fun long(r: JsonReader): Long? = string(r)?.let { it.toLongOrNull() ?: it.toDoubleOrNull()?.toLong() }

internal inline fun array(r: JsonReader, each: () -> Unit) {
    if (r.peek() != JsonReader.Token.BEGIN_ARRAY) { r.skipValue(); return }
    r.beginArray()
    while (r.hasNext()) if (r.peek() == JsonReader.Token.BEGIN_OBJECT) each() else r.skipValue()
    r.endArray()
}

/** Reads an object; [field] reads the fields it knows (returns true) and the rest are skipped. */
internal inline fun obj(r: JsonReader, field: (String) -> Boolean) {
    if (r.peek() != JsonReader.Token.BEGIN_OBJECT) { r.skipValue(); return }
    r.beginObject()
    while (r.hasNext()) { if (!field(r.nextName())) r.skipValue() }
    r.endObject()
}
