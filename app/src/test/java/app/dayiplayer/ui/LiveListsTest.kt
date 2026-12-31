package app.dayiplayer.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import app.dayiplayer.AppGraph
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.Category
import app.dayiplayer.data.LivePrefs
import app.dayiplayer.data.db.CategoryRow
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.data.liveListIds
import app.dayiplayer.ui.guide.GroupEntry
import app.dayiplayer.ui.guide.GroupsColumn
import app.dayiplayer.ui.guide.LiveList
import app.dayiplayer.ui.guide.combinedEntries
import app.dayiplayer.ui.guide.groupEntries
import app.dayiplayer.ui.guide.shownEntries
import app.dayiplayer.ui.guide.toggledList
import app.dayiplayer.ui.phone.PhoneGroups
import app.dayiplayer.ui.phone.LiveGroups
import app.dayiplayer.ui.player.ChannelPanel
import app.dayiplayer.ui.player.RailEntry
import app.dayiplayer.ui.player.railCombined
import app.dayiplayer.ui.player.railEntries
import app.dayiplayer.ui.player.shownRail
import app.dayiplayer.ui.theme.DayiPlayerTheme
import app.dayiplayer.ui.theme.pageBackground
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Several playlists' groups in one list on Live TV. With SETTINGS_SHOTS set to a folder it also saves pictures there. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class LiveListsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private val language = System.getenv("SHOTS_LANGUAGE") ?: "en"
    private val label get() = t("All lists") + " (3)"
    private fun playlist(id: Long, name: String, enabled: Boolean = true) =
        PlaylistEntity(id = id, name = name, type = PlaylistType.M3U_URL, enabled = enabled)
    private val home = playlist(1, "Home")
    private val second = playlist(2, "Second")
    private val third = playlist(3, "Third")
    private val playlists = listOf(home, second, third)
    private val groups = listOf(CategoryRow("News", 24), CategoryRow("Sports", 61))
    private val lists = listOf(
        LiveList(home, groups, locked = false),
        LiveList(second, listOf(CategoryRow("News", 37), CategoryRow("Kids", 18)), locked = false),
        LiveList(third, listOf(CategoryRow("Night", 5)), locked = true),
    )
    private val entries by lazy { combinedEntries(groupEntries(groups, playlists, activeId = 1), lists, activeId = 1) }

    private fun names(list: List<GroupEntry>) = list.map {
        when (it) {
            is GroupEntry.ListHeader -> "[${it.playlist.name}]"
            is GroupEntry.Pick -> (it.category as? Category.Group)?.let { g -> "${g.name}@${g.playlistId ?: 1}" } ?: "own"
            else -> "?"
        }
    }.filter { it != "own" }

    @Test
    fun theOneInUseIsAlwaysListed() {
        assertEquals(emptyList<Long>(), liveListIds(LivePrefs(), playlists, 1))
        assertEquals(listOf(1L, 2L, 3L), liveListIds(LivePrefs(allPlaylists = true), playlists, 2))
        assertEquals(listOf(1L, 3L), liveListIds(LivePrefs(playlists = setOf("3")), playlists, 1))
        assertEquals(emptyList<Long>(), liveListIds(LivePrefs(playlists = setOf("2")), listOf(home, playlist(2, "Off", enabled = false)), 1))
    }

    @Test
    fun sameNamedGroupsStayApartAndTitlesFold() {
        assertEquals(listOf("[Home]", "News@1", "Sports@1", "[Second]", "News@2", "Kids@2", "[Third]"), names(shownEntries(entries, emptySet())))
        assertEquals(listOf("[Home]", "[Second]", "News@2", "Kids@2", "[Third]"), names(shownEntries(entries, toggledList(emptySet(), 1))))
        // A search looks into folded lists too, each match under its playlist.
        assertEquals(listOf("[Home]", "News@1", "[Second]", "News@2"), names(shownEntries(entries, setOf("1", "2"), "news")))
    }

    @Test
    fun thePlayersListFoldsTheSameWay() {
        val flat = railEntries(groups, playlists, activeId = 1)
        val rail = shownRail(railCombined(flat, lists, 1), setOf("1"))
        assertEquals(RailEntry.Search, rail.first())
        assertEquals(RailEntry.Settings, rail.last())
        assertEquals(listOf(false, true, false), rail.filterIsInstance<RailEntry.ListHeader>().map { it.header.open })
        assertEquals(
            listOf(Category.Group("News", 2), Category.Group("Kids", 2)),
            rail.filterIsInstance<RailEntry.Pick>().map { it.category }.filterIsInstance<Category.Group>(),
        )
        assertEquals(emptyList<RailEntry>(), rail.filterIsInstance<RailEntry.SwitchPlaylist>())
    }

    private fun picture(name: String) {
        val dir = System.getenv("SETTINGS_SHOTS") ?: return
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(android.graphics.Canvas(b)) }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun show(form: FormFactor, content: @androidx.compose.runtime.Composable () -> Unit) {
        I18n.use(RuntimeEnvironment.getApplication(), language)
        rule.setContent {
            DayiPlayerTheme(AppSettings(language = language)) {
                CompositionLocalProvider(LocalGraph provides graph, LocalFormFactor provides form, LocalNavigator provides Navigator(Screen.Guide)) {
                    Row(Modifier.fillMaxSize().pageBackground({ null })) { content() }
                }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun theGuidesColumnShowsATitlePerPlaylist() {
        show(FormFactor.TV) {
            GroupsColumn(
                "Home", entries = entries, selected = Category.Group("News", 2), onPick = {}, onSwitch = {}, onLeft = {}, onRight = {},
                listsLabel = label,
            )
        }
        rule.onNodeWithTag("guide_lists_chip").assertIsDisplayed()
        rule.onNodeWithTag("group_list_2").assertIsDisplayed()
        picture("tv-rehber")
    }

    @Test
    @Config(qualifiers = "w393dp-h851dp-port-xxhdpi")
    fun thePhonesGroupsSheetShowsATitlePerPlaylist() {
        show(FormFactor.PHONE) {
            PhoneGroups(
                all = entries, selected = Category.Group("News", 2), onPick = {}, onSwitch = {}, playlists = playlists, activeId = 1,
                live = LiveGroups(label, AppSettings(language = language)),
            )
        }
        rule.onNodeWithTag("phone_groups_list").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("phone_lists_chip").assertIsDisplayed()
        rule.onNodeWithTag("phone_groups_list_1").assertIsDisplayed()
        System.getenv("SETTINGS_SHOTS")?.let { dir ->
            val view = org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView
            val sheet = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            rule.runOnUiThread { view.draw(android.graphics.Canvas(sheet)) }
            File(dir, "telefon-gruplar.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun thePlayersListShowsATitlePerPlaylist() {
        val rail = shownRail(railCombined(railEntries(groups, playlists, activeId = 1), lists, 1), emptySet())
        show(FormFactor.TV) {
            val none = remember { flowOf(PagingData.empty<ChannelEntity>()) }.collectAsLazyPagingItems()
            ChannelPanel(
                channels = none, category = Category.Group("News", 2), current = null, categoriesFocused = true, railEntries = rail,
                favorites = emptySet(), nowNext = emptyMap(), showNumbers = true, showProgramme = true, showDescription = false,
                initialIndex = 0, requestNowNext = {}, onTune = {}, onRail = {}, onOpenRail = {}, onCloseRail = {},
            )
        }
        rule.onNodeWithTag("rail_list_2").assertIsDisplayed()
        picture("tv-oynatici")
    }
}
