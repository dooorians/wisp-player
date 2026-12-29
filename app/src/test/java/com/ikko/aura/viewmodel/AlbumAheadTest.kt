package com.ikko.aura.viewmodel

import android.net.TestUri
import com.ikko.aura.data.model.Track
import com.ikko.aura.source.ytm.AlbumOnDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** An album of a source read as the finger goes down: its page is made once, whole, and never on something out of date. */
class AlbumAheadTest {

    private fun song(id: String, number: Int) = Track(
        id = "ytm:$id", title = id, artist = "a", album = "al", artistId = 0, albumId = 1, artworkUri = null,
        contentUri = TestUri.INSTANCE, durationMs = 1_000, trackNumber = number, remoteAlbumId = "ALB",
    )

    private val songs = listOf(song("a", 1), song("b", 2))

    @Test
    fun `an album on the device opens with its songs, on its own side`() {
        val page = AlbumOnDevice.of(songs, doneKeys = setOf("ytm:a", "ytm:b")).opensOn(online = false)
        assertFalse(page.loading)
        assertFalse(page.online)
        assertEquals(listOf("ytm:a", "ytm:b"), page.tracks.map { it.id })
    }

    @Test
    fun `an album nothing is known of opens as before, on its placeholders`() {
        val page = AlbumOnDevice.None.opensOn(online = true)
        assertTrue(page.loading)
        assertTrue(page.tracks.isEmpty())
    }

    @Test
    fun `the page shown at once is the one the state gives next, so it is not made twice`() {
        val state = AlbumOnDevice.of(songs, doneKeys = setOf("ytm:a")).opensOn(online = false)
        assertEquals(state.asPage(setOf(1L)), state.asPage(setOf(1L)))
        assertTrue(state.asPage(setOf(1L)).isFavorite)
        assertFalse(state.asPage(emptySet()).isFavorite)
    }

    @Test
    fun `what was read is only good for the tap that follows`() {
        val read = AlbumAhead(AlbumOnDevice.None, at = 1_000L)
        assertTrue(read.fresh(1_000L))
        assertTrue(read.fresh(1_000L + AlbumAhead.KEPT_MS))
        assertFalse(read.fresh(1_001L + AlbumAhead.KEPT_MS))
        assertNull(read.themeOf(null))
        assertNull(read.themeOf(songs.first()))
    }
}
