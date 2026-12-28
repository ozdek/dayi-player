package app.dayiplayer.data

/** The rows of the info bar's middle, in their default order; [DETAILS] is a row only with [DetailsPlace.LINE]. */
enum class InfoBarLine { SOURCE, NAME, DETAILS, NOW, NEXT }

enum class SidePlace { LEFT, RIGHT, OFF }
enum class NumberPlace { BEFORE, AFTER, OFF }
enum class LivePlace { NAME, CLOCK, OFF }
/** Where the video and sound details go; "off" is [AppSettings.showStreamBadges]. */
enum class DetailsPlace { NAME, LINE }
enum class ProgressPlace { BOTTOM, TOP, OFF }
/** The video and sound details, in their default order. */
enum class InfoBarDetail { RESOLUTION, FPS, VIDEO, AUDIO }

/** What [AppSettings.infoBar] holds, the info bar's layout: its own class for the same limit as [MenuSections]. */
data class InfoBarPrefs(
    /** "Show playlist and group name in the info bar". */
    val showSource: Boolean = false,
    /** Empty: the default order. */
    val order: List<InfoBarLine> = emptyList(),
    val logo: SidePlace = SidePlace.LEFT,
    /** The clock and what is left of the programme. */
    val clock: SidePlace = SidePlace.RIGHT,
    val number: NumberPlace = NumberPlace.BEFORE,
    val live: LivePlace = LivePlace.NAME,
    val details: DetailsPlace = DetailsPlace.NAME,
    val progress: ProgressPlace = ProgressPlace.BOTTOM,
    /** Empty: the default order. */
    val detailOrder: List<InfoBarDetail> = emptyList(),
) {
    /** Every row once, in the viewer's order. */
    fun lines(): List<InfoBarLine> = (order + InfoBarLine.entries).distinct()

    /** Every detail once, in the viewer's order. */
    fun details(): List<InfoBarDetail> = (detailOrder + InfoBarDetail.entries).distinct()

    /** The layout as one stored text; [showSource] has its own key. */
    fun encodeLayout(): String = listOf(
        "order=${order.joinToString(",") { it.name }}",
        "logo=${logo.name}", "clock=${clock.name}", "number=${number.name}",
        "live=${live.name}", "details=${details.name}", "progress=${progress.name}",
        "detailOrder=${detailOrder.joinToString(",") { it.name }}",
    ).joinToString(";")

    companion object {
        fun decode(layout: String?, showSource: Boolean): InfoBarPrefs {
            val parts = layout.orEmpty().split(';').associate { it.substringBefore('=') to it.substringAfter('=', "") }
            val d = InfoBarPrefs()
            return InfoBarPrefs(
                showSource = showSource,
                order = parts["order"].orEmpty().split(',').mapNotNull { n -> InfoBarLine.entries.firstOrNull { it.name == n } },
                logo = SidePlace.entries.firstOrNull { it.name == parts["logo"] } ?: d.logo,
                clock = SidePlace.entries.firstOrNull { it.name == parts["clock"] } ?: d.clock,
                number = NumberPlace.entries.firstOrNull { it.name == parts["number"] } ?: d.number,
                live = LivePlace.entries.firstOrNull { it.name == parts["live"] } ?: d.live,
                details = DetailsPlace.entries.firstOrNull { it.name == parts["details"] } ?: d.details,
                progress = ProgressPlace.entries.firstOrNull { it.name == parts["progress"] } ?: d.progress,
                detailOrder = parts["detailOrder"].orEmpty().split(',').mapNotNull { n -> InfoBarDetail.entries.firstOrNull { it.name == n } },
            )
        }
    }
}
