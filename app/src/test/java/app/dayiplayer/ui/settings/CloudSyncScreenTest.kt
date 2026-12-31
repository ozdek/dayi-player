package app.dayiplayer.ui.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.AppGraph
import app.dayiplayer.data.backup.CloudDevice
import app.dayiplayer.data.backup.CloudRelay
import app.dayiplayer.data.backup.CloudStore
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.I18n
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Navigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.theme.DayiPlayerTheme
import app.dayiplayer.ui.theme.pageBackground
import app.dayiplayer.ui.waitTurning
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Settings > Sync with a code: one-time code, devices and changing the code, with a remote and by touch. SETTINGS_SHOTS as in [SettingsHomeTest]. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class CloudSyncScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val relay = CloudRelay()
    private val server = MockWebServer().apply { dispatcher = relay; start() }
    private val address = server.url("/").toString().trimEnd('/')
    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private val code get() = runBlocking { graph.settings.settings.first().syncCloudCode }

    @After
    fun tearDown() {
        SettingsPlace.open(Section.THEME)
        SettingsPlace.close()
        I18n.use(RuntimeEnvironment.getApplication(), "en")
        server.shutdown()
    }

    /** The sync page of a device that syncs with a phone. */
    private fun show(device: FormFactor = FormFactor.TV, language: String = "en") {
        I18n.use(RuntimeEnvironment.getApplication(), language)
        runBlocking {
            graph.settings.update { it.copy(syncMode = "cloud", syncAuto = false, language = language) }
            graph.deviceSync.startCloud(address)
            CloudStore(OkHttpClient(), address, code!!, me = { CloudDevice("phone", "Phone", System.currentTimeMillis() - 7_200_000) }).run { read(); checkIn() }
        }
        // Also for the windows that open later: a TV has no touch mode.
        if (device == FormFactor.TV) androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        SettingsPlace.open(Section.SYNC)
        rule.setContent {
            val mode = LocalInputModeManager.current
            if (device == FormFactor.TV) remember { mode.requestInputMode(InputMode.Keyboard) }
            val s by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
            DayiPlayerTheme(s) {
                CompositionLocalProvider(LocalGraph provides graph, LocalNavigator provides Navigator(Screen.Settings), LocalFormFactor provides device) {
                    Box(Modifier.fillMaxSize().pageBackground({ null })) { SettingsFrame(s, phone = device == FormFactor.PHONE) }
                }
            }
        }
        waitFor { exists("sync_cloud_add") && phoneRow() != null }
    }

    private fun press(key: Key, times: Int = 1) = repeat(times) { rule.onRoot().performKeyInput { pressKey(key) }; rule.waitForIdle() }
    private fun pressInDialog(key: Key) { rule.onNodeWithTag("sync_device_dialog").performKeyInput { pressKey(key) }; rule.waitForIdle() }
    private fun exists(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun phoneRow() = (0..1).map { "sync_cloud_device_$it" }.firstOrNull(::exists)
    private fun waitFor(what: () -> Boolean) = rule.waitTurning(10_000, what)
    private fun focused(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().any { it.config.getOrElse(SemanticsProperties.Focused) { false } }
    private fun downTo(tag: String) { repeat(20) { if (!focused(tag)) press(Key.DirectionDown) }; assertTrue("$tag can't be reached", focused(tag)) }
    private fun tap(tag: String) { rule.onNodeWithTag(tag).performScrollTo().performClick(); rule.waitForIdle() }

    private fun type(name: String) { rule.onNodeWithTag("sync_device_name_input", useUnmergedTree = true).performTextReplacement(name); rule.waitForIdle() }
    private fun tapInDialog(tag: String) { rule.onNodeWithTag(tag).performClick(); rule.waitForIdle() }

    private fun shot(name: String) {
        val folder = System.getenv("SETTINGS_SHOTS") ?: return
        rule.waitForIdle()
        rule.runOnUiThread {
            val view = rule.activity.window.decorView
            val picture = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(picture)
            view.draw(canvas)
            // A dialog is its own window: it is drawn over the screen's picture.
            org.robolectric.shadows.ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.decorView?.draw(canvas)
            File(folder, "$name.png").outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun theRemoteReachesEverythingAndKeepsAPlaceAfterRemovingADevice() {
        show()
        downTo("sync_cloud_add")
        press(Key.DirectionCenter)
        waitFor { exists("sync_cloud_link") }
        shot("sync_tv_code")
        // The new device is on the list: its code goes away.
        runBlocking { CloudStore(OkHttpClient(), address, code!!, me = { CloudDevice("tablet", "Tablet", System.currentTimeMillis()) }).run { read(); checkIn() } }
        rule.mainClock.advanceTimeBy(11_000)
        waitFor { !exists("sync_cloud_link") && exists("sync_cloud_device_2") }
        runBlocking { graph.deviceSync.removeDevice("tablet") }
        val phone = phoneRow()!!
        downTo(phone)
        shot("sync_tv_devices")
        press(Key.DirectionCenter)
        waitFor { focused("sync_device_name") }
        rule.runOnUiThread {
            @Suppress("DEPRECATION")
            org.robolectric.shadows.ShadowDialog.getLatestDialog().onBackPressed()
        }
        waitFor { !exists("sync_device_dialog") && focused(phone) }
        press(Key.DirectionCenter)
        waitFor { focused("sync_device_name") }
        pressInDialog(Key.DirectionCenter)
        type("Kitchen")
        shot("sync_tv_device")
        // The keyboard's Next goes on to Save.
        rule.onNodeWithTag("sync_device_name_input", useUnmergedTree = true).performImeAction()
        rule.waitForIdle()
        waitFor { focused("sync_device_save") }
        pressInDialog(Key.DirectionCenter)
        waitFor { !exists("sync_device_dialog") && phoneRow()?.let(::focused) == true }
        // In the row, and in the help beside it.
        assertEquals(2, rule.onAllNodesWithText("Kitchen", useUnmergedTree = true).fetchSemanticsNodes().size)
        press(Key.DirectionCenter)
        waitFor { focused("sync_device_name") }
        pressInDialog(Key.DirectionDown)
        pressInDialog(Key.DirectionRight)
        waitFor { focused("sync_device_remove") }
        pressInDialog(Key.DirectionCenter)
        assertTrue("one press only asks", exists("sync_device_dialog"))
        shot("sync_tv_remove")
        pressInDialog(Key.DirectionCenter)
        waitFor { phoneRow() == null }
        waitFor { focused("sync_cloud_add") }
        downTo("sync_cloud_show")
        press(Key.DirectionCenter)
        waitFor { exists("sync_cloud_code") }
        shot("sync_tv_permanent")
        val before = code
        downTo("sync_cloud_change")
        press(Key.DirectionCenter, 2)
        waitFor { code != null && code != before }
        waitFor { focused("sync_cloud_change") }
        shot("sync_tv_changed")
    }

    @Test
    fun aRemovedDeviceIsToldWhy() {
        show()
        val tv = graph.deviceSync.deviceId
        runBlocking {
            CloudStore(OkHttpClient(), address, code!!, me = { CloudDevice("phone", "Phone", System.currentTimeMillis()) }).run { read(); remove(tv, forGood = true) }
            graph.deviceSync.syncNow()
        }
        waitFor { exists("sync_cloud_code_field") }
        // Said once, and without scrolling.
        rule.onNodeWithText("This device was removed", substring = true).assertIsDisplayed()
        shot("sync_tv_removed")
    }

    private fun byTouch(name: String) {
        tap("sync_cloud_add")
        waitFor { exists("sync_cloud_link") }
        rule.onNodeWithTag("sync_cloud_link", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        shot("sync_$name")
        // This device, too, can be renamed, but is disconnected elsewhere on the page.
        tap("sync_cloud_this_device")
        assertFalse(exists("sync_device_remove"))
        tapInDialog("sync_device_cancel")
        tap(phoneRow()!!)
        waitFor { exists("sync_device_remove") }
        type("Kitchen")
        shot("sync_${name}_device")
        tapInDialog("sync_device_save")
        waitFor { !exists("sync_device_dialog") }
        rule.onNodeWithText("Kitchen").performScrollTo().assertIsDisplayed()
        shot("sync_${name}_devices")
        val before = code
        tap("sync_cloud_change")
        shot("sync_${name}_end")
        assertEquals("one tap only asks", before, code)
        tap("sync_cloud_change")
        waitFor { code != null && code != before }
        assertNotEquals(before, code)
    }

    @Test
    @Config(qualifiers = "w400dp-h860dp-port-xhdpi")
    fun onAPhoneByTouch() {
        show(FormFactor.PHONE, "tr")
        byTouch("phone")
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun onATabletByTouch() {
        show(FormFactor.TABLET, "de")
        byTouch("tablet")
    }
}
