package app.dayiplayer.ui.library

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TheaterComedy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens

/** Phones and tablets: opens the groups, as a swipe from the left does. */
@Composable
internal fun GroupsButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    FocusSurface(onClick = onClick, modifier = modifier.testTag("library_groups"), shape = Tokens.PillShape, scale = 1.04f, container = Tokens.Cell) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.AutoMirrored.Rounded.List, contentDescription = null, tint = Tokens.Text, modifier = Modifier.size(16.dp))
            Text(t("Groups"), maxLines = 1, style = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Medium))
        }
    }
}

/**
 * A swipe towards the end of the line (right; left in right-to-left languages), or back with [towardsStart]. A row that
 * scrolls sideways keeps its swipes: only one that starts with the row already at its beginning counts. Where both
 * directions mean something (the player), [onSwipeBack] takes the other one: two of these on one element would take
 * the finger from each other.
 */
@Composable
internal fun Modifier.onSwipe(enabled: Boolean, towardsStart: Boolean = false, onSwipeBack: (() -> Unit)? = null, onSwipe: () -> Unit): Modifier {
    val act by rememberUpdatedState(onSwipe)
    val back by rememberUpdatedState(onSwipeBack)
    val threshold = with(LocalDensity.current) { 48.dp.toPx() }
    val sign = if ((LocalLayoutDirection.current == LayoutDirection.Rtl) != towardsStart) -1f else 1f
    val swipe = remember(threshold, sign) { Swipe(threshold, sign, back = { back?.invoke() }) { act() } }
    if (!enabled) return this
    return nestedScroll(swipe)
        .pointerInput(swipe) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); swipe.start() } }
        .pointerInput(swipe) { detectHorizontalDragGestures { change, dx -> change.consume(); swipe.move(dx) } }
}

/** One finger's way so far; [act] once it has gone far enough. */
private class Swipe(private val threshold: Float, private val sign: Float, private val back: () -> Unit, private val act: () -> Unit) : NestedScrollConnection {
    private var way = 0f
    private var over = false

    fun start() { way = 0f; over = false }

    fun move(dx: Float) {
        if (over) return
        way += dx * sign
        if (way >= threshold) { over = true; act() }
        else if (way <= -threshold) { over = true; back() }
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source == NestedScrollSource.UserInput) {
            if (consumed.x != 0f) over = true // the row moved: this swipe was for it
            else if (available.x != 0f) move(available.x)
        }
        return Offset.Zero
    }
}

@Composable
internal fun GenresButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    FocusSurface(onClick = onClick, modifier = modifier.testTag("library_genres_button"), shape = Tokens.PillShape, scale = 1.04f, container = Tokens.Cell) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.TheaterComedy, contentDescription = null, tint = Tokens.Text, modifier = Modifier.size(16.dp))
            Text(t("Genres"), maxLines = 1, style = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Medium))
        }
    }
}

/** Phones have no top bar: the app's own Search, one tap away. */
@Composable
internal fun SearchButton(onClick: () -> Unit) {
    FocusSurface(onClick = onClick, modifier = Modifier.testTag("library_search_button"), shape = Tokens.PillShape, scale = 1.04f, container = Tokens.Cell) {
        Icon(Icons.Rounded.Search, contentDescription = t("Search"), tint = Tokens.Text, modifier = Modifier.padding(9.dp).size(16.dp))
    }
}
