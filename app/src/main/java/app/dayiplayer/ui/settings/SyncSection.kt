package app.dayiplayer.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.ui.components.Text
import app.dayiplayer.data.backup.CloudStore
import app.dayiplayer.data.backup.CloudflareKeyRefused
import app.dayiplayer.data.backup.DriveAuth
import app.dayiplayer.data.backup.DriveCode
import app.dayiplayer.data.backup.LanStore
import app.dayiplayer.data.backup.SyncCode
import app.dayiplayer.data.backup.SyncDirection
import app.dayiplayer.data.backup.SyncProblem
import app.dayiplayer.data.backup.SyncResult
import app.dayiplayer.data.backup.SyncServerSetup
import app.dayiplayer.data.backup.SyncStore
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.RowText
import app.dayiplayer.ui.components.ToggleRow
import app.dayiplayer.ui.components.TvTextField
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val MODES = listOf("off", "cloud", "wifi", "drive", "webdav", "folder")

private fun modeLabel(mode: String) = when (mode) {
    "cloud" -> t("Encrypted, with a code")
    "wifi" -> t("Same Wi-Fi")
    "drive" -> t("Your Google Drive")
    "webdav" -> t("WebDAV (Nextcloud, a NAS)")
    "folder" -> t("A folder (Syncthing, Dropbox, USB…)")
    else -> t("Off")
}

/** What went wrong, when the last sync failed (GitHub #92): the code, the network, or the error itself. */
private fun problemLabel(p: Pair<SyncProblem, String>, mode: String) = when (p.first) {
    SyncProblem.GONE -> t("The synced setup was deleted. Make a new code.")
    SyncProblem.WRONG_CODE -> t("Sync failed: wrong code. Type the code the other device shows.")
    SyncProblem.UNREACHABLE -> if (mode != "wifi") resultLabel(SyncResult.FAILED.name).orEmpty() else t("Sync failed: the other device didn't answer. Open Settings → Sync on it, on the same Wi-Fi.")
    SyncProblem.BUSY -> t("The sync server is full or busy. Your data is safe on this device, and sync is tried again later.")
    SyncProblem.OTHER -> tf("Sync failed: %s", p.second)
}

private fun resultLabel(r: String?) = when (r) {
    SyncResult.IN_SYNC.name -> t("In sync")
    SyncResult.SENT.name -> t("This device's setup was sent")
    SyncResult.RECEIVED.name -> t("The other setup was taken")
    SyncResult.MERGED.name -> t("Changes from both devices were kept")
    SyncResult.CHOOSE.name -> t("Both devices have a setup: choose which to keep")
    SyncResult.FAILED.name -> t("Sync failed: check the connection and the login")
    else -> null
}

/**
 * Settings → Sync: one setup on all the viewer's devices: encrypted on the sync server, the same Wi-Fi, the viewer's
 * own Google Drive, WebDAV or a folder another app keeps in step.
 */
