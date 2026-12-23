// Settings page: About and help, with updates and the report to the developer.
package app.dayiplayer.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.testTag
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
import app.dayiplayer.ui.components.ToggleRow
import app.dayiplayer.ui.components.TvTextField
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
internal fun AboutSection() {
    var reporting by remember { mutableStateOf(false) }
    SectionColumn {
        AboutHero()
        if (BuildConfig.SELF_UPDATE) {
            Heading(t("Updates"))
            UpdateRows()
        }
        Heading(t("Help and feedback"))
        val context = androidx.compose.ui.platform.LocalContext.current
        val scope = rememberCoroutineScope()
        var logNote by remember { mutableStateOf<String?>(null) }
        NavRow(
            t("Send logs"), { scope.launch { if (!app.dayiplayer.data.Logs.share(context)) logNote = t("No app on this device can receive the log.") } }, tag = "about_send_logs",
            caption = logNote ?: t("Shares Dayi Player's recent log as a text file for a bug report. Links are cut down to their server name and logins are taken out."),
        )
        // Owner (4 Dec 2026): a report straight to the developer, also from a TV with no app to share to (GitHub #31).
        if (app.dayiplayer.data.Reports.available) {
            val graph = LocalGraph.current
            val settings by graph.settings.screenSettings.collectAsStateWithLifecycle(graph.settings.latest)
            NavRow(
                t("Send a report to the developer"), { reporting = true }, tag = "about_send_report",
                caption = t("Sends what Dayi Player did lately (what played, errors), the Dayi Player version and the device model to the developer. Logins and links are taken out."),
            )
            ToggleRow(
                t("Send crash and problem reports automatically"), settings.autoCrashReports,
                { scope.launch { graph.settings.update { it.copy(autoCrashReports = !it.autoCrashReports) } } }, tag = "setting_auto_crash_reports",
                caption = t("On by default: when Dayi Player closes unexpectedly or notices a problem of its own, a report goes to the developer by itself (what played, errors, the app and device model; logins and links are taken out). Turn it off here at any time."),
            )
            ToggleRow(
                t("Count me in the daily user number"), settings.dailyCount,
                { scope.launch { graph.settings.update { it.copy(dailyCount = !it.dailyCount) } } }, tag = "setting_daily_count",
                caption = t("On by default. While on, Dayi Player tells the developer once a day that it is in use: a random number made on this device and the Dayi Player version, nothing else. It is not linked to you or your device, and your address is not kept."),
            )
        }
        // Google Play builds: no donation links in the app (Play's payments policy), and the privacy policy linked.
        // The privacy policy, linked.
        PrivacyRow()
        Heading(t("Legal"))
        Column(Modifier.fillMaxWidth().reachableByRemote().background(Tokens.Cell, AboutPanel).padding(horizontal = 20.dp, vertical = 18.dp).testTag("about_legal"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LegalText(t("Dayi Player is a player only. It does not provide, host or store any channels, playlists or streams."))
            LegalText(t("You add your own subscription from your own provider, and you are responsible for having the right to watch it."))
            // Not in the Play build: naming another app there invites a trademark flag, and the lines above already say it.
            if (!BuildConfig.PLAY) LegalText(t("Dayi Player is an independent project. It is not affiliated with TiviMate or any IPTV provider, and contains none of their code, images or text."))
            LegalText(t("No accounts, no ads and no tracking: your logins stay on this device."))
            Text(t("Licence: GNU GPL v3.0"), style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.Medium))
            LegalText(
                t("Open-source components: AndroidX Media3 (ExoPlayer), Jetpack Compose & Compose for TV, Room, WorkManager, ") +
                    t("DataStore, Paging (Apache-2.0); OkHttp & Okio, Moshi (Apache-2.0); Coil (Apache-2.0); XZ for Java (0BSD); Kotlin (Apache-2.0); ") +
                    t("Jellyfin FFmpeg decoder and FFmpeg (GPL-3.0)."),
            )
        }
    }
    // Outside the scrolling column, like the other sections' dialogs: inside it a phone's sheet had no height to fill.
    if (reporting) ReportDialog { reporting = false }
}

