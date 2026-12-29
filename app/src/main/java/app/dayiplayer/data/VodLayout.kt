package app.dayiplayer.data

/**
 * Everything the film and series player can show around the picture, each with its own place (as [InfoBarElement] for
 * live TV). Their order here is the order of the default layout.
 */
enum class VodElement : LayoutElement {
    POSTER, PLAYLIST, GROUP, CLOCK, TITLE, EPISODE, EPISODE_NAME, INFO, ENDS_AT, TIME_LEFT,
    RESOLUTION, FPS, VIDEO, AUDIO, LANGUAGES, SPEED, NEXT_EPISODE, PROGRESS;

    /** The video and sound details: "Show video and sound details" turns them all off. */
    val isDetail get() = this >= RESOLUTION && this <= SPEED

    override val places: List<InfoBarPlace>
        get() = when (this) {
            POSTER -> listOf(InfoBarPlace.SCREEN, InfoBarPlace.SIDES, InfoBarPlace.LEFT_EDGE, InfoBarPlace.RIGHT_EDGE, InfoBarPlace.OFF)
            // As wide as its lines: above them, under one of them or under them all.
            PROGRESS -> InfoBarPlace.entries - listOf(InfoBarPlace.SCREEN, InfoBarPlace.SIDES, InfoBarPlace.LEFT_EDGE, InfoBarPlace.RIGHT_EDGE).toSet()
            else -> InfoBarPlace.entries - listOf(InfoBarPlace.TOP, InfoBarPlace.BOTTOM)
        }
}

/** The film player's ready layouts. */
object VodLayouts {
    private class Builder {
        val items = mutableListOf<InfoBarItem<VodElement>>()
        fun put(place: InfoBarPlace, left: List<VodElement> = emptyList(), right: List<VodElement> = emptyList()) {
            left.forEach { items += InfoBarItem(it, place) }
            right.forEach { items += InfoBarItem(it, place, InfoBarAlign.RIGHT) }
        }
    }

    /** What [build] doesn't place is off. */
    private fun layout(build: Builder.() -> Unit): List<InfoBarItem<VodElement>> {
        val placed = Builder().apply(build).items
        return placed + VodElement.entries.filter { e -> placed.none { it.element == e } }.map { InfoBarItem(it, InfoBarPlace.OFF) }
    }

    private val SOURCE = listOf(VodElement.PLAYLIST, VodElement.GROUP)
    private val NAME = listOf(VodElement.TITLE, VodElement.EPISODE, VodElement.EPISODE_NAME)
    private val DETAILS = listOf(VodElement.RESOLUTION, VodElement.FPS, VodElement.VIDEO, VodElement.AUDIO)

    /** Where it comes from and the clock at the top of the screen; the details and the next episode right above the progress bar. */
    val DEFAULT = layout {
        put(InfoBarPlace.SCREEN, SOURCE, listOf(VodElement.CLOCK))
        put(InfoBarPlace.LINE1, NAME, listOf(VodElement.ENDS_AT))
        put(InfoBarPlace.LINE2, DETAILS, listOf(VodElement.NEXT_EPISODE))
        put(InfoBarPlace.BOTTOM, listOf(VodElement.PROGRESS))
    }

    /** The player as it was before this: the name and the details at the top of the screen, the progress bar below. */
    val CLASSIC = layout {
        put(InfoBarPlace.SCREEN, listOf(VodElement.TITLE), DETAILS + VodElement.LANGUAGES + VodElement.SPEED)
        put(InfoBarPlace.BOTTOM, listOf(VodElement.PROGRESS))
    }

    /** Nothing at the top of the screen. */
    val ALL_BELOW = layout {
        put(InfoBarPlace.LINE1, NAME, listOf(VodElement.CLOCK))
        put(InfoBarPlace.LINE2, SOURCE, listOf(VodElement.ENDS_AT))
        put(InfoBarPlace.LINE3, DETAILS, listOf(VodElement.NEXT_EPISODE))
        put(InfoBarPlace.BOTTOM, listOf(VodElement.PROGRESS))
    }

    /** With the poster; the source, the details and the next episode under the progress bar. */
    val POSTER = layout {
        put(InfoBarPlace.LEFT_EDGE, listOf(VodElement.POSTER))
        put(InfoBarPlace.LINE1, listOf(VodElement.TITLE), listOf(VodElement.CLOCK))
        put(InfoBarPlace.LINE2, listOf(VodElement.EPISODE, VodElement.EPISODE_NAME), listOf(VodElement.ENDS_AT))
        put(InfoBarPlace.LINE2, listOf(VodElement.PROGRESS))
        put(InfoBarPlace.LINE3, SOURCE + DETAILS, listOf(VodElement.NEXT_EPISODE))
    }

    /** The name, when it ends and the progress bar. */
    val SIMPLE = layout {
        put(InfoBarPlace.LINE1, listOf(VodElement.TITLE, VodElement.EPISODE), listOf(VodElement.ENDS_AT))
        put(InfoBarPlace.BOTTOM, listOf(VodElement.PROGRESS))
    }
}
