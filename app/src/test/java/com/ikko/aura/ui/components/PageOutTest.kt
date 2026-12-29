package com.ikko.aura.ui.components

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** The page that leaves (see [HeroState.pageOut]). */
class PageOutTest {
    @Test
    fun aReturnThatHasNotStartedItsClockDoesNotReadTheLastOnes() = runBlocking {
        val hero = HeroState()
        hero.contentOut.snapTo(1f)
        assertEquals("the last return's end", 0f, hero.pageOut(), 0f)
        hero.returnRunning = true
        assertEquals(1f, hero.pageOut(), 0f)
        hero.contentOut.snapTo(0.4f)
        assertEquals(0.4f, hero.pageOut(), 0f)
    }
}
