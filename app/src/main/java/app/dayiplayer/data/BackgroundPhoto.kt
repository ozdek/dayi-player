package app.dayiplayer.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.File
import java.io.InputStream
import kotlin.math.max

/**
 * The viewer's own background photo: one file in the app's folder, made smaller to fit a screen and turned upright. Its
 * name carries when it was saved, which is what the settings keep. It stays on this device: backups and sync leave it out.
 */
object BackgroundPhoto {
    private const val SIDE = 1920
    /** A file bigger than this is no photo from a phone. */
    private const val MAX_BYTES = 60L * 1024 * 1024

    private fun folder(context: Context) = File(context.filesDir, "background")
    fun file(context: Context, stamp: Long) = File(folder(context), "$stamp.jpg")

    /** A TV with little memory gets a picture of 1280 points, which takes less than half of the memory. */
    fun screenSide(context: Context): Int =
        if ((context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager)?.isLowRamDevice == true) 1280 else SIDE

    /** Keeps the picture in [input] and returns its stamp, or null when it isn't one this device can read. Not on the main thread. */
    fun save(context: Context, input: InputStream): Long? {
        val dir = folder(context).apply { mkdirs() }
        val raw = File(dir, "new.tmp")
        return try {
            raw.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n
                    if (total > MAX_BYTES) return null
                    out.write(buffer, 0, n)
                }
            }
            val picture = decode(SIDE) { BitmapFactory.decodeFile(raw.path, it) }?.let { upright(it, raw) } ?: return null
            val stamp = System.currentTimeMillis()
            val done = File(dir, "$stamp.tmp")
            if (!done.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 90, it) } || !done.renameTo(file(context, stamp))) return null
            stamp
        } catch (e: Exception) {
            EventLog.note("Background", "couldn't save the photo: $e")
            null
        } catch (e: OutOfMemoryError) {
            EventLog.note("Background", "the photo is too big for this device")
            null
        } finally {
            raw.delete()
        }
    }

    /** Deletes every photo but the one [stamp] names (0 = all of them): once the settings name the new one. */
    fun keepOnly(context: Context, stamp: Long) {
        folder(context).listFiles().orEmpty().filter { it.name != "$stamp.jpg" }.forEach { it.delete() }
    }

    /** The picture behind [kind], at most about [side] points long; null when it can't be read. Not on the main thread. */
    fun read(context: Context, kind: BackgroundKind, stamp: Long, side: Int): Bitmap? = runCatching {
        val asset = kind.asset
        if (asset != null) decode(side) { o -> context.assets.open("scenery/$asset.webp").use { BitmapFactory.decodeStream(it, null, o) } }
        else decode(side) { BitmapFactory.decodeFile(file(context, stamp).path, it) }
    }.getOrElse { EventLog.note("Background", "couldn't read the picture: $it"); null }

    private fun decode(side: Int, read: (BitmapFactory.Options) -> Bitmap?): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        read(size)
        val long = max(size.outWidth, size.outHeight)
        if (long <= 0) return null
        // Read at half or a quarter of its size while that is still big enough, then made to fit.
        var sample = 1
        while (long / (sample * 2) >= side) sample *= 2
        val picture = read(BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val now = max(picture.width, picture.height)
        if (now <= side) return picture
        return Bitmap.createScaledBitmap(picture, max(1, picture.width * side / now), max(1, picture.height * side / now), true)
    }

    /** Phones save a photo as the camera was held and note how to turn it. */
    private fun upright(picture: Bitmap, file: File): Bitmap {
        val degrees = when (runCatching { ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return picture
        }
        return Bitmap.createBitmap(picture, 0, 0, picture.width, picture.height, Matrix().apply { postRotate(degrees) }, true)
    }
}
