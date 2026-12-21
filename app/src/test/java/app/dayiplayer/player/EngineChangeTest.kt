package app.dayiplayer.player

import app.dayiplayer.data.PlayerEngineChoice
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineChangeTest {
    @Test fun `a playing channel moves to the engine picked`() {
        assertTrue(movesOnEngineChange(PlayerEngineChoice.VLC, onMedia3 = true, drm = false))
        assertTrue(movesOnEngineChange(PlayerEngineChoice.EXOPLAYER, onMedia3 = false, drm = false))
    }

    @Test fun `nothing restarts when the right engine is playing it`() {
        assertFalse(movesOnEngineChange(PlayerEngineChoice.VLC, onMedia3 = false, drm = false))
        assertFalse(movesOnEngineChange(PlayerEngineChoice.EXOPLAYER, onMedia3 = true, drm = false))
        assertFalse(movesOnEngineChange(PlayerEngineChoice.AUTO, onMedia3 = true, drm = false))
        assertFalse(movesOnEngineChange(PlayerEngineChoice.AUTO, onMedia3 = false, drm = false))
    }

    @Test fun `a protected channel stays with ExoPlayer`() {
        assertFalse(movesOnEngineChange(PlayerEngineChoice.VLC, onMedia3 = true, drm = true))
    }
}
