package app.dayiplayer.ui.search

import app.dayiplayer.data.GameDetails
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf

/*
 * A game's words in the app's language. ESPN writes them in English (a few other languages only), so what comes from a
 * fixed list is translated here, and anything not on it is shown as ESPN gives it.
 */

/** A moment as its name and what happened. Football's are worded from who did what; other sports keep ESPN's sentence. */
internal fun momentWords(m: GameDetails.Moment): Pair<String, String> {
    val name = when (m.type) {
        "goal", "goal---volley" -> t("Goal")
        "goal---header" -> t("Header goal")
        "goal---free-kick" -> t("Free-kick goal")
        "penalty---scored" -> t("Penalty goal")
        "own-goal" -> t("Own goal")
        "yellow-card" -> t("Yellow card")
        "red-card" -> t("Red card")
        "substitution" -> t("Substitution")
        "penalty---saved" -> t("Penalty saved")
        "penalty---missed" -> t("Penalty missed")
        "var---red-card-upgrade" -> t("VAR: card changed")
        else -> return t(m.kind) to m.text
    }
    val first = m.players.firstOrNull() ?: return name to m.text
    val second = m.players.getOrNull(1)
    val who = m.team?.let { "$first ($it)" } ?: first
    val what = when {
        m.type == "substitution" -> listOfNotNull(tf("In: %s", first), second?.let { tf("Out: %s", it) }, m.team).joinToString("  ·  ")
        // The feed's team is the side that gets the goal, not the player's.
        m.type == "own-goal" -> listOfNotNull(first, m.team?.let { tf("Goal for %s", it) }).joinToString("  ·  ")
        m.type.startsWith("goal") && second != null -> who + "  ·  " + tf("Assist: %s", second)
        else -> who
    }
    return name to what
}

/** How a game stands as the feed writes it ("34'", "FT"): the fixed words translated. */
internal fun statusWords(status: String): String = when (status) {
    "FT" -> t("FT")
    "HT", "Halftime" -> t("HT")
    "AET" -> t("AET")
    "FT-Pens" -> t("Pens")
    "Final" -> t("Final")
    "Postponed" -> t("Postponed")
    "Canceled" -> t("Cancelled")
    "Abandoned" -> t("Abandoned")
    "Suspended" -> t("Suspended")
    "Delayed" -> t("Delayed")
    else -> status
}

/** "Adam Fantilli (Day-To-Day)", the status translated. */
internal fun injuredWords(p: GameDetails.Injured): String {
    val status = when (p.status) {
        null -> return p.name
        "Day-To-Day" -> t("Day-to-day")
        "Out" -> t("Out")
        "Questionable" -> t("Questionable")
        "Doubtful" -> t("Doubtful")
        "Injured Reserve" -> t("Injured reserve")
        else -> p.status
    }
    return "${p.name} ($status)"
}

/** A side's last results ("W D L") in the letters the standings use. */
internal fun formWords(form: String): String = form.split(" ").joinToString(" ") {
    when (it) {
        "W" -> t("W")
        "D" -> t("D")
        "L" -> t("L")
        else -> it
    }
}
