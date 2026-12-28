package app.dayiplayer.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class BalancedRowTest {
    @Test
    fun oneLineWhileTheyFit() {
        assertEquals(listOf(3), balancedLines(listOf(100, 100, 100), gap = 10, max = 320))
        assertEquals(emptyList<Int>(), balancedLines(emptyList(), gap = 10, max = 320))
    }

    @Test
    fun linesAreAboutEquallyLong() {
        // Filling line by line would give 5 and 1.
        assertEquals(listOf(3, 3), balancedLines(List(6) { 100 }, gap = 10, max = 540))
        assertEquals(listOf(4, 3), balancedLines(List(7) { 100 }, gap = 10, max = 650))
    }

    @Test
    fun aButtonWiderThanThePageHasItsOwnLine() {
        assertEquals(listOf(1, 1), balancedLines(listOf(400, 100), gap = 10, max = 300))
    }
}
