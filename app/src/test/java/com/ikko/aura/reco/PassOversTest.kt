package com.ikko.aura.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PassOversTest {
    @Test fun `going through songs with next in under a second and a half says nothing of them`() {
        assertEquals(ListenRules.Verdict.GLANCE, ListenRules.verdict(400, 200_000, Transition.USER_SKIP))
        assertEquals(ListenRules.Verdict.GLANCE, ListenRules.verdict(1_400, 200_000, Transition.USER_SKIP))
        assertEquals(null, ListenRules.outcome(ListenRules.verdict(400, 200_000, Transition.USER_SKIP)))
        // A few seconds heard and left is still an early skip.
        assertEquals(ListenRules.Verdict.SKIPPED_INSTANT, ListenRules.verdict(3_000, 200_000, Transition.USER_SKIP))
    }

    @Test fun `hundreds of old passes over do not bury an artist the listener plays`() {
        val heard = Array(30) { listen("S$it", "Kim", ageDays = it) }
        val passes = Array(200) { listen("P$it", "Kim", Outcome.SKIPPED_EARLY, ageDays = 2, playedMs = 300) }
        val p = profileOf(*heard, *passes)
        assertEquals(0.0, p.penalty["kim"] ?: 0.0, 1e-9)
        assertTrue(p.affinity("kim") > 0.6)
        // A real early skip (heard a few seconds) still counts.
        val skipped = profileOf(*heard, *Array(10) { listen("X$it", "Kim", Outcome.SKIPPED_EARLY, ageDays = 2, playedMs = 4_000) })
        assertTrue((skipped.penalty["kim"] ?: 0.0) > 0.0)
    }

    @Test fun `the repair gives back exactly what the passes over took, and nothing for a real skip`() {
        val now = 1_000L * 86_400_000L
        val listens = listOf(
            PassOvers.Listen("a", Outcome.SKIPPED_EARLY.name, 300, now),
            PassOvers.Listen("a", Outcome.SKIPPED_EARLY.name, 900, now),
            PassOvers.Listen("a", Outcome.SKIPPED_EARLY.name, 4_000, now),
            PassOvers.Listen("a", Outcome.COMPLETED.name, 200_000, now),
        )
        val owed = PassOvers.owed(listens, now)
        assertEquals(2, owed.getValue("a").count)
        assertEquals(-2 * RecommendationConfig.INSTANT_SKIP, owed.getValue("a").points, 1e-9)
        val before = TrackStatsEntity("a", playCount = 4, completedCount = 1, earlySkipCount = 3, consecutiveSkips = 2, affinityScore = -4.0, affinityAtMs = now)
        val after = PassOvers.repair(before, owed.getValue("a"), now)
        assertEquals(1.0, after.affinityScore, 1e-9)
        assertEquals(1, after.earlySkipCount)
        assertEquals(2, after.playCount)
        assertEquals(0, after.consecutiveSkips)
        assertFalse(PassOvers.isPassOver(Outcome.SKIPPED.name, 300))
    }

    @Test fun `the old penalties of an artist the listener plays are let go, not those of a song refused or of an artist only the autoplay plays`() {
        val now = 1_000L * 86_400_000L
        val listens = List(4) { PassOvers.Played("Kim Petras", Outcome.COMPLETED.name, PlayOrigin.QUEUE.name) } +
            List(9) { PassOvers.Played("Coldplay", Outcome.COMPLETED.name, PlayOrigin.AUTOPLAY.name) } +
            List(3) { PassOvers.Played("Rare", Outcome.COMPLETED.name, PlayOrigin.MANUAL.name) }
        val played = PassOvers.playedArtists(listens, 4)
        assertEquals(setOf("kim petras"), played)
        val sunk = TrackStatsEntity("k", artistKey = "kim petras", affinityScore = -30.0, consecutiveSkips = 5, affinityAtMs = now)
        val after = PassOvers.forgive(sunk, played, now)!!
        assertEquals(0.0, after.affinityScore, 0.0)
        assertEquals(0, after.consecutiveSkips)
        assertEquals(null, PassOvers.forgive(sunk.copy(isDisliked = true), played, now))
        assertEquals(null, PassOvers.forgive(sunk.copy(affinityScore = 12.0), played, now))
        assertEquals(null, PassOvers.forgive(sunk.copy(artistKey = "coldplay"), played, now))
    }
}
