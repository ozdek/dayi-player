package app.dayiplayer.player

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.ExtractorsFactory

/** See [FlvFixingExtractorsBase]; passes on the setting that media3 1.8 (the legacy build) doesn't have. */
@OptIn(UnstableApi::class)
internal open class FlvFixingExtractors(inner: ExtractorsFactory) : FlvFixingExtractorsBase(inner) {
    override fun setParseHagcMetadata(parseHagcMetadata: Boolean): ExtractorsFactory =
        apply { inner.setParseHagcMetadata(parseHagcMetadata) }
}
