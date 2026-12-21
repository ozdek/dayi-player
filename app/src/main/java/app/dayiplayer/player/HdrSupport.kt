package app.dayiplayer.player

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi

/**
 * HDR video on a screen without HDR (report #58: a 4K channel with blue grass and blue faces on a Fire TV Stick, in ExoPlayer
 * and in libVLC). The box has to turn the colours into ordinary ones, and some do it badly; the viewer is told why.
 */
@OptIn(UnstableApi::class)
internal object HdrSupport {
    /** The kind of HDR [f] states, or null for an ordinary picture (or one that doesn't say). */
    fun kindOf(f: Format): String? {
        if (f.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION) return "Dolby Vision"
        val color = f.colorInfo ?: return null
        return when {
            color.colorTransfer == C.COLOR_TRANSFER_ST2084 -> "HDR10"
            color.colorTransfer == C.COLOR_TRANSFER_HLG -> "HLG"
            // Broadcast HLG often states plain BT.2020 here and names HLG only in a side message Media3 doesn't read.
            color.colorSpace == C.COLOR_SPACE_BT2020 && color.colorTransfer == Format.NO_VALUE -> "BT.2020"
            else -> null
        }
    }

    /** The HDR kinds the screen takes (empty = none); null when the device doesn't say. */
    fun screenTypes(context: Context): List<Int>? {
        if (Build.VERSION.SDK_INT < 24) return null
        return runCatching {
            @Suppress("DEPRECATION")
            context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)?.hdrCapabilities?.supportedHdrTypes?.toList()
        }.getOrNull()
    }

    /** True only when both are known: the picture is HDR and the screen takes none. */
    fun mismatch(kind: String?, screenTypes: List<Int>?): Boolean = kind != null && screenTypes != null && screenTypes.isEmpty()
}
