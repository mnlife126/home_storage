package com.mnlife.homestorage.player

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsLoaderTest {

    @Test
    fun replacesExtensionWithLrc() {
        assertEquals("song.lrc", LyricsLoader.siblingLrcName("song.mp3"))
        assertEquals("clip.lrc", LyricsLoader.siblingLrcName("clip.flac"))
    }

    @Test
    fun handlesDottedNames() {
        assertEquals("a.b.lrc", LyricsLoader.siblingLrcName("a.b.mp3"))
    }

    @Test
    fun handlesNoExtension() {
        assertEquals("track.lrc", LyricsLoader.siblingLrcName("track"))
    }
}
