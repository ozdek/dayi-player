package app.dayiplayer.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserAgentPresetsTest {
    @Test
    fun presetsAreFoundByTheirExactValue() {
        assertEquals("TiviMate/5.0.4", UserAgentPresets.find("TiviMate/5.0.4")?.label)
        assertNotNull(UserAgentPresets.find("  okhttp/4.12.0 "))
        assertNull(UserAgentPresets.find("MyBox/1.0"))
    }

    @Test
    fun savedValuesOutsideTheListShowAsCustom() {
        assertTrue(UserAgentPresets.isCustom("MyBox/1.0"))
        assertFalse(UserAgentPresets.isCustom(""))
        assertFalse(UserAgentPresets.isCustom("   "))
        assertFalse(UserAgentPresets.isCustom("VLC/3.0.20 LibVLC/3.0.20"))
    }

    @Test
    fun presetValuesAreUnique() {
        assertEquals(UserAgentPresets.ALL.size, UserAgentPresets.ALL.map { it.value }.toSet().size)
        assertEquals(7, UserAgentPresets.ALL.size)
    }
}
