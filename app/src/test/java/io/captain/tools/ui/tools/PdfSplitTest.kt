package io.captain.tools.ui.tools

import org.junit.Assert.assertEquals
import org.junit.Test

class PdfSplitTest {

    @Test
    fun testSimpleRange() {
        val pages = PdfSplitActivity.parsePageRanges("1-3", 10)
        assertEquals(listOf(1, 2, 3), pages)
    }

    @Test
    fun testMultiRangeWithCommasAndArabicCommas() {
        val pages = PdfSplitActivity.parsePageRanges("1-2, 5، 8-9", 10)
        assertEquals(listOf(1, 2, 5, 8, 9), pages)
    }

    @Test
    fun testDuplicateAndOutOfBoundPagesFiltered() {
        val pages = PdfSplitActivity.parsePageRanges("1-2, 2, 5, 15", 10)
        assertEquals(listOf(1, 2, 5), pages)
    }

    @Test
    fun testReversedRange() {
        val pages = PdfSplitActivity.parsePageRanges("5-3", 10)
        assertEquals(listOf(3, 4, 5), pages)
    }

    @Test
    fun testEmptyOrInvalidInput() {
        val pages = PdfSplitActivity.parsePageRanges("abc, - , ,", 10)
        assertEquals(emptyList<Int>(), pages)
    }
}
