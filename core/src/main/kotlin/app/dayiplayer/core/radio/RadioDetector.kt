package app.dayiplayer.core.radio

import java.text.Normalizer

/**
 * Tells radio stations from TV channels in a playlist. Playlists have no standard flag, so this goes by
 * the group title, the channel name and the stream link. Cheap and conservative: a TV channel named
 * "Radio Tower Mystery" is rare, a "Radyo" group full of stations is the usual case.
 */
object RadioDetector {
    private val MARKS = Regex("\\p{Mn}+")
    private val WORD = Regex("(^|[^a-z0-9])(radio|radyo|radios|radyolar|fm|radiot|rádio|radija)([^a-z0-9]|$)")
    private val DIGITS_FM = Regex("\\b\\d{2,3}[.,]\\d\\s?fm\\b|\\bfm\\s?\\d{2,3}([.,]\\d)?\\b")
    private val AUDIO_EXT = Regex("\\.(mp3|aac|aacp|ogg|oga|opus|flac|m4a)(\\?|#|$)")
    private val AUDIO_PATH = Regex("/(radio|radyo|icecast|shoutcast|listen)/|;stream\\.(mp3|nsv)|/stream\\.(mp3|aac)")

    private fun fold(s: String): String =
        Normalizer.normalize(s.lowercase().replace('ı', 'i'), Normalizer.Form.NFD).replace(MARKS, "")

    fun isRadio(name: String?, group: String?, streamUrl: String?): Boolean {
        val g = group?.let(::fold).orEmpty()
        val n = name?.let(::fold).orEmpty()
        val u = streamUrl?.lowercase().orEmpty()
        if (g.isNotEmpty() && WORD.containsMatchIn(g)) return true
        if (n.isNotEmpty() && (WORD.containsMatchIn(n) || DIGITS_FM.containsMatchIn(n))) return true
        if (u.isNotEmpty() && (AUDIO_EXT.containsMatchIn(u) || AUDIO_PATH.containsMatchIn(u))) return true
        return false
    }
}