@Composable
internal fun SyncSection() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    val running by graph.deviceSync.running.collectAsStateWithLifecycle()
    val problem by graph.deviceSync.lastProblem.collectAsStateWithLifecycle()
    // A sync that asked which setup to keep: the store to answer for (Wi-Fi: the device picked).
    var choosing by remember { mutableStateOf<SyncStore?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    fun run(store: SyncStore?, direction: SyncDirection = SyncDirection.AUTO) {
        scope.launch {
            val result = graph.deviceSync.syncNow(direction, store)
            choosing = if (result == SyncResult.CHOOSE) store ?: graph.deviceSync.store(graph.settings.settings.first()) else null
            message = graph.deviceSync.lastProblem.value?.takeIf { result == SyncResult.FAILED }?.let { problemLabel(it, settings.syncMode) } ?: resultLabel(result.name)
        }
    }
    // A new device came here from the first screen: once the playlists it got have loaded, it is ready to watch.
    val nav = app.dayiplayer.ui.LocalNavigator.current
    val loading by graph.deviceSync.loadingPlaylists.collectAsStateWithLifecycle()
    var wasEmpty by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { wasEmpty = graph.db.playlists().all().isEmpty() }
    LaunchedEffect(loading, wasEmpty, running) {
        if (wasEmpty && !running && loading.isEmpty() && graph.db.playlists().all().isNotEmpty()) nav.replaceAll(app.dayiplayer.ui.Screen.Player)
    }
    SectionColumn {
        Heading(t("Sync between devices"))
        Caption(t("Keeps your playlists, favourites, groups, watch progress and settings the same on your devices, without an account with us."))
        ValueRow(t("Way to sync"), modeLabel(settings.syncMode), "setting_sync_mode") {
            graph.appScope.launch {
                graph.settings.update { it.copy(syncMode = MODES[(MODES.indexOf(it.syncMode) + 1) % MODES.size]) }
            }
            choosing = null
            message = null
        }
        when (settings.syncMode) {
            "cloud" -> CloudSync { result ->
                message = when (result) {
                    null -> t("No setup found for this code")
                    SyncResult.FAILED -> graph.deviceSync.lastProblem.value?.let { problemLabel(it, "cloud") } ?: resultLabel(result.name)
                    else -> resultLabel(result.name)
                }
                choosing = if (result == SyncResult.CHOOSE) graph.deviceSync.store(graph.settings.settings.first()) else null
            }
            "wifi" -> WifiSync(onSync = { run(it) })
            "drive" -> DriveSync()
            "webdav" -> WebDavSync()
            "folder" -> FolderSync()
        }
        if (settings.syncMode in setOf("cloud", "drive", "webdav", "folder") && graph.deviceSync.store(settings) != null) {
            ToggleRow(t("Sync by itself"), settings.syncAuto, { graph.appScope.launch { graph.settings.update { it.copy(syncAuto = !it.syncAuto) } } }, tag = "setting_sync_auto", caption = t("When the app opens, after a change and when you leave it."))
            NavRow(if (running) t("Syncing…") else t("Sync now"), { if (!running) run(null) }, tag = "setting_sync_now")
        }
        val choice = choosing
        if (choice != null) {
            Caption(t("This device and the other one were both set up before their first sync. Which setup should both keep?"))
            NavRow(t("Combine both"), { run(choice, SyncDirection.MERGE) }, tag = "setting_sync_merge")
            NavRow(t("Keep this device's setup"), { run(choice, SyncDirection.SEND) }, tag = "setting_sync_send")
            NavRow(t("Use the other setup"), { run(choice, SyncDirection.TAKE) }, tag = "setting_sync_take")
        }
        val last = problem?.takeIf { settings.syncLastResult == SyncResult.FAILED.name }?.let { problemLabel(it, settings.syncMode) } ?: resultLabel(settings.syncLastResult)
        (t("Loading your channels…").takeIf { loading.isNotEmpty() } ?: message ?: last?.takeIf { settings.syncLastAt > 0 }?.let {
            it + " · " + android.text.format.DateUtils.getRelativeTimeSpanString(settings.syncLastAt)
        })?.let { Text(it, modifier = Modifier.testTag("setting_sync_status"), style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold)) }
    }
}

