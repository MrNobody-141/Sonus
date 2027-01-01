package com.sonus.core.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Contract tests for the "unlimited text" guarantee (ARCHITECTURE.md §7). */
class TextChunkerTest {

    @Test fun `empty and blank text produce no chunks`() {
        assertTrue(TextChunker.chunk("").isEmpty())
        assertTrue(TextChunker.chunk("   \n  ").isEmpty())
    }

    @Test fun `short text stays one chunk`() {
        assertEquals(listOf("Hello world."), TextChunker.chunk("Hello world."))
    }

    @Test fun `sentences pack up to the limit and never exceed it`() {
        val text = "One here. Two there! Three everywhere? " + "Four more. ".repeat(30)
        val chunks = TextChunker.chunk(text, maxChars = 80)
        assertTrue(chunks.all { it.length <= 80 })
        assertEquals(
            text.replace(Regex("\\s+"), " ").trim(),
            chunks.joinToString(" "),
        )
    }

    @Test fun `decimal point is not a sentence boundary`() {
        val chunks = TextChunker.chunk("The value is 3.14 today. Pi is near 3.14159.", maxChars = 200)
        assertEquals(1, chunks.size)
        assertTrue(chunks[0].contains("3.14"))
    }

    @Test fun `overlong sentence is split without losing words`() {
        val sentence = "word ".repeat(200).trim() + "."
        val chunks = TextChunker.chunk(sentence, maxChars = 60)
        assertTrue(chunks.all { it.length <= 60 })
        assertEquals(200, chunks.joinToString(" ").split(" ").count { it.startsWith("word") })
    }

    @Test fun `single huge token is hard-cut, still lossless`() {
        val token = "x".repeat(500)
        val chunks = TextChunker.chunk(token, maxChars = 100)
        assertEquals(500, chunks.joinToString("").length)
        assertTrue(chunks.all { it.length <= 100 })
    }

    @Test fun `whitespace is normalised`() {
        assertEquals(listOf("Hello world."), TextChunker.chunk("  Hello \n\n  world.  "))
    }
}
