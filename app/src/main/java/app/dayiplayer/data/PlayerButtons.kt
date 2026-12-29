package app.dayiplayer.data

/**
 * In [AppSettings.optionCards]: the cards before it are the ones the viewer put in the live player's bar, the rest are
 * behind "More". Without it (nobody chose) the bar takes the first cards that apply.
 */
internal const val MORE_MARK = "option_more"

/** How many cards the viewer can put in the bar. */
internal const val BAR_LIMIT = 7

/** Cards that only show now and then: not counted in the bar shown before anything was chosen. */
private val OCCASIONAL_CARDS = setOf("option_speed", "option_this_game")

/** The live player's cards in the viewer's three places. */
data class PlayerButtons(val bar: List<String>, val more: List<String>, val hidden: List<String>) {
    fun toBar(tag: String, replace: String? = null): PlayerButtons = when {
        replace != null && replace in bar ->
            PlayerButtons(bar.filter { it != tag }.map { if (it == replace) tag else it }, listOf(replace) + (more - tag), hidden - tag)
        tag in bar -> copy(bar = listOf(tag) + (bar - tag))
        // Full: the last one makes room.
        bar.size >= BAR_LIMIT -> toBar(tag, bar.last())
        else -> PlayerButtons(bar + tag, more - tag, hidden - tag)
    }

    fun toMore(tag: String): PlayerButtons = PlayerButtons(bar - tag, (more - tag) + tag, hidden - tag)

    fun hide(tag: String): PlayerButtons = PlayerButtons(bar - tag, more - tag, (hidden - tag) + tag)

    /** [tag] put at [index] of the bar (0), "More" (1) or the hidden ones (2). A bar that gets too full loses its last. */
    fun place(tag: String, section: Int, index: Int): PlayerButtons {
        val lists = listOf(bar - tag, more - tag, hidden - tag).map { it.toMutableList() }
        lists[section].add(index.coerceIn(0, lists[section].size), tag)
        while (lists[0].size > BAR_LIMIT) lists[1].add(0, lists[0].removeAt(lists[0].indexOfLast { it != tag }))
        return PlayerButtons(lists[0], lists[1], lists[2])
    }

    /** [tag] and [other] change places; both in the same list. */
    fun swap(tag: String, other: String): PlayerButtons {
        fun List<String>.swapped() = map { if (it == tag) other else if (it == other) tag else it }
        return PlayerButtons(bar.swapped(), more.swapped(), hidden.swapped())
    }
}

/** The cards chosen for the bar, or null when nobody chose. */
internal fun AppSettings.chosenBar(): Set<String>? =
    if (MORE_MARK in optionCards) optionCards.takeWhile { it != MORE_MARK }.toSet() else null

/**
 * The three places as they are now. [shownBar] is what the player's bar holds at the moment, used when nobody chose yet;
 * without it, the usual first cards.
 */
internal fun AppSettings.playerButtons(shownBar: List<String>? = null): PlayerButtons {
    val order = optionCards.filter { it != MORE_MARK }
    val visible = order.filter { it !in hiddenOptionCards }
    val chosen = chosenBar()
    val inBar = when {
        chosen != null -> visible.filter { it in chosen }
        shownBar != null -> visible.filter { it in shownBar }.take(BAR_LIMIT)
        else -> visible.filter { it !in OCCASIONAL_CARDS }.take(BAR_LIMIT)
    }
    return PlayerButtons(inBar, visible - inBar.toSet(), order.filter { it in hiddenOptionCards })
}

/** These places saved. */
internal fun AppSettings.with(buttons: PlayerButtons): AppSettings = copy(
    optionCards = buttons.bar + MORE_MARK + buttons.more + buttons.hidden,
    hiddenOptionCards = buttons.hidden.toSet(),
)
