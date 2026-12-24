package app.dayiplayer.core.match

import app.dayiplayer.core.match.ProgrammeKind.DOCUMENTARIES
import app.dayiplayer.core.match.ProgrammeKind.KIDS
import app.dayiplayer.core.match.ProgrammeKind.MOVIES
import app.dayiplayer.core.match.ProgrammeKind.NEWS
import app.dayiplayer.core.match.ProgrammeKind.SERIES
import app.dayiplayer.core.match.ProgrammeKind.SPORTS
import org.junit.Assert.assertEquals
import org.junit.Test

/** Radar's kinds (GitHub #77), from the guide's own categories in several languages. */
class ProgrammeKindsTest {
    private fun kinds(vararg categories: String, episode: Boolean = false) = ProgrammeKinds.of(categories.toList(), episode)

    @Test
    fun categoriesInSeveralLanguagesGiveTheKind() {
        listOf("Movie", "Spielfilm", "Película", "Film", "Cinéma").forEach { assertEquals(it, setOf(MOVIES), kinds(it)) }
        listOf("News", "Nachrichten", "Noticias", "Actualités", "Notizie").forEach { assertEquals(it, setOf(NEWS), kinds(it)) }
        listOf("Children", "Kinder", "Animation", "Cartoons", "Infantil").forEach { assertEquals(it, setOf(KIDS), kinds(it)) }
        listOf("Documentary", "Dokumentation", "Documental", "Doku").forEach { assertEquals(it, setOf(DOCUMENTARIES), kinds(it)) }
        listOf("Series", "Sitcom", "Serie", "Soap").forEach { assertEquals(it, setOf(SERIES), kinds(it)) }
        assertEquals(setOf(SPORTS), kinds("Football"))
    }

    @Test
    fun serieAIsFootballAndAnEpisodeIsASeries() {
        assertEquals(setOf(SPORTS), kinds("Serie A"))
        assertEquals(setOf(SERIES), kinds(episode = true))
        assertEquals("a film is a film, episode number or not", setOf(MOVIES), kinds("Movie", episode = true))
        assertEquals("one programme can be two kinds", setOf(KIDS, MOVIES), kinds("Animation", "Movie"))
        assertEquals(emptySet<ProgrammeKind>(), kinds("Drama"))
    }

    @Test
    fun turkishCategoriesAreRecognised() {
        assertEquals(setOf(ProgrammeKind.SERIES), kinds("Yerli Dizi"))
        assertEquals(setOf(ProgrammeKind.SERIES), kinds("DİZİLER"))
        assertEquals(setOf(ProgrammeKind.NEWS), kinds("Haberler"))
        assertEquals(setOf(ProgrammeKind.DOCUMENTARIES), kinds("BELGESEL"))
        assertEquals(setOf(ProgrammeKind.KIDS), kinds("Çocuk"))
        assertEquals(setOf(ProgrammeKind.KIDS), kinds("Çizgi Film"))
        assertEquals(setOf(ProgrammeKind.MOVIES), kinds("Yabancı Sinema"))
        assertEquals(setOf(ProgrammeKind.SPORTS), kinds("Spor"))
    }

    @Test
    fun withoutACategoryTheChannelThenItsGroupSayTheKind() {
        fun on(channel: String, group: String? = null, vararg categories: String) = ProgrammeKinds.of(categories.toList(), false, channel, group)
        assertEquals(setOf(ProgrammeKind.NEWS), on("Habertürk HD"))
        assertEquals(setOf(ProgrammeKind.DOCUMENTARIES), on("TRT 2", "TR | BELGESEL"))
        assertEquals(setOf(ProgrammeKind.KIDS), on("Sinema Çocuk"))
        assertEquals(setOf(ProgrammeKind.KIDS), on("Kids Movies"))
        assertEquals(setOf(ProgrammeKind.MOVIES), on("beIN Movies", "TR | SPOR"))
        assertEquals(setOf(ProgrammeKind.SPORTS), on("beIN Sports 1"))
        assertEquals(emptySet<ProgrammeKind>(), on("Filmon TV", "IT | Serie A"))
        assertEquals("the guide's own category comes first", setOf(ProgrammeKind.NEWS), on("A Spor", null, "Haber"))
        assertEquals(setOf(ProgrammeKind.SPORTS), on("A Spor", null, "Magazin"))
    }
}
