package app.dayiplayer.data

import androidx.sqlite.db.SimpleSQLiteQuery
import app.dayiplayer.core.match.ChannelCountry
import app.dayiplayer.core.match.GameMatcher
import app.dayiplayer.core.match.NameNormalizer
import app.dayiplayer.core.match.QualityTag
import app.dayiplayer.core.match.Seen
import app.dayiplayer.core.match.SportsDetector
import app.dayiplayer.core.sports.EspnDays
import app.dayiplayer.core.sports.EspnJson
import app.dayiplayer.core.sports.EuroLeague
import app.dayiplayer.core.sports.Game
import app.dayiplayer.core.sports.GameState
import app.dayiplayer.core.sports.League
import app.dayiplayer.core.sports.Leagues
import app.dayiplayer.core.sports.Networks
import app.dayiplayer.core.sports.RaceCalendar
import app.dayiplayer.core.sports.Side
import app.dayiplayer.core.sports.Team
import app.dayiplayer.core.sports.TeamLists
import app.dayiplayer.core.sports.TeamSeason
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.ProgrammeEntity
import app.dayiplayer.data.db.DayiPlayerDatabase
import app.dayiplayer.data.db.chunkedIn
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * The playlists Sports looks in: [chosen] (Settings → Sports → Look for games in) while it is there and on, else every one
 * that is on, [active] first.
 */
internal suspend fun sportsPlaylists(db: DayiPlayerDatabase, chosen: Long?, active: Long): List<Long> {
    val on = db.playlists().all().filter { it.enabled }.map { it.id }
    if (chosen != null && chosen in on) return listOf(chosen)
    return (listOf(active).filter { it in on } + (on - active)).ifEmpty { listOf(active) }
}

/** Where ESPN's public scoreboards live, and the team lists shipped instead of asking it (tests replace both). */
object SportsEndpoints {
    @Volatile var espn = "https://site.api.espn.com/apis/site/v2/sports"
    /** League tables live beside the scoreboards, under another path. */
    @Volatile var standings = "https://site.api.espn.com/apis/v2/sports"
    @Volatile var cricket = "https://site.web.api.espn.com/apis/site/v2/sports/cricket/scorepanel"
    /** The motor racing calendars ([RaceCalendar]). */
    @Volatile var calendar = "https://raw.githubusercontent.com/sportstimes/f1/main/_db"
    /** The EuroLeague's own API ([EuroLeague]). */
    @Volatile var euroleague = "https://api-live.euroleague.net/v2/competitions/E/seasons"
    @Volatile var teams: (league: String) -> List<Team> = TeamLists::of
}

/** The board's day tabs. */
enum class SportsDay(val offset: Int, override val english: String) : Labelled {
    YESTERDAY(-1, "Yesterday"), TODAY(0, "Today"), TOMORROW(1, "Tomorrow"),
}

/** Why a channel is suggested: the viewer's pick, the guide then, its name, a side's own channel, a broadcaster the feed lists. */
enum class Why { PICKED, GUIDE, NAMED, TEAM, NETWORK }

/** Why a game has no channel: no guide programme for it then, only channels the viewer hid, no channel for its broadcasters. */
enum class NoChannel { NO_GUIDE, HIDDEN, NO_BROADCASTER, LOOKING }

/** A channel for a game, SHOWING IT ([Seen.SURE]) or MAYBE, the guide programme that says so (none for a channel's own name), and [why]. */
data class GameChannel(val channel: ChannelEntity, val seen: Seen, val programme: ProgrammeEntity?, val why: Why = Why.GUIDE, val network: String? = null)

/**
 * A card: [channels] best first (12 at most, then other copies of those), [followed] the ids of its sides the viewer follows,
 * [dayMs] a time on its local day (a game with no set time is on its US-Eastern date), [noChannel] why none was found.
 */
data class BoardGame(
    val game: Game, val league: League, val channels: List<GameChannel>, val followed: Set<String>, val dayMs: Long, val noChannel: NoChannel? = null,
)

/**
 * One day: My teams (their games from yesterday to tomorrow), then a row per picked league with games, live leagues
 * first. [failed]: a league's day couldn't be updated and shows its last games; [seenProgrammes]: guide programmes
 * shown as SHOWING IT, which the guide's own rows leave out.
 */
data class SportsBoard(
    val mine: List<BoardGame>, val leagues: List<Pair<League, List<BoardGame>>>, val failed: Boolean, val seenProgrammes: Set<Long>,
    /** Why, when [failed]. */
    val problem: Throwable? = null,
    /** Some leagues are still being asked ([SportsScores.boards]): more games may come. */
    val loading: Boolean = false,
)

/** One day of the schedule page ([offset] days from today); [loaded] false while some of its leagues are still being asked. */
data class ScheduleDay(val offset: Int, val dayMs: Long, val leagues: List<Pair<League, List<BoardGame>>>, val loaded: Boolean)

/**
 * Settings → Sports → Only games my channels show: games looked for and found on no channel of the viewer's go; results
 * stay, and so do games not looked for yet (more than two days ahead, or still being looked up).
 */
private fun BoardGame.onMyChannels() = channels.isNotEmpty() || game.state == GameState.POST || noChannel == null || noChannel == NoChannel.LOOKING

private fun List<Pair<League, List<BoardGame>>>.onMyChannels() = map { (l, games) -> l to games.filter { it.onMyChannels() } }.filter { it.second.isNotEmpty() }

fun SportsBoard.withChannelsOnly(): SportsBoard = copy(mine = mine.filter { it.onMyChannels() }, leagues = leagues.onMyChannels())

fun SportsSchedule.withChannelsOnly(): SportsSchedule = copy(days = days.map { it.copy(leagues = it.leagues.onMyChannels()) })

/** A race series, fight cards or a tournament with nothing on in the schedule's days; [next] null until known, or when none is planned. */
data class QuietLeague(val league: League, val next: Game?)

/** The schedule page: yesterday to six days ahead. [failed]: something couldn't be updated and shows what it had. */
data class SportsSchedule(
    val days: List<ScheduleDay>, val failed: Boolean, val problem: Throwable? = null,
    /** The leagues picked, with games or not. */
    val picked: List<League> = emptyList(),
    val quiet: List<QuietLeague> = emptyList(),
)

data class FollowedTeam(val league: String, val teamId: String, val name: String) {
    /** As [AppSettings.sportsTeams] keeps it. */
    val stored: String get() = listOf(league, teamId, name).joinToString("\u001F")

    /** A club is the same team in every football competition. */
    fun isSameTeam(other: FollowedTeam): Boolean = teamId == other.teamId && Leagues.family(league) == Leagues.family(other.league)
}

