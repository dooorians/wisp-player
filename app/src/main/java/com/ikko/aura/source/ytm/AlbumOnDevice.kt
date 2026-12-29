package com.ikko.aura.source.ytm

import android.content.Context
import com.ikko.aura.data.model.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What the app has of one album: the songs it [known] (offered by their source, or downloaded), and among them those that are files of the
 * device, [downloaded], in album order. [size] is how many songs its source gives it, 0 while no source has said. From it an album's page
 * knows, at once, whether it is the album on the device (and then whether all of it is: the check in place of the source switch) or one that
 * waits for its source.
 */
class AlbumOnDevice(val known: List<Track>, val downloaded: List<Track>, val size: Int = 0) {
    /** Any of the album is a file of the device: what the "Local" side of the source switch has to show. */
    val hasLocal: Boolean get() = downloaded.isNotEmpty()

    /** L'app connaît tous les titres de l'album : son côté « En ligne » peut se montrer sans attendre la source. */
    val allKnown: Boolean get() = size > 0 && known.size == size && known.all { it.trackNumber in 1..size }

    /**
     * Every song of the album is downloaded: the page shows the check, not the source switch. The app may have met only some of the album's
     * songs, so its real size counts when it is known, and a gap in the numbers when it is not.
     */
    val complete: Boolean = run {
        if (downloaded.isEmpty()) return@run false
        val here = downloaded.mapTo(HashSet()) { it.id }
        val missing = known.filter { it.id !in here }
        if (size > 0) downloaded.size >= size && missing.none { it.trackNumber in 1..size }
        else missing.isEmpty() && downloaded.maxOf { it.trackNumber } <= downloaded.size
    }

    companion object {
        val None = AlbumOnDevice(emptyList(), emptyList())

        /** An album with [kept] songs in the library, out of [size] (0 when no source has said): it can be added until it is whole. */
        fun canAdd(kept: Int, size: Int): Boolean = kept == 0 || size > 0 && kept < size

        /** [candidates] are the album's known songs, as they are kept (a song with no known place on the album after those that have one); [doneKeys] the keys of the downloads that have finished (others' included). */
        fun of(candidates: List<Track>, doneKeys: Set<String>, size: Int = 0): AlbumOnDevice {
            val known = once(candidates, doneKeys)
            return AlbumOnDevice(known, known.filter { it.id in doneKeys }.sortedBy { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE }, size)
        }

        /**
         * Chaque titre une fois : le FLAC qu'une extension propose pour un titre est gardé sous le même album, et comptait pour un titre de plus.
         * Reste celui qui est sur l'appareil, sinon celui de la source de l'album.
         */
        private fun once(songs: List<Track>, doneKeys: Set<String>): List<Track> {
            fun extension(t: Track) = t.id.startsWith("addon:")
            if (songs.none(::extension)) return songs
            val kept = ArrayList<Track>(songs.size)
            for (t in songs.sortedBy { if (it.id in doneKeys) 0 else if (!extension(it)) 1 else 2 }) {
                val twin = extension(t) && kept.any { (it.trackNumber <= 0 || t.trackNumber <= 0 || it.trackNumber == t.trackNumber) && FlacTwins.sameTitle(it.title, t.title) } ||
                    !extension(t) && t.id !in doneKeys && kept.any { extension(it) && (it.trackNumber <= 0 || t.trackNumber <= 0 || it.trackNumber == t.trackNumber) && FlacTwins.sameTitle(it.title, t.title) }
                if (!twin) kept += t
            }
            val ids = kept.mapTo(HashSet()) { it.id }
            return songs.filter { it.id in ids }
        }

        /**
         * La coche, ou le sélecteur « En ligne / Local ». Une seule règle pour les deux côtés : la page montre l'album entier ([whole]) et
         * chacun de ses titres est un fichier de l'appareil. Des titres dont on ne sait pas encore s'ils sont tout l'album ne la donnent pas.
         */
        fun showsCheck(loading: Boolean, songs: List<Track>, whole: Boolean, downloads: Map<String, DownloadEntry>): Boolean =
            !loading && whole && songs.isNotEmpty() && songs.all { downloads[it.id]?.onDevice == true }
    }
}

/** Le nombre de titres de chaque album, tel que sa source l'a donné : gardé, pour savoir sans réseau si l'appareil l'a en entier. */
@Singleton
class AlbumSizes @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val store by lazy { context.getSharedPreferences("album_sizes", Context.MODE_PRIVATE) }

    fun of(albumRef: String): Int = store.getInt(albumRef, 0)

    fun put(albumRef: String, size: Int) {
        if (albumRef.isNotBlank() && size > 0 && of(albumRef) != size) store.edit().putInt(albumRef, size).apply()
    }
}
