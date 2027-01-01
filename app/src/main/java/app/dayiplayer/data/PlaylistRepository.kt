package app.dayiplayer.data

import androidx.room.withTransaction
import app.dayiplayer.core.match.ChannelCopies
import app.dayiplayer.core.match.NameEditor
import app.dayiplayer.core.xtream.XtreamAccount
import app.dayiplayer.core.xtream.XtreamCredentials
import app.dayiplayer.core.xtream.XtreamJson
import app.dayiplayer.core.xtream.XtreamUrls
import app.dayiplayer.core.xtream.xtreamCredentialsFromM3uUrl
import app.dayiplayer.core.xtream.xtreamLiveStreamId
import app.dayiplayer.data.db.EpgOrigin
import app.dayiplayer.data.db.EpgSourceEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.data.db.DayiPlayerDatabase
import app.dayiplayer.data.sync.PanelConnections
import app.dayiplayer.data.db.deleteInBatches
import app.dayiplayer.data.sync.EpgSyncer
import app.dayiplayer.data.sync.PlaylistSyncer
import app.dayiplayer.data.sync.SyncScheduler
import app.dayiplayer.data.sync.getOrThrow
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

sealed interface SyncProgress {
    data class Channels(val count: Int) : SyncProgress
    data class Guide(val programmes: Int) : SyncProgress
    data class Failed(val message: String) : SyncProgress
    data object Done : SyncProgress
}

