package app.dayiplayer.ui.organise

import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.BAR_LIMIT
import app.dayiplayer.data.DEFAULT_OPTION_CARDS
import app.dayiplayer.data.chosenBar
import app.dayiplayer.data.playerButtons
import app.dayiplayer.data.with
import app.dayiplayer.data.hiddenCards
import app.dayiplayer.data.savedCardOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** GitHub #84 (Denio-7): Reload (0.9.0) was missing from Settings → Remote and touch → Player buttons. */
class OptionCardsTest {
    @Test
    fun everyOptionCardCanBeOrderedAndHidden() {
        assertEquals(emptySet<String>(), OPTION_CARD_TITLES.keys - DEFAULT_OPTION_CARDS.toSet())
    }

    /** GitHub #206 (zlxyc): Sources was a card of the options but not in the list, so it could be neither hidden nor moved. */
    @Test
    fun everyCardThePlayerShowsIsInTheList() {
        val player = java.io.File("src/main/java/app/dayiplayer/ui/player/PlayerScreen.kt").readText()
        val shown = Regex("""OptionItem\(\s*"(option_\w+)"""").findAll(player).map { it.groupValues[1] }.toSet()
        // Back to live and Exit fullscreen take the place of Pause and TV guide (optionOrder), not their own; More is always last.
        assertEquals(emptySet<String>(), shown - DEFAULT_OPTION_CARDS.toSet() - setOf("option_live", "option_exit_fullscreen", "option_more"))
    }

    /** Reddit (dberthia): "Previous" read as the channel above in the list; it is the one watched last. */
    @Test
    fun theChannelWatchedBeforeIsCalledLastChannel() {
        assertEquals("Last channel", OPTION_CARD_TITLES["option_previous"])
    }

    /** "This game" came after viewers saved their own order: there it is added to it, not lost. */
    @Test
    fun aNewerCardJoinsASavedOrder() {
        val saved = DEFAULT_OPTION_CARDS - "option_this_game"
        assertEquals(DEFAULT_OPTION_CARDS, app.dayiplayer.data.mergeCardOrder(saved, DEFAULT_OPTION_CARDS))
    }

    /** From before the short bar: what the viewer had moved to the front stays there, the rest gets today's order. */
    @Test
    fun anOrderFromTheLongRowKeepsWhatWasMovedToTheFront() {
        val long = listOf(
            "option_channels", "option_guide", "option_exit", "option_library", "option_series", "option_recordings", "option_archive", "option_playpause", "option_from_start", "option_reload",
            "option_previous", "option_audio", "option_speed", "option_subtitles", "option_display", "option_zoom", "option_quality", "option_audio_sync", "option_subtitle_sync", "option_stats",
            "option_sleep", "option_screen_off", "option_record", "option_multiview", "option_favorite", "option_channel", "option_pip", "option_external", "option_search", "option_assistant",
            "option_settings", "option_sources", "option_this_game",
        )
        assertEquals(DEFAULT_OPTION_CARDS, savedCardOrder(long))
        val moved = savedCardOrder(listOf("option_subtitles", "option_sleep") + (long - "option_subtitles" - "option_sleep"))
        assertEquals(listOf("option_sound", "option_sleep"), moved.take(2))
        assertEquals(DEFAULT_OPTION_CARDS.toSet(), moved.toSet())
        assertEquals(DEFAULT_OPTION_CARDS.size, moved.size)
    }

    @Test
    fun anOrderSavedSinceStaysAsItIs() {
        val saved = DEFAULT_OPTION_CARDS.reversed()
        assertEquals(saved, savedCardOrder(saved))
    }

    @Test
    fun theSoundPanelIsHiddenOnlyWhenBothItsMainCardsWere() {
        assertEquals(setOf("option_stats"), hiddenCards(setOf("option_stats", "option_audio", "option_audio_sync")))
        assertEquals(setOf("option_sound"), hiddenCards(setOf("option_audio", "option_subtitles")))
        assertEquals(setOf("option_sound"), hiddenCards(setOf("option_sound")))
    }

    @Test
    fun whatWasMovedToMoreStaysThere() {
        val before = AppSettings()
        val start = before.playerButtons()
        assertEquals(BAR_LIMIT, start.bar.size)
        val moved = before.with(start.toMore("option_playpause"))
        assertEquals(start.bar - "option_playpause", moved.playerButtons().bar)
        assertEquals(setOf("option_playpause"), start.bar.toSet() - moved.chosenBar()!!)
        // Saved and read back, the places are the same.
        assertEquals(moved.optionCards, savedCardOrder(moved.optionCards))
    }

    @Test
    fun aFullBarGivesUpACard() {
        val start = AppSettings().playerButtons()
        val replaced = start.toBar("option_stats", replace = start.bar[2])
        assertEquals("option_stats", replaced.bar[2])
        assertEquals(start.bar[2], replaced.more.first())
        val dropped = start.place("option_stats", section = 0, index = 0)
        assertEquals(BAR_LIMIT, dropped.bar.size)
        assertEquals("option_stats", dropped.bar.first())
        assertEquals(start.bar.last(), dropped.more.first())
    }

    @Test
    fun aHiddenCardIsSavedAsHidden() {
        val start = AppSettings().playerButtons()
        val saved = AppSettings().with(start.hide("option_guide"))
        assertEquals(setOf("option_guide"), saved.hiddenOptionCards)
        assertEquals(listOf("option_guide"), saved.playerButtons().hidden)
        assertFalse("option_guide" in saved.playerButtons().more)
    }
}