/** A team found for following: [team] as it is stored, [other] the further ways its name is written. */
data class ListedTeam(val team: FollowedTeam, val other: List<String>) {
    private val haystack = plain((listOf(team.name) + other).joinToString(" "))

    /** Every word of [query] is in one of the names, whatever the case or accents. */
    fun matches(query: String): Boolean = plain(query).split(' ').filter { it.isNotEmpty() }.let { words -> words.isNotEmpty() && words.all { it in haystack } }

    private companion object {
        val MARKS = Regex("\\p{Mn}+")
        fun plain(s: String) = SearchText.fold(java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(MARKS, ""))
    }
}

/**
 * Scores and fixtures of the viewer's leagues from ESPN's public scoreboards, matched to the playlist's channels.
 * Off by default: until Settings → Sports turns it on nothing at all is sent. Asked only while Sports is on screen
 * (the screen calls [board]) and once after the app starts ([warm]); answers stay in memory, per league and US-Eastern day, until stale (see [ttl]).
 */
class SportsScores(
    private val db: DayiPlayerDatabase,
    http: OkHttpClient,
    private val settings: SettingsStore,
    private val guideVersion: suspend () -> Long,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> TimeZone = TimeZone::getDefault,
    private val country: () -> String = { Locale.getDefault().country },
) {
    // An unreachable ESPN must not keep Sports on "Loading…" for long.
    private val http = http.newBuilder().callTimeout(10, TimeUnit.SECONDS).build()

    private class Fetched(val atMs: Long, val games: List<Game>, val error: Throwable?) {
        val ok get() = error == null
    }
    /** [key] is the [matchKey] it was looked up for. */
    private class Matched(val atMs: Long, val channels: List<GameChannel>, val none: NoChannel?, val key: List<Any> = emptyList())

    /** By "league|yyyyMMdd". */
    private val fetched = ConcurrentHashMap<String, Fetched>()
    /** By "gameId|state"; each holds what it was looked up for. */
    private val matched = ConcurrentHashMap<String, Matched>()
    /** Each league's teams, once read or asked for. */
    private val teamLists = ConcurrentHashMap<String, List<ListedTeam>>()
    /** By season: the EuroLeague's games with their rounds, as last told (its table and team seasons come from them). */
    private val euroleague = ConcurrentHashMap<String, List<EuroLeague.Played>>()
    /** Each league's table, kept 15 minutes. */
    private val tables = ConcurrentHashMap<String, Pair<Long, Standings>>()

    /** By league: why its teams couldn't be had the last time. */
    private val teamErrors = ConcurrentHashMap<String, Throwable>()
    // One look through the guide at a time. Never held while ESPN is asked: a screen would wait for another's requests.
    private val lock = Mutex()
    /** By "league|date": held while it is asked, so two screens never ask for the same one. */
    private val asking = ConcurrentHashMap<String, Mutex>()

    /** The board for [day], or null while scores are off (then nothing is asked). Without [playlistId] no channels are looked up. */
    suspend fun board(playlistId: Long?, day: SportsDay): SportsBoard? = withContext(Dispatchers.IO) {
        val s = settings.settings.first()
        if (!s.sportsScores) return@withContext null
        val now = clock()
        refresh(boardKeys(s, day, now), now)
        build(s, playlistsToLookIn(s, playlistId), day, now, loading = false, look = true)
    }

    /**
     * [board] as it comes in: the games known already at once, then those of each league as it answers, and only then their
     * channels (a big guide takes seconds to look through). Null while scores are off.
     */
    fun boards(playlistId: Long?, day: SportsDay): Flow<SportsBoard?> = flow {
        val s = settings.settings.first()
        if (!s.sportsScores) {
            emit(null)
            return@flow
        }
        val pids = playlistsToLookIn(s, playlistId)
        val now = clock()
        refreshing(boardKeys(s, day, now), now) { asked -> emit(build(s, pids, day, now, loading = !asked, look = false)) }
        if (pids.isNotEmpty()) emit(build(s, pids, day, now, loading = false, look = true))
    }.flowOn(Dispatchers.IO)

    /** The playlists to look in ([sportsPlaylists]); none without an active one. */
    private suspend fun playlistsToLookIn(s: AppSettings, playlistId: Long?): List<Long> =
        playlistId?.let { sportsPlaylists(db, s.sports.playlistId, it) }.orEmpty()

    /**
     * Once after the app starts: the schedule asked and its channels looked up, so Sports opens with them ready instead
     * of after a wait. Nothing while scores are off.
     */
    suspend fun warm(playlistId: Long) {
        if (settings.settings.first().sportsScores) schedule(playlistId).collect {}
    }

    /**
     * The picked leagues' games (of another competition a followed team plays in, only the team's), yesterday to six days
     * ahead, told as they come in: today first. Null while scores are off. [again]: ask ESPN even for what is still fresh.
     * Football, races, fights and golf are asked a month at a time (a month is small), the others a day at a time (an NBA
     * month is several MB).
     */
    fun schedule(playlistId: Long?, again: Boolean = false): Flow<SportsSchedule?> = flow {
        val s = settings.settings.first()
        if (!s.sportsScores) {
            emit(null)
            return@flow
        }
        val shownFor = scheduleKey(s, playlistId)
        suspend fun tell(schedule: SportsSchedule) {
            lastSchedule = shownFor to schedule
            emit(schedule)
        }
        val pids = playlistsToLookIn(s, playlistId)
        val now = clock()
        val tz = zone()
        val picked = orderedLeagues(s, country())
        val follows = followed(s)
        val leagues = (picked + followLeagues(follows).mapNotNull(Leagues::byId)).distinctBy { it.id }
        val pickedIds = picked.mapTo(HashSet()) { it.id }
        val starts = (SCHEDULE_DAYS.first..SCHEDULE_DAYS.last + 1).map { midnight(now, tz, it) }
        val dates = SCHEDULE_DAYS.indices().associateWith { EspnDays.covering(starts[it], starts[it + 1]) }
        fun keys(league: String, days: List<String>) =
            days.map { if (league.substringBefore('/') in BY_MONTH && !RaceCalendar.has(league)) "$league|${it.take(6)}" else key(league, it) }.distinct()
        // Today, then what is coming, then yesterday.
        val order = dates.keys.sortedBy { (it + SCHEDULE_DAYS.first).let { offset -> if (offset < 0) Int.MAX_VALUE else offset } }
        val all = order.flatMap { i -> leagues.flatMap { keys(it.id, dates.getValue(i)) } }.distinct()
        if (again) all.forEach { k -> fetched[k]?.let { fetched[k] = Fetched(0, it.games, it.error) } }

        val local = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = tz }
        fun dayOf(g: Game) = if (g.timeValid && !g.allDay) local.format(Date(g.startMs)) else EspnDays.covering(g.startMs, g.startMs + 1).first()
        val followedIds = follows.mapTo(HashSet()) { Leagues.family(it.league) to it.teamId }
        fun followedIn(g: Game) = listOfNotNull(g.home?.id, g.away?.id).filterTo(LinkedHashSet()) { (Leagues.family(g.league) to it) in followedIds }
        val allDates = dates.values.flatten().distinct()

        suspend fun snapshot(finished: Boolean, look: Boolean = false): SportsSchedule {
            val byLeague = leagues.map { l ->
                l to games(keys(l.id, allDates), now)
                    .filter { l.id in pickedIds || followedIn(it).isNotEmpty() }
            }
            val days = SCHEDULE_DAYS.mapIndexed { i, offset ->
                val date = local.format(Date(starts[i]))
                Triple(
                    offset,
                    byLeague.mapNotNull { (l, games) ->
                        games.filter { dayOf(it) == date || (offset == 0 && it.state == GameState.LIVE) }.sortedWith(ORDER).takeIf { it.isNotEmpty() }?.let { l to it }
                    },
                    finished || leagues.all { l -> keys(l.id, dates.getValue(i)).all { fetched[it] != null } },
                )
            }
            val shown = days.flatMap { d -> d.second.flatMap { it.second } }.distinctBy { it.id }
            val channels = if (pids.isEmpty()) emptyMap() else channels(pids, shown.filter { g -> matchable(g, now) }, now, s, look)
            val picks = HashMap<String, List<GameChannel>>()
            if (pids.isNotEmpty()) for (g in shown) if (g.state != GameState.POST) withPick(s, g, channels[g.id]?.channels.orEmpty())?.let { picks[g.id] = it }
            return SportsSchedule(
                days.mapIndexed { i, (offset, rows, loaded) ->
                    ScheduleDay(
                        offset, starts[i] + 12 * HOUR,
                        rows.map { (l, games) ->
                            l to games.map { g ->
                                val found = channels[g.id]
                                val list = picks[g.id] ?: found?.channels.orEmpty()
                                BoardGame(g, league(g), list, followedIn(g), local.parse(dayOf(g))!!.time + 12 * HOUR, found?.none?.takeIf { list.isEmpty() })
                            }
                        },
                        loaded,
                    )
                },
                failed = all.any { fetched[it]?.error != null },
                problem = all.firstNotNullOfOrNull { fetched[it]?.error },
                picked = picked,
                quiet = if (!finished) emptyList() else picked.filter { l -> l.event && days.none { d -> d.second.any { it.first.id == l.id } } }
                    .map { QuietLeague(it, next(it.id, starts.last(), tz)) },
            )
        }

        refreshing(all, now) { asked -> tell(snapshot(asked)) }
        // A season that is over (or not begun): when does it go on? This year's list first, then next year's.
        for (y in years(starts.last(), tz)) {
            val without = snapshot(true).quiet.filter { it.next == null }.map { "${it.league.id}|$y" }
            if (without.isEmpty()) break
            refresh(without, now)
        }
        tell(snapshot(true))
        if (pids.isNotEmpty()) tell(snapshot(true, look = true))
    }.flowOn(Dispatchers.IO)

    @Volatile private var lastSchedule: Pair<List<Any?>, SportsSchedule>? = null

    /** What a schedule depends on: another profile, playlist or day has its own. */
    private fun scheduleKey(s: AppSettings, playlistId: Long?): List<Any?> =
        listOf(playlistId, s.activeProfileId, s.sports.playlistId, s.sports.leagueOrder, s.sportsLeagues, s.sportsTeams, midnight(clock(), zone(), 0))

    /** The schedule as it was last told, at once: a page that comes back finds its place in it. Null when there is none for today. */
    fun schedulePeek(playlistId: Long?): SportsSchedule? {
        val s = settings.latest
        return lastSchedule?.takeIf { s.sportsScores && it.first == scheduleKey(s, playlistId) }?.second
    }

    /** [league]'s first event from [from] on, of those already asked for by the year. */
    private fun next(league: String, from: Long, tz: TimeZone): Game? =
        years(from, tz).flatMap { fetched["$league|$it"]?.games.orEmpty() }.filter { it.startMs >= from }.minByOrNull { it.startMs }

    /** The year of [ms] and the one after it, as ESPN takes them. */
    private fun years(ms: Long, tz: TimeZone): List<String> =
        Calendar.getInstance(tz).run { timeInMillis = ms; get(Calendar.YEAR) }.let { listOf("$it", "${it + 1}") }

    /** [g] with its channels looked up: the schedule does that by itself only for games within two days. */
    suspend fun withChannels(playlistId: Long?, g: BoardGame): BoardGame = withContext(Dispatchers.IO) {
        val s = settings.settings.first()
        if (playlistId == null || !s.sportsScores) return@withContext g
        val found = channels(playlistsToLookIn(s, playlistId), listOf(g.game), clock(), s, look = true)[g.game.id]
        val list = withPick(s, g.game, found?.channels.orEmpty()) ?: found?.channels.orEmpty()
        g.copy(channels = list, noChannel = found?.none?.takeIf { list.isEmpty() })
    }

    private fun midnight(now: Long, tz: TimeZone, days: Int) = Calendar.getInstance(tz).run {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_MONTH, days)
        timeInMillis
    }

    private val seasons = ConcurrentHashMap<String, Pair<Long, TeamSeason>>()

    /** A followed team's season (My teams): record, place and every game; kept 30 minutes, null while scores are off. */
    suspend fun season(league: String, teamId: String): TeamSeason? = withContext(Dispatchers.IO) {
        if (!settings.settings.first().sportsScores) return@withContext null
        val key = "$league|$teamId"
        seasons[key]?.takeIf { clock() - it.first < 30 * MIN }?.let { return@withContext it.second }
        if (league == EuroLeague.LEAGUE) return@withContext euroleagueGames(clock())?.let { EuroLeague.teamSeason(it, teamId) }?.also { seasons[key] = clock() to it }
        val url = "${SportsEndpoints.espn}/$league/teams/$teamId/schedule"
        val asked = get(url) { EspnJson.season(it.source(), league, clock()) } ?: return@withContext null
        // Football's schedule holds only the games played; the coming ones are asked for on their own.
        val coming = if (league.startsWith("soccer/")) get("$url?fixture=true") { EspnJson.season(it.source(), league, clock()) } else TeamSeason(null, null, emptyList())
        val season = asked.copy(games = (asked.games + coming?.games.orEmpty()).distinctBy { it.id })
        // Without its coming games it isn't kept, so the next look asks again.
        if (coming != null) seasons[key] = clock() to season
        season
    }

    private fun <T> get(url: String, read: (okhttp3.ResponseBody) -> T): T? = runCatching {
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            check(r.isSuccessful) { "HTTP ${r.code}" }
            read(r.body)
        }
    }.getOrNull()

    /** A game's page (hold OK → Game details, an imd-tv idea): ESPN's summary, asked only now; null while scores are off or when it can't be had. */
    suspend fun details(game: Game): GameDetails? = withContext(Dispatchers.IO) {
        if (!settings.settings.first().sportsScores || game.league == Leagues.CRICKET_INTL || RaceCalendar.has(game.league) || game.league == EuroLeague.LEAGUE) return@withContext null
        runCatching {
            http.newCall(Request.Builder().url("${SportsEndpoints.espn}/${game.league}/summary?event=${game.id}").build()).execute().use { r ->
                check(r.isSuccessful) { "HTTP ${r.code}" }
                GameDetails.parse(r.body.string())
            }
        }.getOrNull()
    }

    /**
     * [league]'s table, asked only now; empty for a competition without one (a knock-out cup). Null while scores are off
     * or when it can't be had (then the last one is shown, if there is one).
     */
    suspend fun standings(league: League): Standings? = withContext(Dispatchers.IO) {
        if (!settings.settings.first().sportsScores || !hasStandings(league)) return@withContext null
        val kept = tables[league.id]
        if (kept != null && clock() - kept.first < 15 * MIN) return@withContext kept.second
        runCatching {
            if (league.id == EuroLeague.LEAGUE) return@runCatching euroleagueTable(clock())
            http.newCall(Request.Builder().url("${SportsEndpoints.standings}/${league.id}/standings").build()).execute().use { r ->
                check(r.isSuccessful) { "HTTP ${r.code}" }
                Standings.parse(r.body.string())
            }
        }.getOrNull()?.also { tables[league.id] = clock() to it } ?: kept?.second
    }

    /** The EuroLeague season under way, from what was last asked or asked now; null when it can't be had. */
    private suspend fun euroleagueGames(now: Long): List<EuroLeague.Played>? {
        val key = key(EuroLeague.LEAGUE, EspnDays.covering(now, now + 1).first())
        refresh(listOf(key), now)
        return euroleague[key.substringAfter('|')]
    }

    /** The regular season's table after its latest round; empty before the first. */
    private suspend fun euroleagueTable(now: Long): Standings {
        val games = checkNotNull(euroleagueGames(now))
        val round = EuroLeague.lastRound(games) ?: return Standings(emptyList())
        val season = EuroLeague.season(EspnDays.covering(now, now + 1).first())
        val places = http.newCall(Request.Builder().url("${SportsEndpoints.euroleague}/$season/rounds/$round/standings").build()).execute().use { r ->
            check(r.isSuccessful) { "HTTP ${r.code}" }
            EuroLeague.standings(r.body.source())
        }
        check(places.isNotEmpty())
        val rows = places.map {
            val difference = it.scored - it.conceded
            Standings.Row(
                it.position, it.teamId, it.team, "${it.played}", "${it.wins}", "", "${it.losses}", if (difference > 0) "+$difference" else "$difference", "",
                // As ESPN writes its share of games won: ".650".
                if (it.played == 0) "" else String.format(Locale.US, "%.3f", it.wins.toDouble() / it.played).removePrefix("0"),
                it.logo.orEmpty(), "${it.scored}", "${it.conceded}",
            )
        }
        return Standings(listOf(Standings.Group("EuroLeague", rows, points = false)))
    }

    /**
     * [league]'s teams by name: the list shipped with the app, so finding a team never waits for ESPN, which some
     * viewers can't reach; ESPN is asked only for a league without one. Null when they can't be had (or scores are off).
     */
    suspend fun teams(league: League): List<ListedTeam>? = withContext(Dispatchers.IO) {
        if (!settings.settings.first().sportsScores) return@withContext null
        teamLists[league.id] ?: (SportsEndpoints.teams(league.id).ifEmpty { null } ?: askTeams(league))
            ?.map { ListedTeam(FollowedTeam(league.id, it.id, it.name), it.other) }?.sortedBy { it.team.name }
            ?.also { teamLists[league.id] = it }
    }

    private fun askTeams(league: League): List<Team>? = runCatching {
        // Without a limit a long list (college) comes cut short.
        val url = "${SportsEndpoints.espn}/${league.id}/teams?limit=1000${league.query}"
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            check(r.isSuccessful) { "HTTP ${r.code}" }
            EspnJson.teams(r.body.source())
        }
    }.onFailure { teamErrors[league.id] = it }.getOrNull()

    /** Why [teams] last gave null for [leagueId]. */
    fun teamsProblem(leagueId: String): Throwable? = teamErrors[leagueId]

    /** Follows [side] of [game] in every competition of its family ([Leagues.family]), or stops; true when it is now followed. */
    suspend fun toggleFollow(game: Game, side: Side): Boolean {
        val id = side.id ?: return false
        return toggleFollow(FollowedTeam(game.league, id, side.name))
    }

    /** The same for a team picked from a league's list. */
    suspend fun toggleFollow(team: FollowedTeam): Boolean {
        var following = false
        settings.update { s ->
            val same = followed(s).filter { it.isSameTeam(team) }.mapTo(HashSet()) { it.stored }
            following = same.isEmpty()
            s.copy(sportsTeams = if (following) s.sportsTeams + team.stored else s.sportsTeams - same)
        }
        return following
    }

    /** The best channel for the game [gameKey] ("league|id", a game's reminder) on today's board, the viewer's pick first. */
    suspend fun bestChannel(playlistId: Long?, gameKey: String): ChannelEntity? {
        val id = gameKey.substringAfter('|')
        val b = board(playlistId ?: return null, SportsDay.TODAY) ?: return null
        return (b.mine + b.leagues.flatMap { it.second }).firstOrNull { it.game.id == id }?.channels?.firstOrNull()?.channel
    }

    /**
     * Sports alerts while Dayı Player is closed: the followed teams' games around now, from one scoreboard request per league
     * they play in (a second, the day before's, from 11:30 pm to 4 am in New York, so a late game's result isn't missed).
     * Null while scores are off or no team is followed, or when a request failed: the alerts then wait for the next look.
     */
    suspend fun followedNow(): List<Game>? = withContext(Dispatchers.IO) {
        val s = settings.settings.first()
        val follows = followed(s)
        if (!s.sportsScores || follows.isEmpty()) return@withContext null
        val now = clock()
        val ids = follows.mapTo(HashSet()) { Leagues.family(it.league) to it.teamId }
        val games = ArrayList<Game>()
        val dates = EspnDays.covering(now - 4 * HOUR, now + 30 * MIN)
        for (league in followLeagues(follows)) for (key in dates.map { key(league, it) }.distinct()) {
            val got = runCatching { fetch(key, now) }.getOrElse { return@withContext null }
            // The EuroLeague answers with its whole season: only those days' games, as a scoreboard would.
            games += if (league != EuroLeague.LEAGUE) got else got.filter { EspnDays.covering(it.startMs, it.startMs + 1).first() in dates }
        }
        games.distinctBy { it.id }.filter { g -> listOfNotNull(g.home?.id, g.away?.id).any { (Leagues.family(g.league) to it) in ids } }
    }

    /** The player's "This game": the game [channel] shows now or within 15 minutes, on today's board; null while scores are off. */
    suspend fun gameOn(channel: ChannelEntity): BoardGame? {
        // The active playlist first, as Sports looks them up: another order would look everything up again.
        val b = board(settings.settings.first().activePlaylistId ?: channel.playlistId, SportsDay.TODAY) ?: return null
        val now = clock()
        // By key: the same channel in another playlist (Settings → Sports → Look for games in) has the same one.
        return (b.mine + b.leagues.flatMap { it.second }).firstOrNull { g ->
            (g.game.state == GameState.LIVE || (g.game.state == GameState.PRE && g.game.startMs - now <= 15 * MIN)) &&
                g.channels.any { it.channel.stableKey == channel.stableKey }
        }
    }

    /** Remembers [channel] for [game], or for its team [teamId] (Choose a channel's second choice). */
    suspend fun rememberPick(game: Game, teamId: String?, channel: ChannelEntity) {
        settings.update { it.copy(sports = it.sports.copy(picks = SportsPicks.remember(it.sports.picks, game, teamId, channel, clock()))) }
    }

    /** What [fetched] keeps [league]'s [date] under: the calendars hold a whole year, the EuroLeague's API a whole season. */
    private fun key(league: String, date: String) = "$league|" + when {
        RaceCalendar.has(league) -> date.take(4)
        league == EuroLeague.LEAGUE -> EuroLeague.season(date)
        else -> date
    }

    /** The games of [keys] so far. A Test or a race weekend comes back for every date it spans: once, as last told. */
    private fun games(keys: List<String>, now: Long): List<Game> =
        keys.distinct().mapNotNull { fetched[it] }.sortedByDescending { it.atMs }.flatMap { it.games }.distinctBy { it.id }
            .map { if (RaceCalendar.has(it.league)) RaceCalendar.at(it, now) else it }

    /** What [day]'s board asks for: the leagues picked, then the followed teams' from yesterday to tomorrow. */
    private fun boardKeys(s: AppSettings, day: SportsDay, now: Long): List<String> {
        val tz = zone()
        val dayDates = EspnDays.covering(midnight(now, tz, day.offset), midnight(now, tz, day.offset + 1))
        val allDates = EspnDays.covering(midnight(now, tz, -1), midnight(now, tz, 2))
        return (orderedLeagues(s, country()).flatMap { l -> dayDates.map { key(l.id, it) } } + followLeagues(followed(s)).flatMap { l -> allDates.map { key(l, it) } }).distinct()
    }

    /** The board from what ESPN has answered so far. Without [look], only the channels already found are shown. */
    private suspend fun build(s: AppSettings, playlistIds: List<Long>, day: SportsDay, now: Long, loading: Boolean, look: Boolean): SportsBoard {
        val tz = zone()
        val picked = orderedLeagues(s, country())
        val follows = followed(s)
        val dayDates = EspnDays.covering(midnight(now, tz, day.offset), midnight(now, tz, day.offset + 1))
        val allDates = EspnDays.covering(midnight(now, tz, -1), midnight(now, tz, 2)) // My teams: yesterday to tomorrow
        val followLeagues = followLeagues(follows)
        val keys = boardKeys(s, day, now)

        val local = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = tz }
        val days = SportsDay.entries.associateWith { local.format(Date(midnight(now, tz, it.offset))) }
        // A game with no set time, or a tournament, is dated midnight in New York: its day is that date wherever the viewer is.
        fun dayOf(g: Game) = if (g.timeValid && !g.allDay) local.format(Date(g.startMs)) else EspnDays.covering(g.startMs, g.startMs + 1).first()
        fun on(g: Game, d: SportsDay) = dayOf(g) == days[d] || (d == SportsDay.TODAY && g.state == GameState.LIVE)
        fun games(league: String, dates: List<String>) = games(dates.map { key(league, it) }, now)

        val followedIds = follows.mapTo(HashSet()) { Leagues.family(it.league) to it.teamId }
        fun followedIn(g: Game) = listOfNotNull(g.home?.id, g.away?.id).filterTo(LinkedHashSet()) { (Leagues.family(g.league) to it) in followedIds }
        val mine = if (follows.isEmpty()) emptyList() else (picked.map { it.id } + followLeagues).distinct()
            .flatMap { games(it, allDates) }.distinctBy { it.id }
            .filter { g -> followedIn(g).isNotEmpty() && SportsDay.entries.any { on(g, it) } }
            .sortedWith(ORDER)
        val rows = picked.mapNotNull { l -> games(l.id, dayDates).filter { on(it, day) }.sortedWith(ORDER).takeIf { it.isNotEmpty() }?.let { l to it } }
            .sortedBy { (_, games) -> games.none { it.state == GameState.LIVE } }

        val toMatch = (mine + rows.flatMap { it.second }).distinctBy { it.id }.filter { matchable(it, now) }
        val channels = if (playlistIds.isEmpty()) emptyMap() else channels(playlistIds, toMatch, now, s, look)
        val withPicks = HashMap<String, List<GameChannel>>()
        if (playlistIds.isNotEmpty()) for (g in (mine + rows.flatMap { it.second }).distinctBy { it.id }) {
            if (g.state != GameState.POST) withPick(s, g, channels[g.id]?.channels.orEmpty())?.let { withPicks[g.id] = it }
        }
        fun card(g: Game): BoardGame {
            val found = channels[g.id]
            val list = withPicks[g.id] ?: found?.channels.orEmpty()
            return BoardGame(g, league(g), list, followedIn(g), local.parse(dayOf(g))!!.time + 12 * HOUR, found?.none?.takeIf { list.isEmpty() })
        }
        return SportsBoard(
            mine = mine.map(::card),
            leagues = rows.map { (l, games) -> l to games.map(::card) },
            failed = keys.any { fetched[it].let { f -> if (f == null) !loading else !f.ok } },
            problem = keys.firstNotNullOfOrNull { fetched[it]?.error },
            seenProgrammes = channels.values.flatMap { it.channels }.filter { it.seen == Seen.SURE }.mapNotNullTo(HashSet()) { it.programme?.id },
            loading = loading,
        )
    }

    /** [list] with the viewer's pick for [g] first; null without a pick, or when its channel is no longer there. */
    private suspend fun withPick(s: AppSettings, g: Game, list: List<GameChannel>): List<GameChannel>? {
        val pick = SportsPicks.of(s.sports.picks, g, clock()) ?: return null
        if (db.playlists().get(pick.playlistId)?.enabled != true) return null
        val same = list.firstOrNull { it.channel.playlistId == pick.playlistId && it.channel.stableKey == pick.stableKey }
        val chosen = same ?: GameChannel(db.channels().byKey(pick.playlistId, pick.stableKey) ?: return null, Seen.MAYBE, null)
        return listOf(chosen.copy(why = Why.PICKED)) + list.filter { it.channel.id != chosen.channel.id }
    }

    /**
     * [refresh], calling [tell] with what is there at once, about three times a second while answers come in, and with true
     * once all have.
     */
    private suspend fun refreshing(keys: List<String>, now: Long, tell: suspend (asked: Boolean) -> Unit) {
        val answers = AtomicInteger()
        coroutineScope {
            val job = launch(Dispatchers.IO) { refresh(keys, now) { answers.incrementAndGet() } }
            // What is still fresh takes no time: then it is told once, whole.
            if (withTimeoutOrNull(50) { job.join() } == null) {
                var told = -1
                do {
                    val n = answers.get()
                    if (n != told) tell(false)
                    told = n
                } while (withTimeoutOrNull(300) { job.join() } == null)
            }
        }
        tell(true)
    }

    /**
     * Asks for the stale ones of [keys] ("league|date", a date as short as its year), in order, [AT_ONCE] at a time: a slow
     * league holds up only itself. [answered] after each.
     */
    private suspend fun refresh(keys: List<String>, now: Long, answered: () -> Unit = {}) {
        val today = EspnDays.covering(now, now + 1).first()
        fun stale(k: String) = fetched[k].let { it == null || now - it.atMs >= ttl(it, k.substringAfter('|'), today, now) }
        val todo = ConcurrentLinkedQueue(keys.filter(::stale))
        // Unreachable (offline, blocked): the rest would each wait for their timeout too. One lost connection isn't that.
        val lost = AtomicInteger()
        coroutineScope {
            repeat(minOf(AT_ONCE, todo.size)) {
                launch {
                    while (lost.get() < LOST) {
                        val k = todo.poll() ?: break
                        asking.getOrPut(k) { Mutex() }.withLock {
                            if (!stale(k)) return@withLock // another screen just asked
                            val r = runCatching { fetch(k, now) }
                            r.exceptionOrNull().let { e -> if (e == null) lost.set(0) else if (e is IOException) lost.incrementAndGet() }
                            fetched[k] = Fetched(now, r.getOrNull() ?: fetched[k]?.games.orEmpty(), r.exceptionOrNull())
                        }
                        answered()
                    }
                }
            }
        }
    }

    /**
     * A league's day is asked again after a minute when its last request failed or a game is on (or about to start),
     * after 6 hours once past, else after 15 minutes. A tournament on all week has nothing to update by the minute.
     */
    private fun ttl(f: Fetched, date: String, today: String, now: Long): Long = when {
        !f.ok -> MIN
        date.length == 4 -> 6 * HOUR
        f.games.any { (it.state == GameState.LIVE && !it.allDay) || (it.state == GameState.PRE && it.timeValid && it.startMs - now <= 15 * MIN) } -> MIN
        date < today.take(date.length) -> 6 * HOUR
        else -> 15 * MIN
    }

    private fun fetch(key: String, now: Long): List<Game> {
        val league = key.substringBefore('|')
        val date = key.substringAfter('|')
        if (RaceCalendar.has(league)) return calendar(league, date)
        if (league == EuroLeague.LEAGUE) return euroleagueSeason(date, now)
        val panel = league == Leagues.CRICKET_INTL
        // limit=1000 cuts a college football day to 25 games; 300 keeps them all.
        val url = if (panel) "${SportsEndpoints.cricket}?dates=$date"
            else "${SportsEndpoints.espn}/$league/scoreboard?dates=$date&limit=300${Leagues.byId(league)?.query.orEmpty()}"
        return http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            check(r.isSuccessful) { "HTTP ${r.code}" }
            EspnJson.games(r.body.source(), league, now, if (panel) Leagues.CRICKET_CLASSES else null)
        }
    }

    private fun euroleagueSeason(season: String, now: Long): List<Game> =
        http.newCall(Request.Builder().url("${SportsEndpoints.euroleague}/$season/games").build()).execute().use { r ->
            check(r.isSuccessful) { "HTTP ${r.code}" }
            EuroLeague.games(r.body.source(), now).also { euroleague[season] = it }.map { it.game }
        }

    /** A series' year; until the calendars have it, the dates the app knows. */
    private fun calendar(league: String, year: String): List<Game> =
        http.newCall(Request.Builder().url("${SportsEndpoints.calendar}/${RaceCalendar.path(league, year)}").build()).execute().use { r ->
            if (r.code == 404) return RaceCalendar.announced(league, year)
            check(r.isSuccessful) { "HTTP ${r.code}" }
            RaceCalendar.games(r.body.source(), league, year)
        }

    /** [match]; without [look], what it found before (a game it hasn't looked for yet: [NoChannel.LOOKING]). */
    private suspend fun channels(playlistIds: List<Long>, games: List<Game>, now: Long, s: AppSettings, look: Boolean): Map<String, Matched> {
        if (look) return lock.withLock { match(playlistIds, games, now, s) }
        // What was found before stays on screen while it is looked up again (a new guide, ten minutes on).
        val owner = matchKey(playlistIds, s).take(OWNER)
        return games.associate { g ->
            val kept = (matched["${g.id}|${g.state}"] ?: matched["${g.id}|${GameState.PRE}"])?.takeIf { it.key.take(OWNER) == owner }
            g.id to (kept ?: Matched(now, emptyList(), NoChannel.LOOKING))
        }
    }

    /** The playlists and the profile first: what was found for others is never shown. */
    private suspend fun matchKey(playlistIds: List<Long>, s: AppSettings): List<Any> =
        listOf(playlistIds, s.activeProfileId.toString(), guideVersion(), s.sportsBestQuality, s.sports.countries)

    /** The channels for each of [games] (by id): kept 10 minutes per game and state, while the playlists, guide and order stay the same. */
    private suspend fun match(playlistIds: List<Long>, games: List<Game>, now: Long, s: AppSettings): Map<String, Matched> {
        val key = matchKey(playlistIds, s)
        val todo = games.filter { g -> matched["${g.id}|${g.state}"].let { it == null || it.key != key || now - it.atMs >= 10 * MIN } }
        if (todo.isNotEmpty()) {
            val found = channelsFor(playlistIds, todo, now, s)
            for (g in todo) found[g.id].let { matched["${g.id}|${g.state}"] = Matched(now, it?.channels.orEmpty(), it?.none, key) }
        }
        return games.associate { it.id to matched.getValue("${it.id}|${it.state}") }
    }

    /**
     * The guide, providers' event channels and the feed's networks, merged: SHOWING IT first, then channels of the viewer's
     * countries ([SportsExtras.countries]), then ([AppSettings.sportsBestQuality]) 4K before FHD, HD and SD. Copies of
     * one channel ("TSN 1 4K", "TSN 1 HD") count once for the first 12; the other copies follow them.
     */
    private suspend fun channelsFor(playlistIds: List<Long>, games: List<Game>, now: Long, s: AppSettings): Map<String, Matched> {
        val found = HashMap<String, MutableList<GameChannel>>()
        fun add(g: Game, c: ChannelEntity, seen: Seen, why: Why, p: ProgrammeEntity? = null, network: String? = null) {
            found.getOrPut(g.id) { ArrayList() } += GameChannel(c, seen, p, why, network)
        }

        val hits = guideHits(playlistIds, games, now, hidden = false)
        val refs = hits.map { it.second.epgRef }.distinct()
        val byRef = playlistIds.flatMap { pid -> chunkedIn(refs) { db.channels().byEpgRefs(pid, it) } }.groupBy { it.epgRef }
        for ((g, p, seen) in hits) byRef[p.epgRef].orEmpty().forEach { add(g, it, seen, Why.GUIDE, p) }

        // Providers' event channels named after the game ("NFL 05: Saints @ Bengals"): live, or starting within 6 hours.
        for (g in games) {
            if (g.state != GameState.LIVE && g.startMs - now > 6 * HOUR) continue
            for (side in listOfNotNull(g.home, g.away)) {
                // A college team's shortest name is its mascot ("Bulldogs"), which other schools share: its own name instead.
                val pool = if (league(g).guesses) side.names else listOf(side.short)
                val fts = pool.filter { n -> n.count(Char::isLetter) >= 3 }.minByOrNull { it.length }?.let(ChannelRepository::ftsQuery) ?: continue
                playlistIds.flatMap { db.channels().search(it, fts, limit = 50) }.filter { GameMatcher.channelNamesGame(g, it.name) }.forEach { add(g, it, Seen.SURE, Why.NAMED) }
            }
        }

        // The feed's networks: their own channels are a guess, left out when their guide has another game then (CBS and FOX are regional).
        val byNetwork = HashMap<String, List<ChannelEntity>>()
        val noBroadcaster = HashSet<String>()
        for (g in games) {
            val wanted = g.networks.filter { GameMatcher.networkTerms(it).isNotEmpty() }
            var any = false
            for (network in wanted) {
                val candidates = byNetwork.getOrPut(network) {
                    val all = GameMatcher.networkTerms(network).mapNotNull(ChannelRepository::ftsQuery).distinct()
                        .flatMap { term -> playlistIds.flatMap { db.channels().searchShortest(it, term) } }.distinctBy { it.id }
                        .filter { GameMatcher.network(network, it.name, it.groupName) }
                    all.filterNot { Networks.westFeed(network, it.name) }.ifEmpty { all }
                }
                if (candidates.isEmpty()) continue
                any = true
                val at = if (g.state == GameState.LIVE) now else g.startMs + 20 * MIN
                val onAt = chunkedIn(candidates.mapNotNull { it.epgRef }.distinct()) { db.epg().programmesFor(it, at, at + 1) }.associateBy { it.epgRef }
                val why = if (network in g.teamNetworks) Why.TEAM else Why.NETWORK
                for (c in candidates) {
                    val p = c.epgRef?.let(onAt::get)
                    val another = p != null && (SportsDetector.isMatchup(p.title, sportsChannel = false) || p.subtitle?.let { SportsDetector.isMatchup(it, sportsChannel = false) } == true) &&
                        GameMatcher.programme(g, league(g), p.title, p.subtitle) == null
                    if (!another) add(g, c, Seen.MAYBE, why, network = network)
                }
            }
            if (wanted.isNotEmpty() && !any) noBroadcaster += g.id
        }

        val favorites = playlistIds.flatMap { pid -> db.favorites().observeKeys(pid).first().map { pid to it } }.toHashSet()
        val countries = s.sports.countries
        val lists = found.mapValues { (_, list) ->
            topCopies(
                list.sortedWith(
                    compareBy(
                        { it.seen != Seen.SURE }, { countries.isNotEmpty() && ChannelCountry.of(it.channel.name, it.channel.groupName) !in countries },
                        { if (s.sportsBestQuality) -QualityTag.rank(it.channel.name) else 0 }, { (it.channel.playlistId to it.channel.stableKey) !in favorites },
                        { playlistIds.indexOf(it.channel.playlistId) }, { it.channel.sortIndex },
                    ),
                ).distinctBy { it.channel.id },
            )
        }
        // Nothing found: is it only on a channel the viewer hid?
        val empty = games.filter { lists[it.id].isNullOrEmpty() && it.state != GameState.POST }
        val hiddenOnly = if (empty.isEmpty()) emptySet() else guideHits(playlistIds, empty, now, hidden = true).mapTo(HashSet()) { it.first.id }
        return games.associate { g ->
            val list = lists[g.id].orEmpty()
            val none = when {
                list.isNotEmpty() -> null
                g.id in hiddenOnly -> NoChannel.HIDDEN
                g.id in noBroadcaster -> NoChannel.NO_BROADCASTER
                else -> NoChannel.NO_GUIDE
            }
            g.id to Matched(now, list, none)
        }
    }

    /** The guide's programmes showing [games]: what is on now for live games; for later ones (a query per half-hour of kick-off) what starts around it. */
    private suspend fun guideHits(playlistIds: List<Long>, games: List<Game>, now: Long, hidden: Boolean): List<Triple<Game, ProgrammeEntity, Seen>> {
        val hits = ArrayList<Triple<Game, ProgrammeEntity, Seen>>()
        val (live, later) = games.partition { it.state == GameState.LIVE }
        for (group in listOf(live).filter { it.isNotEmpty() } + later.groupBy { it.startMs / (30 * MIN) }.values) {
            val onNow = group.first().state == GameState.LIVE
            val from = if (onNow) now - 12 * HOUR else group.minOf { it.startMs } - 120 * MIN
            val to = if (onNow) now else group.maxOf { it.startMs + league(it).lateMin * MIN }
            val until = if (onNow) now else group.minOf { it.startMs } + 20 * MIN
            val terms = group.flatMap { GameMatcher.terms(it, league(it)) }.distinct()
            // 400 terms (800 arguments) stay under SQLite's 999 on Fire OS 7.
            val rows = terms.chunked(400).flatMap { db.epg().programmesRaw(guide(playlistIds, from, to, until, it, hidden)) }.distinctBy { it.id }
            for (p in rows) for (g in group) {
                val fits = onNow || (p.startMs in g.startMs - 120 * MIN..g.startMs + league(g).lateMin * MIN && p.stopMs > g.startMs + 20 * MIN)
                if (fits) GameMatcher.programme(g, league(g), p.title, p.subtitle)?.let { hits += Triple(g, p, it) }
            }
        }
        return hits
    }

    /**
     * Programmes on the playlists' visible channels ([hidden]: only on channels or groups the viewer hid) that start in
     * [[from], [to]], are still on at [until] and name one of [terms].
     */
    private fun guide(playlistIds: List<Long>, from: Long, to: Long, until: Long, terms: List<String>, hidden: Boolean = false) = SimpleSQLiteQuery(
        """SELECT p.* FROM programme p JOIN epg_source s ON s.id = p.sourceId AND p.generation = s.activeGeneration
           WHERE p.startMs >= ? AND p.startMs <= ? AND p.stopMs > ?
             AND p.epgRef IN (SELECT c.epgRef FROM channel c WHERE c.playlistId IN (${playlistIds.joinToString { "?" }}) AND ${if (hidden) HIDDEN else ChannelQuery.VISIBLE})
             AND (${terms.joinToString(" OR ") { "p.title LIKE ? OR p.subtitle LIKE ?" }})""",
        (listOf<Any>(from, to, until) + playlistIds + terms.flatMap { listOf(it, it) }).toTypedArray(),
    )

    companion object {
        private const val SEP = "\u001F"
        /** The parts of a match key that say whose channels they are. */
        private const val OWNER = 2
        /** Channels the viewer hid, or in groups they hid (a kids profile still sees only its own). */
        private const val HIDDEN = "(c.hidden = 1 OR c.groupName IN (SELECT gp.name FROM group_pref gp WHERE gp.playlistId = c.playlistId AND gp.hidden = 1)) AND " + ChannelQuery.KIDS_OK

        /** One of each channel's copies first (the best, as [list] is sorted), at most [first] of them, then the other copies. */
        internal fun topCopies(list: List<GameChannel>, first: Int = 12, copies: Int = 8): List<GameChannel> {
            val firsts = list.distinctBy { NameNormalizer.guideKey(it.channel.name) }.take(first)
            return firsts + (list - firsts.toSet()).take(copies)
        }
        /** The schedule page's days, from today. */
        private val SCHEDULE_DAYS = -1..6
        private fun IntRange.indices() = 0 until count()
        /** Sports whose months are small. Not tennis: a month in summer is 3 MB. */
        private val BY_MONTH = setOf("soccer", "racing", "mma", "golf")
        /** Requests at a time. */
        private const val AT_ONCE = 6
        /** So many lost in a row: ESPN can't be reached. */
        private const val LOST = 3
        private const val MIN = 60_000L
        private const val HOUR = 3_600_000L
        /** Live, then coming up, then finished; each by start. */
        private val ORDER = compareBy<Game>({ if (it.state == GameState.LIVE) 0 else if (it.state == GameState.PRE) 1 else 2 }, { it.startMs })

        fun followed(s: AppSettings): List<FollowedTeam> = s.sportsTeams.mapNotNull { e ->
            e.split(SEP).takeIf { it.size == 3 }?.let { (league, id, name) -> FollowedTeam(league, id, app.dayiplayer.core.sports.TeamNames.proper(name)) }
        }.sortedBy { it.name }

        fun leagues(s: AppSettings, country: String): Set<String> = s.sportsLeagues ?: Leagues.defaults(country)

        /**
         * The leagues whose teams can be searched (no races or tournaments; ESPN has no team list for cricket): the picked
         * ones first, but every football league before any cup or Europe, so a club is stored under its own league (see
         * [followLeagues]).
         * College only when picked: hundreds of teams.
         */
        fun teamLeagues(s: AppSettings, country: String): List<League> {
            val picked = leagues(s, country)
            return Leagues.ALL.filter { !it.event && !it.id.startsWith("cricket/") && (it.id in picked || it.query.isEmpty()) }
                .sortedWith(compareBy({ it.id.startsWith("soccer/") && !it.id.last().isDigit() }, { it.id !in picked }))
        }

        /** Races, tournaments and fight cards have no table; ESPN has none for cricket. */
        fun hasStandings(league: League): Boolean = !league.event && !league.id.startsWith("cricket/")

        /** The tables offered: the leagues picked, in the viewer's order, then the followed teams' own leagues. */
        fun standingsLeagues(s: AppSettings, country: String): List<League> =
            (orderedLeagues(s, country) + followed(s).mapNotNull { Leagues.byId(it.league) }).distinctBy { it.id }.filter(::hasStandings)

        /** The leagues picked, in the viewer's order; those never put in order follow, as Settings lists them. */
        fun orderedLeagues(s: AppSettings, country: String): List<League> = leagues(s, country).let { ids ->
            Leagues.ALL.filter { it.id in ids }.sortedBy { s.sports.leagueOrder.indexOf(it.id).let { i -> if (i < 0) Int.MAX_VALUE else i } }
        }

        private fun league(g: Game) = Leagues.byId(g.league)!!


        /** Live, or later within 48 hours (the Tomorrow tab reaches that far); never by a made-up time ("TBD"). */
        private fun matchable(g: Game, now: Long) = g.timeValid && (g.state == GameState.LIVE || (g.state == GameState.PRE && g.startMs - now <= 48 * HOUR))

        /**
         * A club is fetched in its league, its country's cups and Europe (ESPN keeps its id in all of them); another team in its league.
         * A women's club has its own competitions, and a country's team the ones between countries.
         * shortcut: a club followed from a European game is fetched in Europe (and the leagues picked) only, as its own league isn't
         * known; keep the club's home league with the follow if viewers miss its league games.
         */
        private fun followLeagues(follows: List<FollowedTeam>): List<String> = follows.flatMap { f ->
            val country = f.league.substringAfter('/').substringBefore('.')
            val women = Leagues.byId(f.league)?.women
            listOf(f.league) + if (Leagues.family(f.league) != "soccer") emptyList() else Leagues.ALL.filter {
                it.women == women && Leagues.isForCountries(it.id) == Leagues.isForCountries(f.league) &&
                    (it.id.startsWith("soccer/uefa.") || it.id.startsWith("soccer/fifa.") || (it.id.startsWith("soccer/$country.") && !it.id.last().isDigit()))
            }.map { it.id }
        }.distinct().filter { Leagues.byId(it) != null }
    }
}
