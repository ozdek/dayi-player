package app.dayiplayer.data.db

import androidx.paging.PagingSource
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** A film from an Xtream account's "Movies" (VOD). */
// (playlistId, sortIndex, name, category): a search reads the titles in the provider's order, passes over the others without
// opening them and stops once it has enough.
@Entity(tableName = "movie", primaryKeys = ["playlistId", "streamId"], indices = [Index(value = ["playlistId", "category"]), Index(value = ["playlistId", "sortIndex", "name", "category"])])
data class MovieEntity(
    val playlistId: Long,
    val streamId: Long,
    val name: String,
    val category: String?,
    val poster: String?,
    val rating: String?,
    val extension: String,
    val addedAt: Long?,
    val sortIndex: Int,
    val syncStamp: Long,
)

/**
 * A film's genres ("Drama, Crime"), apart from [MovieEntity] so a playlist update doesn't lose them: most providers
 * give them only film by film. "": asked, the film has none.
 */
@Entity(tableName = "film_genre", primaryKeys = ["playlistId", "streamId"])
data class FilmGenreEntity(val playlistId: Long, val streamId: Long, val genre: String)

/** A series from an Xtream account; its episodes are fetched when it is opened. */
@Entity(tableName = "series", primaryKeys = ["playlistId", "seriesId"], indices = [Index(value = ["playlistId", "category"]), Index(value = ["playlistId", "sortIndex", "name", "category"])])
data class SeriesEntity(
    val playlistId: Long,
    val seriesId: Long,
    val name: String,
    val category: String?,
    val cover: String?,
    val plot: String?,
    val rating: String?,
    val genre: String?,
    val year: String?,
    val sortIndex: Int,
    val syncStamp: Long,
    val backdrop: String? = null,
    /** A YouTube video ID or link. */
    val trailer: String? = null,
    /** When the provider last added episodes, in ms. */
    val lastModified: Long? = null,
    val castNames: String? = null,
    val director: String? = null,
)

/**
 * Where the viewer stopped in a film or an episode ("Continue watching"). [itemKey] is "movie:<streamId>"
 * or "episode:<episodeId>"; [seriesId] is set for episodes.
 */
@Entity(tableName = "watch_progress", primaryKeys = ["playlistId", "itemKey"])
data class WatchProgressEntity(
    val playlistId: Long,
    val itemKey: String,
    val title: String,
    val poster: String?,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    val seriesId: Long? = null,
    @ColumnInfo(defaultValue = "0") val finished: Boolean = false,
)

/**
 * A film or series on the viewer's "My list" ([kind] 0) or among their favorites ([kind] 1). [itemKey]: "movie:<id>" or "series:<id>".
 * Also a hidden group ([kind] 2, "mcat:<group>" / "scat:<group>"), a card taken off Continue watching at [addedAt] ([kind] 3)
 * a group's place in the viewer's order ([kind] 4, the position in [addedAt]), and a title or group for adults ([kind] 5;
 * the row "adult:hidden" of playlist 0 hides them), and the title the viewer matched it with by hand ([kind] 6, its TMDB
 * number in [addedAt]). Kind 5 belongs to the device: not to a profile, a backup or device sync.
 */
@Entity(tableName = "vod_mark", primaryKeys = ["playlistId", "itemKey", "kind"])
data class VodMarkEntity(val playlistId: Long, val itemKey: String, val kind: Int, val addedAt: Long)

/**
 * What Dayi Player remembers per film or series ([titleKey] "movie:<id>" / "series:<id>"; episodes share their series'):
 * sound and subtitle language ("off" = subtitles off), where the intro ends, when its page was last opened (new
 * episodes) and an online subtitle file.
 */
@Entity(tableName = "title_pref", primaryKeys = ["playlistId", "titleKey"])
data class TitlePrefEntity(
    val playlistId: Long,
    val titleKey: String,
    val audioLang: String? = null,
    val textLang: String? = null,
    val introEndMs: Long? = null,
    val seenAt: Long? = null,
    val subtitlePath: String? = null,
    val subtitleOffsetMs: Int? = null,
)

/** Answers of online services (TMDB, OMDb), kept for a while: [kind] says which question, [query] its key. */
@Entity(tableName = "meta_cache", primaryKeys = ["kind", "query"])
data class MetaCacheEntity(val kind: String, val query: String, val json: String, val fetchedAt: Long)

/** [playlists]: the ids of the playlists the group's titles come from, comma separated. */
data class LibraryCategory(val name: String?, val count: Int, val playlists: String? = null)

/** A film's or a series' id, name and group, for the adult marks. */
data class TitleName(val id: Long, val name: String, val category: String?)

/** A group for "Manage groups": also the hidden ones. */
data class LibraryGroup(val name: String?, val count: Int, val hidden: Boolean)

/** A film or series that is listed more than once in the playlists Movies & Series show (4K and normal, or two providers). */
@Entity(tableName = "vod_copy", primaryKeys = ["copySeries", "copyPlaylist", "copyId"], indices = [Index("copySeries", "copyKey")])
data class VodCopyEntity(val copySeries: Boolean, val copyPlaylist: Long, val copyId: Long, val copyKey: String)

