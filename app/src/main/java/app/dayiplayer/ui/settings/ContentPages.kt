// Settings pages: TV guide, Recording and downloads, Sports and Radio.
package app.dayiplayer.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.core.xtream.XtreamUrls
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.GuideHighlight
import app.dayiplayer.data.NasPrefs
import app.dayiplayer.data.db.EpgOrigin
import app.dayiplayer.data.record.NasConfig
import app.dayiplayer.data.record.NetworkFolder
import app.dayiplayer.data.sync.SyncScheduler
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.components.ToggleRow
import app.dayiplayer.ui.components.TvTextField
import app.dayiplayer.ui.organise.TextInputDialog
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** "0 h", "+1 h", "−2 h 30 min". */
internal fun offsetLabel(minutes: Int): String {
    if (minutes == 0) return "0 h"
    val sign = if (minutes > 0) "+" else "−"
    val m = kotlin.math.abs(minutes)
    return sign + (m / 60).toString() + " h" + if (m % 60 != 0) " ${m % 60} min" else ""
}

@Composable
internal fun RecordingSection() {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    val folders = remember { app.dayiplayer.data.record.Recordings.folders(context) }
    val current = app.dayiplayer.data.record.Recordings.folder(context, settings.recordingFolder)
    val index = folders.indexOfFirst { it.path == current.path }.coerceAtLeast(0)
    var nasField by remember { mutableStateOf<NasField?>(null) }
    var nasResult by remember { mutableStateOf<String?>(null) }
    var nasTesting by remember { mutableStateOf(false) }
    SectionColumn {
        Caption(t("Record the channel you are watching from the options, or a programme from the TV guide (long-press OK on it). While it records, a recording uses one of your provider's connections."))
        ToggleRow(t("Allow recording"), settings.recordingAllowed, { scope.launch { graph.settings.update { it.copy(recordingAllowed = !it.recordingAllowed) } } }, tag = "setting_recording_allowed", caption = t("Off: Record disappears from the player options and the TV guide, so nobody fills the storage by mistake. Recordings already made or booked stay."))
        val free = android.text.format.Formatter.formatShortFileSize(context, app.dayiplayer.data.record.Recordings.freeBytes(current))
        ValueRow(
            t("Save recordings to"),
            (if (index == 0) t("This device") else t("USB drive or memory card")) + "  ·  " + tf("%s free", free),
            "setting_recording_folder",
        ) {
            if (folders.size > 1) {
                val next = folders[(index + 1) % folders.size]
                scope.launch { graph.settings.update { it.copy(recordingFolder = next.path) } }
            }
        }
        if (folders.size == 1) Caption(t("Plug in a USB drive to record onto it."))
        ValueRow(t("Start recordings early"), tf("%d min", settings.recordEarlyMin), "setting_record_early") {
            scope.launch { graph.settings.update { it.copy(recordEarlyMin = listOf(0, 1, 2, 5, 10, 15).after(it.recordEarlyMin)) } }
        }
        ValueRow(t("End recordings late"), tf("%d min", settings.recordLateMin), "setting_record_late") {
            scope.launch { graph.settings.update { it.copy(recordLateMin = listOf(0, 2, 5, 10, 15, 30, 45, 60, 90).after(it.recordLateMin)) } }
        }
        Caption(t("Guides are often a few minutes off: a programme recorded from the TV guide starts this much earlier and ends this much later."))
        ToggleRow(t("Download films and episodes"), settings.downloads, { scope.launch { graph.settings.update { it.copy(downloads = !it.downloads) } } }, tag = "setting_downloads", caption = t("A Download button on films, and hold OK on an episode. Downloads are kept, played and deleted with the recordings; while one downloads it uses one of your provider's connections."))
        NavRow(t("Open recordings"), { nav.push(Screen.Recordings) }, tag = "setting_open_recordings")
        val nas = settings.nas
        Heading(t("Network folder"))
        ToggleRow(t("Save recordings to a network folder"), settings.nas.nasEnabled, { scope.launch { graph.settings.update { it.copy(nas = it.nas.copy(nasEnabled = !it.nas.nasEnabled)) } } }, tag = "setting_nas", caption = t("Recordings are made on this device; when one ends, it is copied to a shared folder on your network (SMB: a NAS, a router's drive or a computer) over Wi-Fi or Ethernet, and leaves the device once the copy is checked. It plays from there. Downloads stay on the device."))
        if (nas.nasEnabled) {
            ValueRow(t("Server"), nas.nasHost ?: t("Not set"), "setting_nas_host") { nasField = NasField.HOST }
            ValueRow(t("Shared folder"), nas.nasShare ?: t("Not set"), "setting_nas_share") { nasField = NasField.SHARE }
            ValueRow(t("Folder in it"), nas.nasFolder ?: t("None"), "setting_nas_folder") { nasField = NasField.FOLDER }
            ValueRow(t("Username"), nas.nasUser ?: t("Guest"), "setting_nas_user") { nasField = NasField.USER }
            ValueRow(t("Password"), if (nas.nasPass.isNullOrEmpty()) t("None") else "••••••", "setting_nas_password") { nasField = NasField.PASSWORD }
            ActionButton(if (nasTesting) t("Testing…") else t("Test"), {
                val config = NasConfig.from(settings)
                if (config == null) { nasResult = t("Set the server and the shared folder first."); return@ActionButton }
                if (nasTesting) return@ActionButton
                nasTesting = true
                nasResult = null
                scope.launch {
                    nasResult = NetworkFolder.test(config)?.let { tf("Couldn't use the folder: %s", it) } ?: t("Works: Dayı Player can write to the folder.")
                    nasTesting = false
                }
            }, tag = "setting_nas_test")
            nasResult?.let { Caption(it) }
        }
    }
    nasField?.let { field ->
        NasFieldDialog(field, settings.nas, onCancel = { nasField = null }) { change ->
            nasField = null
            nasResult = null
            scope.launch { graph.settings.update { it.copy(nas = change(it.nas)) } }
        }
    }
}

