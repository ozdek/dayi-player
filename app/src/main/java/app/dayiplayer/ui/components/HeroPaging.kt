package app.dayiplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.dayiplayer.ui.theme.Tokens

/** The remote's keys towards the banner's previous and next title (mirrored in right-to-left languages). */
@Composable
internal fun heroKeys(): Pair<Key, Key> =
    if (LocalLayoutDirection.current == LayoutDirection.Rtl) Key.DirectionRight to Key.DirectionLeft else Key.DirectionLeft to Key.DirectionRight

/** A press of [key] turns the banner; [act] answers false to let the press go on (to the menu, say). */
internal fun Modifier.pageKey(key: Key, act: (held: Boolean) -> Boolean): Modifier = onPreviewKeyEvent {
    it.key == key && it.type == KeyEventType.KeyDown && act(it.nativeKeyEvent.repeatCount > 0)
}

/** Which of the banner's titles is showing. */
@Composable
internal fun HeroDots(count: Int, at: Int, modifier: Modifier = Modifier) {
    Row(modifier.testTag("hero_dots"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(count) { i ->
            Box(Modifier.size(8.dp).testTag(if (i == at) "hero_dot_on_$i" else "hero_dot_$i").background(if (i == at) Tokens.Cyan else Tokens.TextSecondary.copy(alpha = 0.45f), CircleShape))
        }
    }
}
