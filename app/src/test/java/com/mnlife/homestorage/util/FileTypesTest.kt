package com.mnlife.homestorage.util

import com.mnlife.homestorage.data.StorageFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileTypesTest {

    private fun file(name: String, dir: Boolean = false) =
        StorageFile(path = "/$name", name = name, isDirectory = dir)

    @Test
    fun detectsPdf() {
        assertTrue(FileTypes.isPdf(file("report.PDF")))
        assertFalse(FileTypes.isPdf(file("report.txt")))
        assertFalse(FileTypes.isPdf(file("docs", dir = true)))
    }

    @Test
    fun detectsEditableText() {
        assertTrue(FileTypes.isEditableText(file("notes.md")))
        assertTrue(FileTypes.isEditableText(file("Config.JSON")))
        assertTrue(FileTypes.isEditableText(file("Main.kt")))
        assertFalse(FileTypes.isEditableText(file("song.mp3")))
        assertFalse(FileTypes.isEditableText(file("report.pdf")))
    }

    @Test
    fun openableDocumentCoversPdfAndText() {
        assertTrue(FileTypes.isOpenableDocument(file("a.pdf")))
        assertTrue(FileTypes.isOpenableDocument(file("a.txt")))
        assertFalse(FileTypes.isOpenableDocument(file("a.mp4")))
    }

    @Test
    fun documentsKindUnchanged() {
        assertEquals(FileTypes.Kind.DOCUMENT, FileTypes.kindOf(file("a.pdf")))
    }

    @Test
    fun detectsViewableImage() {
        assertTrue(FileTypes.isViewableImage(file("photo.JPG")))
        assertTrue(FileTypes.isViewableImage(file("a.png")))
        assertTrue(FileTypes.isViewableImage(file("a.webp")))
        // SVG is an image kind but not decodable by the built-in raster viewer.
        assertFalse(FileTypes.isViewableImage(file("a.svg")))
        assertFalse(FileTypes.isViewableImage(file("a.mp3")))
        assertFalse(FileTypes.isViewableImage(file("pics", dir = true)))
    }
}
