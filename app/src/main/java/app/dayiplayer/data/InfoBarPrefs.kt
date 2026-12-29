package app.dayiplayer.data

/** Something a player's bar can show, placed by the viewer: the live info bar's and the film player's. */
interface LayoutElement {
    /** Where it can go. */
    val places: List<InfoBarPlace>
}

/** Everything the info bar can show, each with its own place. Their order here is the order of the default bar. */
enum class InfoBarElement : LayoutElement {
    LOGO, PLAYLIST, GROUP, NUMBER, NAME, LIVE, RESOLUTION, FPS, VIDEO, AUDIO, LANGUAGES, SPEED, NOW, NEXT, CLOCK, TIME_LEFT, PROGRESS;

    /** The video and sound details: "Show video and sound details" turns them all off. */
    val isDetail get() = this in DETAILS
    /** "Show playlist and group name" turns these off. */
    val isSource get() = this == PLAYLIST || this == GROUP

    /** Where it can go: the progress bar is as wide as the bar, so it has no side columns. */
    override val places: List<InfoBarPlace>
        get() = InfoBarPlace.entries.filter { if (this == PROGRESS) !it.onScreen && it != InfoBarPlace.LEFT_EDGE && it != InfoBarPlace.RIGHT_EDGE else it != InfoBarPlace.TOP && it != InfoBarPlace.BOTTOM }

    companion object {
        private val DETAILS by lazy { listOf(RESOLUTION, FPS, VIDEO, AUDIO, LANGUAGES, SPEED) }
    }
}

/**
 * Where an element goes: somewhere on the screen apart from the bar, one of the bar's lines, a column beside all of them
 * (as the logo and the clock), or nowhere.
 */
enum class InfoBarPlace {
    /** The top of the screen: left, middle or right. */
    SCREEN,
    /** Halfway down the screen, at the left or the right: the middle stays with the picture. */
    SIDES,
    TOP, LEFT_EDGE, LINE1, LINE2, LINE3, LINE4, LINE5, LINE6, RIGHT_EDGE, BOTTOM, OFF;

    val isLine get() = this in LINE1..LINE6

    /** It has sides: left and right, and a middle where [aligns] has one. */
    val sided get() = isLine || onScreen

    /** Apart from the bar. */
    val onScreen get() = this == SCREEN || this == SIDES

    val aligns get() = when {
        this == SIDES -> listOf(InfoBarAlign.LEFT, InfoBarAlign.RIGHT)
        sided -> InfoBarAlign.entries
        else -> listOf(InfoBarAlign.LEFT)
    }
}

/** The side of its line. */
enum class InfoBarAlign { LEFT, MIDDLE, RIGHT }

/** The video and sound details that films and series show too. */
enum class InfoBarDetail(val element: InfoBarElement) {
    RESOLUTION(InfoBarElement.RESOLUTION), FPS(InfoBarElement.FPS), VIDEO(InfoBarElement.VIDEO), AUDIO(InfoBarElement.AUDIO)
}

/** How big an element is drawn. */
enum class InfoBarSize(val scale: Float) { SMALL(0.8f), NORMAL(1f), LARGE(1.3f) }

data class InfoBarItem<E>(val element: E, val place: InfoBarPlace, val align: InfoBarAlign = InfoBarAlign.LEFT, val size: InfoBarSize = InfoBarSize.NORMAL)

fun <E> List<InfoBarItem<E>>.item(element: E): InfoBarItem<E> = first { it.element == element }

/** [element] in [place]; it comes after what is there already. */
fun <E> List<InfoBarItem<E>>.moved(element: E, place: InfoBarPlace): List<InfoBarItem<E>> {
    val item = item(element)
    // The sides halfway down have no middle.
    val align = if (item.align == InfoBarAlign.MIDDLE && InfoBarAlign.MIDDLE !in place.aligns) InfoBarAlign.LEFT else item.align
    return if (item.place == place) this else this - item + item.copy(place = place, align = align)
}

fun <E> List<InfoBarItem<E>>.aligned(element: E, align: InfoBarAlign): List<InfoBarItem<E>> = map { if (it.element == element) it.copy(align = align) else it }

/** [element] one step before or after ([step] -1 or 1) its neighbour on the same side of the same place. */
fun <E> List<InfoBarItem<E>>.shifted(element: E, step: Int): List<InfoBarItem<E>> {
    val all = toMutableList()
    val item = item(element)
    val beside = all.filter { it.place == item.place && (!item.place.sided || it.align == item.align) }
    val other = beside.getOrNull(beside.indexOf(item) + step) ?: return this
    val a = all.indexOf(item)
    val b = all.indexOf(other)
    all[a] = other
    all[b] = item
    return all
}

