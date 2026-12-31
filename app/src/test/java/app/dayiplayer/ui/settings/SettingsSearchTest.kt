package app.dayiplayer.ui.settings

import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.ai.CATALOGUE
import app.dayiplayer.ui.I18n
import org.json.JSONObject
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The settings search, and that every setting has a page to be found on. */
@RunWith(RobolectricTestRunner::class)
class SettingsSearchTest {
    // Before too: the language is shared by the whole run, and a screen test can leave it at "en-US" (colour → color).
    @Before
    @After
    fun english() = I18n.use(RuntimeEnvironment.getApplication(), "en")

    private fun labels(query: String, tv: Boolean = true) = searchSettings(query, tv).map { it.label }

    @Test
    fun everySettingIsOnAPage() {
        CATALOGUE.forEach { assertNotNull("${it.id} is on \"${it.section}\", which is no page (tools/ai/settings_catalogue.py)", Section.named(it.section)) }
        assertEquals("one tag per page", Section.entries.size, Section.entries.map { it.tag }.toSet().size)
    }

    @Test
    fun everySettingIsFoundByItsOwnName() {
        for (tv in listOf(true, false)) {
            val found = CATALOGUE.filter { info -> searchSettings(info.label.replace("%s", ""), tv).any { it.row == info.id } }.map { it.id }
            val left = CATALOGUE.map { it.id } - found.toSet()
            assertTrue("not found: $left", left.all { it in setOf("setting_touch_gestures", "setting_follow_tilt", "setting_fullscreen_upright", "setting_status_bar", "setting_resume_phone", "setting_phone_guide_minutes", "setting_background_playback", "setting_programmes_beside_list", "setting_details_beside_list") })
        }
    }

    @Test
    fun namesComeBeforeHelpLines() {
        assertEquals("Buffer size", labels("buffer").first())
        assertEquals("Subtitles", labels("subtitles").first())
        assertTrue("several words, in any order", "Subtitle size" in labels("size subtitle"))
        assertTrue(labels("  ").isEmpty())
        assertTrue(labels("qzxw").isEmpty())
    }

    @Test
    fun phoneSettingsAreFoundOnPhonesOnly() {
        assertTrue(labels("brightness", tv = true).isEmpty())
        assertTrue(labels("brightness", tv = false).isNotEmpty())
    }

    @Test
    fun turkishWordsAreFoundWithoutTurkishLetters() {
        I18n.use(RuntimeEnvironment.getApplication(), "tr")
        assertEquals("Altyazılar", labels("altyazilar").first())
        assertTrue("Saati göster" in labels("SAATI goster"))
        assertEquals("Açık", searchSettings("saati goster", true).first { it.row == "setting_show_clock" }.value(AppSettings(showClock = true)))
    }

    /** The subtitle delay and skipping intros, in English and Turkish, on the TV and on a phone. */
    @Test
    fun subtitleSyncAndSkipIntroAreFound() {
        for (tv in listOf(true, false)) {
            assertTrue("Subtitle sync" in labels("subtitle sync", tv))
            assertTrue(searchSettings("skip intro", tv).any { it.row == "setting_intro_db" })
        }
        I18n.use(RuntimeEnvironment.getApplication(), "tr")
        for (tv in listOf(true, false)) {
            assertTrue(searchSettings("altyazi senkron", tv).any { it.row == "setting_subtitle_sync" })
            assertTrue(searchSettings("intro", tv).any { it.row == "setting_intro_db" })
        }
    }

    @Test
    fun theCardsWordsAreTranslated() {
        val names = setOf("TMDB", "OMDb", "OpenSubtitles", "Simkl")
        for (language in listOf("tr", "de", "ar", "zh")) {
            val table = JSONObject(File("src/main/assets/i18n/$language.json").readText())
            val words = Category.entries.map { it.english } + Section.entries.flatMap { listOf(it.english) + it.hints }
            assertEquals(language, emptyList<String>(), words.filter { it !in names && !table.has(it) })
        }
    }

    @Test
    fun theViewersOrderStaysWithinTheCategories() {
        val order = Section.ordered(listOf("section_audio", "section_appearance", "section_player"))
        assertEquals(Section.entries.size, order.size)
        assertEquals(order.map { it.category }, order.map { it.category }.sorted())
        assertTrue(order.indexOf(Section.AUDIO) < order.indexOf(Section.PLAYER))
        assertEquals(Section.entries.toList(), Section.ordered(emptyList()))
    }

    /** A page that now shares one with another is still found by its old name. */
    @Test
    fun theOldPageNamesStillFindTheirRows() {
        listOf("Groups", "Channel list", "Channels and favorites", "Logos and names", "Audio", "Subtitles", "Rewind and catch-up", "Recording and downloads",
            "Theme and colours", "Background and transparency", "Menus", "Search and history", "Connected services", "AI assistant").forEach {
            assertTrue(it, searchSettings(it, true).isNotEmpty())
        }
    }
}
