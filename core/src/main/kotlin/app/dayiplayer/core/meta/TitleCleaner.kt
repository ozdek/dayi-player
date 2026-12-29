package app.dayiplayer.core.meta

import java.text.Normalizer
import java.util.Calendar
import java.util.Locale

/**
 * IPTV names carry extras ("EN | Carrie (2013) [4K]"); online services want the plain title ("Carrie") and the
 * year (2013).
 */
object TitleCleaner {
    /** Leading language/country tags: "EN | ", "DE: ", "[FR] ", "(US) ". */
    private val PREFIX = Regex("""^\s*(?:(?:\[[^\]]{1,12}]|\([A-Za-z]{2,3}\)|[A-Za-z]{2,3}\s*[|:\-–])\s*)+""")
    private val BRACKETS = Regex("""\[[^\]]*]""")
    private val QUALITY = Regex("""\b(?:4K|UHD|FHD|HD|SD|HDR|HEVC|H\.?26[45]|x26[45]|1080p|720p|2160p|MULTI|SUB|DUB|VOSTFR|DUBLAJ|ALTYAZ[Iı]L[Iı]|ALTYAZ[Iı])\b""", RegexOption.IGNORE_CASE)
    /** Round or curly brackets; only those that say how the copy sounds or looks are dropped ([isTag]). */
    private val PARENS = Regex("""\(([^()]*)\)|\{([^{}]*)\}""")
    private val TAG_WORDS = setOf(
        "tr", "turkce", "turkish", "dub", "dubbed", "sub", "subbed", "subs", "dual", "multi", "vostfr",
        "4k", "uhd", "fhd", "hd", "sd", "hdr", "hevc", "1080p", "720p", "2160p",
    )
    private val TAG_STARTS = listOf("dublaj", "altyaz", "subtitle")
    private val ANY_YEAR = Regex("""\b(?:19|20)\d{2}\b""")
    private val YEAR_IN_PARENS = Regex("""\((\d{4})\)""")
    private val TRAILING_YEAR = Regex("""\s(\d{4})\s*$""")
    private val SPACES = Regex("""\s+""")
    private val MARKS = Regex("""\p{M}+""")
    private val NON_ALNUM = Regex("""[^\p{L}\p{N}]+""")

    fun year(name: String): Int? = yearOf(strip(name))

    private fun yearOf(stripped: String): Int? {
        val y = (YEAR_IN_PARENS.find(stripped) ?: TRAILING_YEAR.find(stripped))?.groupValues?.get(1)?.toInt() ?: return null
        return y.takeIf { it in 1900..thisYear() + 1 }
    }

    fun clean(name: String): String {
        val stripped = strip(name)
        return cleaned(name, stripped, yearOf(stripped))
    }

    private fun cleaned(name: String, stripped: String, y: Int?): String {
        var s = stripped
        if (y != null) {
            s = s.replace(YEAR_IN_PARENS) { if (it.groupValues[1].toInt() == y) " " else it.value }
            s = TRAILING_YEAR.find(s)?.takeIf { it.groupValues[1].toInt() == y }?.let { s.removeRange(it.range) } ?: s
        }
        s = s.replace(SPACES, " ").trim().trim('-', '–', '|', ':', ' ')
        return s.ifEmpty { name.trim() } // a title that is only a year ("1917")
    }

    /** Same title, ignoring case, accents, punctuation and the extras. */
    fun same(a: String, b: String): Boolean = key(clean(a)) == key(clean(b))

    /** True when every word typed starts a word of [person]'s name, accents aside ("sener sen" names Şener Şen). */
    fun namesPerson(query: String, person: String): Boolean {
        fun words(s: String) = fold(s).split(NON_ALNUM).filter { it.isNotEmpty() }
        val typed = words(query)
        val name = words(person)
        return typed.isNotEmpty() && typed.all { w -> name.any { it.startsWith(w) } }
    }

    /** What [same] compares, for matching many names at once (D#176). */
    fun matchKey(name: String): String = key(clean(name))

    /** [matchKey] and [year] together: the extras are taken off once, which counts with hundreds of thousands of names. */
    fun keyAndYear(name: String): Pair<String, Int?> {
        val stripped = strip(name)
        val y = yearOf(stripped)
        return key(cleaned(name, stripped, y)) to y
    }

    /** "TR Dublaj", "Türkçe Altyazılı", "Alt Yazılı": not part of the title, unlike "(500)" or "(US)". */
    private fun isTag(inside: String): Boolean {
        val words = fold(inside).split(NON_ALNUM)
        return words.any { w -> w in TAG_WORDS || TAG_STARTS.any(w::startsWith) } || words.zipWithNext().any { (a, b) -> a == "alt" && b.startsWith("yaz") }
    }

    /** A year written inside a dropped tag ("(2013 Dublaj)") stays. */
    private fun dropTags(name: String) = name.replace(PARENS) { m ->
        val inside = m.groupValues[1].ifEmpty { m.groupValues[2] }
        if (!isTag(inside)) m.value else ANY_YEAR.find(inside)?.let { " (${it.value}) " } ?: " "
    }

    private fun fold(s: String) = Normalizer.normalize(s.lowercase(Locale.ROOT).replace('ı', 'i'), Normalizer.Form.NFD).replace(MARKS, "")

    private fun strip(name: String) = dropTags(name.replace(PREFIX, "")).replace(BRACKETS, " ").replace(QUALITY, " ").replace(SPACES, " ").trim()

    private fun key(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(MARKS, "").replace(NON_ALNUM, "")

    private fun thisYear() = Calendar.getInstance().get(Calendar.YEAR)
}
