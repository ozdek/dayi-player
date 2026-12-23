package app.dayiplayer.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.media.ExifInterface
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.test.core.app.ApplicationProvider
import app.dayiplayer.data.AccentColor
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.AppTheme
import app.dayiplayer.data.BackgroundKind
import app.dayiplayer.data.BackgroundPhoto
import app.dayiplayer.data.BackgroundPlacement
import app.dayiplayer.data.BackgroundStyle
import app.dayiplayer.data.SettingsStore
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CustomBackgroundTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun flat(w: Int, h: Int, colour: Int) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(colour) }
    private fun jpeg(b: Bitmap) = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()
    private fun of(kind: BackgroundKind, change: (AppSettings) -> AppSettings = { it }) = change(AppSettings(backgroundKind = kind, backgroundPhoto = 1))

    private fun readable(what: String, p: Palette, page: Color) {
        for ((name, panel) in listOf("page" to Color.Transparent, "cell" to p.cell, "raised cell" to p.cellRaised, "on air" to p.onAir, "elapsed" to p.elapsed)) {
            val seen = panel.compositeOver(page)
            assertTrue("$what: text on $name is ${contrast(p.text, seen)}", contrast(p.text, seen) >= 4.5f)
            assertTrue("$what: small text on $name is ${contrast(p.textSecondary, seen)}", contrast(p.textSecondary, seen) >= 4.5f)
        }
        for ((name, panel) in listOf("surface" to p.surface, "raised" to p.raised, "focused row" to p.accent.copy(alpha = p.focusTint).compositeOver(p.raised))) {
            // Dark, Black and Blue grey are a little short of the rule on a focused row in their own colours too (see PalettesTest).
            assertTrue("$what: text on $name is ${contrast(p.text, panel)}", contrast(p.text, panel) >= 4.5f)
        }
        assertTrue("$what: the page's colour on an accent button", contrast(p.accent, p.background) >= 4.5f)
    }

    @Test
    fun textsAreReadableOnAnyColourInEveryTheme() {
        val colours = BACKGROUND_COLOURS + listOf(0xFFFFFFFF, 0xFFFFFF00, 0xFF00FF00, 0xFFFF80C0, 0xFF808080).map { it.toInt() }
        for (theme in AppTheme.entries) for (colour in colours) for (style in BackgroundStyle.entries) for (cards in listOf(-1, 0, 40, 100)) {
            val p = paletteOf(theme).on(of(BackgroundKind.COLOUR) { it.copy(backgroundColour = colour, backgroundStyle = style, cardTransparency = cards) }, null)
            val b = p.backdrop!!
            for (page in b.wash + b.glows.map { it.color }) readable("$theme on #${Integer.toHexString(colour)} $style cards $cards", p, page)
        }
    }

    @Test
    fun aBrightPhotoIsDarkenedAsMuchAsTheTextsNeed() {
        val white = BackgroundPicture.of(flat(320, 180, 0xFFFFFFFF.toInt()), 0)
        val dark = BackgroundPicture.of(flat(320, 180, 0xFF05080F.toInt()), 0)
        for (theme in AppTheme.entries) {
            val p = paletteOf(theme).on(of(BackgroundKind.PHOTO), white)
            readable("$theme on white", p, Color.White.darker(p.backdrop!!.shade))
            assertEquals("$theme: a dark photo stays as it is", 0f, paletteOf(theme).on(of(BackgroundKind.PHOTO), dark).backdrop!!.shade)
        }
        val own = paletteOf(AppTheme.LIQUID_GLASS).on(of(BackgroundKind.PHOTO) { it.copy(backgroundDarkness = 20) }, white)
        assertEquals("the viewer's own choice counts", 0.2f, own.backdrop!!.shade)
    }

    @Test
    fun aThemeWithoutABackgroundOfTheViewersIsAsItWas() {
        for (theme in AppTheme.entries) {
            assertEquals(paletteOf(theme), paletteOf(theme).on(AppSettings(), null))
            assertEquals("no photo on this device", paletteOf(theme), paletteOf(theme).on(AppSettings(backgroundKind = BackgroundKind.PHOTO), null))
        }
        // More solid cards: on glass themes also without another background, elsewhere there is nothing behind them.
        val glass = paletteOf(AppTheme.LIQUID_GLASS)
        assertEquals(1f, glass.on(AppSettings(cardTransparency = 0), null).cell.alpha, 0.01f)
        assertEquals(glass.cell.alpha, glass.on(AppSettings(cardTransparency = 100), null).cell.alpha, 0.01f)
        assertEquals(paletteOf(AppTheme.FOREST), paletteOf(AppTheme.FOREST).on(AppSettings(cardTransparency = 60), null))
    }

    @Test
    fun blurringSpreadsAnEdgeAndKeepsThePlaces() {
        val halves = flat(960, 540, 0xFF000000.toInt()).apply { for (y in 0 until 540) for (x in 480 until 960) if (y < 270) setPixel(x, y, 0xFFFFFFFF.toInt()) }
        val out = BackgroundPicture.blurred(halves, 240, 3)
        assertEquals(240 to 135, out.width to out.height)
        fun red(x: Int, y: Int) = out.getPixel(x, y) shr 16 and 255
        assertTrue("top right is white", red(220, 10) > 250)
        assertTrue("top left is black", red(20, 10) < 5)
        assertTrue("bottom right is black", red(220, 125) < 5)
        assertTrue("the edge is between", red(120, 10) in 60..195)
    }

    @Test
    fun aPhotoFillsTheScreenWithoutChangingItsShape() {
        val tv = Size(1920f, 1080f)
        val upright = Size(1080f, 1920f)
        for (place in listOf(BackgroundPlacement.TOP, BackgroundPlacement.CENTRE, BackgroundPlacement.BOTTOM)) {
            val part = BackgroundPicture.cover(upright, tv, place)
            assertEquals(16f / 9, part.width / part.height, 0.01f)
            assertTrue(part.top >= 0 && part.bottom <= 1920.5f)
        }
        assertEquals(0f, BackgroundPicture.cover(upright, tv, BackgroundPlacement.TOP).top)
        assertEquals(1920f, BackgroundPicture.cover(upright, tv, BackgroundPlacement.BOTTOM).bottom, 0.5f)
        val whole = BackgroundPicture.whole(upright, tv)
        assertEquals(1080f, whole.height, 0.5f)
        assertEquals(960f, whole.center.x, 0.5f)
    }

    @Test
    fun aSavedPhotoIsMadeSmallerAndTheOneBeforeGoes() {
        val first = BackgroundPhoto.save(context, ByteArrayInputStream(jpeg(flat(4000, 3000, 0xFF336699.toInt()))))
        assertNotNull(first)
        val read = BackgroundPhoto.read(context, BackgroundKind.PHOTO, first!!, 1920)!!
        assertEquals(1920 to 1440, read.width to read.height)
        Thread.sleep(2)
        val second = BackgroundPhoto.save(context, ByteArrayInputStream(jpeg(flat(300, 200, 0xFF000000.toInt()))))!!
        BackgroundPhoto.keepOnly(context, second)
        assertFalse(BackgroundPhoto.file(context, first).exists())
        assertTrue(BackgroundPhoto.file(context, second).exists())
        assertNull("not a picture", BackgroundPhoto.save(context, ByteArrayInputStream("hello".toByteArray())))
        assertEquals("nothing is left behind", listOf("$second.jpg"), File(context.filesDir, "background").list()!!.toList())
        for (kind in BackgroundKind.entries.filter { it.asset != null }) assertNotNull("$kind", BackgroundPhoto.read(context, kind, 0, 1280))
    }

    @Test
    fun aPhotoTakenUprightStaysUpright() {
        val file = File(context.cacheDir, "turned.jpg").apply { writeBytes(jpeg(flat(400, 200, 0xFF336699.toInt()))) }
        ExifInterface(file.path).apply { setAttribute(ExifInterface.TAG_ORIENTATION, "${ExifInterface.ORIENTATION_ROTATE_90}"); saveAttributes() }
        val stamp = file.inputStream().use { BackgroundPhoto.save(context, it) }!!
        assertEquals(200 to 400, BackgroundPhoto.read(context, BackgroundKind.PHOTO, stamp, 1920)!!.let { it.width to it.height })
    }

    @Test
    fun theChoicesAreKeptButThePhotoIsThisDevicesOwn() = runBlocking {
        val store = SettingsStore.forFile(File(context.filesDir, "background-${System.nanoTime()}.preferences_pb"))
        val chosen = AppSettings(
            theme = AppTheme.FOREST, accent = AccentColor.PINK, backgroundKind = BackgroundKind.PHOTO, backgroundColour = 0xFF123456.toInt(), backgroundStyle = BackgroundStyle.LIGHTS,
            backgroundPhoto = 42, backgroundPlacement = BackgroundPlacement.WHOLE, backgroundDarkness = 40, backgroundBlur = 2, cardTransparency = 60,
        )
        store.update { chosen }
        fun AppSettings.look() = listOf(theme, accent, backgroundKind, backgroundColour, backgroundStyle, backgroundPhoto, backgroundPlacement, backgroundDarkness, backgroundBlur, cardTransparency)
        assertEquals(chosen.look(), store.settings.first().look())
        ThemeMemory.save(context, chosen)
        assertEquals("also before the settings are read", chosen.look(), ThemeMemory.settings(context).look())
        assertTrue(SettingsStore.deviceOnly("background_photo"))
        assertFalse(SettingsStore.syncLocal("background_kind"))
    }
}
