package com.ikko.aura.viewmodel

import android.net.TestUri
import com.ikko.aura.data.model.Track
import com.ikko.aura.source.ytm.AlbumOnDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumOpeningTest {

    private fun song(id: String, number: Int = 0) = Track(
        id = "ytm:$id", title = id, artist = "a", album = "al", artistId = 0, albumId = 1, artworkUri = null,
        contentUri = TestUri.INSTANCE, durationMs = 1_000, trackNumber = number, remoteAlbumId = "ALB",
    )

    private val wholeAlbum = AlbumOnDevice.of(listOf(song("b", 2), song("a", 1)), doneKeys = setOf("ytm:a", "ytm:b"))
    private val partOfIt = AlbumOnDevice.of(listOf(song("b", 2), song("a", 1)), doneKeys = setOf("ytm:a"))
    private val onlyKnown = AlbumOnDevice.of(listOf(song("b", 2), song("a", 1)), doneKeys = emptySet())

    @Test
    fun `a downloaded album opened from the device is its final page at once, with no page of other songs before it`() {
        val opening = AlbumOpening.of(wholeAlbum, online = false, keepPage = false)
        assertTrue(opening is AlbumOpening.OnDevice)
        assertEquals(listOf("ytm:a", "ytm:b"), (opening as AlbumOpening.OnDevice).tracks.map { it.id })
    }

    @Test
    fun `an album downloaded in part opens on the downloaded songs, as it always did once they were read`() {
        val opening = AlbumOpening.of(partOfIt, online = false, keepPage = false)
        assertEquals(listOf("ytm:a"), (opening as AlbumOpening.OnDevice).tracks.map { it.id })
    }

    @Test
    fun `the source's side shows what is known while the source answers`() {
        val opening = AlbumOpening.of(wholeAlbum, online = true, keepPage = false)
        assertEquals(listOf("ytm:b", "ytm:a"), (opening as AlbumOpening.Provisional).tracks.map { it.id })
    }

    @Test
    fun `an album with nothing downloaded opens on what is known`() {
        assertTrue(AlbumOpening.of(onlyKnown, online = false, keepPage = false) is AlbumOpening.Provisional)
    }

    @Test
    fun `switching source keeps the page that is there instead of showing what is known`() {
        assertEquals(AlbumOpening.Waiting, AlbumOpening.of(onlyKnown, online = true, keepPage = true))
        assertTrue(AlbumOpening.of(wholeAlbum, online = false, keepPage = true) is AlbumOpening.OnDevice)
    }

    @Test
    fun `an album the app has never met waits for its source`() {
        assertEquals(AlbumOpening.Waiting, AlbumOpening.of(AlbumOnDevice.None, online = false, keepPage = false))
    }

    @Test
    fun `un album entier sur l'appareil porte le même nom par tous les chemins, un album incomplet garde celui de sa source`() {
        val mine = listOf(song("a", 1), song("b", 2)).map { it.copy(artist = "Skye Riley, Naomi Scott", album = "Smile 2") }
        val online = YtmAlbumState(loading = false, title = "Smile 2 - EP", artist = "Skye Riley", tracks = mine)
        assertEquals("Skye Riley, Naomi Scott" to "Smile 2", online.namedAs(mine).let { it.artist to it.title })
        assertEquals(online, online.namedAs(mine.take(1)))
        assertEquals(online, online.namedAs(emptyList()))
    }

    @Test
    fun `le selecteur montre tout de suite l'album en ligne quand il est connu en entier, jamais une partie`() {
        val all = AlbumOnDevice.of(listOf(song("a", 1), song("b", 2)), setOf("ytm:a"), size = 2)
        val part = AlbumOnDevice.of(listOf(song("a", 1), song("b", 2)), setOf("ytm:a"), size = 5)
        assertTrue(AlbumOpening.of(all, online = true, keepPage = true) is AlbumOpening.Provisional)
        assertEquals(AlbumOpening.Waiting, AlbumOpening.of(part, online = true, keepPage = true))
    }

    @Test
    fun `une page en ligne ne prend pas les titres de l'appareil`() {
        val online = YtmAlbumState(loading = false, tracks = listOf(song("a", 1), song("b", 2)), online = true, whole = true)
        assertEquals(online, online.withLocal(partOfIt))
        val local = online.copy(online = false, tracks = listOf(song("b", 2)), whole = true).withLocal(partOfIt)
        assertEquals(listOf("ytm:a"), local.tracks.map { it.id })
        assertEquals(false, local.whole)
    }

    @Test
    fun `sans reponse, la page revient sur Local et le dit`() {
        var local = false
        val state = offlineAlbum(partOfIt) { local = true }
        assertTrue(local)
        assertEquals(false, state.online)
        assertEquals(false, state.whole)
        assertTrue(offlineAlbum(AlbumOnDevice.None) { }.failed)
    }
}
