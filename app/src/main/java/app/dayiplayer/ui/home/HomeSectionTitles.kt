package app.dayiplayer.ui.home

import app.dayiplayer.data.HomeSections
import app.dayiplayer.ui.t

/** A home page section's name, on the page and in Settings. */
internal fun sectionTitle(sections: HomeSections, id: String): String = when (id) {
    HomeSections.BANNER -> t("Banner")
    HomeSections.CONTINUE -> t("Continue watching")
    HomeSections.FAVORITES -> t("Favorites on now")
    HomeSections.NEW_FILMS -> t("Newly added films")
    HomeSections.NEW_SERIES -> t("Newly added series")
    HomeSections.RECENT -> t("Watched last")
    HomeSections.SPORTS -> t("Sports on now")
    HomeSections.SOON -> t("Starting soon")
    HomeSections.TONIGHT -> t("Tonight")
    HomeSections.TRENDING -> t("Trending today")
    HomeSections.NOW_PLAYING -> t("Films in cinemas")
    HomeSections.POPULAR_FILMS -> t("Popular films")
    HomeSections.POPULAR_SERIES -> t("Popular series")
    HomeSections.TOP_FILMS -> t("Top rated films")
    HomeSections.TOP_SERIES -> t("Top rated series")
    HomeSections.ON_AIR -> t("Series on air now")
    HomeSections.SIMKL_FILMS -> t("Simkl watchlist: films")
    HomeSections.SIMKL_SERIES -> t("Simkl watchlist: series")
    HomeSections.SIMKL_TRENDING_FILMS -> t("Trending films on Simkl")
    HomeSections.SIMKL_TRENDING_SERIES -> t("Trending series on Simkl")
    HomeSections.SIMKL_TRENDING_ANIME -> t("Trending anime on Simkl")
    else -> sections.list(id)?.name.orEmpty()
}
