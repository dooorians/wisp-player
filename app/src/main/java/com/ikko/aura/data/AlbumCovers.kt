package com.ikko.aura.data

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ikko.aura.data.model.Track
import com.ikko.aura.source.ytm.YtmLibrary
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The covers the listener chose for albums, by album id. The library carries them on its songs; a page that lists an album from its source, or
 * from its downloads, does not: it showed the chosen cover at its top, and played its songs under the old one.
 */
object AlbumCovers {
    /** Kept up to date by the library (see [LocalMusicRepository]). */
    val chosen = MutableStateFlow<Map<Long, String>>(emptyMap())

    /** The same, read by what draws: a cover on screen changes when another is chosen, without each picture of a list listening for itself. */
    var shown by mutableStateOf<Map<Long, String>>(emptyMap())
        private set

    fun publish(covers: Map<Long, String>) {
        chosen.value = covers
        shown = covers
    }

    /**
     * The cover chosen for the album a picture is kept in memory under ([key]: the album's id, or "ytmalbum:" and its reference); null when none
     * was, or when the picture is not an album's.
     */
    fun chosenFor(key: String?, covers: Map<Long, String> = chosen.value): String? {
        if (key == null || covers.isEmpty()) return null
        val id = if (key.startsWith(YTM_ALBUM)) YtmLibrary.pseudoAlbumId(key.substring(YTM_ALBUM.length)) else key.toLongOrNull()
        return id?.let(covers::get)?.takeIf(String::isNotBlank)
    }

    private const val YTM_ALBUM = "ytmalbum:"

    /** A picture the listener chose: a file of the app's own. */
    fun isChosen(uri: Uri?): Boolean = uri?.scheme == "file" && uri.path?.contains("/custom_covers/") == true

    /** The song under the cover chosen for its album, wherever it was started from; one that has a cover of its own keeps it. */
    fun under(track: Track, covers: Map<Long, String> = chosen.value, parse: (String) -> Uri = Uri::parse): Track {
        val cover = covers[track.albumId]?.takeIf(String::isNotBlank) ?: return track
        return if (isChosen(track.artworkUri)) track else track.copy(artworkUri = parse(cover))
    }

    /** The cover chosen for the album [tracks] are, whichever of its sources it was chosen on. */
    fun of(tracks: List<Track>, covers: Map<Long, String> = chosen.value): String? =
        if (covers.isEmpty()) null else tracks.firstNotNullOfOrNull { covers[it.albumId]?.takeIf(String::isNotBlank) }

    /** The songs of one album under the cover chosen for it; the same list when none was. */
    fun on(tracks: List<Track>, covers: Map<Long, String> = chosen.value, parse: (String) -> Uri = Uri::parse): List<Track> {
        val cover = of(tracks, covers)?.let(parse) ?: return tracks
        return tracks.map { if (it.artworkUri == cover) it else it.copy(artworkUri = cover) }
    }

    /** Every album id the songs of a page go by: one album comes from several sources, each with its own. */
    fun idsOf(albumId: Long, tracks: List<Track>): Set<Long> =
        (listOf(albumId) + tracks.map { it.albumId }).filterTo(LinkedHashSet()) { it != -1L && it != 0L }

    /** [ids], and the album's other ids when only one is known (from one of its songs): those that were given the very same file. */
    fun withSameCover(ids: Set<Long>, covers: Map<Long, String> = chosen.value): Set<Long> {
        val files = ids.mapNotNullTo(HashSet()) { id -> covers[id]?.takeIf { "/custom_covers/" in it } }
        return if (files.isEmpty()) ids else ids + covers.filterValues { it in files }.keys
    }
}

/** What a song's cover is kept in memory under: its album's, but a chosen cover's own address, or the old picture answers for the new one. */
fun Track.coverKey(): String =
    artworkUri?.takeIf(AlbumCovers::isChosen)?.toString() ?: albumId.toString().let { AlbumCovers.chosenFor(it) ?: it }