/** The sync server: the first device makes a code, the others enter it. [onDone]: the first sync's result, null for a code nobody made. */
@Composable
private fun CloudSync(onDone: suspend (SyncResult?) -> Unit) {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    val asked by graph.pairRequest.collectAsStateWithLifecycle()
    val code = settings.syncCloudCode
    var busy by remember { mutableStateOf(false) }
    fun work(what: suspend () -> Unit) { if (!busy) scope.launch { busy = true; try { what() } finally { busy = false } } }
    if (code == null) {
        var typed by remember(asked) { mutableStateOf(asked?.second.orEmpty()) }
        var server by remember(asked, settings.syncCloudServer) { mutableStateOf((if (asked != null) asked?.first else settings.syncCloudServer).orEmpty()) }
        var badServer by remember { mutableStateOf(false) }
        fun connect(how: suspend (server: String?) -> SyncResult?) {
            val own = SyncCode.server(server)
            badServer = server.isNotBlank() && own == null
            if (!badServer) work { onDone(how(own)); if (graph.settings.settings.first().syncCloudCode != null) graph.pairRequest.value = null }
        }
        Caption(t("Your setup is encrypted on this device before it goes to the server; only devices with your code can read it."))
        if (asked == null) ActionButton(if (busy) t("Syncing…") else t("Make a code"), { connect { graph.deviceSync.startCloud(it) } }, tag = "sync_cloud_start", primary = true)
        TvTextField(
            t("Code from your other device"), SyncCode.shown(typed), { typed = SyncCode.clean(it) }, tag = "sync_cloud_code_field", hint = "XXXX-XXXX-XXXX-XXXX",
            keyboardType = androidx.compose.ui.text.input.KeyboardType.Ascii,
        )
        ActionButton(if (busy) t("Syncing…") else t("Connect"), {
            if (typed.length == SyncCode.LENGTH) connect { graph.deviceSync.joinCloud(it, typed) } else scope.launch { onDone(null) }
        }, tag = "sync_cloud_join", primary = asked != null)
        TvTextField(t("Your own server (optional)"), server, { server = it.trim(); badServer = false }, tag = "sync_cloud_server", hint = "https://sync.example.com")
        if (badServer) Caption(t("Enter an address starting with http:// or https://"))
        OwnServer { server = it; badServer = false }
    } else {
        InfoRow(t("Code for your other devices"), caption = t("Enter it on them in Settings → Sync, or scan the QR code with your phone. If you lose all your devices and the code, the setup can't be recovered.")) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                app.dayiplayer.ui.components.QrImage(SyncCode.link(settings.syncCloudServer ?: CloudStore.SERVER, code), 120.dp)
                Text(SyncCode.shown(code), modifier = Modifier.testTag("sync_cloud_code"), style = TextStyle(color = Tokens.Cyan, fontSize = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp))
            }
        }
        NavRow(t("Disconnect this device"), { work { graph.deviceSync.leaveCloud(delete = false) } }, tag = "sync_cloud_leave")
        var sure by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        NavRow(t("Delete from the server"), { if (!sure) sure = true else work { failed = !graph.deviceSync.leaveCloud(delete = true) } }, tag = "sync_cloud_delete", danger = true,
            caption = when { failed -> t("Sync failed: check the connection and the login"); sure -> t("Press OK again to delete it. Your devices keep what they have."); else -> null })
    }
}

/** Puts a sync server in the viewer's own Cloudflare account; [onReady] gets its address. The key is forgotten once it is used. */
@Composable
private fun OwnServer(onReady: (String) -> Unit) {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var open by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    NavRow(t("Set up your own server"), { open = !open; key = ""; note = null }, tag = "sync_own_server")
    if (!open) return
    Caption(t("The app puts a free sync server in your own Cloudflare account. Scan the code with your phone (or open the link), sign in and create the key, then paste it below. The app doesn't keep it."))
    if (app.dayiplayer.ui.LocalFormFactor.current == app.dayiplayer.ui.FormFactor.TV) app.dayiplayer.ui.components.QrImage(SyncServerSetup.KEY_PAGE, 160.dp)
    else ActionButton("dash.cloudflare.com", {
        runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(SyncServerSetup.KEY_PAGE)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }, tag = "sync_own_server_page")
    TvTextField("Cloudflare API", key, { key = it.trim() }, tag = "sync_own_server_key", password = true)
    ActionButton(if (busy) t("Sending…") else t("Set up your own server"), {
        if (!busy && key.isNotEmpty()) scope.launch {
            busy = true
            note = null
            try {
                val ready = SyncServerSetup(graph.http, SyncServerSetup.modules(context)).install(key)
                key = ""
                onReady(ready.address)
                note = if (ready.answers) t("Your server is ready. Make a code now, and delete the key at Cloudflare.") else t("Your server is set up but doesn't answer yet. Make a code in a few minutes.")
            } catch (e: CloudflareKeyRefused) {
                note = t("Cloudflare refused the key. Create a new one for a single account and paste all of it.")
            } catch (e: java.io.IOException) {
                note = tf("Sync failed: %s", e.message ?: e.javaClass.simpleName)
            } finally {
                busy = false
            }
        }
    }, tag = "sync_own_server_go")
    note?.let { Text(it, modifier = Modifier.testTag("sync_own_server_note"), style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold)) }
}

