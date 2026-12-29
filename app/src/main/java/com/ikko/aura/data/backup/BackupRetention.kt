package com.ikko.aura.data.backup

import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/**
 * Quelles sauvegardes automatiques garder : la dernière de chacun des [DAYS] derniers jours sauvegardés, et la dernière de chacun des
 * [MONTHS] mois d'avant. Une perte remarquée tard se rattrape ainsi encore, sans que le dossier grossisse sans fin.
 */
object BackupRetention {
    private const val DAYS = 7
    private const val MONTHS = 6L

    fun toDelete(createdAtMs: List<Long>, zone: ZoneId = ZoneId.systemDefault()): List<Long> {
        val newestFirst = createdAtMs.sortedDescending()
        val latest = newestFirst.firstOrNull() ?: return emptyList()
        fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        val daily = newestFirst.distinctBy(::day).take(DAYS)
        val thisMonth = YearMonth.from(day(latest))
        val monthly = newestFirst.distinctBy { YearMonth.from(day(it)) }
            .filter { YearMonth.from(day(it)).let { m -> m < thisMonth && m >= thisMonth.minusMonths(MONTHS) } }
        val kept = (daily + monthly).toSet()
        return createdAtMs.filter { it !in kept }
    }
}
