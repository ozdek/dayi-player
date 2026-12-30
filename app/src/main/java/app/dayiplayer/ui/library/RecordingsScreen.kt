package app.dayiplayer.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.rememberLazyListState
import app.dayiplayer.data.ProgrammeHit
import app.dayiplayer.data.record.KeywordRecordings
import app.dayiplayer.data.record.NetworkFolder
import app.dayiplayer.data.record.SeriesRecordings
import app.dayiplayer.ui.components.ListFocusRoom
import app.dayiplayer.ui.guide.dayLabel
import app.dayiplayer.ui.organise.TextInputDialog
import app.dayiplayer.ui.player.Choice
import app.dayiplayer.ui.player.ChoiceDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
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
import androidx.work.WorkInfo
import androidx.work.WorkManager
import app.dayiplayer.ui.components.Text
import app.dayiplayer.data.VodPlay
import app.dayiplayer.data.db.RecordingEntity
import app.dayiplayer.data.db.RecordingStatus
import app.dayiplayer.data.record.Recordings
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.player.clock
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.rememberReturnTo
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Recordings: the ones to come, the one running, and the finished ones to watch or delete. */
@Composable
fun RecordingsScreen() {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val recordings by remember { graph.db.recordings().observeAll() }.collectAsStateWithLifecycle(emptyList())
    val first = remember { FocusRequester() }
    // A delete can take a while on a USB drive: the button says so instead of looking stuck.
    var deleting by remember { mutableStateOf(emptySet<Long>()) }
    // GitHub #105: a copy to Download (a big file takes a while), and where it went or why not.
    var saving by remember { mutableStateOf(emptySet<Long>()) }
    var notice by remember { mutableStateOf<String?>(null) }
    // Android 9 and older: Download needs the storage permission, asked as Back up now asks it; OK again saves.
    val writePermission = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    // Settings → Recording → network folder: where each recording is, and its copy on the way there.
    val copies by remember { WorkManager.getInstance(context).getWorkInfosByTagFlow(NetworkFolder.TAG) }.collectAsStateWithLifecycle(emptyList())
    val copyState = remember(copies) {
        copies.mapNotNull { w -> w.tags.firstNotNullOfOrNull(NetworkFolder::recordingOf)?.let { it to w.state } }.toMap()
    }
    // Record by keyword: typing the words, then what they find, then the rule; null: the list.
    var asking by remember { mutableStateOf<Asking?>(null) }
    val add = remember { FocusRequester() }
    var asked by remember { mutableStateOf(false) }
    // Back from playing one: the list is at that recording again.
    val returnTo = rememberReturnTo()
    val list = rememberLazyListState()
    LaunchedEffect(recordings.isNotEmpty()) {
        if (asking != null || (asked && recordings.isNotEmpty())) return@LaunchedEffect // not onto what a keyword just booked
        val at = recordings.indexOfFirst { it.id.toString() == returnTo.pending }
        if (at < 0) { focusSoon(first); return@LaunchedEffect }
        if (list.layoutInfo.visibleItemsInfo.none { it.index == at }) list.scrollToItem(at)
        returnTo.focus(first)
    }
    LaunchedEffect(asking) { if (asking != null) asked = true else if (asked) focusSoon(add) }
    LaunchedEffect(Unit) { runCatching { Recordings.reconcile(context) } } // entries left "recording" by a killed app

    fun play(r: RecordingEntity) {
        val path = r.path ?: return
        returnTo.opened(r.id.toString())
        nav.push(Screen.VodPlayer(VodPlay(r.playlistId, "recording:${r.id}", "${r.title} · ${r.channelName}", null, Recordings.playUrl(path))))
    }

    asking?.let { KeywordDialogs(it, onAsk = { next -> asking = next }); return }

    val barRoom = app.dayiplayer.ui.phone.LocalBarRoom.current
    Column(Modifier.fillMaxSize().padding(start = Tokens.SafeMargin, end = Tokens.SafeMargin, top = Tokens.SafeMargin, bottom = if (barRoom > 0.dp) 0.dp else Tokens.SafeMargin).testTag("recordings_screen"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(t("Recordings"), style = TextStyle(color = Tokens.Text, fontSize = Tokens.TitleSize, fontWeight = FontWeight.SemiBold))
        notice?.let { Text(it, modifier = Modifier.testTag("recordings_notice"), style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.BodySize)) }
        if (settings.recordingAllowed) FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionButton(t("Record by keyword"), { asking = Asking.Words("") }, Modifier.focusRequester(add), tag = "record_keyword_add")
            settings.recordKeywords.sorted().forEachIndexed { i, k -> ActionButton("\"$k\"", { asking = Asking.Rule(k) }, tag = "record_keyword_$i") }
        }
        if (recordings.isEmpty()) {
            Text(
                t("Nothing recorded yet. In the TV guide, long-press OK on a programme and pick Record; while watching, open the options and pick Record."),
                style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize),
            )
            ActionButton(t("Back"), { nav.back() }, Modifier.focusRequester(first))
        }
        LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 8.dp, bottom = 8.dp + barRoom)) {
            itemsIndexed(recordings, key = { _, r -> r.id }) { i, r ->
                Column(Modifier.fillMaxWidth().testTag("recording_$i"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(r.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.Medium))
                    val time = app.dayiplayer.ui.mediumDate(r.startMs) + " " +
                        app.dayiplayer.ui.clockTime(context, r.startMs)
                    val size = if (r.bytes > 0) "  ·  " + android.text.format.Formatter.formatShortFileSize(context, r.bytes) else ""
                    Text("${app.dayiplayer.ui.components.markedName(r.channelName, app.dayiplayer.ui.components.LocalListTags.current[r.playlistId])}  ·  $time${if (r.url == null) "  ·  " + clock(r.stopMs - r.startMs) else ""}$size", style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
                    val where = whereLabel(r, copyState[r.id], settings.nas.nasEnabled)
                    Text(statusLabel(r) + where?.let { "  ·  $it" }.orEmpty(), style = TextStyle(color = if (r.status == RecordingStatus.FAILED) Tokens.Danger else Tokens.Cyan, fontSize = Tokens.CaptionSize))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val firstModifier = if (i == 0) Modifier.focusRequester(first) else Modifier
                        when (r.status) {
                            RecordingStatus.DONE -> ActionButton(t("Play"), { play(r) }, firstModifier.then(returnTo.on(r.id.toString())), primary = true, tag = "recording_play_$i")
                            RecordingStatus.RECORDING -> ActionButton(if (r.url != null) t("Stop download") else t("Stop recording"), { graph.appScope.launch { Recordings.stop(context, r.id) } }, firstModifier, tag = "recording_stop_$i")
                            RecordingStatus.SCHEDULED -> ActionButton(t("Cancel"), { graph.appScope.launch { Recordings.stop(context, r.id) } }, firstModifier, tag = "recording_cancel_$i")
                        }
                        if (Recordings.savable(r)) {
                            val busy = r.id in saving
                            ActionButton(if (busy) t("Saving…") else t("Save to Downloads"), {
                                if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q &&
                                    androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED
                                ) {
                                    writePermission.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                                } else if (!busy) {
                                    saving = saving + r.id
                                    graph.appScope.launch {
                                        notice = try { tf("Saved in %s", Recordings.saveToDownloads(context, r)) } catch (e: Exception) { tf("Couldn't save: %s", e.message ?: e.javaClass.simpleName) }
                                        saving = saving - r.id
                                    }
                                }
                            }, tag = "recording_save_$i")
                        }
                        if (copyState[r.id] == WorkInfo.State.FAILED && !NetworkFolder.isRemote(r.path)) {
                            ActionButton(t("Copy again"), { graph.appScope.launch { NetworkFolder.queueIfOn(context, r.id) } }, tag = "recording_copy_$i")
                        }
                        val busy = r.id in deleting
                        ActionButton(if (busy) t("Deleting…") else t("Delete"), {
                            if (!busy) {
                                deleting = deleting + r.id
                                graph.appScope.launch { try { Recordings.delete(context, r.id) } finally { deleting = deleting - r.id } }
                            }
                        }, if (r.status == RecordingStatus.DONE || r.status == RecordingStatus.SCHEDULED || r.status == RecordingStatus.RECORDING) Modifier else firstModifier, tag = "recording_delete_$i", danger = true)
                    }
                }
            }
        }
    }
}

