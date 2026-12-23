package app.dayiplayer.data.backup

import android.content.Context
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import app.dayiplayer.AppGraph
import app.dayiplayer.BuildConfig
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.PhoneLink
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/** Sync between devices (Settings → Sync): the store the settings name, this device's side, and automatic syncs. */
class DeviceSyncManager(private val graph: AppGraph, private val context: Context) {
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running
    private val _lastProblem = MutableStateFlow<Pair<SyncProblem, String>?>(null)
    /** Why the last sync failed (and the error's text), or null after one that worked (GitHub #92). */
    val lastProblem: StateFlow<Pair<SyncProblem, String>?> = _lastProblem
    private val lock = Mutex()
    @Volatile private var lastAutoAt = 0L

    /** Playlists a sync brought whose channels are on their way: their choices aren't in place yet. */
    private val loading = MutableStateFlow(emptySet<Long>())
    val loadingPlaylists: StateFlow<Set<Long>> = loading

    val side = object : SyncSide {
        private fun backup() = Backup(graph.db, graph.settings, BuildConfig.VERSION_NAME)
        override suspend fun snapshot() = backup().snapshot()
        override suspend fun apply(json: String) {
            val taken = backup().applySyncRows(json)
            if (taken.reload.isEmpty() && !taken.guides) return
            // New playlists load after the sync, not in it: a slow provider must not hold up the other devices' changes.
            loading.update { it + taken.reload }
            graph.appScope.launch {
                for (id in taken.reload) {
                    runCatching { graph.playlists.syncChannels(id) }
                    runCatching { backup().applySyncChoices(taken) { it == id } }
                    loading.update { it - id }
                }
                // Their guide and films too (Reddit, n8th8n: after a sync the channels had no programmes until "Update guide now").
                graph.playlists.loadGuidesAndLibraries(taken.reload.takeIf { !taken.guides })
            }
        }
        override suspend fun absent(channels: Set<Pair<Long, String>>): Set<Pair<Long, String>> {
            val now = loading.value
            return backup().absent(channels) + channels.filter { it.first in now }
        }
        override suspend fun isEmpty() = graph.db.playlists().all().isEmpty()
    }

    /** In files, not in the settings: they hold a whole setup, and the settings are read at every start. */
    private val bases = object : SyncBases {
        private fun file(storeId: String) = java.io.File(java.io.File(context.filesDir, "sync").apply { mkdirs() }, SyncEngine.sha256(storeId).take(32) + ".json")
        override suspend fun get(storeId: String): String? = file(storeId).takeIf { it.exists() }?.let { f ->
            runCatching { f.readText().also { JSONObject(it) } }.getOrNull()
        }
        override suspend fun set(storeId: String, state: String) {
            val f = androidx.core.util.AtomicFile(file(storeId))
            val out = f.startWrite()
            try { out.write(state.toByteArray()); f.finishWrite(out) } catch (e: java.io.IOException) { f.failWrite(out); throw e }
            // The fingerprints an older version kept have done their job.
            graph.settings.update { s ->
                val old = s.syncBases?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return@update s
                old.remove(storeId)
                s.copy(syncBases = old.takeIf { it.length() > 0 }?.toString())
            }
        }
        fun forget(storeId: String) { file(storeId).delete() }
        override suspend fun legacy(storeId: String): Pair<String?, String?> =
            graph.settings.settings.first().syncBases?.let { runCatching { JSONObject(it) }.getOrNull() }?.optJSONArray(storeId)
                ?.let { it.optString(0).ifEmpty { null } to it.optString(1).ifEmpty { null } } ?: (null to null)
    }

    /** The store the settings name; null for Wi-Fi (a device is picked each time) or when it isn't set up yet. */
    fun store(s: AppSettings): SyncStore? = when (s.syncMode) {
        "cloud" -> s.syncCloudCode?.let { cloud(s.syncCloudServer, it) }
        "webdav" -> s.syncWebdavUrl?.takeIf { it.isNotBlank() }?.let { WebDavStore(graph.http, it, s.syncWebdavUser, s.syncWebdavPass) }
        "drive" -> if (s.syncDriveClientId.isNullOrBlank() || s.syncDriveClientSecret.isNullOrBlank() || s.syncDriveRefresh.isNullOrBlank()) null
            else DriveStore(graph.http, DriveAuth(graph.http, s.syncDriveClientId, s.syncDriveClientSecret), s.syncDriveRefresh)
        "folder" -> s.syncFolder?.let { FolderStore(context, Uri.parse(it)) }
        else -> null
    }

