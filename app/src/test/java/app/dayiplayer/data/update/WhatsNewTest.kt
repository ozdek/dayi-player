package app.dayiplayer.data.update

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** "What's new": the lines of the version asked, and an asset that reads and is translated. */
@RunWith(RobolectricTestRunner::class)
class WhatsNewTest {
    @Test
    fun itemsComeForTheVersionAsked() {
        val json = """{"1.0": [{"title": "A", "text": "one"}, {"title": "B"}], "0.9": [{"title": "Old"}]}"""
        assertEquals(listOf(WhatsNew.Item("A", "one"), WhatsNew.Item("B", "")), WhatsNew.items(json, "1.0"))
        assertTrue(WhatsNew.items(json, "2.0").isEmpty())
        assertTrue("broken file", WhatsNew.items("{", "1.0").isEmpty())
    }

    @Test
    fun theAssetReadsAndIsTranslated() {
        val json = File("src/main/assets/${WhatsNew.ASSET}").readText()
        val turkish = JSONObject(File("src/main/assets/i18n/tr.json").readText())
        val root = JSONObject(json)
        assertTrue(root.length() > 0)
        root.keys().forEach { version ->
            val items = WhatsNew.items(json, version)
            assertTrue(version, items.isNotEmpty())
            items.flatMap { listOf(it.title, it.text) }.filter { it.isNotEmpty() }.forEach { assertTrue(it, turkish.has(it)) }
        }
    }
}
