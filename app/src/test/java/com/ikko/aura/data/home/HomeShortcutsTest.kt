package com.ikko.aura.data.home

import com.ikko.aura.data.RecentShortcutKey
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.playlist.PlaylistSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeShortcutsTest {
    private fun album(id: Long, title: String = "T$id", remote: String? = null) =
        Album(id = id, title = title, artist = "A", artistId = 3, artworkUri = null, trackCount = 9, year = 2001, remoteId = remote)

    private val cards = ((1L..6L).map { HomeShortcuts.of(album(it)) } +
        HomeShortcut(RecentShortcutKey.playlist(-2), "Favoris", playlist = PlaylistSummary(-2, "Favoris", 0)) +
        HomeShortcut(RecentShortcutKey.artist("Air"), "Air")).associateBy { it.key }

    private fun keys(list: List<HomeShortcut>) = list.map { it.key }

    @Test fun `pinned first, then the recents, never twice`() {
        val out = HomeShortcuts.arrange(listOf("playlist:-2", "album:2"), listOf("album:1", "album:2", "artist:Air", "album:3"), emptyList(), cards::get)
        assertEquals(listOf("playlist:-2", "album:2", "album:1", "artist:Air"), keys(out))
    }

    @Test fun `what is gone leaves its place, and the albums played last fill the rest`() {
        val out = HomeShortcuts.arrange(listOf("playlist:99"), listOf("album:1"), listOf(album(1), album(4), album(5), album(6)), cards::get)
        assertEquals(listOf("album:1", "album:4", "album:5", "album:6"), keys(out))
    }

    @Test fun `the files and the stream of one album are one shortcut`() {
        val out = HomeShortcuts.arrange(emptyList(), listOf("album:1"), listOf(album(77, title = "t1", remote = "x"), album(4)), cards::get)
        assertEquals(listOf("album:1", "album:4"), keys(out))
    }

    @Test fun `the places hold while all of them can stay`() {
        val shown = listOf("album:3", "album:1", "artist:Air", "album:2").map(cards::getValue)
        assertEquals(keys(shown), keys(HomeShortcuts.hold(shown, cards::get)!!))
        assertNull(HomeShortcuts.hold(shown) { if (it == "artist:Air") null else cards[it] })
        assertNull(HomeShortcuts.hold(shown.take(3), cards::get))
    }

    @Test fun `written and read back`() {
        val list = listOf(
            HomeShortcuts.of(album(5, remote = "MPREb_1")),
            HomeShortcut("playlist:8", "Boulot", playlist = PlaylistSummary(8, "Boulot", 12, coverUris = listOf("u1", "u2")), customCover = "c"),
            HomeShortcut(RecentShortcutKey.artist("Air"), "Air"),
        )
        assertEquals(list, HomeShortcuts.decode(HomeShortcuts.encode(list)) { null })
        assertEquals(emptyList<HomeShortcut>(), HomeShortcuts.decode("abîmé") { null })
    }
}
