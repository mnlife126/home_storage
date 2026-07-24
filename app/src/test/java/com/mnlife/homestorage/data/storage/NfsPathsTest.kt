package com.mnlife.homestorage.data.storage

import org.junit.Assert.assertEquals
import org.junit.Test

class NfsPathsTest {

    @Test
    fun joinsUnderRoot() {
        assertEquals("/movies", NfsPaths.join("/", "movies"))
    }

    @Test
    fun joinsNestedPath() {
        assertEquals("/movies/clip.mp4", NfsPaths.join("/movies", "clip.mp4"))
    }

    @Test
    fun ignoresTrailingSlashOnParent() {
        assertEquals("/movies/clip.mp4", NfsPaths.join("/movies/", "clip.mp4"))
    }

    @Test
    fun joinsUnderEmptyParent() {
        assertEquals("/clip.mp4", NfsPaths.join("", "clip.mp4"))
    }

    @Test
    fun parentOfNestedPath() {
        assertEquals("/movies", NfsPaths.parentOf("/movies/clip.mp4"))
    }

    @Test
    fun parentOfTopLevelIsRoot() {
        assertEquals("/", NfsPaths.parentOf("/clip.mp4"))
    }

    @Test
    fun nameOfReturnsLastSegment() {
        assertEquals("clip.mp4", NfsPaths.nameOf("/movies/clip.mp4"))
        assertEquals("movies", NfsPaths.nameOf("/movies/"))
    }
}
