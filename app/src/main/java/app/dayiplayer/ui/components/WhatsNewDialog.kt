package app.dayiplayer.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.dayiplayer.data.update.WhatsNew
import app.dayiplayer.ui.organise.DialogFrame
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.launch

/** After an update: what this version brings, in a few lines. OK (or Back) closes it; it can be turned off for good. */
@Composable
fun WhatsNewDialog(version: String, items: List<WhatsNew.Item>, onClose: () -> Unit, onTurnOff: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusSoon(first) }
    BackHandler(onBack = onClose)
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    DialogFrame(tf("What's new in Dayı Player %s", version), "whats_new", width = 720, onDismiss = onClose, margin = 16.dp) {
        // The list gives way, never the buttons: on a TV (540 dp high) title, full list and buttons don't all fit.
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f, fill = false).heightIn(max = 420.dp).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                items.forEach { item ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(t(item.title), style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.Bold))
                        if (item.text.isNotEmpty()) Text(t(item.text), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
                    }
                }
            }
            // The buttons stand in one row, so Up and Down are free to move a long list on a TV.
            FlowRow(
                Modifier.onPreviewKeyEvent { e ->
                    val step = when (e.key) { Key.DirectionDown -> 160f; Key.DirectionUp -> -160f; else -> return@onPreviewKeyEvent false }
                    if (if (step > 0) !scroll.canScrollForward else !scroll.canScrollBackward) return@onPreviewKeyEvent false
                    if (e.type == KeyEventType.KeyDown) scope.launch { scroll.animateScrollBy(step) }
                    true
                },
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ActionButton(t("OK"), onClose, Modifier.focusRequester(first), primary = true, tag = "whats_new_ok")
                ActionButton(t("Don't show this after updates"), onTurnOff, tag = "whats_new_off")
            }
        }
    }
}
