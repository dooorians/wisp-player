package com.ikko.aura.data.releases

import com.ikko.aura.data.deezer.DeezerClient
import com.ikko.aura.data.deezer.DeezerRelease
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseCheckTest {
    private val today = LocalDate.parse("2026-12-23")
    private fun ago(days: Long) = today.minusDays(days).toString()
    private fun album(id: Long, title: String, days: Long, type: String = "album") = DeezerRelease(id, title, type, ago(days), "")
    private fun check(before: AlertMemory = AlertMemory(), heard: List<HeardSong> = emptyList(), at: LocalDate = today) =
        ReleaseCheck(before, heard, at.toEpochDay())
    private fun ReleaseCheck.titles() = fresh.map { it.title }

    @Test fun `au premier passage seule la derniere semaine est annoncee`() {
        val c = check().apply { add("Rina Sawayama", listOf(album(1, "Vieux", 400), album(2, "Le mois dernier", 20), album(3, "Cette semaine", 3))) }
        assertEquals(listOf("Cette semaine"), c.titles())
    }

    @Test fun `un disque n'est annonce qu'une fois`() {
        val list = listOf(album(3, "Neuf", 3))
        val first = check().apply { add("Rina Sawayama", list) }
        val memory = AlertMemory.read(first.memory().written())
        assertTrue(check(memory).apply { add("Rina Sawayama", list) }.fresh.isEmpty())
        // Le même disque sous un autre numéro.
        assertTrue(check(memory).apply { add("Rina Sawayama", listOf(album(99, "Neuf", 3))) }.fresh.isEmpty())
    }

    @Test fun `un disque de la premiere liste trop ancien n'est pas annonce le lendemain`() {
        val list = listOf(album(2, "Le mois dernier", 10))
        val memory = check().apply { add("Yena", list) }.memory()
        assertTrue(check(memory, at = today.plusDays(1)).apply { add("Yena", list) }.fresh.isEmpty())
    }

    @Test fun `un disque arrive en retard au catalogue est annonce`() {
        val memory = check().apply { add("Yena", emptyList()) }.memory()
        assertEquals(listOf("Retardataire"), check(memory).apply { add("Yena", listOf(album(5, "Retardataire", 12))) }.titles())
    }

    @Test fun `un disque annonce pour plus tard attend son jour`() {
        val list = listOf(album(7, "Vendredi", -2))
        val before = check().apply { add("Yena", list) }
        assertTrue(before.fresh.isEmpty())
        assertEquals(listOf("Vendredi"), check(before.memory(), at = today.plusDays(2)).apply { add("Yena", list) }.titles())
    }

    @Test fun `un disque de deux artistes aimes n'est annonce qu'une fois`() {
        val c = check().apply { add("Reol", listOf(album(8, "Ensemble", 1))); add("kradness", listOf(album(8, "Ensemble", 1))) }
        assertEquals(1, c.fresh.size)
    }

    @Test fun `le single puis l'album du meme nom sont deux sorties`() {
        val memory = check().apply { add("Yena", listOf(album(1, "Smile", 6, "single"))) }.memory()
        assertEquals(listOf("Smile"), check(memory).apply { add("Yena", listOf(album(1, "Smile", 6, "single"), album(2, "Smile", 0))) }.titles())
    }

    @Test fun `un disque deja ecoute n'est pas annonce`() {
        val single = HeardSong("Smile", "Yena", "Smile")
        assertTrue(check(heard = listOf(single)).apply { add("Yena", listOf(album(1, "Smile", 2, "single"))) }.fresh.isEmpty())
        // Seul le single a été écouté : l'album reste une nouvelle.
        assertEquals(1, check(heard = listOf(single)).apply { add("Yena", listOf(album(2, "Smile", 0))) }.fresh.size)
        assertTrue(check(heard = listOf(single, HeardSong("Autre", "Yena", "Smile"))).apply { add("Yena", listOf(album(2, "Smile", 0))) }.fresh.isEmpty())
    }

    @Test fun `la memoire oublie les vieux disques et survit a un texte illisible`() {
        val old = AlertMemory(mapOf("yena" to today.toEpochDay() - 1), mapOf("#1" to today.toEpochDay() - 90, "#2" to today.toEpochDay() - 5))
        assertEquals(setOf("#2"), check(old).memory().known.keys)
        assertTrue(AlertMemory.read("{casse").known.isEmpty())
        assertTrue(AlertMemory.read(null).checked.isEmpty())
    }

    @Test fun `une date illisible est ignoree`() {
        assertTrue(check().apply { add("Yena", listOf(DeezerRelease(1, "X", "album", "0000-00-00", ""), DeezerRelease(2, "Y", "album", "", ""))) }.fresh.isEmpty())
    }

    @Test fun `les sorties du jour ne viennent pas de la memoire`() = runBlocking {
        var asked = 0
        val client = DeezerClient(httpGet = { asked++; """{"data":[{"id":$asked,"title":"T$asked","record_type":"single","release_date":"2026-12-2$asked"}]}""" }, minIntervalMs = 0)
        client.artistReleases(4)
        assertEquals("T2", client.latestReleases(4).single().title)
    }
}
