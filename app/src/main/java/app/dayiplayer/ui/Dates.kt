package app.dayiplayer.ui

import android.content.Context
import android.text.format.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Android's own formatters follow the device's language; these follow the one chosen in the app.

/** Android's pattern for [skeleton], without the letters java.text does not know everywhere (lone weekday, day periods). */
private fun pattern(locale: Locale, skeleton: String): String =
    DateFormat.getBestDateTimePattern(locale, skeleton).replace(Regex("'[^']*'|c|b|B")) {
        when (it.value) { "c" -> "E"; "b", "B" -> "a"; else -> it.value }
    }

/** [ms] with the fields of [skeleton] ("EEEdMMM"), in the order the app's language writes them. */
fun formatDate(skeleton: String, ms: Long): String {
    val locale = I18n.locale
    return SimpleDateFormat(pattern(locale, skeleton), locale).format(Date(ms))
}

/** "29 Dec 2026". */
fun mediumDate(ms: Long): String = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, I18n.locale).format(Date(ms))

/** Wall-clock formatter, 12 or 24 hours as the device is set. */
fun timeFormat(context: Context): java.text.DateFormat {
    val locale = I18n.locale
    return SimpleDateFormat(pattern(locale, if (DateFormat.is24HourFormat(context)) "Hm" else "hm"), locale)
}

fun clockTime(context: Context, ms: Long): String = timeFormat(context).format(Date(ms))

fun dateAndTime(context: Context, ms: Long): String = mediumDate(ms) + " " + clockTime(context, ms)
