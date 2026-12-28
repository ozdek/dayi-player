package app.dayiplayer.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dayiplayer.core.qr.QrCode
import app.dayiplayer.data.PhoneLink
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * "Easier with your phone": the address, a QR code that opens it with the code filled in, and the code. What the
 * phone sends goes to [onReceive] (on the main thread); the page is served only while this panel is shown.
 */
@Composable
fun PhonePanel(
    form: PhoneLink.Form, onReceive: suspend (Map<String, String>) -> Unit, modifier: Modifier = Modifier,
    /** Organise from your phone: the page's questions, answered as JSON (on the page's own thread). */
    onAsk: (suspend (Map<String, String>) -> String)? = null,
    /** For [PhoneLink.Form.TEXT]: the box's name on the phone's page, and whether it hides what is typed. */
    text: PhoneLink.TextField = PhoneLink.TextField(),
) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val receive by rememberUpdatedState(onReceive)
    val ask by rememberUpdatedState(onAsk)
    var status by remember { mutableStateOf<String?>(null) }
    val link = remember(form) {
        PhoneLink(form, onAsk = if (onAsk == null) null else { fields -> kotlinx.coroutines.runBlocking { ask?.invoke(fields) ?: "{}" } }, text = text, context = context) { fields ->
            scope.launch(Dispatchers.Main) {
                status = t("Received from your phone.")
                receive(fields)
            }
        }
    }
    DisposableEffect(link) {
        link.start()
        onDispose { link.stop() }
    }
    val code by link.code.collectAsState()
    // The network can come up after the panel opens (Ethernet or Wi-Fi still connecting): look again every few seconds.
    var address by remember { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(link) {
        while (true) {
            val now = kotlinx.coroutines.withContext(Dispatchers.IO) {
                if (link.address() != null && link.port != 0) link.address() else {
                    // Not serving yet (no address when it opened): start again now that there may be one.
                    link.stop()
                    if (link.start()) link.address() else null
                }
            }
            if (now != address) address = now
            kotlinx.coroutines.delay(3_000)
        }
    }
    // A rounded panel as in Settings: a phone badge and title, the steps, the code beside the QR in a pill.
    Column(
        modifier.background(Tokens.Surface, androidx.compose.foundation.shape.RoundedCornerShape(24.dp)).padding(18.dp).testTag("phone_panel"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RowIcon(androidx.compose.material.icons.Icons.Rounded.Smartphone)
            Text(t("Easier with your phone"), style = TextStyle(color = Tokens.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold))
        }
        val address = address
        if (address == null) {
            Text(t("Connect this TV to your Wi-Fi or network to send the details from a phone."), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
            return@Column
        }
        // The code comes first: on a TV with large text the steps below can run past the bottom of the screen, and this
        // column does not scroll with the remote (report: no QR code on the Xtream screen).
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            QrImage("$address/?code=$code", 108.dp, Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).testTag("phone_qr"))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(address, modifier = Modifier.testTag("phone_address"), style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold))
                Text(t("Code"), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
                Text(
                    code,
                    modifier = Modifier.background(Tokens.Selected, Tokens.PillShape).padding(horizontal = 14.dp, vertical = 2.dp).testTag("phone_code"),
                    style = TextStyle(color = Tokens.Cyan, fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp),
                )
            }
        }
        Step(1, t("Connect your phone to the same Wi-Fi as this TV."))
        Step(2, t("Scan the code with the phone's camera, or open this address in its browser:"))
        Step(3, t("Enter the code shown here (scanning fills it in)."))
        Step(4, when (form) {
            PhoneLink.Form.PLAYLIST -> t("Send your login, a link or an M3U file. The playlist then loads here.")
            PhoneLink.Form.KEYS -> t("Paste your keys and send them. They're saved and checked here.")
            PhoneLink.Form.SCENERY_KEYS, PhoneLink.Form.DRIVE_KEY, PhoneLink.Form.WEBDAV, PhoneLink.Form.GUIDE_LINK, PhoneLink.Form.UDP_PROXY, PhoneLink.Form.USER_AGENT, PhoneLink.Form.OPENSUBTITLES -> t("Paste the details and send them. They fill the fields on this screen.")
            PhoneLink.Form.TEXT -> t("Type it on the phone and send it. It fills the box on this screen.")
            PhoneLink.Form.ORGANISE, PhoneLink.Form.SYNC -> t("Hide, rename and move groups and channels on the phone; changes show here at once.")
            PhoneLink.Form.BACKGROUND -> t("Choose a photo or a colour and send it. It shows here at once.")
            PhoneLink.Form.ASK -> t("Type, or speak with your phone's microphone: the TV answers here and on screen.")
        })
        status?.let { Text(it, modifier = Modifier.testTag("phone_status"), style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold)) }
    }
}

/**
 * QR entry for a key or secret field group on a TV: the same [PhonePanel], shown only on a TV (a phone has its own
 * keyboard and paste). [onReceive] gets the non-empty trimmed values by field name; empty ones are left out.
 */
@Composable
fun PhoneKeyEntry(form: PhoneLink.Form, modifier: Modifier = Modifier, onReceive: suspend (Map<String, String>) -> Unit) {
    if (app.dayiplayer.ui.LocalFormFactor.current != app.dayiplayer.ui.FormFactor.TV) return
    PhonePanel(form, { f -> onReceive(f.mapValues { it.value.trim() }.filterValues { it.isNotEmpty() }) }, modifier.fillMaxWidth())
}

/**
 * Type into one box with the phone: a small QR button beside a focused [TvTextField] opens this. The phone's page has
 * that one box (named [label], hiding the text when [secret]); what it sends goes to [onValue], and the window closes.
 */
@Composable
fun PhoneTextDialog(label: String, secret: Boolean, hint: String, onValue: (String) -> Unit, onDismiss: () -> Unit) {
    val first = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) { app.dayiplayer.ui.player.focusSoon(first) }
    androidx.compose.ui.window.Dialog(onDismiss, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.width(620.dp).background(Tokens.Surface, Tokens.Shape).padding(24.dp).testTag("phone_text_dialog"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PhonePanel(
                PhoneLink.Form.TEXT,
                { f -> onValue(f["value"].orEmpty().let { if (secret) it else it.trim() }) },
                Modifier.fillMaxWidth(),
                text = PhoneLink.TextField(label, secret, hint),
            )
            ActionButton(t("Cancel"), onDismiss, Modifier.focusRequester(first), tag = "phone_text_cancel")
        }
    }
}

@Composable
private fun Step(n: Int, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(22.dp).background(Tokens.Selected, CircleShape), contentAlignment = Alignment.Center) {
            Text("$n", style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Bold))
        }
        Text(text, modifier = Modifier.fillMaxWidth(), style = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize))
    }
}

/** [text] as a QR code: dark modules on white, with the quiet zone phones need around it. */
@Composable
fun QrImage(text: String, size: Dp, modifier: Modifier = Modifier) {
    val grid = remember(text) { QrCode.encode(text) } ?: return
    Canvas(modifier.size(size).semantics { contentDescription = text }) {
        val quiet = 4
        val n = grid.size + 2 * quiet
        val cell = this.size.width / n
        drawRect(Color.White)
        for (y in grid.indices) for (x in grid.indices) {
            if (grid[y][x]) drawRect(Color.Black, topLeft = Offset((x + quiet) * cell, (y + quiet) * cell), size = Size(cell + 0.5f, cell + 0.5f))
        }
    }
}
