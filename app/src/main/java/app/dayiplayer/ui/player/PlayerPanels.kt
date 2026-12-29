package app.dayiplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import app.dayiplayer.ui.components.BottomSheet
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.components.panelNoDismiss
import app.dayiplayer.ui.components.scrimDismiss
import app.dayiplayer.ui.components.usesBottomSheets
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.delay

/**
 * A panel at the right edge of the video, which stays visible beside it; a bottom sheet on phones. The remote's focus starts on
 * the element that uses [first] and stays in the panel until Back.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun SidePanel(title: String, tag: String, width: Dp, first: FocusRequester, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val body: @Composable ColumnScope.() -> Unit = {
        Text(title, style = TextStyle(color = Tokens.Text, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.SemiBold))
        content()
    }
    LaunchedEffect(Unit) { focusSoon(first) }
    if (usesBottomSheets()) {
        BottomSheet(onDismiss, tag) {
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp), content = body)
        }
        return
    }
    // As in ChoiceDialog: on a slow TV the screen behind can take the focus after the panel asked for it (GitHub #67).
    var holdsFocus by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { repeat(20) { delay(250); if (!holdsFocus) first.tryFocus() } }
    BoxWithConstraints(Modifier.fillMaxSize().testTag(tag).scrimDismiss(onDismiss), contentAlignment = Alignment.CenterEnd) {
        Column(
            Modifier.width(minOf(width, maxWidth * 0.9f)).fillMaxHeight().background(Tokens.Scrim).panelNoDismiss()
                .onFocusChanged { holdsFocus = it.hasFocus }
                .focusProperties {
                    onExit = {
                        if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right ||
                            requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down
                        ) cancelFocusChange()
                    }
                }
                .focusGroup()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = Tokens.SafeMargin),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = body,
        )
    }
}

/** A heading inside a panel. */
@Composable
internal fun PanelHeading(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold))
}

/** The parts of "More"; an option that is in none of them (a newer one) is shown with the channel's. */
private enum class MoreGroup(val title: String, val tags: Set<String>) {
    CHANNEL("Channel", emptySet()),
    PICTURE("Picture", setOf("option_display", "option_zoom", "option_quality", "option_pip", "option_stats", "option_multiview")),
    TIME("Time", setOf("option_sleep", "option_screen_off")),
    GO_TO(
        "Go to",
        setOf(
            "option_channels", "option_guide", "option_library", "option_series", "option_recordings", "option_search", "option_assistant",
            "option_settings", "option_exit_fullscreen", "option_exit",
        ),
    ),
}

/** The options under their headings, in the viewer's order inside each. */
internal fun moreGroups(options: List<OptionItem>): List<Pair<String, List<OptionItem>>> =
    options.groupBy { o -> MoreGroup.entries.firstOrNull { o.tag in it.tags } ?: MoreGroup.CHANNEL }
        .toSortedMap().map { (group, items) -> group.title to items }

/** "More": the options that aren't in the bar, in small tiles under four headings. */
@Composable
internal fun MorePanel(options: List<OptionItem>, focusTag: String, onUse: (String) -> Unit, onDismiss: () -> Unit, onHold: (String) -> Unit = {}, touch: Boolean = false) {
    val first = remember { FocusRequester() }
    val groups = moreGroups(options)
    val start = (options.firstOrNull { it.tag == focusTag } ?: groups.firstOrNull()?.second?.firstOrNull())?.tag
    SidePanel(t("More"), "more_panel", 500.dp, first, onDismiss) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = (maxWidth / 150.dp).toInt().coerceIn(2, 5)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                groups.forEach { (title, items) ->
                    PanelHeading(t(title), Modifier.padding(top = 4.dp))
                    items.chunked(columns).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { o -> androidx.compose.runtime.key(o.tag) { SmallTile(o, onUse, (if (o.tag == start) Modifier.focusRequester(first) else Modifier).weight(1f), onHold) } }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                Text(if (touch) t("Hold a button to move it") else t("Hold OK on a button to move it"), modifier = Modifier.padding(top = 8.dp), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
            }
        }
    }
}

@Composable
private fun SmallTile(option: OptionItem, onUse: (String) -> Unit, modifier: Modifier, onHold: (String) -> Unit) {
    FocusSurface(
        onClick = { onUse(option.tag); option.onClick() },
        onLongClick = holdAction(option.tag, onHold),
        modifier = modifier.testTag(option.tag),
        container = Tokens.Raised.copy(alpha = 0.85f),
        shape = Tokens.SmallShape,
        scale = 1.03f,
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(option.icon ?: optionIcon(option.tag), contentDescription = null, tint = option.tint ?: Tokens.Text, modifier = Modifier.size(18.dp))
            Column(Modifier.weight(1f)) {
                // A name too long for one line gets a second one, unless its value needs that.
                Text(option.title, maxLines = if (option.value == null) 2 else 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold, lineHeight = 14.sp))
                option.value?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = 11.sp)) }
            }
        }
    }
}