private enum class NasField { HOST, SHARE, FOLDER, USER, PASSWORD }

/** Types one of the network folder's fields; [onSave] gets what it changes. */
@Composable
private fun NasFieldDialog(field: NasField, nas: NasPrefs, onCancel: () -> Unit, onSave: ((NasPrefs) -> NasPrefs) -> Unit) {
    val (title, hint, initial) = when (field) {
        NasField.HOST -> Triple(t("Server"), t("Name or address, like nas.local or 192.168.1.20"), nas.nasHost)
        NasField.SHARE -> Triple(t("Shared folder"), t("Its name on the server, like Recordings"), nas.nasShare)
        NasField.FOLDER -> Triple(t("Folder in it"), t("Like TV/Recordings (empty: the shared folder itself)"), nas.nasFolder)
        NasField.USER -> Triple(t("Username"), t("Empty for guest access"), nas.nasUser)
        NasField.PASSWORD -> Triple(t("Password"), t("Password"), nas.nasPass)
    }
    // In a window of its own: the remote's focus then comes back to the row.
    Dialog(onCancel, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        TextInputDialog(title, hint, initial.orEmpty(), onSave = { typed ->
            val value = (if (field == NasField.PASSWORD) typed else typed.trim()).ifEmpty { null }
            onSave {
                when (field) {
                    NasField.HOST -> it.copy(nasHost = value)
                    NasField.SHARE -> it.copy(nasShare = value)
                    NasField.FOLDER -> it.copy(nasFolder = value)
                    NasField.USER -> it.copy(nasUser = value)
                    NasField.PASSWORD -> it.copy(nasPass = value)
                }
            }
        }, onCancel = onCancel, tag = "setting_nas_dialog", password = field == NasField.PASSWORD)
    }
}

