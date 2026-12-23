package app.dayiplayer.data

import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.ProgrammeEntity
import java.util.Calendar
import java.util.TimeZone

/** A channel on the home page with what it shows now (null: the guide doesn't say). */
data class OnNow(val channel: ChannelEntity, val programme: ProgrammeEntity?)

/** Live TV's home page (an imd-tv idea): the viewer's own channels only, so it stays short on any list. */
data class LiveHome(
    val favorites: List<OnNow> = emptyList(),
    /** Watched lately and no favourite. */
    val recent: List<OnNow> = emptyList(),
    /** Starting in the next hour and a half on those channels. */
    val soon: List<ProgrammeHit> = emptyList(),
    /** This evening on them, what [soon] lists left out. */
    val tonight: List<ProgrammeHit> = emptyList(),
) {
    val isEmpty get() = favorites.isEmpty() && recent.isEmpty()

    companion object {
        const val SOON_MS = 90 * 60_000L
        private const val EVENING = 19
        /** Shorter ones are the weather and the adverts. */
        private const val SHORT_MS = 20 * 60_000L

        /** Today from 19:00 to midnight. */
        fun evening(now: Long, zone: TimeZone = TimeZone.getDefault()): LongRange {
            val c = Calendar.getInstance(zone).apply { timeInMillis = now; set(Calendar.HOUR_OF_DAY, EVENING); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
            val from = c.timeInMillis
            c.set(Calendar.HOUR_OF_DAY, 0)
            c.add(Calendar.DAY_OF_MONTH, 1)
            return from until c.timeInMillis
        }

        /** [programmes] by guide reference. A channel's copies share their guide: a show is listed once, on the first of them. */
        fun of(favorites: List<ChannelEntity>, recent: List<ChannelEntity>, programmes: Map<String, List<ProgrammeEntity>>, now: Long, zone: TimeZone = TimeZone.getDefault()): LiveHome {
            fun of(c: ChannelEntity) = programmes[c.epgRef].orEmpty()
            fun onNow(c: ChannelEntity) = OnNow(c, of(c).firstOrNull { it.startMs <= now && it.stopMs > now })
            val liked = favorites.mapTo(HashSet()) { it.id }
            val others = recent.filter { it.id !in liked }
            val coming = (favorites + others).distinctBy { it.epgRef ?: it.id }
                .flatMap { c -> of(c).filter { it.startMs > now }.map { ProgrammeHit(it, c) } }.sortedBy { it.programme.startMs }
            val soon = coming.filter { it.programme.startMs <= now + SOON_MS }.take(MAX_SHOWS)
            val evening = evening(now, zone)
            val tonight = coming.filter { val p = it.programme; p.startMs in evening && p.startMs > now + SOON_MS && p.stopMs - p.startMs >= SHORT_MS }.take(MAX_SHOWS)
            return LiveHome(favorites.map(::onNow), others.map(::onNow), soon, tonight)
        }

        private const val MAX_SHOWS = 30
    }
}
