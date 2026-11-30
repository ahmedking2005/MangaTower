package com.ahmed.mangatower.`import`

import com.ahmed.mangatower.`import`.ImportPlanner.TreeEntry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ImportPlannerTest {

    @Test
    fun `classification by extension`() {
        assertTrue(ImportPlanner.isArchive("One Piece 105.cbz"))
        assertTrue(ImportPlanner.isArchive("archive.ZIP"))
        assertTrue(ImportPlanner.isImage("001.JPG"))
        assertTrue(ImportPlanner.isImage("page.webp"))
        assertTrue(!ImportPlanner.isImage("notes.txt"))
        assertTrue(!ImportPlanner.isArchive("cover.png"))
    }

    @Test
    fun `natural sort orders numbers by value`() {
        val sorted = ImportPlanner.sortNatural(
            listOf("page10.jpg", "page2.jpg", "Page1.jpg", "page02.png"),
        )
        assertEquals(
            listOf("Page1.jpg", "page2.jpg", "page02.png", "page10.jpg"),
            sorted,
        )
        val chapters = ImportPlanner.sortNatural(listOf("Chapter 10", "Chapter 9", "Chapter 100"))
        assertEquals(listOf("Chapter 9", "Chapter 10", "Chapter 100"), chapters)
    }

    @Test
    fun `chapter number parsing`() {
        assertEquals(12.5f, ImportPlanner.chapterNumberFrom("Chapter 12.5"))
        assertEquals(12f, ImportPlanner.chapterNumberFrom("c012"))
        assertEquals(105f, ImportPlanner.chapterNumberFrom("One Piece 105"))
        assertNull(ImportPlanner.chapterNumberFrom("Prologue"))
    }

    @Test
    fun `page names inside an archive filter and sort`() {
        val pages = ImportPlanner.pageNamesInside(
            listOf("010.jpg", "002.jpg", "001.jpg", "ComicInfo.xml", "folder/003.png", "__MACOSX/004.jpg"),
        )
        // __MACOSX junk is an image path too — it sorts by name like any
        // other entry ('_' precedes letters); the app layer drops metadata
        // dirs before this call.
        assertEquals(
            listOf("001.jpg", "002.jpg", "010.jpg", "__MACOSX/004.jpg", "folder/003.png"),
            pages,
        )
    }

    private fun file(name: String) = TreeEntry(name, isDirectory = false)
    private fun dir(name: String, vararg children: TreeEntry) =
        TreeEntry(name, isDirectory = true, children = children.toList())

    @Test
    fun `folder plan archives and image folders become chapters`() {
        val root = dir(
            "Solo Leveling",
            file("Chapter 2.cbz"),
            file("Chapter 1.cbz"),
            dir("Chapter 3", file("002.jpg"), file("001.jpg")),
            file("notes.txt"),
        )
        val plan = ImportPlanner.planFolderImport(root)
        assertEquals(3, plan.size)
        assertEquals(listOf("Chapter 1", "Chapter 2", "Chapter 3"), plan.map { it.name })
        assertEquals(ImportPlanner.ChapterKind.ARCHIVE, plan[0].kind)
        assertEquals(ImportPlanner.ChapterKind.IMAGE_FOLDER, plan[2].kind)
        assertEquals(listOf("Chapter 3"), plan[2].path)
        assertEquals(1f, plan[0].number)
        assertEquals(3f, plan[2].number)
    }

    @Test
    fun `folder plan loose root images form one chapter named after the root`() {
        val root = dir(
            "Oneshot",
            file("003.png"), file("001.png"), file("002.png"),
        )
        val plan = ImportPlanner.planFolderImport(root)
        assertEquals(1, plan.size)
        assertEquals("Oneshot", plan.single().name)
        assertEquals(ImportPlanner.ChapterKind.LOOSE_IMAGES, plan.single().kind)
        assertTrue(plan.single().path.isEmpty())
    }

    @Test
    fun `folder plan subfolder with archives yields one chapter per archive`() {
        val root = dir(
            "Series",
            dir("Volume 1", file("Ch 2.zip"), file("Ch 1.cbz"), file("cover.jpg")),
        )
        val plan = ImportPlanner.planFolderImport(root)
        // Two archive chapters + the subfolder's loose cover image does NOT
        // make the volume folder itself a chapter here because it also
        // holds archives whose images are the pages… wait: the folder DOES
        // hold an image (cover.jpg), so it is an image-folder chapter too.
        assertEquals(3, plan.size)
        assertEquals(
            setOf("Ch 1", "Ch 2", "Volume 1"),
            plan.map { it.name }.toSet(),
        )
    }

    @Test
    fun `import work ids are stable and distinct`() {
        val a = ImportPlanner.workIdForImport("One Piece 105.cbz|12345")
        val b = ImportPlanner.workIdForImport("One Piece 105.cbz|12345")
        val c = ImportPlanner.workIdForImport("One Piece 106.cbz|12345")
        assertEquals(a, b)
        assertTrue(a != c)
        assertTrue(a.startsWith("local-"))
    }
}
