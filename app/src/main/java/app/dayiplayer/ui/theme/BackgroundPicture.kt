package app.dayiplayer.ui.theme

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.dayiplayer.data.BackgroundPlacement
import kotlin.math.max
import kotlin.math.min

/**
 * A picture behind the pages, made ready once: [sharp] as the page shows it (already blurred when the viewer asked for
 * that) and [frosted] as a pane of glass shows it. Blurring is averaging in a small copy that is then stretched, so no
 * filter runs while the viewer moves (slow boxes, and Android has none before 12).
 */
class BackgroundPicture private constructor(val sharp: ImageBitmap, val frosted: ImageBitmap, val average: Color, val bright: Color) {
    companion object {
        /** The long side of the small copy and how far its points are averaged, for each step of "Blur". */
        private val STEPS = listOf(480 to 2, 240 to 3, 120 to 4)

        fun of(source: Bitmap, blur: Int): BackgroundPicture {
            val frosted = blurred(source, STEPS[1].first, STEPS[1].second)
            val sharp = when (blur) {
                0 -> source
                2 -> frosted
                else -> STEPS[blur - 1].let { (side, radius) -> blurred(source, side, radius) }
            }
            val points = IntArray(frosted.width * frosted.height).also { frosted.getPixels(it, 0, frosted.width, 0, 0, frosted.width, frosted.height) }
            return BackgroundPicture(sharp.asImageBitmap(), frosted.asImageBitmap(), average(points), bright(points))
        }

        private fun average(points: IntArray): Color {
            var r = 0L; var g = 0L; var b = 0L
            for (p in points) { r += p shr 16 and 255; g += p shr 8 and 255; b += p and 255 }
            val n = points.size.coerceAtLeast(1)
            return Color((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
        }

        /** What the brightest parts look like: one point in twenty is brighter (a lamp or the sun does not darken the rest). */
        private fun bright(points: IntArray): Color {
            fun light(p: Int): Int {
                val r = p shr 16 and 255; val g = p shr 8 and 255; val b = p and 255
                return (2126 * r * r + 7152 * g * g + 722 * b * b) / (10_000 * 255) // squared: near enough to how bright it looks
            }
            // Counted, not sorted: this runs on slow boxes.
            val counts = IntArray(256)
            for (p in points) counts[light(p)]++
            var brighter = 0
            var step = 255
            while (step > 0 && brighter + counts[step] <= points.size / 20) brighter += counts[step--]
            return average(points.filter { light(it) == step }.toIntArray())
        }

        internal fun blurred(source: Bitmap, side: Int, radius: Int): Bitmap {
            // Halved step by step: one big step would skip points and flicker with fine patterns.
            var small = source
            while (max(small.width, small.height) > side * 2) small = Bitmap.createScaledBitmap(small, max(1, small.width / 2), max(1, small.height / 2), true)
            val scale = min(1f, side.toFloat() / max(small.width, small.height))
            val w = max(1, (small.width * scale).toInt())
            val h = max(1, (small.height * scale).toInt())
            small = Bitmap.createScaledBitmap(small, w, h, true)
            var points = IntArray(w * h).also { small.getPixels(it, 0, w, 0, 0, w, h) }
            repeat(3) { points = averaged(averaged(points, w, h, radius), h, w, radius) } // each pass turns the picture over, so two bring it back
            return Bitmap.createBitmap(points, w, h, Bitmap.Config.ARGB_8888)
        }

        /** Every point the average of its row's neighbours, with rows and columns swapped in the result. */
        private fun averaged(from: IntArray, w: Int, h: Int, radius: Int): IntArray {
            val to = IntArray(from.size)
            val n = radius * 2 + 1
            for (y in 0 until h) {
                var r = 0; var g = 0; var b = 0
                fun add(x: Int, sign: Int) {
                    val p = from[y * w + x.coerceIn(0, w - 1)]
                    r += sign * (p shr 16 and 255); g += sign * (p shr 8 and 255); b += sign * (p and 255)
                }
                for (x in -radius..radius) add(x, 1)
                for (x in 0 until w) {
                    to[x * h + y] = (0xFF shl 24) or (r / n shl 16) or (g / n shl 8) or (b / n)
                    add(x + radius + 1, 1); add(x - radius, -1)
                }
            }
            return to
        }

        /** The part of a [picture] that fills a [screen] without changing its shape. */
        fun cover(picture: Size, screen: Size, placement: BackgroundPlacement): Rect {
            val scale = max(screen.width / picture.width, screen.height / picture.height)
            val w = min(picture.width, screen.width / scale)
            val h = min(picture.height, screen.height / scale)
            val y = (picture.height - h) * when (placement) { BackgroundPlacement.TOP -> 0f; BackgroundPlacement.BOTTOM -> 1f; else -> 0.5f }
            val x = (picture.width - w) / 2f
            return Rect(x, y, x + w, y + h)
        }

        /** Where the whole [picture] stands on a [screen]. */
        fun whole(picture: Size, screen: Size): Rect {
            val scale = min(screen.width / picture.width, screen.height / picture.height)
            val w = picture.width * scale
            val h = picture.height * scale
            return Rect((screen.width - w) / 2f, (screen.height - h) / 2f, (screen.width + w) / 2f, (screen.height + h) / 2f)
        }
    }
}
