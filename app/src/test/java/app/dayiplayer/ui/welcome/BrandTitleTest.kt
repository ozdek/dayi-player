package app.dayiplayer.ui.welcome

import org.junit.Assert.assertEquals
import org.junit.Test

/** The welcome headline puts the app's name on its own line, in the accent colour, only when the sentence ends with it. */
class BrandTitleTest {

    @Test
    fun nameAtTheEndGoesOnItsOwnLine() {
        assertEquals("Welcome to\nDayi Player" to 11, brandTitle("Welcome to Dayi Player", "Dayi Player"))
        assertEquals("Willkommen bei\nTVphile!" to 15, brandTitle("Willkommen bei TVphile!", "TVphile"))
    }

    @Test
    fun nameFirstOrInsideStaysOnOneLine() {
        assertEquals("Dayi Player'e hoş geldiniz" to 0, brandTitle("Dayi Player'e hoş geldiniz", "Dayi Player"))
        assertEquals("Dayi Player में आपका स्वागत है" to 0, brandTitle("Dayi Player में आपका स्वागत है", "Dayi Player"))
    }

    @Test
    fun noNameNoColour() {
        assertEquals("Welcome" to -1, brandTitle("Welcome", "Dayi Player"))
    }
}
