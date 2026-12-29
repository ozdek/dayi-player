package app.dayiplayer.data

/** One place of the screen that takes elements: a [place] and, where it has sides, one of them. */
data class LayoutSpot(val place: InfoBarPlace, val align: InfoBarAlign = InfoBarAlign.LEFT)

val InfoBarItem<*>.spot get() = LayoutSpot(place, if (place.sided) align else InfoBarAlign.LEFT)

/** Its elements stand under each other; elsewhere they are beside each other. */
val InfoBarPlace.stacked get() = onScreen || this == InfoBarPlace.LEFT_EDGE || this == InfoBarPlace.RIGHT_EDGE

/** [element] in [spot], before [before] or after what is there already. */
fun <E> List<InfoBarItem<E>>.put(element: E, spot: LayoutSpot, before: E? = null): List<InfoBarItem<E>> {
    val item = item(element).copy(place = spot.place, align = spot.align)
    val rest = filter { it.element != element }
    val at = rest.indexOfFirst { it.element == before }
    return if (at < 0) rest + item else rest.subList(0, at) + item + rest.subList(at, rest.size)
}

fun <E> List<InfoBarItem<E>>.sized(element: E, size: InfoBarSize): List<InfoBarItem<E>> = map { if (it.element == element) it.copy(size = size) else it }

/** An arrow of the remote. */
enum class LayoutStep { LEFT, RIGHT, UP, DOWN }

/** The lines the editor shows: those in use and an empty one to move to. */
fun <E> List<InfoBarItem<E>>.lineCount(): Int =
    (filter { it.place.isLine }.maxOfOrNull { it.place.ordinal - InfoBarPlace.LINE1.ordinal + 1 } ?: 0).plus(1).coerceAtMost(6)

/** Where a spot is across the screen: -1 and 2 are the columns beside the lines. */
private val LayoutSpot.across get() = when (place) {
    InfoBarPlace.LEFT_EDGE -> -1f
    InfoBarPlace.RIGHT_EDGE -> 2f
    InfoBarPlace.TOP, InfoBarPlace.BOTTOM, InfoBarPlace.OFF -> 0.5f
    else -> align.ordinal / 2f
}

/** The screen from top to bottom, with [lines] lines. */
private fun rows(lines: Int): List<List<LayoutSpot>> {
    fun row(place: InfoBarPlace) = place.aligns.map { LayoutSpot(place, it) }
    return listOf(row(InfoBarPlace.SCREEN), row(InfoBarPlace.SIDES), row(InfoBarPlace.TOP)) +
        InfoBarPlace.entries.filter { it.isLine }.take(lines).map(::row) +
        listOf(row(InfoBarPlace.BOTTOM), row(InfoBarPlace.OFF))
}

/**
 * Where [element] goes with one arrow of the remote: past its neighbour in the same spot, else to the next spot that way
 * which takes it ([places]). The spot, and what it goes before there (null: at the end). Null: nothing that way.
 */
fun <E> List<InfoBarItem<E>>.stepped(element: E, step: LayoutStep, places: List<InfoBarPlace>, lines: Int = lineCount()): Pair<LayoutSpot, E?>? {
    val spot = item(element).spot
    val beside = filter { it.spot == spot }.map { it.element }
    val at = beside.indexOf(element)
    val vertical = step == LayoutStep.UP || step == LayoutStep.DOWN
    val back = step == LayoutStep.UP || step == LayoutStep.LEFT
    if (vertical == spot.place.stacked) {
        if (back && at > 0) return spot to beside[at - 1]
        if (!back && at < beside.lastIndex) return spot to beside.getOrNull(at + 2)
    }
    val rows = rows(lines)
    val edge = spot.place == InfoBarPlace.LEFT_EDGE || spot.place == InfoBarPlace.RIGHT_EDGE
    val firstLine = 3
    val lastLine = firstLine + lines - 1
    val row = rows.indexOfFirst { spot in it }
    val next = if (!vertical) {
        // The columns beside the lines are at the ends of every line.
        val along = when {
            edge -> listOf(LayoutSpot(InfoBarPlace.LEFT_EDGE)) + rows[firstLine] + LayoutSpot(InfoBarPlace.RIGHT_EDGE)
            row in firstLine..lastLine -> listOf(LayoutSpot(InfoBarPlace.LEFT_EDGE)) + rows[row] + LayoutSpot(InfoBarPlace.RIGHT_EDGE)
            else -> rows.getOrElse(row) { emptyList() }
        }.filter { it == spot || it.place in places }
        along.getOrNull(along.indexOf(spot) + if (back) -1 else 1)
    } else {
        val from = if (!edge) row else if (back) firstLine else lastLine
        val onward = if (back) (from - 1 downTo 0) else (from + 1..rows.lastIndex)
        onward.firstNotNullOfOrNull { r -> rows[r].filter { it.place in places }.minByOrNull { kotlin.math.abs(it.across - spot.across) } }
    } ?: return null
    // Coming from above or the left it goes first, from below or the right last.
    return next to if (back) null else firstOrNull { it.spot == next && it.element != element }?.element
}

/** The live bar's element that says the same as the film player's. */
private val TWINS = listOf(
    InfoBarElement.LOGO to VodElement.POSTER, InfoBarElement.PLAYLIST to VodElement.PLAYLIST, InfoBarElement.GROUP to VodElement.GROUP,
    InfoBarElement.NUMBER to VodElement.EPISODE, InfoBarElement.NAME to VodElement.TITLE, InfoBarElement.LIVE to VodElement.ENDS_AT,
    InfoBarElement.RESOLUTION to VodElement.RESOLUTION, InfoBarElement.FPS to VodElement.FPS, InfoBarElement.VIDEO to VodElement.VIDEO,
    InfoBarElement.AUDIO to VodElement.AUDIO, InfoBarElement.LANGUAGES to VodElement.LANGUAGES, InfoBarElement.SPEED to VodElement.SPEED,
    InfoBarElement.NOW to VodElement.EPISODE_NAME, InfoBarElement.NEXT to VodElement.NEXT_EPISODE, InfoBarElement.CLOCK to VodElement.CLOCK,
    InfoBarElement.TIME_LEFT to VodElement.TIME_LEFT, InfoBarElement.PROGRESS to VodElement.PROGRESS,
)

/** Each of [to] where its twin in [from] is, in the same order and size; what has no twin, or can't go there, stays. */
private fun <F, T : LayoutElement> copied(from: List<InfoBarItem<F>>, to: List<InfoBarItem<T>>, twins: Map<F, T>): List<InfoBarItem<T>> =
    from.fold(to) { list, item ->
        val twin = twins[item.element]
        if (twin == null || item.place !in twin.places) list else list.put(twin, item.spot).sized(twin, item.size)
    }

/** The film player laid out as the live bar. */
fun InfoBarPrefs.filmsAsLive() = copy(vodItems = copied(layout(), vodLayout(), TWINS.toMap()))

/** The live bar laid out as the film player. */
fun InfoBarPrefs.liveAsFilms() = copy(items = copied(vodLayout(), layout(), TWINS.associate { it.second to it.first }))
