package app.dayiplayer.core.radio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioBrowserTest {
    @Test fun pathCarriesFilters() {
        val p = RadioBrowser.searchPath("tr", "Süper FM", "pop", 100)
        assertTrue(p.startsWith("/json/stations/search?order=clickcount&reverse=true&hidebroken=true&limit=100&offset=100"))
        assertTrue(p.contains("&countrycode=TR"))
        assertTrue(p.contains("&name=S%C3%BCper+FM"))
        assertTrue(p.contains("&tag=pop"))
        assertEquals(false, RadioBrowser.searchPath("", "", "", 0).contains("countrycode"))
    }

    @Test fun parsesStations() {
        val json = """[
          {"stationuuid":"a1","name":" Power FM ","url":"http://x/a","url_resolved":"http://x/a.mp3","favicon":"https://x/l.png","tags":"pop,turkish","countrycode":"TR","codec":"MP3","bitrate":128,"clickcount":900,"extra":{"k":1}},
          {"stationuuid":"b2","name":"No link","url":"","url_resolved":""},
          {"stationuuid":"c3","name":"Plain","url":"https://y/s","url_resolved":null,"favicon":""}
        ]"""
        val s = RadioBrowser.parse(json)
        assertEquals(2, s.size)
        assertEquals("Power FM", s[0].name)
        assertEquals("http://x/a.mp3", s[0].url)
        assertEquals(128, s[0].bitrate)
        assertEquals("https://y/s", s[1].url)
        assertEquals(null, s[1].logo)
    }
}
