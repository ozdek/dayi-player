package app.dayiplayer.data

/**
 * Turkish-friendly text search: "teskilat" finds "Teşkilat", "kirmizi" finds "Kırmızı", and the other way round. I/ı/İ/i, S/ş,
 * C/ç, G/ğ, O/ö and U/ü count as the same letter, in any case.
 */
object SearchText {
    private val TURKISH = mapOf('ı' to 'i', 'İ' to 'i', 'I' to 'i', 'ş' to 's', 'Ş' to 's', 'ç' to 'c', 'Ç' to 'c', 'ğ' to 'g', 'Ğ' to 'g', 'ö' to 'o', 'Ö' to 'o', 'ü' to 'u', 'Ü' to 'u')

    /** The letters that stand for [base] (a lower-case ASCII letter) in Turkish and English spelling. */
    private val VARIANTS = mapOf(
        'i' to "iIıİ", 's' to "sSşŞ", 'c' to "cCçÇ", 'g' to "gGğĞ", 'o' to "oOöÖ", 'u' to "uUüÜ",
    )

    /** [s] with Turkish letters turned to plain ones and lower-cased: the same for any spelling of a name. */
    fun fold(s: String): String = buildString(s.length) {
        for (ch in s) append(TURKISH[ch] ?: ch.lowercaseChar())
    }

    /** Whether [name] has [query] in it, ignoring case and Turkish accents; every name matches an empty query. */
    fun contains(name: String, query: String): Boolean = fold(name).contains(fold(query.trim()))

    /**
     * A SQLite GLOB pattern that finds names with [text] anywhere in them, ignoring case and Turkish accents (LIKE folds the
     * case of ASCII letters only); "" for blank text.
     */
    fun glob(text: String): String {
        val t = text.trim()
        if (t.isEmpty()) return ""
        return buildString {
            append('*')
            for (ch in t) {
                val base = TURKISH[ch] ?: ch.lowercaseChar()
                val set = VARIANTS[base]
                when {
                    set != null -> append('[').append(set).append(']')
                    ch == '*' || ch == '?' || ch == '[' -> append('[').append(ch).append(']')
                    ch.isLetter() && ch.uppercaseChar() != ch.lowercaseChar() -> append('[').append(ch.lowercaseChar()).append(ch.uppercaseChar()).append(']')
                    else -> append(ch)
                }
            }
            append('*')
        }
    }
}