/** The steps of "Record by keyword". */
private sealed interface Asking {
    data class Words(val typed: String) : Asking
    data class Found(val keyword: String) : Asking
    data class Rule(val keyword: String) : Asking
}

@Composable
private fun KeywordDialogs(asking: Asking, onAsk: (Asking?) -> Unit) {
    val graph = LocalGraph.current
    val context = LocalContext.current
    when (asking) {
        is Asking.Words -> TextInputDialog(
            t("Record by keyword"), t("Words in the programme's title"), asking.typed, tag = "record_keyword_dialog",
            onSave = { typed -> KeywordRecordings.clean(typed)?.let { onAsk(Asking.Found(it)) } }, onCancel = { onAsk(null) },
        )
        // What the words find is shown first: "news" would fill the disk.
        is Asking.Found -> {
            val k = asking.keyword
            val found by produceState<List<ProgrammeHit>?>(null, k) {
                value = withContext(Dispatchers.IO) { runCatching { KeywordRecordings.find(context, graph.settings.settings.first(), listOf(k)) }.getOrDefault(emptyList()) }
            }
            BackHandler { onAsk(Asking.Words(k)) }
            val hits = found
            ChoiceDialog(
                "\"$k\"",
                if (hits == null) emptyList() else listOf(
                    Choice(t("Record them all, now and later"), false) {
                        onAsk(null)
                        graph.appScope.launch {
                            graph.settings.update { it.copy(recordKeywords = it.recordKeywords + k) }
                            SeriesRecordings.bookDue(context)
                        }
                    },
                    Choice(t("Other words"), false) { onAsk(Asking.Words(k)) },
                    Choice(t("Cancel"), false) { onAsk(null) },
                ),
                empty = t("Searching…"), tag = "record_keyword_found", onDismiss = { onAsk(null) },
                message = hits?.let { found(it) },
            )
        }
        is Asking.Rule -> {
            BackHandler { onAsk(null) }
            ChoiceDialog(
                "\"${asking.keyword}\"",
                listOf(
                    Choice(t("Stop recording these"), false) {
                        onAsk(null)
                        graph.appScope.launch { graph.settings.update { it.copy(recordKeywords = it.recordKeywords - asking.keyword) } }
                    },
                    Choice(t("Cancel"), false) { onAsk(null) },
                ),
                message = t("Records every programme with these words in its title, on any channel. Recordings already booked stay in Recordings."),
                tag = "record_keyword_rule", onDismiss = { onAsk(null) },
            )
        }
    }
}

