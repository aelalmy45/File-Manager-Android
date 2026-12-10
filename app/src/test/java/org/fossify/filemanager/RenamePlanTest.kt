package org.fossify.filemanager

import org.fossify.filemanager.helpers.RenamePlan
import org.junit.Assert.assertEquals
import org.junit.Test

class RenamePlanTest {
    @Test
    fun keepsTheExtension() {
        val name = RenamePlan.newName("holiday.jpg", false, "IMG_", "", false, 1, 0, 1)
        assertEquals("IMG_holiday.jpg", name)
    }

    @Test
    fun addsPrefixNumberAndSuffixBeforeTheExtension() {
        val name = RenamePlan.newName("holiday.jpg", false, "IMG_", "_edit", true, 1, 0, 2)
        assertEquals("IMG_holiday01_edit.jpg", name)
    }

    @Test
    fun numberingContinuesAcrossTheList() {
        val names = RenamePlan.names(
            originals = listOf("a.jpg" to false, "b.jpg" to false, "c.jpg" to false),
            prefix = "",
            suffix = "",
            numbering = true,
            startNumber = 7
        )
        assertEquals(listOf("a7.jpg", "b8.jpg", "c9.jpg"), names)
    }

    @Test
    fun numbersGetPaddingSoTheyLineUp() {
        assertEquals(2, RenamePlan.digitsFor(count = 12, startNumber = 1))
        assertEquals(3, RenamePlan.digitsFor(count = 2, startNumber = 998))
        assertEquals(1, RenamePlan.digitsFor(count = 1, startNumber = 0))
    }

    @Test
    fun aFolderKeepsItsWholeName() {
        val name = RenamePlan.newName("photos.2026", true, "", "_old", false, 1, 0, 1)
        assertEquals("photos.2026_old", name)
    }

    @Test
    fun aFileWithoutExtensionStillWorks() {
        val name = RenamePlan.newName("README", false, "old_", "", false, 1, 0, 1)
        assertEquals("old_README", name)
    }

    @Test
    fun anEmptyPrefixAndSuffixLeavesTheNameAlone() {
        val names = RenamePlan.names(listOf("a.txt" to false), "", "", false, 1)
        assertEquals(listOf("a.txt"), names)
    }

    @Test
    fun clashingNamesGetANumber() {
        val taken = setOf("photo.jpg", "photo (2).jpg")
        val name = RenamePlan.uniqueName("photo.jpg") { it in taken }
        assertEquals("photo (3).jpg", name)
    }

    @Test
    fun aFreeNameIsLeftAsItIs() {
        assertEquals("photo.jpg", RenamePlan.uniqueName("photo.jpg") { false })
    }
}
