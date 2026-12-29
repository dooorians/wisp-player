package com.ikko.aura.reco

import com.ikko.aura.source.ytm.Pace
import com.ikko.aura.source.ytm.YtmDoor
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ce qu'un renouvellement a le temps de demander, au vrai rythme laissé à YouTube, avec une horloge simulée. */
class QueryOrderTest {
    private val own = List(46) { RecoQuery.ByArtist("Own $it", 0.8) }
    private val closeTo = List(14) { RecoQuery.SimilarTo("Song $it", "Own $it", 0.8) }
    private val newest = List(16) { RecoQuery.ByArtist("Own $it", 0.8, "new song") }
    private val few = List(3) { RecoQuery.ByGenre("genre $it", 0.3) } + List(3) { RecoQuery.ByMood("mood $it", Mood.NIGHT) }
    private val recent = List(64) { RecoQuery.ByArtist("Recent ${it / 2}", 0.6, "Title $it") }
    private val similar = List(70) { RecoQuery.SimilarArtist("Close $it", "Own 0", 0.6) }
    private val plan = own + closeTo + newest + few

    /** Une source au rythme de YouTube : « proche de » lui coûte deux demandes, une recherche une seule. */
    private class Paced(private val scope: TestScope) : CandidateSource {
        private val pace = Pace(YtmDoor.BURST, YtmDoor.PER_SECOND) { scope.currentTime }
        val asked = ArrayList<String>()
        var sent = 0
        override val id = "ytm"
        override val name = "ytm"
        override suspend fun available() = true
        override suspend fun turn() { while (true) { val wait = pace.waitMs(8); if (wait == 0L) return; delay(wait) } }
        override suspend fun search(query: String, provenance: Provenance): List<Candidate> { pace.spend(); sent++; asked += query; delay(400); return emptyList() }
        override suspend fun related(title: String, artist: String, provenance: Provenance): List<Candidate> { pace.spend(); pace.spend(); sent += 2; asked += "related $title"; delay(800); return emptyList() }
        override suspend fun verify(candidate: Candidate) = Verification(true)
    }

    @Test fun `every kind of question gets its share of the time`() = runTest {
        val was = Paced(this).also { CandidateGatherer.gather(listOf(it), plan + recent + similar) }
        val now = Paced(this).also { CandidateGatherer.gather(listOf(it), QueryOrder.fair(plan, recent, similar)) }
        val before = was.asked
        val after = now.asked
        fun List<String>.of(start: String) = count { it.startsWith(start) }
        println("artistes proches interroges : ${before.of("Close")} avant, ${after.of("Close")} apres ; sorties ${before.of("Recent")} -> ${after.of("Recent")} ; ambiances ${before.of("mood")} -> ${after.of("mood")} ; demandes envoyees ${was.sent} -> ${now.sent}")
        assertTrue("avant ${before.of("Close")}", before.of("Close") < 10)
        assertTrue("apres ${after.of("Close")}", after.of("Close") >= 35)
        assertTrue(after.of("Recent") >= 30)
        assertEquals(6, after.of("mood") + after.of("genre"))
        // Pas une demande de plus à YouTube.
        assertTrue("${now.sent} contre ${was.sent}", now.sent <= was.sent + 2)
    }

    @Test fun `each group keeps its own order, and nothing is asked twice`() {
        val out = QueryOrder.fair(plan, recent, similar + similar)
        assertEquals(out.size, out.distinctBy { it.javaClass to it.text.lowercase() }.size)
        assertEquals(similar, out.filterIsInstance<RecoQuery.SimilarArtist>())
        assertEquals(few, out.take(few.size))
    }

    @Test fun `an artist whose releases are known by title is not searched for new songs`() {
        val out = QueryOrder.fair(newest, listOf(RecoQuery.ByArtist("Own 3", 0.8, "Their new single")), emptyList())
        assertTrue(out.none { it.text == "Own 3 new song" })
        assertTrue(out.any { it.text == "Own 4 new song" })
    }
}
