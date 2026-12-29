package com.ikko.aura.data.backup

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupRetentionTest {
    private val zone = ZoneId.of("Europe/Paris")
    private fun at(day: LocalDate) = day.atTime(19, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `peu de sauvegardes, aucune n'est effacée`() {
        val all = (0L..6L).map { at(LocalDate.of(2026, 12, 22).minusDays(it)) }
        assertTrue(BackupRetention.toDelete(all, zone).isEmpty())
    }

    @Test
    fun `garde les 7 dernières et la plus récente de chacun des 6 mois précédents`() {
        val today = LocalDate.of(2026, 12, 22)
        val all = (0L..364L).map { at(today.minusDays(it)) }
        val kept = all - BackupRetention.toDelete(all, zone).toSet()
        val expected = (0L..6L).map { at(today.minusDays(it)) } +
            listOf(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 10, 31), LocalDate.of(2026, 9, 30), LocalDate.of(2026, 8, 31), LocalDate.of(2026, 7, 31), LocalDate.of(2026, 6, 30)).map(::at)
        assertEquals(expected, kept)
    }

    @Test
    fun `plusieurs sauvegardes le même jour ne chassent pas les jours d'avant`() {
        val today = LocalDate.of(2026, 12, 22)
        val sameDay = (0L..9L).map { at(today) + it * 60_000L }
        val before = (1L..5L).map { at(today.minusDays(it)) }
        val deleted = BackupRetention.toDelete(sameDay + before, zone).toSet()
        assertTrue(before.none { it in deleted })
        assertEquals(sameDay.dropLast(1).toSet(), deleted)
    }
}
