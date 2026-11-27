package io.captain.tools.ui.studio

import io.captain.tools.model.FileModel
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class StudioViewModelTest {

    private fun makeMedia(folder: String, name: String, size: Long, dateModified: Long): FileModel {
        val file = File("/storage/emulated/0/$folder/$name")
        return FileModel(file).apply {
            this.name = name
            this.size = size
            this.dateModified = dateModified
        }
    }

    @Test
    fun `extractAlbums groups media by parent folder and sorts by count descending`() {
        val items = listOf(
            makeMedia("Camera", "IMG_1.jpg", 100, 1000),
            makeMedia("Camera", "IMG_2.jpg", 200, 2000),
            makeMedia("Camera", "IMG_3.jpg", 300, 3000),
            makeMedia("Screenshots", "SCR_1.png", 150, 1500),
            makeMedia("Screenshots", "SCR_2.png", 250, 2500),
            makeMedia("Downloads", "DL_1.jpg", 500, 5000)
        )

        val albums = StudioViewModel.extractAlbums(items)

        assertEquals(3, albums.size)
        assertEquals("Camera", albums[0].name)
        assertEquals(3, albums[0].count)
        assertEquals("Screenshots", albums[1].name)
        assertEquals(2, albums[1].count)
        assertEquals("Downloads", albums[2].name)
        assertEquals(1, albums[2].count)
    }

    @Test
    fun `filterAndSort filters by album and search query case-insensitively`() {
        val items = listOf(
            makeMedia("Camera", "Vacation_01.jpg", 500, 3000),
            makeMedia("Camera", "Receipt_02.jpg", 200, 2000),
            makeMedia("Downloads", "vacation_banner.png", 900, 4000)
        )

        val cameraAll = StudioViewModel.filterAndSort(items, "Camera", "", StudioViewModel.SortMode.NEWEST)
        assertEquals(2, cameraAll.size)

        val cameraVacation = StudioViewModel.filterAndSort(items, "Camera", "vacation", StudioViewModel.SortMode.NEWEST)
        assertEquals(1, cameraVacation.size)
        assertEquals("Vacation_01.jpg", cameraVacation[0].name)

        val allVacation = StudioViewModel.filterAndSort(items, null, "VACATION", StudioViewModel.SortMode.LARGEST)
        assertEquals(2, allVacation.size)
        assertEquals("vacation_banner.png", allVacation[0].name)
    }

    @Test
    fun `filterAndSort supports all 5 sort modes`() {
        val a = makeMedia("Camera", "beta.jpg", 300, 2000)
        val b = makeMedia("Camera", "alpha.jpg", 100, 3000)
        val c = makeMedia("Camera", "gamma.jpg", 200, 1000)
        val items = listOf(a, b, c)

        assertEquals(
            listOf("alpha.jpg", "beta.jpg", "gamma.jpg"),
            StudioViewModel.filterAndSort(items, null, "", StudioViewModel.SortMode.NEWEST).map { it.name }
        )
        assertEquals(
            listOf("gamma.jpg", "beta.jpg", "alpha.jpg"),
            StudioViewModel.filterAndSort(items, null, "", StudioViewModel.SortMode.OLDEST).map { it.name }
        )
        assertEquals(
            listOf("beta.jpg", "gamma.jpg", "alpha.jpg"),
            StudioViewModel.filterAndSort(items, null, "", StudioViewModel.SortMode.LARGEST).map { it.name }
        )
        assertEquals(
            listOf("alpha.jpg", "gamma.jpg", "beta.jpg"),
            StudioViewModel.filterAndSort(items, null, "", StudioViewModel.SortMode.SMALLEST).map { it.name }
        )
        assertEquals(
            listOf("alpha.jpg", "beta.jpg", "gamma.jpg"),
            StudioViewModel.filterAndSort(items, null, "", StudioViewModel.SortMode.NAME_ASC).map { it.name }
        )
    }
}
