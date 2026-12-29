package com.ikko.aura.data.playlist

import com.ikko.aura.data.model.Track
import com.ikko.aura.i18n.tr
import com.ikko.aura.viewmodel.sortKey

/** How a playlist's page shows its songs. Kept per playlist; the order the listener made ([MANUAL]) is never lost to another one. */
enum class PlaylistSort(private val frLabel: String, private val enLabel: String) {
    MANUAL("Ordre de la playlist", "Playlist Order"),
    TITLE("Titre", "Title"),
    ARTIST("Artiste", "Artist"),
    ADDED("Ajoutés récemment", "Recently Added"),
    DURATION("Durée", "Duration");

    val label: String get() = tr(frLabel, enLabel)

    companion object {
        fun of(name: String?): PlaylistSort = entries.firstOrNull { it.name == name } ?: MANUAL
    }
}

/** [tracks] (in the playlist's own order) as [sort] shows them. Equal songs keep the playlist's order. */
internal fun sortedForPlaylist(tracks: List<Track>, addedAtMs: Map<String, Long>, sort: PlaylistSort): List<Track> {
    if (sort == PlaylistSort.MANUAL || tracks.size < 2) return tracks
    // The keys once per song, not once per comparison: they fold the accents.
    fun byKeys(first: (Track) -> String, second: (Track) -> String): List<Track> = tracks
        .map { Triple(sortKey(first(it)), sortKey(second(it)), it) }
        .sortedWith(compareBy({ it.first }, { it.second }))
        .map { it.third }
    return when (sort) {
        PlaylistSort.MANUAL -> tracks
        PlaylistSort.TITLE -> byKeys({ it.title }, { it.artist })
        PlaylistSort.ARTIST -> byKeys({ it.artist }, { it.title })
        PlaylistSort.ADDED -> tracks.sortedByDescending { addedAtMs[it.id] ?: 0L }
        PlaylistSort.DURATION -> tracks.sortedBy { it.durationMs }
    }
}

/**
 * [ids] (a playlist's entries, in order) once the songs of [wanted] are put in that order. What [wanted] does not name (a song whose file is
 * gone for now, one added in the meantime) keeps its place, and what the playlist no longer has is left out.
 */
internal fun reorderedIds(ids: List<String>, wanted: List<String>): List<String> {
    val known = ids.toHashSet()
    val moving = wanted.filter { it in known }.distinct()
    val named = moving.toHashSet()
    val next = moving.iterator()
    return ids.map { if (it in named) next.next() else it }
}

/** The songs of [tracks] in the order of [ids], the ones being arranged on screen; a song [ids] does not know comes last. */
internal fun arrangedBy(ids: List<String>, tracks: List<Track>): List<Track> {
    val rank = HashMap<String, Int>(ids.size * 2)
    ids.forEachIndexed { i, id -> rank[id] = i }
    return tracks.sortedBy { rank[it.id] ?: Int.MAX_VALUE }
}
