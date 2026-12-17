package app.dayiplayer.core.radio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverArtTest {
    private val json = """{"resultCount":2,"results":[
        {"wrapperType":"track","artistName":"Minor Rain","trackName":"Buzzer Funk","artworkUrl100":"https://is1.mzstatic.com/image/thumb/Music/x/y/100x100bb.jpg","trackId":1},
        {"artistName":"Other","trackName":"Another","artworkUrl100":"https://a/b/100x100bb.jpg","price":null}]}"""

    @Test fun parsesTracks() {
        val t = CoverArt.parse(json)
        assertEquals(2, t.size)
        assertEquals("Buzzer Funk", t[0].track)
        assertEquals("Minor Rain", t[0].artist)
    }

    @Test fun badJsonGivesNothing() {
        assertTrue(CoverArt.parse("[]").isEmpty())
        assertTrue(CoverArt.parse("""{"results":[]}""").isEmpty())
    }

    @Test fun picksTheRealSongAndAsksForABigCover() {
        assertEquals(
            "https://is1.mzstatic.com/image/thumb/Music/x/y/600x600bb.jpg",
            CoverArt.pick("Minor Rain - Buzzer Funk", CoverArt.parse(json)),
        )
    }

    @Test fun anotherSongIsNotAMatch() {
        assertNull(CoverArt.pick("Tarkan - Şımarık", CoverArt.parse(json)))
        // right title, wrong artist
        assertNull(CoverArt.pick("Someone Else - Buzzer Funk", CoverArt.parse(json)))
    }

    @Test fun turkishLettersAndCaseDoNotMatter() {
        val t = listOf(CoverArt.Track("Şımarık", "Tarkan", "https://x/100x100bb.jpg"))
        assertEquals("https://x/600x600bb.jpg", CoverArt.pick("TARKAN - SIMARIK", t))
    }

    @Test fun onlyArtistDashSongTitlesAreLookedUp() {
        assertTrue(CoverArt.lookupable("Minor Rain - Buzzer Funk"))
        assertFalse(CoverArt.lookupable("Haber Saati"))
        assertFalse(CoverArt.lookupable("Radyo - "))
        assertFalse(CoverArt.lookupable(" - x"))
    }

    @Test fun searchUrlIsEncoded() {
        val u = CoverArt.searchUrl("Sezen Aksu - Şarkı Söylemek")
        assertTrue(u.startsWith("https://itunes.apple.com/search?"))
        assertTrue(u.endsWith("term=Sezen+Aksu+%C5%9Eark%C4%B1+S%C3%B6ylemek"))
    }

    @Test fun bigLeavesOtherLinksAlone() {
        assertEquals("https://x/y.jpg", CoverArt.big("https://x/y.jpg"))
    }
}
