package com.ikko.aura.data.home

import org.junit.Assert.assertEquals
import org.junit.Test

/** The two cards at the top of Home: what the listener puts in them, and what is there otherwise. */
class HomePicksTest {
    private val mixes = listOf("fav", "disc", "new", "night", "top")
    private val album = HomePick(HomePick.Kind.ALBUM, "42", "Smile 2", "Naomi Scott", "https://x/c.jpg", "OLAK5uy_a")
    private val playlist = HomePick(HomePick.Kind.PLAYLIST, "7", "Soirée")

    private fun shown(picks: List<HomePick?>, has: Set<String> = mixes.toSet() + album.cardId + playlist.cardId) =
        HomePicks.place(picks, mixes) { p -> p.cardId.takeIf { it in has } }.associate { it.slot to it.card }

    @Test fun `with nothing chosen the two mixes are where they were`() {
        assertEquals(mapOf(0 to "fav", 1 to "disc"), shown(HomePicks.NONE))
    }

    @Test fun `what is chosen takes its place and leaves the other alone`() {
        assertEquals(mapOf(0 to "fav", 1 to album.cardId), shown(HomePicks.put(HomePicks.NONE, mapOf(0 to "fav", 1 to "disc"), 1, album)))
        assertEquals(mapOf(0 to playlist.cardId, 1 to "disc"), shown(HomePicks.put(HomePicks.NONE, mapOf(0 to "fav", 1 to "disc"), 0, playlist)))
    }

    @Test fun `choosing what the other card shows makes them change places`() {
        assertEquals(mapOf(0 to "disc", 1 to "fav"), shown(HomePicks.put(HomePicks.NONE, mapOf(0 to "fav", 1 to "disc"), 0, HomePick.mix("disc"))))
        val both = listOf(album, playlist)
        assertEquals(
            mapOf(0 to playlist.cardId, 1 to album.cardId),
            shown(HomePicks.put(both, mapOf(0 to album.cardId, 1 to playlist.cardId), 0, playlist)),
        )
    }

    @Test fun `a playlist or an album that is gone gives its place back to a mix, never one already shown`() {
        assertEquals(mapOf(0 to "fav", 1 to "disc"), shown(listOf(playlist, null), mixes.toSet()))
        assertEquals(mapOf(0 to "disc", 1 to "fav"), shown(listOf(playlist, HomePick.mix("fav")), mixes.toSet()))
        assertEquals(mapOf(0 to "fav", 1 to "new"), shown(HomePicks.NONE, setOf("fav", "new")))
        assertEquals(mapOf(0 to "fav"), shown(HomePicks.NONE, setOf("fav")))
    }

    @Test fun `what is saved is read back, and what cannot be read is an empty place`() {
        assertEquals(listOf(album, null), HomePicks.decode(HomePicks.encode(listOf(album, null))))
        assertEquals(listOf(playlist, HomePick.mix("top")), HomePicks.decode(HomePicks.encode(listOf(playlist, HomePick.mix("top")))))
        assertEquals(HomePicks.NONE, HomePicks.decode(null))
        assertEquals(HomePicks.NONE, HomePicks.decode("n'importe quoi"))
        assertEquals(listOf(null, HomePick.mix("fav")), HomePicks.decode("""[{"k":"AUTRE","id":"1"},{"k":"MIX","id":"fav"}]"""))
    }
}
