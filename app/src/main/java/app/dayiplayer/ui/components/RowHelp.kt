package app.dayiplayer.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What a settings row says about itself: its name, its help line and its value now (null for a row that opens something). */
data class RowHelp(val label: String, val caption: String?, val value: String?)

/**
 * One settings page's rows: which of them has the focus, so that the page can explain it beside the list, and which one
 * to go to ([goTo]: a search result, or the row the viewer left for a dialog or another screen).
 */
class RowHelpHost(
    /** The page shows each row's help line beside the list (TV), so the rows leave theirs out. */
    val beside: Boolean,
    goTo: String? = null,
    /** Goes to [goTo] by scrolling and framing it for a moment: a touch screen shows no focus. */
    private val frame: Boolean = false,
    private val onFocus: (String) -> Unit = {},
) {
    var focused by mutableStateOf<RowHelp?>(null)
        private set
    var goTo by mutableStateOf(goTo)
    private var owner: Any? = null
    private var last: String? = null

    /** Whether one of the rows has the focus. */
    val hasFocus: Boolean get() = owner != null

    internal val frames get() = frame

    internal fun gained(row: Any, tag: String?, help: RowHelp) {
        owner = row
        last = tag
        focused = help
        tag?.let(onFocus)
    }

    internal fun lost(row: Any) {
        if (owner === row) { owner = null; focused = null }
    }

    internal fun changed(row: Any, help: RowHelp) {
        if (owner === row && focused != help) focused = help
    }

    /** The row the viewer was on left the page (a dialog took its place): it gets the focus again when it is back. */
    internal fun left(row: Any, tag: String?) {
        lost(row)
        if (beside && tag != null && tag == last && owner == null) goTo = tag
    }
}

val LocalRowHelp = compositionLocalOf<RowHelpHost?> { null }

/** Tells the page's [RowHelpHost], when there is one, about this row. */
@Composable
internal fun Modifier.describedRow(tag: String?, label: String, caption: String?, value: String?): Modifier {
    val host = LocalRowHelp.current ?: return this
    val row = remember { Any() }
    val help by rememberUpdatedState(RowHelp(label, caption, value))
    val focus = remember { FocusRequester() }
    val inView = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    var framed by remember { mutableStateOf(false) }
    SideEffect { host.changed(row, help) }
    DisposableEffect(host, tag) { onDispose { host.left(row, tag) } }
    LaunchedEffect(host.goTo) {
        if (tag == null || host.goTo != tag) return@LaunchedEffect
        host.goTo = null
        // Not in this effect: clearing goTo ends it.
        scope.launch {
            withFrameNanos { }
            inView.bringIntoView()
            if (host.frames) { framed = true; delay(1_800); framed = false } else runCatching { focus.requestFocus() }
        }
    }
    return bringIntoViewRequester(inView)
        .focusRequester(focus)
        .onFocusChanged { if (it.hasFocus) host.gained(row, tag, help) else host.lost(row) }
        .then(if (framed) Modifier.border(Tokens.FocusBorder, Tokens.Cyan, Tokens.RowShape) else Modifier)
}
