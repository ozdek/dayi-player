package app.dayiplayer.data.update

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UpdateCheckerTest {

    @Test
    fun versionsCompareNumerically() {
        assertTrue(UpdateChecker.isNewer("v0.2.0", "0.1.0"))
        assertTrue(UpdateChecker.isNewer("0.10.0", "0.9.3"))
        assertTrue(UpdateChecker.isNewer("1.0", "0.9.9"))
        assertFalse(UpdateChecker.isNewer("v0.1.0", "0.1.0"))
        assertFalse(UpdateChecker.isNewer("0.1.0", "0.2.0"))
        assertFalse("pre-release tags are not offered", UpdateChecker.isNewer("0.3.0-beta1", "0.2.0"))
        assertFalse(UpdateChecker.isNewer("nonsense", "0.1.0"))
    }

    @Test
    fun readsTheApkFromTheLatestRelease() {
        val json = """
            {"tag_name":"v0.2.0","name":"Dayi Player 0.2.0","body":"What's new\n- Backup","draft":false,"prerelease":false,
             "assets":[{"name":"notes.txt","browser_download_url":"https://x/notes.txt","size":10},
                       {"name":"Dayi Player-0.2.0.apk","browser_download_url":"https://x/Dayi Player-0.2.0.apk","size":9500000}]}
        """.trimIndent()
        val r = UpdateChecker.parseLatest(json)!!
        assertEquals("0.2.0", r.version)
        assertEquals("https://x/Dayi Player-0.2.0.apk", r.apkUrl)
        assertEquals(9_500_000L, r.apkSize)
        assertEquals("What's new\n- Backup", r.notes)
    }

    @Test
    fun theSelfUpdatingApkIsChosenNotTheFdroidOrTvphileOne() {
        // Alphabetical order puts the F-Droid APK first: installing it removed "Check for updates" from About.
        val json = """
            {"tag_name":"v0.8.13","assets":[{"name":"Dayi-Player-0.8.13-fdroid.apk","browser_download_url":"https://x/fdroid.apk","size":1},
                       {"name":"Dayi-Player-0.8.13.apk","browser_download_url":"https://x/plain.apk","size":2},
                       {"name":"Dayi-Player.apk","browser_download_url":"https://x/latest.apk","size":2},
                       {"name":"TVphile-1.2.2.apk","browser_download_url":"https://x/tv.apk","size":3}]}
        """.trimIndent()
        assertEquals("https://x/plain.apk", UpdateChecker.parseLatest(json)!!.apkUrl)
    }

    @Test
    fun theLiteAndFullBuildsEachUpdateToTheirOwnApk() {
        val json = """
            {"tag_name":"v0.9.40","assets":[{"name":"Dayi-Player-0.9.40-lite.apk","browser_download_url":"https://x/lite.apk","size":1},
                       {"name":"Dayi-Player-0.9.40.apk","browser_download_url":"https://x/full.apk","size":2},
                       {"name":"Dayi-Player-lite.apk","browser_download_url":"https://x/latest-lite.apk","size":1},
                       {"name":"Dayi-Player.apk","browser_download_url":"https://x/latest.apk","size":2}]}
        """.trimIndent()
        assertEquals("https://x/full.apk", UpdateChecker.parseLatest(json, lite = false)!!.apkUrl)
        assertEquals("https://x/lite.apk", UpdateChecker.parseLatest(json, lite = true)!!.apkUrl)
        val old = """{"tag_name":"v0.9.39","assets":[{"name":"Dayi-Player-0.9.39.apk","browser_download_url":"https://x/old.apk","size":2}]}"""
        // From 0.9.74 one APK goes up under both names: every installed build finds it.
        val one = """
            {"tag_name":"v0.9.74","assets":[{"name":"Dayi-Player-0.9.74.apk","browser_download_url":"https://x/one.apk","size":1},
                       {"name":"Dayi-Player-lite.apk","browser_download_url":"https://x/one-lite.apk","size":1},
                       {"name":"Dayi-Player.apk","browser_download_url":"https://x/one-latest.apk","size":1}]}
        """.trimIndent()
        assertEquals("https://x/one.apk", UpdateChecker.parseLatest(one, lite = false, legacy = false)!!.apkUrl)
        assertEquals("https://x/one-lite.apk", UpdateChecker.parseLatest(one, lite = true, legacy = false)!!.apkUrl)
        assertNull("no legacy APK any more", UpdateChecker.parseLatest(one, lite = true, legacy = true))
        assertEquals("a release without a lite APK still updates a lite build", "https://x/old.apk", UpdateChecker.parseLatest(old, lite = true)!!.apkUrl)
    }

    @Test
    fun theLegacyBuildUpdatesOnlyToTheLegacyApk() {
        val json = """
            {"tag_name":"v0.9.59","assets":[{"name":"Dayi-Player-0.9.59.apk","browser_download_url":"https://x/full.apk","size":2},
                       {"name":"Dayi-Player-0.9.59-lite.apk","browser_download_url":"https://x/lite.apk","size":1},
                       {"name":"Dayi-Legacy-0.9.59.apk","browser_download_url":"https://x/legacy.apk","size":1},
                       {"name":"Dayi-Legacy.apk","browser_download_url":"https://x/latest-legacy.apk","size":1}]}
        """.trimIndent()
        assertEquals("https://x/legacy.apk", UpdateChecker.parseLatest(json, lite = true, legacy = true)!!.apkUrl)
        assertEquals("https://x/full.apk", UpdateChecker.parseLatest(json, lite = false, legacy = false)!!.apkUrl)
        assertEquals("https://x/lite.apk", UpdateChecker.parseLatest(json, lite = true, legacy = false)!!.apkUrl)
        val noLegacy = """{"tag_name":"v0.9.58","assets":[{"name":"Dayi-Player-0.9.58.apk","browser_download_url":"https://x/old.apk","size":2}]}"""
        assertNull("a release without a legacy APK is not offered to a legacy build", UpdateChecker.parseLatest(noLegacy, lite = true, legacy = true))
    }

    @Test
    fun releasesWithoutAnApkOrDraftsAreIgnored() {
        assertNull(UpdateChecker.parseLatest("""{"tag_name":"v0.2.0","assets":[]}"""))
        assertNull(UpdateChecker.parseLatest("""{"tag_name":"v0.2.0","draft":true,"assets":[{"name":"a.apk","browser_download_url":"u","size":1}]}"""))
        assertNull(UpdateChecker.parseLatest("not json"))
    }

    @Test
    fun aDailyCheckAndLaterSkipsThatVersion() {
        val day = 24 * 3_600_000L
        assertTrue(UpdateChecker.dueForCheck(enabled = true, lastCheckAt = 0, nowMs = day))
        assertFalse(UpdateChecker.dueForCheck(enabled = true, lastCheckAt = day, nowMs = day + 3_600_000L))
        assertFalse(UpdateChecker.dueForCheck(enabled = false, lastCheckAt = 0, nowMs = day))
        assertFalse(UpdateChecker.shouldOffer("0.2.0", current = "0.1.0", skipped = "0.2.0"))
        assertTrue(UpdateChecker.shouldOffer("0.3.0", current = "0.1.0", skipped = "0.2.0"))
    }

    /** "Test builds" (a report's fix before the release): pre-releases tagged x.y.z-test.N, offered only when asked. */
    @Test
    fun testBuildsAreOfferedOnlyOnTheTestChannelAndAReleaseBeatsThem() {
        assertFalse("stable channel", UpdateChecker.isNewer("0.9.0-test.1", "0.8.9"))
        assertTrue(UpdateChecker.isNewer("0.9.0-test.1", "0.8.9", testBuilds = true))
        assertTrue(UpdateChecker.isNewer("0.9.0-test.2", "0.9.0-test.1", testBuilds = true))
        assertFalse(UpdateChecker.isNewer("0.9.0-test.1", "0.9.0-test.2", testBuilds = true))
        assertTrue("the release beats its test builds", UpdateChecker.isNewer("0.9.0", "0.9.0-test.2"))
        assertFalse("a test build isn't newer than its release", UpdateChecker.isNewer("0.9.0-test.3", "0.9.0", testBuilds = true))
        assertFalse(UpdateChecker.isNewer("0.9.0-beta", "0.8.9", testBuilds = true))
        val list = """[
            {"tag_name":"v0.9.0-test.1","draft":false,"prerelease":true,"body":"Test","assets":[{"name":"Dayi Player.apk","browser_download_url":"https://x/t.apk","size":5}]},
            {"tag_name":"v0.8.9","draft":false,"prerelease":false,"body":"Rel","assets":[{"name":"Dayi Player.apk","browser_download_url":"https://x/r.apk","size":6}]}
        ]"""
        assertEquals("0.9.0-test.1", UpdateChecker.parseNewest(list, testBuilds = true)!!.version)
        assertEquals("0.8.9", UpdateChecker.parseNewest(list, testBuilds = false)!!.version)
    }

    @Test
    fun releaseNotesShowAsPlainText() {
        val md = "Made by **ozdek** ([@ozdek](https://github.com/ozdek)).\n\n> **Player only.** No channels.\n\n## Install\n- `adb install`"
        assertEquals("Made by ozdek (@ozdek).\n\nPlayer only. No channels.\n\nInstall\n- adb install", app.dayiplayer.ui.components.plainNotes(md))
    }
}
