package com.mnlife.homestorage.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcTest {

    @Test
    fun parsesBasicTimestamps() {
        val lines = Lrc.parse(
            """
            [00:01.00]Hello
            [00:03.50]World
            """.trimIndent()
        )
        assertEquals(2, lines.size)
        assertEquals(1000L, lines[0].timeMs)
        assertEquals("Hello", lines[0].text)
        assertEquals(3500L, lines[1].timeMs)
    }

    @Test
    fun expandsMultipleTagsOnOneLine() {
        val lines = Lrc.parse("[00:10.00][00:20.00]Repeat")
        assertEquals(2, lines.size)
        assertEquals(10_000L, lines[0].timeMs)
        assertEquals(20_000L, lines[1].timeMs)
        assertTrue(lines.all { it.text == "Repeat" })
    }

    @Test
    fun sortsByTime() {
        val lines = Lrc.parse(
            """
            [00:30.00]Third
            [00:05.00]First
            [00:15.00]Second
            """.trimIndent()
        )
        assertEquals(listOf("First", "Second", "Third"), lines.map { it.text })
    }

    @Test
    fun appliesOffsetTag() {
        // offset:500 means shift timestamps earlier by 500ms.
        val lines = Lrc.parse(
            """
            [offset:500]
            [00:02.00]Line
            """.trimIndent()
        )
        assertEquals(1500L, lines[0].timeMs)
    }

    @Test
    fun ignoresIdAndPlainLines() {
        val lines = Lrc.parse(
            """
            [ti:Song Title]
            [ar:Artist]
            just some text
            [00:01.00]Only timed line
            """.trimIndent()
        )
        assertEquals(1, lines.size)
        assertEquals("Only timed line", lines[0].text)
    }

    @Test
    fun handlesThreeDigitFraction() {
        val lines = Lrc.parse("[01:02.345]Precise")
        assertEquals(62_345L, lines[0].timeMs)
    }

    @Test
    fun indexAtFindsActiveLine() {
        val lines = Lrc.parse(
            """
            [00:01.00]A
            [00:03.00]B
            [00:05.00]C
            """.trimIndent()
        )
        assertEquals(-1, Lrc.indexAt(lines, 0L))
        assertEquals(0, Lrc.indexAt(lines, 1500L))
        assertEquals(1, Lrc.indexAt(lines, 3000L))
        assertEquals(2, Lrc.indexAt(lines, 9999L))
    }

    @Test
    fun returnsEmptyForPlainText() {
        assertTrue(Lrc.parse("no timestamps here\nanother line").isEmpty())
        assertEquals(-1, Lrc.indexAt(emptyList(), 1000L))
    }
}
