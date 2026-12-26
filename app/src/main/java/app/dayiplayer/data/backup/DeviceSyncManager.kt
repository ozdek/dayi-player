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
        suspend fun move(from: String, to: String) { get(from)?.let { set(to, it) }; forget(from) }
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
        ?: CloudStore(graph.http, server ?: CloudStore.SERVER, code, known = { bases.get(it) != null }, me = ::me).also { cloud = (server to code) to it }

    private fun file(name: String) = java.io.File(java.io.File(context.filesDir, "sync").apply { mkdirs() }, name)

    /** This device's made-up number on the list of devices; a removed one gets a new one, so that a new code lets it back in. */
    val deviceId: String
        @Synchronized get() = file("device").let { f ->
            f.takeIf { it.exists() }?.readText()?.takeIf { it.isNotBlank() } ?: java.util.UUID.randomUUID().toString().also(f::writeText)
        }

    private fun me(): CloudDevice {
        val given = runCatching { android.provider.Settings.Global.getString(context.contentResolver, "device_name") }.getOrNull()
        val model = android.os.Build.MODEL.orEmpty()
        val maker = android.os.Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
        val name = given?.takeIf { it.isNotBlank() } ?: if (model.startsWith(maker, ignoreCase = true)) model else "$maker $model"
        return CloudDevice(deviceId, name.trim().take(CloudDevices.NAME_LENGTH), System.currentTimeMillis(), app.dayiplayer.BuildConfig.VERSION_NAME)
    }

    private val _devices = MutableStateFlow(emptyList<CloudDevice>())
    /** The devices that sync with the code, this one among them, as of the last sync. */
    val devices: StateFlow<List<CloudDevice>> = _devices

    private fun cloudOf(s: AppSettings): CloudStore? = s.syncCloudCode?.let { cloud(s.syncCloudServer, it) }

    /** For the list in Settings: a device may have come or gone since the last sync here. */
    suspend fun loadDevices(): Unit = lock.withLock {
        val store = cloudOf(graph.settings.settings.first()) ?: return
        runCatching { store.read() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
        _devices.value = store.devices
    }

    /** That device stops syncing the next time it would; it keeps what it has. False when the server can't be reached. */
    suspend fun removeDevice(id: String): Boolean = changeDevices { it.remove(id, forGood = true) }

    /** The name all devices show for that one; empty: what it calls itself. False when the server can't be reached. */
    suspend fun renameDevice(id: String, name: String): Boolean =
        changeDevices { it.rename(id, name.trim().take(CloudDevices.NAME_LENGTH).trim().ifEmpty { null }) }

    private suspend fun changeDevices(how: suspend (CloudStore) -> Unit): Boolean = lock.withLock {
        val store = cloudOf(graph.settings.settings.first()) ?: return false
        val ok = runCatching { how(store) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.isSuccess
        _devices.value = store.devices
        ok
    }

    /** A one-time code to add a device with, and until when it is good. */
    data class Link(val code: String, val until: Long)

    private val _link = MutableStateFlow<Link?>(null)
    val link: StateFlow<Link?> = _link

    /** Makes a one-time code; the one before it stops working. Throws [NoCloudLinks] when the viewer's own server is too old. */
    suspend fun offerLink() {
        val s = graph.settings.settings.first()
        val links = CloudLinks(graph.http, s.syncCloudServer ?: CloudStore.SERVER)
        cancelLink()
        val until = System.currentTimeMillis() + CloudLinks.KEEP_MS
        _link.value = Link(links.offer(s.syncCloudCode ?: return), until)
    }

    suspend fun cancelLink() {
        val old = _link.value ?: return
        _link.value = null
        val server = graph.settings.settings.first().syncCloudServer ?: CloudStore.SERVER
        // Not reached: it runs out by itself.
        if (old.until > System.currentTimeMillis()) runCatching { CloudLinks(graph.http, server).cancel(old.code) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
    }

    /** The last one-time code used here and what it gave: the server hands that out only once, and joining may fail after it. */
    private var taken: Pair<String, String>? = null

    /** The first device: a new code, and its setup goes to the server. */
    suspend fun startCloud(server: String?): SyncResult {
        val code = SyncCode.new()
        val result = syncNow(store = cloud(server, code))
        if (result != SyncResult.FAILED) graph.settings.update { it.copy(syncMode = "cloud", syncCloudCode = code, syncCloudServer = server) }
        return result
    }

    /** Another device's [typed] pairing or one-time code: null when there is no setup for it (a mistyped code must not start one of its own). */
    suspend fun joinCloud(server: String?, typed: String): SyncResult? {
        var code = typed
        val found = runCatching {
            if (typed.length == SyncCode.LINK_LENGTH) {
                code = taken?.takeIf { it.first == typed }?.second ?: CloudLinks(graph.http, server ?: CloudStore.SERVER).take(typed) ?: return null
                taken = typed to code
            }
            cloud(server, code).read()
        }.getOrElse { e ->
            if (e is kotlinx.coroutines.CancellationException) throw e
            _lastProblem.value = syncProblem(e) to (e.message ?: e.javaClass.simpleName)
            return SyncResult.FAILED
        }
        if (found == null) return null
        val store = cloud(server, code)
        // The same setup under a new code: this device goes on from what it last synced, and needn't ask which to keep.
        if (bases.get(store.id) == null) CloudDevices.from(found).lastOrNull { bases.get(it) != null }?.let { bases.move(it, store.id) }
        taken = null
        graph.settings.update { it.copy(syncMode = "cloud", syncCloudCode = code, syncCloudServer = server) }
        return syncNow(store = store)
    }

    /** This device stops syncing with the code; [delete]: the setup goes from the server too, for every device. False when that failed. */
    suspend fun leaveCloud(delete: Boolean): Boolean = lock.withLock {
        val s = graph.settings.settings.first()
        val store = cloudOf(s) ?: return true
        cancelLink()
        finishChange(SyncEngine(side, bases))
        runCatching { if (delete) store.delete() else store.remove(deviceId, forGood = false) }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; if (delete) return false }
        bases.forget(store.id)
        file(LEAVING).delete()
        file("device").delete()
        cloud = null
        _devices.value = emptyList()
        _lastProblem.value = null
        graph.settings.update { it.copy(syncCloudCode = null, syncLastResult = null, syncLastAt = 0) }
        true
    }

    /**
     * A new code, for when others know the old one: the setup moves to it and is deleted under the old one, so every
     * other device needs the new code. False when it couldn't be done; nothing has changed then.
     */
    suspend fun changeCode(): Boolean = lock.withLock {
        val s = graph.settings.settings.first()
        val old = cloudOf(s) ?: return false
        if (syncHere(old) in setOf(SyncResult.FAILED, SyncResult.CHOOSE)) return false
        val code = SyncCode.new()
        val new = CloudStore(graph.http, s.syncCloudServer ?: CloudStore.SERVER, code, me = ::me)
        val ok = runCatching { new.write(CloudDevices.moved(old.read() ?: return false, old.id)) }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; _lastProblem.value = syncProblem(it) to (it.message ?: it.javaClass.simpleName) }.isSuccess
        if (!ok) return false
        cancelLink()
        bases.get(old.id)?.let { bases.set(new.id, it) }
        // From here on this device knows the new code, and which one is still to be deleted, whatever happens.
        file(LEAVING).writeText(JSONObject().put("server", s.syncCloudServer ?: JSONObject.NULL).put("code", s.syncCloudCode).toString())
        graph.settings.update { it.copy(syncCloudCode = code) }
        syncHere(cloud(s.syncCloudServer, code))
        true
    }

    /** Deletes the setup under the code [changeCode] replaced, with what other devices sent there meanwhile taken first. Tried again at every sync until it works. */
    private suspend fun finishChange(engine: SyncEngine) {
        val f = file(LEAVING).takeIf { it.exists() } ?: return
        val left = runCatching { JSONObject(f.readText()) }.getOrNull()
        // The app was closed before it took the new code: this one is still in use.
        if (left != null && left.getString("code") != graph.settings.settings.first().syncCloudCode) {
            val old = CloudStore(graph.http, if (left.isNull("server")) CloudStore.SERVER else left.getString("server"), left.getString("code"), known = { true })
            var problem: Throwable? = null
            engine.sync(old, onFailure = { problem = it })
            // Not deleted before its changes are in: the devices that sent them would take them for deleted under the new code.
            if (problem != null && problem !is SyncGone) return
            if (problem == null && runCatching { old.delete() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.isFailure) return
            bases.forget(old.id)
        }
        f.delete()
    }

    suspend fun syncNow(direction: SyncDirection = SyncDirection.AUTO, store: SyncStore? = null): SyncResult = lock.withLock {
        syncHere(store ?: store(graph.settings.settings.first()) ?: return SyncResult.FAILED, direction)
    }

    /** With [lock] held. */
    private suspend fun syncHere(target: SyncStore, direction: SyncDirection = SyncDirection.AUTO): SyncResult {
        _running.value = true
        try {
            var problem: Throwable? = null
            val engine = SyncEngine(side, bases)
            if (target is CloudStore) finishChange(engine)
            val result = engine.sync(target, direction, onFailure = { problem = it })
            val ended = problem?.let(::syncProblem)?.takeIf { it == SyncProblem.GONE || it == SyncProblem.REMOVED }
            if (target is CloudStore) {
                if (result != SyncResult.FAILED && result != SyncResult.CHOOSE) runCatching { target.checkIn() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                _devices.value = target.devices
                if (ended != null && cloudOf(graph.settings.settings.first()) === target) endCloud(ended)
            }
            _lastProblem.value = problem?.let { syncProblem(it) to (it.message ?: it.javaClass.simpleName) }
            app.dayiplayer.data.EventLog.note("Sync", "${target.id.substringBefore(':')}: $result" + (problem?.let { " ($it)" } ?: ""))
            graph.settings.update { it.copy(syncLastAt = System.currentTimeMillis(), syncLastResult = ended?.name ?: result.name) }
            return result
        } finally {
            _running.value = false
        }
    }

    /** The setup is gone or this device was removed: the old code is no use, and Settings asks for a new one. The base stays, for the same setup under a new code. */
    private suspend fun endCloud(why: SyncProblem) {
        if (why == SyncProblem.REMOVED) file("device").delete()
        cloud = null
        _link.value = null
        _devices.value = emptyList()
        graph.settings.update { it.copy(syncCloudCode = null) }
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

        /** The code that [changeCode] replaced, until its setup is deleted. */
        private const val LEAVING = "old-code.json"
        const val SERVICE_TYPE = "_dayiplayer-sync._tcp"
        private const val AFTER_CHANGE_MS = 20_000L
        private val WATCHED = arrayOf("playlist", "epg_source", "channel", "favorite", "group_pref", "custom_group", "custom_group_member", "channel_link", "profile", "vod_mark")
        private const val AUTO_EVERY_MS = 5 * 60_000L
    }
}
