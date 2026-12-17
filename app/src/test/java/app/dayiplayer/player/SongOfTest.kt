package app.dayiplayer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SongOfTest {
    @Test fun `a song is shown trimmed`() = assertEquals("Artist - Title", songOf("  Artist - Title ", "Power FM"))
    @Test fun `empty is no song`() { assertNull(songOf(null, "Power FM")); assertNull(songOf("   ", "Power FM")) }
    @Test fun `the station's own name is no song`() = assertNull(songOf("power fm", " Power FM "))
}