/** This device's code for the others, and the devices on the Wi-Fi to sync with (each needs the code it shows). */
@Composable
private fun WifiSync(onSync: (SyncStore) -> Unit) {
    val graph = LocalGraph.current
    val host = remember { graph.deviceSync.host() }
    var hosting by remember { mutableStateOf(false) }
    DisposableEffect(host) {
        hosting = host.start()
        onDispose { host.stop() }
    }
    val code by host.code.collectAsStateWithLifecycle()
    val peers by remember { graph.deviceSync.peers(host.name) }.collectAsStateWithLifecycle(emptyList())
    var picked by remember { mutableStateOf<app.dayiplayer.data.backup.DeviceSyncManager.Peer?>(null) }
    var theirCode by remember { mutableStateOf("") }
    // Design A: this device's code, the search and the devices found sit in the panel under "Way to sync".
    if (hosting) {
        InfoRow(tf("This device (%s), code:", host.name), caption = t("Open Settings → Sync on the other device too, on the same Wi-Fi.")) {
            Text(code, modifier = Modifier.testTag("sync_wifi_code"), style = TextStyle(color = Tokens.Cyan, fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp))
        }
    } else {
        Caption(t("Open Settings → Sync on the other device too, on the same Wi-Fi."))
    }
    if (peers.isEmpty()) InfoRow(t("Looking for other devices…"), color = Tokens.TextSecondary)
    peers.forEachIndexed { i, p ->
        NavRow(tf("Sync with %s", p.name), { picked = p; theirCode = "" }, tag = "sync_peer_$i")
    }
    picked?.let { p ->
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TvTextField(tf("The code %s shows", p.name), theirCode, { theirCode = it.filter(Char::isDigit).take(4) }, tag = "sync_peer_code", phoneEntry = false,
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)
            ActionButton(t("Sync"), {
                if (theirCode.length == 4) onSync(LanStore(graph.http, p.address, theirCode, p.name))
            }, tag = "sync_peer_go", primary = true)
        }
    }
}

/** The viewer's own Google key (docs/API_KEYS.md), then sign-in with a code on another device. */
@Composable
private fun DriveSync() {
    val graph = LocalGraph.current
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    var clientId by remember(settings.syncDriveClientId) { mutableStateOf(settings.syncDriveClientId.orEmpty()) }
    var secret by remember(settings.syncDriveClientSecret) { mutableStateOf(settings.syncDriveClientSecret.orEmpty()) }
    var code by remember { mutableStateOf<DriveCode?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    Caption(t("Your setup goes to a hidden folder in your own Google Drive that only this app can see. It needs a free key from your own Google account: see \"Sync with Google Drive\" in docs/API_KEYS.md on the project page."))
    app.dayiplayer.ui.components.PhoneKeyEntry(app.dayiplayer.data.PhoneLink.Form.DRIVE_KEY) { f ->
        f["client_id"]?.let { clientId = it }
        f["client_secret"]?.let { secret = it }
        graph.settings.update { it.copy(syncDriveClientId = clientId.ifEmpty { null }, syncDriveClientSecret = secret.ifEmpty { null }) }
    }
    TvTextField(t("Client ID"), clientId, { clientId = it.trim() }, tag = "sync_drive_client_id")
    TvTextField(t("Client secret"), secret, { secret = it.trim() }, tag = "sync_drive_secret", password = true)
    if (settings.syncDriveRefresh == null) {
        ActionButton(t("Sign in with Google"), {
            graph.appScope.launch {
                graph.settings.update { it.copy(syncDriveClientId = clientId.ifEmpty { null }, syncDriveClientSecret = secret.ifEmpty { null }) }
                error = null
                code = runCatching { DriveAuth(graph.http, clientId, secret).start() }.onFailure { e -> error = t("Google refused the key. Check the client ID and secret.") + (e.message?.let { " ($it)" } ?: "") }.getOrNull()
            }
        }, tag = "sync_drive_sign_in", primary = true)
    } else {
        NavRow(t("Sign out"), { graph.appScope.launch { graph.settings.update { it.copy(syncDriveRefresh = null) } } }, tag = "sync_drive_sign_out", caption = t("Signed in to Google Drive."))
    }
    code?.let { c ->
        Text(tf("On your phone or computer, open %s and enter:", c.url), style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize))
        Text(c.userCode, modifier = Modifier.testTag("sync_drive_code"), style = TextStyle(color = Tokens.Cyan, fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp))
        app.dayiplayer.ui.components.QrImage(c.url, 120.dp)
        LaunchedEffect(c) {
            val auth = DriveAuth(graph.http, clientId, secret)
            while (System.currentTimeMillis() < c.expiresAtMs) {
                delay(c.intervalSec * 1000L)
                val refresh = runCatching { auth.poll(c) }.getOrElse { error = t("Sign-in was cancelled or took too long."); null }
                if (refresh != null) {
                    graph.settings.update { it.copy(syncDriveRefresh = refresh) }
                    code = null
                    return@LaunchedEffect
                }
                if (error != null) { code = null; return@LaunchedEffect }
            }
            code = null
        }
    }
    error?.let { Caption(it) }
}

