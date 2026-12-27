package app.dayiplayer.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import app.dayiplayer.ui.player.focusSoon
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** What a page was left from (a card, an episode, a row of a list), to focus it again when Back comes to the page. */
class ReturnTo(private val saved: MutableState<String?>) {
    private val requester = FocusRequester()

    /** What was opened last, as the page is shown again; null on a fresh visit and once the focus is back. */
    var pending by mutableStateOf(saved.value)
        private set

    private var there = false

    fun opened(key: String) { saved.value = key }

    /** For the thing named [key]: takes the focus if it is the one opened. */
    fun on(key: String): Modifier = if (pending == key) Modifier.focusRequester(requester).onFocusChanged { there = it.hasFocus } else Modifier

    /** Puts the focus back once the thing is there; [fallback] takes it if it doesn't come. */
    suspend fun focus(fallback: FocusRequester? = null) {
        // What the page shows loads again, some of it from the internet.
        val done = focusUntilHeld(requester) { there }
        pending = null
        saved.value = null
        if (!done && fallback != null) focusSoon(fallback)
    }
}

/**
 * Asks for the focus until [held] says it is there, for three seconds at most; false if it never came. One request is not
 * enough: a card not yet placed takes it and does nothing.
 */
internal suspend fun focusUntilHeld(requester: FocusRequester, held: () -> Boolean): Boolean =
    withTimeoutOrNull(3_000) { while (!held()) { runCatching { requester.requestFocus() }; delay(16) }; true } != null

@Composable
fun rememberReturnTo(): ReturnTo {
    val saved = rememberSaveable { mutableStateOf<String?>(null) }
    return remember { ReturnTo(saved) }
}
