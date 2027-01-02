package app.dayiplayer.data

import app.dayiplayer.core.match.EventChannels
import app.dayiplayer.core.sports.Game
import app.dayiplayer.core.sports.Leagues
import app.dayiplayer.data.db.ChannelEntity

/** A channel the viewer picked in Choose a channel: for one game ([gameId]), or for a team's games ([team], "family:teamId"). */
data class SportsPick(val gameId: String?, val team: String?, val playlistId: Long, val stableKey: String, val untilMs: Long)

/**
 * Choose a channel's memory, kept in [SportsExtras.picks]. A game's pick lasts six hours from its start (from picking, for
 * one already on); a team's ("Always use TSN 1 for the Canadiens") until another is picked. A provider's event channel, renamed
 * for each event, is only ever remembered for its game.
 */
object SportsPicks {
    private const val SEP = '\u001F'
    const val KEEP_MS = 6 * 3_600_000L

    /** The pick for a game known only from the guide ([guideId]), while it lasts. */
    fun ofGuide(stored: Set<String>, guideId: String, now: Long): SportsPick? =
        stored.mapNotNull(::decode).firstOrNull { it.gameId == guideId && it.untilMs > now }

    /** [stored] with [channel] picked for the guide's game [guideId], which starts at [startMs]. */
    fun rememberGuide(stored: Set<String>, guideId: String, startMs: Long, channel: ChannelEntity, now: Long): Set<String> {
        val kept = stored.filter { e -> decode(e)?.let { it.gameId != guideId && (it.gameId == null || it.untilMs > now) } == true }
        return (kept + encode(SportsPick(guideId, null, channel.playlistId, channel.stableKey, maxOf(startMs, now) + KEEP_MS))).toSet()
    }

    fun teamKey(league: String, teamId: String) = Leagues.family(league) + ":" + teamId

    fun encode(p: SportsPick): String = listOf(if (p.gameId != null) "g" else "t", p.gameId ?: p.team, p.playlistId, p.stableKey, p.untilMs).joinToString(SEP.toString())

    fun decode(s: String): SportsPick? {
        val f = s.split(SEP)
        if (f.size != 5) return null
        val pid = f[2].toLongOrNull() ?: return null
        val until = f[4].toLongOrNull() ?: return null
        return when (f[0]) {
            "g" -> SportsPick(f[1], null, pid, f[3], until)
            "t" -> SportsPick(null, f[1], pid, f[3], until)
            else -> null
        }
    }

    /** The pick for [game]: its own while it lasts, else one of its teams'. */
    fun of(stored: Set<String>, game: Game, now: Long): SportsPick? {
        val all = stored.mapNotNull(::decode).filter { it.gameId == null || it.untilMs > now }
        all.firstOrNull { it.gameId == game.id }?.let { return it }
        val teams = listOfNotNull(game.home?.id, game.away?.id).map { teamKey(game.league, it) }
        return teams.firstNotNullOfOrNull { t -> all.firstOrNull { it.team == t } }
    }

    /**
     * [stored] with [channel] picked for [game], or for the team [teamId] of it (null: the game only). A team's pick replaces
     * that team's earlier one and the game's own; picks that ran out are dropped on the way.
     */
    fun remember(stored: Set<String>, game: Game, teamId: String?, channel: ChannelEntity, now: Long): Set<String> {
        val team = teamId?.takeIf { !EventChannels.renamedDaily(channel.name, channel.groupName) }?.let { teamKey(game.league, it) }
        val kept = stored.filter { e ->
            val p = decode(e) ?: return@filter false
            p.gameId != game.id && (team == null || p.team != team) && (p.gameId == null || p.untilMs > now)
        }
        val pick = if (team != null) SportsPick(null, team, channel.playlistId, channel.stableKey, 0)
            else SportsPick(game.id, null, channel.playlistId, channel.stableKey, maxOf(game.startMs, now) + KEEP_MS)
        return (kept + encode(pick)).toSet()
    }
}
