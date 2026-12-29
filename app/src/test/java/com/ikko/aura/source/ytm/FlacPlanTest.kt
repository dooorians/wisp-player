package com.ikko.aura.source.ytm

import com.ikko.aura.data.model.Track
import com.ikko.aura.ui.components.SongMark
import com.ikko.aura.ui.components.songLength
import com.ikko.aura.ui.components.songMarkOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlacPlanTest {
    private val uri = android.net.TestUri.INSTANCE
    private fun t(id: String) = Track(id = id, title = id, artist = "a", album = "", artistId = 0, albumId = 0, artworkUri = null, contentUri = uri, durationMs = 1)
    private val done = DownloadEntry(DownloadState.DONE)
    private val flac = DownloadEntry(DownloadState.DONE, flac = true)
    private val failed = DownloadEntry(DownloadState.FAILED, asFlac = true)

    @Test fun `tout existe en FLAC, rien à demander`() {
        val p = FlacPlan.of(listOf(t("1"), t("2")), mapOf("1" to t("f1"), "2" to t("f2")), mapOf("1" to done))
        assertFalse(p.mustAsk); assertEquals(listOf("f1" to "1", "f2" to "2"), p.ready.map { it.first.id to it.second.id })
    }

    @Test fun `un titre sans FLAC laisse le choix`() {
        val p = FlacPlan.of(listOf(t("1"), t("2")), mapOf("1" to t("f1")), emptyMap())
        assertTrue(p.mustAsk); assertEquals(listOf("2"), p.ordinary.map { it.id })
    }

    @Test fun `un titre sans FLAC déjà sur l'appareil n'est pas redemandé`() {
        val p = FlacPlan.of(listOf(t("1"), t("2")), mapOf("1" to t("f1")), mapOf("2" to done))
        assertFalse(p.mustAsk); assertTrue(p.ordinary.isEmpty())
    }

    @Test fun `un FLAC échoué se réessaie ou se prend en qualité ordinaire`() {
        val p = FlacPlan.of(listOf(t("1"), t("2"), t("3")), emptyMap(), mapOf("1" to flac, "2" to failed))
        assertTrue(p.mustAsk); assertEquals(1, p.flacCount)
        assertEquals(listOf("2", "3"), p.missing.map { it.id }); assertEquals(listOf("3"), p.ordinary.map { it.id })
    }

    @Test fun `sans FLAC trouvé ni demandé, le téléchargement ordinaire ne demande rien`() =
        assertFalse(FlacPlan.of(listOf(t("1")), emptyMap(), emptyMap()).mustAsk)

    @Test fun `la marque d'une ligne`() {
        val d = mapOf("ytm:a" to done, "ytm:b" to DownloadEntry(DownloadState.DOWNLOADING, onDevice = true), "ytm:c" to failed)
        assertEquals(listOf(SongMark.Here, SongMark.Running, SongMark.Away, SongMark.Away), listOf("ytm:a", "ytm:b", "ytm:c", "ytm:z").map { songMarkOf(it, d) })
        assertNull(songMarkOf("123", d)); assertNull(songMarkOf("ytm:a", DownloadsNotRead))
        assertEquals("3:07", songLength(187_400)); assertNull(songLength(0))
    }

    @Test fun `un FLAC refusé pour un titre déjà là se redemande, il ne passe plus pour trouvé`() {
        val p = FlacPlan.of(listOf(t("1"), t("2")), emptyMap(), mapOf("1" to flac, "2" to done.copy(flacFailed = true)))
        assertEquals(listOf("2"), p.again.map { it.id }); assertTrue(p.ready.isEmpty()); assertTrue(p.missing.isEmpty())
    }

    @Test fun `les mots disent ce qui est arrivé et ce que devient le reste`() {
        val aac = listOf(t("A"), t("B")).map { it.copy(format = com.ikko.aura.data.model.AudioFormat.AAC) }
        assertEquals("« A », « B » et « C »", FlacWords.names(listOf(t("A"), t("B"), t("C"))))
        assertEquals("« A », « B » et 2 autres titres", FlacWords.names(listOf(t("A"), t("B"), t("C"), t("D"))))
        assertEquals("1 titre est passé en FLAC.\n\nTa source n'a pas donné le fichier FLAC de « A » et « B ».\n\nIls restent en AAC sur l'appareil.", FlacWords.outcome(1, aac, setOf("A", "B")))
        assertEquals("Ta source n'a pas donné le fichier FLAC de « A » et « B ».\n\n« A » a été téléchargé en qualité ordinaire à la place.\n\nAucune autre source ne donne le fichier de « B ».", FlacWords.outcome(0, aac, emptySet(), setOf("A")))
        assertEquals("X annonce « A » en FLAC, mais ne donne pas le fichier pour le moment.", FlacWords.announcedOnly(aac.take(1), listOf("X"), emptySet()))
    }

    @Test fun `une autre version n'est pas le même titre`() {
        assertFalse(FlacTwins.sameTitle("Just My Name", "Just My Name (Piano Version)"))
        assertTrue(FlacTwins.sameTitle("Blood On White Satin", "Blood On White Satin (performed by Naomi Scott)"))
        assertTrue(FlacTwins.sameTitle("RUNWAY", "RUNWAY (feat. Doechii)"))
    }

    @Test fun `une recherche faite en local ne parle que des titres locaux`() {
        val two = listOf(t("A"), t("B"))
        assertEquals("Aucun FLAC trouvé pour « A » et « B ». Tes autres titres locaux sont déjà en FLAC.", FlacWords.notFound("X", two, 9, localOnly = true))
        assertEquals("Aucun FLAC trouvé pour tes titres locaux de « X ».", FlacWords.notFound("X", two, 2, localOnly = true))
        assertEquals("Aucun FLAC trouvé pour « A » et « B ». Le reste de l'album est déjà en FLAC.", FlacWords.notFound("X", two, 13, localOnly = false))
    }
}
