package com.ikko.aura.source

import com.ikko.aura.data.model.Track
import com.ikko.aura.reco.ArtistNames
import com.ikko.aura.source.hifi.FlacFinds
import com.ikko.aura.source.jiosaavn.JioSaavnClient
import com.ikko.aura.source.jiosaavn.JioSaavnTracks
import com.ikko.aura.source.ytm.FlacTwins
import com.ikko.aura.source.ytm.YTM
import com.ikko.aura.source.ytm.YTM_SCHEME
import com.ikko.aura.source.ytm.YtmClient
import com.ikko.aura.source.ytm.YtmLibrary
import com.ikko.aura.net.NetGuard
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Où trouver le même enregistrement quand sa source refuse d'en donner le fichier (voir [FlacTwins.canStandFor]). Le téléchargement et l'écoute
 * s'en servent : un titre annoncé par une source et refusé par elle n'est ni un titre manquant, ni un titre sauté.
 */
@Singleton
class SongElsewhere @Inject constructor(
    private val client: YtmClient,
    private val jioSaavn: JioSaavnClient,
    private val library: YtmLibrary,
    private val finds: FlacFinds,
) {
    private fun asked(song: Track) = "${song.title} ${ArtistNames.primary(song.artist)}".trim()

    /** Ses autres identifiants sur YouTube Music : une chanson y est une fois par disque qui la porte, et tous ne sont pas refusés. */
    fun onYouTube(song: Track, except: Set<String>): List<String> =
        if (!client.isEnabled()) emptyList()
        else client.search(asked(song)).songs
            .filter { it.videoId !in except && FlacTwins.canStandFor(song.title, song.artist, song.durationMs, it.title, it.artist, it.durationMs) }
            .map { it.videoId }.distinct().take(AT_MOST)

    /** Ses identifiants sur JioSaavn. */
    suspend fun onSaavn(song: Track): List<String> =
        jioSaavn.searchSongs(asked(song)).map(JioSaavnTracks::trackOf)
            .filter { it.id != song.id && FlacTwins.canStandFor(song.title, song.artist, song.durationMs, it.title, it.artist, it.durationMs) }
            .map { it.id.substringAfter(':') }.distinct().take(AT_MOST)

    /** De quoi lire [key] autrement, quand sa source ne le donne pas : le titre dont il était le FLAC, puis les mêmes enregistrements. */
    suspend fun playable(key: String): List<PlayableSource> = withContext(Dispatchers.IO) {
        if (!NetGuard.isOnline() || !YtmLibrary.isStreamedId(key)) return@withContext emptyList()
        val songKey = finds.songOf(key)
        val song = library.findById(songKey) ?: return@withContext emptyList()
        val own = songKey.takeIf { it.startsWith("${YTM.value}:") }?.substringAfter(':')
        fun ytm(id: String) = PlayableSource(SourceTrackRef(YTM, id), "$YTM_SCHEME://$id", randomAccess = false)
        if (songKey != key && own != null && client.isEnabled()) return@withContext listOf(ytm(own))
        val there = attempt { onYouTube(song, setOfNotNull(own)) }.map(::ytm)
        there.ifEmpty { attempt { onSaavn(song) }.map { PlayableSource(SourceTrackRef(SourceId("jiosaavn"), it), "jiosaavn://$it", randomAccess = false) } }
    }

    private inline fun <T> attempt(block: () -> List<T>): List<T> = try {
        block()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }

    private companion object {
        const val AT_MOST = 2
    }
}
