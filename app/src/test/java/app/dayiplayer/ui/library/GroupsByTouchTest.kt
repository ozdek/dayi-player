package app.dayiplayer.ui.library

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.dayiplayer.ui.components.LocalListTags
import app.dayiplayer.ui.components.PinDialog
import app.dayiplayer.ui.components.listTags
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import app.dayiplayer.AppGraph
import app.dayiplayer.data.db.FilmGenreEntity
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.I18n
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Navigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.theme.DayiPlayerTheme
import app.dayiplayer.ui.theme.pageBackground
import app.dayiplayer.ui.waitTurning
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Movies & Series: the groups open with the Groups button on every screen, and with a swipe on phones and tablets. SETTINGS_SHOTS saves pictures. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-port-xhdpi")
class GroupsByTouchTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private val nav = Navigator(Screen.Library)
    private val language = System.getenv("SHOTS_LANGUAGE") ?: "en"

    @After
    fun tearDown() { LibraryTab.pick(false); I18n.use(RuntimeEnvironment.getApplication(), "en") }

    private fun show(device: FormFactor = FormFactor.PHONE, group: String? = null, together: Boolean = false, second: Boolean = false, locked: Boolean = false) {
        I18n.use(RuntimeEnvironment.getApplication(), language)
        runBlocking(Dispatchers.IO) {
            val pid = graph.db.playlists().insert(PlaylistEntity(name = "Example", type = PlaylistType.M3U_FILE))
            val groups = listOf("Action", "Comedy", "Drama", "Family", "Science fiction", "Documentary")
            graph.db.vod().upsertMoviesBlocking(
                groups.flatMapIndexed { g, name -> List(12) { i -> MovieEntity(pid, g * 100L + i, "$name film ${i + 1}", name, null, null, "mp4", null, g * 100 + i, 1) } },
            )
            if (second) {
                val other = graph.db.playlists().insert(PlaylistEntity(name = "Other list", type = PlaylistType.M3U_FILE))
                graph.db.vod().upsertMoviesBlocking(
                    listOf("Action", "Western").flatMapIndexed { g, name -> List(4) { i -> MovieEntity(other, 900L + g * 10 + i, "$name other ${i + 1}", name, null, null, "mp4", null, g * 10 + i, 1) } },
                )
                if (locked) graph.settings.update { it.copy(pinHash = app.dayiplayer.data.Parental.hash("1234"), pin = it.pin.copy(lockedPlaylists = setOf(other.toString()))) }
            }
            graph.settings.update { it.copy(activePlaylistId = pid, language = language, library = it.library.copy(together = together)) }
        }
        val s = runBlocking { graph.settings.settings.first() }
        rule.setContent {
            DayiPlayerTheme(s) {
                val playlists by graph.playlists.playlists.collectAsState(emptyList())
                CompositionLocalProvider(LocalGraph provides graph, LocalNavigator provides nav, LocalFormFactor provides device, LocalListTags provides listTags(playlists)) {
                    Box(Modifier.fillMaxSize().pageBackground({ null })) {
                        if (group == null) LibraryScreen() else LibraryAllScreen(series = false, category = group, all = false)
                        // As AppRoot: the PIN pad over the screen.
                        val pin by graph.player.pinRequest.collectAsState()
                        if (pin != null) PinDialog("PIN", onPin = { val retry = pin; graph.player.unlock(); graph.player.pinRequest.value = null; retry?.invoke(); true }, onCancel = { graph.player.pinRequest.value = null })
                    }
                }
            }
        }
        rule.waitTurning(10_000) { exists("library_groups") && (exists("library_grid") || exists("library_rows")) }
        rule.waitForIdle()
    }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    /** Across the middle of [tag], by [dp] (to the right, or left when negative). */
    private fun swipe(tag: String, dp: Int, x: Float = 0.3f, y: Float = 0.5f) {
        rule.onNodeWithTag(tag).performTouchInput {
            val from = Offset(width * x, height * y)
            swipe(from, from + Offset(dp * density, 0f), durationMillis = 200)
        }
        rule.waitForIdle()
    }

    private fun shot(name: String) {
        val folder = System.getenv("SETTINGS_SHOTS") ?: return
        rule.runOnUiThread {
            val view = rule.activity.window.decorView
            val picture = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(picture))
            File(folder, "$name.png").outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun aSwipeOverThePostersOpensTheGroupsAndOneBackClosesThem() {
        show()
        rule.waitTurning(10_000) { exists("library_rows") && rule.onAllNodesWithTag("library_rows").fetchSemanticsNodes().isNotEmpty() }
        shot("phone-home")
        swipe("library_rows", 150)
        assertTrue(exists("library_drawer"))
        rule.waitTurning(5_000) { exists("library_drawer_2") }
        shot("phone-groups")
        swipe("library_drawer", -150, x = 0.8f)
        assertFalse(exists("library_drawer"))
    }

    @Test
    fun aRowThatHasMovedKeepsTheSwipe() {
        show()
        // On the row itself, once it is there: the middle of the page holds nothing while the titles load.
        rule.waitTurning(10_000) { exists("library_row_Action_item_0") }
        swipe("library_row_Action", -250, x = 0.9f)
        val moved = rule.onNodeWithTag("library_row_Action").fetchSemanticsNode().config[SemanticsProperties.HorizontalScrollAxisRange]
        assertTrue(moved.value() > 0f)
        swipe("library_row_Action", 120)
        assertFalse(exists("library_drawer"))
    }

    @Test
    fun aFilmGenreShowsItsFilms() {
        show()
        runBlocking(Dispatchers.IO) {
            val pid = graph.db.playlists().all().single().id
            graph.db.vod().upsertFilmGenres(listOf(FilmGenreEntity(pid, 0, "Thriller")))
        }
        rule.onNodeWithTag("library_genres_button").performClick()
        rule.waitTurning(10_000) { exists("library_genre_0") }
        shot("phone-genres")
        rule.onNodeWithTag("library_genre_0").performClick()
        rule.waitForIdle()
        val open = nav.current as Screen.LibraryAll
        assertFalse(open.series)
        assertEquals("Thriller", open.genre)
    }

    @Test
    fun filmsWithoutGenresOfferToCollectThem() {
        show()
        rule.onNodeWithTag("library_genres_button").performClick()
        rule.waitTurning(10_000) { exists("library_genre_collect") }
        rule.onNodeWithTag("library_genre_collect").performClick()
        rule.waitTurning(10_000) { !exists("library_genre_collect") }
        assertTrue(runBlocking { graph.settings.settings.first() }.menu.filmGenres)
        assertTrue(exists("library_drawer"))
    }

    @Test
    fun allClearsTheChosenGenre() {
        show(group = "Action")
        runBlocking(Dispatchers.IO) {
            val pid = graph.db.playlists().all().single().id
            graph.db.vod().upsertFilmGenres(listOf(FilmGenreEntity(pid, 0, "Thriller")))
        }
        fun titled(title: String) = rule.onAllNodesWithText(title, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        rule.waitTurning(10_000) { titled("Action film 2") }
        rule.onNodeWithTag("library_genres_button").performClick()
        rule.waitTurning(10_000) { exists("library_genre_0") }
        rule.onNodeWithTag("library_genre_0").performClick()
        rule.waitTurning(10_000) { titled("Action film 1") && !titled("Action film 2") }
        rule.onNodeWithTag("library_groups").performClick()
        rule.waitTurning(5_000) { exists("library_drawer_all") }
        rule.onNodeWithTag("library_drawer_all").performClick()
        rule.waitTurning(10_000) { titled("Action film 2") }
    }

    @Test
    fun aGroupOpensWithATap() {
        show()
        rule.onNodeWithTag("library_groups").performClick()
        rule.waitTurning(5_000) { exists("library_drawer_1") }
        rule.onNodeWithTag("library_drawer_1").performClick()
        rule.waitForIdle()
        val open = nav.current as Screen.LibraryAll
        assertEquals(false, open.all)
        assertTrue(open.category != null)
        assertFalse(exists("library_drawer"))
    }

    @Test
    fun aTapBesideTheGroupsClosesThem() {
        show()
        rule.onNodeWithTag("library_groups").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("library_drawer_beside").performTouchInput { down(Offset(width - 10f, height / 2f)); up() }
        rule.waitForIdle()
        assertFalse(exists("library_drawer"))
        assertEquals(Screen.Library, nav.current)
    }

    @Test
    fun aGroupsPageChangesItsGroupInPlace() {
        show(group = "Drama")
        rule.waitTurning(10_000) { exists("library_item_0") }
        swipe("library_grid", 150)
        rule.waitTurning(5_000) { exists("library_drawer_2") }
        shot("phone-group-page")
        rule.onNodeWithTag("library_drawer_0").performClick()
        rule.waitForIdle()
        assertFalse(exists("library_drawer"))
        rule.waitTurning(10_000) { runCatching { rule.onNodeWithText("Action film 1").assertExists() }.isSuccess }
        shot("phone-group-page-after")
        assertEquals(Screen.Library, nav.current)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun aTabletHasTheGroupsDrawer() {
        show(FormFactor.TABLET, second = true)
        shot("tablet-home")
        swipe("library_rows", 200)
        rule.waitTurning(5_000) { exists("library_drawer_2") }
        shot("tablet-groups")
    }

    private val tv = "w960dp-h540dp-land-television-xhdpi"

    private fun focus(tag: String) {
        rule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.RequestFocus)
        rule.waitForIdle()
    }

    @OptIn(ExperimentalTestApi::class)
    private fun press(key: Key) {
        rule.onNode(isFocused()).performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun focused(tag: String) = runCatching { rule.onNodeWithTag(tag).assertIsFocused() }.isSuccess

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    fun aTvShowsTheGenresAndAGroupsButton() {
        show(FormFactor.TV, together = true)
        runBlocking(Dispatchers.IO) {
            val pid = graph.db.playlists().all().single().id
            graph.db.vod().upsertFilmGenres(listOf(FilmGenreEntity(pid, 0, "Thriller")))
        }
        rule.waitTurning(10_000) { exists("library_rows") }
        shot("tv-home")
        focus("library_groups")
        press(Key.DirectionCenter)
        rule.waitTurning(5_000) { exists("library_drawer_2") }
        back()
        assertFalse(exists("library_drawer"))
        rule.waitTurning(5_000) { focused("library_groups") }
        // The genres stand beside the groups and open the same way.
        press(Key.DirectionRight)
        assertTrue(focused("library_genres_button"))
        press(Key.DirectionCenter)
        rule.waitTurning(5_000) { exists("library_genre_0") && focused("library_genre_any") }
        back()
        rule.waitTurning(5_000) { focused("library_genres_button") }
        press(Key.DirectionCenter)
        // The list of genres is read again each time it opens: Down needs its first row there.
        rule.waitTurning(5_000) { exists("library_genre_0") && focused("library_genre_any") }
        press(Key.DirectionDown)
        assertTrue(focused("library_genre_0"))
        press(Key.DirectionCenter)
        assertEquals("Thriller", (nav.current as Screen.LibraryAll).genre)
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    fun aTvsGroupPageHasTheGroupsButton() {
        show(FormFactor.TV, group = "Drama")
        rule.waitTurning(5_000) { focused("library_item_0") } // where the remote starts
        focus("library_groups")
        press(Key.DirectionCenter)
        rule.waitTurning(5_000) { exists("library_drawer_2") }
        shot("tv-group-page")
        back()
        assertFalse(exists("library_drawer"))
        rule.waitTurning(5_000) { focused("library_groups") }
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    fun aTvsLeftInsideAGroupBringsTheGroupsBack() {
        show(FormFactor.TV, group = "Drama")
        rule.waitTurning(5_000) { focused("library_item_0") }
        // Between posters Left only moves along; from the first one it opens the groups, on the group shown.
        press(Key.DirectionRight)
        press(Key.DirectionLeft)
        assertTrue(focused("library_item_0"))
        assertFalse(exists("library_drawer"))
        press(Key.DirectionLeft)
        rule.waitTurning(5_000) { focused("library_drawer_2") }
        back()
        rule.waitTurning(5_000) { focused("library_item_0") }
        press(Key.DirectionLeft)
        rule.waitTurning(5_000) { focused("library_drawer_2") }
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertFalse(exists("library_drawer"))
        rule.waitTurning(10_000) { focused("library_item_0") && rule.onAllNodesWithText("Family").fetchSemanticsNodes().isNotEmpty() }
        press(Key.DirectionLeft)
        rule.waitTurning(5_000) { focused("library_drawer_3") }
    }

    /** Films on a page of their own: no "All" tab; My list once a film is on it, left again with Back or a second press. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    fun aTvsFilmPageHasNoAllTabAndItsOwnMyList() {
        show(FormFactor.TV)
        rule.waitTurning(10_000) { exists("library_rows") && focused("library_groups") }
        assertFalse(exists("library_tab_all"))
        assertFalse(exists("library_tab_mylist"))
        // Left on the first button opens the groups, and Back returns there.
        press(Key.DirectionLeft)
        rule.waitTurning(5_000) { exists("library_drawer_2") }
        back()
        rule.waitTurning(5_000) { focused("library_groups") }
        runBlocking(Dispatchers.IO) {
            val pid = graph.db.playlists().all().single().id
            graph.library.toggleMark(pid, app.dayiplayer.data.LibraryRepository.movieKey(0), app.dayiplayer.data.LibraryRepository.MY_LIST)
        }
        rule.waitTurning(10_000) { exists("library_tab_mylist") }
        shot("tv-films")
        press(Key.DirectionLeft)
        assertTrue(focused("library_tab_mylist"))
        press(Key.DirectionCenter)
        rule.waitTurning(5_000) { !exists("library_genres_button") }
        shot("tv-films-mylist")
        back()
        rule.waitTurning(5_000) { exists("library_genres_button") && focused("library_groups") }
        focus("library_tab_mylist")
        press(Key.DirectionCenter)
        rule.waitTurning(5_000) { !exists("library_genres_button") }
        press(Key.DirectionCenter)
        rule.waitTurning(5_000) { exists("library_genres_button") }
        press(Key.DirectionLeft)
        rule.waitTurning(5_000) { exists("library_drawer_2") }
    }

    private fun picked() = runBlocking { graph.settings.settings.first() }.library.playlists.size

    private fun openPlaylists() {
        rule.onNodeWithTag("library_groups").performClick()
        rule.waitTurning(5_000) { exists("library_drawer_lists") }
        rule.onNodeWithTag("library_drawer_lists").performClick()
        rule.waitTurning(5_000) { exists("library_playlist_dialog") && titled("Other list") }
    }

    private fun titled(text: String) = rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** A playlist's row in the window, by its name. */
    private fun tick(name: String) {
        rule.onNode(hasText(name) and hasAnyAncestor(hasTestTag("library_playlist_dialog")) and hasClickAction()).performClick()
        rule.waitForIdle()
    }

    @Test
    fun thePlaylistsArePickedAboveTheGroups() {
        show(second = true)
        assertFalse(exists("library_playlist_picker"))
        openPlaylists()
        shot("phone-lists-window")
        tick("Other list")
        rule.waitTurning(10_000) { picked() == 2 && titled("Western") }
        back()
        rule.waitTurning(5_000) { !exists("library_playlist_dialog") }
        assertTrue(exists("library_drawer"))
        assertTrue(exists("list_tag"))
        shot("phone-groups-lists")
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    fun aTvPicksALockedPlaylistAboveTheGroups() {
        show(FormFactor.TV, second = true, locked = true)
        focus("library_groups")
        press(Key.DirectionCenter)
        // The button above the groups comes with the playlists, which can be read after the groups.
        rule.waitTurning(5_000) { focused("library_drawer_recent") && exists("library_drawer_lists") }
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        assertTrue(focused("library_drawer_lists"))
        shot("tv-groups-lists")
        press(Key.DirectionCenter)
        fun on(name: String) = rule.onAllNodes(isFocused() and hasText(name, substring = true)).fetchSemanticsNodes().isNotEmpty()
        rule.waitTurning(5_000) { exists("library_playlist_dialog") && on(app.dayiplayer.ui.t("The playlist in use")) }
        repeat(3) { press(Key.DirectionDown) }
        assertTrue(on("Other list"))
        shot("tv-lists-window")
        press(Key.DirectionCenter)
        rule.waitTurning(5_000) { exists("pin_dialog") && !exists("library_playlist_dialog") }
        back()
        rule.waitTurning(5_000) { !exists("pin_dialog") && exists("library_playlist_dialog") && on(app.dayiplayer.ui.t("The playlist in use")) }
        repeat(3) { press(Key.DirectionDown) }
        press(Key.DirectionCenter)
        rule.waitTurning(5_000) { exists("pin_dialog") }
        repeat(4) { press(Key.DirectionCenter) }
        rule.waitTurning(10_000) { !exists("pin_dialog") && picked() == 2 && exists("library_playlist_dialog") }
        back()
        rule.waitTurning(5_000) { !exists("library_playlist_dialog") && focused("library_drawer_lists") }
    }

    @Test
    fun aGroupThatGoesWithItsPlaylistGivesWayToAll() {
        show(group = "Drama", second = true)
        openPlaylists()
        // The other one on, then the first one (which alone has Drama) off.
        tick("Other list")
        rule.waitTurning(10_000) { picked() == 2 }
        tick("Example")
        back()
        rule.waitTurning(10_000) { picked() == 1 && !titled("Drama") && exists("library_grid") }
    }

    @Test
    @Config(qualifiers = "w600dp-h960dp-port-xhdpi")
    fun anUprightTabletHasRoomForBoth() {
        show(FormFactor.TABLET)
        swipe("library_rows", 200)
        rule.waitTurning(5_000) { exists("library_drawer_2") }
        shot("tablet-upright-groups")
    }
}
