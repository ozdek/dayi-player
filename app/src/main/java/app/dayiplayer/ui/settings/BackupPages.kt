// Settings page: Backup, to a file or the cloud, and restoring one.
package app.dayiplayer.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.BuildConfig
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Restores the backup at [uri] (its playlists' channels load first), then restarts the screens; [done] gets what went
 * wrong, or null. The guides and Movies & Series load afterwards in the background: waiting for a big guide kept the dialog up
 * for many minutes (GitHub #45).
 */
internal fun restoreBackup(graph: app.dayiplayer.AppGraph, activity: android.app.Activity, uri: android.net.Uri, done: (problem: String?) -> Unit) {
    graph.appScope.launch {
        val problem = runCatching {
            val code = app.dayiplayer.data.backup.CloudBackup.codeIn(uri)
            val json = if (code != null) app.dayiplayer.data.backup.CloudBackup(graph.http).load(code) else app.dayiplayer.data.backup.BackupFiles.read(activity, uri)
            restoreJson(graph, json)
        }.exceptionOrNull()?.let { cloudProblem(it) ?: t("Couldn't read this backup") }
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
            done(problem)
            if (problem == null) activity.recreate()
        }
    }
}

/** A backup's data, settings and channels; then the guides and films in the background. */
internal suspend fun restoreJson(graph: app.dayiplayer.AppGraph, json: String) {
    graph.player.stop()
    app.dayiplayer.data.backup.Backup(graph.db, graph.settings, BuildConfig.VERSION_NAME).restore(json) { id -> graph.playlists.syncChannels(id) }
    graph.playlists.loadGuidesAndLibraries()
}

/** A backup file opened from a file manager: restore it, or not. */
@Composable
internal fun RestoreBackupDialog(uri: android.net.Uri, onClose: () -> Unit) {
    val graph = LocalGraph.current
    val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusSoon(first) }
    // Back closes it, also while restoring (that goes on, and the screens restart when it's done): on a TV the dialog
    // had no way out (GitHub #45).
    androidx.activity.compose.BackHandler { onClose() }
    app.dayiplayer.ui.organise.DialogFrame(t("Restore this backup?"), "restore_backup_dialog", onDismiss = { onClose() }) {
        Caption(
            when {
                problem != null -> problem.orEmpty()
                busy -> t("Restoring… loading your channels")
                else -> t("It replaces the playlists, favourites and settings on this TV.")
            },
        )
        if (!busy) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionButton(t("Restore"), {
                    val a = activity ?: return@ActionButton
                    busy = true
                    problem = null
                    restoreBackup(graph, a, uri) { p -> busy = false; problem = p; if (p == null) onClose() }
                }, Modifier.focusRequester(first), primary = true, tag = "restore_backup_confirm")
                ActionButton(t("Cancel"), onClose, tag = "restore_backup_cancel")
            }
        }
    }
}

/** A backup in a list: its date, and for one made by itself, the update it was made before. */
internal fun backupLabel(name: String): String {
    val (date, version) = app.dayiplayer.data.backup.BackupFiles.parts(name)
    return if (version == null) date else date + " · " + tf("before update %s", version)
}

