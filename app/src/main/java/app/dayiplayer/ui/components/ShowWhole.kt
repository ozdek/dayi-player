package app.dayiplayer.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.relocation.BringIntoViewModifierNode
import androidx.compose.ui.relocation.bringIntoView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize

/**
 * A list scrolls to show all of this, and [above] over it, when something inside it takes the focus: not only as far as
 * what took it. Scrolling on the focus instead loses to the list's own scroll to the focused button, which starts later.
 */
fun Modifier.showWhole(above: Dp): Modifier = this then ShowWholeElement(above)

private data class ShowWholeElement(val above: Dp) : ModifierNodeElement<ShowWholeNode>() {
    override fun create() = ShowWholeNode(above)

    override fun update(node: ShowWholeNode) {
        node.above = above
    }
}

private class ShowWholeNode(var above: Dp) : Modifier.Node(), BringIntoViewModifierNode, LayoutAwareModifierNode, CompositionLocalConsumerModifierNode {
    private var size = IntSize.Zero

    override fun onRemeasured(size: IntSize) {
        this.size = size
    }

    override suspend fun bringIntoView(childCoordinates: LayoutCoordinates, boundsProvider: () -> Rect?) {
        val over = with(currentValueOf(LocalDensity)) { above.toPx() }
        bringIntoView { size.toSize().let { Rect(0f, -over, it.width, it.height) } }
    }
}
