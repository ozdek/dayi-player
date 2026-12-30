package app.dayiplayer.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import app.dayiplayer.ui.components.FocusRoom
import app.dayiplayer.ui.components.roomForFocus
import app.dayiplayer.ui.player.tryFocus
import kotlinx.coroutines.launch

private const val PER_COLUMN = 3

/** The column that holds result [index]. */
internal fun channelColumn(index: Int) = index / PER_COLUMN

/**
 * The channels found, in columns of three, not one long row (GitHub #46). Only the columns on screen are drawn: each
 * playlist gives up to 50 matches, and drawing hundreds of cards at once froze slow boxes (report 157).
 *
 * GitHub #52: Down from a column's last channel goes on to the next column's first, so Down reaches them all, and Up
 * goes back. The next column may not be drawn yet, so the row scrolls to it before it takes the focus.
 */
@Composable
internal fun ChannelColumns(count: Int, state: LazyListState, card: @Composable (index: Int, modifier: Modifier) -> Unit) {
    val scope = rememberCoroutineScope()
    val stops = remember(count) { List(count) { FocusRequester() } }

    fun step(target: Int) {
        scope.launch {
            val column = channelColumn(target)
            fun shown() = state.layoutInfo.visibleItemsInfo.any { it.index == column }
            if (!shown()) {
                val width = state.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0
                val by = (width + state.layoutInfo.mainAxisItemSpacing).toFloat()
                state.scroll { scrollBy(if (column > state.firstVisibleItemIndex) by else -by) }
                if (!shown()) state.scrollToItem(column)
            }
            stops[target].tryFocus()
        }
    }

    LazyRow(Modifier.roomForFocus(), state = state, contentPadding = FocusRoom, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items((count + PER_COLUMN - 1) / PER_COLUMN) { column ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (i in column * PER_COLUMN until minOf((column + 1) * PER_COLUMN, count)) {
                    card(
                        i,
                        Modifier.focusRequester(stops[i]).onPreviewKeyEvent {
                            val target = when {
                                it.key == Key.DirectionDown && i % PER_COLUMN == PER_COLUMN - 1 && i + 1 < count -> i + 1
                                it.key == Key.DirectionUp && i % PER_COLUMN == 0 && i > 0 -> i - 1
                                else -> return@onPreviewKeyEvent false
                            }
                            if (it.type == KeyEventType.KeyDown) step(target)
                            true
                        },
                    )
                }
            }
        }
    }
}
