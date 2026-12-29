package app.dayiplayer.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundPlaybackTest {
    /** Reddit request: the sound goes on when a phone leaves Dayi Player, with the setting on and something playing. */
    @Test
    fun aPhonePlayingWithTheSettingOnKeepsPlaying() {
        assertTrue(BackgroundPlayback.wanted(tv = false, settingOn = true, playing = true, inPip = false))
    }

    /** Owner's rule: never on TVs (lag and errors there), whatever the setting says. */
    @Test
    fun neverOnATv() {
        assertFalse(BackgroundPlayback.wanted(tv = true, settingOn = true, playing = true, inPip = false))
    }

    @Test
    fun notWhenOffNothingPlaysOrPictureInPictureTookOver() {
        assertFalse(BackgroundPlayback.wanted(tv = false, settingOn = false, playing = true, inPip = false))
        assertFalse(BackgroundPlayback.wanted(tv = false, settingOn = true, playing = false, inPip = false))
        assertFalse(BackgroundPlayback.wanted(tv = false, settingOn = true, playing = true, inPip = true))
    }

    @Test
    fun aRadioGoesOnWhenThePhonesScreenGoesOffWithTheSettingOff() {
        assertTrue(BackgroundPlayback.wanted(tv = false, settingOn = false, playing = true, inPip = false, radioScreenOff = true))
        assertFalse(BackgroundPlayback.wanted(tv = true, settingOn = false, playing = true, inPip = false, radioScreenOff = true))
        assertFalse(BackgroundPlayback.wanted(tv = false, settingOn = false, playing = false, inPip = false, radioScreenOff = true))
    }
}
