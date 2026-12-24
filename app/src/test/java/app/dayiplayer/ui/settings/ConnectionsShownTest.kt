package app.dayiplayer.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectionsShownTest {
    @Test
    fun ownStreamsCountWhenThePanelIsBehind() {
        assertEquals(1, connectionsInUse(panel = 0, own = 1))
        assertEquals(1, connectionsInUse(panel = null, own = 1))
    }

    @Test
    fun thePanelCountsOtherDevicesToo() {
        assertEquals(2, connectionsInUse(panel = 2, own = 1))
        assertEquals(1, connectionsInUse(panel = 1, own = 0))
        assertEquals(0, connectionsInUse(panel = 0, own = 0))
    }
}
