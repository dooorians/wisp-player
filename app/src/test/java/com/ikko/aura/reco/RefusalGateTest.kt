package com.ikko.aura.reco

import android.net.Uri
import com.ikko.aura.data.model.Track
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RefusalGateTest {
    private val uri: Uri = android.net.TestUri.INSTANCE

    private fun track(id: String, artist: String, title: String = "Song", album: String = "Record") =
        Track(id = id, title = title, artist = artist, album = album, artistId = 0, albumId = 0, artworkUri = null, contentUri = uri, durationMs = 200_000)

    private val gate = RefusalGate(
        blocked = setOf(ArtistNames.key("Drake")),
        refusedSongs = setOf("ytm:refused"),
        refusedAlbums = AlbumKeys.of(null, "Bad Album", "Someone"),
    )

    @Test fun `a blocked artist is never proposed`() = assertFalse(gate.allows(track("ytm:1", "Drake")))

    @Test fun `nor when only featured`() = assertFalse(gate.allows(track("ytm:2", "Rihanna", title = "Work (feat. Drake)")))

    @Test fun `nor in a shared credit line`() = assertFalse(gate.allows(track("ytm:3", "Future & Drake")))

    @Test fun `a refused song is never proposed`() = assertFalse(gate.allows(track("ytm:refused", "Anyone")))

    @Test fun `a song of a refused album is never proposed`() = assertFalse(gate.allows(track("ytm:4", "Someone", album = "Bad Album")))

    @Test fun `anything else is`() = assertTrue(gate.allows(track("ytm:5", "Rihanna", title = "Umbrella")))

    @Test fun `a name that only contains a blocked one is not blocked`() = assertTrue(gate.allows(track("ytm:6", "Drakeo the Ruler")))
}