@Composable
internal fun BackupRows() {
    val graph = LocalGraph.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val activity = context as? android.app.Activity
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var backups by remember { mutableStateOf(emptyList<app.dayiplayer.data.backup.BackupFile>()) }
    var confirm by remember { mutableStateOf<android.net.Uri?>(null) }
    val backup = remember { app.dayiplayer.data.backup.Backup(graph.db, graph.settings, BuildConfig.VERSION_NAME) }
    LaunchedEffect(Unit) { backups = app.dayiplayer.data.backup.BackupFiles.list(context) }

    fun restore(uri: android.net.Uri) {
        busy = true
        status = t("Restoring… loading your channels")
        restoreBackup(graph, activity ?: return, uri) { problem -> busy = false; if (problem != null) status = problem }
    }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) confirm = uri
    }
    val writePermission = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }

    Heading(t("Backup"))
    Caption(t("Backups include your playlist logins — keep the file private."))
    if (BuildConfig.SELF_UPDATE) Caption(t("A backup is also saved by itself before the app installs an update."))
    // Design A: one panel of rows (back up, restore from a file, each saved backup, move), not a line of buttons.
    NavRow(t("Back up now"), {
            if (busy) return@NavRow
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q &&
                androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) { writePermission.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE); return@NavRow }
            scope.launch {
                // A save that fails says so, with the reason (it said "Couldn't read this backup", Reddit), and logs it.
                status = runCatching {
                    val where = app.dayiplayer.data.backup.BackupFiles.save(context, backup.toJson())
                    tf("Saved to %s", where) + if (where.startsWith("Android/data/")) " " +
                        t("This TV doesn't let apps save in Download, so it's in Dayı Player's own folder, which goes if Dayı Player is uninstalled: copy it elsewhere to keep it.") else ""
                }
                    .getOrElse { e ->
                        app.dayiplayer.data.EventLog.note("Backup", "save failed: $e")
                        tf("Couldn't save the backup: %s", e.message ?: e.javaClass.simpleName)
                    }
                backups = app.dayiplayer.data.backup.BackupFiles.list(context)
            }
        }, tag = "backup_now")
    val openPicker: () -> Unit = {
        // Report #158: Fire TV has no file picker.
        runCatching { pick.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }.onFailure { status = t("This device can't pick a file.") }
    }
    var browsing by remember { mutableStateOf(false) }
    val onTv = LocalFormFactor.current == FormFactor.TV
    // TVs: Tiviate's own folders, which the remote can use (Reddit, Sir-3842: Fire TV's picker showed the file but couldn't select it).
    NavRow(t("Restore a backup"), { if (onTv) browsing = true else openPicker() }, tag = "backup_pick", caption = t("Choose a file…"))
    if (browsing) app.dayiplayer.ui.welcome.BackupBrowserDialog({ browsing = false; confirm = it }, { browsing = false }) { browsing = false; openPicker() }
    backups.take(5).forEach { f ->
        NavRow(t("Restore") + ": " + backupLabel(f.name), { confirm = f.uri }, tag = "backup_restore_${f.name}")
    }
    // Moving to the renamed app on Google Play (owner, 8 Dec 2026): the whole backup handed straight to it.
    app.dayiplayer.data.backup.AppMove.newPackage?.let { pkg ->
        val name = app.dayiplayer.data.backup.AppMove.newName ?: pkg
        NavRow(tf("Move everything to %s", name), {
            if (busy) return@NavRow
            scope.launch {
                val sent = runCatching { app.dayiplayer.data.backup.AppMove.send(context, backup.toJson(), pkg) }.getOrDefault(false)
                if (!sent) status = tf("Install %s from Google Play, then try again.", name)
            }
        }, tag = "backup_move", caption = tf("Sends your playlists, favourites, channel changes, film progress and settings straight to %s. Recordings stay here.", name))
    }
    status?.let { Caption(it) }
    confirm?.let { uri ->
        Column(Modifier.fillMaxWidth().background(Tokens.Cell, Tokens.corners(RoundedCornerShape(24.dp))).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(t("Restore this backup?"), style = TextStyle(color = Tokens.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold))
            Caption(t("It replaces the playlists, favourites and settings on this TV."))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionButton(t("Restore"), { confirm = null; restore(uri) }, primary = true, tag = "backup_confirm")
                // One of the backups listed here (not a file picked elsewhere): it can be deleted too (Reddit).
                if (backups.any { it.uri == uri }) ActionButton(t("Delete"), {
                    confirm = null
                    scope.launch {
                        status = if (app.dayiplayer.data.backup.BackupFiles.delete(context, uri)) t("Backup deleted")
                            else t("Couldn't delete this backup. Delete it with a file manager.")
                        backups = app.dayiplayer.data.backup.BackupFiles.list(context)
                    }
                }, tag = "backup_delete", icon = androidx.compose.material.icons.Icons.Rounded.Delete)
                ActionButton(t("Cancel"), { confirm = null }, tag = "backup_cancel")
            }
        }
    }
}

/** Backup → the backup kept on our server for six hours, and restoring one with its code. */
@Composable
internal fun CloudBackupRows() {
    val graph = LocalGraph.current
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    val cloud = remember { app.dayiplayer.data.backup.CloudBackup(graph.http) }
    // The app's scope: leaving the page while it is sent must not lose the code.
    fun work(what: suspend () -> Unit) { if (!busy) graph.appScope.launch(kotlinx.coroutines.Dispatchers.Main) { busy = true; try { what() } finally { busy = false } } }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(settings.cloudBackupUntil) {
        now = System.currentTimeMillis()
        val left = settings.cloudBackupUntil - now
        if (left > 0) { kotlinx.coroutines.delay(left); now = System.currentTimeMillis() }
    }
    val code = app.dayiplayer.data.backup.CloudBackup.current(settings, now)

    Heading(t("Cloud backup"))
    NavRow(t("Back up to the cloud"), {
        work {
            status = t("Sending…")
            status = runCatching {
                val before = app.dayiplayer.data.backup.CloudBackup.current(settings)
                val new = cloud.save(app.dayiplayer.data.backup.Backup(graph.db, graph.settings, BuildConfig.VERSION_NAME).toJson())
                graph.settings.update { it.copy(cloudBackupCode = new, cloudBackupUntil = System.currentTimeMillis() + app.dayiplayer.data.backup.CloudBackup.KEEP_MS) }
                // Its code isn't shown any more. If this fails, it goes by itself.
                if (before != null) runCatching { cloud.delete(before) }
            }.exceptionOrNull()?.let { e ->
                app.dayiplayer.data.EventLog.note("Backup", "cloud backup failed: $e")
                cloudProblem(e) ?: tf("Couldn't save the backup: %s", e.message ?: e.javaClass.simpleName)
            }
        }
    }, tag = "backup_cloud", caption = t("Encrypted on this device and kept on our server for 6 hours. You get a code and a QR code to restore it on other devices."))
    if (code != null) CloudBackupCode(code, settings.cloudBackupUntil) {
        work {
            status = runCatching { cloud.delete(code) }.fold(
                { graph.settings.update { it.copy(cloudBackupCode = null, cloudBackupUntil = 0) }; t("Backup deleted") },
                { e -> cloudProblem(e) ?: e.message ?: e.javaClass.simpleName },
            )
        }
    }
    NavRow(t("Restore with a code"), { typing = true }, tag = "backup_code")
    status?.let { Caption(it) }
    if (typing) RestoreCodeDialog { typing = false }
}
