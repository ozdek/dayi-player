package app.dayiplayer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The weather's answers and the saved town; Robolectric for org.json. */
@RunWith(RobolectricTestRunner::class)
class WeatherTest {
    @Test
    fun theChosenTownIsKeptAsText() {
        val town = WeatherPlace("Sample, Town", 51.5072, -0.1276)
        assertEquals(town, WeatherPlace.decode(town.encode()))
        assertNull(WeatherPlace.decode(null))
        assertNull(WeatherPlace.decode(""))
        assertNull(WeatherPlace.decode("x,y,Town"))
    }

    @Test
    fun theAnswersRead() {
        assertEquals(WeatherNow(-3, Sky.SNOW, false), Weather.parseNow("""{"current":{"temperature_2m":-3.4,"weather_code":73,"is_day":0}}"""))
        assertNull(Weather.parseNow("""{"error":true}"""))
        val towns = Weather.parsePlaces("""{"results":[{"name":"Sample","latitude":1.5,"longitude":2.0,"admin1":"Sample","country":"Nowhere"},{"name":""}]}""")
        assertEquals(listOf(WeatherPlace("Sample", 1.5, 2.0, "Nowhere")), towns)
        assertTrue(Weather.parsePlaces("{}").isEmpty())
    }
}
