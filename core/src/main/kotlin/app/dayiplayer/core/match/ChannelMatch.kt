package app.dayiplayer.core.match

/** Is a channel in another playlist the same channel? Ids first, then names that normalise to the same words. */
object ChannelMatch {

    data class Ids(val tvgId: String?, val guideId: String?, val name: String)

    private val PLACEHOLDERS = setOf("none", "null", "nil", "unknown", "n/a", "na", "tbd", "noepg", "no-epg")

    /** Trimmed, lowercased id worth comparing; null for blanks, ids without a letter ("1346") and placeholders. */
    fun usable(id: String?): String? = id?.trim()?.lowercase()?.takeIf { v -> v.any(Char::isLetter) && v !in PLACEHOLDERS }

    // How providers mark a copy of a channel. Only here, not in [NameNormalizer]: channel keys and guide matching stay as they are.
    private const val MARK = """raw|vip|(?:yedek|backup|bkup|alternat(?:if|ive)|respaldo|secours|резерв)(?: ?\d{1,2})?"""
    private val LONG_QUALITY = Regex("""(?<![\p{L}\p{N}])(?:(?:full|ultra)[\s_-]*hd|\d{2,3}\s*fps|[hx][.\s]?26[45]|10[\s-]?bit)(?![\p{L}\p{N}])""", RegexOption.IGNORE_CASE)
    private val IN_BRACKETS = Regex("""[(\[{|]\s*(?:$MARK)\s*[)\]}|]""", RegexOption.IGNORE_CASE)
    private val AT_THE_END = Regex("""(?: (?:$MARK))+$""")
    private val TIME_SHIFT = Regex("""\+(?=\s*\d)""")
    /** In front of a name ("VIP: Alpha") they look like a country. */
    private val NO_COUNTRY = setOf("raw", "vip", "hd", "fhd", "uhd", "sd")

    /**
     * The name without quality and copy marks: "BBC Earth (Raw)", "BBC Earth - Full HD" and "BBC Earth yedek 2" → "bbc earth".
     * What makes it another channel stays: "+1", and "Raw" in "WWE Raw".
     */
    fun plainName(name: String): String {
        val plain = LONG_QUALITY.replace(NameEditor.plain(name), " ").ifBlank { name }
        if (plain.contains("WWE", ignoreCase = true)) return NameNormalizer.normalize(plain)
        val words = NameNormalizer.normalize(TIME_SHIFT.replace(IN_BRACKETS.replace(plain, " ").ifBlank { plain }, " plus "))
        return AT_THE_END.replace(words, "")
    }

    /** The words of [name] that a copy of it has too, as written, for finding rows that may be the same channel. */
    fun words(name: String): List<String> {
        val all = NameNormalizer.words(name)
        val kept = plainName(name).split(' ').toSet()
        return all.filter { NameNormalizer.normalize(NameEditor.plain(it)) in kept }.ifEmpty { all }
    }

    /** The same words, not none, whatever quality or copy marks either has. */
    fun sameName(a: String, b: String): Boolean =
        NameNormalizer.normalize(a).let { it.isNotEmpty() && it == NameNormalizer.normalize(b) } ||
            plainName(a).let { it.isNotEmpty() && it == plainName(b) }

    private fun country(name: String) = NameNormalizer.country(name)?.takeIf { it !in NO_COUNTRY }

    /** 0 same tvg-id, 1 same guide channel, 2 same name; null = not the same channel. */
    fun rank(a: Ids, b: Ids): Int? {
        val aTvg = usable(a.tvgId)
        if (aTvg != null && aTvg == usable(b.tvgId)) return 0
        val bIds = setOfNotNull(usable(b.tvgId), usable(b.guideId))
        if (listOfNotNull(aTvg, usable(a.guideId)).any { it in bIds }) return 1
        if (!sameName(a.name, b.name)) return null
        val (ca, cb) = country(a.name) to country(b.name)
        return if (ca != null && cb != null && ca != cb) null else 2
    }
}
