package com.ikko.aura.source.ytm

import android.net.TestUri
import com.ikko.aura.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumOnDeviceTest {

    private fun song(id: String, number: Int = 0) = Track(
        id = "ytm:$id", title = id, artist = "a", album = "al", artistId = 0, albumId = 1, artworkUri = null,
        contentUri = TestUri.INSTANCE, durationMs = 1_000, trackNumber = number, remoteAlbumId = "ALB",
    )

    @Test
    fun `an album whose every known song is downloaded is complete`() {
        val view = AlbumOnDevice.of(listOf(song("a"), song("b")), doneKeys = setOf("ytm:a", "ytm:b"))
        assertTrue(view.hasLocal)
        assertTrue(view.complete)
    }

    @Test
    fun `one song still to download keeps the source switch`() {
        val view = AlbumOnDevice.of(listOf(song("a"), song("b")), doneKeys = setOf("ytm:a"))
        assertTrue(view.hasLocal)
        assertFalse(view.complete)
    }

    @Test
    fun `nothing downloaded has nothing on the device and is never complete`() {
        val view = AlbumOnDevice.of(listOf(song("a")), doneKeys = emptySet())
        assertFalse(view.hasLocal)
        assertFalse(view.complete)
        assertEquals(1, view.known.size)
    }

    @Test
    fun `an album the app does not know is not complete, whatever is downloaded elsewhere`() {
        val view = AlbumOnDevice.of(emptyList(), doneKeys = setOf("ytm:other"))
        assertFalse(view.hasLocal)
        assertFalse(view.complete)
        assertEquals(AlbumOnDevice.None.known, view.known)
    }

    @Test
    fun `the downloaded songs come in album order and the known ones as they were given`() {
        val view = AlbumOnDevice.of(listOf(song("c", 3), song("a", 1), song("b", 2)), doneKeys = setOf("ytm:a", "ytm:b", "ytm:c"))
        assertEquals(listOf("ytm:a", "ytm:b", "ytm:c"), view.downloaded.map { it.id })
        assertEquals(listOf("ytm:c", "ytm:a", "ytm:b"), view.known.map { it.id })
    }

    @Test
    fun `a downloaded song with no known place comes after the numbered ones, not before`() {
        val view = AlbumOnDevice.of(listOf(song("x"), song("b", 2), song("a", 1)), doneKeys = setOf("ytm:a", "ytm:b", "ytm:x"))
        assertEquals(listOf("ytm:a", "ytm:b", "ytm:x"), view.downloaded.map { it.id })
    }

    @Test
    fun `a download of another album changes nothing`() {
        val view = AlbumOnDevice.of(listOf(song("a")), doneKeys = setOf("ytm:a", "ytm:zzz"))
        assertEquals(listOf("ytm:a"), view.downloaded.map { it.id })
        assertTrue(view.complete)
    }

    @Test
    fun `un album dont l'app ne connait qu'une partie n'est pas complet`() {
        assertFalse(AlbumOnDevice.of(listOf(song("a", 1)), setOf("ytm:a"), size = 5).complete)
        assertFalse(AlbumOnDevice.of(listOf(song("f", 6)), setOf("ytm:f")).complete)
        assertTrue(AlbumOnDevice.of(listOf(song("a", 1), song("b", 2)), setOf("ytm:a", "ytm:b"), size = 2).complete)
    }

    @Test
    fun `le FLAC propose pour un titre ne compte pas pour un titre de plus`() {
        val flac = song("a", 1).copy(id = "addon:x/1")
        val view = AlbumOnDevice.of(listOf(song("a", 1), flac, song("b", 2)), setOf("ytm:a", "ytm:b"), size = 2)
        assertEquals(listOf("ytm:a", "ytm:b"), view.known.map { it.id })
        assertTrue(view.complete)
    }

    @Test
    fun `la coche attend de savoir que ces titres sont tout l'album`() {
        val here = mapOf("ytm:a" to DownloadEntry(DownloadState.DONE))
        assertFalse(AlbumOnDevice.showsCheck(false, listOf(song("a", 1)), whole = false, here))
        assertTrue(AlbumOnDevice.showsCheck(false, listOf(song("a", 1)), whole = true, here))
        assertFalse(AlbumOnDevice.showsCheck(false, listOf(song("a", 1), song("b", 2)), whole = true, here))
        assertFalse(AlbumOnDevice.showsCheck(true, listOf(song("a", 1)), whole = true, here))
    }

    @Test
    fun `an album is offered to the library until it is whole there`() {
        assertTrue(AlbumOnDevice.canAdd(kept = 0, size = 0))
        assertTrue(AlbumOnDevice.canAdd(kept = 0, size = 10))
        assertTrue(AlbumOnDevice.canAdd(kept = 1, size = 10))
        assertFalse(AlbumOnDevice.canAdd(kept = 10, size = 10))
        // No source has said how many it has: what is there is taken for the album.
        assertFalse(AlbumOnDevice.canAdd(kept = 7, size = 0))
    }
}