@Composable
internal fun GuideSection() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val sources by graph.playlists.epgSources.collectAsStateWithLifecycle(emptyList())
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }
    var url by remember { mutableStateOf("") }
    // The update runs app-wide: coming back to Settings shows it going on instead of offering another (GitHub #44).
    val guide by graph.playlists.guideProgress.collectAsStateWithLifecycle()
    val updating = guide != null
    var unguided by remember { mutableStateOf<List<app.dayiplayer.data.db.ChannelEntity>?>(null) }
    var assigning by remember { mutableStateOf<app.dayiplayer.data.db.ChannelEntity?>(null) }
    assigning?.let { ch ->
        app.dayiplayer.ui.organise.AssignGuideDialog(ch, onDismiss = { assigning = null }) {
            assigning = null
            scope.launch { unguided = graph.db.channels().withoutGuide(ch.playlistId) }
        }
        return
    }
    val manualSources = sources.count { it.origin == EpgOrigin.MANUAL }
    SectionColumn {
        Heading(t("TV guide sources"))
        Caption(t("The guide from your playlist is added automatically. Add more XMLTV links (plain, .gz or .xz) to fill gaps."))
        // Design A: one panel per guide. Its switch turns it on or off (GitHub #54: the playlist's own guide can step
        // aside for one the viewer added); the rows under it adjust, rename, remove and order it.
        sources.forEach { s ->
            val updated = s.lastSyncAt?.let { tf("Updated %s", DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, app.dayiplayer.ui.I18n.locale).format(Date(it))) } ?: t("Not updated yet")
            ToggleRow(
                s.name + if (s.origin == EpgOrigin.AUTO) "  (from playlist)" else "",
                s.enabled,
                { scope.launch { graph.playlists.setEpgSourceEnabled(s.id, !s.enabled, settings.looseGuideMatch, settings.guideIdOnly) } },
                tag = "epg_enabled_${s.id}",
                // A playlist's guide can be a list of many links: the first, and how many more (all of them filled a phone's screen).
                caption = if (s.url.startsWith(app.dayiplayer.data.sync.EpgSyncer.PORTAL_GUIDE)) t("Stalker portal") + "\n" + updated
                else s.url.split(',').map { it.trim() }.filter { it.isNotEmpty() }.let { links ->
                    XtreamUrls.redact(links.firstOrNull() ?: s.url) + if (links.size > 1) "  +${links.size - 1}" else ""
                } + "\n" + updated,
                captionInRow = true,
            )
            s.lastError?.let { InfoRow(t(it), color = Tokens.Danger) } // known errors are translated
            // A guide in the wrong time zone: move all its programmes by an hour at a time.
            StepperRow(
                tf("Time offset: %s", offsetLabel(s.timeOffsetMin)), "epg_offset_${s.id}",
                "−1 h", "epg_offset_minus_${s.id}", { scope.launch { graph.channels.setEpgOffset(s.id, s.timeOffsetMin - 60) } },
                "+1 h", "epg_offset_plus_${s.id}", { scope.launch { graph.channels.setEpgOffset(s.id, s.timeOffsetMin + 60) } },
            )
            var renaming by remember(s.id) { mutableStateOf(false) }
            var newName by remember(s.id, s.name) { mutableStateOf(s.name) }
            if (renaming) {
                TvTextField(t("Source name"), newName, { newName = it }, tag = "epg_name_${s.id}")
                ActionButton(t("Save name"), { renaming = false; scope.launch { graph.playlists.renameEpgSource(s.id, newName) } }, tag = "epg_name_save_${s.id}")
            } else {
                NavRow(t("Rename"), { renaming = true }, tag = "epg_rename_${s.id}")
            }
            if (s.origin == EpgOrigin.MANUAL) NavRow(t("Remove"), { scope.launch { graph.playlists.deleteEpgSource(s.id) } }, tag = "epg_remove_${s.id}", danger = true)
            if (s.origin == EpgOrigin.MANUAL && manualSources > 1) {
                NavRow(t("Move up"), { scope.launch { graph.playlists.moveEpgSource(s.id, up = true) } }, tag = "epg_up_${s.id}")
                NavRow(t("Move down"), { scope.launch { graph.playlists.moveEpgSource(s.id, up = false) } }, tag = "epg_down_${s.id}")
            }
            Box(Modifier) // ends this guide's panel: the next guide gets its own
        }
        if (manualSources > 1) Caption(t("When two guide links have the same channel, the higher one wins (from the next guide update)."))
        app.dayiplayer.ui.components.PhoneKeyEntry(app.dayiplayer.data.PhoneLink.Form.GUIDE_LINK) { f -> f["value"]?.let { url = it } }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvTextField(t("Add a guide link"), url, { url = it }, Modifier.weight(1f), tag = "epg_url", hint = "http://…/guide.xml.gz")
            ActionButton(t("Add"), {
                val link = url.trim()
                if (link.startsWith("http", ignoreCase = true)) scope.launch { graph.playlists.addEpgSource(link); url = "" }
            }, Modifier.padding(bottom = 4.dp), tag = "epg_add")
        }
        NavRow(guide?.let { g -> g.percent?.let { tf("Updating guide… %d%%", it) } ?: tf("Updating guide… %d programmes", g.programmes) } ?: t("Update guide now"), {
            val pid = settings.activePlaylistId ?: return@NavRow
            // GitHub #106: a link typed but not added was left out of the update, and nowhere in the list.
            val link = url.trim().takeIf { it.startsWith("http", ignoreCase = true) }
            if (link != null) url = ""
            if (!updating) graph.appScope.launch {
                link?.let { graph.playlists.addEpgSource(it) }
                runCatching { graph.playlists.refreshGuide(pid) }
            }
        }, tag = "epg_refresh")
        settings.activePlaylistId?.let { pid ->
            NavRow(if (unguided == null) t("Channels without a guide") else t("Hide the list"), {
                scope.launch { unguided = if (unguided == null) graph.db.channels().withoutGuide(pid) else null }
            }, tag = "epg_unguided")
            NavRow(t("Clear guide data"), {
                if (!updating) graph.appScope.launch { runCatching { graph.playlists.clearGuide(pid) } }
            }, tag = "epg_clear", caption = t("Clear guide data removes every programme and loads the guide again: it helps when the guide shows old or wrong programmes."))
            unguided?.let { list ->
                Caption(if (list.isEmpty()) t("Every channel has a guide.") else tf("%d channels have no guide. OK picks one by hand.", list.size))
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // shortcut: the first 300 only, so a huge unmatched playlist can't freeze Settings; a paged list if anyone needs more.
                    list.take(300).forEach { ch -> ActionButton(app.dayiplayer.ui.components.markedName(ch.name, app.dayiplayer.ui.components.LocalListTags.current[ch.playlistId]), { assigning = ch }, tag = "unguided_${ch.id}") }
                }
            }
        }
        Heading(t("Match channels with their guide"))
        ToggleRow(t("Match guides more loosely"), settings.looseGuideMatch, {
            val on = !settings.looseGuideMatch
            scope.launch { graph.settings.update { it.copy(looseGuideMatch = on) }; graph.playlists.relinkGuides(on, settings.guideIdOnly) }
        }, tag = "setting_loose_guide", caption = t("More channels find their guide: \"&\" counts as \"and\", long names one letter apart match, and a channel without a guide takes its other copy's. Hold OK on a channel → Assign guide to fix one."))
        ToggleRow(t("Match guides by channel id only"), settings.guideIdOnly, {
            val on = !settings.guideIdOnly
            scope.launch { graph.settings.update { it.copy(guideIdOnly = on) }; graph.playlists.relinkGuides(settings.looseGuideMatch, on) }
        }, tag = "setting_guide_id_only", caption = t("For a guide made for your list: a channel gets a guide only when its tvg-id is the guide's channel id, never by its name."))
        Heading(t("Updates"))
        val context = androidx.compose.ui.platform.LocalContext.current
        ToggleRow(t("Update the guide when Dayı Player starts"), settings.updateOnStart, { scope.launch { graph.settings.update { it.copy(updateOnStart = !it.updateOnStart) } } }, tag = "setting_update_on_start")
        ValueRow(t("Update the guide every"), tf("%d hours", settings.updateIntervalHours), "setting_update_interval") {
            val next = app.dayiplayer.data.GUIDE_UPDATE_HOURS.let { o -> o.firstOrNull { it > settings.updateIntervalHours } ?: o.first() }
            scope.launch { graph.settings.update { it.copy(updateIntervalHours = next) } }
            graph.appScope.launch(kotlinx.coroutines.Dispatchers.IO) { SyncScheduler.schedulePeriodic(context, next, settings.playlistUpdate.hours) }
        }
        ValueRow(t("Keep past programmes for"), if (settings.epgPastDays == 1) "1 day" else "${settings.epgPastDays} days", "setting_epg_past_days") {
            scope.launch { graph.settings.update { it.copy(epgPastDays = listOf(1, 2, 3, 7).after(it.epgPastDays)) } }
        }
        ToggleRow(t("Programme descriptions"), settings.guideDescriptions, { scope.launch { graph.settings.update { it.copy(guideDescriptions = !it.guideDescriptions) } } }, tag = "setting_guide_descriptions", caption = t("Off keeps only programme titles: the guide loads faster and takes less space. Applies at the next guide update."))
        Heading(t("How the guide looks"))
        // Reddit (dberthia): the guide's text apart from the rest of the app.
        ValueRow(t("TV guide font size"), settings.guideFontSize?.label ?: t("Same as the app"), "setting_guide_font_size") {
            update { it.copy(guideFontSize = app.dayiplayer.ui.guide.nextGuideFontSize(it.guideFontSize)) }
        }
        ToggleRow(t("TV guide over the full-screen video"), settings.guideOverlay, { update { it.copy(guideOverlay = !it.guideOverlay) } }, tag = "setting_guide_overlay")
        if (!settings.guideOverlay) ToggleRow(t("Smaller video preview in the TV guide"), settings.guideSmallPreview, { update { it.copy(guideSmallPreview = !it.guideSmallPreview) } }, tag = "setting_guide_small_preview")
        ToggleRow(t("Two-line programme titles in the guide"), settings.twoLineTitles, { update { it.copy(twoLineTitles = !it.twoLineTitles) } }, tag = "setting_two_line_titles")
        ToggleRow(
            t("Colour shows by genre"), settings.genreColours, { update { it.copy(genreColours = !it.genreColours) } }, tag = "setting_genre_colours",
            caption = t("Movies purple, series pink, sports orange, news blue, kids yellow, documentaries teal. Not every guide says the genre."),
        )
        ValueRow(t("Highlight in the TV guide"), settings.guideHighlight.label, "setting_guide_highlight") {
            update { it.copy(guideHighlight = GuideHighlight.entries.after(it.guideHighlight)) }
        }
        // GitHub #89 (trmdi): phones and tablets choose how much time the guide shows; less time, wider tiles.
        if (app.dayiplayer.ui.LocalFormFactor.current != app.dayiplayer.ui.FormFactor.TV) {
            ValueRow(t("Time shown in the guide"), tf("%d min", settings.phoneGuideMinutes), "setting_phone_guide_minutes") {
                scope.launch { graph.settings.update { it.copy(phoneGuideMinutes = app.dayiplayer.ui.phone.nextPhoneGuideMinutes(it.phoneGuideMinutes)) } }
            }
        }
        Heading(t("Reminders"))
        ValueRow(t("Reminders come before the start"), tf("%d min", settings.reminderLeadMinutes), "setting_reminder_lead") {
            scope.launch { graph.settings.update { it.copy(reminderLeadMinutes = listOf(1, 2, 5, 10, 15).after(it.reminderLeadMinutes)) } }
        }
        // GitHub #94: a reminder nobody answers switches to its channel when the programme starts.
        ToggleRow(t("Switch to the channel when it starts"), settings.reminderAutoSwitch, { scope.launch { graph.settings.update { it.copy(reminderAutoSwitch = !it.reminderAutoSwitch) } } }, tag = "setting_reminder_auto_switch")
        // My reminders: the ones still to come; OK cancels one.
        val upcoming = app.dayiplayer.data.Reminders.all(settings).filter { it.startMs > System.currentTimeMillis() }
        if (upcoming.isNotEmpty()) {
            Caption(t("Your reminders (OK cancels one):"))
            val timeFormat = app.dayiplayer.ui.timeFormat(context)
            val dateFormat = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, app.dayiplayer.ui.I18n.locale)
            upcoming.forEach { r ->
                val day = java.util.Date(r.startMs)
                ActionButton("${dateFormat.format(day)} ${timeFormat.format(day)}  ·  ${app.dayiplayer.ui.components.markedName(r.channelName, app.dayiplayer.ui.components.LocalListTags.current[r.playlistId])}  ·  ${r.title}", {
                    scope.launch { app.dayiplayer.data.Reminders.cancel(context, graph.settings, r) }
                }, tag = "reminder_row_${r.startMs}")
            }
        }
    }
}

