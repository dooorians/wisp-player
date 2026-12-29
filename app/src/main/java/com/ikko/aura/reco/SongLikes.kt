package com.ikko.aura.reco

/** Tells the songs liked one by one, which are also favourites, from those liked with their whole album, which are not. Pure. */
object SongLikes {
    /** An album's songs are written one after the other, seconds at most apart; two songs liked by hand are further apart. */
    const val SAME_GESTURE_MS = 5_000L

    /** The songs of [likes] (id, when) that were liked on their own, the oldest first. */
    fun alone(likes: List<Pair<String, Long>>): List<String> {
        val sorted = likes.sortedBy { it.second }
        return sorted.filterIndexed { i, (_, at) ->
            (i == 0 || at - sorted[i - 1].second > SAME_GESTURE_MS) && (i == sorted.lastIndex || sorted[i + 1].second - at > SAME_GESTURE_MS)
        }.map { it.first }
    }
}
