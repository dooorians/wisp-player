package com.ikko.aura.data.playlist

import com.ikko.aura.data.model.Track
import android.net.TestUri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uImportTest {
    private fun track(id: String, title: String, artist: String = "A") = Track(
        id = id, title = title, artist = artist, album = "", artistId = 0, albumId = 0,
        artworkUri = null, contentUri = TestUri.INSTANCE, durationMs = 200_000,
    )

    @Test fun `an imported playlist takes its file's name, never the document's address`() {
        assertEquals("Été 2024", M3uCodec.nameOf("Été 2024.m3u", "msf:1234"))
        assertEquals("Playlist importée", M3uCodec.nameOf(null, "msf:1234"))
        assertEquals("Playlist importée", M3uCodec.nameOf("  .m3u8", "1234"))
        assertEquals("Route", M3uCodec.nameOf(null, "primary:Music/Route.m3u"))
    }

    @Test fun `what is repeated or missing is counted and said`() {
        val library = listOf(track("1", "Un"), track("2", "Deux"))
        val file = "#EXTM3U\n#EXTINF:200,A - Un\na.mp3\n#EXTINF:200,A - Deux\nb.mp3\n#EXTINF:200,A - Un\na.mp3\n#EXTINF:200,Z - Inconnu\nz.mp3\n"
        val got = M3uCodec.importM3u(file, library)
        assertEquals(listOf("1", "2"), got.tracks.map { it.id })
        assertEquals(1, got.repeated)
        assertEquals(1, got.missing)
        assertEquals("2 titres dans « Route » · 1 en double, gardé une seule fois · 1 introuvable", got.summary("Route"))
    }
}
