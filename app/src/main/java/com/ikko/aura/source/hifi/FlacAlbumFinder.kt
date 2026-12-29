package com.ikko.aura.source.hifi

import android.net.Uri
import com.ikko.aura.data.model.AudioFormat
import com.ikko.aura.data.model.Track
import com.ikko.aura.navigation.streamedAlbumRoute
import com.ikko.aura.reco.ArtistNames
import com.ikko.aura.reco.TrackIdentity
import com.ikko.aura.source.addon.AddonClient
import com.ikko.aura.source.addon.AddonStore
import com.ikko.aura.source.addon.AudioQualityTier
import com.ikko.aura.source.addon.model.AddonSearchResult
import com.ikko.aura.source.addon.model.InstalledAddon
import com.ikko.aura.source.ytm.FlacHeader
import com.ikko.aura.source.ytm.FlacTwins
import com.ikko.aura.source.remote.RemoteSources
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Ce qu'une source a de l'album : [found] donne le FLAC de chaque titre par son identifiant ; sinon [route] ouvre l'album chez elle. */
data class FlacAlbumHit(
    val sourceName: String,
    val title: String,
    val subtitle: String,
    val route: String? = null,
    val found: Map<String, Track> = emptyMap(),
)

data class FlacAlbumCheckResult(
    val hasAnyFlacSource: Boolean,
    val hits: List<FlacAlbumHit>,
    /** Les titres qu'une source annonce en FLAC sans donner leur fichier, et qu'aucune autre ne donne. */
    val refused: Set<String> = emptySet(),
    /** Les sources qui les annoncent. */
    val refusedBy: List<String> = emptyList(),
)

@EntryPoint
@InstallIn(SingletonComponent::class)
interface FlacAlbumFinderEntryPoint {
    fun flacAlbumFinder(): FlacAlbumFinder
    fun flacFinds(): FlacFinds
    fun songFacts(): com.ikko.aura.source.SongFactsReader
}

/**
 * Cherche les titres d'un album en FLAC sur les sources de l'utilisateur (extensions, Hi-Fi, serveurs personnels). Rien n'est annoncé qui ne
 * soit vrai : seulement les titres de l'album reconnus chez la source, et dont elle donne bien le fichier quand on le lui demande. Son catalogue
 * ne suffit pas : il annonce en FLAC des titres dont le fichier est introuvable (404), que l'on croyait trouvés, puis que l'on ne recevait pas.
 */
