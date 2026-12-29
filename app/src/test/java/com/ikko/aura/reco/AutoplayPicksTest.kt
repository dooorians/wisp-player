package com.ikko.aura.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class AutoplayPicksTest {
    private data class S(val id: String, val artist: String, val album: String = "")

    private val artist: (S) -> String = { it.artist }
    private val album: (S) -> String = { it.album }

    @Test fun `the start is what the listener queued, never what autoplay added`() {
        val queue = listOf(S("p1", "a"), S("p2", "b"), S("p3", "c"), S("r1", "x"), S("r2", "y"))
        val auto = setOf(3, 4)
        // Playing a recommendation the listener picked: the playlist is still the start.
        assertEquals(listOf("p1", "p2", "p3"), AutoplayPicks.seedPool(queue, 4) { it in auto }.map { it.id })
    }

    @Test fun `only the songs heard so far, the last ones`() {
        val queue = (0 until 40).map { S("p$it", "a$it") }
        val pool = AutoplayPicks.seedPool(queue, 30) { false }
        assertEquals(AutoplayPicks.SEED_POOL, pool.size)
        assertEquals("p30", pool.last().id)
        assertEquals("p6", pool.first().id)
    }

    @Test fun `a single song is its own start`() {
        val queue = listOf(S("song", "a"), S("r1", "x"), S("r2", "y"))
        assertEquals(listOf("song"), AutoplayPicks.seedPool(queue, 2) { it > 0 }.map { it.id })
    }

    @Test fun `seeds are of different artists when the pool has them`() {
        val pool = listOf(S("1", "a"), S("2", "a"), S("3", "a"), S("4", "b"), S("5", "c"))
        repeat(20) { seed ->
            val seeds = AutoplayPicks.pickSeeds(pool, artist, rng = Random(seed))
            assertEquals(3, seeds.size)
            assertEquals(setOf("a", "b", "c"), seeds.map { it.artist }.toSet())
        }
    }

    @Test fun `interleave takes one of each list in turn`() {
        assertEquals(listOf(1, 10, 2, 20, 3), AutoplayPicks.interleave(listOf(listOf(1, 2, 3), listOf(10, 20))))
    }

    @Test fun `no two songs of the same artist or album in a row`() {
        val candidates = listOf(
            S("1", "a", "A1"), S("2", "a", "A1"), S("3", "b", "B1"), S("4", "b", "B1"), S("5", "c", "C1"), S("6", "d", "A1x"),
        )
        val out = AutoplayPicks.spread(S("prev", "a", "A0"), candidates, 5, artist, album)
        assertEquals("3", out.first().id) // not "a" right after an "a"
        out.zipWithNext().forEach { (x, y) ->
            assertTrue("$x $y", x.artist != y.artist && x.album != y.album)
        }
    }

    @Test fun `an artist has at most two songs in a batch`() {
        val candidates = listOf(S("1", "a"), S("2", "b"), S("3", "a"), S("4", "c"), S("5", "a"), S("6", "d"))
        val out = AutoplayPicks.spread(null, candidates, 6, artist, album)
        assertEquals(2, out.count { it.artist == "a" })
    }

    @Test fun `a song that cannot be placed is left out rather than put next to its own`() {
        val out = AutoplayPicks.spread(null, listOf(S("1", "a"), S("2", "a")), 2, artist, album)
        assertEquals(listOf("1"), out.map { it.id })
    }

    @Test fun `the same album by two artists still counts as the same album`() {
        val out = AutoplayPicks.spread(S("prev", "a", "OST"), listOf(S("1", "b", "OST"), S("2", "c", "X")), 2, artist, album)
        assertEquals("2", out.first().id)
    }
}
