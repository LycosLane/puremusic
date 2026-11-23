package com.lycoslane.puremusic.core.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

class LrcParserTest {

    @Test
    fun parseLrcHandlesStandardAndMultiTimestampsAndMetadataTags() {
        val raw = """
            [ti:Test Song]
            [ar:Test Artist]
            [00:05.50]First line
            [00:10.00][01:02.25]Chorus line
            [00:15.125]Third line
        """.trimIndent()

        val lines = LrcParser.parseLrc(raw)
        assertEquals(4, lines.size)
        assertEquals(LyricLine(5_500L, "First line"), lines[0])
        assertEquals(LyricLine(10_000L, "Chorus line"), lines[1])
        assertEquals(LyricLine(15_125L, "Third line"), lines[2])
        assertEquals(LyricLine(62_250L, "Chorus line"), lines[3])
    }

    @Test
    fun activeLineIndexRespectsTimingNudgeOffsets() {
        val lines = listOf(
            LyricLine(5_000L, "Line 1"),
            LyricLine(10_000L, "Line 2"),
            LyricLine(15_000L, "Line 3")
        )

        assertEquals(-1, LrcParser.activeLineIndex(lines, positionMs = 4_000L, offsetMs = 0L))
        assertEquals(0, LrcParser.activeLineIndex(lines, positionMs = 9_600L, offsetMs = 0L))

        // Positive +500ms nudge pulls Line 2 slightly earlier relative to audio position 9.6s
        assertEquals(1, LrcParser.activeLineIndex(lines, positionMs = 9_600L, offsetMs = 500L))

        // Negative -500ms nudge delays Line 2 relative to audio position 10.2s
        assertEquals(0, LrcParser.activeLineIndex(lines, positionMs = 10_200L, offsetMs = -500L))
    }

    @Test
    fun formatLrcForExportBakesTimingNudgeAndClampsAtZero() {
        val synced = "[00:01.00]Early line\n[00:10.50]Second line"

        // +500ms nudge means audio reached [00:10.50] at 10.00s -> exported timestamp shifts to [00:10.00]
        val exported = LrcParser.formatLrcForExport(synced, plainText = "", offsetMs = 500L)
        assertEquals("[00:00.50]Early line\n[00:10.00]Second line", exported)

        // Larger offset clamps first line cleanly at [00:00.00]
        val clamped = LrcParser.formatLrcForExport("[00:01.00]Line", plainText = "", offsetMs = 3_000L)
        assertEquals("[00:00.00]Line", clamped)
    }

    @Test
    fun formatLrcForExportFallsBackToPlainTextWhenNoTimestampsExist() {
        val exported = LrcParser.formatLrcForExport(syncedLrc = "", plainText = "Line A\nLine B", offsetMs = 500L)
        assertEquals("Line A\nLine B", exported)
    }
}
