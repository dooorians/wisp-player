package com.ikko.aura.source

import com.ikko.aura.data.model.AudioFormat
import com.ikko.aura.data.model.Track
import com.ikko.aura.source.hifi.FlacFinds
import com.ikko.aura.source.hifi.LosslessClaim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlacFindsTest {
    private fun song(id: String, format: AudioFormat = AudioFormat.UNKNOWN, title: String = id) = Track(
        id = id, title = title, artist = "Doechii", album = "Prada", artistId = 0, albumId = 7, artworkUri = null,
        contentUri = android.net.TestUri.INSTANCE, durationMs = 180_000, trackNumber = 3, format = format,
    )

    private fun flacOf(songs: List<Track>) = songs.filter { it.isLossless }.map { it.id }

    @Test fun `en ligne un FLAC de l'appareil ne met pas de badge`() {
        val songs = listOf(song("ytm:a", AudioFormat.FLAC), song("ytm:b"))
        assertEquals(emptyList<String>(), flacOf(FlacFinds.rows(songs, online = true, found = emptyMap(), flacHere = setOf("ytm:a"))))
    }

    @Test fun `en local un FLAC trouve en ligne ne met pas de badge`() {
        val songs = listOf(song("ytm:a"), song("ytm:b"))
        val found = mapOf("ytm:b" to song("addon:x/1", AudioFormat.FLAC))
        val rows = FlacFinds.rows(songs, online = false, found = found, flacHere = setOf("ytm:a"))
        assertEquals(listOf("ytm:a"), flacOf(rows))
        assertEquals(listOf("ytm:a", "ytm:b"), rows.map { it.id })
    }

    @Test fun `en ligne le FLAC trouve garde les mots et la place du titre`() {
        val row = FlacFinds.rows(listOf(song("ytm:b", title = "Runway (feat. Doechii)")), true, mapOf("ytm:b" to song("addon:x/1", AudioFormat.FLAC, "Runway")), emptySet()).single()
        assertEquals("addon:x/1", row.id)
        assertEquals("Runway (feat. Doechii)", row.title)
        assertEquals(3, row.trackNumber)
        assertTrue(row.isLossless)
    }

    @Test fun `un fichier de l'appareil garde son vrai format des deux cotes`() {
        val songs = listOf(song("42", AudioFormat.FLAC), song("43", AudioFormat.MP3))
        assertEquals(songs, FlacFinds.rows(songs, false, emptyMap(), emptySet()))
        assertEquals(songs, FlacFinds.rows(songs, true, emptyMap(), emptySet()))
    }

    @Test fun `l'en-tete n'annonce que la qualite de tous les titres`() {
        assertEquals("Hi-Res", FlacFinds.qualityOf(listOf(song("1", AudioFormat.FLAC), song("2", AudioFormat.ALAC))))
        assertNull(FlacFinds.qualityOf(listOf(song("1", AudioFormat.FLAC), song("2"))))
        assertNull(FlacFinds.qualityOf(listOf(song("1", AudioFormat.FLAC), song("2", AudioFormat.MP3))))
        assertEquals("MP3", FlacFinds.qualityOf(listOf(song("1", AudioFormat.MP3), song("2", AudioFormat.MP3))))
    }

    @Test fun `une source qui ne dit rien n'est pas crue sur parole`() {
        assertEquals(LosslessClaim.Unsaid, LosslessClaim.of("", ""))
        assertEquals(LosslessClaim.Unsaid, LosslessClaim.of(null, null))
        assertEquals(LosslessClaim.Yes, LosslessClaim.of("FLAC", ""))
        assertEquals(LosslessClaim.Yes, LosslessClaim.of("audio/x-flac", null))
        assertEquals(LosslessClaim.Yes, LosslessClaim.of("", "HI_RES_LOSSLESS"))
        assertEquals(LosslessClaim.No, LosslessClaim.of("mp3", "LOSSLESS"))
        assertEquals(LosslessClaim.No, LosslessClaim.of("", "HIGH"))
    }

    @Test fun `un FLAC n'est propose que si sa source est allumee`() {
        assertTrue(FlacFinds.offered("addon:my.addon/dz:1", setOf("my.addon"), false))
        assertTrue(!FlacFinds.offered("addon:my.addon/dz:1", emptySet(), true))
        assertTrue(!FlacFinds.offered("hifi:1", setOf("my.addon"), false))
    }

    @Test fun `la fiche a les memes lignes pour tous les titres`() {
        val bare = SongFacts.lines(song("ytm:a"), SongFacts("En ligne · YouTube Music"))
        val full = SongFacts.lines(song("ytm:a").copy(year = 2026), SongFacts("Téléchargé", AudioFormat.FLAC, 2116, 96_000, 24, 52_428_800))
        assertEquals(bare.map { it.first }, full.map { it.first })
        assertEquals(bare.map { it.first }, SongFacts.lines(song("ytm:a"), null).map { it.first })
        assertEquals("FLAC · 2116 kb/s · 96 kHz · 24 bits", full.toMap()["Qualité"])
        assertEquals("50,0 Mo", full.toMap()["Taille"])
        assertEquals("—", bare.toMap()["Qualité"])
        assertEquals("—", bare.toMap()["Année"])
        assertEquals("2026", full.toMap()["Année"])
        assertEquals("2026", SongFacts.lines(song("ytm:a"), SongFacts("Téléchargé", year = 2026)).toMap()["Année"])
    }

    @Test fun `un flux YouTube dit sa taille et son debit dans son adresse`() {
        val f = SongFacts.ofYouTube("https://x.googlevideo.com/videoplayback?itag=251&clen=3000000&dur=200.5&x=1", "audio/webm")
        assertEquals(AudioFormat.OPUS, f.format)
        assertEquals(119, f.bitrateKbps)
        assertEquals(48_000, f.sampleRateHz)
        assertEquals(0, f.bitDepth)
        assertEquals(3_000_000L, f.sizeBytes)
    }
}
