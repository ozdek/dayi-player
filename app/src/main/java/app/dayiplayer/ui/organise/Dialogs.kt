package app.dayiplayer.ui.organise

import app.dayiplayer.ui.components.ListFocusRoom
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.dayiplayer.ui.components.Text
import app.dayiplayer.data.GuideChoice
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.CustomGroupEntity
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.TvTextField
import app.dayiplayer.ui.components.scrimDismiss
import app.dayiplayer.ui.components.panelNoDismiss
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf

@Composable
fun DialogFrame(
    title: String, tag: String, width: Int = 620, onDismiss: (() -> Unit)? = null,
    /** The list behind can't take the focus, as with the PIN dialog; nor can another dialog on top of this one. */
    holdFocus: Boolean = false,
    /** Kept free above and below a centred window that may be as tall as the screen. */
    margin: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    if (app.dayiplayer.ui.components.usesBottomSheets()) {
        app.dayiplayer.ui.components.BottomSheet(onDismiss, tag) {
            Column(Modifier.fillMaxWidth().weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, style = TextStyle(color = Tokens.Text, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.SemiBold))
                content()
            }
        }
        return
    }
    val hold = if (holdFocus) Modifier.focusProperties { onExit = { cancelFocusChange() } }.focusGroup() else Modifier
    Box(Modifier.fillMaxSize().background(Tokens.ScrimSoft).testTag(tag).then(hold).scrimDismiss(onDismiss), contentAlignment = Alignment.Center) {
        Column(Modifier.padding(vertical = margin).width(width.dp).background(Tokens.Surface, Tokens.Shape).panelNoDismiss().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = TextStyle(color = Tokens.Text, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.SemiBold))
            content()
        }
    }
}

/** A name to type (rename a channel or group, create a group), or a [password] shown as dots. */
@Composable
fun TextInputDialog(
    title: String, label: String, initial: String, onSave: (String) -> Unit, onCancel: () -> Unit, tag: String = "text_dialog",
    password: Boolean = false, keyboardType: KeyboardType = if (password) KeyboardType.Password else KeyboardType.Uri, clearable: Boolean = false,
) {
    var value by remember { mutableStateOf(initial) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusSoon(first) }
    // Back cancels (on a TV it went to the screen behind and left it, the dialog still open).
    androidx.activity.compose.BackHandler(onBack = onCancel)
    DialogFrame(title, tag, onDismiss = onCancel) {
        TvTextField(label, value, { value = it }, Modifier.focusRequester(first), tag = "${tag}_field", keyboardType = keyboardType, password = password, clearable = clearable)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ActionButton(t("Save"), { onSave(value) }, primary = true, tag = "${tag}_save")
            ActionButton(t("Cancel"), onCancel)
        }
    }
}

/** Pick the guide channel for [channel] by hand, or go back to automatic matching. */
@Composable
fun AssignGuideDialog(channel: ChannelEntity, onDismiss: (() -> Unit)? = null, onDone: () -> Unit) {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf(channel.name) }
    var choices by remember { mutableStateOf<List<GuideChoice>>(emptyList()) }
    val first = remember { FocusRequester() }
    // What's on now on each guide channel, to tell look-alikes apart (an imd-tv idea).
    var onNow by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(query) {
        delay(250)
        choices = graph.channels.guideChannels(channel.playlistId, query)
        onNow = graph.channels.nowNext(choices.map { it.ref }).mapNotNull { (ref, nn) -> nn.now?.title?.let { ref to it } }.toMap()
    }
    // Reddit (Djjubee): the focus fell to the channel list behind. Asked until the field has it (requestFocus() doesn't
    // say when the field isn't there yet, Compose 1.11).
    var arrived by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        repeat(60) {
            if (arrived) return@LaunchedEffect
            runCatching { first.requestFocus() }
            delay(16)
        }
    }
    DialogFrame(tf("Guide for %s", channel.name), "assign_guide_dialog", width = 760, onDismiss = onDismiss, holdFocus = true) {
        TvTextField(t("Search the guide"), query, { query = it }, Modifier.focusRequester(first).onFocusChanged { if (it.hasFocus) arrived = true }, tag = "assign_guide_search")
        LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = ListFocusRoom) {
            item(key = "auto") {
                Row(t("Automatic (match by name)"), channel.epgOverride == null) {
                    scope.launch { graph.channels.assignGuide(channel, null); onDone() }
                }
            }
            item(key = "none") {
                Row(t("No guide"), channel.epgOverride == app.dayiplayer.data.sync.EpgLinker.NO_GUIDE) {
                    scope.launch { graph.channels.noGuide(channel); onDone() }
                }
            }
            items(choices, key = { it.ref }) { c ->
                Row(listOfNotNull(c.name, onNow[c.ref]?.let { tf("Now: %s", it) }, c.xmltvId, c.sourceName).joinToString("  ·  "), c.ref == channel.epgRef) {
                    scope.launch { graph.channels.assignGuide(channel, c.ref); onDone() }
                }
            }
        }
        if (choices.isEmpty()) Text(t("Nothing in the guide matches."), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
    }
}

/** Add channels of [playlistId] to one of the viewer's own groups (whatever playlist it was made in), or make a new one. */
@Composable
fun AddToGroupDialog(playlistId: Long, keys: List<String>, onDismiss: (() -> Unit)? = null, onDone: (String?) -> Unit) {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val groups by graph.channels.customGroups().collectAsState(initial = emptyList<CustomGroupEntity>())
    var creating by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusSoon(first) }
    if (creating) {
        TextInputDialog(t("New group"), t("Group name"), "", onSave = { name ->
            scope.launch {
                val id = graph.channels.createCustomGroup(playlistId, name)
                if (id != null) graph.channels.addToCustomGroup(id, playlistId, keys)
                onDone(name.trim().takeIf { id != null })
            }
        }, onCancel = { creating = false }, tag = "new_group_dialog")
        return
    }
    DialogFrame(t("Add to group"), "add_to_group_dialog", onDismiss = onDismiss) {
        LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = ListFocusRoom) {
            item(key = "new") { Row(t("New group…"), false, Modifier.focusRequester(first)) { creating = true } }
            items(groups, key = { it.id }) { g ->
                Row(g.name, false) { scope.launch { graph.channels.addToCustomGroup(g.id, playlistId, keys); onDone(g.name) } }
            }
        }
    }
}

@Composable
private fun Row(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FocusSurface(onClick = onClick, modifier = modifier.fillMaxWidth().testTag("row_$label"), scale = 1.02f) {
        androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize))
            if (selected) Text("✓", style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.Bold))
        }
    }
}
