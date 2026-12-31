package app.dayiplayer.ui.components

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import app.dayiplayer.data.update.DownloadProblem
import app.dayiplayer.data.update.Release
import app.dayiplayer.data.update.UpdateChecker
import app.dayiplayer.data.update.WhatsNew
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The update being offered, drawn by the app root over whatever screen is open. */
object UpdatePrompt {
    var release by mutableStateOf<Release?>(null)
    /** TV, after an update: the Telegram channel invitation with its QR code. */
    var telegramInvite by mutableStateOf(false)
    /** After an update: what the new version brings ("What's new"), shown before the invitation. */
    var whatsNew by mutableStateOf<List<WhatsNew.Item>>(emptyList())
}

const val TELEGRAM_URL = "https://t.me/firetvturk"

/** "Join our channel for technical support": a QR code to scan with a phone, shown once after each update. */
@Composable
fun TelegramInviteDialog(onClose: () -> Unit) {
    androidx.activity.compose.BackHandler { onClose() }
    val ok = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusSoon(ok) }
    Box(Modifier.fillMaxSize().background(Tokens.Scrim).testTag("telegram_invite").scrimDismiss(onClose), contentAlignment = Alignment.Center) {
        Row(
            Modifier.width(720.dp).background(Tokens.Surface, Tokens.Shape).panelNoDismiss().padding(28.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            QrImage(TELEGRAM_URL, 200.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(t("Join our Telegram channel"), style = TextStyle(color = Tokens.Text, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.Bold))
                Text(t("For technical support, we are waiting for you on our Telegram channel. Scan the code with your phone."), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize))
                Text("t.me/firetvturk", style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.BodySize, fontWeight = FontWeight.Medium))
                ActionButton(t("Close"), onClose, modifier = Modifier.focusRequester(ok), primary = true, tag = "telegram_close")
            }
        }
    }
}

