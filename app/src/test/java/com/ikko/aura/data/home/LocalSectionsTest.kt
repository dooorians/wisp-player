package com.ikko.aura.data.home

import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Home without the recommendations: the listener's own albums, a row only where they fill it. */
class LocalSectionsTest {
    private val uri = android.net.TestUri.INSTANCE
    private val day = 86_400_000L
    private val now = 1_790_000_000_000L

    private fun album(id: Long, artist: String, year: Int = 0) = Album(id, "Album $id", artist, 0, null, 1, year)
    private fun song(a: Album, added: Long = 0L) =
        Track(id = "s${a.id}", title = "s", artist = a.artist, album = a.title, artistId = 0, albumId = a.id, artworkUri = null, contentUri = uri, durationMs = 1, year = a.year, addedAtSec = added)

    private fun shelf(albums: List<Album>, added: Boolean = false, genres: Map<String, String> = emptyMap(), plays: Map<Long, Int> = emptyMap(), last: Map<Long, Long> = emptyMap(), seed: Long = 1) =
        LocalShelf(albums, albums.associate { it.id to listOf(song(it, if (added) it.id else 0L)) }, plays, last, genres, emptyList(), now, 2026, seed)

    @Test fun `a library too small for a line has no row at all`() {
        assertTrue(LocalSections.arrange(shelf(listOf(album(1, "A", 2026), album(2, "B", 2026)), added = true)).isEmpty())
    }

    @Test fun `every row is a full line, and an album shows once`() {
        val albums = (1L..60L).map { album(it, "Artist ${it % 14}", 1980 + (it % 47).toInt()) }
        val genres = albums.associate { "s${it.id}" to listOf("K-Pop", "Rock", "Jazz", "House", "Folk")[(it.id % 5).toInt()] }
        for (seed in 0L..30L) {
            val rows = LocalSections.arrange(shelf(albums, added = true, genres = genres, plays = mapOf(1L to 4, 2L to 1), last = mapOf(1L to now), seed = seed))
            assertTrue("rows ${rows.map { it.id }}", rows.size >= 8)
            assertTrue(rows.all { it.albums.size == HomeSections.PER_ROW })
            val shown = rows.flatMap { r -> r.albums.map { it.key } }
            assertEquals(shown.size, shown.toSet().size)
            assertEquals(rows.size, rows.map { it.id }.toSet().size)
            assertTrue(rows.flatMap { it.albums }.all { it.album != null })
        }
    }

    @Test fun `a row holds only what its title says`() {
        val albums = (1L..4L).map { album(it, "Björk", 1995) } + (5L..8L).map { album(it, "X$it", 2026) } + (9L..12L).map { album(it, "Y$it") }
        val genres = (9L..12L).associate { "s$it" to "Trip Hop" }
        val rows = LocalSections.arrange(shelf(albums, genres = genres)).associateBy { it.id }
        assertTrue(rows.getValue("artist:Björk").albums.all { it.artist == "Björk" })
        assertTrue(rows.getValue("local:genre:Trip Hop").albums.all { it.album!!.id in 9L..12L })
        // Its own page has all of them, wherever else they show.
        assertEquals((9L..12L).toSet(), rows.getValue("local:genre:Trip Hop").let { r -> (r.albums + r.spare).map { it.album!!.id }.toSet() })
        assertTrue(rows.keys.none { it == "local:added" || it == "local:unplayed" || it == "local:forgotten" || it == "tempo:slow" })
        assertTrue(rows.values.filter { it.id.startsWith("local:decade") || it.id == "local:recent" }.all { r -> r.albums.all { it.album!!.year == 2026 } })
    }

    @Test fun `what was not played lately comes back, what never was is said so`() {
        val albums = (1L..12L).map { album(it, "A$it") }
        val rows = LocalSections.arrange(
            shelf(albums, plays = (1L..8L).associateWith { 2 }, last = (1L..4L).associateWith { now - 90 * day } + (5L..8L).associateWith { now - day }),
        ).associateBy { it.id }
        assertTrue(rows.getValue("local:forgotten").albums.all { it.album!!.id in 1L..4L })
        assertTrue(rows.getValue("local:unplayed").albums.all { it.album!!.id in 9L..12L })
    }

    @Test fun `unknown artists and compilations have no row of their own`() {
        val albums = (1L..4L).map { album(it, "Artiste inconnu") } + (5L..8L).map { album(it, "Various Artists") }
        assertTrue(LocalSections.arrange(shelf(albums)).none { it.id.startsWith("artist:") })
    }
}