/**
 * Scores and fixtures from ESPN (off until turned on), the leagues to show and the teams followed. The first league
 * change keeps the country's leagues as the viewer's own list, with that one changed.
 */
@Composable
internal fun SportsSection() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }
    val country = remember { java.util.Locale.getDefault().country }
    val follows = app.dayiplayer.data.SportsScores.followed(settings)
    // A team stays listed (shown off) until the section closes: OK on it doesn't take the focus away with the row.
    var shownTeams by remember { mutableStateOf(emptyList<app.dayiplayer.data.FollowedTeam>()) }
    LaunchedEffect(follows) { shownTeams = (shownTeams + follows).distinct() }
    SectionColumn {
        ToggleRow(t("Show Sports"), settings.showSports, { update { it.copy(showSports = !it.showSports) } }, tag = "setting_show_sports", caption = t("Off takes Sports out of the menus and the games out of an empty Search. Turn it back on here."))
        if (!settings.showSports) return@SectionColumn
        ToggleRow(t("Scores and fixtures from the internet"), settings.sportsScores, { update { it.copy(sportsScores = !it.sportsScores) } }, tag = "setting_sports_scores", caption = t("Downloads public scores and schedules from ESPN for the leagues below, only while Sports is open. ESPN sees your IP address, the app and Android versions, and which leagues and days are asked for. Nothing about your channels or playlists is sent.") + " " + t("The MotoGP, Formula 2 and Formula 3 calendars come from GitHub, which then sees your IP address.") + " " + t("On phones, Sports is at the top of Search, so scores load there too."))
        if (settings.sportsScores) {
            ToggleRow(t("Best quality first"), settings.sportsBestQuality, { update { it.copy(sportsBestQuality = !it.sportsBestQuality) } }, tag = "setting_sports_best_quality", caption = t("A game's channels list 4K first, then FHD, HD and SD, as their names say."))
            ValueRow(t("Hide scores"), settings.sportsHideScores.label, "setting_sports_hide_scores", caption = t("Spoiler-free: scores stay hidden until you ask. OK on a finished game, or hold OK on any game, shows its score.")) {
                update { it.copy(sportsHideScores = app.dayiplayer.data.ScoreSpoilers.entries.after(it.sportsHideScores)) }
            }
            ToggleRow(t("Goal alerts for my teams"), settings.goalAlerts, { update { it.copy(goalAlerts = !it.goalAlerts) } }, tag = "setting_goal_alerts", caption = t("While Dayı Player is open, a goal of a team you follow (football, hockey) shows for a few seconds over any screen."))
            ActionButton(t("Show a test goal alert"), { graph.goals.test() }, tag = "setting_goal_alert_test")
            Caption(t("A made-up goal, to see what an alert looks like. Nothing is asked from the internet."))
            ToggleRow(t("Preview a game while choosing"), settings.sports.preview, { update { it.copy(sports = it.sports.copy(preview = !it.sports.preview)) } }, tag = "setting_sports_preview", caption = t("Resting on a live game for a moment plays its channel beside the scores."))
            ToggleRow(t("Open Dayı Player in Sports Mode"), settings.sports.mode, { update { it.copy(sports = it.sports.copy(mode = !it.sports.mode)) } }, tag = "setting_sports_mode", caption = t("Dayı Player starts on Sports: your leagues and teams on the left, the day's games, and the game you pick playing beside them. Live TV is one step away."))
            // Notifications as reminders post them (a Fire TV shows them too). The look starts and stops with this, the scores
            // and the teams followed (MainActivity); Android 13 and later ask for notifications first.
            val alertContext = androidx.compose.ui.platform.LocalContext.current
            val askAlerts = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
            ToggleRow(t("Sports alerts when Dayı Player is closed"), settings.sports.alertsClosed, {
                val on = !settings.sports.alertsClosed
                update { it.copy(sports = it.sports.copy(alertsClosed = on)) }
                if (on && android.os.Build.VERSION.SDK_INT >= 33 &&
                    alertContext.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                ) askAlerts.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }, tag = "setting_sports_alerts_closed", caption = t("Kick-offs, goals and final scores of the teams you follow, as notifications. Android lets Dayı Player look only every 15 minutes, so an alert can come up to 15 minutes late; each look uses a little battery and data."))
            if (settings.recordingAllowed) ToggleRow(t("Record my teams' games"), settings.sports.recordTeams, { update { it.copy(sports = it.sports.copy(recordTeams = !it.sports.recordTeams)) } }, tag = "setting_sports_record_teams", caption = t("A game of a team you follow is recorded from kick-off when one of your channels shows it."))
            Heading(t("Channels for games"))
            var countriesOpen by remember { mutableStateOf(false) }
            ValueRow(
                t("Countries first"), settings.sports.countries.sorted().joinToString(", ").ifEmpty { t("None") }, "setting_sports_countries",
                caption = t("A game's channels from these countries come first, as their names or groups say (US |, UK:, CA)."),
            ) { countriesOpen = true }
            val playlists by graph.playlists.playlists.collectAsStateWithLifecycle(emptyList())
            val enabled = playlists.filter { it.enabled }
            if (enabled.size > 1) {
                val chosen = enabled.firstOrNull { it.id == settings.sports.playlistId }
                ValueRow(t("Look for games in"), chosen?.name ?: t("The playlist in use"), "setting_sports_playlist") {
                    update { s -> s.copy(sports = s.sports.copy(playlistId = (listOf<Long?>(null) + enabled.map { it.id }).after(enabled.firstOrNull { it.id == s.sports.playlistId }?.id))) }
                }
            }
            if (countriesOpen) {
                // The countries the playlists' groups are tagged with.
                val found by androidx.compose.runtime.produceState<List<String>?>(null) {
                    value = enabled.flatMap { graph.channels.groups(it.id).first() }.mapNotNull { app.dayiplayer.core.match.ChannelCountry.of("", it.name) }.distinct().sorted()
                }
                found?.let { codes ->
                    app.dayiplayer.ui.player.ChoiceDialog(
                        t("Countries first"),
                        (codes + settings.sports.countries).distinct().map { code ->
                            val name = java.util.Locale("", code).getDisplayCountry(app.dayiplayer.ui.I18n.locale).takeIf { it.isNotBlank() && it != code }
                            app.dayiplayer.ui.player.Choice(listOfNotNull(code, name).joinToString(" · "), code in settings.sports.countries) {
                                update { s -> s.copy(sports = s.sports.copy(countries = if (code in s.sports.countries) s.sports.countries - code else s.sports.countries + code)) }
                            }
                        },
                        empty = t("Your playlists' groups name no countries."), tag = "sports_countries_dialog",
                        message = t("OK adds or removes a country. Back when done."), onDismiss = { countriesOpen = false },
                    )
                    androidx.activity.compose.BackHandler { countriesOpen = false }
                }
            }
            Heading(t("Leagues"))
            val nav = LocalNavigator.current
            NavRow(t("Order of the leagues"), { nav.push(Screen.LeagueOrder) }, tag = "setting_league_order", caption = t("Leagues with a game on now still come first."))
            val picked = app.dayiplayer.data.SportsScores.leagues(settings, country)
            app.dayiplayer.core.sports.Leagues.ALL.groupBy { it.group }.forEach { (group, leagues) ->
                Caption(t(group))
                leagues.forEach { l ->
                    ToggleRow(t(l.name), l.id in picked, {
                        update { s -> app.dayiplayer.data.SportsScores.leagues(s, country).let { now -> s.copy(sportsLeagues = if (l.id in now) now - l.id else now + l.id) } }
                    }, tag = "setting_league_${l.id}")
                }
            }
            Heading(t("Teams you follow"))
            NavRow(t("Find a team"), { nav.push(Screen.TeamSearch) }, tag = "setting_find_team", caption = t("Search by name or browse a league, to follow a team or stop."))
            if (shownTeams.isEmpty()) Caption(t("None yet: find a team above, or hold OK on a game in Sports."))
            shownTeams.forEach { team ->
                val league = app.dayiplayer.core.sports.Leagues.byId(team.league)?.name?.let(::t) ?: team.league
                ToggleRow("${team.name} · $league", team in follows, {
                    update { s -> s.copy(sportsTeams = if (team.stored in s.sportsTeams) s.sportsTeams - team.stored else s.sportsTeams + team.stored) }
                }, tag = "setting_team_${team.league}:${team.teamId}")
            }
        }
    }
}