private val AboutPanel get() = Tokens.corners(RoundedCornerShape(24.dp))

/**
 * A panel with nothing to press (QR codes, the legal text) that the remote can still reach: Down moves onto it, so the
 * page scrolls to it; a ring shows it is there. Without it, focus stopped at the last button and the rest stayed hidden.
 */
@Composable
private fun Modifier.reachableByRemote(): Modifier {
    var focused by remember { mutableStateOf(false) }
    return onFocusChanged { focused = it.isFocused }
        .focusable()
        .then(if (focused) Modifier.border(Tokens.FocusBorder, Tokens.Cyan, AboutPanel) else Modifier)
}

@Composable
private fun LegalText(text: String) = Text(text, style = TextStyle(color = Tokens.TextSecondary, fontSize = 13.sp, lineHeight = 19.sp))

/** The version, and which build it is when it isn't the one released (with libVLC, or for Fire OS 5); the names are not translated. */
private fun aboutVersionLabel(): String =
    BuildConfig.VERSION_NAME + (if (BuildConfig.VLC) " · VLC" else if (BuildConfig.LEGACY) " · Legacy" else "")

/** About's header (design A): the app with its version and what it is, then who made it. */
@Composable
private fun AboutHero() {
    // Up from the first row below lands on the Telegram line at the hero's foot: show the whole hero, not just that line.
    val whole = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(whole).onFocusChanged { if (it.hasFocus) scope.launch { kotlinx.coroutines.delay(60); whole.bringIntoView() } }.background(Tokens.Cell, AboutPanel).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            // The logo layer of the adaptive icon (as on the welcome screen); the Play build's resources give TVphile's.
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(app.dayiplayer.R.mipmap.ic_launcher_foreground), contentDescription = null, modifier = Modifier.size(84.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(app.dayiplayer.APP_NAME, style = TextStyle(color = Tokens.Text, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp))
                    Text(
                        aboutVersionLabel(),
                        Modifier.background(Tokens.Cyan.copy(alpha = 0.16f).compositeOver(Tokens.Surface), Tokens.PillShape).padding(horizontal = 12.dp, vertical = 4.dp),
                        style = TextStyle(color = Tokens.Cyan, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                    )
                }
                Text(t("A player for your own IPTV playlists. Dayi Player doesn't provide any channels or content."), style = TextStyle(color = Tokens.TextSecondary, fontSize = 14.sp, lineHeight = 20.sp))
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Tokens.Background))
        // Who made it.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(48.dp).background(Tokens.BrandGradient, CircleShape), contentAlignment = Alignment.Center) {
                Text("AK", style = TextStyle(color = Tokens.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold))
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(tf("Made by %s", AUTHOR_NAME), style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold))
                Text("github.com/$AUTHOR_GITHUB", style = TextStyle(color = Tokens.Cyan, fontSize = 14.sp, fontWeight = FontWeight.Medium))
                // Google Play builds update only through Play.
                Text(
                    if (BuildConfig.PLAY) tf("Source code: %s", PROJECT_URL) else tf("Source code and updates: %s", PROJECT_URL),
                    style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize),
                )
                if (LocalFormFactor.current != FormFactor.TV) Caption("Telegram: t.me/firetvturk")
            }
        }
        // TV: OK on the line shows the channel's QR code (Fire TV has no browser).
        if (LocalFormFactor.current == FormFactor.TV) {
            NavRow("Telegram", { app.dayiplayer.ui.components.UpdatePrompt.telegramInvite = true }, tag = "about_telegram", caption = "t.me/firetvturk")
        }
    }
}

/** The maker of Dayi Player, shown in Settings → About (and in the README). */
const val AUTHOR_NAME = "ozdek"
const val AUTHOR_GITHUB = "ozdek"
const val PROJECT_URL = "github.com/ozdek/dayi-player"

