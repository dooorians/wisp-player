package com.ikko.aura.reco

/**
 * Songs passed over: left in under [ListenRules.GLANCE_MS], as when going through a list with "next". They say nothing of the song,
 * and are no longer written; those written before (as early skips) are read as nothing, and what they cost is given back once. Pure.
 */
object PassOvers {
    /** One written listen, as much of it as the repair needs. */
    data class Listen(val trackId: String, val outcome: String, val playedMs: Long, val endedAtMs: Long)

    /** What the passes over one song took from it: [points] (faded to now) and how many there were. */
    data class Owed(val points: Double, val count: Int)

    fun isPassOver(outcome: String, playedMs: Long): Boolean =
        outcome == Outcome.SKIPPED_EARLY.name && playedMs < ListenRules.GLANCE_MS

    /** By song: what its passes over cost, each faded from when it was made to [nowMs], as the score itself fades. */
    fun owed(listens: List<Listen>, nowMs: Long): Map<String, Owed> {
        val out = HashMap<String, Owed>()
        for (l in listens) {
            if (!isPassOver(l.outcome, l.playedMs)) continue
            val points = -RecommendationConfig.INSTANT_SKIP * AffinityDecay.factor(l.endedAtMs, nowMs)
            out.merge(l.trackId, Owed(points, 1)) { a, b -> Owed(a.points + b.points, a.count + b.count) }
        }
        return out
    }

    /** [s] with what [o] took given back: its score, its early skips, its plays, and no run of skips left. */
    fun repair(s: TrackStatsEntity, o: Owed, nowMs: Long): TrackStatsEntity = s.copy(
        affinityScore = AffinityDecay.of(s.affinityScore, s.scoreClock, nowMs) + o.points,
        affinityAtMs = nowMs,
        earlySkipCount = (s.earlySkipCount - o.count).coerceAtLeast(0),
        playCount = (s.playCount - o.count).coerceAtLeast(0),
        consecutiveSkips = 0,
    )

    /**
     * The artists the listener plays themself (finished or mostly heard, started by them or from their queue, not by the autoplay), at least
     * [minPlays] times: those whose old penalties are let go (see [forgive]). Keys as the scores keep them.
     */
    fun playedArtists(listens: List<Played>, minPlays: Int): Set<String> {
        val count = HashMap<String, Int>()
        for (l in listens) {
            if (l.outcome != Outcome.COMPLETED.name && l.outcome != Outcome.PARTIAL.name) continue
            if (l.origin == PlayOrigin.AUTOPLAY.name) continue
            val keys = (ArtistNames.split(l.artist) + ArtistNames.primaryKey(l.artist)).filter { it.isNotEmpty() }.toSet()
            for (k in keys) count.merge(k, 1, Int::plus)
        }
        return count.filterValues { it >= minPlays }.keys
    }

    /** One written listen, as much of it as [playedArtists] needs. */
    data class Played(val artist: String, val outcome: String, val origin: String)

    /**
     * A song of an artist the listener plays, left below zero by skips the history no longer holds (a flood of passes over pruned it before
     * December 8): set back to zero, its run of skips forgotten. A song refused by name keeps its refusal; what is above zero is kept.
     */
    fun forgive(s: TrackStatsEntity, played: Set<String>, nowMs: Long): TrackStatsEntity? {
        if (s.isDisliked || s.artistKey !in played) return null
        if (AffinityDecay.of(s.affinityScore, s.scoreClock, nowMs) >= 0.0) return null
        return s.copy(affinityScore = 0.0, affinityAtMs = nowMs, consecutiveSkips = 0)
    }
}
