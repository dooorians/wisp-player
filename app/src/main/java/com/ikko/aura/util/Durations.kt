package com.ikko.aura.util

/** « 48 min », « 3 h 05 » (FR) / "48 min", "3h 05m" (EN): une seule façon d'écrire une durée, partout. */
fun durationWords(ms: Long): String {
    val minutes = ms.coerceAtLeast(0L) / 60_000L
    if (minutes < 60) return "$minutes min"
    val h = minutes / 60
    val m = (minutes % 60).toString().padStart(2, '0')
    return if (com.ikko.aura.i18n.AppLocale.isEnglish) "${h}h ${m}m" else "$h h $m"
}
