package com.ikko.aura.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pages of artists opened one from the other: each return is that of its own page. */
class TripsOfPagesTest {
    private val route = "ytm_artist/{name}"
    private val stack = mutableListOf<String>()
    private val hero = HeroState().apply { entryGone = { it !in stack } }

    private fun open(name: String) {
        assertTrue(hero.begin(key = "artist:$name", uri = null, cacheKey = null, cover = HeroAnchor(), radiusPx = 0f, title = null, sub = null))
        stack += name
        hero.claim(name, route, null)
    }

    private fun back() {
        hero.leave(stack.last(), route, null)
        stack.removeAt(stack.lastIndex)
        stack.lastOrNull()?.let { hero.claim(it, route, null) }
    }

    @Test fun `a second back before the first return has ended closes the second page`() {
        open("a"); hero.settle(); open("b"); hero.settle()
        back()
        assertEquals("artist:b", hero.key)
        back()
        assertEquals("artist:a", hero.key)
        assertEquals(HeroPhase.Closing, hero.phase)
        hero.reset()
        assertEquals(HeroPhase.Idle, hero.phase)
    }

    @Test fun `a page already gone does not close the one on the screen`() {
        open("a"); hero.settle(); open("b"); hero.settle()
        back(); hero.reset()
        assertEquals("artist:a", hero.key)
        assertFalse(hero.matchesEntry(route, null, "b"))
        assertTrue(hero.matchesEntry(route, null, "a"))
    }

    @Test fun `the trip of a page left without its return goes with the one over it`() {
        open("a"); hero.settle(); open("b"); hero.settle(); open("c"); hero.settle()
        back()
        stack.remove("b")
        hero.reset()
        assertEquals("artist:a", hero.key)
    }

    @Test fun `a page that is replaced by another keeps its trip`() {
        open("a"); hero.settle()
        stack[0] = "a2"
        hero.claim("a2", route, null)
        back()
        assertEquals(HeroPhase.Closing, hero.phase)
    }

    @Test fun `the return under way is not cut by the back that began it`() {
        open("a"); hero.settle(); open("b"); hero.settle()
        hero.startClosing()
        hero.leave("b", route, null)
        assertEquals("artist:b", hero.key)
    }
}
