package app.dayiplayer.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.delay

/**
 * "Exit Dayı Player?": a window in the middle of the screen with Yes and No side by side, the same on TV, phone and
 * tablet. Yes has the remote's focus; Back, No and a tap beside the window stay in the app ([onStay]).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ExitDialog(onLeave: () -> Unit, onStay: () -> Unit) {
    val phone = usesBottomSheets()
    // The phone's bottom bar would otherwise lie over the dimmed screen.
    app.dayiplayer.ui.phone.CoversBar()
    BackHandler(onBack = onStay)
    val yes = remember { FocusRequester() }
    var holdsFocus by remember { mutableStateOf(false) }
    // As in ChoiceDialog: a slow TV's screen behind can take the focus back after the window asked for it (GitHub #67).
    LaunchedEffect(Unit) {
        focusSoon(yes)
        repeat(20) {
            delay(250)
            if (!holdsFocus) runCatching { yes.requestFocus() }
        }
    }
    // The panel is a muted tone of the theme's surface and colour, its buttons one step further toward the text.
    val light = Tokens.Surface.luminance() > 0.4f
    val panel = if (light) lerp(Tokens.Surface, Tokens.Blue, 0.10f) else lerp(lerp(Tokens.Surface, Tokens.Blue, 0.35f), Tokens.Text, 0.20f)
    val button = if (light) lerp(panel, Tokens.Blue, 0.20f) else lerp(panel, Tokens.Text, 0.16f)
    Box(Modifier.fillMaxSize().background(Tokens.ScrimSoft).testTag("home_exit").scrimDismiss(onStay), contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(24.dp).widthIn(max = if (phone) 320.dp else 440.dp).fillMaxWidth()
                .background(panel, Tokens.corners(RoundedCornerShape(24.dp)))
                .panelNoDismiss()
                .padding(start = if (phone) 16.dp else 26.dp, end = if (phone) 16.dp else 26.dp, top = if (phone) 20.dp else 26.dp, bottom = if (phone) 12.dp else 16.dp)
                .onFocusChanged { holdsFocus = it.hasFocus }
                // The arrows stay between the two buttons.
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(if (phone) 16.dp else 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                t("Exit Dayı Player?"),
                style = TextStyle(color = Tokens.Text, fontSize = if (phone) 18.sp else 19.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ExitButton(t("Yes"), button, phone, Modifier.weight(1f), Modifier.focusRequester(yes).testTag("exit_yes"), onLeave)
                ExitButton(t("No"), button, phone, Modifier.weight(1f), Modifier.testTag("exit_no"), onStay)
            }
        }
    }
}

/** A pill; the focused one gets a ring of the text colour with a gap around it (nothing on a touch screen). */
@Composable
private fun ExitButton(label: String, color: Color, phone: Boolean, modifier: Modifier, buttonModifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val ring = focused && LocalInputModeManager.current.inputMode != InputMode.Touch
    Box(modifier.border(3.dp, if (ring) Tokens.Text else Color.Transparent, Tokens.PillShape).padding(5.dp)) {
        FocusSurface(
            onClick = onClick,
            modifier = buttonModifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
            shape = Tokens.PillShape,
            container = color,
            focusedContainer = color,
            scale = 1f,
            ring = false,
        ) {
            Box(Modifier.fillMaxWidth().heightIn(min = if (LocalFormFactor.current == FormFactor.TV) 42.dp else 48.dp).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                Text(label, style = TextStyle(color = Tokens.Text, fontSize = if (phone) 16.sp else 15.sp, fontWeight = FontWeight.SemiBold))
            }
        }
    }
}
