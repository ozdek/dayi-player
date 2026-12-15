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
    fun noInstalledPlayerWarnsInsteadOfOpeningNothing() {
        var warned = false
        assertTrue(ExternalPlayer.handOffIfAlways(app, true, "http://x/1.ts", "One") { warned = true })
        assertTrue("warned", warned)
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test
    fun onShowsThePlayerChooser() {
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(android.net.Uri.parse("http://x/1.ts"), "video/*")
        val info = android.content.pm.ResolveInfo().apply { activityInfo = android.content.pm.ActivityInfo().apply { packageName = "org.videolan.vlc"; name = "Player" } }
        shadowOf(app.packageManager).addResolveInfoForIntent(view, info)
        assertTrue(ExternalPlayer.handOffIfAlways(app, true, "http://x/1.ts", "One") { })
        val started = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, started.action)
        ExternalPlayer.handedOff = false
    }
}
