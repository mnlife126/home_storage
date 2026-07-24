package com.mnlife.homestorage.data.storage

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalPathsTest {

    @Test
    fun stripsVolumePrefix() {
        assertEquals("Music", LocalPaths.displayNameFromDocId("primary:Music"))
    }

    @Test
    fun takesLastPathSegment() {
        assertEquals("Albums", LocalPaths.displayNameFromDocId("primary:Music/Albums"))
    }

    @Test
    fun handlesVolumeIdPrefix() {
        assertEquals("DCIM", LocalPaths.displayNameFromDocId("1B0C-0E1D:DCIM"))
    }

    @Test
    fun fallsBackToDocIdWhenNoSegments() {
        assertEquals("primary:", LocalPaths.displayNameFromDocId("primary:"))
    }
}
