package app.dayiplayer.player

import org.junit.Assert.assertEquals
import org.junit.Test
import org.videolan.libvlc.Media

class VlcTrackCacheTest {
    /** The size and sound format under VLC depend on this private field: see [VlcTrackCache]. */
    @Test fun `libVLC still keeps its track list where we clear it`() {
        val field = Media::class.java.getDeclaredField("mNativeTracks")
        assertEquals("org.videolan.libvlc.interfaces.IMedia\$Track", field.type.componentType?.name)
    }
}
