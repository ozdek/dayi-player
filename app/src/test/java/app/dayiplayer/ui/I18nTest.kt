package app.dayiplayer.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class I18nTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @After
    fun backToEnglish() = I18n.use(context, "en")

    /** A device in Portuguese gets European Portuguese, except in Brazil (pull request #11). */
    @Test
    fun portugueseOutsideBrazilIsEuropeanPortuguese() {
        assertEquals("pt-PT", I18n.tagFor(Locale("pt", "PT")))
        assertEquals("pt-PT", I18n.tagFor(Locale("pt")))
        assertEquals("pt-BR", I18n.tagFor(Locale("pt", "BR")))
        assertEquals("de", I18n.tagFor(Locale.GERMANY))
    }

    /** Reddit (LAUNCHdano): American English says "program"; other English devices keep "programme". */
    @Test
    fun americanEnglishSaysProgram() {
        assertEquals("en-US", I18n.tagFor(Locale.US))
        assertEquals("en", I18n.tagFor(Locale.UK))
        I18n.use(context, "en-US")
        assertEquals("No program information", t("No programme information"))
        assertEquals("Favorites", t("Favorites"))
        I18n.use(context, "en")
        assertEquals("No programme information", t("No programme information"))
    }

    @Test
    fun europeanPortugueseIsOfferedAndLoads() {
        assertTrue(I18n.LANGUAGES.any { it.first == "pt-PT" })
        I18n.use(context, "pt-PT")
        assertEquals("Ecrã desligado. Prima qualquer botão para recuperar a imagem.", t("Screen off. Press any button to bring the picture back."))
    }

    /** Day and month names follow the language chosen in the app, not the device's. */
    @Test
    fun datesFollowTheAppsLanguage() {
        val device = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            // Tuesday 29 December 2026, noon UTC.
            val day = 1_798_545_600_000
            I18n.use(context, "tr")
            assertEquals("Salı", formatDate("EEEE", day))
            assertEquals("29 Ara", formatDate("dMMM", day))
            I18n.LANGUAGES.map { it.first }.filterNot { it.startsWith("en") }.forEach { tag ->
                I18n.use(context, tag)
                assertTrue(tag, formatDate("EEEE", day) != "Tuesday")
            }
            I18n.use(context, "en")
            assertEquals(Locale.US, I18n.locale)
        } finally {
            Locale.setDefault(device)
        }
    }
}
