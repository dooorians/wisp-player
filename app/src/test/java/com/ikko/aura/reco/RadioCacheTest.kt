package com.ikko.aura.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RadioCacheTest {
    private var clock = 0L
    private val cache = RadioCache<String>(ttlMs = 1_000L, maxSeeds = 2, now = { clock })

    @Test fun `what was kept comes back`() {
        cache.put("seed", listOf("a", "b"))
        assertEquals(listOf("a", "b"), cache.get("seed"))
    }

    @Test fun `nothing kept past its time`() {
        cache.put("seed", listOf("a"))
        clock = 1_001L
        assertNull(cache.get("seed"))
    }

    @Test fun `an empty answer is not kept`() {
        cache.put("seed", emptyList())
        assertNull(cache.get("seed"))
    }

    @Test fun `the least recently used seed goes first`() {
        cache.put("one", listOf("1"))
        cache.put("two", listOf("2"))
        cache.get("one")
        cache.put("three", listOf("3"))
        assertNull(cache.get("two"))
        assertEquals(listOf("1"), cache.get("one"))
        assertEquals(listOf("3"), cache.get("three"))
    }
}
