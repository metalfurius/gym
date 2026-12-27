package es.codeoverdose.gym

import es.codeoverdose.gym.ui.nativeNavigationWidths
import org.junit.Assert.*
import org.junit.Test

class NavigationWidthTest {
    @Test fun `compact slots preserve measured words targets and every spare pixel`() {
        val widths=nativeNavigationWidths(listOf(31,57,66,70,58),320,48)
        assertEquals(listOf(53,61,70,74,62),widths)
        assertEquals(320,widths.sum())
        assertTrue(widths.all{it>=48})
    }
    @Test fun `small spare margin does not discard an otherwise complete fit`() {
        val widths=nativeNavigationWidths(listOf(31,57,66,70,58),300,48)
        assertEquals(listOf(49,57,66,70,58),widths)
        assertEquals(300,widths.sum())
    }
    @Test fun `unfittable large text receives honest wrapping widths not smaller font`() {
        assertEquals(List(5){64},nativeNavigationWidths(listOf(91,167,176,190,178),320,48))
    }
    @Test fun `exceptionally narrow viewport retains minimums for horizontal scrolling`() {
        val widths=nativeNavigationWidths(listOf(31,57,66,70,58),200,48)
        assertEquals(List(5){48},widths)
        assertTrue(widths.sum()>200)
    }
}
