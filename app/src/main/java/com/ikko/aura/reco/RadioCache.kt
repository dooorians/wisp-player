package com.ikko.aura.reco

/**
 * What a source's radio proposed for a song, kept for a while: the automatic playback starts every batch from a few songs of what the listener
 * queued (see [AutoplayPicks]), the same ones again and again, and each used to cost a search and a radio over the network every time. Kept
 * [ttlMs], at most [maxSeeds] songs (the least recently used goes). What was proposed is filtered again at every use (what the queue holds,
 * what the listener refused), so a list kept stays right; when what is left of it is not enough, the radio is asked again.
 *
 * Thread-safe; the clock is given so it can be checked without a device.
 */
class RadioCache<T>(
    private val ttlMs: Long = TTL_MS,
    private val maxSeeds: Int = MAX_SEEDS,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private class Entry<T>(val items: List<T>, val atMs: Long)

    private val map = object : LinkedHashMap<String, Entry<T>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry<T>>?) = size > maxSeeds
    }

    /** What was kept for [seedId], or null when nothing is, or it is older than [ttlMs]. */
    @Synchronized
    fun get(seedId: String): List<T>? {
        val e = map[seedId] ?: return null
        if (now() - e.atMs > ttlMs) {
            map.remove(seedId)
            return null
        }
        return e.items
    }

    /** Keeps [items] for [seedId] (nothing when empty: an answer that found nothing is asked again next time). */
    @Synchronized
    fun put(seedId: String, items: List<T>) {
        if (items.isEmpty()) return
        map[seedId] = Entry(items, now())
    }

    companion object {
        const val TTL_MS = 30 * 60_000L
        const val MAX_SEEDS = 40
    }
}
