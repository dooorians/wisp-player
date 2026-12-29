package com.ikko.aura.source

import com.ikko.aura.data.home.SectionAlbum
import com.ikko.aura.data.model.Track
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.reco.AlbumIdentity
import com.ikko.aura.reco.ArtistNames
import com.ikko.aura.reco.RecoItemTracks
import com.ikko.aura.source.ytm.AlbumRefResolver
import com.ikko.aura.source.ytm.YtmClient
import com.ikko.aura.source.ytm.YtmLibrary
import com.ikko.aura.util.BoundedLruMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext

/**
 * An album known by its name alone (a chart's, a recommendation's) that a tap opens before its page is found: the page opens at once and
 * looks for itself. The tap used to wait on Home for the answer, with nothing to show for it, and a slow source looked like a dead tile.
 */
object WantedAlbums {
    private const val MARK = "~"
    private const val BETWEEN = "\u001F"
    private val tiles = BoundedLruMap<String, SectionAlbum>(64)
    private val missing = MutableSharedFlow<SectionAlbum>(extraBufferCapacity = 8)

    /** The albums whose page was looked for and does not exist: Home puts another in their place. */
    val notFound: SharedFlow<SectionAlbum> = missing.asSharedFlow()

    fun idOf(title: String, artist: String): String = MARK + title + BETWEEN + artist

    /** The page of [item], to be found by the page itself. */
    fun routeOf(item: SectionAlbum): String {
        val id = idOf(item.title, item.artist)
        tiles[id] = item
        return AuraDestination.YtmAlbumPattern.route(id, online = true)
    }

    /** The album a page is asked for by name; null when [id] is a reference. After a restart only its name is left, which is enough. */
    fun read(id: String): SectionAlbum? {
        if (!id.startsWith(MARK) || BETWEEN !in id) return null
        return tiles[id] ?: SectionAlbum(id.removePrefix(MARK).substringBefore(BETWEEN), id.substringAfter(BETWEEN))
    }

    fun sayMissing(item: SectionAlbum) { missing.tryEmit(item) }
}

/** Finds the page of an album Home offers: by its name, in its artist's albums, or through one of its songs. */
@Singleton
class HomeAlbumFinder @Inject constructor(
    private val albumRefs: AlbumRefResolver,
    private val ytm: YtmClient,
    private val albumResolver: StreamedAlbumResolver,
) {
    /** The album's reference: the one its source gave, else the first way that leads to it; null when none does. */
    suspend fun refOf(item: SectionAlbum): String? {
        item.ref?.let { return it }
        albumRefs.known(item.title, item.artist)?.let { return it }
        return lookFor(item)?.also { albumRefs.learn(item.title, item.artist, it) }
    }

    /** Whether the album's page is known already, with nothing to ask. */
    fun knows(item: SectionAlbum): Boolean = item.ref != null || albumRefs.known(item.title, item.artist) != null

    private suspend fun lookFor(item: SectionAlbum): String? {
        // Single find(..., loose = true) checks exact match first and reuses its per-query cache for the loose edition pass.
        albumRefs.find(item.title, item.artist, loose = true)?.let { return it }
        // The artist's own albums: finds the ones buried or omitted by the search of a title.
        if (item.artist.isNotBlank()) {
            val fromArtist = withContext(Dispatchers.IO) {
                ArtistNames.leading(item.artist).firstNotNullOfOrNull { artist ->
                    runCatching { ytm.artistAlbums(artist) }.getOrDefault(emptyList())
                        .mapNotNull { a -> AlbumIdentity.fit(item.title, a.title)?.let { fit -> a to fit } }
                        .maxByOrNull { it.second }?.first?.id
                }
            }
            if (!fromArtist.isNullOrBlank()) return fromArtist
        }
        val track = item.items.firstOrNull()?.let { with(RecoItemTracks) { it.toTrack() } } ?: songFor(item.title, item.artist) ?: return null
        track.remoteAlbumId?.takeIf { it.isNotBlank() }?.let { return it }
        // The song says which album it is on: the way to a single the search of albums does not list.
        if (track.id.startsWith("ytm:")) {
            val on = withContext(Dispatchers.IO) { runCatching { ytm.albumOfSong(track.id.substringAfter(':')) }.getOrNull() }
            if (on != null && AlbumIdentity.fit(item.title, on.title) != null) return on.id
        }
        val route = albumResolver.routeOf(track) ?: return null
        val path = route.substringBefore('?').split('/')
        return when (path.firstOrNull()) {
            "ytm_album" -> path.getOrNull(1)?.let(android.net.Uri::decode)
            "remote_album" -> if (path.size >= 3) android.net.Uri.decode(path[1]) + ":" + android.net.Uri.decode(path[2]) else null
            else -> null
        }
    }

    /** The song named like the album (a single, a remix), by the same artist: its album is the page to open. */
    private suspend fun songFor(title: String, artist: String): Track? = withContext(Dispatchers.IO) {
        runCatching {
            fun norm(s: String) = s.lowercase().replace(NON_WORD, " ").trim()
            val want = norm(title)
            val credits = ArtistNames.split(artist)
            ytm.search("$title $artist").songs
                .firstOrNull { s -> norm(s.title) == want && ArtistNames.anyCompatible(credits, ArtistNames.split(s.artist)) }
                ?.let(YtmLibrary::trackOf)
        }.getOrNull()
    }

    private companion object {
        val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
    }
}
