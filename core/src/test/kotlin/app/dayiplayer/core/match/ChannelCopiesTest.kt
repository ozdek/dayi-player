package app.dayiplayer.core.match

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ChannelCopiesTest {
    private fun key(name: String, group: String? = "Spor") = ChannelCopies.key(name, group)

    @Test
    fun qualitiesOfOneChannelShareAKey() {
        val names = listOf("TR: beIN Sports 1", "TR: beIN SPORTS 1 HD", "TR| beIN Sports 1 FHD", "TR: beIN Sports 1 4K", "TR: beIN Sports 1 ᵁᴴᴰ ³⁸⁴⁰ᴾ", "TR: beIN Sports 1 ᴿᴬᵂ", "TR: BEIN SPORTS 1 RAW", "TR: beIN Sports 1 (1080p)", "TR: beIN Sports 1 HEVC 50fps")
        names.forEach { assertEquals(it, key(names[0]), key(it)) }
    }

    @Test
    fun otherChannelsKeepTheirOwn() {
        val base = key("TR: beIN Sports 1 HD")
        for (n in listOf("TR: beIN Sports 2 HD", "UK: beIN Sports 1 HD", "beIN Sports 1 HD", "TR: beIN Sports 1 Yedek", "TR: beIN Sports Max 1 HD")) assertNotEquals(n, base, key(n))
        assertNotEquals("another group", base, key("TR: beIN Sports 1 HD", "Arabic"))
        assertNotEquals("an hour later", key("ITV"), key("ITV +1"))
        assertNotEquals("a channel, not a quality", key("WWE"), key("WWE RAW"))
        assertNotEquals("WWE", key("WWE"), key("WWE Raw HD"))
    }

    @Test
    fun separatorsAndBareQualitiesNeverMerge() {
        for (n in listOf("##### SPOR #####", "------", "4K", "HD 1", "UHD 1", "", "4K UHD")) assertEquals(n, ChannelCopies.NONE, key(n))
    }

    @Test
    fun theBestQualityRanksHighest() {
        assertEquals(listOf(0, 1, 2, 3, 3, 4, 4, 4), listOf("A SD", "A", "A HD", "A FHD", "A ᴿᴬᵂ", "A 4K", "A HD 4K", "A UHD HEVC").map(ChannelCopies::quality))
        assertEquals("not a word of its own", 1, ChannelCopies.quality("HDTurk"))
        assertEquals(3, ChannelCopies.quality("A 1080p50 1080p"))
        assertEquals(0, ChannelCopies.quality("A 576i"))
    }
}
