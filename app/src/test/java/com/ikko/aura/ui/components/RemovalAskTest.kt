package com.ikko.aura.ui.components

import com.ikko.aura.data.model.Track
import android.net.TestUri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemovalAskTest {
    private fun track(id: String, title: String, artist: String = "A") = Track(
        id = id, title = title, artist = artist, album = "", artistId = 0, albumId = 0,
        artworkUri = null, contentUri = TestUri.INSTANCE, durationMs = 200_000,
    )

    @Test fun `the files of the device are asked apart from the songs of a source`() {
        val ask = RemovalAsk.library(listOf(track("12", "Fichier"), track("ytm:a", "Un"), track("ytm:b", "Deux")), onDevice = { it == "ytm:a" })
        assertEquals(listOf("12"), ask.files.map { it.id })
        assertEquals(listOf("ytm:a", "ytm:b"), ask.streamed.map { it.id })
        assertEquals(1, ask.downloaded)
        assertTrue(ask.message.contains("2 titres quitteront ta bibliothèque"))
        assertTrue(ask.message.contains("Android te demandera"))
    }

    @Test fun `deleting downloads takes only the files, and says the songs stay`() {
        val ask = RemovalAsk.downloads(listOf(track("12", "Fichier"), track("ytm:a", "Un"), track("ytm:b", "Deux")), onDevice = { it != "ytm:b" })
        assertEquals(listOf("ytm:a"), ask.streamed.map { it.id })
        assertEquals("Supprimer le téléchargement ?", ask.title)
        assertTrue(ask.message.contains("reste dans ta bibliothèque"))
    }
}
