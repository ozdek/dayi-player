package app.dayiplayer.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RadioVideoDefaultTest {
    @get:Rule val folder = TemporaryFolder()

    private fun store(name: String, phone: Boolean) = SettingsStore.forFile(File(folder.root, "$name.preferences_pb"), phone)

    @Test
    fun offOnPhonesUntilChosenAndOnOnTvs() = runBlocking {
        assertTrue(store("tv", phone = false).settings.first().radioBackgroundVideo)
        val phone = store("phone", phone = true)
        assertFalse(phone.settings.first().radioBackgroundVideo)
        phone.update { it.copy(radioBackgroundVideo = true) }
        assertTrue(phone.settings.first().radioBackgroundVideo)
    }

    /** An earlier install saved "on" with every other setting: a phone starts off all the same. */
    @Test
    fun aPhoneThatSavedTheOldDefaultStartsOff() = runBlocking {
        val phone = store("old", phone = true)
        phone.importRaw(mapOf("radio_background_video" to true))
        assertFalse(phone.settings.first().radioBackgroundVideo)
    }
}