    /** The same one while nothing changes: it knows the version it read last, and the server then needn't send it again. */
    private var cloud: Pair<Pair<String?, String>, CloudStore>? = null

    @Synchronized
    private fun cloud(server: String?, code: String): CloudStore = cloud?.takeIf { it.first == server to code }?.second
        ?: CloudStore(graph.http, server ?: CloudStore.SERVER, code, known = { bases.get(it) != null }).also { cloud = (server to code) to it }

    /** The first device: a new code, and its setup goes to the server. */
    suspend fun startCloud(server: String?): SyncResult {
        val code = SyncCode.new()
        val result = syncNow(store = cloud(server, code))
        if (result != SyncResult.FAILED) graph.settings.update { it.copy(syncMode = "cloud", syncCloudCode = code, syncCloudServer = server) }
        return result
    }

    /** Another device's [code]: null when there is no setup for it (a mistyped code must not start one of its own). */
    suspend fun joinCloud(server: String?, code: String): SyncResult? {
        val store = cloud(server, code)
        val found = runCatching { store.read() }.getOrElse { e ->
            if (e is kotlinx.coroutines.CancellationException) throw e
            _lastProblem.value = syncProblem(e) to (e.message ?: e.javaClass.simpleName)
            return SyncResult.FAILED
        }
        if (found == null) return null
        graph.settings.update { it.copy(syncMode = "cloud", syncCloudCode = code, syncCloudServer = server) }
        return syncNow(store = store)
    }

    /** This device stops syncing with the code; [delete]: the setup goes from the server too, for every device. False when that failed. */
    suspend fun leaveCloud(delete: Boolean): Boolean = lock.withLock {
        val s = graph.settings.settings.first()
        val store = s.syncCloudCode?.let { cloud(s.syncCloudServer, it) } ?: return true
        if (delete) runCatching { store.delete() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; return false }
        bases.forget(store.id)
        cloud = null
        _lastProblem.value = null
        graph.settings.update { it.copy(syncCloudCode = null, syncLastResult = null, syncLastAt = 0) }
        true
    }

    suspend fun syncNow(direction: SyncDirection = SyncDirection.AUTO, store: SyncStore? = null): SyncResult = lock.withLock {
        val target = store ?: store(graph.settings.settings.first()) ?: return SyncResult.FAILED
        _running.value = true
        try {
            var problem: Throwable? = null
            val result = SyncEngine(side, bases).sync(target, direction, onFailure = { problem = it })
            _lastProblem.value = problem?.let { syncProblem(it) to (it.message ?: it.javaClass.simpleName) }
            app.dayiplayer.data.EventLog.note("Sync", "${target.id.substringBefore(':')}: $result" + (problem?.let { " ($it)" } ?: ""))
            graph.settings.update { it.copy(syncLastAt = System.currentTimeMillis(), syncLastResult = result.name) }
            result
        } finally {
            _running.value = false
        }
    }

