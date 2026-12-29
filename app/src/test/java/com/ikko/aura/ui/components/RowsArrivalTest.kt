package com.ikko.aura.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RowsArrivalTest {
    private var now = 1_000L
    private fun arrival(began: Boolean) = RowsArrival(began) { now }

    @Test fun `a page that opened with its songs has nothing to wait for`() {
        val a = arrival(began = false)
        assertEquals(1f, a.progress(), 0f)
        assertEquals(Int.MAX_VALUE, a.made)
        assertFalse(a.next(7))
    }

    @Test fun `rows are made a few by frame, unseen, and shown together`() {
        val a = arrival(began = true)
        var frames = 0
        while (a.shownAt == 0L) {
            val before = a.made
            assertEquals(0f, a.progress(), 0f)
            a.next(7)
            frames++
            if (a.shownAt == 0L) assertTrue(a.made - before <= RowsArrival.ROWS_AT_ONCE)
        }
        assertEquals(Int.MAX_VALUE, a.made)
        // Not a wait anyone sees.
        assertTrue(frames * 11.1 < 60)
    }

    @Test fun `a row reached later comes in where the others are`() {
        val a = arrival(began = true)
        while (a.shownAt == 0L) a.next(7)
        now += ARRIVAL_MS * 500_000L
        assertEquals(0.5f, a.progress(), 0.01f)
        now += ARRIVAL_MS * 500_000L
        assertEquals(1f, a.progress(), 0f)
    }

    @Test fun `an album without songs does not wait for ever`() {
        val a = arrival(began = true)
        a.next(0)
        assertTrue(a.shownAt != 0L)
    }
}
