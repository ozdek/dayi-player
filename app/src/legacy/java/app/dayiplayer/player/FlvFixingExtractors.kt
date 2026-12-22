package app.dayiplayer.player

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.ExtractorsFactory

/** See [FlvFixingExtractorsBase]; media3 1.8 has no further settings to pass on. */
@OptIn(UnstableApi::class)
internal open class FlvFixingExtractors(inner: ExtractorsFactory) : FlvFixingExtractorsBase(inner)
