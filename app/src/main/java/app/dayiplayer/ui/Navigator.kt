package app.dayiplayer.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import app.dayiplayer.AppGraph
import app.dayiplayer.data.db.PlaylistType

sealed interface Screen {
    data object Loading : Screen
    data object Welcome : Screen
    /** No playlist yet and "Set up later" chosen: Radio and Settings work, the rest asks for a playlist. */
    data object NoPlaylist : Screen
    /** Adds a playlist, or edits the one with [editId]. [draft]: what was typed for one that didn't load. */
    data class AddPlaylist(val type: PlaylistType, val editId: Long? = null, val draft: app.dayiplayer.data.db.PlaylistEntity? = null) : Screen
    /** [isEdit]: reloading a playlist the viewer edited (it must never be deleted from here). */
    data class Syncing(val playlistId: Long, val isEdit: Boolean = false) : Screen
    data object Player : Screen
    data object Guide : Screen
    /** What's on now, soon and tonight on the viewer's own channels, and the films to go on with. */
    data object Home : Screen
    data object Search : Screen
    /** "Ask Dayi Player": the AI assistant. */
    data object Assistant : Screen
    /** Sports: the games by day and league, the followed teams, the tables, and Sports Mode. */
    data object Sports : Screen
    /** Radio stations found in the playlist, with a rhythm-driven visualiser. */
    data object Radio : Screen
    /** GitHub #77: what just started and what starts soon. */
    data object Radar : Screen
    data object Settings : Screen
    data class ManageChannels(val playlistId: Long, val category: app.dayiplayer.data.Category, val reorder: Boolean) : Screen
    data class ManageGroups(val playlistId: Long) : Screen
    /** Show or hide the groups of Movies ([series] false) or Series. */
    data class ManageLibraryGroups(val playlistId: Long, val series: Boolean) : Screen
    data object OptionCards : Screen
    data object SettingsOrder : Screen
    data object LeagueOrder : Screen
    /** Settings → Sports → Find a team. */
    data object TeamSearch : Screen
    data object RailOrder : Screen
    data object HomeSections : Screen
    /** Phones: which buttons are at the top and which in the bottom bar. */
    data object BarPlaces : Screen
    data object InfoBarLayout : Screen
    /** The long lists of Settings pages: guide sources, leagues, teams, radio scenery. */
    data object GuideSources : Screen
    data object SportsLeagues : Screen
    data object SportsTeams : Screen
    data object RadioScenery : Screen
    /** Settings → Remote buttons. */
    data object RemoteButtonSettings : Screen
    /** Movies & Series (Xtream accounts). */
    data object Library : Screen
    /** A Movies & Series row in full: a group ([category]), every title ([all]) or the newest films or series first ([newest]). */
    /** Someone from a title's cast (TMDB). */
    data class Person(val playlistId: Long, val personId: Long) : Screen
    data class LibraryAll(val series: Boolean, val category: String?, val all: Boolean, val newest: Boolean = false, val genre: String? = null) : Screen
    data class MovieDetails(val playlistId: Long, val streamId: Long) : Screen
    data class SeriesDetails(val playlistId: Long, val seriesId: Long) : Screen
    data class VodPlayer(val item: app.dayiplayer.data.VodPlay) : Screen
    data object Recordings : Screen
    /** Up to four channels at once. */
    data object MultiView : Screen
}

/** A tiny back stack; screens are cheap to recreate and state that must survive lives in view models/DB. */
class Navigator(initial: Screen) {
    private val stack = mutableStateListOf(initial)

    val current: Screen get() = stack.last()
    /** Every open screen, oldest first. */
    val entries: List<Screen> get() = stack
    val canGoBack: Boolean get() = stack.size > 1
    /** The screen under the current one, if any. */
    val previous: Screen? get() = stack.getOrNull(stack.lastIndex - 1)

    fun push(screen: Screen) {
        if (stack.last() != screen) stack.add(screen)
    }

    fun replaceAll(screen: Screen) {
        // One change: read from another thread in between (a restore), the stack was empty and `current` closed Dayi Player.
        androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
            stack.clear()
            stack.add(screen)
            section = null
        }
    }

    /**
     * The video fullscreen over the current screen, which Back returns to. Opened that way time and again, the screen is
     * in the stack only once: Sports → video → guide → Sports → video doesn't pile up.
     */
    fun playOver() {
        androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
            stack.removeRange(stack.indexOf(stack.last()) + 1, stack.size)
            stack.add(Screen.Player)
        }
    }

    fun back(): Boolean {
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        if (stack.size == 1) section = null
        return true
    }

    /** The section of the menu open over the Live screen. */
    private var section: Screen? = null

    /** Phones and tablets with a home page: Back from a section of the menu, or from the Live screen, goes there. */
    var backToHome by androidx.compose.runtime.mutableStateOf(false)

    /** The current screen was opened from the menu. */
    fun openedFromMenu() { section = stack.last() }

    /** The home page over the Live screen. */
    fun home() {
        androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
            replaceAll(Screen.Player)
            push(Screen.Home)
        }
    }

    /** The viewer's Back on a screen with nothing open of its own. (The app's own returns use [back].) */
    fun leave(): Boolean {
        val top = stack.lastOrNull()
        if (backToHome && stack.size == 2 && stack.first() == Screen.Player && top == section && top != Screen.Home) {
            home()
            return true
        }
        return back()
    }
}

val LocalGraph = staticCompositionLocalOf<AppGraph> { error("AppGraph not provided") }
val LocalNavigator = staticCompositionLocalOf<Navigator> { error("Navigator not provided") }

/** False for a screen drawn underneath another (Settings over the guide): it must not take Back or focus. */
val LocalScreenActive = androidx.compose.runtime.compositionLocalOf { true }

/** Settings and the screens it opens (Remote buttons, Option cards, the group and channel managers). */
fun Screen.isPartOfSettings(): Boolean = this == Screen.Settings || this == Screen.RemoteButtonSettings || this == Screen.OptionCards || this == Screen.LeagueOrder || this == Screen.TeamSearch || this == Screen.SettingsOrder || this == Screen.RailOrder || this == Screen.HomeSections || this == Screen.BarPlaces || this == Screen.InfoBarLayout ||
    this == Screen.GuideSources || this == Screen.SportsLeagues || this == Screen.SportsTeams || this == Screen.RadioScenery ||
    this is Screen.ManageGroups || this is Screen.ManageChannels || this is Screen.ManageLibraryGroups
