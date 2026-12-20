package app.dayiplayer.player

import androidx.media3.exoplayer.audio.DefaultAudioSink

/** media3 renamed this switch in 1.9; the legacy build (media3 1.8) keeps the old name. */
internal fun DefaultAudioSink.Builder.enablePlaybackParams(on: Boolean): DefaultAudioSink.Builder =
    setEnableAudioOutputPlaybackParameters(on)

/** Passthrough: the device is asked about sound formats only for streams that can be passed through (needs media3 1.9). */
internal fun DefaultAudioSink.Builder.selectiveOutput(context: android.content.Context): DefaultAudioSink.Builder =
    setAudioOutputProvider(SelectiveAudioOutputProvider(context))