/** In a group the viewer hid (vod_mark kind 2), looked up by vod_mark's primary key. */
private const val MOVIE_GROUP_HIDDEN = "EXISTS (SELECT 1 FROM vod_mark k WHERE k.playlistId = movie.playlistId AND k.itemKey = 'mcat:' || IFNULL(movie.category, '') AND k.kind = 2)"
private const val SERIES_GROUP_HIDDEN = "EXISTS (SELECT 1 FROM vod_mark k WHERE k.playlistId = series.playlistId AND k.itemKey = 'scat:' || IFNULL(series.category, '') AND k.kind = 2)"

/** Parental control's "Hide adult films and series" is on (its row: [app.dayiplayer.data.LibraryRepository.ADULT_HIDDEN_KEY]). */
private const val ADULT_HIDDEN_ON = "EXISTS (SELECT 1 FROM vod_mark h WHERE h.playlistId = 0 AND h.itemKey = 'adult:hidden' AND h.kind = 5)"
/** A film for adults, by its own mark or its group's, while they are hidden. */
private const val MOVIE_ADULT = "($ADULT_HIDDEN_ON AND EXISTS (SELECT 1 FROM vod_mark a WHERE a.playlistId = movie.playlistId AND a.kind = 5 AND a.itemKey IN ('movie:' || movie.streamId, 'mcat:' || IFNULL(movie.category, ''))))"
private const val SERIES_ADULT = "($ADULT_HIDDEN_ON AND EXISTS (SELECT 1 FROM vod_mark a WHERE a.playlistId = series.playlistId AND a.kind = 5 AND a.itemKey IN ('series:' || series.seriesId, 'scat:' || IFNULL(series.category, ''))))"
/** A group of films (or series) for adults while they are hidden: for lists of groups, by the group alone. */
private const val MOVIE_GROUP_ADULT = "($ADULT_HIDDEN_ON AND EXISTS (SELECT 1 FROM vod_mark a WHERE a.playlistId = movie.playlistId AND a.kind = 5 AND a.itemKey = 'mcat:' || IFNULL(movie.category, '')))"
private const val SERIES_GROUP_ADULT = "($ADULT_HIDDEN_ON AND EXISTS (SELECT 1 FROM vod_mark a WHERE a.playlistId = series.playlistId AND a.kind = 5 AND a.itemKey = 'scat:' || IFNULL(series.category, '')))"

/** The viewer's place for a group (vod_mark kind 4, the position in addedAt); the others follow in the provider's order. */
private const val MOVIE_GROUP_ORDER = "COALESCE((SELECT k.addedAt FROM vod_mark k WHERE k.playlistId = :playlistId AND k.itemKey = 'mcat:' || IFNULL(category, '') AND k.kind = 4), 1000000000 + MIN(sortIndex))"
/** The same across several playlists: a group of one name takes the first place any of them gives it. */
private const val MOVIE_GROUPS_ORDER = "COALESCE((SELECT MIN(k.addedAt) FROM vod_mark k WHERE k.playlistId IN (:lists) AND k.itemKey = 'mcat:' || IFNULL(category, '') AND k.kind = 4), 1000000000 + MIN(sortIndex))"
private const val SERIES_GROUP_ORDER = "COALESCE((SELECT k.addedAt FROM vod_mark k WHERE k.playlistId = :playlistId AND k.itemKey = 'scat:' || IFNULL(category, '') AND k.kind = 4), 1000000000 + MIN(sortIndex))"
/** The same across several playlists: a group of one name takes the first place any of them gives it. */
private const val SERIES_GROUPS_ORDER = "COALESCE((SELECT MIN(k.addedAt) FROM vod_mark k WHERE k.playlistId IN (:lists) AND k.itemKey = 'scat:' || IFNULL(category, '') AND k.kind = 4), 1000000000 + MIN(sortIndex))"

/** How a Movies & Series grid is ordered. */
object VodSort {
    const val PROVIDER = 0
    const val NEWEST = 1
    const val NAME = 2
    const val RATING = 3
}

/** A film's or series' name and picture, for the logos of 24/7 channels. */
data class TitlePoster(val rid: Long, val playlistId: Long, val name: String, val poster: String)

@Dao
interface VodDao {
    /** Changes whenever films or series are loaded or removed. */
    @Query(
        """SELECT (SELECT COUNT(*) || ':' || IFNULL(MAX(syncStamp), 0) FROM series) || ':' ||
           (SELECT COUNT(*) || ':' || IFNULL(MAX(syncStamp), 0) FROM movie)""",
    )
    fun titlesStamp(): Flow<String>
    @Query("SELECT rowid AS rid, playlistId, name, cover AS poster FROM series WHERE rowid > :after AND cover != '' ORDER BY rowid LIMIT :limit")
    suspend fun seriesPosters(after: Long, limit: Int): List<TitlePoster>
    @Query("SELECT rowid AS rid, playlistId, name, poster FROM movie WHERE rowid > :after AND poster != '' ORDER BY rowid LIMIT :limit")
    suspend fun moviePosters(after: Long, limit: Int): List<TitlePoster>

