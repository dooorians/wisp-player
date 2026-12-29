package com.ikko.aura.source.ytm

import com.ikko.aura.reco.ArtistNames

/** Who sings each song of an album. Pure. */
object AlbumCredits {
    private const val TOPIC = " - Topic"
    private val SEVERAL = Regex(
        "motion picture|soundtrack|music from|songs from|original score|bande originale|various artists|\\bost\\b",
        RegexOption.IGNORE_CASE,
    )

    /**
     * The artist of a song listed under [uploader]. The songs under the same name as the first one ([firstUploader]) are the album's artist's
     * ([albumArtist], read from the first song's own page: a channel is not always named as its artist). A song listed under another name is
     * that name's: a film's album has a singer per song, and all of them were given to the first.
     */
    fun songArtist(uploader: String, firstUploader: String, albumArtist: String): String {
        val name = uploader.trim()
        if (name.endsWith(TOPIC, ignoreCase = true)) return name.dropLast(TOPIC.length).trim()
        val plain = name.replace(Regex("(?i)vevo$"), "").trim()
        return when {
            plain.isEmpty() || name.equals(firstUploader.trim(), ignoreCase = true) -> albumArtist
            ArtistNames.key(plain).replace(" ", "") == ArtistNames.key(albumArtist).replace(" ", "") -> albumArtist
            else -> plain
        }
    }

    /** An album whose name says it may gather several artists (a film's, a series'). */
    fun mayGatherArtists(title: String): Boolean = SEVERAL.containsMatchIn(title)
}
