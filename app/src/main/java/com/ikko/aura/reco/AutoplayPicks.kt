package com.ikko.aura.reco

import kotlin.random.Random

/**
 * What the automatic playback of similar music starts from, and the order it plays in.
 *
 * It starts from what the listener put in the queue themself (a song, an album, a playlist), never from what it added: each batch used to
 * be found from the last song of the queue, its own last pick, so the station drifted away from the playlist, and a recommendation the
 * listener chose became the new start. A playlist counts as a whole: its songs heard so far, a few of them each time, of different artists.
 *
 * Pure, so it can be checked without a device.
 */
object AutoplayPicks {
    /** How many of the songs heard so far a batch may start from. */
    const val SEED_POOL = 25

    /** How many of them one batch starts from. */
    const val SEEDS_PER_BATCH = 3

    /** At most this many songs of one artist in a batch. */
    const val MAX_PER_ARTIST = 2

    /**
     * The songs a batch may start from: those the listener queued (not [isAutoplay]) up to the one playing, the last [SEED_POOL] of them.
     * When none of them has played yet (the queue starts on a recommendation), the first ones queued.
     */
    fun <T> seedPool(queue: List<T>, currentIndex: Int, isAutoplay: (Int) -> Boolean): List<T> {
        val own = queue.indices.filter { !isAutoplay(it) }
        if (own.isEmpty()) return emptyList()
        val heard = own.filter { it <= currentIndex }
        val chosen = if (heard.isNotEmpty()) heard.takeLast(SEED_POOL) else own.take(SEED_POOL)
        return chosen.map { queue[it] }
    }

    /** [n] songs of the pool to start a batch from, each of another artist when the pool has that many. */
    fun <T> pickSeeds(pool: List<T>, artistOf: (T) -> String, n: Int = SEEDS_PER_BATCH, rng: Random = Random.Default): List<T> {
        if (pool.isEmpty() || n <= 0) return emptyList()
        val shuffled = pool.shuffled(rng)
        val byArtist = shuffled.distinctBy(artistOf)
        return (byArtist + shuffled.filter { it !in byArtist }).take(n)
    }

    /** The lists found from each seed, one of each in turn, so no seed's station plays as a block. */
    fun <T> interleave(lists: List<List<T>>): List<T> {
        val out = ArrayList<T>(lists.sumOf { it.size })
        var i = 0
        while (lists.any { i < it.size }) {
            for (l in lists) if (i < l.size) out += l[i]
            i++
        }
        return out
    }

    /**
     * [count] of [candidates] in an order where no song follows one of the same artist or the same album ([previous] is the song the batch
     * goes after), with at most [MAX_PER_ARTIST] of an artist. A song that cannot be placed so is left out, never put next to its own.
     * An empty album key is no album.
     */
    fun <T> spread(
        previous: T?,
        candidates: List<T>,
        count: Int,
        artistOf: (T) -> String,
        albumOf: (T) -> String,
        maxPerArtist: Int = MAX_PER_ARTIST,
    ): List<T> {
        val left = candidates.toMutableList()
        val out = ArrayList<T>(count)
        val perArtist = HashMap<String, Int>()
        var last = previous
        while (out.size < count && left.isNotEmpty()) {
            val i = left.indexOfFirst { c ->
                val artist = artistOf(c)
                (perArtist[artist] ?: 0) < maxPerArtist && (last == null || !sameNeighbour(last, c, artistOf, albumOf))
            }
            if (i < 0) break
            val next = left.removeAt(i)
            perArtist.merge(artistOf(next), 1, Int::plus)
            out += next
            last = next
        }
        return out
    }

    private fun <T> sameNeighbour(a: T, b: T, artistOf: (T) -> String, albumOf: (T) -> String): Boolean {
        val artistA = artistOf(a)
        if (artistA.isNotEmpty() && artistA == artistOf(b)) return true
        val albumA = albumOf(a)
        return albumA.isNotEmpty() && albumA == albumOf(b)
    }
}
