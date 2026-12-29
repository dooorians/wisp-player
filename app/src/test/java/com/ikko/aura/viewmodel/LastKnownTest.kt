package com.ikko.aura.viewmodel

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LastKnownTest {
    @Before fun nothingKnown() = LastKnown.clear()

    @Test fun `a page opened again begins on what it last showed`() = runBlocking {
        val first = CoroutineScope(Dispatchers.Unconfined)
        val before = flowOf(true).stateInFromLast(first, "switch", false)
        assertFalse(before.value)
        assertTrue(before.first { it })
        first.cancel()
        // The value has not been read again yet: a page made now must not say the opposite for a frame.
        val again = CoroutineScope(Dispatchers.Unconfined)
        assertTrue(emptyFlow<Boolean>().stateInFromLast(again, "switch", false).value)
        assertEquals("rien", emptyFlow<String>().stateInFromLast(again, "other", "rien").value)
        again.cancel()
    }
}
