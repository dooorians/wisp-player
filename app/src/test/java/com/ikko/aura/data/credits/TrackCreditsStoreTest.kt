package com.ikko.aura.data.credits

import com.ikko.aura.data.cache.RemoteCacheDao
import com.ikko.aura.data.cache.RemoteCacheEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TrackCreditsStoreTest {
    private class FakeDao(val rows: MutableMap<String, RemoteCacheEntity> = LinkedHashMap()) : RemoteCacheDao {
        override suspend fun get(key: String) = rows[key]
        override suspend fun getByPrefix(from: String, until: String) = rows.values.filter { it.key >= from && it.key < until }
        override suspend fun put(row: RemoteCacheEntity) { rows[row.key] = row }
        override suspend fun putAll(rows: List<RemoteCacheEntity>) { rows.forEach { this.rows[it.key] = it } }
        override suspend fun prune(from: String, until: String, before: Long) = 0
    }

    // On the test's clock, in a scope of its own: the store's worker never ends, and this project's backgroundScope does not run it.
    private fun TestScope.store(dao: RemoteCacheDao, read: (String) -> List<String>) =
        TrackCreditsStore(dao, read, CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob()), backlogPauseMs = 2_000L)

    @Test fun loadsWhatWasKept() = runTest {
        val dao = FakeDao(mutableMapOf("credits4:abc" to RemoteCacheEntity("credits4:abc", "Angèle\nDua Lipa", 1L)))
        val reads = ArrayList<String>()
        val s = store(dao) { reads += it; emptyList() }
        advanceUntilIdle()
        s.want("ytm:abc")
        advanceUntilIdle()
        assertEquals(listOf("Angèle", "Dua Lipa"), s.credits.value["ytm:abc"])
        assertEquals(emptyList<String>(), reads)
    }

    @Test fun readsOnceAndKeeps() = runTest {
        val dao = FakeDao()
        var reads = 0
        val s = store(dao) { reads++; listOf("Angèle", "Dua Lipa") }
        s.want("ytm:x")
        advanceUntilIdle()
        s.want("ytm:x")
        advanceUntilIdle()
        assertEquals(1, reads)
        assertEquals("Angèle\nDua Lipa", dao.rows["credits4:x"]?.value)
        assertEquals(listOf("Angèle", "Dua Lipa"), s.credits.value["ytm:x"])
    }

    @Test fun failureKeepsNothing() = runTest {
        val dao = FakeDao()
        val s = store(dao) { throw java.io.IOException("offline") }
        s.want("ytm:x")
        advanceUntilIdle()
        assertTrue(dao.rows.isEmpty())
        assertNull(s.credits.value["ytm:x"])
    }

    @Test fun onScreenBeforeBacklog() = runTest {
        val reads = ArrayList<String>()
        val s = store(FakeDao()) { reads += it; listOf("A") }
        s.backlog(listOf("ytm:a", "ytm:b"))
        s.want("ytm:c")
        advanceUntilIdle()
        assertEquals(listOf("c", "a", "b"), reads)
    }

    @Test fun onScreenQueueIsBounded() = runTest {
        val reads = ArrayList<String>()
        val s = store(FakeDao()) { reads += it; listOf("A") }
        (0 until 100).forEach { s.want("ytm:v$it") }
        advanceUntilIdle()
        assertTrue("read ${reads.size}", reads.size <= 41)
        // The last asked come first: what is on screen now.
        assertEquals("v99", reads.first())
    }

    @Test fun ignoresLocalSongs() = runTest {
        val reads = ArrayList<String>()
        val s = store(FakeDao()) { reads += it; listOf("A") }
        s.want("123")
        s.backlog(listOf("456", "sub1:abc"))
        advanceUntilIdle()
        assertEquals(emptyList<String>(), reads)
    }

    @Test fun backlogFailureRetriesWithBackoffInsteadOfBurningQueue() = runTest {
        var attempts = 0
        val s = TrackCreditsStore(
            dao = FakeDao(),
            read = { id ->
                attempts++
                if (attempts == 1) throw java.io.IOException("429")
                listOf("Artist-$id")
            },
            scope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob()),
            backlogPauseMs = 2_000L,
            enabled = { true },
            failureBackoffBaseMs = 30_000L,
            clockMs = { testScheduler.currentTime },
        )
        s.backlog(listOf("ytm:a", "ytm:b"))
        // After 10s (less than 30s backoff), it must NOT have burned through ytm:b!
        testScheduler.advanceTimeBy(10_000L)
        testScheduler.runCurrent()
        assertEquals(1, attempts)
        // After backoff expires, ytm:a is retried and succeeds, then ytm:b succeeds too.
        advanceUntilIdle()
        assertEquals(listOf("Artist-a"), s.credits.value["ytm:a"])
        assertEquals(listOf("Artist-b"), s.credits.value["ytm:b"])
        assertEquals(3, attempts)
    }

    @Test fun oneAnswerServesTheWholeAlbum() = runTest {
        val asked = ArrayList<String>()
        val s = TrackCreditsStore(
            dao = FakeDao(), read = { error("asked alone") },
            scope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob()),
            readTogether = { asked += it; mapOf("a" to listOf("Angèle"), "b" to listOf("Angèle", "Damso")) },
        )
        s.want("ytm:a")
        advanceUntilIdle()
        s.want("ytm:b")
        advanceUntilIdle()
        assertEquals(listOf("Angèle", "Damso"), s.credits.value["ytm:b"])
        assertEquals(listOf("a"), asked)
    }

    @Test fun `the rows of a list are one question, and those it leaves out are asked alone`() = runTest {
        val asked = ArrayList<List<String>>()
        val s = TrackCreditsStore(
            dao = FakeDao(), read = { error("asked alone") },
            scope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob()),
            readTogether = { ids -> asked += ids; if (ids.size == 1) mapOf(ids[0] to listOf("Seul")) else ids.filter { it != "c" }.associateWith { listOf("Angèle") } },
        )
        listOf("ytm:a", "ytm:b", "ytm:c", "ytm:d").forEach(s::want)
        advanceUntilIdle()
        assertEquals(setOf("a", "b", "c", "d"), asked[0].toSet())
        assertEquals(listOf(listOf("c")), asked.drop(1))
        assertEquals(listOf("Seul"), s.credits.value["ytm:c"])
        // The library the same way.
        s.backlog((1..60).map { "ytm:l$it" })
        advanceUntilIdle()
        assertEquals(listOf(50, 10), asked.drop(2).map { it.size })
    }

    @Test fun skipsBacklogWhileYtmDisabled() = runTest {
        val reads = ArrayList<String>()
        val s = TrackCreditsStore(
            dao = FakeDao(),
            read = { reads += it; listOf("A") },
            scope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob()),
            backlogPauseMs = 2_000L,
            enabled = { false },
            failureBackoffBaseMs = 30_000L,
            clockMs = { testScheduler.currentTime },
        )
        s.backlog(listOf("ytm:a", "ytm:b"))
        testScheduler.advanceTimeBy(10_000L)
        testScheduler.runCurrent()
        assertEquals(emptyList<String>(), reads)
    }
}
