package com.ikko.aura.source.ytm

import com.ikko.aura.catalog.Availability
import com.ikko.aura.catalog.CatalogDao
import com.ikko.aura.catalog.CatalogTrackEntity
import com.ikko.aura.catalog.TrackBindingEntity
import com.ikko.aura.data.SettingsStore
import com.ikko.aura.data.model.Track
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn

/**
 * The streamed songs the app knows. Two tiers, one table: the ones the user *kept* (in the library, listed under
 * Titres), and the ones merely *met* — played, queued, put in a playlist or given a heart without being kept — which
 * are remembered so that a playlist, Favoris or a queue restored after a kill can still show them. A song met and
 * never used again is dropped after a while ([prune]).
 *
 * Everything here reads as empty while the source is switched off: the songs are not gone, they are not offered.
 */
@Singleton
class YtmLibrary @Inject constructor(
    private val dao: CatalogDao,
    private val settings: SettingsStore,
    private val downloads: com.ikko.aura.catalog.DownloadDao,
    private val remote: com.ikko.aura.source.remote.RemoteSources,
    private val jioSaavnAlbums: com.ikko.aura.source.jiosaavn.JioSaavnAlbumLinker,
    private val sizes: AlbumSizes,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val keptShared: Flow<List<Track>> =
        combine(
            dao.observeSaved().distinctUntilChanged(),
            settings.ytmEnabled,
            downloads.observeDoneTimes().distinctUntilChanged(),
            dao.observeStreamedSeenTimes().distinctUntilChanged(),
            remote.enabledIds,
        ) { rows, on, doneTimes, seenTimes, others ->
            val doneMap = doneTimes.associateBy { it.key }
            val seenMap = seenTimes.associate { it.trackKey to it.seenAtMs }
            // Downloaded songs are files: they stay whatever the switch says.
            rows.filter { offered(it.key, on, others) || it.key in doneMap }.map { row ->
                trackOf(row, seenMap[row.key] ?: 0L, doneMap[row.key])
            }
        }
            .conflate()
            .distinctUntilChanged()
            .shareIn(scope, SharingStarted.WhileSubscribed(5_000L), replay = 1)

    private val knownShared: Flow<List<Track>> =
        combine(
            dao.observeStreamed().distinctUntilChanged(),
            settings.ytmEnabled,
            downloads.observeDoneTimes().distinctUntilChanged(),
            dao.observeStreamedSeenTimes().distinctUntilChanged(),
            remote.enabledIds,
        ) { rows, on, doneTimes, seenTimes, others ->
            val doneMap = doneTimes.associateBy { it.key }
            val seenMap = seenTimes.associate { it.trackKey to it.seenAtMs }
            rows.filter { offered(it.key, on, others) || it.key in doneMap }.map { row ->
                trackOf(row, seenMap[row.key] ?: 0L, doneMap[row.key])
            }
        }
            .conflate()
            .distinctUntilChanged()
            .shareIn(scope, SharingStarted.WhileSubscribed(5_000L), replay = 1)
    private fun entity(track: Track, inLibrary: Boolean) = CatalogTrackEntity(
        key = track.id,
        title = track.title,
        artist = track.artist,
        album = track.album.takeIf { track.remoteAlbumId != null }.orEmpty(),
        durationMs = track.durationMs,
        artworkUrl = track.artworkUri?.toString().orEmpty(),
        inLibrary = inLibrary,
        albumRef = track.remoteAlbumId.orEmpty(),
        year = track.year,
        trackNumber = track.trackNumber,
    )

    private fun binding(track: Track) = TrackBindingEntity(
        track.id.substringBefore(':'), track.id.substringAfter(':'), track.id, "", Availability.AVAILABLE.name, System.currentTimeMillis(),
    )

    /** Makes sure these streamed songs are known; already-kept ones stay kept. Anything that is not streamed is ignored. */
    suspend fun remember(tracks: List<Track>) {
        val streamed = tracks.filter(::isStreamed)
        if (streamed.isEmpty()) return
        dao.rememberItems(streamed.map { entity(it, inLibrary = false) }, streamed.map(::binding))
        // A song first met in a search and now played from its album learns which album it is on.
        // Toutes en une transaction (voir CatalogDao.attachAlbums) : les mêmes UPDATE, une seule ouverture et un seul réveil des observateurs.
        val attachments = streamed.filter { it.remoteAlbumId != null }
            .map { com.ikko.aura.catalog.AlbumAttachment(it.id, it.album, it.remoteAlbumId.orEmpty()) }
        if (attachments.isNotEmpty()) dao.attachAlbums(attachments)
    }

    /** Puts these songs in the library in a single batch transaction (no per-track Room observer storm). */
    suspend fun keep(tracks: List<Track>) {
        val streamed = inHomeAlbum(tracks.filter(::isStreamed))
        if (streamed.isEmpty()) return
        dao.saveItems(streamed.map { entity(it, inLibrary = true) }, streamed.map(::binding))
        // A JioSaavn song comes from a search with no album: the catalogue gives it, and the song is then under its album in the library.
        if (streamed.any { it.id.startsWith("jiosaavn:") }) runCatching { jioSaavnAlbums.linkMissing() }
    }

    /** Whether the library is still to be offered this album of another source: it has none of it, or not all of it. */
    suspend fun canAddAlbum(ref: String): Boolean =
        AlbumOnDevice.canAdd(observeKept().first().count { it.remoteAlbumId == ref }, sizes.of(ref))

    /** Takes a song out of the library. Still known, so a playlist that holds it keeps it. */
    suspend fun unkeep(keys: Collection<String>) {
        if (keys.isEmpty()) return
        dao.setInLibraryChunked(keys, false)
    }

    /** Ceux de ces titres qui sont dans la bibliothèque. */
    suspend fun keptAmong(keys: Collection<String>): Set<String> =
        keys.chunked(500).flatMap { dao.tracksByKeys(it) }.filter { it.inLibrary }.mapTo(HashSet()) { it.key }

    /** Met en bibliothèque des titres déjà connus, sans rien récrire d'eux (leur genre, leur année, leur place sur l'album). */
    suspend fun keepKnown(keys: Collection<String>) {
        if (keys.isNotEmpty()) dao.setInLibraryChunked(keys, true)
    }

    /**
     * Un album que la bibliothèque a déjà, donné ici par une autre source : ces titres y prennent leur place, au lieu de faire un second album
     * du même nom à côté du premier.
     */
    private suspend fun inHomeAlbum(tracks: List<Track>): List<Track> {
        if (tracks.none { it.remoteAlbumId != null && it.album.isNotBlank() }) return tracks
        val kept = dao.keptAlbumNames()
        val homes = tracks.filter { it.remoteAlbumId != null && it.album.isNotBlank() }.groupBy { it.remoteAlbumId.orEmpty() }
            .mapNotNull { (ref, songs) ->
                songs.firstNotNullOfOrNull { FlacTwins.homeOf(com.ikko.aura.data.AlbumAsk(ref, it.album, it.artist), kept) }?.let { ref to it }
            }.toMap()
        return if (homes.isEmpty()) tracks else tracks.map { t -> homes[t.remoteAlbumId]?.let { t.copy(remoteAlbumId = it) } ?: t }
    }

    /**
     * Ces titres tels que leur source les donne ; ceux que l'appareil a déjà par une autre source sont ceux de l'appareil. [album] : le leur ;
     * null pour des titres de plusieurs albums.
     */
    suspend fun asOnDevice(tracks: List<Track>, album: String?): List<Track> {
        if (tracks.isEmpty() || album?.isBlank() == true) return tracks
        val here = downloads.doneTimesOf(tracks.map { it.id }).mapTo(HashSet()) { it.key }
        val away = tracks.filter { it.id !in here }
        if (away.isEmpty()) return tracks
        val songs = away.map { SongToMatch(it.id, it.title, it.artist, album ?: it.album, it.remoteAlbumId.orEmpty(), it.durationMs, it.trackNumber, inLibrary = false) }
        val held = FlacTwins.heldOf(songs, album, dao.downloadedToMatch().filter { it.key !in here })
        if (held.isEmpty()) return tracks
        val rows = dao.tracksByKeys(held.values.toList()).associateBy { it.key }
        val done = downloads.doneTimesOf(held.values.toList()).associateBy { it.key }
        return tracks.map { t -> held[t.id]?.let(rows::get)?.let { trackOf(it, 0L, done[it.key]).copy(trackNumber = t.trackNumber) } ?: t }
    }

    /** Tous les titres en ligne connus, pour y reconnaître celui dont un FLAC est le fichier (voir [FlacTwins]). */
    suspend fun songsToMatch(): List<SongToMatch> = dao.songsToMatch()

    /** What the library lists: the kept songs, while the source is on. */
    fun observeKept(): Flow<List<Track>> = keptShared

    /** Every song the app knows, kept or not, while the source is on (and the downloaded ones always). */
    fun observeKnown(): Flow<List<Track>> = knownShared

    suspend fun known(): List<Track> = observeKnown().first()

    /**
     * These streamed songs, by their keys, as [observeKnown] gives them (a source that is off gives only its downloads): what a queue is brought
     * back from, whatever its size and however long ago its songs were met.
     */
    suspend fun songsOf(keys: Collection<String>): List<Track> = keys.distinct().chunked(500).flatMap { some ->
        tracksOf(dao.tracksByKeys(some), downloads.doneTimesOf(some).associateBy { it.key })
    }

    /** The songs of these rows that can be offered: those of a source that is on, and the downloaded ones always. */
    private suspend fun tracksOf(rows: List<CatalogTrackEntity>, doneMap: Map<String, com.ikko.aura.catalog.DoneTime>): List<Track> {
        if (rows.isEmpty()) return emptyList()
        val seenMap = dao.seenTimesOf(rows.map { it.key }).associate { it.trackKey to it.seenAtMs }
        val ytmOn = settings.ytmEnabled.first()
        val others = remote.enabledIds.first()
        return rows.filter { offered(it.key, ytmOn, others) || it.key in doneMap }.map { trackOf(it, seenMap[it.key] ?: 0L, doneMap[it.key]) }
    }

    /** Direct primary-key lookup for a single streamed track without loading the full catalog. */
    suspend fun findById(id: String): Track? = dao.trackByKey(id)?.let(::trackOf)

    /** The keys of the songs that are files of the device (downloaded). */
    fun observeDoneKeys(): Flow<List<String>> = downloads.observeDoneKeys().distinctUntilChanged()

    /**
     * The downloaded songs, one list for every page that asks: each artist's page used to build its own as it opened, and learned that it had a
     * side on the device half-way through its trip, which changed the page while it moved. The last list stays there between two pages.
     */
    val downloadedSongs: kotlinx.coroutines.flow.StateFlow<List<Track>> by lazy {
        combine(observeKnown(), observeDoneKeys()) { known, done ->
            val onDevice = done.toHashSet()
            known.filter { it.id in onDevice }
        }.conflate().flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.WhileSubscribed(5_000L), emptyList())
    }

    private class DownloadedIndex(
        val ref: List<Track>,
        val byArtist: Map<String, List<Track>>,
        val cache: java.util.concurrent.ConcurrentHashMap<String, List<Track>> = java.util.concurrent.ConcurrentHashMap(),
    )

    @Volatile private var creditedIn: DownloadedIndex? = null

    private fun indexOf(downloaded: List<Track>): DownloadedIndex =
        creditedIn?.takeIf { it.ref === downloaded }
            ?: DownloadedIndex(downloaded, downloaded.groupBy { it.artist }).also { creditedIn = it }

    /** Pre-builds the distinct-artist index off the main thread so Frame 1 [downloadedOf] checks never scan every song. */
    fun warmDownloadedIndex(downloaded: List<Track>) {
        if (downloaded.isNotEmpty()) indexOf(downloaded)
    }

    /** The songs of [downloaded] credited to [name] (its first artist): worked out once for a list via its distinct-artist index. */
    fun downloadedOf(name: String, downloaded: List<Track> = downloadedSongs.value): List<Track> {
        if (downloaded.isEmpty()) return emptyList()
        val held = indexOf(downloaded)
        val who = com.ikko.aura.reco.ArtistNames.askName(name)
        return held.cache.getOrPut(who) {
            var singleKey: String? = null
            var matched: HashSet<String>? = null
            for (artist in held.byArtist.keys) {
                if (com.ikko.aura.reco.ArtistNames.isCredited(who, artist, first = 1)) {
                    if (singleKey == null && matched == null) {
                        singleKey = artist
                    } else {
                        val set = matched ?: HashSet<String>(4).also { it.add(singleKey!!); singleKey = null; matched = it }
                        set.add(artist)
                    }
                }
            }
            val matchedSet = matched
            when {
                matchedSet != null -> downloaded.filter { it.artist in matchedSet }
                singleKey != null -> held.byArtist[singleKey].orEmpty()
                else -> emptyList()
            }
        }
    }

    /**
     * What can be played without a network, from these songs: the device's own files and the downloaded ones. A song of
     * another source that was kept but whose file is gone is a stream, and is left out.
     */
    suspend fun withFiles(tracks: List<Track>): List<Track> {
        if (tracks.none(::isStreamed)) return tracks
        val done = downloads.observeDoneKeys().first().toHashSet()
        return tracks.filter { !isStreamed(it) || it.id in done }
    }

    /**
     * The albums of the songs the user has in the library (kept, or downloaded), each with only those songs: what the library's Albums tab lists
     * beside the device's own. An album added with its plus is there as much as one downloaded: the search already lists its songs "in the
     * library", and the tab said otherwise.
     */
    fun observeLibraryAlbums(): Flow<List<com.ikko.aura.data.model.Album>> =
        combine(observeKnown(), observeKept(), downloads.observeDoneKeys().distinctUntilChanged()) { known, kept, done ->
            // The kept songs first, all of them: the known ones are read up to a limit, and the albums past it were missing from the tab.
            val mine = kept.mapTo(HashSet(kept.size + done.size)) { it.id }
            val onDevice = done.toHashSet()
            albumsOf(kept + known.filter { it.id in onDevice && mine.add(it.id) })
        }.conflate().distinctUntilChanged().flowOn(Dispatchers.Default)

    /**
     * The artists of the songs added to the library from the other sources, as the library's Artists tab lists them beside the device's own: an
     * id of their own (negative, so it is never a device artist's), and a page that is the online one.
     */
    fun observeLibraryArtists(): Flow<List<com.ikko.aura.data.model.Artist>> = observeKept().map { kept ->
        kept.filter(::isStreamed)
            .groupBy { com.ikko.aura.reco.ArtistNames.primaryKey(it.artist) }
            .filterKeys { it.isNotEmpty() }
            .map { (key, songs) ->
                com.ikko.aura.data.model.Artist(
                    id = pseudoAlbumId("artist:$key"),
                    name = com.ikko.aura.reco.ArtistNames.primary(songs.first().artist),
                    trackCount = songs.size,
                    albumCount = songs.mapNotNull { it.remoteAlbumId }.distinct().size,
                )
            }
            .sortedBy { it.name.lowercase() }
    }.conflate().distinctUntilChanged().flowOn(Dispatchers.Default)

    /** What the library lists say of each streamed album (by the id they carry): [off] has a song that is not on the device, [whole] has all of its songs there. */
    data class AlbumDeviceState(val off: Set<Long>, val whole: Set<Long>)

    fun observeAlbumDeviceState(): Flow<AlbumDeviceState> = combine(observeKept(), downloads.observeDoneKeys().distinctUntilChanged()) { kept, done ->
        val onDevice = done.toHashSet()
        val off = HashSet<Long>()
        val seen = HashSet<Long>()
        for (t in kept) {
            val ref = t.remoteAlbumId ?: continue
            val id = pseudoAlbumId(ref)
            seen += id
            if (t.id !in onDevice) off += id
        }
        AlbumDeviceState(off, seen - off)
    }.conflate().distinctUntilChanged().flowOn(Dispatchers.Default)

    /**
     * When each downloaded album last gained a song, in seconds, by the id it has in the lists (see [albumsOf]): what the
     * library's "Ajoutés récemment" orders them by, beside the device's own files' dates.
     */
    fun observeDownloadedAlbumDates(): Flow<Map<Long, Long>> =
        combine(observeKept(), downloads.observeDoneTimes().distinctUntilChanged()) { known, done ->
            val finished = done.associate { it.key to it.updatedAt }
            val newest = HashMap<Long, Long>()
            for (t in known) {
                val remote = t.remoteAlbumId ?: continue
                val at = finished[t.id] ?: continue
                newest.merge(pseudoAlbumId(remote), at / 1000L, ::maxOf)
            }
            newest
        }.conflate().distinctUntilChanged().flowOn(Dispatchers.Default)

    /**
     * What an album page can show without a network: the downloaded songs of the album [albumRef] (a playlist id, or
     * `<source>:<albumId>`), in album order. Files, so they are there whatever the source or the connection says.
     */
    suspend fun downloadedOfAlbum(albumRef: String): List<Track> = albumOnDevice(albumRef).downloaded

    /** The songs of the album [albumRef] the app already knows (downloaded or not), in the order it keeps them: what a page can open on before its source answers. */
    suspend fun knownOfAlbum(albumRef: String): List<Track> = albumOnDevice(albumRef).known

    /**
     * What the app has of the album [albumRef], read once: its known songs, the downloaded ones among them, and whether that is all of it.
     *
     * Only the album's own rows are read. This used to be [observeKnown] again for each question (the known songs, the downloaded ones, how
     * many there are), a cold flow that rebuilds the whole catalogue each time it is asked: an album's page asked six times in a row, while
     * the page was opening, and did not know whether to show the check or the source switch until the last answer came.
     */
    suspend fun albumOnDevice(albumRef: String, name: Pair<String, String>? = null): AlbumOnDevice {
        val own = readAlbum(albumRef)
        if (own.hasLocal) return own
        // Rien sous cette référence : le même disque est peut-être là par une autre source.
        val (title, artist) = own.known.firstOrNull()?.let { it.album to it.artist } ?: name ?: return own
        val home = FlacTwins.homeOf(com.ikko.aura.data.AlbumAsk(albumRef, title, artist), dao.keptAlbumNames()) ?: return own
        return readAlbum(home, sizes.of(albumRef)).takeIf { it.hasLocal } ?: own
    }

    private suspend fun readAlbum(albumRef: String, size: Int = 0): AlbumOnDevice {
        // A song met with no album has an empty reference; an empty reference is no album (the whole-catalogue read never matched it either).
        if (albumRef.isEmpty()) return AlbumOnDevice.None
        val rows = dao.streamedOfAlbum(albumRef)
        if (rows.isEmpty()) return AlbumOnDevice.None
        val doneMap = downloads.doneTimesOf(rows.map { it.key }).associateBy { it.key }
        val offeredOrDownloaded = tracksOf(rows, doneMap).let { list ->
            if (list.any { it.trackNumber > 0 }) {
                list.sortedWith(compareBy<Track>({ if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE }, { it.title }))
            } else list
        }
        return AlbumOnDevice.of(offeredOrDownloaded, doneMap.keys, if (size > 0) size else sizes.of(albumRef))
    }

    /** Persists enriched original year and genre for an external album so offline/Local views show them immediately. */
    suspend fun saveAlbumMeta(albumRef: String, year: Int, genre: String?) {
        if (albumRef.isBlank() || (year <= 0 && genre.isNullOrBlank())) return
        dao.updateAlbumMeta(albumRef, year.coerceAtLeast(0), genre.orEmpty().trim())
    }

    /**
     * The album's order as its source lists it ([orderedKeys], first song first), kept on each of its songs the app has: an album opened
     * from the device (its downloaded songs, no network) is then in the album's order, not in the order its songs were saved.
     */
    suspend fun saveTrackNumbers(albumRef: String, orderedKeys: List<String>) {
        if (albumRef.isBlank()) return
        saveSize(albumRef, orderedKeys.size)
        if (orderedKeys.isNotEmpty()) dao.setTrackNumbers(albumRef, orderedKeys)
    }

    /** Combien de titres a l'album, dit par sa source (voir [AlbumSizes]). */
    fun saveSize(albumRef: String, size: Int) = sizes.put(albumRef, size)

    /** These songs as the catalogue knows them (streamed ones only: a device file is not in it under its id), in no particular order. */
    suspend fun tracksOf(keys: List<String>): List<Track> =
        if (keys.isEmpty()) emptyList() else dao.tracksByKeys(keys).map(::trackOf)

    /** The songs of [album] kept under the album's artist though another sings them get theirs, wherever the app wrote it. */
    suspend fun saveArtists(album: YtmAlbum) {
        val was = album.ref.artist
        val updates = album.songs.mapNotNull { song ->
            if (song.artist.isBlank() || song.artist == was) return@mapNotNull null
            com.ikko.aura.catalog.ArtistCorrection(
                key = trackOf(song).id,
                was = was,
                artist = song.artist,
                artistKey = com.ikko.aura.reco.ArtistNames.primaryKey(song.artist),
                canonicalKey = com.ikko.aura.reco.TrackIdentity.canonicalKey(song.artist, song.title),
            )
        }
        if (updates.isNotEmpty()) dao.correctArtists(updates)
    }

    /** The kept YouTube Music albums that may gather several artists (see [AlbumCredits.mayGatherArtists]). */
    suspend fun albumsOfSeveral(): List<String> =
        dao.keptYtmAlbums().filter { AlbumCredits.mayGatherArtists(it.album) }.map { it.albumRef }

    /** The kept YouTube Music and JioSaavn albums whose order is not known yet. */
    suspend fun albumsWithoutOrder(): List<String> = dao.albumsWithoutOrder()

    /** The album's name and artist, as its kept songs carry them; null when the app keeps none of it. */
    suspend fun albumNameOf(albumRef: String): Pair<String, String>? =
        dao.streamedOfAlbum(albumRef).firstOrNull()?.let { it.album to it.artist }

    /**
     * The album's order given by its songs' titles ([orderedTitles], first song first), for an album whose songs the app kept are not the
     * very songs its source lists now (an album taken down and put up again): each kept song with no place yet takes its title's place.
     */
    suspend fun saveTrackNumbersByTitle(albumRef: String, orderedTitles: List<String>) {
        if (albumRef.isBlank()) return
        val places = HashMap<String, Int>()
        orderedTitles.forEachIndexed { index, title -> places.putIfAbsent(AlbumTitles.key(title), index + 1) }
        for (row in dao.streamedOfAlbum(albumRef)) {
            if (row.trackNumber > 0) continue
            places[AlbumTitles.key(row.title)]?.let { dao.setTrackNumber(row.key, albumRef, it) }
        }
    }

    suspend fun storedGenreOfAlbum(albumRef: String): String? =
        if (albumRef.isBlank()) null else dao.genreOfAlbum(albumRef)?.takeIf { it.isNotBlank() }

    suspend fun storedYearOfAlbum(albumRef: String): Int = if (albumRef.isBlank()) 0 else dao.yearOfAlbum(albumRef) ?: 0

    /** The albums the app keeps whose year is not known. */
    suspend fun keptAlbumsWithoutYear(): List<com.ikko.aura.data.AlbumAsk> = dao.keptAlbumsWithoutYear()

    fun observeKeptIds(): Flow<Set<String>> = observeKept()
        .map { list -> list.mapTo(HashSet()) { it.id } }
        .conflate()
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    suspend fun prune(now: Long = System.currentTimeMillis()) {
        dao.pruneStreamed(since = now - PRUNE_AFTER_MS)
        dao.pruneOrphanBindings()
    }

    /** Forgets the album pages and JioSaavn matches the looser rules of the past attached to songs nothing keeps; they are found again, strictly. */
    suspend fun purgeStaleLinks(): Int = dao.purgeStaleLinks()

    /** Whether a song's source is on: YouTube Music by its own switch, an added source by its own. */
    private fun offered(key: String, ytmOn: Boolean, others: Set<String>): Boolean =
        if (key.startsWith("${YTM.value}:")) ytmOn
        // JioSaavn has no switch of its own (it is always there): a recommended song kept by a playlist stays listed.
        else if (key.startsWith("jiosaavn:") || FlacTwins.isFlacSource(key)) true
        else key.substringBefore(':') in others

    /** The song with when it was added, and as the lossless one it is when its file is a FLAC. */
    private fun trackOf(row: CatalogTrackEntity, seenMs: Long, done: com.ikko.aura.catalog.DoneTime?): Track {
        val addedMs = maxOf(seenMs, done?.updatedAt ?: 0L)
        val track = trackOf(row)
        val flac = done?.flac == true
        return if (addedMs <= 0L && !flac) track
        else track.copy(
            addedAtSec = if (addedMs > 0L) addedMs / 1000L else track.addedAtSec,
            format = if (flac) com.ikko.aura.data.model.AudioFormat.FLAC else track.format,
        )
    }

    private fun trackOf(row: CatalogTrackEntity): Track =
        if (row.key.startsWith("jiosaavn:")) {
            val songId = row.key.substringAfter(':')
            Track(
                id = row.key, title = row.title, artist = row.artist, album = row.album, artistId = 0L,
                albumId = com.ikko.aura.source.jiosaavn.jioSaavnAlbumId(row.albumRef.substringAfter("jiosaavn:", ""), songId),
                remoteAlbumId = row.albumRef.ifEmpty { null },
                artworkUri = row.artworkUrl.takeIf { it.isNotEmpty() }?.let(android.net.Uri::parse),
                contentUri = android.net.Uri.Builder().scheme("jiosaavn").authority(songId).build(),
                durationMs = row.durationMs, trackNumber = row.trackNumber, year = row.year,
                bitrateKbps = 320, sampleRateHz = 44100, bitDepth = 16,
            )
        } else if (!row.key.startsWith("${YTM.value}:")) {
            com.ikko.aura.source.remote.RemoteTracks.trackOf(
                row.key, row.title, row.artist, row.durationMs, row.artworkUrl,
                row.albumRef.ifEmpty { null }, row.album.ifEmpty { null },
                year = row.year,
            ).let { if (row.trackNumber > 0) it.copy(trackNumber = row.trackNumber) else it }
        } else trackOf(row.key.substringAfter(':'), row.title, row.artist, row.durationMs, row.artworkUrl, row.albumRef.ifEmpty { null }, row.album.ifEmpty { null })
            .copy(year = row.year, trackNumber = row.trackNumber)

    companion object {
        private const val PRUNE_AFTER_MS = 30L * 24 * 60 * 60 * 1000

        /** The albums streamed songs belong to, as the lists draw them: one per album, from the songs known through it. */
        fun albumsOf(tracks: List<Track>): List<com.ikko.aura.data.model.Album> =
            tracks.filter { it.remoteAlbumId != null }
                .groupBy { it.remoteAlbumId }
                .map { (remote, songs) ->
                    val first = songs.first()
                    com.ikko.aura.data.model.Album(
                        id = pseudoAlbumId(remote.orEmpty()),
                        title = first.album,
                        artist = com.ikko.aura.reco.ArtistNames.primary(first.artist),
                        artistId = 0L,
                        artworkUri = first.artworkUri,
                        trackCount = songs.size,
                        year = songs.maxOf { it.year },
                        remoteId = remote,
                    )
                }

        fun isStreamed(track: Track) = isStreamedId(track.id)

        /** A song of any source but the device: its id names the source (`ytm:…`, `sub1a2b3c:…`); a local one is bare. */
        fun isStreamedId(id: String) = id.contains(':')

        /**
         * Negative, so it can never be a real MediaStore album id, and one per song, because the screens key a cover on
         * the album id and two songs must not share a picture.
         */
        fun pseudoAlbumId(videoId: String): Long = -(videoId.hashCode().toLong() and 0x7fffffffL) - 1

        fun keyOf(videoId: String) = "${YTM.value}:$videoId"

        /** A search result as the player and the lists see it. Not in the library until [keep]t. */
        fun trackOf(song: YtmSong) =
            trackOf(song.videoId, song.title, song.artist, song.durationMs, song.thumbnailUrl, song.albumId, song.albumTitle)

        fun trackOf(
            videoId: String,
            title: String,
            artist: String,
            durationMs: Long,
            thumbnailUrl: String?,
            albumId: String? = null,
            albumTitle: String? = null,
        ) = Track(
            id = keyOf(videoId),
            title = title,
            artist = artist,
            album = albumTitle ?: "YouTube Music",
            artistId = 0L,
            // One id for the whole album when the song is known through it, so its songs share a cover and a page.
            albumId = pseudoAlbumId(albumId ?: videoId),
            // Songs kept before covers were requested at full size are upgraded here, as they are read.
            artworkUri = YtmImages.sized(thumbnailUrl)?.takeIf { it.isNotEmpty() }?.let(android.net.Uri::parse),
            contentUri = android.net.Uri.parse("$YTM_SCHEME://$videoId"),
            durationMs = durationMs,
            remoteAlbumId = albumId,
        )
    }
}