    /**
     * On start and when the app leaves the screen ([leaving]), and never asks (CHOOSE waits for Settings). Coming back
     * within a few minutes doesn't sync again; leaving always does, or what was watched just now stays on this device.
     */
    fun auto(leaving: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!leaving && now - lastAutoAt < AUTO_EVERY_MS) return
        lastAutoAt = now
        graph.appScope.launch {
            val s = graph.settings.settings.first()
            if (s.syncAuto && store(s) != null) syncNow()
        }
    }

    /**
     * While the app is on screen: what the viewer changes goes to the other devices shortly after. Watching alone
     * doesn't count (progress is saved all the time); that goes when the app is left.
     */
    @OptIn(kotlinx.coroutines.FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    suspend fun watch() {
        graph.settings.settings.map { it.syncAuto && store(it) != null }.distinctUntilChanged().collectLatest { on ->
            if (!on) return@collectLatest
            val rows = callbackFlow {
                val observer = object : androidx.room.InvalidationTracker.Observer(WATCHED) {
                    override fun onInvalidated(tables: Set<String>) { trySend(Unit) }
                }
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { graph.db.invalidationTracker.addObserver(observer) }
                awaitClose { graph.appScope.launch(kotlinx.coroutines.Dispatchers.IO) { graph.db.invalidationTracker.removeObserver(observer) } }
            }
            val choices = graph.settings.settings
                .map { graph.settings.exportRaw().filterKeys { k -> !app.dayiplayer.data.SettingsStore.syncLocal(k) && k != SyncSetup.PROGRAMMES } }
                .distinctUntilChanged().drop(1).map { }
            merge(rows, choices).debounce(AFTER_CHANGE_MS).collect { syncNow() }
        }
    }

    /** While Settings → Sync shows Wi-Fi: this device answers others on the network that know its code. */
    fun host(): LanHost = LanHost()

    inner class LanHost {
        private val link = PhoneLink(PhoneLink.Form.SYNC, onAsk = { fields ->
            runBlocking {
                when (fields["action"]) {
                    "sync_get" -> side.snapshot()
                    "sync_put" -> runCatching { side.apply(fields["data"].orEmpty()) }
                        .fold({ """{"ok":true}""" }, { JSONObject().put("ok", false).put("error", it.message.orEmpty()).toString() })
                    else -> "{}"
                }
            }
        }) { }
        private var registration: NsdManager.RegistrationListener? = null
        val code get() = link.code
        val name: String = android.os.Build.MODEL

        fun start(): Boolean {
            if (!link.start()) return false
            val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return true
            val info = NsdServiceInfo().apply { serviceName = name; serviceType = SERVICE_TYPE; port = link.port }
            registration = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(info: NsdServiceInfo) {}
                override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) {}
                override fun onServiceUnregistered(info: NsdServiceInfo) {}
                override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) {}
            }.also { runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, it) } }
            return true
        }

        fun stop() {
            registration?.let { r -> runCatching { (context.getSystemService(Context.NSD_SERVICE) as NsdManager).unregisterService(r) } }
            registration = null
            link.stop()
        }
    }

    data class Peer(val name: String, val address: String)

    /** Other devices on the Wi-Fi showing Settings → Sync (their names and addresses), as they are found. */
    @Suppress("DEPRECATION")
    fun peers(ownName: String): Flow<List<Peer>> = callbackFlow {
        val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
        if (nsd == null) { trySend(emptyList()); awaitClose { }; return@callbackFlow }
        val found = LinkedHashMap<String, Peer>()
        val resolving = Mutex()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) {}
            override fun onDiscoveryStopped(type: String) {}
            override fun onStartDiscoveryFailed(type: String, error: Int) {}
            override fun onStopDiscoveryFailed(type: String, error: Int) {}
            override fun onServiceLost(info: NsdServiceInfo) { found.remove(info.serviceName); trySend(found.values.toList()) }
            override fun onServiceFound(info: NsdServiceInfo) {
                if (info.serviceName == ownName) return
                // One resolve at a time (Android refuses a second while one runs).
                graph.appScope.launch {
                    resolving.withLock {
                        kotlinx.coroutines.suspendCancellableCoroutine<Unit> { done ->
                            nsd.resolveService(info, object : NsdManager.ResolveListener {
                                override fun onResolveFailed(i: NsdServiceInfo, error: Int) { if (done.isActive) done.resumeWith(Result.success(Unit)) }
                                override fun onServiceResolved(i: NsdServiceInfo) {
                                    val addresses = if (android.os.Build.VERSION.SDK_INT >= 34) i.hostAddresses else listOfNotNull(i.host)
                                    val url = peerUrl(addresses, i.port)
                                    if (url != null) { found[i.serviceName] = Peer(i.serviceName, url); trySend(found.values.toList()) }
                                    if (done.isActive) done.resumeWith(Result.success(Unit))
                                }
                            })
                        }
                    }
                }
            }
        }
        runCatching { nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
        trySend(emptyList())
        awaitClose { runCatching { nsd.stopServiceDiscovery(listener) } }
    }

    companion object {
        /**
         * The other device's address for a request: IPv4 when it has one, else IPv6 in brackets (GitHub #92: an
         * IPv6 address gave "http://fe80::1%wlan0:8723", which no request can use, so every sync failed).
         */
        fun peerUrl(addresses: List<java.net.InetAddress>, port: Int): String? {
            val address = addresses.firstOrNull { it is java.net.Inet4Address } ?: addresses.firstOrNull() ?: return null
            val host = address.hostAddress?.substringBefore('%') ?: return null
            return if (address is java.net.Inet6Address) "http://[$host]:$port" else "http://$host:$port"
        }

        const val SERVICE_TYPE = "_dayiplayer-sync._tcp"
        private const val AFTER_CHANGE_MS = 20_000L
        private val WATCHED = arrayOf("playlist", "epg_source", "channel", "favorite", "group_pref", "custom_group", "custom_group_member", "profile", "vod_mark")
        private const val AUTO_EVERY_MS = 5 * 60_000L
    }
}
