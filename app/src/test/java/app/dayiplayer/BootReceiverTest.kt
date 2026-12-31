package app.dayiplayer

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class BootReceiverTest {

    private val app = ApplicationProvider.getApplicationContext<DayiPlayerApp>()

    @Test
    fun opensDayiPlayerOnBootOnlyWhenTurnedOn() = runBlocking {
        app.graph.settings.update { it.copy(autoStartOnBoot = false) }
        BootReceiver().startIfWanted(app, app)
        assertNull("off: stays closed", shadowOf(app).nextStartedActivity)

        app.graph.settings.update { it.copy(autoStartOnBoot = true) }
        BootReceiver().startIfWanted(app, app)
        assertEquals(MainActivity::class.java.name, shadowOf(app).nextStartedActivity?.component?.className)
    }

    @Test
    fun theBroadcastOpensItWithoutHoldingTheMainThread() = runBlocking {
        app.graph.settings.update { it.copy(autoStartOnBoot = true) }
        BootReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        val started = withTimeout(10_000) {
            var next = shadowOf(app).nextStartedActivity
            while (next == null) {
                delay(20)
                next = shadowOf(app).nextStartedActivity
            }
            next
        }
        assertEquals(MainActivity::class.java.name, started.component?.className)
    }
}