@Singleton
class FlacAlbumFinder @Inject constructor(
    private val hiFiClient: HiFiClient,
    private val addonStore: AddonStore,
    private val addonClient: AddonClient,
    private val remoteSources: RemoteSources,
    private val finds: FlacFinds,
) {
    /** [songs] : les titres à chercher. [onCheck] : combien de fichiers ont été demandés, sur combien. */
    suspend fun search(
        albumTitle: String, artistName: String, songs: List<Track>, onCheck: (Int, Int) -> Unit = { _, _ -> },
    ): FlacAlbumCheckResult = withContext(Dispatchers.IO) {
        val checks = Checks(onCheck)
        val title = albumTitle.trim()
        val artist = ArtistNames.primary(artistName).ifBlank { artistName.trim() }
        val query = "$title $artist".trim()
        val wantTitle = TrackIdentity.baseKey(title)
        fun sameAlbum(other: String) = TrackIdentity.baseKey(other) == wantTitle
        fun byArtist(credit: String) = artist.isEmpty() || ArtistNames.isCredited(artist, credit)

        val addons = addonStore.addons.value.filter { it.enabled }
        val remotes = remoteSources.active()
        val hifiOn = hiFiClient.isEnabled()
        val hasSources = addons.isNotEmpty() || remotes.isNotEmpty() || hifiOn
        if (!hasSources || query.isEmpty()) return@withContext FlacAlbumCheckResult(hasSources, emptyList())

        val hits = coroutineScope {
            val hifi: Deferred<List<FlacAlbumHit>> = async {
                if (!hifiOn) emptyList() else quietly {
                    hiFiClient.searchSongsOrThrow(query, 20)
                        .filter { item -> item.album?.let { sameAlbum(it.title) } == true && byArtist(HiFiTracks.artistOf(item)) }
                        .groupBy { it.album!!.id }
                        .mapNotNull { (id, list) ->
                            val all = hiFiClient.albumDetails(id.toString())?.tracks?.map(HiFiTracks::trackOf).orEmpty().ifEmpty { list.map(HiFiTracks::trackOf) }
                            val found = match(songs, all.filter { it.isLossless })
                            hit("Hi-Fi (Monochrome)", list.first().album?.title.orEmpty().ifBlank { title }, songs, checks.served("Hi-Fi (Monochrome)", found) { track ->
                                hiFiClient.getStreamUrl(track.id.substringAfter(':')) != null
                            })
                        }
                }
            }
            val servers = remotes.map { handle ->
                async {
                    quietly {
                        handle.client.search(query).albums.filter { sameAlbum(it.title) && byArtist(it.artist) }.mapNotNull { album ->
                            val lossless = handle.client.album(album.id).songs.count { LosslessClaim.of(it.suffix, null) == LosslessClaim.Yes }
                            if (lossless == 0) null
                            else FlacAlbumHit(handle.config.name, album.title, countOf(lossless), route = streamedAlbumRoute("${handle.config.id}:${album.id}", online = true))
                        }
                    }
                }
            }
            val extensions = addons.map { addon ->
                async {
                    quietly {
                        listOfNotNull(hit(addon.name, title, songs, onAddon(addon, songs, query, checks, ::sameAlbum, ::byArtist)))
                    }
                }
            }
            hifi.await() + servers.awaitAll().flatten() + extensions.awaitAll().flatten()
        }
        val refused = checks.refused.keys - hits.flatMapTo(HashSet()) { it.found.keys }
        // Retenu d'une recherche d'avant, un FLAC que sa source ne donne pas n'est plus annoncé nulle part.
        finds.forgetSongs(refused)
        FlacAlbumCheckResult(
            hasAnyFlacSource = true, hits = hits, refused = refused,
            refusedBy = checks.refused.filterKeys { it in refused }.values.flatten().map { it.first }.distinct(),
        )
    }

    /** Demande à chaque source les fichiers qu'elle annonce, et retient ceux qu'elle ne donne pas (par titre : la source et son FLAC). */
    private class Checks(private val onCheck: (Int, Int) -> Unit) {
        val refused = java.util.concurrent.ConcurrentHashMap<String, List<Pair<String, String>>>()
        private val asked = java.util.concurrent.atomic.AtomicInteger()
        private val total = java.util.concurrent.atomic.AtomicInteger()

        suspend fun served(source: String, found: Map<String, Track>, gives: suspend (Track) -> Boolean): Map<String, Track> = coroutineScope {
            val gate = Semaphore(ASKED_AT_ONCE)
            if (found.isEmpty()) return@coroutineScope found
            onCheck(asked.get(), total.addAndGet(found.size))
            found.map { (song, track) ->
                async {
                    gate.withPermit {
                        val given = try {
                            withTimeoutOrNull(PROOF_MS) { gives(track) } == true
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            false
                        }
                        if (!given) refused.merge(song, listOf(source to track.id)) { a, b -> a + b }
                        onCheck(asked.incrementAndGet(), total.get())
                        if (given) song to track.copy(format = AudioFormat.FLAC) else null
                    }
                }
            }.awaitAll().filterNotNull().toMap()
        }
    }

    /**
     * Les FLAC d'une extension. La recherche de l'album ne rend que ses premiers résultats : un titre qui n'y est pas est cherché par son nom avant
     * de passer pour absent.
     */
    private suspend fun onAddon(
        addon: InstalledAddon,
        songs: List<Track>,
        query: String,
        checks: Checks,
        sameAlbum: (String) -> Boolean,
        byArtist: (String) -> Boolean,
    ): Map<String, Track> = coroutineScope {
        val gate = Semaphore(ASKED_AT_ONCE)
        fun List<AddonSearchResult>.asTracks() = mapNotNull { r ->
            val claim = LosslessClaim.of(r.format, r.audioQuality)
            if (r.id.isBlank() || claim == LosslessClaim.No) null else trackOf(addon, r, claim == LosslessClaim.Yes)
        }
        val ofAlbum = addonClient.search(addon.baseUrl, query, AudioQualityTier.LOSSLESS).tracks
            .filter { (it.album.isBlank() || sameAlbum(it.album)) && byArtist(it.artist) }.asTracks()
        val found = LinkedHashMap(match(songs, ofAlbum))
        songs.filter { it.id !in found }.take(ASKED_BY_NAME).map { song ->
            async {
                gate.withPermit {
                    val lead = ArtistNames.primary(song.artist)
                    val other = quietly { addonClient.search(addon.baseUrl, "${song.title} $lead".trim(), AudioQualityTier.LOSSLESS).tracks }
                        // Venu d'un autre disque, c'est le même enregistrement seulement si sa durée le dit.
                        .filter { r ->
                            ArtistNames.isCredited(lead, r.artist) && (sameAlbum(r.album) || (song.durationMs > 0 && r.duration > 0 && kotlin.math.abs(r.duration * 1000L - song.durationMs) <= SAME_LENGTH_MS))
                        }.asTracks()
                    match(listOf(song), other)[song.id]?.let { song.id to it }
                }
            }
        }.awaitAll().filterNotNull().toMap(found)
        val proven = checks.served(addon.name, found) { isFlac(addon, it) }
        android.util.Log.i("FlacFinder", "${addon.name} : ${songs.size} titres, ${ofAlbum.size} par l'album, ${found.size} reconnus, ${proven.size} donnés en FLAC")
        // Dans l'ordre de l'album.
        songs.mapNotNull { s -> proven[s.id]?.let { s.id to it } }.toMap()
    }

    /** Le fichier demandé comme le téléchargement le demandera. Si l'extension n'en dit pas la qualité, son début dit si c'est un FLAC. */
    private suspend fun isFlac(addon: InstalledAddon, track: Track): Boolean {
        val stream = addonClient.resolveWithFailover(
            addon.id, track.id.substringAfter('/'), AudioQualityTier.LOSSLESS, listOf(addon), titleHint = track.title, artistHint = track.artist,
        ) ?: return false
        return when (LosslessClaim.of(stream.format.ifBlank { stream.codec }, stream.quality)) {
            LosslessClaim.Yes -> true
            LosslessClaim.No -> false
            LosslessClaim.Unsaid -> runCatching { com.ikko.aura.source.OnlineFile.open(stream.url).header }.getOrNull() != null
        }
    }

    private fun match(songs: List<Track>, there: List<Track>): Map<String, Track> =
        FlacTwins.match(songs, there, { it.title }, { it.durationMs }, { it.id })

    private fun hit(source: String, title: String, songs: List<Track>, found: Map<String, Track>): FlacAlbumHit? =
        if (found.isEmpty()) null
        else FlacAlbumHit(source, title, if (found.size == songs.size && songs.size > 1) "les ${songs.size} titres" else "${countOf(found.size)} sur ${songs.size}", found = found)

    private fun countOf(n: Int) = if (n > 1) "$n titres" else "1 titre"

    private fun trackOf(addon: InstalledAddon, r: AddonSearchResult, lossless: Boolean) = Track(
        id = "addon:${addon.id}/${r.id}",
        title = r.title,
        artist = r.artist,
        album = r.album,
        artistId = 0L,
        albumId = -(("${addon.id}:${r.album}").hashCode().toLong() and 0x7FFF_FFFFL) - 600_000_000L,
        artworkUri = r.artworkURL?.let(Uri::parse),
        contentUri = Uri.parse(r.streamURL ?: "addon://${addon.id}/${r.id}")
            .buildUpon()
            .appendQueryParameter("title", r.title)
            .appendQueryParameter("artist", r.artist)
            .build(),
        durationMs = r.duration * 1000L,
        format = if (lossless) AudioFormat.FLAC else AudioFormat.UNKNOWN,
    )

    private inline fun <T> quietly(block: () -> List<T>): List<T> = try {
        block()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        android.util.Log.w("FlacFinder", "pas de réponse", e)
        emptyList()
    }

    private companion object {
        const val ASKED_AT_ONCE = 3
        const val ASKED_BY_NAME = 40
        const val SAME_LENGTH_MS = 3_000L
        const val PROOF_MS = 40_000L
    }
}
