package app.dayiplayer.data.record

import android.content.Context
import app.dayiplayer.DayiPlayerApp
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.ChannelRepository
import app.dayiplayer.data.Parental
import app.dayiplayer.data.ProgrammeHit
import app.dayiplayer.data.SearchText
import app.dayiplayer.data.db.RecordingEntity
import app.dayiplayer.data.db.RecordingStatus
import app.dayiplayer.data.db.accountKey
import app.dayiplayer.data.db.chunkedIn
import kotlin.math.abs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Record by keyword (an imd-tv idea): every programme with the words in its title, whatever channel shows it. The words
 * live in [AppSettings.recordKeywords]; [SeriesRecordings.bookDue] books them after the series, as single recordings.
 */
object KeywordRecordings {
    /** One letter would match half the guide; two ("F1", "UN") are a whole word ([matches]). */
    private const val MIN_LETTERS = 2

    /** Without the provider's own limit: this many recordings at once, so a busy evening can't take every connection. */
    private const val AT_ONCE = 2

    /** The same programme on two channels: guides give its start a few minutes apart. */
    private const val SAME_START_MS = 10 * 60_000L

    private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")
    private fun words(s: String) = SearchText.fold(s).split(NON_WORD).filter { it.isNotEmpty() }

    /** What is kept of the words typed; null when they are too short. */
    fun clean(typed: String): String? = typed.trim().replace(Regex("\\s+"), " ").takeIf { t -> t.count(Char::isLetterOrDigit) >= MIN_LETTERS }

    /**
     * Every word of [keyword] starts a word of [title], whatever its case and accents: "galatasaray" finds "Galatasaray'ın maçı".
     * Words of up to three letters are whole words: "F1" must not find "F16". Chinese, Japanese and Korean run words together: found anywhere.
     */
    fun matches(keyword: String, title: String): Boolean {
        val wanted = words(keyword)
        val tokens = words(title)
        val folded = SearchText.fold(title)
        return wanted.isNotEmpty() && wanted.all { w ->
            if (ChannelRepository.containsPattern(w) != null) w in folded
            else tokens.any { if (w.length <= 3) it == w else it.startsWith(w) }
        }
    }

    /**
     * What to book of [hits], which come best channel first: each programme once, on its first channel. Not what is booked already
     * on any channel (a cancelled one stays cancelled), nor an episode recorded before, nor more at once than [limitOf] the playlist's account ([accountOf]).
     */
    suspend fun toBook(
        hits: List<ProgrammeHit>, existing: List<RecordingEntity>, now: Long, lateMs: Long = 0,
        accountOf: (Long) -> String = { it.toString() }, limitOf: suspend (Long) -> Int = { AT_ONCE },
    ): List<ProgrammeHit> {
        fun name(h: ProgrammeHit) = SearchText.fold(SeriesRecordings.named(h.programme))
        val kept = existing.filter { it.status != RecordingStatus.CANCELLED && it.status != RecordingStatus.FAILED }.mapTo(HashSet()) { SearchText.fold(it.title) }
        val active = existing.filter { it.status == RecordingStatus.SCHEDULED || it.status == RecordingStatus.RECORDING }
        val picked = ArrayList<ProgrammeHit>()
        for (h in hits.sortedBy { it.programme.startMs }) { // stable: the best channel stays first
            val p = h.programme
            if (p.startMs <= now) continue
            val names = setOf(name(h), SearchText.fold(p.title))
            val booked = existing.any { r ->
                abs(r.startMs - p.startMs) < SAME_START_MS && SearchText.fold(r.title) in names ||
                    r.playlistId == h.channel.playlistId && r.stableKey == h.channel.stableKey && abs(r.startMs - p.startMs) < 60_000
            } || picked.any { abs(it.programme.startMs - p.startMs) < SAME_START_MS && name(it) == name(h) }
            if (booked) continue
            if (SeriesRecordings.episodeOf(p) != null && (name(h) in kept || picked.any { name(it) == name(h) })) continue
            val account = accountOf(h.channel.playlistId)
            val sameTime = active.count { accountOf(it.playlistId) == account && it.startMs < p.stopMs && it.stopMs - lateMs > p.startMs } +
                picked.count { accountOf(it.channel.playlistId) == account && it.programme.startMs < p.stopMs && it.programme.stopMs > p.startMs }
            if (sameTime > 0 && sameTime >= limitOf(h.channel.playlistId)) continue
            picked += h
        }
        return picked
    }

    /** What [keywords] would book now: the next two days, on the visible, unlocked channels of every playlist that is on; favourites first, then the playlist in use. */
    suspend fun find(context: Context, s: AppSettings, keywords: Collection<String>, now: Long = System.currentTimeMillis()): List<ProgrammeHit> {
        val graph = (context.applicationContext as DayiPlayerApp).graph
        val db = graph.db
        val playlists = db.playlists().all().filter { it.enabled }.sortedBy { it.id != s.activePlaylistId }
        if (playlists.isEmpty()) return emptyList()
        val programmes = keywords.flatMap { k ->
            // The guide is asked for the longest word only; the rest is looked at here.
            val longest = k.split(NON_WORD).maxByOrNull { it.length }?.takeIf { it.isNotEmpty() } ?: return@flatMap emptyList()
            db.epg().searchProgrammes(playlists.map { it.id }, SearchText.glob(longest), now, now + SeriesRecordings.AHEAD_MS, now, limit = 2000).filter { it.startMs > now && matches(k, it.title) }
        }.distinctBy { it.epgRef to it.startMs }
        if (programmes.isEmpty()) return emptyList()
        val refs = programmes.map { it.epgRef }.distinct()
        val channels = playlists.flatMap { p ->
            val favorites = db.favorites().observeKeys(p.id).first().toSet()
            chunkedIn(refs) { db.channels().byEpgRefs(p.id, it) }.filterNot { Parental.locked(s, it) }.map { it to (it.stableKey in favorites) }
        }.sortedByDescending { it.second }.map { it.first }
        val byRef = programmes.groupBy { it.epgRef }
        val hits = channels.flatMap { c -> byRef[c.epgRef].orEmpty().map { ProgrammeHit(it, c) } }
        val accounts = playlists.associate { it.id to it.accountKey }
        val limits = HashMap<Long, Int>()
        return toBook(hits, db.recordings().ofChannels(), now, Recordings.lateMs(s), { accounts[it] ?: it.toString() }) { id ->
            limits.getOrPut(id) { runCatching { withTimeoutOrNull(8_000) { graph.playlists.xtreamAccount(id) } }.getOrNull()?.maxConnections?.takeIf { it > 0 } ?: AT_ONCE }
        }
    }

    /** Called by [SeriesRecordings.bookDue], one pass at a time. */
    internal suspend fun book(context: Context, s: AppSettings, now: Long) {
        if (s.recordKeywords.isEmpty()) return
        for (h in find(context, s, s.recordKeywords, now)) {
            Recordings.schedule(context, h.channel, SeriesRecordings.named(h.programme), h.programme.startMs, h.programme.stopMs + Recordings.lateMs(s))
        }
    }
}
