package app.dayiplayer.player

import androidx.media3.exoplayer.audio.DefaultAudioSink

/** media3 renamed this switch in 1.9; the legacy build (media3 1.8) keeps the old name. */
internal fun DefaultAudioSink.Builder.enablePlaybackParams(on: Boolean): DefaultAudioSink.Builder =
    setEnableAudioOutputPlaybackParameters(on)
