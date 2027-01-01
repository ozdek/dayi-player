package app.dayiplayer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = android.app.Application::class)
class HomeSectionsTest {

    @Test
    fun theAppsSectionsStartOnAndTmdbsOff() {
        val s = HomeSections()
        assertEquals(HomeSections.APP, s.shown())
        assertTrue(s.isOn(HomeSections.BANNER))
        assertFalse(s.isOn(HomeSections.TRENDING))
        assertEquals(HomeSections.TRENDING, s.toggle(HomeSections.TRENDING).shown().last())
        assertFalse(HomeSections.SPORTS in s.toggle(HomeSections.SPORTS).shown())
        assertEquals(s, s.toggle(HomeSections.SPORTS).toggle(HomeSections.SPORTS))
    }

    @Test
    fun aSectionMovesAndAListComesAndGoes() {
        val moved = HomeSections().move(HomeSections.FAVORITES, -1)
        assertEquals(listOf(HomeSections.FAVORITES, HomeSections.CONTINUE), moved.ids().take(2))
        assertEquals(moved, moved.move(HomeSections.FAVORITES, -1))
        val with = moved.add(HomeList(7, "Mine"))
        val id = HomeSections.listId(7)
        assertEquals(id, with.shown().last())
        assertEquals(id, with.move(id, -100).ids().last())
        assertEquals("Mine", with.list(id)?.name)
        assertEquals(moved.ids(), with.move(id, -1).remove(7).ids())
    }

    @Test
    fun simklsRowsStartOff() {
        val s = HomeSections()
        HomeSections.SIMKL.forEach { assertFalse(s.isOn(it)) }
        assertTrue(s.ids().containsAll(HomeSections.SIMKL))
        val on = s.toggle(HomeSections.SIMKL_TRENDING_FILMS)
        assertEquals(HomeSections.SIMKL_TRENDING_FILMS, on.shown().last())
        assertEquals(s, on.toggle(HomeSections.SIMKL_TRENDING_FILMS))
    }

    @Test
    fun aListIsNamedByItsLinkOrNumber() {
        assertEquals(8201L, HomeSections.listNumber(" https://www.themoviedb.org/list/8201-some-name "))
        assertEquals(8201L, HomeSections.listNumber("themoviedb.org/tr-TR/list/8201"))
        assertEquals(8201L, HomeSections.listNumber("8201"))
        assertNull(HomeSections.listNumber("https://www.themoviedb.org/movie/8201"))
        assertNull(HomeSections.listNumber("0"))
        assertNull(HomeSections.listNumber("my list"))
    }

    @Test
    fun theListsAreKeptAsText() {
        val lists = listOf(HomeList(7, "A, \"quoted\" name"), HomeList(8, "Two"))
        assertEquals(lists, HomeSections.decodeLists(HomeSections.encodeLists(lists)))
        assertNull(HomeSections.encodeLists(emptyList()))
        assertEquals(emptyList<HomeList>(), HomeSections.decodeLists("broken"))
    }
}
