package com.ikko.aura.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecentListenGateTest {
    private val gate = RecentListenGate()

    @Test fun `25 seconds of one song count, once`() {
        gate.onSong("album:1", "a", 0, false)
        assertNull(gate.onTick(true, 0))
        assertNull(gate.onTick(true, 24_000))
        assertEquals("album:1", gate.onTick(true, 25_000))
        assertNull(gate.onTick(true, 60_000))
    }

    @Test fun `with the screen off the ticks are far apart and all the time counts`() {
        gate.onSong("playlist:4", "a", 0, false)
        gate.onTick(true, 100)
        assertEquals("playlist:4", gate.onTick(true, 30_100))
    }

    @Test fun `a pause does not count`() {
        gate.onSong("album:1", "a", 0, false)
        gate.onTick(true, 0)
        gate.onTick(false, 10_000)
        assertNull(gate.onTick(true, 500_000))
        assertNull(gate.onTick(true, 514_000))
        assertEquals("album:1", gate.onTick(true, 515_000))
    }

    @Test fun `songs skipped one after the other do not count`() {
        gate.onSong("album:1", "a", 0, false)
        gate.onTick(true, 0)
        for (i in 1..8) {
            gate.onSong("album:1", "s$i", i * 1_000L, false)
            assertNull(gate.onTick(true, i * 1_000L + 500))
        }
    }

    @Test fun `a second song really heard counts`() {
        gate.onSong("album:1", "a", 0, false)
        gate.onTick(true, 0)
        gate.onSong("album:1", "b", 6_000, false)
        assertNull(gate.onTick(true, 8_000))
        assertEquals("album:1", gate.onTick(true, 11_000))
    }

    @Test fun `what the automatic playback adds does not count`() {
        gate.onSong("album:1", "a", 0, false)
        gate.onTick(true, 0)
        gate.onSong("album:1", "b", 10_000, true)
        assertNull(gate.onTick(true, 100_000))
    }

    @Test fun `another shortcut starts from nothing`() {
        gate.onSong("album:1", "a", 0, false)
        gate.onTick(true, 0)
        gate.onSong("album:2", "b", 20_000, false)
        assertNull(gate.onTick(true, 20_100))
        assertNull(gate.onTick(true, 40_000))
        assertEquals("album:2", gate.onTick(true, 45_200))
    }
}
