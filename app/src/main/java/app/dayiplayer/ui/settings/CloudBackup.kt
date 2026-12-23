package app.dayiplayer.ui.settings

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.dayiplayer.data.backup.CloudBackup
import app.dayiplayer.data.backup.NoCloudBackup
import app.dayiplayer.data.backup.SyncCode
import app.dayiplayer.data.backup.SyncProblem
import app.dayiplayer.data.backup.syncProblem
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.QrImage
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.components.TvTextField
import app.dayiplayer.ui.organise.DialogFrame
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import java.util.Date

/** The code and QR code of the backup that is on the server until [untilMs], and deleting it sooner. */
@Composable
internal fun CloudBackupCode(code: String, untilMs: Long, onDelete: () -> Unit) {
    val until = DateFormat.getTimeFormat(LocalContext.current).format(Date(untilMs))
    InfoRow(t("Code for your other devices"), caption = tf("On the other device, choose Settings → Backup → Restore with a code, or scan the QR code with your phone. The backup is deleted at %s.", until)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            QrImage(CloudBackup.link(code), 120.dp)
            Text(SyncCode.shown(code), modifier = Modifier.testTag("backup_cloud_code"), style = TextStyle(color = Tokens.Cyan, fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp))
        }
    }
    NavRow(t("Delete from the server"), onDelete, tag = "backup_cloud_delete", danger = true)
}

/** Why a cloud backup couldn't be sent or fetched, in words a viewer can act on; null for anything else. */
internal fun cloudProblem(e: Throwable): String? = when {
    e is NoCloudBackup -> t("No backup for this code. It is mistyped, or older than 6 hours.")
    else -> when (syncProblem(e)) {
        SyncProblem.BUSY -> t("The server is full or busy. Try again later.")
        SyncProblem.UNREACHABLE -> t("Couldn't reach the server. Check the internet connection.")
        else -> null
    }
}

/** Takes a cloud backup's code; the app then asks whether to restore it, as with a backup file. */
@Composable
internal fun RestoreCodeDialog(onClose: () -> Unit) {
    val graph = LocalGraph.current
    val length = CloudBackup.CODE_LENGTH
    var typed by remember { mutableStateOf("") }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusSoon(first) }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        DialogFrame(t("Restore with a code"), "restore_code_dialog", onDismiss = onClose) {
            TvTextField(
                t("Code from your other device"), SyncCode.shown(typed), { typed = SyncCode.clean(it, length) },
                Modifier.fillMaxWidth().focusRequester(first), tag = "restore_code_field", hint = "XXXX-XXXX-XXXX", keyboardType = KeyboardType.Ascii,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionButton(t("Restore"), {
                    if (typed.length == length) { onClose(); graph.restoreRequest.value = CloudBackup.uri(typed) }
                }, primary = true, tag = "restore_code_go")
                ActionButton(t("Cancel"), onClose, tag = "restore_code_cancel")
            }
        }
    }
}
