package app.dayiplayer

import android.content.Context
import android.net.Uri
import android.util.Xml
import app.dayiplayer.data.ChannelRepository
import app.dayiplayer.data.PlaylistRepository
import app.dayiplayer.data.SettingsStore
import app.dayiplayer.data.db.DayiPlayerDatabase
import app.dayiplayer.data.sync.EpgSyncer
import app.dayiplayer.data.sync.HttpClients
import app.dayiplayer.data.sync.PlaylistSyncer
import app.dayiplayer.player.PlayerController
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient

/** Hand-wired app-wide dependencies. Created once by [DayiPlayerApp]; everything is lazy so startup stays cheap. */
class AppGraph(context: Context) {
    private val appContext = context.applicationContext

    val db: DayiPlayerDatabase by lazy { DayiPlayerDatabase.create(appContext) }
    val http: OkHttpClient by lazy { HttpClients.create() }
    /** Album cover lookup (iTunes) shared by the Radio screen and the background notification, so a song is asked for once. */
    val covers: app.dayiplayer.data.radio.CoverArtClient by lazy { app.dayiplayer.data.radio.CoverArtClient(http) }
    /** Sync between devices (Settings → Sync). */
    val deviceSync: app.dayiplayer.data.backup.DeviceSyncManager by lazy { app.dayiplayer.data.backup.DeviceSyncManager(this, appContext) }
    val settings: SettingsStore by lazy { SettingsStore.create(appContext) }
    val appScope: CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate +
            // e.g. storage full while saving watch history: log it, keep playing.
            kotlinx.coroutines.CoroutineExceptionHandler { _, e -> android.util.Log.w("Dayi Player", "Background task failed", e) },
    )
    val channels: ChannelRepository by lazy { ChannelRepository(db, sortSetting = settings.settings.map { it.channelSort }, favoritesSort = settings.settings.map { it.favoritesSort }, repeatsAsSources = settings.settings.map { it.repeatsAsSources }, mergeQualities = settings.settings.map { it.mergeQualities }, plainNames = settings.settings.map { it.plainChannelNames }) }
    /** Long press of Back: return to fullscreen from anywhere (TiviMate's "Long Back"). */
    /** A channel picked on the TV home screen (playlist id, channel key), until the app opens it. */
    val openChannel = kotlinx.coroutines.flow.MutableStateFlow<Pair<Long, String>?>(null)
    /** A film or episode picked in the home screen's Watch Next row (playlist id, item key): its page opens. */
    val openTitle = kotlinx.coroutines.flow.MutableStateFlow<Pair<Long, String>?>(null)
    /** A programme reminder that is due while the app is on screen. */
    val reminderDue = kotlinx.coroutines.flow.MutableStateFlow<app.dayiplayer.data.Reminder?>(null)
    /** A backup file opened from a file manager: Dayi Player asks whether to restore it. */
    /** A sync code opened from the phone's camera (server, null for ours, and code): Settings → Sync asks before it is used. */
    val pairRequest = kotlinx.coroutines.flow.MutableStateFlow<Pair<String?, String>?>(null)
    /** A backup to ask about: a file, or one in the cloud ([app.dayiplayer.data.backup.CloudBackup.uri]). */
    val restoreRequest = kotlinx.coroutines.flow.MutableStateFlow<android.net.Uri?>(null)
    /** "Who's watching?" is open (Settings → Profiles: at start and from the side menu). */
    val askProfile = kotlinx.coroutines.flow.MutableStateFlow(false)
    /** Sports → Watch in multi-view: the game's channel for the tile beside the one on screen (taken once). */
    val multiViewExtra = kotlinx.coroutines.flow.MutableStateFlow<app.dayiplayer.data.db.ChannelEntity?>(null)
    /** Ask Dayi Player → "show these together": the channels for multi-view's tiles, in order (taken once). */
    val multiViewChannels = kotlinx.coroutines.flow.MutableStateFlow<List<app.dayiplayer.data.db.ChannelEntity>>(emptyList())
    /** A screen asked for from outside the interface (a sports notification tapped while Dayi Player is open). */
    val openScreen = kotlinx.coroutines.flow.MutableSharedFlow<app.dayiplayer.ui.Screen>(extraBufferCapacity = 4)
    val longBack = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** "Ask Dayi Player": the AI assistant with the viewer's own key (Settings → AI assistant). */
    val assistant: app.dayiplayer.data.ai.Assistant by lazy { app.dayiplayer.data.ai.Assistant(this, appContext) }
    /** AI subtitles: text subtitles translated by the viewer's AI service (Settings → AI assistant, off by default). */
    val subtitleTranslator: app.dayiplayer.data.ai.SubtitleTranslator by lazy { app.dayiplayer.data.ai.SubtitleTranslator(this) }

    init { hookLiveCaptions(); hookStalkerLinks() }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun hookLiveCaptions() { app.dayiplayer.data.ai.LiveCaptions.graph = this }

    /** Movies & Series (Xtream). */
    val library: app.dayiplayer.data.LibraryRepository by lazy { app.dayiplayer.data.LibraryRepository(db, http, stalker, trackers.states.map { it[app.dayiplayer.data.Tracker.SIMKL] }) }
    val profiles: app.dayiplayer.data.Profiles by lazy { app.dayiplayer.data.Profiles(db, settings) }
    val meta: app.dayiplayer.data.MetaRepository by lazy {
        val version = runCatching { appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName }.getOrNull() ?: "1"
        app.dayiplayer.data.MetaRepository(db, http, settings, "$APP_PLAIN_NAME v$version")
    }

    /** Simkl, only once the viewer connects an account (Settings → API keys). */
    val trackers: app.dayiplayer.data.Trackers by lazy {
        app.dayiplayer.data.Trackers(http, settings, java.io.File(appContext.noBackupFilesDir, "trackers"), BuildConfig.VERSION_NAME)
    }

    /** Scores and fixtures from ESPN, only once the viewer turns them on (Settings → Sports). */
    val scores: app.dayiplayer.data.SportsScores by lazy { app.dayiplayer.data.SportsScores(db, http, settings, guideVersion = { channels.guideVersion().first() }) }
    /** The newer version there is, and its APK (builds with SELF_UPDATE). */
    val updates: app.dayiplayer.data.update.Updates by lazy { app.dayiplayer.data.update.Updates(appContext, http, settings, appScope) }
    val goals: app.dayiplayer.data.GoalWatch by lazy { app.dayiplayer.data.GoalWatch(settings, scores) }

    /** Stalker portals; their channels' links are made at play time, on the player's loading thread. */
    val stalker: app.dayiplayer.data.stalker.StalkerPortal by lazy { app.dayiplayer.data.stalker.StalkerPortal(http) }

    /** GitHub #142: the earlier days of a portal channel's archive, read when its programme list opens. */
    val stalkerPastDays: app.dayiplayer.data.stalker.StalkerPastDays by lazy { app.dayiplayer.data.stalker.StalkerPastDays(db) { stalker } }

    val player: PlayerController by lazy { PlayerController(appContext, http, settings, channels, appScope) }

    /** At the app's start, not the player's: a recording that starts by itself has no player (report 594). */
    private fun hookStalkerLinks() {
        app.dayiplayer.data.stalker.StalkerLinks.resolve = { link ->
            app.dayiplayer.data.stalker.StalkerLinks.link(link)?.let { l ->
                val p = kotlinx.coroutines.runBlocking { db.playlists().get(l.playlistId) }
                if (p?.url != null && p.xtreamUser != null && app.dayiplayer.data.stalker.StalkerLinks.refused.remove(l.playlistId)) stalker.renew(p.url, p.xtreamUser, p.xtreamPass)
                if (p?.url == null || p.xtreamUser == null) null
                else when (l.kind) {
                    // GitHub #108 (films and episodes) and #111 (the archive).
                    "vod" -> stalker.vodLink(p.url, p.xtreamUser, l.cmd, l.episode, p.userAgent, p.xtreamPass)
                    "archive" -> l.channelId?.let { ch -> l.startSec?.let { start -> stalker.archiveLink(p.url, p.xtreamUser, ch, start, p.userAgent, p.xtreamPass) } }
                    else -> stalker.link(p.url, p.xtreamUser, l.cmd, p.userAgent, p.xtreamPass, preferOwn = app.dayiplayer.data.stalker.StalkerLinks.prefersOwn(l))
                }
            }
        }
        app.dayiplayer.data.stalker.StalkerLinks.stillHere = { link ->
            app.dayiplayer.data.stalker.StalkerLinks.link(link)?.let { l ->
                val p = kotlinx.coroutines.runBlocking { db.playlists().get(l.playlistId) }
                if (p?.url != null && p.xtreamUser != null && !stalker.stillHere(p.url, p.xtreamUser, p.userAgent, p.xtreamPass)) {
                    app.dayiplayer.data.EventLog.note("Stalker", "the portal didn't answer the box's \"still here\" call")
                }
            }
        }
        app.dayiplayer.data.stalker.StalkerLinks.headers = { link ->
            app.dayiplayer.data.stalker.StalkerLinks.parse(link)?.let { (playlistId, _) ->
                val p = kotlinx.coroutines.runBlocking { db.playlists().get(playlistId) }
                if (p?.url == null || p.xtreamUser == null) null else app.dayiplayer.data.stalker.StalkerLinks.boxHeaders(p.url, p.xtreamUser)
            }.orEmpty()
        }
    }

    val playlists: PlaylistRepository by lazy {
        PlaylistRepository(
            db = db,
            http = http,
            playlistSyncer = PlaylistSyncer(db, http, openLocal = ::openLocal, skipHiddenGroups = { settings.settings.first().skipHiddenGroups }, oneNumberForRepeats = { settings.settings.first().oneNumberForRepeats }, plainNames = { settings.settings.first().plainChannelNames }, looseGuideMatch = { settings.settings.first().looseGuideMatch }, guideIdOnly = { settings.settings.first().guideIdOnly }, stalker = stalker, mergeCopies = { settings.settings.first().mergeQualities }),
            epgSyncer = EpgSyncer(db, http, newPullParser = { Xml.newPullParser() }, pastDays = { settings.settings.first().epgPastDays }, descriptions = { settings.settings.first().guideDescriptions }, looseMatch = { settings.settings.first().looseGuideMatch }, idOnlyMatch = { settings.settings.first().guideIdOnly }, channelOffsets = { app.dayiplayer.data.GuideOffsets.decode(settings.settings.first().guideOffsets) }, stalker = stalker),
            librarySyncer = app.dayiplayer.data.sync.LibrarySyncer(db, http, stalker = stalker),
            scope = appScope,
            ownFiles = java.io.File(appContext.filesDir, "playlists"),
            stalker = stalker,
            appUpdatedAt = { appContext.packageManager.getPackageInfo(appContext.packageName, 0).lastUpdateTime },
            plainNames = { settings.settings.first().plainChannelNames },
            onRekeyed = { id, keys ->
                settings.update { st ->
                    st.copy(
                        lockedChannels = st.lockedChannels.mapTo(HashSet()) { app.dayiplayer.data.rekeyedEntry(it, id, keys) },
                        channelDisplayModes = st.channelDisplayModes.mapKeys { (k, _) -> app.dayiplayer.data.rekeyedEntry(k, id, keys) },
                    )
                }
            },
        )
    }

    private fun openLocal(uri: String): InputStream = when {
        // The demo playlist ships with the app, so it also opens on a device it was synced or restored to.
        uri.startsWith(PlaylistRepository.ASSET_PREFIX) -> appContext.assets.open(uri.removePrefix(PlaylistRepository.ASSET_PREFIX))
        uri.startsWith("content://") -> requireNotNull(appContext.contentResolver.openInputStream(Uri.parse(uri))) { "Cannot open $uri" }
        else -> File(uri.removePrefix("file://")).inputStream()
    }
}
