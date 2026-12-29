package com.ikko.aura.player.smart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AnalysisWantTest {
    @Test fun aSongTheWatcherStoppedAskingForIsAbandoned() {
        // Asked last at 10 s; the watcher, still running, has asked only for others since, up to 16 s.
        assertTrue(AnalysisWant.abandoned(wantedAt = 10_000, lastAskAt = 16_000, staleMs = 5_000))
        // Still asked for (it is next): kept.
        assertFalse(AnalysisWant.abandoned(wantedAt = 16_000, lastAskAt = 16_000, staleMs = 5_000))
        // Paused: the watcher asks for nothing at all, so nothing is abandoned however long the pause.
        assertFalse(AnalysisWant.abandoned(wantedAt = 10_000, lastAskAt = 10_000, staleMs = 5_000))
    }

    @Test fun theCheckpointStopsOnlyTheWatchedWorkAndOnlyOnceItIsUnwanted() {
        // Outside an analysis (another decode), the checkpoint is nothing.
        AnalysisWant.checkpoint()
        var wanted = true
        var steps = 0
        try {
            AnalysisWant.watching({ wanted }) {
                repeat(10) {
                    AnalysisWant.checkpoint()
                    steps++
                    if (steps == 3) wanted = false
                }
            }
            fail("not stopped")
        } catch (e: AnalysisWant.Abandoned) {
            assertEquals(3, steps)
        }
        // Not an Exception: the decoder's catch (Exception) must not take it for a failed decode.
        assertFalse(Exception::class.java.isAssignableFrom(AnalysisWant.Abandoned::class.java))
        // And the thread is no longer watched afterwards.
        AnalysisWant.checkpoint()
    }

    @Test fun theAnalysisWaitsWhileTheScreenIsInUseThenGoesOn() {
        // Touched at 1 000 ms; the clock moves 100 ms per wait. Busy until 2 500 ms (1 500 ms of quiet), then it goes on.
        var clock = 1_000L
        var waits = 0
        AnalysisWant.pauseWhileBusy({ true }, now = { clock }, lastTouchAt = { 1_000L }, sleep = { clock += it; waits++ })
        assertEquals(15, waits)
        // Never touched: no wait at all.
        AnalysisWant.pauseWhileBusy({ true }, now = { 5L }, lastTouchAt = { 0L }, sleep = { fail("waited") })
        // A song no longer wanted does not wait, so it is stopped at once.
        AnalysisWant.pauseWhileBusy({ false }, now = { 1_000L }, lastTouchAt = { 1_000L }, sleep = { fail("waited") })
    }
}
