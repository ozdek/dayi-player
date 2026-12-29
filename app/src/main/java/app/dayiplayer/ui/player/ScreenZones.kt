package app.dayiplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.dayiplayer.data.InfoBarAlign
import app.dayiplayer.data.InfoBarPlace
import app.dayiplayer.data.InfoBarSize
import app.dayiplayer.ui.theme.Tokens

/** [content] at [size]: its words, pictures and spacing scale together. */
internal fun sizedContent(size: InfoBarSize, content: @Composable () -> Unit): @Composable () -> Unit = if (size == InfoBarSize.NORMAL) content else ({
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density * size.scale, density.fontScale)) { content() }
})

/** One side of a zone: its elements under each other; neighbours of one [group] (the details, the two names) share a row. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <E> ZoneColumn(items: List<Placed<E>>, align: InfoBarAlign, group: (E) -> Int?, modifier: Modifier = Modifier) {
    val rows = mutableListOf<MutableList<Placed<E>>>()
    items.forEach { item ->
        val key = group(item.first.element)
        if (key != null && rows.lastOrNull()?.last()?.let { group(it.first.element) } == key) rows.last() += item else rows += mutableListOf(item)
    }
    val side = when (align) {
        InfoBarAlign.LEFT -> Alignment.Start
        InfoBarAlign.MIDDLE -> Alignment.CenterHorizontally
        InfoBarAlign.RIGHT -> Alignment.End
    }
    Column(modifier, horizontalAlignment = side, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        rows.forEach { row ->
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp, side), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                row.forEach { (item, show) -> Box(Modifier.align(Alignment.CenterVertically)) { sizedContent(item.size, show)() } }
            }
        }
    }
}

/** The top of the screen's three zones, side by side; nothing when they are empty. */
@Composable
internal fun <E> TopZone(placed: List<Placed<E>>, group: (E) -> Int?, whole: E, modifier: Modifier = Modifier) {
    val here = placed.filter { it.first.place == InfoBarPlace.SCREEN }
    if (here.isEmpty()) return
    Box(modifier) {
        InfoLine(top = true) {
            InfoBarAlign.entries.forEach { align ->
                val side = here.filter { it.first.align == align }
                if (side.isNotEmpty()) {
                    Box(Modifier.layoutId(Slot(align, whole = side.any { it.first.element == whole }))) { ZoneColumn(side, align, group) }
                }
            }
        }
    }
}

/** The zone halfway down at the left or the right ([align]), on a dark backing as it is over the picture. */
@Composable
internal fun <E> SideZone(placed: List<Placed<E>>, align: InfoBarAlign, group: (E) -> Int?, modifier: Modifier = Modifier) {
    val here = placed.filter { it.first.place == InfoBarPlace.SIDES && it.first.align == align }
    if (here.isEmpty()) return
    Box(modifier.widthIn(max = 220.dp).background(Tokens.ScrimSoft, Tokens.SmallShape).padding(8.dp).testTag("zone_${align.name.lowercase()}")) {
        ZoneColumn(here, align, group)
    }
}

/**
 * Everything the layout puts on the screen apart from the bar, over the whole picture. [top]: how far down the top
 * zones start, under whatever stands in the corners already.
 */
@Composable
internal fun <E> ScreenZones(placed: List<Placed<E>>, group: (E) -> Int?, whole: E, top: Dp = 24.dp, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize()) {
        if (placed.any { it.first.place == InfoBarPlace.SCREEN }) {
            Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent))).padding(horizontal = Tokens.SafeMargin).padding(top = top, bottom = 16.dp)) {
                TopZone(placed, group, whole, Modifier.fillMaxWidth().testTag("zone_top"))
            }
        }
        // A little above the middle: the bar below takes more of the screen than the top does.
        SideZone(placed, InfoBarAlign.LEFT, group, Modifier.align(Alignment.CenterStart).padding(start = Tokens.SafeMargin, bottom = 72.dp))
        SideZone(placed, InfoBarAlign.RIGHT, group, Modifier.align(Alignment.CenterEnd).padding(end = Tokens.SafeMargin, bottom = 72.dp))
    }
}
