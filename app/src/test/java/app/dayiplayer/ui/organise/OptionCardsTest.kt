package app.dayiplayer.ui.organise

import app.dayiplayer.data.DEFAULT_OPTION_CARDS
import org.junit.Assert.assertEquals
import org.junit.Test

/** GitHub #84 (Denio-7): Reload (0.9.0) was missing from Settings → Remote control → Option cards. */
class OptionCardsTest {
    @Test
    fun everyOptionCardCanBeOrderedAndHidden() {
        assertEquals(emptySet<String>(), OPTION_CARD_TITLES.keys - DEFAULT_OPTION_CARDS.toSet())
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
}
