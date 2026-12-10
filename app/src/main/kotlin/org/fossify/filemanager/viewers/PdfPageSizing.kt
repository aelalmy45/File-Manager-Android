package org.fossify.filemanager.viewers

import kotlin.math.sqrt

/**
 * How big a PDF page is rendered, kept as plain arithmetic so the memory limit can be checked
 * without a device: a page is never allowed past [maxPixels], whatever the screen asks for.
 */
object PdfPageSizing {
    fun pageSize(
        pageWidth: Int,
        pageHeight: Int,
        screenWidth: Int,
        renderFactor: Float,
        maxPixels: Long,
    ): Pair<Int, Int> {
        if (pageWidth <= 0 || pageHeight <= 0) {
            return 1 to 1
        }

        var width = (screenWidth * renderFactor).toInt().coerceAtLeast(1)
        var height = (width.toFloat() / pageWidth * pageHeight).toInt().coerceAtLeast(1)
        val pixels = width.toLong() * height
        if (pixels > maxPixels) {
            val shrink = sqrt(maxPixels.toDouble() / pixels)
            width = (width * shrink).toInt().coerceAtLeast(1)
            height = (height * shrink).toInt().coerceAtLeast(1)
        }
        return width to height
    }
}
