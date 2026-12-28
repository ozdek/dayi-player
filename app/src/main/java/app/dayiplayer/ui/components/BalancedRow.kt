package app.dayiplayer.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp

/**
 * Buttons that are all on the screen: side by side while they fit, otherwise on as few lines as they need, the lines
 * about equally long (not a full first line and the rest under it).
 */
@Composable
fun BalancedRow(spacing: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val gap = spacing.roundToPx()
        val items = measurables.map { it.measure(Constraints(maxWidth = constraints.maxWidth)) }
        val lines = balancedLines(items.map { it.width }, gap, constraints.maxWidth)
        var next = 0
        val rows = lines.map { count -> items.subList(next, next + count).also { next += count } }
        val width = rows.maxOfOrNull { row -> row.sumOf { it.width } + gap * (row.size - 1) } ?: 0
        val height = rows.sumOf { row -> row.maxOf { it.height } } + gap * (rows.size - 1).coerceAtLeast(0)
        layout(width.coerceIn(constraints.minWidth, constraints.maxWidth), height) {
            var y = 0
            rows.forEach { row ->
                var x = 0
                row.forEach { item -> item.placeRelative(x, y); x += item.width + gap }
                y += row.maxOf { it.height } + gap
            }
        }
    }
}

/** How many of [widths], in order, go on each line: the fewest lines [max] allows, then the narrowest that keeps to that many. */
internal fun balancedLines(widths: List<Int>, gap: Int, max: Int): List<Int> {
    if (widths.isEmpty()) return emptyList()
    fun fill(limit: Int): List<Int> {
        val lines = mutableListOf<Int>()
        var used = 0
        var count = 0
        for (w in widths) {
            if (count > 0 && used + gap + w > limit) {
                lines += count
                count = 0
            }
            used = if (count == 0) w else used + gap + w
            count++
        }
        return lines + count
    }
    val fewest = fill(max).size
    var low = widths.max().coerceAtMost(max)
    var high = max
    while (low < high) {
        val middle = low + (high - low) / 2
        if (fill(middle).size <= fewest) high = middle else low = middle + 1
    }
    return fill(low)
}
