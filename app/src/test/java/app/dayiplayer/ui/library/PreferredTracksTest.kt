package app.dayiplayer.ui.library

import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.preferredTextLanguage
import app.dayiplayer.data.textLanguages
import app.dayiplayer.data.withSubtitleLanguage
import app.dayiplayer.player.TrackOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PreferredTracksTest {
    private fun track(language: String?, label: String = language.orEmpty(), selected: Boolean = false) = TrackOption(0, 0, label, selected, language)

    private val all = listOf(track("de"), track("en"), track(null, "Forced"), track("tr"), track("fr", selected = true), track("es", "OpenSubtitles"))

    @Test
    fun preferredLanguagesInTheirOrderThenTheOnesAlreadyChosen() {
        assertEquals(listOf("tr", "en", "fr", "OpenSubtitles"), preferredTracks(all, listOf("tr", "en")).map { it.label })
    }

    @Test
    fun everythingWithoutAPreferenceOrAMatch() {
        assertEquals(all, preferredTracks(all, emptyList()))
        assertEquals(all, preferredTracks(all, listOf("ja")))
    }

    @Test
    fun theThreePlaces() {
        var s = AppSettings().withSubtitleLanguage(1, "en")
        assertNull(s.preferredTextLanguage)
        s = s.withSubtitleLanguage(0, "tr").withSubtitleLanguage(2, "de")
        assertEquals(listOf("tr", "en", "de"), s.textLanguages)
        // A language chosen for another place moves there, the one that was there takes its old place.
        assertEquals(listOf("de", "en", "tr"), s.withSubtitleLanguage(0, "de").subtitleLanguages)
        assertEquals(listOf("tr"), s.withSubtitleLanguage(2, null).withSubtitleLanguage(1, null).subtitleLanguages)
    }
}
