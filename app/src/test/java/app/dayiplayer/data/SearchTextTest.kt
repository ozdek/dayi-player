package app.dayiplayer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTextTest {
    @Test
    fun englishLettersFindTurkishNamesAndBack() {
        assertTrue(SearchText.contains("Teşkilat", "teskilat"))
        assertTrue(SearchText.contains("Teskilat", "TEŞKİLAT"))
        assertTrue(SearchText.contains("Kırmızı Oda", "kirmizi"))
        assertTrue(SearchText.contains("KIRMIZI ODA", "kırmızı"))
        assertTrue(SearchText.contains("Öğretmen", "ogretmen"))
        assertFalse(SearchText.contains("Teşkilat", "teskilatx"))
    }
}
