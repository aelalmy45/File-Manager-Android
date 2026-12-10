package org.fossify.filemanager

import org.fossify.filemanager.viewers.PdfPageSizing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfPageSizingTest {
    private val maxPixels = 1_800_000L

    @Test
    fun aTallPageStaysWithinTheMemoryLimit() {
        val (width, height) = PdfPageSizing.pageSize(1240, 3508, 720, 1.6f, maxPixels)
        assertTrue("pixels were ${width.toLong() * height}", width.toLong() * height <= maxPixels)
    }

    @Test
    fun thePageKeepsItsShape() {
        val (width, height) = PdfPageSizing.pageSize(600, 800, 720, 1.6f, maxPixels)
        val ratio = width.toFloat() / height
        assertEquals(600f / 800f, ratio, 0.02f)
    }

    @Test
    fun aWidePageIsStillCapped() {
        val (width, height) = PdfPageSizing.pageSize(5000, 300, 1080, 1.6f, maxPixels)
        assertTrue(width.toLong() * height <= maxPixels)
    }

    @Test
    fun aBrokenPageNeverReturnsNothing() {
        val (width, height) = PdfPageSizing.pageSize(0, 0, 720, 1.6f, maxPixels)
        assertEquals(1 to 1, width to height)
    }

    @Test
    fun aSmallScreenGetsAReadableWidth() {
        val (width, _) = PdfPageSizing.pageSize(600, 800, 360, 1.6f, maxPixels)
        assertEquals(576, width)
    }
}