@Composable
private fun WebDavSync() {
    val graph = LocalGraph.current
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    var url by remember(settings.syncWebdavUrl) { mutableStateOf(settings.syncWebdavUrl.orEmpty()) }
    var user by remember(settings.syncWebdavUser) { mutableStateOf(settings.syncWebdavUser.orEmpty()) }
    var pass by remember(settings.syncWebdavPass) { mutableStateOf(settings.syncWebdavPass.orEmpty()) }
    Caption(t("A WebDAV folder you have: Nextcloud, ownCloud, a NAS or a router."))
    app.dayiplayer.ui.components.PhoneKeyEntry(app.dayiplayer.data.PhoneLink.Form.WEBDAV) { f ->
        f["url"]?.let { url = it }
        f["username"]?.let { user = it }
        f["password"]?.let { pass = it }
        graph.settings.update { it.copy(syncWebdavUrl = url.ifEmpty { null }, syncWebdavUser = user.ifEmpty { null }, syncWebdavPass = pass.ifEmpty { null }) }
    }
    TvTextField(t("Folder address"), url, { url = it.trim() }, tag = "sync_webdav_url", hint = "https://cloud.example.com/remote.php/dav/files/you/Dayi Player")
    TvTextField(t("Username"), user, { user = it.trim() }, tag = "sync_webdav_user", keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
    TvTextField(t("Password"), pass, { pass = it }, tag = "sync_webdav_pass", password = true)
    ActionButton(t("Save"), {
        graph.appScope.launch { graph.settings.update { it.copy(syncWebdavUrl = url.ifEmpty { null }, syncWebdavUser = user.ifEmpty { null }, syncWebdavPass = pass.ifEmpty { null }) } }
    }, tag = "sync_webdav_save", primary = true)
}

/** A folder from Android's picker; another app (Syncthing, Dropbox, OneDrive…) or a USB drive carries it to the other devices. */
@Composable
private fun FolderSync() {
    val graph = LocalGraph.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    var note by remember { mutableStateOf<String?>(null) }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            graph.appScope.launch { graph.settings.update { it.copy(syncFolder = uri.toString()) } }
        }
    }
    Caption(t("A folder another app keeps the same on your devices (Syncthing, Dropbox, OneDrive), or a USB drive you move."))
    NavRow(
        t("Choose a folder"), { runCatching { picker.launch(null) }.onFailure { note = t("This device can't pick a folder.") } }, tag = "sync_folder_pick",
        caption = note ?: settings.syncFolder?.let { android.net.Uri.parse(it).lastPathSegment.orEmpty() },
    )
}