/** How many programmes the words find, and the first of them. */
@Composable
private fun found(hits: List<ProgrammeHit>): String {
    if (hits.isEmpty()) return t("Nothing to record in the next two days. What the guide lists later is recorded too.")
    val context = LocalContext.current
    val now = System.currentTimeMillis()
    val tags = app.dayiplayer.ui.components.LocalListTags.current
    val lines = hits.sortedBy { it.programme.startMs }.take(4).map { h ->
        val at = dayLabel(h.programme.startMs, now) + " " + app.dayiplayer.ui.clockTime(context, h.programme.startMs)
        "$at  ·  ${app.dayiplayer.ui.components.markedName(h.channel.name, tags[h.channel.playlistId])}  ·  ${h.programme.title}"
    }
    return (listOf(tf("In the next two days: %d", hits.size)) + lines + listOfNotNull("…".takeIf { hits.size > 4 })).joinToString("\n")
}

/** Where a finished recording is: on the network folder, on its way there, or on this device (said only while the network folder is on). */
@Composable
private fun whereLabel(r: RecordingEntity, copy: WorkInfo.State?, nasOn: Boolean): String? = when {
    NetworkFolder.isRemote(r.path) -> t("On the network folder")
    r.status != RecordingStatus.DONE -> null
    copy == WorkInfo.State.RUNNING -> t("Copying to the network folder…")
    copy == WorkInfo.State.ENQUEUED || copy == WorkInfo.State.BLOCKED -> t("On this device until it's copied to the network folder (on Wi-Fi or Ethernet)")
    copy == WorkInfo.State.FAILED -> t("On this device: it couldn't be copied to the network folder")
    nasOn -> t("On this device")
    else -> null
}

@Composable
private fun statusLabel(r: RecordingEntity): String = when (r.status) {
    RecordingStatus.SCHEDULED -> t("Scheduled")
    RecordingStatus.RECORDING -> if (r.url != null) t("● Downloading") else t("● Recording")
    RecordingStatus.DONE -> if (r.url != null) t("Downloaded") else t("Recorded")
    RecordingStatus.CANCELLED -> t("Cancelled")
    else -> r.error?.let { tf("Failed: %s", it) } ?: t("Failed")
}