/** The size is written only when it isn't the normal one; a build that doesn't know it reads the rest. */
private fun <E : Enum<E>> encode(items: List<InfoBarItem<E>>) = "items=" + items.joinToString(",") {
    "${it.element.name}:${it.place.name}:${it.align.name}" + if (it.size == InfoBarSize.NORMAL) "" else ":${it.size.name}"
}

/** What [encode] wrote; what this version doesn't know is left out. */
private fun <E> decodeItems(stored: String, elements: List<E>): List<InfoBarItem<E>> where E : Enum<E>, E : LayoutElement =
    stored.split(',').mapNotNull { text ->
        val words = text.split(':')
        val element = elements.firstOrNull { it.name == words[0] } ?: return@mapNotNull null
        val place = element.places.firstOrNull { it.name == words.getOrNull(1) } ?: return@mapNotNull null
        InfoBarItem(
            element, place, place.aligns.firstOrNull { it.name == words.getOrNull(2) } ?: InfoBarAlign.LEFT,
            InfoBarSize.entries.firstOrNull { it.name == words.getOrNull(3) } ?: InfoBarSize.NORMAL,
        )
    }

/** What [AppSettings.infoBar] holds, the info bar's layout: its own class for the same limit as [MenuSections]. */
data class InfoBarPrefs(
    /** "Show playlist and group name in the info bar". */
    val showSource: Boolean = false,
    /** Empty: the default places. */
    val items: List<InfoBarItem<InfoBarElement>> = emptyList(),
    /** The film and series player's layout; empty: the default places. */
    val vodItems: List<InfoBarItem<VodElement>> = emptyList(),
) {
    /** Every element once, in the viewer's order. */
    fun layout(): List<InfoBarItem<InfoBarElement>> = (items + DEFAULT).distinctBy { it.element }

    fun item(element: InfoBarElement) = layout().item(element)

    /** Something of the live bar is elsewhere on the screen. */
    val usesScreen get() = layout().any { it.place.onScreen }

    fun moved(element: InfoBarElement, place: InfoBarPlace) = copy(items = layout().moved(element, place))

    fun aligned(element: InfoBarElement, align: InfoBarAlign) = copy(items = layout().aligned(element, align))

    fun shifted(element: InfoBarElement, step: Int) = copy(items = layout().shifted(element, step))

    /** The same for films and series. */
    fun vodLayout(): List<InfoBarItem<VodElement>> = (vodItems + VodLayouts.DEFAULT).distinctBy { it.element }

    fun vodItem(element: VodElement) = vodLayout().item(element)

    /** The resolution, frame rate and codecs that show, in the viewer's order. */
    fun details(): List<InfoBarDetail> = layout().filter { it.place != InfoBarPlace.OFF }.mapNotNull { i -> InfoBarDetail.entries.firstOrNull { it.element == i.element } }

    /** The layout as one stored text; [showSource] has its own key. */
    fun encodeLayout(): String = encode(items)

    fun encodeVodLayout(): String = encode(vodItems)

    companion object {
        /** The bar as it has always looked: the logo left, the clock right, the details beside the name. */
        val DEFAULT: List<InfoBarItem<InfoBarElement>> = InfoBarElement.entries.map { e ->
            InfoBarItem(
                e,
                when (e) {
                    InfoBarElement.LOGO -> InfoBarPlace.LEFT_EDGE
                    InfoBarElement.PLAYLIST, InfoBarElement.GROUP -> InfoBarPlace.LINE1
                    InfoBarElement.NOW -> InfoBarPlace.LINE3
                    InfoBarElement.NEXT -> InfoBarPlace.LINE4
                    InfoBarElement.CLOCK, InfoBarElement.TIME_LEFT -> InfoBarPlace.RIGHT_EDGE
                    InfoBarElement.PROGRESS -> InfoBarPlace.BOTTOM
                    else -> InfoBarPlace.LINE2
                },
            )
        }

        /** A ready layout: what is on each line, on the left and on the right; the logo, clock and progress bar stay as by default. */
        private fun ready(vararg lines: Pair<List<InfoBarElement>, List<InfoBarElement>>): List<InfoBarItem<InfoBarElement>> {
            val placed = lines.flatMapIndexed { n, (left, right) ->
                val place = InfoBarPlace.entries[InfoBarPlace.LINE1.ordinal + n]
                left.map { InfoBarItem(it, place) } + right.map { InfoBarItem(it, place, InfoBarAlign.RIGHT) }
            }
            return placed + DEFAULT.filter { d -> placed.none { it.element == d.element } }
        }

        private val TITLE = listOf(InfoBarElement.NUMBER, InfoBarElement.NAME, InfoBarElement.LIVE)
        private val ABOUT = listOf(
            InfoBarElement.PLAYLIST, InfoBarElement.GROUP, InfoBarElement.RESOLUTION, InfoBarElement.FPS,
            InfoBarElement.VIDEO, InfoBarElement.AUDIO, InfoBarElement.LANGUAGES, InfoBarElement.SPEED,
        )
        val TWO_LINES: List<InfoBarItem<InfoBarElement>> by lazy { ready(TITLE to ABOUT, listOf(InfoBarElement.NOW) to listOf(InfoBarElement.NEXT)) }
        val THREE_LINES: List<InfoBarItem<InfoBarElement>> by lazy { ready(TITLE to emptyList(), ABOUT to emptyList(), listOf(InfoBarElement.NOW) to listOf(InfoBarElement.NEXT)) }

        fun decode(layout: String?, showSource: Boolean, vod: String? = null): InfoBarPrefs {
            val vodItems = vod?.substringAfter("items=", "")?.let { decodeItems(it, VodElement.entries) }.orEmpty()
            val parts = layout.orEmpty().split(';').associate { it.substringBefore('=') to it.substringAfter('=', "") }
            val stored = parts["items"] ?: return InfoBarPrefs(showSource, if (layout.isNullOrEmpty()) emptyList() else fromRows(parts), vodItems)
            return InfoBarPrefs(showSource, decodeItems(stored, InfoBarElement.entries), vodItems)
        }

        /** 0.9.85.1 stored an order of five fixed lines and a place for a few things: the same bar, element by element. */
        private fun fromRows(parts: Map<String, String>): List<InfoBarItem<InfoBarElement>> {
            fun names(key: String) = parts[key].orEmpty().split(',')
            val rows = (names("order") + listOf("SOURCE", "NAME", "DETAILS", "NOW", "NEXT")).filter { it in listOf("SOURCE", "NAME", "DETAILS", "NOW", "NEXT") }.distinct()
            val detailsByName = parts["details"] != "LINE"
            val details = (names("detailOrder").mapNotNull { n -> InfoBarDetail.entries.firstOrNull { it.name == n }?.element } +
                InfoBarDetail.entries.map { it.element } + InfoBarElement.LANGUAGES + InfoBarElement.SPEED).distinct()
            val logoRight = parts["logo"] == "RIGHT"
            // The words leaned towards the logo.
            val align = if (logoRight) InfoBarAlign.RIGHT else InfoBarAlign.LEFT
            val clock = when (parts["clock"]) { "LEFT" -> InfoBarPlace.LEFT_EDGE; "OFF" -> InfoBarPlace.OFF; else -> InfoBarPlace.RIGHT_EDGE }
            // "Under the clock" without a clock was beside the name.
            val liveByName = parts["live"] != "OFF" && (parts["live"] != "CLOCK" || clock == InfoBarPlace.OFF)
            val number = parts["number"]
            val items = mutableListOf<InfoBarItem<InfoBarElement>>()
            fun add(element: InfoBarElement, place: InfoBarPlace) = items.add(InfoBarItem(element, place, if (place.isLine) align else InfoBarAlign.LEFT))
            var line = InfoBarPlace.LINE1.ordinal
            rows.filter { it != "DETAILS" || !detailsByName }.forEach { row ->
                val place = InfoBarPlace.entries[line++]
                when (row) {
                    "SOURCE" -> { add(InfoBarElement.PLAYLIST, place); add(InfoBarElement.GROUP, place) }
                    "NAME" -> {
                        if (number != "AFTER" && number != "OFF") add(InfoBarElement.NUMBER, place)
                        add(InfoBarElement.NAME, place)
                        if (number == "AFTER") add(InfoBarElement.NUMBER, place)
                        if (liveByName) add(InfoBarElement.LIVE, place)
                        if (detailsByName) details.forEach { add(it, place) }
                    }
                    "DETAILS" -> details.forEach { add(it, place) }
                    "NOW" -> add(InfoBarElement.NOW, place)
                    "NEXT" -> add(InfoBarElement.NEXT, place)
                }
            }
            if (number == "OFF") add(InfoBarElement.NUMBER, InfoBarPlace.OFF)
            add(InfoBarElement.LOGO, when { logoRight -> InfoBarPlace.RIGHT_EDGE; parts["logo"] == "OFF" -> InfoBarPlace.OFF; else -> InfoBarPlace.LEFT_EDGE })
            add(InfoBarElement.CLOCK, clock)
            add(InfoBarElement.TIME_LEFT, clock)
            if (parts["live"] == "OFF") add(InfoBarElement.LIVE, InfoBarPlace.OFF) else if (!liveByName) add(InfoBarElement.LIVE, clock)
            add(InfoBarElement.PROGRESS, when (parts["progress"]) { "TOP" -> InfoBarPlace.TOP; "OFF" -> InfoBarPlace.OFF; else -> InfoBarPlace.BOTTOM })
            return items
        }
    }
}