    @Upsert fun upsertMoviesBlocking(rows: List<MovieEntity>)
    @Upsert fun upsertSeriesBlocking(rows: List<SeriesEntity>)
    @Upsert fun upsertFilmGenresBlocking(rows: List<FilmGenreEntity>)
    @Upsert suspend fun upsertFilmGenres(rows: List<FilmGenreEntity>)
    @Query("DELETE FROM film_genre WHERE playlistId = :playlistId") suspend fun deleteFilmGenres(playlistId: Long)

    /** Films whose genres were never asked, the highest ids (the newest) first, from [before] down. */
    @Query(
        """SELECT streamId FROM movie WHERE playlistId = :playlistId AND streamId < :before AND NOT EXISTS
           (SELECT 1 FROM film_genre g WHERE g.playlistId = movie.playlistId AND g.streamId = movie.streamId) ORDER BY streamId DESC LIMIT :limit""",
    )
    suspend fun filmsWithoutGenre(playlistId: Long, before: Long, limit: Int): List<Long>

    @Query(
        """SELECT g.genre FROM movie JOIN film_genre g ON g.playlistId = movie.playlistId AND g.streamId = movie.streamId
           WHERE movie.playlistId IN (:lists) AND g.genre != '' AND NOT $MOVIE_GROUP_HIDDEN AND NOT $MOVIE_ADULT""",
    )
    fun movieGenreValues(lists: List<Long>): Flow<List<String>>

    @Query("DELETE FROM movie WHERE playlistId = :playlistId AND syncStamp != :keep") fun deleteStaleMoviesBlocking(playlistId: Long, keep: Long): Int
    @Query("DELETE FROM series WHERE playlistId = :playlistId AND syncStamp != :keep") fun deleteStaleSeriesBlocking(playlistId: Long, keep: Long): Int
    @Query("DELETE FROM movie WHERE playlistId = :playlistId") suspend fun deleteMovies(playlistId: Long)
    @Query("DELETE FROM series WHERE playlistId = :playlistId") suspend fun deleteSeries(playlistId: Long)

