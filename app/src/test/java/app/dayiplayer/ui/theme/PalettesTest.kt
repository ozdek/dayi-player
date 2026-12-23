package app.dayiplayer.ui.theme

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.dayiplayer.data.AccentColor
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.AppTheme
import app.dayiplayer.data.SettingsStore
import java.io.File
import kotlin.math.sqrt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PalettesTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    /** The three that were "Background" keep the look they had, also where it is a little short of the rule. */
    private val earlier = setOf(AppTheme.DARK, AppTheme.BLACK, AppTheme.BLUE_GREY)

    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }

    private fun distance(a: Color, b: Color) = sqrt((a.red - b.red).let { it * it } + (a.green - b.green).let { it * it } + (a.blue - b.blue).let { it * it })

    private fun readable(theme: AppTheme, what: String, text: Color, on: Color, least: Float = 4.5f) =
        contrast(text, on).let { assertTrue("$theme: $what is $it", it >= least) }

    @Test
    fun textsAreReadableOnEveryPanel() = AppTheme.entries.forEach { theme ->
        val p = paletteOf(theme)
        // Every colour a backdrop has, at its brightest; the cards over it are see-through. Its text keeps the usual 4.5.
        val least = if (p.backdrop == null) 6f else 4.5f
        for (page in listOf(p.background) + p.backdrop?.let { b -> b.wash + b.glows.map { it.color } }.orEmpty()) {
            for ((name, panel) in listOf("page" to page, "surface" to p.surface, "raised" to p.raised, "cell" to p.cell, "raised cell" to p.cellRaised, "on air" to p.onAir, "elapsed" to p.elapsed)) {
                val seen = panel.compositeOver(page)
                readable(theme, "text on $name", p.text, seen, least)
                readable(theme, "small text on $name", p.textSecondary, seen)
                readable(theme, "accent on $name", p.accent, seen)
            }
        }
        readable(theme, "background on an accent button", p.background, p.accent)
    }

    @Test
    fun textsStayReadableOnAFocusedRow() = AppTheme.entries.forEach { theme ->
        val p = paletteOf(theme)
        val focused = p.accent.copy(alpha = p.focusTint).compositeOver(p.raised)
        readable(theme, "text", p.text, focused)
        if (theme !in earlier) readable(theme, "small text", p.textSecondary, focused)
        assertTrue("$theme: a focused row stands out", contrast(focused, p.surface) >= 1.5f)
    }

    @Test
    fun theSelectedProgrammeIsReadable() = AppTheme.entries.map { paletteOf(it) to it }.forEach { (p, theme) ->
        if (p.textPage) readable(theme, "black on the selection", Color.Black, p.selector)
        for (page in p.backdrop?.let { b -> b.wash + b.glows.map { it.color } }.orEmpty()) {
            readable(theme, "text on the selection", p.text, p.selector.copy(alpha = 0.2f).compositeOver(page), 4f)
        }
    }

    /** What plays, what is selected, the accent and an error each keep a colour of their own. */
    @Test
    fun coloursWithAMeaningDiffer() = AppTheme.entries.forEach { theme ->
        val p = paletteOf(theme)
        val meanings = listOf("accent" to p.accent, "live" to p.live, "selector" to p.selector, "danger" to Tokens.Danger)
        for (i in meanings.indices) for (j in i + 1 until meanings.size) {
            val d = distance(meanings[i].second, meanings[j].second)
            assertTrue("$theme: ${meanings[i].first} and ${meanings[j].first} are $d apart", d >= 0.28f)
        }
    }

    /** "Background" became "Theme": what an earlier version saved still counts, and a name from a newer one is the default. */
    @Test
    fun anEarlierBackgroundIsKept() = runBlocking {
        val store = SettingsStore.forFile(File(context.filesDir, "theme-${System.nanoTime()}.preferences_pb"))
        store.importRaw(mapOf("background_theme" to "BLUE_GREY", "accent" to "PINK"))
        assertEquals(AppTheme.BLUE_GREY, store.settings.first().theme)
        assertEquals(AccentColor.PINK, store.settings.first().accent)
        store.importRaw(mapOf("background_theme" to "FROM_THE_FUTURE"))
        assertEquals(AppTheme.DARK, store.settings.first().theme)
        store.update { it.withTheme(AppTheme.FOREST) }
        assertEquals("FOREST", store.exportRaw()["background_theme"])
        assertEquals(AppTheme.FOREST, store.settings.first().theme)
    }

    @Test
    fun aThemeBringsItsAccentUnlessTheViewerPickedOne() {
        val start = AppSettings()
        val forest = start.withTheme(AppTheme.FOREST)
        assertEquals(paletteOf(AppTheme.FOREST).accent, accentOf(forest.accent, forest.theme))
        val back = forest.withTheme(AppTheme.DARK)
        assertEquals("the first look comes back", accentOf(start.accent, start.theme), accentOf(back.accent, back.theme))
        assertEquals(AccentColor.PINK, start.copy(accent = AccentColor.PINK).withTheme(AppTheme.FOREST).accent)
    }

    @Test
    fun theLastThemeIsThereBeforeTheSettingsAre() {
        assertEquals(AppTheme.DARK, ThemeMemory.settings(context).theme)
        ThemeMemory.save(context, AppTheme.PURPLE, AccentColor.LIME)
        assertEquals(AppTheme.PURPLE, ThemeMemory.settings(context).theme)
        assertEquals(AccentColor.LIME, ThemeMemory.settings(context).accent)
        context.getSharedPreferences("theme", Context.MODE_PRIVATE).edit().putString("theme", "GONE").commit()
        assertEquals(AppTheme.DARK, ThemeMemory.settings(context).theme)
    }
}
