package app.dayiplayer.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder

/**
 * Screens with lists that titles (or shows) are opened from come back as they were left: scrolled to the same place,
 * what was chosen still chosen (Reddit, dberthia). Once Back has left one, opening it again starts fresh.
 */
private fun Screen.keepsPlace(): Boolean = when (this) {
    Screen.Home, Screen.Search, Screen.Radar, Screen.Sports, Screen.Library, Screen.Recordings -> true
    is Screen.LibraryAll, is Screen.MovieDetails, is Screen.SeriesDetails, is Screen.Person -> true
    else -> false
}

internal class KeptPlaces(private val states: SaveableStateHolder, private val kept: MutableSet<String>) {
    /** [content], the page of [screen], with its place kept while the screen is in the stack. */
    @Composable
    fun Keep(screen: Screen, content: @Composable () -> Unit) {
        if (!screen.keepsPlace()) return content()
        val key = screen.toString()
        kept += key
        states.SaveableStateProvider(key, content)
    }

    fun forgetAllBut(open: List<String>) {
        kept.filter { it !in open }.forEach { states.removeState(it); kept.remove(it) }
    }
}

@Composable
internal fun rememberKeptPlaces(nav: Navigator): KeptPlaces {
    val states = rememberSaveableStateHolder()
    val places = remember(states) { KeptPlaces(states, mutableSetOf()) }
    val open = nav.entries.map { it.toString() }
    LaunchedEffect(open) { places.forgetAllBut(open) }
    return places
}
