package app.dayiplayer.core.match

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlwaysOnTest {
    @Test fun `finds the mark in the name or the group`() {
        assertTrue(AlwaysOn.isAlwaysOn("7/24 Alpha", null))
        assertTrue(AlwaysOn.isAlwaysOn("Alpha 24-7", null))
        assertTrue(AlwaysOn.isAlwaysOn("Alpha", "TR | 7x24 Films"))
        assertFalse(AlwaysOn.isAlwaysOn("News 24", "Sport 7"))
        assertFalse(AlwaysOn.isAlwaysOn("Match 17/24", null))
    }

    @Test fun `channel and title names meet`() {
        assertEquals("kirmizi oda", AlwaysOn.titleKey("TR: 7/24 KIRMIZI ODA FHD"))
        assertEquals("kirmizi oda", AlwaysOn.titleKey("Kırmızı Oda (2020)"))
        assertEquals("kirmizi oda", AlwaysOn.titleKey("7/24 | TR | Kırmızı Oda [VIP]"))
        assertEquals("kirmizi oda", AlwaysOn.titleKey("Kırmızı Oda - 2020 TR Dublaj"))
    }

    @Test fun `keeps what tells titles apart`() {
        assertEquals("alpha 2", AlwaysOn.titleKey("Alpha 2"))
        assertEquals("en son alpha", AlwaysOn.titleKey("En Son Alpha"))
        assertEquals("1923", AlwaysOn.titleKey("7/24 1923"))
        assertEquals("", AlwaysOn.titleKey("7/24 HD"))
    }
}
