package com.ikko.aura.net

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DiskCacheTest {
    private val dir = Files.createTempDirectory("diskcache").toFile().apply { deleteOnExit() }
    private var now = 1_700_000_000_000L

    @Test fun `keeps a body with the time it was saved`() {
        val cache = DiskCache(dir, now = { now })
        cache.put("https://a/1", "hello\nworld")
        val entry = cache.get("https://a/1")
        assertEquals("hello\nworld", entry?.body)
        assertEquals(now, entry?.savedAt)
        assertNull(cache.get("https://a/2"))
    }

    @Test fun `a long body is kept compressed, and one saved plain before is still read`() {
        val cache = DiskCache(dir, now = { now })
        val body = "{" + "réponse de la source, ".repeat(2_000) + "}"
        cache.put("long", body)
        val file = dir.listFiles()!!.single { it.length() > 0 && it.readText().startsWith("$now") && it.length() < body.length / 10 }
        assertEquals(body, cache.get("long")?.body)
        file.writeText("$now\n$body")
        assertEquals(body, cache.get("long")?.body)
        assertEquals(now, cache.get("long")?.savedAt)
    }

    @Test fun `the size is still held after many writes`() {
        val cache = DiskCache(dir, maxBytes = 1_000, now = { now })
        repeat(60) { now += 1_000; cache.put("k$it", "y".repeat(100)) }
        assertEquals(true, dir.listFiles()!!.sumOf { it.length() } <= 1_000)
        assertNotNull(cache.get("k59"))
        assertNull(cache.get("k0"))
    }

    @Test fun `once full it makes room for many writes, not for one`() {
        val cache = DiskCache(dir, maxBytes = 16_000, now = { now })
        // A body that weighs exactly 100 with its date: 160 of them fill it, the next one overflows.
        repeat(161) { now += 1_000; cache.put("k$it", "y".repeat(86)) }
        assertEquals(15_000L, dir.listFiles()!!.sumOf { it.length() })
        assertNotNull(cache.get("k160"))
    }

    @Test fun `drops the least recently used past its size`() {
        val cache = DiskCache(dir, maxBytes = 250, now = { now })
        val body = "x".repeat(100)
        cache.put("a", body)
        now += 10_000; cache.put("b", body)
        now += 10_000; cache.get("a") // read again: now the most recent
        now += 10_000; cache.put("c", body)
        assertNull(cache.get("b"))
        assertNotNull(cache.get("a"))
        assertNotNull(cache.get("c"))
    }
}
