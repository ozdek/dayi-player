package app.dayiplayer.core.match

/**
 * HD, FHD and 4K copies of one channel (an imd-tv idea): [key] is the same for all of them, [quality] says which is best.
 * Copies are looked for inside one group only, so "beIN 1 HD" of two countries never becomes one channel.
 */
object ChannelCopies {
    /** The key of a row that never merges: a separator, or a name that is only a number and a quality ("4K 1"). */
    const val NONE = ""

    private const val SEPARATOR = '\u001F'
    // "RAW" is a quality where it ends the name ("beIN SPORTS 1 RAW", written small on many lists), not in "WWE Raw".
    private val RAW = Regex("""\s\W?RAW\W*$""")
    private val QUALITY_WORD = Regex("""(?<![\p{L}\p{N}])(?:(8k|4k|uhd|hdr|hdr10|4320p|3840p|2160p)|(fhd|1080[pi])|(hd|hq|720p|hevc|h265|x265)|(sd|lq|[2-5]\d\d[pi]))(?![\p{L}\p{N}])""", RegexOption.IGNORE_CASE)

    fun key(name: String, group: String?): String {
        val plain = NameEditor.plain(name)
        if (NameEditor.isSeparator(name) || NameEditor.isSeparator(plain)) return NONE
        // "ITV 1 +1" is an hour later, not a copy of "ITV 1".
        val word = NameNormalizer.normalize(withoutRaw(plain).replace("+", " plus "))
        if (QUALITY_WORD.replace(word, "").none(Char::isLetter)) return NONE
        return group.orEmpty() + SEPARATOR + NameNormalizer.country(plain).orEmpty() + SEPARATOR + word
    }

    /** 4: 4K, 3: Full HD, 2: HD, 1: the name doesn't say, 0: SD. */
    fun quality(name: String): Int {
        val plain = NameEditor.plain(name)
        val found = QUALITY_WORD.findAll(plain).map { m -> (1..4).first { m.groupValues[it].isNotEmpty() }.let { if (it == 4) 0 else 5 - it } }.toList()
        // "HD 4K" is 4K; "raw" is the broadcaster's own stream, Full HD at least.
        return maxOf(found.maxOrNull() ?: 1, if (withoutRaw(plain) != plain) 3 else 0)
    }

    private fun withoutRaw(plain: String) = if (plain.contains("WWE", ignoreCase = true)) plain else RAW.replace(plain, "")
}
