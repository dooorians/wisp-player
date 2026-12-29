package com.ikko.aura.viewmodel

import com.ikko.aura.net.DiskCache
import com.ikko.aura.reco.authority.ReleaseType
import com.ikko.aura.source.ytm.YtmAlbumRef
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistPageNotesTest {
    private val dir = Files.createTempDirectory("pages").toFile()
    private var now = 1_000_000L

    private val page = YtmArtistState(
        loading = false, name = "KATSEYE", coverUrl = "https://c", albums = listOf(YtmAlbumRef("A1", "SIS", "KATSEYE", null, true), YtmAlbumRef("A2", "Chaos", "KATSEYE", "https://t")),
        types = mapOf("A1" to ReleaseType.EP), years = mapOf("A1" to 2024), albumOf = mapOf("ytm:x" to ""), subtitleOf = mapOf("ytm:y" to "Gnarly - Single · 2025"),
        similar = listOf(SimilarArtist("ILLIT", null)), appearsOn = listOf(YtmAlbumRef("B", "Bande", "X", null)), appearsYears = mapOf("B" to 2023),
        appearsDone = true, albumsDone = true,
    )

    @After fun clean() { ArtistPageCache.disk = null; dir.deleteRecursively() }

    @Test
    fun `an artist's page comes back as it was, and what is no page is none`() {
        assertEquals(page, ArtistPageNotes.read(ArtistPageNotes.write(page)))
        val uri = android.net.TestUri.INSTANCE
        val song = com.ikko.aura.data.model.Track(
            id = "ytm:x", title = "Gnarly", artist = "KATSEYE", album = "", artistId = 0L, albumId = -7L, artworkUri = null, contentUri = uri, durationMs = 137_000L,
            year = 2025, remoteAlbumId = "A1",
        )
        val withSong = page.copy(tracks = listOf(song))
        // An address of the test platform equals nothing, itself included: compared by what they say.
        assertEquals(withSong.toString(), ArtistPageNotes.read(ArtistPageNotes.write(withSong)) { uri }.toString())
        assertNull(ArtistPageNotes.read("{}"))
        assertNull(ArtistPageNotes.read("not json"))
    }

    @Test
    fun `a page kept on the device is found whatever the case, and grows old`() {
        ArtistPageCache.disk = DiskCache(dir, now = { now })
        ArtistPageCache.write("KATSEYE", page)
        assertEquals(page, ArtistPageCache.read("katseye", now)?.page)
        assertTrue(ArtistPageCache.read("katseye", now + ArtistPageCache.FRESH_MS - 1)!!.fresh)
        assertFalse(ArtistPageCache.read("katseye", now + ArtistPageCache.FRESH_MS)!!.fresh)
        assertNull(ArtistPageCache.read("ILLIT", now))
    }

    @Test
    fun `une page prete sous le doigt sert une fois, telle que l'appareil la montre`() = kotlinx.coroutines.runBlocking {
        ArtistPageCache.disk = DiskCache(dir, now = { now })
        ArtistPageCache.write("Preparee", page)
        assertNull(ArtistPageCache.takeReady("Preparee", now))
        ArtistPageCache.makeReady("Preparee", now) { it.copy(coverUrl = "appareil") }
        val ready = ArtistPageCache.takeReady("preparee", now + 50)!!
        assertEquals(page, ready.page)
        assertEquals("appareil", ready.shown.coverUrl)
        assertTrue(ready.kept!!.fresh)
        assertNull(ArtistPageCache.takeReady("Preparee", now + 60))
        // Trop vieille, ou changee depuis : la page se lit comme d'habitude.
        ArtistPageCache.makeReady("Preparee", now) { it }
        assertNull(ArtistPageCache.takeReady("Preparee", now + 31_000))
        ArtistPageCache.makeReady("Preparee", now) { it }
        ArtistPageCache.put("Preparee", page.copy(coverUrl = "neuve"))
        assertNull(ArtistPageCache.takeReady("Preparee", now + 50))
        ArtistPageCache.makeReady("Inconnue", now) { it }
        assertNull(ArtistPageCache.takeReady("Inconnue", now))
    }
}