/** "Version X is available": Install opens the installer, after the download if the APK isn't here yet; Later asks again after a day. */
@Composable
fun UpdateDialog(release: Release, onClose: () -> Unit) {
    val graph = LocalGraph.current
    // Closed in any way (Later, Back, a tap beside it): the question rests for a day.
    val later = {
        graph.appScope.launch { graph.updates.later(release) }
        onClose()
    }
    androidx.activity.compose.BackHandler { later() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var downloading by remember { mutableStateOf(false) }
    val progress by graph.updates.progress.collectAsStateWithLifecycle()
    var ready by remember(release) { mutableStateOf(false) }
    LaunchedEffect(release, downloading) { ready = withContext(Dispatchers.IO) { graph.updates.ready(release) != null } }
    var message by remember { mutableStateOf<String?>(null) }
    val install = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusSoon(install) }
    var busy by remember { mutableStateOf(false) }
    fun installUpdate() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                downloading = true
                message = null
                val apk = try {
                    graph.updates.apk(release)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("Dayi Player", "Update download failed", e)
                    app.dayiplayer.data.EventLog.problem("Update", "download failed: " + e.javaClass.simpleName)
                    message = downloadFailed(e)
                    return@launch
                } finally {
                    downloading = false
                }
                // A backup of what works now, before the new version touches it. A backup that fails doesn't hold the update back.
                backUpBeforeUpdate(context, graph, release.version)
                try {
                    if (!UpdateChecker.install(context, apk)) {
                        message = t("Allow Dayı Player to install apps, then press Install again.") +
                            "\n" + t("Fire TV: Settings → My Fire TV → Developer options → Install unknown apps → Dayı Player.")
                    }
                } catch (e: Exception) {
                    Log.w("Dayi Player", "Update installer failed", e)
                    app.dayiplayer.data.EventLog.problem("Update", "installer failed: " + e.javaClass.simpleName)
                    message = t("Couldn't open the installer") + "\n" + errorLine(e)
                }
            } finally {
                busy = false
            }
        }
    }
    // Android 9 and older: without it the backup only goes to the app's own folder, which goes with an uninstall.
    // Asked once here; the update goes on whatever the answer.
    val storage = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { installUpdate() }
    val body = @Composable {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = Tokens.Cyan)
                Text(tf("Version %s is available", release.version), style = TextStyle(color = Tokens.Text, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.Bold))
            }
            if (release.notes.isNotBlank()) {
                Text(plainNotes(release.notes), maxLines = 8, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
            }
            if (downloading && !ready) {
                Text(tf("Downloading… %d%%", progress), style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize))
                ProgressLine(progress / 100f, Modifier.fillMaxWidth())
            } else if (ready) {
                Text(t("Downloaded and ready to install."), modifier = Modifier.testTag("update_ready"), style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize))
            }
            message?.let { Text(it, style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.CaptionSize)) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionButton(t("Install"), {
                    if (busy) return@ActionButton
                    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q &&
                        androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED
                    ) storage.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    else installUpdate()
                }, modifier = Modifier.focusRequester(install), primary = true, tag = "update_install")
                ActionButton(t("Later"), { later() }, tag = "update_later")
            }
    }
    if (usesBottomSheets()) {
        BottomSheet(later, "update_dialog") { Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) { body() } }
        return
    }
    Box(Modifier.fillMaxSize().background(Tokens.Scrim).testTag("update_dialog").scrimDismiss(later), contentAlignment = Alignment.Center) {
        Column(Modifier.width(620.dp).background(Tokens.Surface, Tokens.Shape).panelNoDismiss().padding(28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { body() }
    }
}

/** Saves everything the viewer set up to a backup file; nothing to save without a playlist. Failures are only logged. */
internal suspend fun backUpBeforeUpdate(context: android.content.Context, graph: app.dayiplayer.AppGraph, version: String) {
    try {
        if (graph.db.playlists().all().isEmpty()) return
        val json = app.dayiplayer.data.backup.Backup(graph.db, graph.settings, app.dayiplayer.BuildConfig.VERSION_NAME).toJson()
        val where = app.dayiplayer.data.backup.BackupFiles.saveBeforeUpdate(context, json, version)
        app.dayiplayer.data.EventLog.note("Backup", "before update $version: saved to $where")
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        app.dayiplayer.data.EventLog.note("Backup", "before update $version failed: $e")
    }
}

/** The newer version for the menus' "New version" mark; none while the automatic check is off. OK on it asks about installing. */
@Composable
fun newVersion(): Release? {
    if (!app.dayiplayer.BuildConfig.SELF_UPDATE) return null
    val graph = LocalGraph.current
    val settings by graph.settings.screenSettings.collectAsStateWithLifecycle(graph.settings.latest)
    val found by graph.updates.found.collectAsStateWithLifecycle()
    return found?.takeIf { settings.checkUpdates && it.offeredTo(settings.testBuilds) }
}

/** What went wrong with the download, what to do about it, and the error itself for a screenshot sent to the developer. */
internal fun downloadFailed(e: Throwable): String = listOfNotNull(
    t("Couldn't download the update"),
    when (UpdateChecker.problem(e)) {
        DownloadProblem.CERTIFICATE -> t("This device doesn't trust the download server's certificate. Check the device's date and time. If they are right, download the new version with a browser: github.com/ozdek/dayi-player")
        DownloadProblem.STORAGE -> t("There isn't enough free space on this device.")
        DownloadProblem.CONNECTION -> t("Couldn't reach the server. Check the internet connection.")
        DownloadProblem.OTHER -> null
    },
    errorLine(e),
).joinToString("\n")

/** The error in one short line, e.g. "SSLHandshakeException: Trust anchor for certification path not found." */
internal fun errorLine(e: Throwable): String =
    listOfNotNull(e.javaClass.simpleName, e.message?.lineSequence()?.firstOrNull()?.takeIf { it.isNotBlank() }).joinToString(": ").take(160)

/** Release notes as plain text: links show their label, and Markdown marks (#, *, >, `) go. */
internal fun plainNotes(markdown: String): String = markdown
    .replace(Regex("""\[([^\]]+)]\([^)]*\)"""), "$1")
    .lines().joinToString("\n") { it.trimStart('>', '#', ' ').replace(Regex("[*`]"), "").trimEnd() }
    .replace(Regex("\n{3,}"), "\n\n")
    .trim()
