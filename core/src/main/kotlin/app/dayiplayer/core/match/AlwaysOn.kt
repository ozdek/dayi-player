package app.dayiplayer.core.match

import java.text.Normalizer

/** 24/7 channels (one series or film around the clock): which they are, and the title their name carries. */
object AlwaysOn {
    private val MARK = Regex("""(?<!\d)(?:24\s*[/x×*\\-]\s*7|7\s*[/x×*\\-]\s*24)(?!\d)""", RegexOption.IGNORE_CASE)
    // Capitals and a separator: "EN: Alpha" is a language tag, "En Son Babalar" is a title.
    private val PREFIX = Regex("""^[^\p{L}\p{N}]*(?:TR|DE|EN|UK|US|FR|NL|AR)\s*[:|▎┃●★\-]+""")
    private val BRACKETS = Regex("""\([^)]*\)|\[[^]]*]|\{[^}]*\}""")
    private val MARKS = Regex("""\p{Mn}+""")
    private val SEPARATORS = Regex("""[^\p{L}\p{N}]+""")
    private val QUALITY = Regex("""hd|fhd|uhd|sd|hq|4k|8k|hevc|h264|h265|x264|x265|hdr|\d{3,4}[pi]""")
    private val TAGS = setOf("tr", "turkce", "dublaj", "altyazi", "altyazili", "vip")
    private val YEAR = Regex("""(?:19|20)\d\d""")

    fun isAlwaysOn(name: String, group: String?): Boolean = MARK.containsMatchIn(name) || group != null && MARK.containsMatchIn(group)

    /**
     * What a channel's name and a film's or series' name must share: "TR: 7/24 Kurtlar Vadisi HD" and
     * "Kurtlar Vadisi (2003)" → "kurtlar vadisi". "" when nothing is left.
     */
    fun titleKey(name: String): String {
        var text = MARK.replace(name, " ").trim()
        text = BRACKETS.replace(PREFIX.replace(text, " "), " ")
        val plain = MARKS.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "").lowercase().replace('ı', 'i')
        val words = SEPARATORS.split(plain).filterTo(ArrayList()) { it.isNotEmpty() && !QUALITY.matches(it) }
        while (words.isNotEmpty() && words.first() in TAGS) words.removeAt(0)
        // A year at the end is the title's own when it is all there is ("1923").
        while (words.isNotEmpty() && (words.last() in TAGS || words.size > 1 && YEAR.matches(words.last()))) words.removeAt(words.lastIndex)
        return words.joinToString(" ")
    }
}
