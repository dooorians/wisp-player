package com.ikko.aura.source.ytm

import com.ikko.aura.catalog.YtmDownloadEntity
import java.io.IOException

/** Ce que devient un téléchargement qui n'a pas abouti, et quand il est redemandé sans que l'utilisateur ait à le faire. */
object DownloadRetry {
    enum class Outcome { DONE, FAILED, LATER }

    /** Entre deux essais d'un même titre. */
    const val REST_MS = 6 * 3_600_000L

    /** Au-delà, le titre n'est sans doute plus disponible : seul le bouton des réglages le redemande. */
    const val MAX_TRIES = 5

    /** Peu à la fois : une sauvegarde restaurée laisse des centaines de fichiers manquants. */
    const val PER_RESUME = 20

    private fun causes(e: Throwable) = generateSequence(e) { it.cause }.take(8)

    /** La connexion a été coupée ou n'a pas répondu, ce qu'un second essai peut réparer ; ni un refus de YouTube, ni un titre sans flux. */
    fun isCut(e: Throwable): Boolean =
        causes(e).none { it is YtmBlockedException } && causes(e).any { it is IOException } &&
            causes(e).none { m -> PERMANENT.any { m.message?.startsWith(it) == true } }

    /** YouTube répond, mais ne donne pas ce titre sous cet identifiant. */
    fun isUnavailable(e: Throwable): Boolean = causes(e).any {
        it is org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException || it.message?.startsWith("no audio stream") == true
    }

    /** La source ne donnera pas ce fichier, et le redemander n'y change rien : il se cherche ailleurs. Ni une coupure, ni un blocage de YouTube. */
    fun isRefused(e: Throwable): Boolean = causes(e).none { it is YtmBlockedException } &&
        (isUnavailable(e) || causes(e).any { c -> (PERMANENT - CANNOT_RENAME).any { c.message?.startsWith(it) == true } })

    fun outcomeOf(e: Throwable, online: Boolean): Outcome =
        if (!online || causes(e).any { it is YtmBlockedException }) Outcome.LATER else Outcome.FAILED

    /** Les titres échoués à redemander maintenant, les plus anciens d'abord. */
    fun due(rows: List<YtmDownloadEntity>, now: Long, ytmRefuses: Boolean, tries: (String) -> Int): List<String> =
        rows.filter { it.state == DownloadState.FAILED.name && now - it.updatedAt >= REST_MS && tries(it.key) < MAX_TRIES }
            .filterNot { ytmRefuses && it.key.startsWith("${YTM.value}:") }
            .sortedBy { it.updatedAt }.take(PER_RESUME).map { it.key }

    /** La source a donné autre chose qu'un FLAC entier : un second essai n'y change rien, et l'on propose la qualité ordinaire. */
    const val NOT_FLAC = "not a FLAC"

    /** La source donne une adresse, puis refuse d'en envoyer le fichier. */
    const val REFUSED = "refused by its source"
    private const val CANNOT_RENAME = "cannot rename"

    private val PERMANENT = listOf(REFUSED, "no audio stream", "No JioSaavn stream", "No HiFi stream", "No extension stream", NOT_FLAC, CANNOT_RENAME, "HTTP 4")
}