/** Content → Radio. */
@Composable
internal fun RadioPage() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }
    SectionColumn {
        ToggleRow(t("Background video"), settings.radioBackgroundVideo, { update { it.copy(radioBackgroundVideo = !it.radioBackgroundVideo) } }, tag = "setting_radio_background_video")
        Caption(t("A silent scenery video behind the radio while it plays."))
        ToggleRow(t("Album covers"), settings.radioCovers, { update { it.copy(radioCovers = !it.radioCovers) } }, tag = "setting_radio_covers")
        Caption(t("Shows the cover of the song a radio plays. Only the song text is sent to Apple's iTunes Search."))
        SceneryLinks(settings.sceneryUrls, settings.pixabayKey, settings.pexelsKey, settings.sceneryKeywords, settings.sceneryMedia, { m -> update { it.copy(sceneryMedia = m) } }, { k -> update { it.copy(pixabayKey = k) } }, { k -> update { it.copy(pexelsKey = k) } }, { w -> update { it.copy(sceneryKeywords = w) } }) { list -> update { it.copy(sceneryUrls = list) } }
    }
}

/** Appearance → Radio scenery: the viewer's own https links to pictures or short video loops for Radio's Scenery tab. */
@Composable
private fun SceneryLinks(urls: List<String>, pixabayKey: String?, pexelsKey: String?, keywords: List<String>?, media: String, saveMedia: (String) -> Unit, savePixabay: (String?) -> Unit, savePexels: (String?) -> Unit, saveWords: (List<String>?) -> Unit, save: (List<String>) -> Unit) {
    var text by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    Heading(t("Radio scenery"))
    // What the Scenery tab shows from the keys and links below.
    Caption(t("Show in Scenery"))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf("both" to t("Photos and videos"), "photos" to t("Photos only"), "videos" to t("Videos only")).forEach { (v, label) ->
            app.dayiplayer.ui.components.FocusSurface(onClick = { saveMedia(v) }, container = if (media == v) Tokens.Selected else Tokens.Cell, modifier = Modifier.testTag("scenery_media_$v")) {
                Text(label, color = Tokens.Text, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }
    }
    var pixKey by remember(pixabayKey) { mutableStateOf(pixabayKey.orEmpty()) }
    var key by remember(pexelsKey) { mutableStateOf(pexelsKey.orEmpty()) }
    // Both keys can be sent from a phone (QR code); they are saved at once.
    app.dayiplayer.ui.components.PhoneKeyEntry(app.dayiplayer.data.PhoneLink.Form.SCENERY_KEYS) { f ->
        f["pixabay"]?.let { pixKey = it; savePixabay(it) }
        f["pexels"]?.let { key = it; savePexels(it) }
    }
    TvTextField("Pixabay API", pixKey, { pixKey = it }, tag = "scenery_pixabay_key", hint = t("Paste or type the key"), password = true)
    Caption(t("Optional. With your own free key from pixabay.com/api/docs, the Scenery tab also shows fireplace and nature videos and photos from Pixabay, with credit on screen. Turkish search words are also searched in English. Without a key, or offline, the built-in pictures are shown."))
    ActionButton(t("Save"), { savePixabay(pixKey.trim().ifEmpty { null }) }, tag = "scenery_pixabay_save")
    TvTextField("Pexels API", key, { key = it }, tag = "scenery_pexels_key", hint = t("Paste or type the key"), password = true)
    Caption(t("Optional. With your own free key from pexels.com/api, the Scenery tab also shows fireplace and nature videos and photos from Pexels, with credit on screen. Without a key, or offline, the built-in pictures are shown."))
    ActionButton(t("Save"), { savePexels(key.trim().ifEmpty { null }) }, tag = "scenery_pexels_save")
    // The words searched on Pixabay and Pexels (Turkish words are also searched in English).
    val words = keywords ?: app.dayiplayer.core.scenery.Pexels.defaultKeywords
    var word by remember { mutableStateOf("") }
    Caption(t("Search words (Turkish or English); Turkish ones are also searched in English. Pictures and videos for each are mixed."))
    TvTextField(t("Search word"), word, { word = it }, tag = "scenery_word", keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
    ActionButton(t("Add word"), {
        app.dayiplayer.core.scenery.Pexels.addKeyword(words, word)?.let { saveWords(it); word = "" }
    }, tag = "scenery_word_add")
    words.forEachIndexed { i, w -> ValueRow(w, t("Remove"), "scenery_word_remove_$i") { saveWords(words.filterIndexed { j, _ -> j != i }) } }
    if (keywords != null) ActionButton(t("Use the built-in words"), { saveWords(null) }, tag = "scenery_words_reset")
    Caption(t("Your own pictures or short video loops (https links) for the Scenery tab in Radio. They show before the built-in ones. Choose calm videos with no flashing."))
    TvTextField(t("Picture or video link"), text, { text = it; invalid = false }, tag = "scenery_url", hint = "https://…")
    if (invalid) Text(t("Use a full https:// link."), modifier = Modifier.testTag("scenery_invalid"), style = TextStyle(color = Tokens.Danger, fontSize = Tokens.CaptionSize))
    ActionButton(t("Add link"), {
        val next = app.dayiplayer.ui.radio.scenery.Scenery.add(urls, text)
        if (next == null) invalid = true else { save(next); text = "" }
    }, tag = "scenery_add")
    urls.forEachIndexed { i, u ->
        ValueRow(if (u.length > 56) u.take(55) + "…" else u, t("Remove"), "scenery_remove_$i") { save(urls.filterIndexed { j, _ -> j != i }) }
    }
}
