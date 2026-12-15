package app.dayiplayer.player

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class ExternalPlayerTest {
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Test
    fun offLeavesTheChannelToDayiPlayer() {
        assertFalse(ExternalPlayer.handOffIfAlways(app, false, "http://x/1.ts", "One") { error("not called") })
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test
    fun onShowsThePlayerChooser() {
        val view = Intent(Intent.ACTION_VIEW)
        shadowOf(app.packageManager).addResolveInfoForIntent(view.setDataAndType(android.net.Uri.parse("http://x/1.ts"), "video/*"), android.content.pm.ResolveInfo())
        assertTrue(ExternalPlayer.handOffIfAlways(app, true, "http://x/1.ts", "One") { })
        val started = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, started.action)
        ExternalPlayer.handedOff = false
    }
}
