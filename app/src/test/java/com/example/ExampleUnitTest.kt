package com.example

import com.example.util.LrcParser
import com.example.ui.LrcLine
import org.junit.Assert.*
import org.junit.Test

/**
 * Robust local unit tests to verify the performance, accuracy, and edge-cases of
 * the rewritten LrcParser.
 */
class ExampleUnitTest {

    @Test
    fun test_standardLrc_parsing() {
        val lrcContent = """
            [00:12.34] First lyric
            [00:18.50] Second lyric
        """.trimIndent()

        val result = LrcParser.parse(lrcContent)

        assertTrue(result.isSynced)
        assertEquals(2, result.lrcLines.size)

        // Verify First Line
        assertEquals(12340L, result.lrcLines[0].timestampMs)
        assertEquals("First lyric", result.lrcLines[0].text)

        // Verify Second Line
        assertEquals(18500L, result.lrcLines[1].timestampMs)
        assertEquals("Second lyric", result.lrcLines[1].text)

        // Verify plain-text representation (reconstructed)
        assertEquals("First lyric\nSecond lyric", result.lyricsText)
    }

    @Test
    fun test_multiple_timestamps_per_line() {
        val lrcContent = "[00:12.34][01:05.20] Shared Lyric Text"
        val result = LrcParser.parse(lrcContent)

        assertTrue(result.isSynced)
        assertEquals(2, result.lrcLines.size)

        // Verify both instances exist and are sorted by time
        assertEquals(12340L, result.lrcLines[0].timestampMs)
        assertEquals("Shared Lyric Text", result.lrcLines[0].text)

        assertEquals(65200L, result.lrcLines[1].timestampMs)
        assertEquals("Shared Lyric Text", result.lrcLines[1].text)
    }

    @Test
    fun test_utf8_bengali_unicode() {
        val lrcContent = "[00:15.10] আপন মানুষ চেনা বড় দায়"
        val result = LrcParser.parse(lrcContent)

        assertTrue(result.isSynced)
        assertEquals(1, result.lrcLines.size)
        assertEquals(15100L, result.lrcLines[0].timestampMs)
        assertEquals("আপন মানুষ চেনা বড় দায়", result.lrcLines[0].text)
    }

    @Test
    fun test_bom_prefix_handling() {
        val lrcContent = "\uFEFF[01:02.03] BOM lyric"
        val result = LrcParser.parse(lrcContent)

        assertTrue(result.isSynced)
        assertEquals(1, result.lrcLines.size)
        assertEquals(62030L, result.lrcLines[0].timestampMs)
        assertEquals("BOM lyric", result.lrcLines[0].text)
    }

    @Test
    fun test_metadata_filtering() {
        val lrcContent = """
            [ti:Apon]
            [ar:Various]
            [al:Apon Album]
            [00:05.00] Real Lyric Line
        """.trimIndent()

        val result = LrcParser.parse(lrcContent)

        assertTrue(result.isSynced)
        assertEquals(1, result.lrcLines.size)
        assertEquals(5000L, result.lrcLines[0].timestampMs)
        assertEquals("Real Lyric Line", result.lrcLines[0].text)
        assertEquals("Real Lyric Line", result.lyricsText)
    }

    @Test
    fun test_plain_text_fallback_with_no_timestamps() {
        val txtContent = """
            [ti:Metadata Tag]
            This is standard static lyric line 1.
            This is static lyric line 2.
            [ar:Another Metadata]
        """.trimIndent()

        val result = LrcParser.parse(txtContent)

        assertFalse(result.isSynced)
        assertEquals(0, result.lrcLines.size)
        assertEquals(
            "This is standard static lyric line 1.\nThis is static lyric line 2.",
            result.lyricsText
        )
    }
}
