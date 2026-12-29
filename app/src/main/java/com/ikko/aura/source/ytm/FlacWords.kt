package com.ikko.aura.source.ytm

import com.ikko.aura.data.model.Track
import com.ikko.aura.i18n.AppLocale
import com.ikko.aura.i18n.tr
import com.ikko.aura.reco.TrackCredits

/** Ce que l'app dit des FLAC cherchés ou demandés : ce qui est arrivé, ce qui ne l'est pas, et ce que devient le titre. */
object FlacWords {
    /** « Just My Name » et « Blood On White Satin » ; au-delà de trois, les premiers et le nombre des autres. */
    fun names(songs: List<Track>): String = if (AppLocale.isEnglish) {
        val titles = songs.map { "“${TrackCredits.cleanTitle(it.title)}”" }
        val shown = if (titles.size > 3) titles.take(2) + "${titles.size - 2} other songs" else titles
        if (shown.size < 2) shown.joinToString() else shown.dropLast(1).joinToString(", ") + " and " + shown.last()
    } else {
        val titles = songs.map { "« ${TrackCredits.cleanTitle(it.title)} »" }
        val shown = if (titles.size > 3) titles.take(2) + "${titles.size - 2} autres titres" else titles
        if (shown.size < 2) shown.joinToString() else shown.dropLast(1).joinToString(", ") + " et " + shown.last()
    }

    /**
     * À la fin d'un téléchargement : [arrived] titres passés en FLAC, [refused] dont la source n'a pas donné le fichier. [here] : ceux qui avaient
     * déjà un fichier ; [replaced] : ceux qui n'en avaient pas, et qui en ont reçu un en qualité ordinaire.
     */
    fun outcome(arrived: Int, refused: List<Track>, here: Set<String>, replaced: Set<String> = emptySet()): String = listOfNotNull(
        when {
            arrived > 1 -> tr("$arrived titres sont passés en FLAC.", "$arrived songs upgraded to FLAC.")
            arrived == 1 -> tr("1 titre est passé en FLAC.", "1 song upgraded to FLAC.")
            else -> null
        },
        tr("Ta source n'a pas donné le fichier FLAC de ${names(refused)}.", "Your source didn’t provide a FLAC file for ${names(refused)}."),
        kept(refused, here),
        refused.filter { it.id in replaced }.takeIf { it.isNotEmpty() }
            ?.let {
                tr(
                    "${names(it)} ${if (it.size > 1) "ont été téléchargés" else "a été téléchargé"} en qualité ordinaire à la place.",
                    "${names(it)} ${if (it.size > 1) "were" else "was"} downloaded in standard quality instead.",
                )
            },
        refused.filter { it.id !in replaced && it.id !in here }.takeIf { it.isNotEmpty() }?.let(::nowhere),
    ).joinToString("\n\n")

    /** Une recherche sans résultat : [songs] cherchés, sur les [size] titres de l'album, ou ([localOnly]) sur ceux qui sont sur l'appareil. */
    fun notFound(album: String, songs: List<Track>, size: Int, localOnly: Boolean): String = when {
        songs.size < size -> tr(
            "Aucun FLAC trouvé pour ${names(songs)}. " + if (localOnly) "Tes autres titres locaux sont déjà en FLAC." else "Le reste de l'album est déjà en FLAC.",
            "No FLAC found for ${names(songs)}. " + if (localOnly) "Your other local songs are already in FLAC." else "The rest of the album is already in FLAC.",
        )
        localOnly -> tr(
            "Aucun FLAC trouvé pour tes titres locaux de « $album ».",
            "No FLAC found for your local songs from “$album”.",
        )
        else -> tr(
            "Aucun titre de « $album » trouvé en FLAC sur tes sources.",
            "No songs from “$album” found in FLAC on your sources.",
        )
    }

    /** Ni leur source, ni aucune autre, ne donne ces titres. */
    fun nowhere(songs: List<Track>): String = tr(
        "Aucune autre source ne donne le fichier de ${names(songs)}.",
        "No other source provides the file for ${names(songs)}.",
    )

    /** À la fin d'une recherche : ces titres sont annoncés par [sources], qui n'en donnent pas le fichier. */
    fun announcedOnly(refused: List<Track>, sources: List<String>, here: Set<String>): String = if (AppLocale.isEnglish) {
        val who = sources.joinToString(" and ").ifEmpty { "Your source" }
        val (lists, provide) = if (sources.size > 1) "list" to "aren’t providing" else "lists" to "isn’t providing"
        listOfNotNull(
            "$who $lists ${names(refused)} in FLAC, but $provide ${if (refused.size > 1) "their files" else "the file"} right now.",
            kept(refused, here),
        ).joinToString("\n\n")
    } else {
        val who = sources.joinToString(" et ").ifEmpty { "Ta source" }
        val (says, gives) = if (sources.size > 1) "annoncent" to "ne donnent pas" else "annonce" to "ne donne pas"
        listOfNotNull(
            "$who $says ${names(refused)} en FLAC, mais $gives ${if (refused.size > 1) "leurs fichiers" else "le fichier"} pour le moment.",
            kept(refused, here),
        ).joinToString("\n\n")
    }

    /** Rien n'est perdu : le fichier d'avant reste. Null si aucun de ces titres n'est sur l'appareil. */
    private fun kept(songs: List<Track>, here: Set<String>): String? {
        val mine = songs.filter { it.id in here }
        if (mine.isEmpty()) return null
        val format = mine.map { it.format }.distinct().singleOrNull()?.takeIf { it != com.ikko.aura.data.model.AudioFormat.UNKNOWN && it != com.ikko.aura.data.model.AudioFormat.FLAC }?.name
        return if (AppLocale.isEnglish) {
            (if (mine.size > 1) "They remain" else "It remains") + (if (format != null) " in $format" else " in the current quality") + " on your device."
        } else {
            (if (mine.size > 1) "Ils restent" else "Il reste") + (if (format != null) " en $format" else " dans la qualité actuelle") + " sur l'appareil."
        }
    }
}
