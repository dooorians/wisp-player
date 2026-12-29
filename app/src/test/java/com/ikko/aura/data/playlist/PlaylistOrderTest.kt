package com.ikko.aura.data.playlist

import com.ikko.aura.data.model.Track
import com.ikko.aura.ui.components.rowsPassed
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistOrderTest {
    private val uri = android.net.TestUri.INSTANCE
    private fun t(id: String, title: String, artist: String, ms: Long) =
        Track(id = id, title = title, artist = artist, album = "", albumId = 0L, artistId = 0L, durationMs = ms, artworkUri = null, contentUri = uri)

    private val a = t("a", "Zèbre", "élan", 300)
    private val b = t("b", "Été", "Beta", 100)
    private val c = t("c", "abricot", "alpha", 200)
    private val all = listOf(a, b, c)
    private fun ids(sort: PlaylistSort) = sortedForPlaylist(all, mapOf("a" to 5L, "b" to 9L, "c" to 5L), sort).joinToString("") { it.id }

    @Test fun `each order, accents and capitals aside`() {
        assertEquals("abc", ids(PlaylistSort.MANUAL))
        assertEquals("cba", ids(PlaylistSort.TITLE))
        assertEquals("cba", ids(PlaylistSort.ARTIST))
        assertEquals("bca", ids(PlaylistSort.DURATION))
    }

    @Test fun `songs added together keep the playlist's order`() = assertEquals("bac", ids(PlaylistSort.ADDED))

    @Test fun `an unknown order is the playlist's own`() {
        assertEquals(PlaylistSort.MANUAL, PlaylistSort.of(null))
        assertEquals(PlaylistSort.MANUAL, PlaylistSort.of("AUTRE"))
        assertEquals(PlaylistSort.ARTIST, PlaylistSort.of("ARTIST"))
    }

    @Test fun `a new order keeps what the screen does not show in its place, and loses nothing`() {
        assertEquals(listOf("c", "gone", "a", "b"), reorderedIds(listOf("a", "gone", "b", "c"), listOf("c", "a", "b")))
        assertEquals(listOf("b", "a", "new"), reorderedIds(listOf("a", "b", "new"), listOf("b", "a")))
        assertEquals(listOf("b", "a"), reorderedIds(listOf("a", "b"), listOf("removed", "b", "b", "a")))
    }

    @Test fun `songs being arranged follow what the playlist becomes`() {
        assertEquals(listOf(c, a, b), arrangedBy(listOf("c", "a"), all))
        assertEquals(listOf(c, a), arrangedBy(listOf("c", "b", "a"), listOf(a, c)))
    }

    @Test fun `a row passes another a little after the half, both ways`() {
        assertEquals(0, rowsPassed(55f, 100))
        assertEquals(1, rowsPassed(62f, 100))
        assertEquals(-1, rowsPassed(-62f, 100))
        assertEquals(0, rowsPassed(62f - 100f, 100))
        assertEquals(3, rowsPassed(290f, 100))
        assertEquals(0, rowsPassed(290f, 0))
    }
}
