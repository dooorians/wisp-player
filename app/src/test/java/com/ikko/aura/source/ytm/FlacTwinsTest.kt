package com.ikko.aura.source.ytm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlacTwinsTest {
    private fun song(key: String, title: String, artist: String = "The Marías", album: String = "", ref: String = "", ms: Long = 236_000, n: Int = 0, kept: Boolean = false) =
        SongToMatch(key, title, artist, album, ref, ms, n, kept)

    @Test fun `un FLAC sans album retrouve son titre`() {
        val flac = song("addon:x/dz:1", "Void", "Empress Of", ms = 190_000, n = 3)
        val twin = song("ytm:a", "Void", "Empress Of", "I'm Your Empress Of", "OLAK1", 190_000, 3)
        assertEquals("ytm:a", FlacTwins.twinOf(flac, listOf(song("ytm:b", "Void", "Autre", ms = 190_000), twin))?.key)
    }

    @Test fun `sur deux disques, celui de même place`() {
        val flac = song("addon:x/dz:1", "No One Noticed", n = 11)
        val songs = listOf(
            song("ytm:film", "No One Noticed", album = "Film", ref = "F", ms = 237_000, n = 13),
            song("ytm:disque", "No One Noticed", album = "Submarine", ref = "S", ms = 237_000, n = 11),
        )
        assertEquals("ytm:disque", FlacTwins.twinOf(flac, songs)?.key)
        assertEquals("ytm:disque", FlacTwins.twinOf(flac, songs.reversed())?.key)
    }

    private val jio = listOf(
        song("jiosaavn:1", "Grieved You", "Skye Riley, Naomi Scott", "Smile 2: The Skye Riley EP", "jiosaavn:587", 159_000, 1, true),
        song("jiosaavn:3", "Just My Name", "Skye Riley, Naomi Scott", "Smile 2: The Skye Riley EP", "jiosaavn:587", 211_000, 3, true),
        song("jiosaavn:6", "Just My Name (Piano Version)", "Skye Riley, Naomi Scott", "Smile 2: The Skye Riley EP", "jiosaavn:587", 195_000, 6, true),
    )

    @Test fun `le même album vu par deux sources est un seul album`() {
        val ytm = listOf(
            song("ytm:a", "Grieved You (performed by Naomi Scott)", "Skye Riley", ms = 160_000, n = 1),
            song("ytm:c", "Just My Name", "Skye Riley", ms = 211_000, n = 3),
            song("ytm:f", "Just My Name (Piano Version)", "Skye Riley", ms = 195_000, n = 6),
            song("ytm:g", "Inédit", "Skye Riley", ms = 100_000, n = 7),
        )
        val held = FlacTwins.heldOf(ytm, "Smile 2: The Skye Riley EP", jio)
        assertEquals(mapOf("ytm:a" to "jiosaavn:1", "ytm:c" to "jiosaavn:3", "ytm:f" to "jiosaavn:6"), held)
        assertTrue(FlacTwins.heldOf(ytm, "Un autre album", jio).isEmpty())
        assertEquals(3, FlacTwins.heldOf(ytm, null, jio).size)
    }

    @Test fun `un album rejoint celui que la bibliothèque a sous un autre identifiant`() {
        val kept = listOf(com.ikko.aura.data.AlbumAsk("jiosaavn:587", "Smile 2: The Skye Riley EP", "Skye Riley, Naomi Scott"))
        fun home(ref: String, title: String, artist: String) = FlacTwins.homeOf(com.ikko.aura.data.AlbumAsk(ref, title, artist), kept)
        assertEquals("jiosaavn:587", home("MPREb_1", "Smile 2: The Skye Riley EP", "Skye Riley"))
        assertNull(home("jiosaavn:587", "Smile 2: The Skye Riley EP", "Skye Riley"))
        assertNull(home("MPREb_2", "Smile 2: The Skye Riley EP (Deluxe)", "Skye Riley"))
        assertNull(home("MPREb_3", "Smile 2: The Skye Riley EP", "Quelqu'un"))
    }

    @Test fun `un FLAC va au titre de la bibliothèque, pas à celui d'un single jamais gardé`() {
        val flac = song("addon:x/1", "Grieved You (performed by Naomi Scott)", "Skye Riley", ms = 159_000, n = 1)
        val single = song("ytm:s", "Grieved You (performed by Naomi Scott)", "Skye Riley", "Grieved You", "OLAK", 160_000, 1)
        assertEquals("jiosaavn:1", FlacTwins.twinOf(flac, listOf(single) + jio)?.key)
    }

    @Test fun `les écoutes d'un FLAC s'ajoutent à son titre`() {
        val song = com.ikko.aura.reco.TrackStatsEntity("ytm:a", playCount = 30, completedCount = 20, affinityScore = 5.0, lastPlayedTimestamp = 10, addedTimestamp = 3, genres = "pop")
        val sum = song.plus(com.ikko.aura.reco.TrackStatsEntity("addon:1", playCount = 2, completedCount = 1, affinityScore = 1.0, lastPlayedTimestamp = 20, addedTimestamp = 9))
        assertEquals(listOf("ytm:a", 32, 21, 6.0, 20L, 3L, "pop"), listOf(sum.trackId, sum.playCount, sum.completedCount, sum.affinityScore, sum.lastPlayedTimestamp, sum.addedTimestamp, sum.genres))
    }

    @Test fun `ni un remix, ni une autre durée, ni un autre FLAC`() {
        val flac = song("addon:x/1", "Echo")
        assertNull(FlacTwins.twinOf(flac, listOf(song("ytm:a", "Echo (Remix)"), song("ytm:b", "Echo", ms = 300_000), song("addon:x/2", "Echo"))))
    }

    @Test fun `sans durée, il faut le même album`() {
        val flac = song("addon:x/1", "Echo", album = "Submarine", ms = 0)
        assertNull(FlacTwins.twinOf(flac, listOf(song("ytm:a", "Echo", album = "Autre"))))
        assertEquals("ytm:a", FlacTwins.twinOf(flac, listOf(song("ytm:a", "Echo", album = "Submarine")))?.key)
    }

    @Test fun `un FLAC inconnu rejoint l'album du même nom`() {
        val flac = song("addon:x/1", "Inédit", album = "Submarine (Deluxe Edition)")
        assertEquals("S" to "Submarine", FlacTwins.albumOf(flac, listOf(song("ytm:a", "Echo", album = "Submarine", ref = "S"))))
        assertEquals(FlacTwins.ownAlbumRef("Submarine", "The Marías"), FlacTwins.ownAlbumRef("submarine", "The Marias"))
    }

    private class T(val id: String, val title: String, val ms: Long)

    @Test fun `la page ne prend jamais un remix pour le titre`() {
        val album = listOf(T("1", "Alterlife", 220_000), T("2", "Alterlife (Seiho Remix)", 260_000), T("3", "Sans FLAC", 100_000))
        val found = listOf(T("r", "Alterlife (Seiho Remix)", 260_500), T("o", "Alterlife", 220_400))
        val m = FlacTwins.match(album, found, { it.title }, { it.ms }, { it.id })
        assertEquals(mapOf("1" to "o", "2" to "r"), m.mapValues { it.value.id })
        assertTrue(FlacTwins.match(album.take(1), found.take(1), { it.title }, { it.ms }, { it.id }).isEmpty())
    }

    private fun flacBytes(rate: Int, bits: Int, samples: Long): ByteArray {
        val h = ByteArray(18)
        h[10] = (rate shr 12).toByte(); h[11] = (rate shr 4).toByte()
        h[12] = (((rate and 0xf) shl 4) or (1 shl 1) or ((bits - 1) shr 4)).toByte()
        h[13] = ((((bits - 1) and 0xf) shl 4) or ((samples shr 32).toInt() and 0xf)).toByte()
        for (i in 0..3) h[14 + i] = (samples shr (24 - 8 * i)).toByte()
        return "fLaC".toByteArray() + byteArrayOf(0x80.toByte(), 0, 0, 34) + h + ByteArray(20)
    }

    @Test fun `l'en-tête dit si c'est un FLAC, et sa durée`() {
        val h = FlacHeader.read(flacBytes(96_000, 24, 96_000L * 211).inputStream())
        assertNotNull(h); h!!
        assertEquals(listOf(96_000, 24), listOf(h.sampleRateHz, h.bitDepth)); assertEquals(211_000L, h.durationMs)
        val tagged = "ID3".toByteArray() + byteArrayOf(4, 0, 0, 0, 0, 1, 2) + ByteArray(130) + flacBytes(44_100, 16, 441_000)
        assertEquals(10_000L, FlacHeader.read(tagged.inputStream())?.durationMs)
        assertNull(FlacHeader.read("{\"error\":\"not found\", \"code\": 404, \"more\": 1}".byteInputStream()))
        assertNull(FlacHeader.read(ByteArray(2).inputStream()))
    }

    private fun row(key: String, state: String, mime: String = "") = com.ikko.aura.catalog.YtmDownloadEntity(key, state, "", mime, 0, 0, 0)

    @Test fun `un FLAC échoué laisse au titre son fichier`() {
        val e = downloadEntriesOf(listOf(row("ytm:a", "DONE", "audio/webm"), row("addon:1", "FAILED")), mapOf("addon:1" to "ytm:a"), emptyMap()).getValue("ytm:a")
        assertEquals(DownloadState.DONE, e.state); assertTrue(e.onDevice); assertFalse(e.flac); assertTrue(e.flacFailed)
    }

    @Test fun `un FLAC en cours se montre sur son titre, qui reste sur l'appareil`() {
        val rows = listOf(row("ytm:a", "DONE", "audio/webm"), row("addon:1", "DOWNLOADING"), row("addon:2", "FAILED"))
        val e = downloadEntriesOf(rows, mapOf("addon:1" to "ytm:a", "addon:2" to "ytm:b"), mapOf("addon:1" to 0.4f))
        assertEquals(DownloadState.DOWNLOADING, e.getValue("ytm:a").state); assertEquals(0.4f, e.getValue("ytm:a").progress)
        assertTrue(e.getValue("ytm:a").onDevice); assertFalse(e.getValue("ytm:a").flac)
        assertTrue(e.getValue("ytm:b").asFlac); assertFalse(e.getValue("ytm:b").onDevice)
    }

    @Test fun `un FLAC arrivé est le fichier du titre, sous ses deux noms`() {
        val e = downloadEntriesOf(listOf(row("ytm:a", "DONE", "audio/flac")), mapOf("addon:1" to "ytm:a"), emptyMap())
        assertTrue(e.getValue("ytm:a").flac); assertTrue(e.getValue("addon:1").flac)
    }
}
