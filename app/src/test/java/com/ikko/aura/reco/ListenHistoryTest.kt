package com.ikko.aura.reco

import java.sql.DriverManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenHistoryTest {
    private val after = ListenHistory.TESTS_UNTIL_MS + 3_600_000L
    private val now = after + 86_400_000L

    private fun rec(id: String, outcome: Outcome, playedMs: Long, at: Long) =
        ListenRecord(id, id, "Kim", "", 0, 200_000, playedMs, outcome, at, null)
    private fun row(id: String, playedMs: Long, at: Long) = PassOvers.Listen(id, Outcome.SKIPPED_EARLY.name, playedMs, at)
    private fun stats(score: Double, last: Long = after, early: Int = 9, plays: Int = 10) = TrackStatsEntity(
        trackId = "s", artistKey = "kim", affinityScore = score, lastPlayedTimestamp = last, affinityAtMs = now, earlySkipCount = early, playCount = plays,
        consecutiveSkips = 6,
    )

    @Test fun `nothing put aside before the tests ended comes back, whatever is asked for`() {
        assertEquals(ListenHistory.SET_ASIDE_BEFORE_MS, ListenHistory.since(0L))
        assertEquals(after, ListenHistory.since(after))
    }

    @Test fun `a skip of the tests says nothing, a song heard through them does`() {
        val during = ListenHistory.TESTS_UNTIL_MS - 3_600_000L
        val kept = ListenHistory.forTaste(
            listOf(rec("quick", Outcome.SKIPPED_EARLY, 9_000, during), rec("late", Outcome.SKIPPED, 50_000, during), rec("heard", Outcome.COMPLETED, 200_000, during)),
        )
        assertEquals(listOf("heard"), kept.map { it.trackId })
    }

    @Test fun `since the tests, a skip alone counts and a burst of them does not`() {
        val burst = (0..5).map { rec("b$it", Outcome.SKIPPED_EARLY, 3_000, after + it * 3_300L) }
        val alone = rec("alone", Outcome.SKIPPED_EARLY, 3_000, after + 600_000L)
        val long = rec("long", Outcome.SKIPPED_EARLY, 12_000, after + 5_000L)
        assertEquals(listOf("long", "alone"), ListenHistory.forTaste(burst + long + alone).map { it.trackId })
    }

    @Test fun `as they are made, the fifth skip of a burst is the first that no longer counts`() {
        val live = SkipBursts.Live()
        assertEquals(listOf(false, false, false, false, true, true), (0..5).map { live.skipped(after + it * 3_000L) })
        assertFalse(live.skipped(after + 120_000L))
    }

    @Test fun `a song buried by the tests comes back to zero, not above`() {
        val s = ListenHistory.setRight(stats(-46.8), null, now)!!
        assertEquals(0.0, s.affinityScore, 1e-9)
        assertEquals(0, s.earlySkipCount); assertEquals(0, s.consecutiveSkips); assertEquals(1, s.playCount)
    }

    @Test fun `it keeps what its skips since then cost`() {
        val owed = ListenHistory.owedSinceTests(listOf(row("s", 3_000, after), row("s", 9_000, after + 60_000), row("s", 3_000, ListenHistory.TESTS_FROM_MS + 1), row("s", 400, after)), now)
        assertEquals(2, owed.getValue("s").count)
        val s = ListenHistory.setRight(stats(-46.8), owed["s"], now)!!
        assertTrue(s.affinityScore in -4.0..-3.9)
        assertEquals(2, s.earlySkipCount)
    }

    @Test fun `a refused song, a liked score, an old one and a fair one are left as they are`() {
        assertNull(ListenHistory.setRight(stats(-20.0).copy(isDisliked = true), null, now))
        assertNull(ListenHistory.setRight(stats(4.0), null, now))
        assertNull(ListenHistory.setRight(stats(-20.0, last = ListenHistory.TESTS_FROM_MS - 1), null, now))
        assertNull(ListenHistory.setRight(stats(-2.0), PassOvers.Owed(2.5, 1), now))
    }

    @Test fun `an artist keeps the echo of the songs refused, and a blocked one everything`() {
        val a = ArtistMetaEntity(artistKey = "kim", name = "Kim", affinityScore = -42.0, affinityUpdatedAt = now)
        assertEquals(-1.5, ListenHistory.setRight(a, 0.0, 2, now)!!.affinityScore, 1e-9)
        assertNull(ListenHistory.setRight(a.copy(isBlocked = true), 0.0, 0, now))
    }

    @Test fun `flashes neither fill the history read nor push real listens out of the one kept`() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            fun run(sql: String) = db.createStatement().use { it.execute(sql) }
            fun ints(sql: String) = db.createStatement().use { st -> st.executeQuery(sql).use { rs -> generateSequence { if (rs.next()) rs.getInt(1) else null }.toList() } }
            run("CREATE TABLE reco_listens (id INTEGER PRIMARY KEY, playedMs INTEGER, endedAtMs INTEGER)")
            run("INSERT INTO reco_listens VALUES (1, 90000, 10), (2, 90000, 20)")
            for (i in 3..40) run("INSERT INTO reco_listens VALUES ($i, 300, ${i * 10})")
            run("INSERT INTO reco_listens VALUES (41, 1500, 500)")
            assertEquals(listOf(41, 2, 1), ints(HEARD_SINCE_SQL.replace("*", "id").replace(":since", "0").replace(":limit", "3")))
            run(PRUNE_LISTENS_SQL.replace(":keep", "3"))
            assertEquals(41, ints("SELECT COUNT(*) FROM reco_listens").single())
            run(PRUNE_LISTENS_SQL.replace(":keep", "1"))
            assertEquals(40, ints("SELECT COUNT(*) FROM reco_listens").single())
        }
    }
}