class PlaylistRepository(
    private val db: DayiPlayerDatabase,
    private val http: OkHttpClient,
    private val playlistSyncer: PlaylistSyncer,
    private val epgSyncer: EpgSyncer,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Movies & Series (Xtream); loaded in [scope] after the channels, so nothing waits for them. */
    private val librarySyncer: app.dayiplayer.data.sync.LibrarySyncer? = null,
    private val scope: kotlinx.coroutines.CoroutineScope? = null,
    /** When this version of Dayi Player was installed: playlists loaded before that are loaded again once. */
    private val appUpdatedAt: () -> Long = { 0L },
    /** "Tidier channel names" (Settings, off by default). */
    private val plainNames: suspend () -> Boolean = { false },
    /** How long Delete waits for a playlist update to finish before it deletes anyway (GitHub #90). */
    private val deleteWaitMs: Long = 3_000,
    /** After a playlist's channels got new keys (M3U → Xtream): lets the settings that name channels by key follow. */
    private val onRekeyed: suspend (playlistId: Long, keys: Map<String, String>) -> Unit = { _, _ -> },
    /** Where the app keeps its own copies of playlist files (sent from a phone); they go with their playlist. */
    private val ownFiles: File? = null,
    private val stalker: app.dayiplayer.data.stalker.StalkerPortal = app.dayiplayer.data.stalker.StalkerPortal(http),
) {
    /**
     * Playlists being deleted leave the list at once: a 174,000-channel playlist took long enough to delete that Delete
     * seemed to do nothing, and tapping it again started a second delete (GitHub #164).
     */
    private val deleting = kotlinx.coroutines.flow.MutableStateFlow<Set<Long>>(emptySet())

    val playlists: Flow<List<PlaylistEntity>> = kotlinx.coroutines.flow.combine(db.playlists().observeAll(), deleting) { all, gone ->
        if (gone.isEmpty()) all else all.filter { it.id !in gone }
    }

    /**
     * One writer at a time per kind: overlapping playlist loads would delete each other's freshly written channels
     * (stale-stamp cleanup), overlapping guide loads would write into the same next guide generation. Each kind has
     * its own lock, so a big guide (or a long Movies & Series list) still downloading never holds up loading or
     * deleting a playlist (GitHub #90: a new playlist sat on "Connecting to your provider" and Delete did nothing).
     */
    private val syncLock = Mutex()
    private val guideLock = Mutex()
    private val libraryLock = Mutex()

    suspend fun get(id: Long): PlaylistEntity? = db.playlists().get(id)

    suspend fun addM3uUrl(name: String, url: String, epgUrl: String?, userAgent: String?): Long =
        db.playlists().insert(
            PlaylistEntity(name = name, type = PlaylistType.M3U_URL, url = url.trim(), epgUrl = epgUrl.blankToNull(), userAgent = userAgent.blankToNull()),
        )

    /**
     * Adding an M3U link: when it is an Xtream panel's get.php link and the panel's player_api accepts that login, the
     * playlist is saved as an Xtream one (groups in the provider's order, catch-up, films and series, account details,
     * backup servers). Any failure, a slow panel or a link with its own guide address or a path in front of get.php
     * keeps the plain M3U playlist. The name, User-Agent and HLS choice (output=hls) carry over. [added] is told which of
     * the two it became, and why it stayed M3U, for the notice the viewer sees.
     */
    suspend fun addM3uUrlOrXtream(name: String, url: String, epgUrl: String?, userAgent: String?, added: (M3uAdded) -> Unit = {}): Long {
        val creds = xtreamCredentialsFromM3uUrl(url)?.takeIf { it.server == XtreamUrls.normalizeServer(it.server) }
        val outcome = when {
            creds == null -> M3uAdded.NOT_A_PANEL_LINK
            epgUrl.blankToNull() != null -> M3uAdded.OWN_GUIDE
            !panelAccepts(creds, userAgent.blankToNull(), PROBE_MS) -> M3uAdded.PANEL_REFUSED
            else -> M3uAdded.XTREAM
        }
        val id = if (outcome == M3uAdded.XTREAM) {
            addXtream(name, creds!!, preferHls = HLS_OUTPUT.containsMatchIn(url), userAgent = userAgent)
        } else {
            addM3uUrl(name, url, epgUrl, userAgent)
        }
        added(outcome)
        return id
    }

    enum class M3uAdded { XTREAM, NOT_A_PANEL_LINK, OWN_GUIDE, PANEL_REFUSED }

    enum class ConvertResult { DONE, NOT_A_PANEL_LINK, PANEL_REFUSED }

    /**
     * Edit → "Convert to Xtream": an M3U playlist whose link is a panel's get.php becomes an Xtream playlist with the
     * same login. The panel is asked first (nothing changes when it doesn't accept the login). Channels keep their rows
     * and everything attached to them (favorites, history, hidden, renamed, own order, custom groups, recordings, locks)
     * by moving to the Xtream key (`x:<stream id>`, read from each channel's link); the next load then updates those
     * very rows. A channel whose link has no stream id simply comes back as a new one.
     * The edit form's [name], [url], [epgUrl] and [userAgent] are saved with it.
     */
    suspend fun convertToXtream(id: Long, name: String, url: String, epgUrl: String?, userAgent: String?): ConvertResult {
        val p = db.playlists().get(id)
        val creds = xtreamCredentialsFromM3uUrl(url)
        if (p == null || p.type != PlaylistType.M3U_URL || creds == null || creds.server != XtreamUrls.normalizeServer(creds.server)) return ConvertResult.NOT_A_PANEL_LINK
        if (!panelAccepts(creds, userAgent.blankToNull(), CONVERT_PROBE_MS)) return ConvertResult.PANEL_REFUSED
        val moves = LinkedHashMap<String, String>()
        val taken = HashSet<String>()
        for (row in db.channels().keyLinks(id)) {
            val streamId = xtreamLiveStreamId(row.streamUrl, creds) ?: continue
            val key = "x:$streamId"
            if (taken.add(key)) moves[row.stableKey] = key // a stream listed twice: the first keeps the viewer's choices
        }
        db.withTransaction {
            for ((from, to) in moves) {
                db.channels().rekeyChannel(id, from, to)
                db.channels().rekeyFavorite(id, from, to)
                db.channels().rekeyHistory(id, from, to)
                db.channels().rekeyRecording(id, from, to)
                db.channels().rekeyGroupMember(id, from, to)
                db.channels().rekeyLink(id, from, to)
            }
            edit(id) {
                it.copy(
                    name = name.trim().ifEmpty { it.name },
                    type = PlaylistType.XTREAM,
                    url = null,
                    epgUrl = epgUrl.blankToNull(),
                    userAgent = userAgent.blankToNull(),
                    xtreamServer = XtreamUrls.normalizeServer(creds.server),
                    xtreamUser = creds.username,
                    xtreamPass = creds.password,
                    preferHls = HLS_OUTPUT.containsMatchIn(url),
                    xtreamBackupServers = null,
                )
            }
        }
        onRekeyed(id, moves)
        return ConvertResult.DONE
    }

    /** True only when the panel answers within [capMs] and says the login is good; everything else is false. */
    private suspend fun panelAccepts(creds: XtreamCredentials, userAgent: String?, capMs: Long): Boolean = withContext(Dispatchers.IO) {
        try {
            val quick = http.newBuilder().callTimeout(capMs, java.util.concurrent.TimeUnit.MILLISECONDS).build()
            quick.getOrThrow(XtreamUrls.api(creds), userAgent, "Account").use { XtreamJson.account(it.body.source()) }.authorized
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    suspend fun addM3uFile(name: String, uri: String, epgUrl: String?): Long =
        db.playlists().insert(PlaylistEntity(name = name, type = PlaylistType.M3U_FILE, url = uri, epgUrl = epgUrl.blankToNull()))

    /** The demo playlist that ships with the app; pressed twice, the one already there is used. */
    suspend fun addDemo(name: String): Long = db.playlists().all().firstOrNull { it.url == DEMO_URI }?.id ?: addM3uFile(name, DEMO_URI, null)

    /** [backups]: the provider's other addresses, as typed ([app.dayiplayer.core.xtream.XtreamServers.parse]). */
    suspend fun addXtream(name: String, creds: XtreamCredentials, preferHls: Boolean, userAgent: String? = null, backups: String? = null): Long =
        db.playlists().insert(
            PlaylistEntity(
                name = name,
                type = PlaylistType.XTREAM,
                xtreamServer = XtreamUrls.normalizeServer(creds.server),
                xtreamUser = creds.username.trim(),
                xtreamPass = creds.password,
                preferHls = preferHls,
                userAgent = userAgent.blankToNull(),
                xtreamBackupServers = backupList(backups),
            ),
        )

    private fun backupList(text: String?) = app.dayiplayer.core.xtream.XtreamServers.parse(text).joinToString(", ").ifEmpty { null }

    /** A Stalker portal: its address (as the provider wrote it) and the MAC address the provider registered. */
    /** [box]: the serial number and device ID some portals check ([app.dayiplayer.data.stalker.StalkerBox]), or null. */
    suspend fun addStalker(name: String, portal: String, mac: String, userAgent: String? = null, box: String? = null): Long =
        db.playlists().insert(
            PlaylistEntity(name = name, type = PlaylistType.STALKER, url = portal.trim(), xtreamUser = mac, xtreamPass = box, userAgent = userAgent.blankToNull()),
        )

    suspend fun updateStalker(id: Long, name: String, portal: String, mac: String, userAgent: String?, box: String? = null) = edit(id) {
        it.copy(name = name.trim().ifEmpty { it.name }, url = portal.trim(), xtreamUser = mac, xtreamPass = box, userAgent = userAgent.blankToNull())
    }

    /** Saves edited details; the next sync uses them (favorites and history follow the channels' stable keys). */
    suspend fun updateM3uUrl(id: Long, name: String, url: String, epgUrl: String?, userAgent: String?) = db.withTransaction {
        edit(id) { it.copy(name = name.trim().ifEmpty { it.name }, url = url.trim(), epgUrl = epgUrl.blankToNull(), userAgent = userAgent.blankToNull()) }
        // A panel link's (get.php) films and series play with its login only. A link without one takes them away now:
        // the next library update may fail and would leave titles that cannot play.
        if (xtreamCredentialsFromM3uUrl(url.trim()) == null) { db.vod().deleteMovies(id); db.vod().deleteSeries(id); db.vod().deleteFilmGenres(id) }
    }

    /** Names editor: saves the lists and renames the playlist's channels right away. */
    suspend fun setNameEditor(id: Long, prefixes: String?, suffixes: String?) {
        edit(id) { it.copy(namePrefixes = prefixes.blankToNull(), nameSuffixes = suffixes.blankToNull()) }
        val p = db.playlists().get(id) ?: return
        renameAll(p, plainNames())
    }

    /**
     * "Tidier channel names" turned on or off ([on]): every playlist's names again (renames kept), and the rows that
     * only separate the list ("##### UK SPORTS #####") hidden, or shown again.
     */
    suspend fun applyPlainNames(on: Boolean) {
        for (p in db.playlists().all()) {
            renameAll(p, on)
            db.channels().setSeparatorsHidden(p.id, on, db.channels().nameRows(p.id).filter { NameEditor.isSeparator(it.originalName ?: it.name) }.map { it.id })
        }
    }

    /**
     * "Show HD, FHD and 4K copies as one channel": finds the copies among channels stored while it was off. Asked at each start
     * too (nothing to do then), as the setting can also come from another device or a backup.
     */
    suspend fun findCopies() = withContext(Dispatchers.Default) {
        for (p in db.playlists().all()) {
            val rows = db.channels().withoutMergeKey(p.id).ifEmpty { null } ?: continue
            val found = rows.map { r -> (r.originalName ?: r.name).let { Triple(r.id, ChannelCopies.key(it, r.groupName), ChannelCopies.quality(it)) } }
            db.withTransaction { for ((id, key, quality) in found) db.channels().setMergeKey(id, key, quality) }
        }
    }

    /** What to load from a playlist (Live TV, Movies, Series); the next update follows it. */
    suspend fun setLoad(id: Long, live: Boolean, movies: Boolean, series: Boolean) = edit(id) { it.copy(loadLive = live, loadMovies = movies, loadSeries = series) }

    /** "Match guides more loosely" turned on or off: every playlist's channels matched to their guides again. */
    suspend fun relinkGuides(loose: Boolean, idOnly: Boolean) {
        for (p in db.playlists().all()) app.dayiplayer.data.sync.EpgLinker(db, clock, loose, idOnly).relink(p.id)
    }

    private suspend fun renameAll(p: PlaylistEntity, plain: Boolean) {
        val pre = NameEditor.parse(p.namePrefixes)
        val suf = NameEditor.parse(p.nameSuffixes)
        db.withTransaction {
            for (row in db.channels().nameRows(p.id)) {
                if (row.renamed) continue
                val cleaned = NameEditor.clean(row.originalName ?: row.name, pre, suf, plain)
                if (cleaned != row.name) db.channels().setName(row.id, cleaned, renamed = false)
            }
        }
    }

    suspend fun updateM3uFile(id: Long, name: String, uri: String, epgUrl: String?) = edit(id) {
        it.copy(name = name.trim().ifEmpty { it.name }, url = uri, epgUrl = epgUrl.blankToNull())
    }

    /** [preferHls] / [userAgent] null = keep as is; a blank User-Agent clears it. */
    suspend fun updateXtream(id: Long, name: String, creds: XtreamCredentials, preferHls: Boolean? = null, userAgent: String? = null, backups: String? = null) = edit(id) {
        it.copy(
            name = name.trim().ifEmpty { it.name },
            xtreamServer = XtreamUrls.normalizeServer(creds.server),
            xtreamUser = creds.username.trim(),
            xtreamPass = creds.password,
            preferHls = preferHls ?: it.preferHls,
            userAgent = if (userAgent == null) it.userAgent else userAgent.blankToNull(),
            xtreamBackupServers = if (backups == null) it.xtreamBackupServers else backupList(backups),
        )
    }

    private suspend fun edit(id: Long, change: (PlaylistEntity) -> PlaylistEntity) {
        val p = db.playlists().get(id) ?: return
        val changed = change(p)
        db.playlists().update(changed.copy(lastError = null))
        if (changed.url != p.url) removeOwnFile(p.url)
    }

    /** Playlist first, then its guide. Guide failures are recorded per source and never fail the playlist. */
    fun sync(playlistId: Long): Flow<SyncProgress> = channelFlow {
        send(SyncProgress.Channels(0))
        try {
            syncLock.withLock { playlistSyncer.sync(playlistId) { trySend(SyncProgress.Channels(it)) } }
            send(SyncProgress.Guide(0))
            guideLock.withLock { epgSyncer.syncForPlaylist(playlistId) { trySend(SyncProgress.Guide(it)) } }
            send(SyncProgress.Done)
            EventLog.note("Playlist", "$playlistId loaded")
            syncLibraryLater(playlistId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            EventLog.note("Playlist", "$playlistId failed: ${e.message ?: e.javaClass.simpleName}")
            send(SyncProgress.Failed(e.message ?: "Sync failed"))
        }
    }

    /** Why a playlist's films or series last failed to load, by playlist. */
    val libraryProblems: kotlinx.coroutines.flow.StateFlow<Map<Long, String>> =
        librarySyncer?.problems ?: kotlinx.coroutines.flow.MutableStateFlow(emptyMap())

    /** Loads Movies & Series again in the background (the empty tab's Try again). */
    fun reloadLibrary(playlistId: Long) = syncLibraryLater(playlistId)

    private fun syncLibraryLater(playlistId: Long) {
        val syncer = librarySyncer ?: return
        scope?.launch {
            // Providers often refuse a list while the channels, the guide or another device are loading from the same account
            // (0.9.0 loads them side by side): one more try a little later, so films don't stay missing until the next update.
            for (attempt in 0..1) {
                if (attempt > 0) kotlinx.coroutines.delay(RETRY_LIBRARY_MS)
                val loaded = libraryLock.withLock { runCatching { syncer.sync(playlistId) } }
                if (loaded.isSuccess || db.playlists().get(playlistId) == null) break
            }
        }
    }

    suspend fun refreshGuide(playlistId: Long) = guideLock.withLock { epgSyncer.syncForPlaylist(playlistId) }

    /** The guide update running now (any of them: Settings, the daily one, a playlist's), null when none. */
    val guideProgress get() = epgSyncer.progress

    /** The playlist's channels only (a restore applies its channel choices to them; the guide can come later). */
    suspend fun syncChannels(playlistId: Long) = syncLock.withLock { playlistSyncer.sync(playlistId) {} }

    /** After a restore or a sync: the guide and Movies & Series of each playlist (or of [only] these), in the background. */
    fun loadGuidesAndLibraries(only: List<Long>? = null) {
        scope?.launch { for (p in db.playlists().all()) if (only == null || p.id in only) { runCatching { refreshGuide(p.id) }; syncLibraryLater(p.id) } }
    }

    private val RETRY_LIBRARY_MS = 45_000L

    @Volatile private var guideLastsUntil = 0L

    /**
     * Providers often publish the guide one day at a time. When what is stored ends within 3 hours,
     * fetch it again — at most once an hour — so tomorrow appears as soon as the provider has it.
     */
    suspend fun refreshGuideIfRunningOut(playlistId: Long): Boolean {
        val now = clock()
        // Finding the guide's end scans the whole programme table; once it is known to last, skip until then.
        if (now < guideLastsUntil) return false
        val latest = db.epg().latestStop() ?: return false
        if (latest > now + 3 * 3_600_000L) { guideLastsUntil = latest - 3 * 3_600_000L; return false }
        val lastUpdate = db.epg().sourcesFor(playlistId).mapNotNull { it.lastSyncAt }.maxOrNull() ?: 0L
        if (now - lastUpdate < 3_600_000L) return false
        runCatching { refreshGuide(playlistId) }
        return true
    }

    val epgSources = db.epg().observeSources()

    suspend fun addEpgSource(url: String): Long {
        val clean = url.trim()
        val name = clean.substringAfter("://").substringBefore('/').ifBlank { "Guide" }
        val priority = (db.epg().observeSources().first().filter { it.origin == EpgOrigin.MANUAL }.maxOfOrNull { it.priority } ?: -1) + 1
        return db.epg().insertSource(EpgSourceEntity(url = clean, name = name, origin = EpgOrigin.MANUAL, priority = priority))
    }

    suspend fun renameEpgSource(id: Long, name: String) {
        val clean = name.trim().takeIf { it.isNotEmpty() } ?: return
        db.epg().source(id)?.let { db.epg().updateSource(it.copy(name = clean)) }
    }

    /**
     * Turns a guide source off or on, also the playlist's own (GitHub #54: its guide kept the channels from the one
     * the viewer added). The channels are linked again at once; an updated guide follows on the next update.
     */
    suspend fun setEpgSourceEnabled(id: Long, enabled: Boolean, loose: Boolean = false, idOnly: Boolean = false) {
        db.epg().source(id)?.let { db.epg().updateSource(it.copy(enabled = enabled)) }
        relinkGuides(loose, idOnly)
    }

    /** Moves an added guide link one place up or down: when two links have the same channel, the higher one wins. */
    suspend fun moveEpgSource(id: Long, up: Boolean) {
        val manual = db.epg().observeSources().first().filter { it.origin == EpgOrigin.MANUAL }.toMutableList()
        val i = manual.indexOfFirst { it.id == id }
        val j = if (up) i - 1 else i + 1
        if (i < 0 || j !in manual.indices) return
        java.util.Collections.swap(manual, i, j)
        db.withTransaction { manual.forEachIndexed { k, s -> db.epg().setSourcePriority(s.id, k) } }
    }

    /** "Clear guide data": every programme goes and the guide loads again from scratch. */
    suspend fun clearGuide(playlistId: Long) = guideLock.withLock {
        val sources = db.epg().observeSources().first()
        db.withTransaction { sources.forEach { db.epg().deleteProgrammes(it.id) } }
        sources.forEach { s -> db.epg().source(s.id)?.let { db.epg().updateSource(it.copy(lastSyncAt = null)) } }
        epgSyncer.syncForPlaylist(playlistId)
    }

    suspend fun deleteEpgSource(id: Long) {
        db.withTransaction {
            db.epg().deleteProgrammes(id)
            db.epg().deleteChannels(id)
            db.epg().deleteSource(id)
        }
    }

    suspend fun channelCount(playlistId: Long): Int = db.channels().count(playlistId)

    /** Off: the playlist stays saved, but nothing of it is shown, updated, offered for switching or used as a backup. */
    suspend fun setEnabled(playlistId: Long, on: Boolean) = db.playlists().setEnabled(playlistId, on)

    /** Moves a playlist one place up or down in Settings and in the playlist switcher. */
    suspend fun move(playlistId: Long, up: Boolean) = db.withTransaction {
        val list = db.playlists().all().toMutableList()
        val i = list.indexOfFirst { it.id == playlistId }
        val j = if (up) i - 1 else i + 1
        if (i < 0 || j !in list.indices) return@withTransaction
        java.util.Collections.swap(list, i, j)
        // Negative positions: playlists added later (position 0) still come last.
        list.forEachIndexed { k, p -> db.playlists().setSortIndex(p.id, k - list.size) }
    }

    suspend fun clearHistory(playlistId: Long) = db.history().clear(playlistId)

    suspend fun syncAll() {
        val enabled = db.playlists().all().filter { it.enabled }.map { it.id }
        syncLock.withLock { for (id in enabled) runCatching { playlistSyncer.sync(id) } }
        guideLock.withLock { runCatching { epgSyncer.syncPlaylists(enabled) } } // shared guide links download once
        libraryLock.withLock { for (id in enabled) runCatching { librarySyncer?.sync(id) } }
    }

    /**
     * The scheduled update (background job, and once when Dayi Player starts): playlists that are due
     * under [mode], then the guide. At start the guide only updates when [guideOnStart] is on and it
     * is over an hour old, or when a playlist was just reloaded.
     */
    suspend fun scheduledUpdate(mode: PlaylistUpdate, atStart: Boolean, guideOnStart: Boolean, again: Boolean = false) {
        val enabled = db.playlists().all().filter { it.enabled }
        val now = clock()
        val due = enabled.filter { SyncScheduler.playlistDue(mode, it.lastSyncAt, now, atStart, appUpdatedAt()) }
        // Only playlists that did reload bring the guide along: one whose server is gone stays due, and its failed reload
        // made every start and every return from the home screen download all the guides again (Fire TV reports 280–295).
        val reloaded = syncLock.withLock { due.filter { p -> runCatching { playlistSyncer.sync(p.id) }.isSuccess } }
        if (!atStart || again || reloaded.isNotEmpty() || SyncScheduler.shouldSyncOnStart(guideOnStart, oldestGuideUpdate(enabled), now)) {
            // An update that was stopped and goes on leaves what it already loaded (report 734: it never got to the end).
            val since = if (again && reloaded.isEmpty()) now - SyncScheduler.AGAIN_MS else now
            guideLock.withLock { runCatching { epgSyncer.syncPlaylists(enabled.map { it.id }, loadedSince = since) } } // shared guide links download once
        }
        libraryLock.withLock { for (p in reloaded) runCatching { librarySyncer?.sync(p.id) } }
    }

    /** Is there anything for the start-up update to do? */
    suspend fun needsStartSync(mode: PlaylistUpdate, guideOnStart: Boolean): Boolean {
        val enabled = db.playlists().all().filter { it.enabled }
        val now = clock()
        return enabled.any { SyncScheduler.playlistDue(mode, it.lastSyncAt, now, atStart = true, appUpdatedAt()) } ||
            (enabled.isNotEmpty() && SyncScheduler.shouldSyncOnStart(guideOnStart, oldestGuideUpdate(enabled), now))
    }

    /** When the least recently updated guide source of these playlists was updated; null if one never was. */
    private suspend fun oldestGuideUpdate(playlists: List<PlaylistEntity>): Long? {
        val sources = playlists.flatMap { db.epg().sourcesFor(it.id) }.filter { it.enabled }
        if (sources.isEmpty()) return playlists.minOfOrNull { it.lastSyncAt ?: return null }
        // A source that keeps failing (HTTP 512 on a Fire TV, reports 283–295) never gets a newer time: it isn't counted while
        // others work, or every start and wake downloaded all the other guides again. The scheduled update still tries it.
        return sources.filter { it.lastError == null }.ifEmpty { sources }.minOf { it.lastSyncAt ?: return null }
    }

    /**
     * Waits for a playlist load that may be writing this playlist's channels, but not for ever: one that hangs (a
     * stuck link, a picture picked as the playlist file) must not leave a playlist that can't be deleted (GitHub #90).
     * A load that ends after the delete leaves nothing behind (the syncers check that their playlist still exists).
     */
    suspend fun delete(playlistId: Long) {
        // A second tap while it runs starts no second delete.
        if (playlistId in deleting.getAndUpdate { it + playlistId }) return
        try { deleteOnce(playlistId) } finally { deleting.update { it - playlistId } }
    }

    private suspend fun deleteOnce(playlistId: Long) {
        // The playlist row first, in one short write: it stays deleted even if Dayi Player is closed a moment later, and a load
        // still running sees it gone. Its channels, films and guide follow in small writes; what a close cuts off there is
        // cleared at the next start (deleteLeftovers). GitHub #217: all in one write, a 780 000-channel playlist kept the
        // database busy (adding a playlist waited) and closing Dayi Player meanwhile brought the playlist back.
        val guide = db.epg().autoSource(playlistId)?.id
        val url = db.playlists().get(playlistId)?.url
        db.playlists().delete(playlistId)
        // tryLock, not lock() inside a timeout: a timeout landing just after lock() succeeded would keep the lock.
        val started = System.nanoTime()
        var locked = syncLock.tryLock()
        while (!locked && System.nanoTime() - started < deleteWaitMs * 1_000_000) {
            kotlinx.coroutines.delay(50)
            locked = syncLock.tryLock()
        }
        if (!locked) EventLog.note("Playlist", "$playlistId deleted while a load was still running")
        try {
            deleteRows(playlistId, guide, url)
        } finally {
            if (locked) syncLock.unlock()
        }
    }

    /**
     * What a cut-off delete left (Dayi Player closed while a big playlist's rows were going): rows of playlists and guides that
     * are gone. Run once at start, in the background. Each is checked again just before it goes: a playlist or guide added
     * meanwhile keeps its rows.
     */
    suspend fun deleteLeftovers() = withContext(Dispatchers.IO) {
        val sql = db.openHelper.readableDatabase
        val live = db.playlists().all().mapTo(HashSet()) { it.id }
        val gone = HashSet<Long>()
        for (table in listOf("channel", "movie", "series")) distinctIds(sql, table, "playlistId").filterTo(gone) { it > 0 && it !in live }
        val cleared = gone.count { id -> db.playlists().get(id) == null && run { deleteRows(id, db.epg().autoSource(id)?.id); true } }
        // A playlist's own guide whose playlist is gone (its delete stopped before the guide went).
        val autoGuides = ArrayList<Pair<Long, Long>>()
        sql.query("SELECT id, playlistId FROM epg_source WHERE origin = 'AUTO' AND playlistId IS NOT NULL").use { c -> while (c.moveToNext()) autoGuides += c.getLong(0) to c.getLong(1) }
        for ((src, owner) in autoGuides) if (owner !in live && db.playlists().get(owner) == null) deleteGuide(src)
        // Programmes a guide load wrote after its source was deleted.
        val sources = HashSet<Long>()
        sql.query("SELECT id FROM epg_source").use { c -> while (c.moveToNext()) sources += c.getLong(0) }
        for (id in distinctIds(sql, "programme", "sourceId").filter { it !in sources }) if (db.epg().source(id) == null) db.deleteInBatches("programme", "sourceId", id)
        if (cleared > 0) EventLog.note("Playlist", "Cleared what $cleared deleted playlist(s) left behind")
    }

    /** The playlist's rows: the big tables a few thousand rows per write, so other writes (a new playlist) get in between. */
    private suspend fun deleteRows(playlistId: Long, guide: Long?, url: String? = null) = withContext(Dispatchers.IO) {
        guide?.let { deleteGuide(it) }
        db.deleteInBatches("channel", "playlistId", playlistId)
        db.deleteInBatches("movie", "playlistId", playlistId)
        db.deleteInBatches("series", "playlistId", playlistId)
        db.withTransaction {
            db.vod().deleteFilmGenres(playlistId)
            db.vod().clearProgress(playlistId)
            db.vod().clearMarks(playlistId)
            db.vod().uncache(LibraryRepository.NEXT_UP, "$playlistId:")
            db.vod().clearPrefs(playlistId)
            db.organise().clearMembersOfPlaylist(playlistId)
            db.organise().rehomeCustomGroups(playlistId)
            db.organise().clearCustomGroups(playlistId)
            db.organise().clearGroupPrefs(playlistId)
            db.organise().clearLinksOfPlaylist(playlistId)
            db.organise().clearLoneLinks()
            db.favorites().clear(playlistId)
            db.history().clear(playlistId)
            db.playlists().delete(playlistId)
        }
        removeOwnFile(url)
    }

    /** Deletes the app's copy of a playlist file once no playlist reads it. A file of the viewer's own is never touched. */
    private suspend fun removeOwnFile(url: String?) {
        val file = File(url?.removePrefix("file://") ?: return)
        if (file.parentFile?.name != ownFiles?.name || file.name in usedFileNames()) return
        ownFiles?.let { File(it, file.name).delete() }
    }

    /**
     * Copies left by playlists deleted in earlier versions. Not while there is no playlist at all (a database that had to
     * start over must not take the files with it), and not one just written, whose playlist is about to be added.
     */
    suspend fun removeLeftoverFiles(olderThanMs: Long = 3_600_000L) {
        val files = ownFiles?.listFiles()?.takeIf { it.isNotEmpty() } ?: return
        if (db.playlists().all().isEmpty()) return
        val used = usedFileNames()
        val before = System.currentTimeMillis() - olderThanMs
        files.filter { it.name !in used && it.lastModified() <= before }.forEach { it.delete() }
    }

    private suspend fun usedFileNames(): Set<String> = db.playlists().all().mapNotNullTo(HashSet()) { p -> p.url?.let { File(it).name } }

    /** [column]'s values in [table], one index step each (a scan of millions of programmes is seconds on a TV). */
    private fun distinctIds(sql: androidx.sqlite.db.SupportSQLiteDatabase, table: String, column: String): List<Long> {
        val out = ArrayList<Long>()
        var last = Long.MIN_VALUE
        while (true) {
            last = sql.query("SELECT `$column` FROM `$table` WHERE `$column` > ? ORDER BY `$column` LIMIT 1", arrayOf<Any?>(last))
                .use { c -> if (c.moveToFirst()) c.getLong(0) else null } ?: break
            out += last
        }
        return out
    }

    private suspend fun deleteGuide(sourceId: Long) {
        db.deleteInBatches("programme", "sourceId", sourceId)
        db.withTransaction {
            db.epg().deleteChannels(sourceId)
            db.epg().deleteSource(sourceId)
        }
    }

    /** The panel's account details (expiry, connections); Xtream playlists, Stalker portals and M3U links that are a panel's get.php. */
    suspend fun xtreamAccount(playlistId: Long): XtreamAccount? = withContext(Dispatchers.IO) {
        val p = db.playlists().get(playlistId) ?: return@withContext null
        if (p.type == PlaylistType.STALKER) {
            return@withContext stalker.expires(p.url ?: return@withContext null, p.xtreamUser ?: return@withContext null, p.userAgent, p.xtreamPass)
                ?.let { XtreamAccount(status = null, expiresAtMs = it, maxConnections = null, activeConnections = null, authorized = true, allowedFormats = emptyList()) }
        }
        val creds = runCatching { LibraryRepository.libraryCreds(p) }.getOrNull() ?: return@withContext null
        runCatching { http.getOrThrow(XtreamUrls.api(creds), p.userAgent, "Account").use { XtreamJson.account(it.body.source()) } }.getOrNull()
    }

    private val panel = PanelConnections(http)

    /** The open streams according to the provider's web panel; null for the many providers without one. */
    suspend fun panelConnections(playlistId: Long): Int? = withContext(Dispatchers.IO) {
        val p = db.playlists().get(playlistId) ?: return@withContext null
        val creds = runCatching { LibraryRepository.libraryCreds(p) }.getOrNull() ?: return@withContext null
        panel.count(creds, p.userAgent)
    }

    companion object {
        /** A file that ships with the app, as a playlist's address. */
        const val ASSET_PREFIX = "file:///android_asset/"

        /** Open movies (Creative Commons) to try the player with: the first screen's "Try free demo channels". */
        const val DEMO_URI = ASSET_PREFIX + "demo.m3u"
        private const val PROBE_MS = 6_000L
        private const val CONVERT_PROBE_MS = 15_000L
        private val HLS_OUTPUT = Regex("""[?&]output=(hls|m3u8)(&|$)""", RegexOption.IGNORE_CASE)
    }

    private fun String?.blankToNull() = this?.trim()?.takeIf { it.isNotEmpty() }
}

/** A "playlistId:stableKey" setting entry (locked channel, display mode) after the playlist's channels moved to [keys]. */
fun rekeyedEntry(entry: String, playlistId: Long, keys: Map<String, String>): String {
    val prefix = "$playlistId:"
    if (!entry.startsWith(prefix)) return entry
    val moved = keys[entry.removePrefix(prefix)] ?: return entry
    return prefix + moved
}
