package app.dayiplayer.core.meta

import app.dayiplayer.core.xtream.XtreamDetails
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetaJsonTest {

    /** the age rating for the viewer's country, else the US one; series' ratings too. */
    @Test
    fun ageRatingsComeForTheViewersCountryElseTheUs() {
        val film = """{"id":1,"release_dates":{"results":[
            {"iso_3166_1":"US","release_dates":[{"certification":"","type":1},{"certification":"PG-13","type":3}]},
            {"iso_3166_1":"DE","release_dates":[{"certification":"12","type":3}]}]}}"""
        assertEquals("12", TmdbJson.details(Buffer().writeUtf8(film), Kind.MOVIE, "DE").certification)
        assertEquals("PG-13", TmdbJson.details(Buffer().writeUtf8(film), Kind.MOVIE, "IN").certification)
        val show = """{"id":2,"content_ratings":{"results":[{"iso_3166_1":"US","rating":"TV-MA"}]}}"""
        assertEquals("TV-MA", TmdbJson.details(Buffer().writeUtf8(show), Kind.TV, "GB").certification)
        assertNull(TmdbJson.details(Buffer().writeUtf8("""{"id":3}"""), Kind.MOVIE).certification)
    }

    /** D#176: a person's films include what they directed; the person search gives the best match first. */
    @Test
    fun aPersonsCreditsIncludeWhatTheyDirected() {
        val json = """{"id":5,"name":"Ann","combined_credits":{"cast":[{"id":10,"media_type":"movie","title":"Acted"}],
            "crew":[{"id":11,"media_type":"movie","title":"Directed","job":"Director"},{"id":12,"media_type":"movie","title":"Produced","job":"Producer"}]}}"""
        assertEquals(listOf("Acted", "Directed"), TmdbJson.person(Buffer().writeUtf8(json)).credits.map { it.title })
        val people = """{"results":[{"id":7,"name":"Tom Hanks"},{"id":8,"name":"Tom Hanks Jr"}]}"""
        assertEquals(7L to "Tom Hanks", TmdbJson.people(Buffer().writeUtf8(people)).first())
    }

    /** A search only brings a person's films when it names them, not when TMDB merely guessed someone. */
    @Test
    fun aSearchNamesAPersonByTheirNameWithOrWithoutAccents() {
        assertTrue(TitleCleaner.namesPerson("sener sen", "Şener Şen"))
        assertTrue(TitleCleaner.namesPerson("Hanks", "Tom Hanks"))
        assertTrue(TitleCleaner.namesPerson("Kivanc Tatlitug", "Kıvanç Tatlıtuğ"))
        assertFalse(TitleCleaner.namesPerson("news", "Tom Hanks"))
        assertFalse(TitleCleaner.namesPerson("an", "Tom Hanks"))
    }

    @Test
    fun anAgeRatingGivesTheYoungestAgeItAllows() {
        assertEquals(13, Certification.age("PG-13"))
        assertEquals(17, Certification.age("TV-MA"))
        assertEquals(16, Certification.age("16"))
        assertEquals(16, Certification.age("FSK 16"))
        assertEquals(12, Certification.age("12A"))
        assertEquals(0, Certification.age("U"))
        assertNull(Certification.age("NR"))
        assertNull(Certification.age(null))
    }

    private fun src(json: String) = Buffer().writeUtf8(json)

    @Test
    fun iptvNamesAreCleaned() {
        assertEquals("Carrie", TitleCleaner.clean("EN | Carrie (2013) [4K]"))
        assertEquals(2013, TitleCleaner.year("EN | Carrie (2013) [4K]"))
        assertEquals("Der Pate", TitleCleaner.clean("DE: Der Pate (1972)"))
        assertEquals("The Matrix", TitleCleaner.clean("The Matrix 1999 FHD"))
        assertEquals(1999, TitleCleaner.year("The Matrix 1999 FHD"))
        // A number in the title, not a year; a title that is only a year.
        assertEquals("Blade Runner 2049", TitleCleaner.clean("Blade Runner 2049"))
        assertNull(TitleCleaner.year("Blade Runner 2049"))
        assertEquals("1917", TitleCleaner.clean("1917"))
        assertTrue(TitleCleaner.same("EN | Amélie [HD]", "Amelie"))
        assertFalse(TitleCleaner.same("Sintel", "Tears of Steel"))
    }

    /** Review Focus 4: with a known year, a hit from another year is not taken (no ratings rather than wrong ones). */
    @Test
    fun subtitleAndDubNotesInBracketsDontCount() {
        for (name in listOf(
            "Carrie (TR Dublaj)", "Carrie (Türkçe Dublaj & Altyazılı)", "Carrie (TÜRKÇE ALTYAZILI)", "Carrie (Alt Yazılı)",
            "Carrie (Dublajlı) [TR]", "Carrie {Eng Sub}", "Carrie (Dual) (1080p)", "Carrie Altyazılı",
        )) assertEquals(name, "Carrie", TitleCleaner.clean(name))
        assertEquals("Carrie", TitleCleaner.clean("Carrie (2013) (TR Dublaj)"))
        assertEquals(2013, TitleCleaner.year("Carrie (2013 Dublaj)"))
        assertEquals("Carrie", TitleCleaner.clean("Carrie (2013 Dublaj)"))
        // Brackets that belong to the title, or tell two series apart, stay.
        assertEquals("(500) Days of Summer", TitleCleaner.clean("(500) Days of Summer"))
        assertEquals("The Office (US)", TitleCleaner.clean("The Office (US) (Altyazılı)"))
        assertTrue(TitleCleaner.same("Kurtlar Vadisi (Yerli Dizi Dublaj)", "Kurtlar Vadisi"))
    }

    @Test
    fun theBestHitMatchesNameAndYear() {
        val hits = TmdbJson.search(
            src(
                """{"results":[{"id":1,"title":"Carrie","release_date":"1976-11-03","poster_path":"/a.jpg"},""" +
                    """{"id":2,"title":"Carrie","release_date":"2013-10-18"},{"id":3,"title":"Carrie Pilby","release_date":"2016-01-01"}]}""",
            ),
            Kind.MOVIE,
        )
        assertEquals(3, hits.size)
        assertEquals(2L, TmdbJson.best(hits, "EN | Carrie (2013)", 2013)?.id)
        assertEquals(1L, TmdbJson.best(hits, "Carrie", null)?.id)
        assertNull(TmdbJson.best(hits, "Carrie", 1990))
        assertNull(TmdbJson.best(hits, "Christine", null))
    }

    @Test
    fun detailsBringImdbCastAndRecommendations() {
        val d = TmdbJson.details(
            src(
                """{"id":45745,"title":"Sintel","overview":"A girl and a dragon.","backdrop_path":"/b.jpg","poster_path":"/p.jpg","imdb_id":"tt1727587",""" +
                    """"credits":{"cast":[{"id":1001,"name":"Halina Reijn","character":"Sintel","profile_path":"/h.jpg"},{"id":1002,"name":"Thom Hoffman"}]},""" +
                    """"recommendations":{"results":[{"id":133701,"title":"Tears of Steel","release_date":"2012-09-26"}]}}""",
            ),
            Kind.MOVIE,
        )
        assertEquals("tt1727587", d.imdbId)
        assertEquals("A girl and a dragon.", d.overview)
        assertEquals("/b.jpg", d.backdrop)
        assertEquals(listOf("Halina Reijn", "Thom Hoffman"), d.cast.map { it.name })
        assertEquals("/h.jpg", d.cast[0].photo)
        assertEquals(TmdbTitle(133701, Kind.MOVIE, "Tears of Steel", 2012), d.recommendations.single())
        // A series: its IMDb id comes in external_ids.
        val tv = TmdbJson.details(src("""{"id":70001,"name":"Agent 327","external_ids":{"imdb_id":"tt7000001"},"recommendations":{"results":[{"id":5,"name":"Spring","first_air_date":"2019-04-04"}]}}"""), Kind.TV)
        assertEquals("tt7000001", tv.imdbId)
        assertEquals(TmdbTitle(5, Kind.TV, "Spring", 2019), tv.recommendations.single())
    }

    @Test
    fun trendingAndPeople() {
        val t = TmdbJson.trending(
            src("""{"results":[{"id":1,"media_type":"movie","title":"Sintel","release_date":"2010-09-27"},{"id":2,"media_type":"tv","name":"Agent 327"},{"id":3,"media_type":"person","name":"Someone"}]}"""),
        )
        assertEquals(listOf(TmdbTitle(1, Kind.MOVIE, "Sintel", 2010), TmdbTitle(2, Kind.TV, "Agent 327", null)), t)
        val p = TmdbJson.person(
            src("""{"id":1001,"name":"Halina Reijn","profile_path":"/h.jpg","biography":"Dutch actress.","combined_credits":{"cast":[{"id":45745,"media_type":"movie","title":"Sintel","release_date":"2010-09-27"}]}}"""),
        )
        assertEquals("Halina Reijn", p.name)
        assertEquals("Dutch actress.", p.biography)
        assertEquals(listOf(TmdbTitle(45745, Kind.MOVIE, "Sintel", 2010)), p.credits)
    }

    @Test
    fun omdbRatings() {
        val r = OmdbJson.ratings(src("""{"Response":"True","imdbRating":"7.4","Ratings":[{"Source":"Internet Movie Database","Value":"7.4/10"},{"Source":"Rotten Tomatoes","Value":"76%"}]}"""))
        assertEquals(Ratings("7.4", "76%"), r)
        assertNull(OmdbJson.ratings(src("""{"Response":"False","Error":"Movie not found!"}""")))
        assertEquals(Ratings(null, null), OmdbJson.ratings(src("""{"Response":"True","imdbRating":"N/A"}""")))
        assertEquals("74", OmdbJson.ratings(src("""{"Response":"True","Ratings":[{"Source":"Metacritic","Value":"74/100"}]}"""))?.metacritic)
    }

    @Test
    fun mdbListRatings() {
        val r = MdbListJson.ratings(
            src(
                """{"title":"Sintel","ratings":[{"source":"imdb","value":7.4,"votes":10},{"source":"tomatoes","value":76},{"source":"popcorn","value":81.4},""" +
                    """{"source":"metacritic","value":66},{"source":"trakt","value":73},{"source":"letterboxd","value":7.2},{"source":"tmdb","value":null},{"source":"myanimelist","value":-1}]}""",
            ),
        )
        assertEquals(Ratings("7.4", "76%", "66", "81%", "3.6", "73%"), r)
        assertEquals(true, MdbListJson.ratings(src("""{"ratings":[{"source":"imdb","value":null}]}"""))?.isEmpty)
        assertNull(MdbListJson.ratings(src("""{"error":"Invalid API key!"}""")))
    }

    @Test
    fun openSubtitles() {
        val hits = OpenSubtitlesJson.search(
            src(
                """{"data":[{"attributes":{"language":"en","release":"Sintel.2010.1080p","download_count":900,"hearing_impaired":false,"files":[{"file_id":111,"file_name":"a.srt"}]}},""" +
                    """{"attributes":{"language":"de","release":"Sintel German","download_count":50,"files":[{"file_id":222}]}},{"attributes":{"language":"fr","files":[]}}]}""",
            ),
        )
        assertEquals(listOf(SubHit(111, "en", "Sintel.2010.1080p", 900, false), SubHit(222, "de", "Sintel German", 50, false)), hits)
        assertEquals("https://dl.example/a.srt", OpenSubtitlesJson.downloadLink(src("""{"link":"https://dl.example/a.srt","remaining":4}""")))
        assertNull(OpenSubtitlesJson.downloadLink(src("""{"message":"You have downloaded your allowed 5 subtitles"}""")))
    }

    /** TMDB films carry imdb_id at the top and again in external_ids. */
    @Test
    fun aFilmWhoseImdbIdComesTwiceStillHasItsDetails() {
        val d = TmdbJson.details(
            src("""{"id":45745,"imdb_id":"tt1727587","title":"Sintel","overview":"A girl.","external_ids":{"imdb_id":"tt1727587","wikidata_id":null},"credits":{"cast":[{"id":1,"name":"Halina"}]}}"""),
            Kind.MOVIE,
        )
        assertEquals("A girl.", d.overview)
        assertEquals("tt1727587", d.imdbId)
        assertEquals(listOf("Halina"), d.cast.map { it.name })
    }

    @Test
    fun aSubtitleSplitInTwoFilesLeavesTheOtherResults() {
        val hits = OpenSubtitlesJson.search(
            src("""{"data":[{"attributes":{"language":"en","files":[{"file_id":1,"cd_number":1},{"file_id":2,"cd_number":2}],"release":"CD"}},{"attributes":{"language":"fr","files":[{"file_id":3}]}}]}"""),
        )
        assertEquals(listOf(1L, 3L), hits.map { it.fileId })
    }

    /** A playlist often keeps the original title while TMDB answers in the app's language. */
    @Test
    fun theOriginalTitleMatchesToo() {
        val hits = TmdbJson.search(src("""{"results":[{"id":603,"title":"Matrix","original_title":"The Matrix","release_date":"1999-03-31"}]}"""), Kind.MOVIE)
        assertEquals(603L, TmdbJson.best(hits, "TR - The Matrix (1999) DUBLAJ", 1999)?.id)
        assertEquals(603L, TmdbJson.best(hits, "Matrix ALTYAZILI", null)?.id)
    }

    @Test
    fun tmdbsInformationWinsAndTheProvidersFillsTheGaps() {
        val page = TmdbJson.details(
            src(
                """{"id":1,"title":"Sintel","release_date":"2010-09-27","runtime":15,"vote_average":7.44,"vote_count":900,"overview":"TMDB story.",""" +
                    """"genres":[{"id":16,"name":"Animation"},{"id":14,"name":"Fantasy"}],""" +
                    """"credits":{"cast":[{"id":2,"name":"Halina Reijn"}],"crew":[{"name":"Colin Levy","job":"Director"},{"name":"Ton","job":"Producer"}]}}""",
            ),
            Kind.MOVIE,
        )
        val own = XtreamDetails(plot = "Old story.", genre = "Kids", director = "?", year = "2011", rating = "5", trailer = "abc", backdrop = "http://own/b.jpg")
        assertEquals(
            XtreamDetails(
                plot = "TMDB story.", genre = "Animation, Fantasy", cast = "Halina Reijn", director = "Colin Levy", year = "2010",
                releaseDate = "2010-09-27", durationSec = 900, rating = "7.4", trailer = "abc", backdrop = "http://own/b.jpg",
            ),
            page.over(own, null),
        )
        // A page TMDB has nothing on (not translated, nobody voted) changes nothing.
        assertEquals(own, TmdbJson.details(src("""{"id":1,"overview":"","vote_average":0,"vote_count":0,"genres":[],"runtime":0}"""), Kind.MOVIE).over(own, null))
    }

    /** The provider's TMDB number is only believed when its page is the same year or name. */
    @Test
    fun aWrongProviderNumberIsNotTaken() {
        val page = TmdbJson.details(src("""{"id":9,"name":"Dark","original_name":"Dark","first_air_date":"2017-12-01"}"""), Kind.TV)
        assertTrue(TmdbJson.fits(page, "Dark", null))
        assertTrue(TmdbJson.fits(page, "Karanlık", 2017))
        assertFalse(TmdbJson.fits(page, "Dark", 1990))
        assertFalse(TmdbJson.fits(page, "Sintel", null))
    }

    @Test
    fun theOnlyHitOfTheRightYearIsTakenUnderAnotherName() {
        val hit = TmdbHit(133805, "Carrie", 2013, null)
        assertEquals(133805L, TmdbJson.best(listOf(hit), "Günah Tohumu", 2013)?.id)
        assertNull("the year isn't known", TmdbJson.best(listOf(hit), "Günah Tohumu", null))
        assertNull("another year", TmdbJson.best(listOf(hit), "Günah Tohumu", 1976))
        assertNull("one of several", TmdbJson.best(listOf(hit, hit.copy(id = 2)), "Günah Tohumu", 2013))
    }

    /** The home page's TMDB rows: a list of one kind, and a viewer's own list where films don't say their kind. */
    @Test
    fun theHomePagesListsAreRead() {
        val popular = """{"results":[{"id":1,"name":"Dark","original_name":"Dunkel","first_air_date":"2017-12-01"}]}"""
        val show = TmdbJson.titles(Buffer().writeUtf8(popular), Kind.TV).single()
        assertEquals(listOf("Dark", "Dunkel"), listOf(show.title, show.originalTitle))
        assertEquals(Kind.TV to 2017, show.kind to show.year)
        val list = TmdbJson.list(Buffer().writeUtf8("""{"name":"Mine","total_pages":1,"items":[
            {"id":2,"title":"Sintel","release_date":"2010-09-27"},{"id":3,"media_type":"tv","name":"Dark"}]}"""))
        assertEquals("Mine", list.name)
        assertEquals(listOf(Kind.MOVIE, Kind.TV), list.titles.map { it.kind })
    }
}
