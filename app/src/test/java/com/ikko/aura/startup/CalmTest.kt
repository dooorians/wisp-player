package com.ikko.aura.startup

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CalmTest {
    @Test fun workGivesWayToATouchMadeSinceItBegan() {
        assertTrue(Calm.mustPause(now = 2_000, startedAt = 1_000, lastTouchAt = 1_500, quietMs = 900))
        assertFalse("resumes once left alone", Calm.mustPause(now = 2_400, startedAt = 1_000, lastTouchAt = 1_500, quietMs = 900))
        assertFalse("not to the touch that began it", Calm.mustPause(now = 1_100, startedAt = 1_000, lastTouchAt = 900, quietMs = 900))
    }

    @Test fun beforeHomeIsSettledEveryValueGoesThrough() = runTest {
        val stock = MutableStateFlow(listOf(0))
        val seen = ArrayList<List<Int>>()
        val job = launch { stock.whenCalm(2_000, settled = { false }, calm = { error("not asked") }).collect { seen += it } }
        runCurrent()
        stock.value = listOf(1); runCurrent()
        stock.value = listOf(2); runCurrent()
        assertEquals(listOf(listOf(0), listOf(1), listOf(2)), seen)
        job.cancel()
    }

    @Test fun onceSettledTheBatchesAreTakenTogetherAndOnlyWhenCalm() = runTest {
        val stock = MutableStateFlow(listOf(0))
        val calm = CompletableDeferred<Unit>()
        val seen = ArrayList<List<Int>>()
        val job = launch { stock.whenCalm(2_000, settled = { true }, calm = { calm.await() }).collect { seen += it } }
        runCurrent()
        assertEquals("the first is not held back", listOf(listOf(0)), seen)
        for (i in 1..5) { stock.value = listOf(i); advanceTimeBy(300) }
        advanceTimeBy(10_000)
        assertEquals("nothing while the screen is used", listOf(listOf(0)), seen)
        calm.complete(Unit)
        advanceTimeBy(10_000)
        assertEquals("then the last one, once", listOf(listOf(0), listOf(5)), seen)
        job.cancel()
    }
}
