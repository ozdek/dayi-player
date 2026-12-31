package app.dayiplayer.ui.library

import android.app.Application
import org.robolectric.Shadows.shadowOf
import androidx.compose.ui.geometry.Offset
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isFocused
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasAnyChild
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import app.dayiplayer.AppGraph
import app.dayiplayer.data.LibraryRepository
import app.dayiplayer.data.db.MetaCacheEntity
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.data.db.RecordingEntity
import app.dayiplayer.data.db.RecordingStatus
import app.dayiplayer.data.db.SeriesEntity
import app.dayiplayer.data.db.VodMarkEntity
import app.dayiplayer.data.db.WatchProgressEntity
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Navigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.home.HomeScreen
import app.dayiplayer.ui.rememberKeptPlaces
import app.dayiplayer.ui.theme.DayiPlayerTheme
import app.dayiplayer.ui.theme.pageBackground
import app.dayiplayer.ui.waitTurning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A title opened far down a list, then Back: the list is where it was, on the title that was opened. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-xhdpi")
class BackToPlaceTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private lateinit var nav: Navigator

    @After
    fun tearDown() { LibraryTab.pick(false) }

    /** [more] adds what a test needs beside the films, to the playlist with that id. */
    private fun show(start: Screen, device: FormFactor = FormFactor.TV, groups: Int = 1, type: PlaylistType = PlaylistType.XTREAM, more: suspend (Long) -> Unit = {}) {
        WorkManagerTestInitHelper.initializeTestWorkManager(RuntimeEnvironment.getApplication(), Configuration.Builder().build())
        nav = Navigator(start)
        runBlocking(Dispatchers.IO) {
            val pid = graph.db.playlists().insert(PlaylistEntity(name = "Example", type = type, xtreamServer = "http://example.invalid", xtreamUser = "u", xtreamPass = "p", lastSyncAt = System.currentTimeMillis()))
            graph.db.vod().upsertMoviesBlocking(
                List(600) { i -> MovieEntity(pid, i.toLong(), "Film $i", if (groups == 1) "Action" else "Group ${i % groups}", null, null, "mp4", 100_000L - i, i, 1) },
            )
            graph.settings.update { it.copy(activePlaylistId = pid) }
            more(pid)
        }
        val s = runBlocking { graph.settings.settings.first() }
        rule.setContent {
            DayiPlayerTheme(s) {
                CompositionLocalProvider(LocalGraph provides graph, LocalNavigator provides nav, LocalFormFactor provides device) {
                    Box(Modifier.fillMaxSize().pageBackground({ null })) {
                        // As AppRoot shows them.
                        val places = rememberKeptPlaces(nav)
                        val screen = nav.current
                        places.Keep(screen) {
                            when (screen) {
                                Screen.Library -> LibraryScreen()
                                is Screen.LibraryAll -> LibraryAllScreen(screen.series, screen.category, screen.all, screen.newest, screen.genre)
                                is Screen.MovieDetails -> MovieDetailsScreen(screen.playlistId, screen.streamId)
                                is Screen.SeriesDetails -> SeriesDetailsScreen(screen.playlistId, screen.seriesId)
                                Screen.Home -> HomeScreen()
                                Screen.Recordings -> RecordingsScreen()
                                else -> Unit
                            }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun text(tag: String): String = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().firstOrNull()
        ?.config?.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()

    private fun focused(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().firstOrNull()
        ?.config?.getOrNull(SemanticsProperties.Focused) == true

    private fun top(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().positionInRoot

    private fun openAndComeBack(list: String, index: Int, item: String, film: Int) {
        rule.waitTurning(10_000) { exists(list) }
        rule.waitTurning(20_000) {
            runCatching { rule.onNodeWithTag(list).performScrollToIndex(index) } // until the titles are there
            rule.waitForIdle()
            text(item).contains("Film $film")
        }
        // The viewer's highlight is on it, as with a remote.
        rule.onNodeWithTag(item).performSemanticsAction(SemanticsActions.RequestFocus)
        settle()
        val before = top(item)
        rule.onNodeWithTag(item).performClick()
        rule.waitForIdle()
        assertEquals(film.toLong(), (nav.current as Screen.MovieDetails).streamId)
        rule.runOnUiThread { nav.back() }
        awaitFocus(item)
        assertBackAt(before, item)
    }

    /** On the Movies page: down to a row, along it to a poster, open it and Back. */
    private fun openFromRowAndComeBack(row: String, index: Int, film: Int) {
        rule.waitTurning(10_000) { exists("library_rows") }
        val item = "${row}_item_$index"
        rule.waitTurning(20_000) {
            runCatching { rule.onNodeWithTag("library_rows").performScrollToNode(hasTestTag(row)) }
            rule.waitForIdle()
            runCatching { rule.onNodeWithTag(row).performScrollToIndex(index - 2) } // in the middle of the row
            rule.waitForIdle()
            text(item).contains("Film $film")
        }
        rule.onNodeWithTag(item).performSemanticsAction(SemanticsActions.RequestFocus)
        settle()
        val before = top(item)
        rule.onNodeWithTag(item).performClick()
        rule.waitForIdle()
        assertEquals(film.toLong(), (nav.current as Screen.MovieDetails).streamId)
        rule.runOnUiThread { nav.back() }
        awaitFocus(item)
        assertBackAt(before, item)
    }

    /** [item] takes the highlight and OK; whatever it opens, Back returns to it, where it was on the screen. */
    private fun openBackOn(item: String, opened: (Screen) -> Boolean) {
        rule.onNodeWithTag(item).performSemanticsAction(SemanticsActions.RequestFocus)
        rule.waitForIdle()
        settle()
        val before = top(item)
        val words = text(item)
        val from = nav.current
        rule.onNodeWithTag(item).performClick()
        rule.waitTurning(10_000) { nav.current != from }
        assertTrue("opened ${nav.current}", opened(nav.current))
        rule.waitForIdle()
        settle()
        rule.runOnUiThread { nav.back() }
        awaitFocus(item)
        settle()
        assertEquals(words, text(item))
        assertBackAt(before, item)
    }

    /** Waits for the highlight on [item], and says where it is instead if it never comes. */
    private fun awaitFocus(item: String) {
        runCatching { rule.waitTurning(10_000) { focused(item) } }.onFailure {
            val now = rule.onAllNodes(isFocused()).fetchSemanticsNodes().map { n -> n.config.getOrNull(SemanticsProperties.TestTag) }
            throw AssertionError("$item not focused after Back: on ${nav.current}, focused $now, there: ${exists(item)}", it)
        }
    }

    /**
     * Lets what is on the way arrive: answers from the database (the sleep, then the main looper) and the growth of
     * the focused card, which moves its top edge. Waiting for idle alone does not run the looper.
     */
    private fun settle() {
        rule.waitForIdle()
        Thread.sleep(500)
        shadowOf(Looper.getMainLooper()).idle()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
    }

    /** [item] is back where it was, [before]; on a busy machine its last frames may still be on the way. */
    private fun assertBackAt(before: Offset, item: String) {
        settle()
        runCatching { rule.waitTurning(10_000) { top(item) == before } } // the assert says where it is
        assertEquals(before, top(item))
    }

    /** Waits for [item], scrolling each of [lists] (tag to index) towards it. */
    private fun reach(item: String, vararg lists: Pair<String, Int>) {
        runCatching {
            rule.waitTurning(20_000) {
                lists.forEach { (tag, index) ->
                    runCatching { rule.onNodeWithTag(tag).performScrollToIndex(index) }
                    rule.waitForIdle()
                }
                exists(item)
            }
        }.onFailure {
            val tags = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.TestTag)).fetchSemanticsNodes()
                .map { n -> n.config.getOrNull(SemanticsProperties.TestTag) }
            throw AssertionError("$item never appeared on ${nav.current}; there: $tags", it)
        }
        settle()
    }

    private suspend fun watched(pid: Long, films: Int) = repeat(films) { i ->
        graph.db.vod().saveProgress(WatchProgressEntity(pid, "movie:$i", "Film $i", null, 600_000, 6_000_000, updatedAt = 100_000L - i))
    }

    @Test
    fun continueWatching() {
        show(Screen.Library) { watched(it, 12) }
        reach("library_resume_3", "library_rows" to 0)
        openBackOn("library_resume_3") { it is Screen.VodPlayer }
    }

    @Test
    fun continueWatchingOnHome() {
        show(Screen.Home) { watched(it, 12) }
        reach("library_resume_3")
        openBackOn("library_resume_3") { it is Screen.VodPlayer }
    }

    @Test
    fun moreLikeThisOnAFilmsPage() {
        show(Screen.MovieDetails(1, 0))
        reach("details_more_12", "details_more" to 10)
        openBackOn("details_more_12") { it is Screen.MovieDetails }
    }

    @Test
    fun moreLikeThisOnAPhone() {
        show(Screen.MovieDetails(1, 0), FormFactor.PHONE)
        reach("details_more_12", "details_more" to 10)
        rule.onNodeWithTag("details_more_12").performScrollTo()
        openBackOn("details_more_12") { it is Screen.MovieDetails }
    }

    /** A series with two seasons, its episodes as kept from the last time (My list): no server is asked. */
    private suspend fun aSeries(pid: Long) {
        graph.db.vod().upsertSeriesBlocking(listOf(SeriesEntity(pid, 7, "Show", "Action", null, null, null, null, null, 1, 1)))
        graph.db.vod().addMark(VodMarkEntity(pid, "series:7", 0, 1))
        val json = (1..2).joinToString(",", "{\"episodes\":{", "}}") { season ->
            (1..20).joinToString(",", "\"$season\":[", "]") { e -> "{\"id\":\"${season * 100 + e}\",\"episode_num\":$e,\"title\":\"S$season E$e\",\"container_extension\":\"mp4\"}" }
        }
        graph.db.vod().cache(MetaCacheEntity(LibraryRepository.SERIES_INFO, "$pid|7|null", json, System.currentTimeMillis()))
    }

    private fun anEpisodeOfTheSecondSeason(device: FormFactor) {
        show(Screen.SeriesDetails(1, 7), device) { aSeries(it) }
        rule.waitTurning(20_000) { exists("series_season_2") }
        rule.onNodeWithTag("series_season_2").performClick()
        settle()
        if (device == FormFactor.TV) {
            rule.waitTurning(20_000) { exists("series_episode_0") }
            rule.onNode(hasScrollToIndexAction() and hasAnyChild(hasTestTag("series_episode_0"))).performScrollToIndex(11)
        }
        rule.waitTurning(20_000) { exists("series_episode_12") }
        if (device != FormFactor.TV) rule.onNodeWithTag("series_episode_12").performScrollTo()
        settle()
        openBackOn("series_episode_12") { it is Screen.VodPlayer }
    }

    @Test
    fun anEpisode() = anEpisodeOfTheSecondSeason(FormFactor.TV)

    @Test
    fun anEpisodeOnAPhone() = anEpisodeOfTheSecondSeason(FormFactor.PHONE)

    @Test
    fun aRecording() {
        show(Screen.Recordings) { pid ->
            repeat(30) { i ->
                graph.db.recordings().insert(RecordingEntity(playlistId = pid, stableKey = "k$i", channelName = "Channel", title = "Show $i", startMs = 100_000L - i, stopMs = 200_000L, status = RecordingStatus.DONE, path = "/nowhere/$i.ts"))
            }
        }
        rule.waitTurning(20_000) { exists("recording_0") }
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(20)
        rule.waitTurning(20_000) { exists("recording_play_20") }
        openBackOn("recording_play_20") { it is Screen.VodPlayer }
    }

    @Test
    fun recentlyAddedRow() {
        show(Screen.Library)
        openFromRowAndComeBack("library_row_recent", 12, 12)
    }

    @Test
    fun recentlyAddedRowOnAPhone() {
        show(Screen.Library, FormFactor.PHONE)
        openFromRowAndComeBack("library_row_recent", 12, 12)
    }

    @Test
    fun aGroupsRowFarDown() {
        show(Screen.Library, groups = 30)
        openFromRowAndComeBack("library_row_Group 16", 9, 286)
    }

    @Test
    fun recentlyAddedFarDown() {
        show(Screen.LibraryAll(series = false, category = null, all = true, newest = true))
        openAndComeBack("library_grid", 400, "library_item_400", 400)
    }

    @Test
    fun recentlyAddedNearTheTop() {
        show(Screen.LibraryAll(series = false, category = null, all = true, newest = true))
        openAndComeBack("library_grid", 50, "library_item_50", 50)
    }

    @Test
    fun recentlyAddedFarDownOnAPhone() {
        show(Screen.LibraryAll(series = false, category = null, all = true, newest = true), FormFactor.PHONE)
        openAndComeBack("library_grid", 400, "library_item_400", 400)
    }
}