    @Query("SELECT (SELECT COUNT(*) FROM movie WHERE playlistId = :playlistId) + (SELECT COUNT(*) FROM series WHERE playlistId = :playlistId)")
    fun libraryCount(playlistId: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM series WHERE playlistId = :playlistId")
    fun seriesCount(playlistId: Long): Flow<Int>

    /** Whose films and series Movies & Series show: [activeId]'s when it has some, otherwise the first enabled playlist's that does. */
    @Query(
        """SELECT p.id FROM playlist p WHERE p.enabled = 1 AND (EXISTS (SELECT 1 FROM movie m WHERE m.playlistId = p.id) OR EXISTS (SELECT 1 FROM series s WHERE s.playlistId = p.id))
           ORDER BY p.id = :activeId DESC, p.sortIndex, p.id LIMIT 1""",
    )
    fun libraryPlaylist(activeId: Long): Flow<Long?>

    /** Every enabled playlist that has films or series: the ones the Movies & Series list picker offers. */
    @Query(
        """SELECT p.id FROM playlist p WHERE p.enabled = 1 AND (EXISTS (SELECT 1 FROM movie m WHERE m.playlistId = p.id) OR EXISTS (SELECT 1 FROM series s WHERE s.playlistId = p.id))
           ORDER BY p.sortIndex, p.id""",
    )
    fun libraryPlaylists(): Flow<List<Long>>

    @Query("SELECT category AS name, COUNT(*) AS count, GROUP_CONCAT(DISTINCT playlistId) AS playlists FROM movie WHERE playlistId IN (:lists) AND NOT $MOVIE_GROUP_HIDDEN AND NOT $MOVIE_GROUP_ADULT GROUP BY category ORDER BY $MOVIE_GROUPS_ORDER")
    fun movieCategories(lists: List<Long>): Flow<List<LibraryCategory>>

    @Query("SELECT category AS name, COUNT(*) AS count, GROUP_CONCAT(DISTINCT playlistId) AS playlists FROM series WHERE playlistId IN (:lists) AND NOT $SERIES_GROUP_HIDDEN AND NOT $SERIES_GROUP_ADULT GROUP BY category ORDER BY $SERIES_GROUPS_ORDER")
    fun seriesCategories(lists: List<Long>): Flow<List<LibraryCategory>>

    @Query("SELECT category AS name, COUNT(*) AS count, $MOVIE_GROUP_HIDDEN AS hidden FROM movie WHERE playlistId = :playlistId GROUP BY category ORDER BY $MOVIE_GROUP_ORDER")
    fun movieGroups(playlistId: Long): Flow<List<LibraryGroup>>

    @Query("SELECT category AS name, COUNT(*) AS count, $SERIES_GROUP_HIDDEN AS hidden FROM series WHERE playlistId = :playlistId GROUP BY category ORDER BY $SERIES_GROUP_ORDER")
    fun seriesGroups(playlistId: Long): Flow<List<LibraryGroup>>

    /** Search (the main one): films outside hidden groups whose name matches the GLOB [query] (SearchText.glob). */
    @Query("SELECT * FROM movie WHERE playlistId = :playlistId AND NOT $MOVIE_GROUP_HIDDEN AND NOT $MOVIE_ADULT AND name GLOB :query ORDER BY sortIndex LIMIT :limit")
    suspend fun findMovies(playlistId: Long, query: String, limit: Int = 20): List<MovieEntity>

    @Query("SELECT * FROM series WHERE playlistId = :playlistId AND NOT $SERIES_GROUP_HIDDEN AND NOT $SERIES_ADULT AND name GLOB :query ORDER BY sortIndex LIMIT :limit")
    suspend fun findSeries(playlistId: Long, query: String, limit: Int = 20): List<SeriesEntity>

    /** Series whose name, cast, director, genre or plot matches the GLOB [query]; name matches first. */
    @Query(
        """SELECT * FROM series WHERE playlistId = :playlistId AND NOT $SERIES_GROUP_HIDDEN AND NOT $SERIES_ADULT
           AND (name GLOB :query OR castNames GLOB :query OR director GLOB :query OR genre GLOB :query OR plot GLOB :query)
           ORDER BY (name GLOB :query) DESC, sortIndex LIMIT :limit""",
    )
    suspend fun findSeriesInDetails(playlistId: Long, query: String, limit: Int = 20): List<SeriesEntity>

    /** [all] = every film outside hidden groups, else [category]'s; [query] "" = no filter; [sort] one of [VodSort] (the provider's order otherwise). */
    @Query(
        """SELECT * FROM movie WHERE playlistId IN (:lists) AND (:all OR category IS :category) AND (NOT :all OR NOT $MOVIE_GROUP_HIDDEN) AND NOT $MOVIE_ADULT
           AND (:genre IS NULL OR EXISTS (SELECT 1 FROM film_genre g WHERE g.playlistId = movie.playlistId AND g.streamId = movie.streamId AND g.genre LIKE '%' || :genre || '%'))
           AND (:query = '' OR name GLOB :query)
           ORDER BY CASE WHEN :sort = 1 THEN -IFNULL(addedAt, 0) ELSE 0 END,
                    CASE WHEN :sort = 2 THEN name END COLLATE NOCASE,
                    CASE WHEN :sort = 3 THEN -CAST(IFNULL(rating, 0) AS REAL) ELSE 0 END,
                    sortIndex""",
    )
    fun movies(lists: List<Long>, all: Boolean, category: String?, query: String, sort: Int, genre: String? = null): PagingSource<Int, MovieEntity>

    /** Like [movies]; [genre] null = every genre; "newest" = the most recently updated. */
    @Query(
        """SELECT * FROM series WHERE playlistId IN (:lists) AND (:all OR category IS :category) AND (NOT :all OR NOT $SERIES_GROUP_HIDDEN) AND NOT $SERIES_ADULT
           AND (:query = '' OR name GLOB :query) AND (:genre IS NULL OR genre LIKE '%' || :genre || '%')
           ORDER BY CASE WHEN :sort = 1 THEN -IFNULL(lastModified, 0) ELSE 0 END,
                    CASE WHEN :sort = 2 THEN name END COLLATE NOCASE,
                    CASE WHEN :sort = 3 THEN -CAST(IFNULL(rating, 0) AS REAL) ELSE 0 END,
                    sortIndex""",
    )
    fun series(lists: List<Long>, all: Boolean, category: String?, query: String, sort: Int = VodSort.PROVIDER, genre: String? = null): PagingSource<Int, SeriesEntity>

    @Query("SELECT genre FROM series WHERE playlistId IN (:lists) AND genre IS NOT NULL AND genre != '' AND NOT $SERIES_GROUP_HIDDEN AND NOT $SERIES_ADULT")
    fun seriesGenreValues(lists: List<Long>): Flow<List<String>>

    // --- Movies & Series home rows (each a few titles; a group's row asks only when it comes into view)
    @Query("SELECT * FROM movie WHERE playlistId IN (:lists) AND addedAt IS NOT NULL AND NOT $MOVIE_GROUP_HIDDEN AND NOT $MOVIE_ADULT ORDER BY addedAt DESC LIMIT :limit")
    fun recentMovies(lists: List<Long>, limit: Int): Flow<List<MovieEntity>>
    /** Series the provider updated most recently (its last-modified time), newest first. */
    @Query("SELECT * FROM series WHERE playlistId IN (:lists) AND lastModified IS NOT NULL AND lastModified > 0 AND lastModified >= :since AND NOT $SERIES_GROUP_HIDDEN AND NOT $SERIES_ADULT ORDER BY lastModified DESC LIMIT :limit")
    fun recentSeries(lists: List<Long>, limit: Int, since: Long = 0): Flow<List<SeriesEntity>>
    /** Series with the best provider rating (a rating of 0 or none is left out). */
    @Query("SELECT * FROM series WHERE playlistId IN (:lists) AND CAST(IFNULL(rating, 0) AS REAL) > 0 AND NOT $SERIES_GROUP_HIDDEN AND NOT $SERIES_ADULT ORDER BY CAST(rating AS REAL) DESC, sortIndex LIMIT :limit")
    fun topRatedSeries(lists: List<Long>, limit: Int): Flow<List<SeriesEntity>>
    // "+sortIndex": one group is found by the group's own index, not by walking the whole playlist in order.
    @Query("SELECT * FROM movie WHERE playlistId IN (:lists) AND category IS :category AND NOT $MOVIE_ADULT ORDER BY +sortIndex LIMIT :limit")
    fun moviesIn(lists: List<Long>, category: String?, limit: Int): Flow<List<MovieEntity>>
    @Query("SELECT * FROM series WHERE playlistId IN (:lists) AND category IS :category AND NOT $SERIES_ADULT ORDER BY +sortIndex LIMIT :limit")
    fun seriesIn(lists: List<Long>, category: String?, limit: Int): Flow<List<SeriesEntity>>
    @Query(
        """SELECT movie.* FROM movie JOIN vod_mark k ON k.playlistId = movie.playlistId AND k.itemKey = 'movie:' || movie.streamId
           WHERE movie.playlistId IN (:lists) AND k.kind = :kind AND NOT $MOVIE_ADULT ORDER BY k.addedAt DESC""",
    )
    fun markedMovies(lists: List<Long>, kind: Int): Flow<List<MovieEntity>>
    @Query(
        """SELECT series.* FROM series JOIN vod_mark k ON k.playlistId = series.playlistId AND k.itemKey = 'series:' || series.seriesId
           WHERE series.playlistId IN (:lists) AND k.kind = :kind AND NOT $SERIES_ADULT ORDER BY k.addedAt DESC""",
    )
    fun markedSeries(lists: List<Long>, kind: Int): Flow<List<SeriesEntity>>
    /** Series for the top of the Series tab: with a picture, most recently updated first. */
    @Query("SELECT * FROM series WHERE playlistId IN (:lists) AND backdrop IS NOT NULL AND NOT $SERIES_GROUP_HIDDEN AND NOT $SERIES_ADULT ORDER BY IFNULL(lastModified, 0) DESC, sortIndex LIMIT :limit")
    fun heroSeries(lists: List<Long>, limit: Int): Flow<List<SeriesEntity>>

    @Query("SELECT * FROM movie WHERE playlistId IN (:lists) AND name GLOB :name AND NOT $MOVIE_GROUP_HIDDEN AND NOT $MOVIE_ADULT LIMIT 20")
    suspend fun moviesNamedLike(lists: List<Long>, name: String): List<MovieEntity>
    @Query("SELECT * FROM series WHERE playlistId IN (:lists) AND name GLOB :name AND NOT $SERIES_GROUP_HIDDEN AND NOT $SERIES_ADULT LIMIT 20")
    suspend fun seriesNamedLike(lists: List<Long>, name: String): List<SeriesEntity>

    @Query("SELECT genre FROM film_genre WHERE playlistId = :playlistId AND streamId = :streamId") suspend fun genreOfFilm(playlistId: Long, streamId: Long): String?
    @Query("SELECT * FROM movie WHERE playlistId = :playlistId AND streamId = :streamId") suspend fun movie(playlistId: Long, streamId: Long): MovieEntity?
    /** [movie], unless its group is hidden or it is for adults while those are. */
    @Query("SELECT * FROM movie WHERE playlistId = :playlistId AND streamId = :streamId AND NOT $MOVIE_GROUP_HIDDEN AND NOT $MOVIE_ADULT")
    suspend fun shownMovie(playlistId: Long, streamId: Long): MovieEntity?
    /** [seriesItem], unless its group is hidden or it is for adults while those are. */
    @Query("SELECT * FROM series WHERE playlistId = :playlistId AND seriesId = :seriesId AND NOT $SERIES_GROUP_HIDDEN AND NOT $SERIES_ADULT")
    suspend fun shownSeries(playlistId: Long, seriesId: Long): SeriesEntity?
    @Query("SELECT * FROM series WHERE playlistId = :playlistId AND seriesId = :seriesId") suspend fun seriesItem(playlistId: Long, seriesId: Long): SeriesEntity?

    // --- Watch progress
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveProgress(p: WatchProgressEntity)
    @Query("SELECT * FROM watch_progress WHERE playlistId = :playlistId AND itemKey = :itemKey") suspend fun progress(playlistId: Long, itemKey: String): WatchProgressEntity?
    @Query("SELECT MAX(updatedAt) FROM watch_progress WHERE playlistId = :playlistId AND (itemKey = :itemKey OR seriesId = :seriesId)")
    suspend fun lastWatched(playlistId: Long, itemKey: String, seriesId: Long?): Long?
    @Query("SELECT * FROM watch_progress WHERE playlistId = :playlistId AND itemKey IN (:keys)") fun progressFor(playlistId: Long, keys: List<String>): Flow<List<WatchProgressEntity>>

    /**
     * Started but not finished, newest first; one entry per series: its latest episode, also when finished since
     * [finishedSince] (the card then offers the next one). A card taken off the row (vod_mark kind 3, a series by
     * its key) stays away until watched again.
     */
    @Query(
        """SELECT * FROM watch_progress w WHERE w.playlistId = :playlistId
           AND ((w.finished = 0 AND w.positionMs > 0) OR (w.finished = 1 AND w.seriesId IS NOT NULL AND w.updatedAt >= :finishedSince))
           AND (w.seriesId IS NULL OR w.itemKey = (SELECT w2.itemKey FROM watch_progress w2 WHERE w2.playlistId = w.playlistId AND w2.seriesId = w.seriesId ORDER BY w2.updatedAt DESC LIMIT 1))
           AND NOT EXISTS (SELECT 1 FROM vod_mark k WHERE k.playlistId = w.playlistId AND k.itemKey = IFNULL('series:' || w.seriesId, w.itemKey) AND k.kind = 3 AND k.addedAt >= w.updatedAt)
           ORDER BY w.updatedAt DESC LIMIT 40""",
    )
    fun continueWatching(playlistId: Long, finishedSince: Long): Flow<List<WatchProgressEntity>>

    /** The films and episodes watched that are for adults, while those are hidden (else none); see LibraryRepository.watched. */
    @Query(
        """SELECT w.itemKey FROM watch_progress w JOIN movie ON movie.playlistId = w.playlistId AND movie.streamId = CAST(substr(w.itemKey, 7) AS INTEGER)
           WHERE w.playlistId = :playlistId AND w.seriesId IS NULL AND w.itemKey LIKE 'movie:%' AND $MOVIE_ADULT
           UNION SELECT w.itemKey FROM watch_progress w JOIN series ON series.playlistId = w.playlistId AND series.seriesId = w.seriesId
           WHERE w.playlistId = :playlistId AND $SERIES_ADULT""",
    )
    suspend fun hiddenAdultWatched(playlistId: Long): List<String>

    @Query("DELETE FROM watch_progress WHERE playlistId = :playlistId AND itemKey IN (:keys)") suspend fun deleteProgress(playlistId: Long, keys: List<String>)
    @Query("DELETE FROM watch_progress WHERE playlistId = :playlistId") suspend fun clearProgress(playlistId: Long)
    @Query("SELECT * FROM watch_progress WHERE playlistId = :playlistId AND seriesId = :seriesId ORDER BY updatedAt DESC LIMIT 1")
    suspend fun lastProgressOfSeries(playlistId: Long, seriesId: Long): WatchProgressEntity?

    // --- My list, favorites, per-title memory, online answers
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun addMark(m: VodMarkEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun addMarksBlocking(marks: List<VodMarkEntity>)
    /** The names of a playlist's films (series), some at a time, by id from [after]: big lists don't fit in memory at once. */
    @Query("SELECT streamId AS id, name, category FROM movie WHERE playlistId = :playlistId AND streamId > :after ORDER BY streamId LIMIT :limit")
    fun movieNamesBlocking(playlistId: Long, after: Long, limit: Int): List<TitleName>
    @Query("SELECT seriesId AS id, name, category FROM series WHERE playlistId = :playlistId AND seriesId > :after ORDER BY seriesId LIMIT :limit")
    fun seriesNamesBlocking(playlistId: Long, after: Long, limit: Int): List<TitleName>
    /** Forgets the adult marks (kind 5) of a playlist's titles ([title] "movie:" / "series:") and groups ([group] "mcat:" / "scat:"). */
    @Query("DELETE FROM vod_mark WHERE playlistId = :playlistId AND kind = 5 AND (itemKey LIKE :title || '%' OR itemKey LIKE :group || '%')")
    fun clearAdultBlocking(playlistId: Long, title: String, group: String)
    /** Whether the lists hide what is for adults now. */
    @Query("SELECT COUNT(*) > 0 FROM vod_mark WHERE playlistId = 0 AND itemKey = 'adult:hidden' AND kind = 5") fun adultHidden(): Flow<Boolean>
    @Query("DELETE FROM vod_mark WHERE playlistId = :playlistId AND itemKey = :itemKey AND kind = :kind") suspend fun removeMark(playlistId: Long, itemKey: String, kind: Int)
    @Query("DELETE FROM vod_mark WHERE playlistId = :playlistId AND kind = :kind AND itemKey LIKE :prefix || '%'") suspend fun removeMarks(playlistId: Long, kind: Int, prefix: String)
    @Query("SELECT COUNT(*) > 0 FROM vod_mark WHERE playlistId = :playlistId AND itemKey = :itemKey AND kind = :kind") fun isMarked(playlistId: Long, itemKey: String, kind: Int): Flow<Boolean>
    /** The TMDB number the viewer matched a title with by hand (kind 6). */
    @Query("SELECT addedAt FROM vod_mark WHERE playlistId = :playlistId AND itemKey = :itemKey AND kind = 6") fun match(playlistId: Long, itemKey: String): Flow<Long?>
    @Query("SELECT * FROM vod_mark WHERE playlistId = :playlistId AND kind = :kind ORDER BY addedAt DESC") fun marks(playlistId: Long, kind: Int): Flow<List<VodMarkEntity>>
    @Query("SELECT * FROM title_pref WHERE playlistId = :playlistId AND titleKey = :titleKey") suspend fun pref(playlistId: Long, titleKey: String): TitlePrefEntity?
    @Query("SELECT * FROM title_pref WHERE playlistId = :playlistId") fun prefs(playlistId: Long): Flow<List<TitlePrefEntity>>
    @Upsert suspend fun savePref(p: TitlePrefEntity)

    /** Series the viewer watches whose provider added episodes after they last watched or opened them. */
    @Query(
        """SELECT s.seriesId FROM series s
           JOIN (SELECT seriesId, MAX(updatedAt) AS at FROM watch_progress WHERE playlistId = :playlistId AND seriesId IS NOT NULL GROUP BY seriesId) w
             ON w.seriesId = s.seriesId
           LEFT JOIN title_pref t ON t.playlistId = s.playlistId AND t.titleKey = 'series:' || s.seriesId
           WHERE s.playlistId = :playlistId AND s.lastModified IS NOT NULL AND s.lastModified > MAX(w.at, IFNULL(t.seenAt, 0))""",
    )
    fun seriesWithNewEpisodes(playlistId: Long): Flow<List<Long>>
    @Query("DELETE FROM vod_mark WHERE playlistId = :playlistId") suspend fun clearMarks(playlistId: Long)
    @Query("DELETE FROM title_pref WHERE playlistId = :playlistId") suspend fun clearPrefs(playlistId: Long)
    @Query("SELECT * FROM meta_cache WHERE kind = :kind AND query = :query") suspend fun cached(kind: String, query: String): MetaCacheEntity?
    @Upsert suspend fun cache(e: MetaCacheEntity)
    @Query("DELETE FROM meta_cache WHERE kind = :kind AND query LIKE :prefix || '%'") suspend fun uncache(kind: String, prefix: String)
    @Query("DELETE FROM meta_cache WHERE kind = :kind AND query NOT IN (SELECT query FROM meta_cache WHERE kind = :kind ORDER BY fetchedAt DESC LIMIT :keep)")
    suspend fun keepNewest(kind: String, keep: Int)
    /** Film details kept before [before], but not those of films on My list (vod_mark kind 0), which stay. */
    @Query(
        """DELETE FROM meta_cache WHERE kind = 'xtream_vod_info' AND fetchedAt < :before AND NOT EXISTS
           (SELECT 1 FROM vod_mark k WHERE k.kind = 0 AND k.playlistId || '|' || substr(k.itemKey, 7) = meta_cache.query AND k.itemKey LIKE 'movie:%')""",
    )
    suspend fun dropOldFilmDetails(before: Long)

    /** Like [movies], with copies of one title as one card. */
    @Query(
        """SELECT movie.* FROM movie LEFT JOIN vod_copy c ON c.copySeries = 0 AND c.copyPlaylist = movie.playlistId AND c.copyId = movie.streamId
           WHERE movie.playlistId IN (:lists) AND (:all OR category IS :category) AND (NOT :all OR NOT $MOVIE_GROUP_HIDDEN) AND NOT $MOVIE_ADULT
           AND (:query = '' OR name GLOB :query) AND (:genre IS NULL OR EXISTS (SELECT 1 FROM film_genre g WHERE g.playlistId = movie.playlistId AND g.streamId = movie.streamId AND g.genre LIKE '%' || :genre || '%'))
           GROUP BY IFNULL(c.copyKey, movie.playlistId || ':' || movie.streamId)
           ORDER BY CASE WHEN :sort = 1 THEN -IFNULL(MAX(addedAt), 0) ELSE 0 END,
                    CASE WHEN :sort = 2 THEN name END COLLATE NOCASE,
                    CASE WHEN :sort = 3 THEN -CAST(IFNULL(rating, 0) AS REAL) ELSE 0 END,
                    MIN(sortIndex)""",
    )
    fun moviesMerged(lists: List<Long>, all: Boolean, category: String?, query: String, sort: Int, genre: String? = null): PagingSource<Int, MovieEntity>

    /** The copies of one title in [lists], itself among them; empty when it has no other. */
    @Query(
        """SELECT movie.* FROM vod_copy a JOIN vod_copy b ON b.copySeries = a.copySeries AND b.copyKey = a.copyKey
           JOIN movie ON movie.playlistId = b.copyPlaylist AND movie.streamId = b.copyId
           WHERE a.copySeries = 0 AND a.copyPlaylist = :playlistId AND a.copyId = :id AND movie.playlistId IN (:lists)
           AND NOT $MOVIE_GROUP_HIDDEN AND NOT $MOVIE_ADULT""",
    )
    suspend fun movieCopies(playlistId: Long, id: Long, lists: List<Long>): List<MovieEntity>

    /** Like [series], with copies of one title as one card. */
    @Query(
        """SELECT series.* FROM series LEFT JOIN vod_copy c ON c.copySeries = 1 AND c.copyPlaylist = series.playlistId AND c.copyId = series.seriesId
           WHERE series.playlistId IN (:lists) AND (:all OR category IS :category) AND (NOT :all OR NOT $SERIES_GROUP_HIDDEN) AND NOT $SERIES_ADULT
           AND (:query = '' OR name GLOB :query) AND (:genre IS NULL OR genre LIKE '%' || :genre || '%')
           GROUP BY IFNULL(c.copyKey, series.playlistId || ':' || series.seriesId)
           ORDER BY CASE WHEN :sort = 1 THEN -IFNULL(MAX(lastModified), 0) ELSE 0 END,
                    CASE WHEN :sort = 2 THEN name END COLLATE NOCASE,
                    CASE WHEN :sort = 3 THEN -CAST(IFNULL(rating, 0) AS REAL) ELSE 0 END,
                    MIN(sortIndex)""",
    )
    fun seriesMerged(lists: List<Long>, all: Boolean, category: String?, query: String, sort: Int, genre: String? = null): PagingSource<Int, SeriesEntity>

    /** The copies of one title in [lists], itself among them; empty when it has no other. */
    @Query(
        """SELECT series.* FROM vod_copy a JOIN vod_copy b ON b.copySeries = a.copySeries AND b.copyKey = a.copyKey
           JOIN series ON series.playlistId = b.copyPlaylist AND series.seriesId = b.copyId
           WHERE a.copySeries = 1 AND a.copyPlaylist = :playlistId AND a.copyId = :id AND series.playlistId IN (:lists)
           AND NOT $SERIES_GROUP_HIDDEN AND NOT $SERIES_ADULT""",
    )
    suspend fun seriesCopies(playlistId: Long, id: Long, lists: List<Long>): List<SeriesEntity>

    @Query("SELECT * FROM vod_copy") fun copies(): Flow<List<VodCopyEntity>>
    @Query("DELETE FROM vod_copy") suspend fun clearCopies()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun addCopies(rows: List<VodCopyEntity>)

    // One playlist's, for what never looks further.
    fun movieGenreValues(playlistId: Long): Flow<List<String>> = movieGenreValues(listOf(playlistId))
    fun movieCategories(playlistId: Long): Flow<List<LibraryCategory>> = movieCategories(listOf(playlistId))
    fun seriesCategories(playlistId: Long): Flow<List<LibraryCategory>> = seriesCategories(listOf(playlistId))
    fun movies(playlistId: Long, all: Boolean, category: String?, query: String, sort: Int, genre: String? = null): PagingSource<Int, MovieEntity> = movies(listOf(playlistId), all, category, query, sort, genre)
    fun series(playlistId: Long, all: Boolean, category: String?, query: String, sort: Int = VodSort.PROVIDER, genre: String? = null): PagingSource<Int, SeriesEntity> = series(listOf(playlistId), all, category, query, sort, genre)
    fun seriesGenreValues(playlistId: Long): Flow<List<String>> = seriesGenreValues(listOf(playlistId))
    fun recentMovies(playlistId: Long, limit: Int): Flow<List<MovieEntity>> = recentMovies(listOf(playlistId), limit)
    fun recentSeries(playlistId: Long, limit: Int, since: Long = 0): Flow<List<SeriesEntity>> = recentSeries(listOf(playlistId), limit, since)
    fun topRatedSeries(playlistId: Long, limit: Int): Flow<List<SeriesEntity>> = topRatedSeries(listOf(playlistId), limit)
    fun moviesIn(playlistId: Long, category: String?, limit: Int): Flow<List<MovieEntity>> = moviesIn(listOf(playlistId), category, limit)
    fun seriesIn(playlistId: Long, category: String?, limit: Int): Flow<List<SeriesEntity>> = seriesIn(listOf(playlistId), category, limit)
    fun markedMovies(playlistId: Long, kind: Int): Flow<List<MovieEntity>> = markedMovies(listOf(playlistId), kind)
    fun markedSeries(playlistId: Long, kind: Int): Flow<List<SeriesEntity>> = markedSeries(listOf(playlistId), kind)
    fun heroSeries(playlistId: Long, limit: Int): Flow<List<SeriesEntity>> = heroSeries(listOf(playlistId), limit)
    suspend fun moviesNamedLike(playlistId: Long, name: String): List<MovieEntity> = moviesNamedLike(listOf(playlistId), name)
    suspend fun seriesNamedLike(playlistId: Long, name: String): List<SeriesEntity> = seriesNamedLike(listOf(playlistId), name)

}
