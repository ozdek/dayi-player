package app.dayiplayer.player

import androidx.media3.exoplayer.audio.DefaultAudioSink

/** media3 renamed this switch in 1.9; the legacy build (media3 1.8) keeps the old name. */
internal fun DefaultAudioSink.Builder.enablePlaybackParams(on: Boolean): DefaultAudioSink.Builder =
    setEnableAudioTrackPlaybackParams(on)

/** media3 1.8 has no output provider to choose with: the sink asks the device as before. */
internal fun DefaultAudioSink.Builder.selectiveOutput(@Suppress("UNUSED_PARAMETER") context: android.content.Context): DefaultAudioSink.Builder = this
