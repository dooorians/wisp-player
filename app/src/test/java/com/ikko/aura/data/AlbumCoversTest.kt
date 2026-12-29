package com.ikko.aura.data

import android.net.TestUri
import com.ikko.aura.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** La pochette choisie pour un album suit ses titres, de quelque source qu'ils viennent. */
class AlbumCoversTest {
    private fun song(id: String, albumId: Long) = Track(
        id = id, title = id, artist = "A", album = "B", artistId = 0, albumId = albumId,
        artworkUri = null, contentUri = TestUri.INSTANCE, durationMs = 200_000,
    )

    @Test fun `an album from two sources has one cover, on all its songs`() {
        val album = listOf(song("ytm:a", -11), song("jiosaavn:b", -22))
        val on = AlbumCovers.on(album, mapOf(-22L to "file:///custom_covers/hd_1.jpg")) { TestUri.INSTANCE }
        assertTrue(on.all { it.artworkUri === TestUri.INSTANCE })
    }

    @Test fun `with no cover chosen the list is the same one`() {
        val album = listOf(song("ytm:a", -11))
        assertSame(album, AlbumCovers.on(album, mapOf(-99L to "file:///x.jpg")) { TestUri.INSTANCE })
        assertNull(AlbumCovers.of(album, mapOf(-11L to "")))
    }

    @Test fun `a cover is kept under every id of the album, never under none`() {
        assertEquals(setOf(-11L, -22L), AlbumCovers.idsOf(-1L, listOf(song("a", -11), song("b", -22), song("c", 0L), song("d", -1L))))
    }

    @Test fun `changed from one song, the cover changes under the album's other ids too`() {
        val covers = mapOf(-11L to "file:///custom_covers/hd_1.jpg", -22L to "file:///custom_covers/hd_1.jpg", -33L to "file:///custom_covers/hd_2.jpg")
        assertEquals(setOf(-11L, -22L), AlbumCovers.withSameCover(setOf(-11L), covers))
        assertEquals(setOf(-44L), AlbumCovers.withSameCover(setOf(-44L), covers))
    }

    private val hd = "file:///data/custom_covers/hd_1.jpg"

    @Test fun `a picture kept under the album's id, or its reference, is the chosen cover's`() {
        val ref = "OLAK5uy_abc"
        val id = com.ikko.aura.source.ytm.YtmLibrary.pseudoAlbumId(ref)
        val covers = mapOf(id to hd)
        assertEquals(hd, AlbumCovers.chosenFor(id.toString(), covers))
        assertEquals(hd, AlbumCovers.chosenFor("ytmalbum:$ref", covers))
        assertNull(AlbumCovers.chosenFor("https://x/y.jpg", covers))
        assertNull(AlbumCovers.chosenFor(null, covers))
        assertNull(AlbumCovers.chosenFor(id.toString(), mapOf(id to "")))
    }

    @Test fun `a song started from any list plays under the cover chosen for its album`() {
        val song = song("ytm:a", -11)
        assertSame(TestUri.INSTANCE, AlbumCovers.under(song, mapOf(-11L to hd)) { TestUri.INSTANCE }.artworkUri)
        assertSame(song, AlbumCovers.under(song, mapOf(-22L to hd)) { TestUri.INSTANCE })
    }
}
