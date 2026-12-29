package com.ikko.aura.ui.screens.nowplaying

import com.ikko.aura.data.lyrics.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsScrollLeadTest {
    private fun line(timeMs: Long, endMs: Long) = LyricLine(timeMs = timeMs, text = "x", sungUntilMs = endMs)

    @Test
    fun `the run-up is the silence between the line sung and the next`() {
        val lines = listOf(line(0, 2_000), line(2_250, 4_000))
        assertEquals(250L, scrollLead(lines, positionMs = 1_000))
    }

    @Test
    fun `a short silence is lengthened and a long one is capped`() {
        val short = listOf(line(0, 2_000), line(2_100, 3_000))
        val long = listOf(line(0, 2_000), line(9_000, 10_000))
        assertEquals(220L, scrollLead(short, positionMs = 1_000))
        assertEquals(300L, scrollLead(long, positionMs = 1_000))
    }

    @Test
    fun `before the first line and after the last the minimum is used`() {
        val lines = listOf(line(1_000, 2_000), line(2_450, 4_000))
        assertEquals(220L, scrollLead(lines, positionMs = 100))
        assertEquals(220L, scrollLead(lines, positionMs = 3_000))
    }

    @Test
    fun `on its way to the next line the page still waits for that line to start`() {
        val lines = listOf(line(0, 2_000), line(2_450, 4_000), line(9_000, 10_000))
        // The page has set off for line 1 (ahead), 30 ms before it is sung: woken then, not at the cap.
        assertEquals(30L, nextLyricCheck(lines, positionMs = 2_420, sung = 0, ahead = 1))
        // Before it sets off, woken as it does: 300 ms before the line.
        assertEquals(40L, nextLyricCheck(lines, positionMs = 2_110, sung = 0, ahead = 0))
    }

    @Test
    fun `far from anything, and at the end, the check is the capped one`() {
        val lines = listOf(line(0, 2_000), line(9_000, 10_000))
        assertEquals(150L, nextLyricCheck(lines, positionMs = 3_000, sung = 0, ahead = 0))
        assertEquals(150L, nextLyricCheck(lines, positionMs = 9_500, sung = 1, ahead = 1))
        assertEquals(150L, nextLyricCheck(emptyList(), positionMs = 0, sung = -1, ahead = -1))
    }
}
