package app.dayiplayer.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import app.dayiplayer.ui.player.Choice
import app.dayiplayer.ui.player.ChoiceDialog
import app.dayiplayer.ui.settings.ValueRow
import app.dayiplayer.ui.t

/** Ready-made User-Agents some providers expect. An empty User-Agent means Dayi Player's own. */
object UserAgentPresets {
    /** [label] is the English text shown (translated by [t]); [value] is what is sent. */
    data class Preset(val label: String, val value: String)

    val ALL = listOf(
        Preset("TiviMate/5.0.4", "TiviMate/5.0.4"),
        Preset("VLC/3.0.20 LibVLC/3.0.20", "VLC/3.0.20 LibVLC/3.0.20"),
        Preset("IPTVSmarters/1.0", "IPTVSmarters/1.0"),
        Preset("Lavf/60.3.100", "Lavf/60.3.100"),
        Preset("okhttp/4.12.0", "okhttp/4.12.0"),
        Preset("Kodi/21.0 (Linux; Android 13) ExoPlayerLib/2.19.1", "Kodi/21.0 (Linux; Android 13) ExoPlayerLib/2.19.1"),
        Preset("Chrome (mobile browser)", "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"),
    )

    fun find(value: String): Preset? = ALL.firstOrNull { it.value == value.trim() }

    /** A saved value that isn't empty and isn't one of the presets, shown as "Custom" with its text. */
    fun isCustom(value: String): Boolean = value.isNotBlank() && find(value) == null
}

/** Whether the list is open and whether the "Custom" text field is showing; see [rememberUserAgentPicker]. */
@Stable
class UserAgentPickerState {
    var open by mutableStateOf(false)
    var custom by mutableStateOf(false)
}

/**
 * Keeps "Custom" showing once it applies, so emptying the text while typing doesn't make the field vanish.
 * A saved value that isn't a preset (loaded later, when editing) switches it on by itself.
 */
@Composable
fun rememberUserAgentPicker(value: String): UserAgentPickerState {
    val state = remember { UserAgentPickerState().apply { custom = UserAgentPresets.isCustom(value) } }
    LaunchedEffect(value) { if (UserAgentPresets.isCustom(value)) state.custom = true }
    return state
}

/** The current choice as a row (OK opens the list), and under it the text field while "Custom" is chosen. [modifier] goes on the last one. */
@Composable
fun UserAgentField(state: UserAgentPickerState, label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, tag: String, hint: String = "") {
    val shown = when {
        state.custom -> t("Custom")
        value.isBlank() -> t("Default")
        else -> UserAgentPresets.find(value)?.let { t(it.label) } ?: t("Custom")
    }
    ValueRow(label, shown, "${tag}_choice", modifier = if (state.custom) Modifier else modifier) { state.open = true }
    if (state.custom) PhoneKeyEntry(app.dayiplayer.data.PhoneLink.Form.USER_AGENT) { f -> f["value"]?.let(onChange) }
    if (state.custom) TvTextField(t("Custom User-Agent"), value, onChange, modifier, tag = tag, hint = hint, keyboardType = KeyboardType.Text)
}

/** The list of presets, "Default" (empty) and "Custom"; show it in place of the form while [UserAgentPickerState.open]. */
@Composable
fun UserAgentDialog(state: UserAgentPickerState, value: String, onChange: (String) -> Unit) {
    fun pick(next: String, custom: Boolean) { onChange(next); state.custom = custom; state.open = false }
    val preset = UserAgentPresets.find(value)
    val choices = listOf(Choice(t("Default"), !state.custom && value.isBlank()) { pick("", false) }) +
        UserAgentPresets.ALL.map { p -> Choice(t(p.label), !state.custom && preset == p) { pick(p.value, false) } } +
        Choice(t("Custom"), state.custom) { pick(if (preset != null) "" else value, true) }
    Box(Modifier.fillMaxSize()) {
        ChoiceDialog(title = t("User-Agent"), choices = choices, tag = "user_agent_dialog", onDismiss = { state.open = false })
    }
}