/** Google Play wants the privacy policy reachable in the app: a QR code on TVs (Fire TV has no browser), a button on phones. */
@Composable
private fun PrivacyRow() {
    val context = androidx.compose.ui.platform.LocalContext.current
    if (LocalFormFactor.current == FormFactor.TV) {
        Row(Modifier.fillMaxWidth().reachableByRemote().background(Tokens.Cell, AboutPanel).padding(20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            app.dayiplayer.ui.components.QrImage(PRIVACY_URL, 96.dp, Modifier.testTag("about_privacy"))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(t("Privacy policy"), style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold))
                Text(PRIVACY_URL.removePrefix("https://"), style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Medium))
            }
        }
    } else {
        NavRow(t("Privacy policy"), {
            runCatching {
                context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(PRIVACY_URL)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }, tag = "about_privacy_open", caption = PRIVACY_URL.removePrefix("https://"))
    }
}

const val PRIVACY_URL = "https://ozdek.github.io/dayi-player/tvphile/privacy.html"

@Composable
private fun UpdateRows() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    NavRow(if (checking) t("Updating…") else t("Check for updates"), {
            if (checking) return@NavRow
            checking = true
            result = null
            scope.launch {
                val latest = app.dayiplayer.data.update.UpdateChecker.latest(graph.http, settings.testBuilds)
                checking = false
                result = when {
                    latest == null -> t("Couldn't check for updates")
                    app.dayiplayer.data.update.UpdateChecker.isNewer(latest.version, BuildConfig.VERSION_NAME, settings.testBuilds) -> { app.dayiplayer.ui.components.UpdatePrompt.release = latest; null }
                    else -> t("You have the latest version")
                }
            }
        }, tag = "about_check_updates", caption = result, captionInRow = true)
    ToggleRow(t("Check for updates automatically"), settings.checkUpdates, { scope.launch { graph.settings.update { it.copy(checkUpdates = !it.checkUpdates) } } }, tag = "setting_check_updates")
    ToggleRow(t("Test builds"), settings.testBuilds, { scope.launch { graph.settings.update { it.copy(testBuilds = !it.testBuilds) } } }, tag = "setting_test_builds", caption = t("Early versions with the newest fixes, before the release. They can have new bugs; the next release replaces them."))
}

/** "Send a report to the developer": what happened, in the viewer's words, then Send. */
@Composable
private fun ReportDialog(onClose: () -> Unit) {
    val graph = LocalGraph.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var note by remember { mutableStateOf("") }
    var contact by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusSoon(first) }
    androidx.activity.compose.BackHandler { onClose() }
    app.dayiplayer.ui.organise.DialogFrame(t("Send a report to the developer"), "report_dialog", onDismiss = { onClose() }) {
        if (!sent) {
            TvTextField(t("What happened? (you can leave it empty)"), note, { note = it }, Modifier.fillMaxWidth().focusRequester(first), tag = "report_note", keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
            // The owner (7 Dec 2026): reports came in anonymous and couldn't be answered. Only if the viewer fills it in.
            TvTextField(t("How can I reach you? (optional: an email, or a Reddit or GitHub name)"), contact, { contact = it }, Modifier.fillMaxWidth(), tag = "report_contact", keyboardType = androidx.compose.ui.text.input.KeyboardType.Email)
        }
        Caption(status ?: t("Sends what Dayi Player did lately (what played, errors), the Dayi Player version and the device model to the developer. Logins and links are taken out."))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!sent) ActionButton(if (busy) t("Sending…") else t("Send"), {
                if (busy) return@ActionButton
                busy = true
                graph.appScope.launch(kotlinx.coroutines.Dispatchers.Main) {
                    status = runCatching { app.dayiplayer.data.Reports.send(context, graph.http, "report", if (contact.isBlank()) note else listOf(note.trim(), "Contact: ${contact.trim()}").filter { it.isNotEmpty() }.joinToString("\n\n")) }.fold(
                        { n -> sent = true; tf("Sent, report number %d. Mention it when you write about the problem.", n) },
                        { e -> tf("Couldn't send the report: %s", e.message ?: "") },
                    )
                    busy = false
                }
            }, primary = true, tag = "report_send")
            ActionButton(if (sent) t("Close") else t("Cancel"), onClose, tag = "report_close")
        }
    }
}
