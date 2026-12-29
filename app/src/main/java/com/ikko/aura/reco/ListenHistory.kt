package com.ikko.aura.reco

/**
 * What of the written history speaks of the listener's taste. Nothing is deleted: the rows stay, they are only not read as taste. Pure.
 *
 * From December 8 to 17, 2026 the app was being tested: songs were skipped by the thousand, and the listens of that time had already
 * been put aside. They stay aside: nothing before [SET_ASIDE_BEFORE_MS] comes back, and no skip made during the tests is a refusal.
 */
object ListenHistory {
    /** December 8, 2026, 00:00 in Paris. */
    const val TESTS_FROM_MS = 1_796_684_400_000L
    /** December 10, 2026, 17:49: where the history the profile was read from began when its limit started counting real listens only. */
    const val SET_ASIDE_BEFORE_MS = 1_796_921_386_498L
    /** December 18, 2026, 00:00 in Paris. */
    const val TESTS_UNTIL_MS = 1_797_548_400_000L

    /** From when to read, for something that asks for [sinceMs]. */
    fun since(sinceMs: Long): Long = maxOf(sinceMs, SET_ASIDE_BEFORE_MS)

    /** [listens] without the skips that say nothing: those of the tests, and those made while going through a list (see [SkipBursts]). */
    fun forTaste(listens: List<ListenRecord>): List<ListenRecord> {
        val times = SkipBursts.times(listens.map { Triple(it.outcome.name, it.playedMs, it.atMs) })
        return listens.filterNot { l ->
            val skip = l.outcome == Outcome.SKIPPED || l.outcome == Outcome.SKIPPED_EARLY
            (skip && l.atMs in TESTS_FROM_MS until TESTS_UNTIL_MS) ||
                (SkipBursts.isShortSkip(l.outcome.name, l.playedMs) && SkipBursts.inBurst(times, l.atMs))
        }
    }

    /** What the early skips made since the tests took from each song, by its id: all that a song never refused still owes. */
    fun owedSinceTests(listens: List<PassOvers.Listen>, nowMs: Long): Map<String, PassOvers.Owed> {
        val times = SkipBursts.times(listens.map { Triple(it.outcome, it.playedMs, it.endedAtMs) })
        val out = HashMap<String, PassOvers.Owed>()
        for (l in listens) {
            if (l.outcome != Outcome.SKIPPED_EARLY.name || l.playedMs < ListenRules.GLANCE_MS || l.endedAtMs < TESTS_UNTIL_MS) continue
            if (SkipBursts.isShortSkip(l.outcome, l.playedMs) && SkipBursts.inBurst(times, l.endedAtMs)) continue
            val cost = if (l.playedMs < RecommendationConfig.INSTANT_SKIP_MS) RecommendationConfig.INSTANT_SKIP else RecommendationConfig.QUICK_SKIP
            val points = -cost * AffinityDecay.factor(l.endedAtMs, nowMs)
            out.merge(l.trackId, PassOvers.Owed(points, 1)) { a, b -> PassOvers.Owed(a.points + b.points, a.count + b.count) }
        }
        return out
    }

    /**
     * A song left below zero by the tests, set back to what its skips since then cost ([owed]): never above zero, unless it is liked. Null
     * when there is nothing to change: a song refused by name, one above zero, or one not touched since before the tests.
     */
    fun setRight(s: TrackStatsEntity, owed: PassOvers.Owed?, nowMs: Long): TrackStatsEntity? {
        if (s.isDisliked || s.lastPlayedTimestamp < TESTS_FROM_MS) return null
        val now = AffinityDecay.of(s.affinityScore, s.scoreClock, nowMs)
        val fair = (if (s.isLiked) RecommendationConfig.LIKE else 0.0) - (owed?.points ?: 0.0)
        if (now >= 0.0 || now >= fair) return null
        val early = minOf(s.earlySkipCount, owed?.count ?: 0)
        return s.copy(
            affinityScore = fair,
            affinityAtMs = nowMs,
            earlySkipCount = early,
            playCount = (s.playCount - (s.earlySkipCount - early)).coerceAtLeast(maxOf(s.completedCount, early)),
            consecutiveSkips = minOf(s.consecutiveSkips, early),
        )
    }

    /** The same for an artist: what is left is the echo of the skips since the tests ([owedPoints]) and of the [refused] songs. */
    fun setRight(a: ArtistMetaEntity, owedPoints: Double, refused: Int, nowMs: Long): ArtistMetaEntity? {
        if (a.isBlocked || a.affinityUpdatedAt < TESTS_FROM_MS) return null
        val now = AffinityDecay.of(a.affinityScore, a.affinityUpdatedAt, nowMs)
        val fair = RecommendationConfig.ARTIST_ECHO * (refused * RecommendationConfig.INSTANT_SKIP - owedPoints)
        if (now >= 0.0 || now >= fair) return null
        return a.copy(affinityScore = fair, affinityUpdatedAt = nowMs)
    }
}

/** Songs left one after the other within seconds: the listener is looking for something, or trying the app, not refusing each of them. Pure. */
object SkipBursts {
    const val WINDOW_MS = 20_000L
    /** With this many other short skips within [WINDOW_MS], a short skip is part of a burst. */
    const val MIN_OTHERS = 4

    fun isShortSkip(outcome: String, playedMs: Long): Boolean =
        outcome == Outcome.SKIPPED_EARLY.name && playedMs < RecommendationConfig.INSTANT_SKIP_MS

    /** When the short skips of [listens] (outcome, played, ended at) were made, in order. */
    fun times(listens: List<Triple<String, Long, Long>>): LongArray =
        listens.filter { isShortSkip(it.first, it.second) }.map { it.third }.toLongArray().also { it.sort() }

    /** Whether the short skip made at [atMs], itself among [times], has [MIN_OTHERS] others around it. */
    fun inBurst(times: LongArray, atMs: Long): Boolean {
        fun firstFrom(t: Long): Int {
            val i = times.binarySearch(t)
            if (i < 0) return -i - 1
            var first = i
            while (first > 0 && times[first - 1] == t) first--
            return first
        }
        return firstFrom(atMs + WINDOW_MS + 1) - firstFrom(atMs - WINDOW_MS) - 1 >= MIN_OTHERS
    }

    /** The same, as the skips are made: only those before can be known. */
    class Live {
        private val recent = ArrayDeque<Long>()

        /** A short skip has just been made at [atMs]; true when it continues a burst. */
        fun skipped(atMs: Long): Boolean {
            while (recent.isNotEmpty() && atMs - recent.first() > WINDOW_MS) recent.removeFirst()
            return (recent.size >= MIN_OTHERS).also { recent.addLast(atMs) }
        }
    }
}
