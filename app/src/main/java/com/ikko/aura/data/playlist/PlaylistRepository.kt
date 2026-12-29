package com.ikko.aura.data.playlist

import androidx.compose.runtime.Immutable
import com.ikko.aura.catalog.CatalogDao
import com.ikko.aura.data.MusicRepository
import com.ikko.aura.data.model.Track
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class PlaylistSummary(
    val id: Long,
    val name: String,
    val trackCount: Int,
    val trackIds: List<String> = emptyList(),
    val coverUris: List<String> = emptyList(),
    val createdAtMs: Long = 0L,
    /** When each of [trackIds] was put in the playlist. */
    val addedAtMs: List<Long> = emptyList(),
    /** Its rule, when it fills itself (see [SmartPlaylists]): nothing is then added to it or taken out of it by hand. */
    val smart: SmartRule? = null,
    /** One of the mixes Aura makes and fills again every week. */
    val mix: Boolean = false,
) {
    /** Songs can be put in it by hand: not in a mix nor in a smart playlist, which fill themselves. Favoris takes them, and stars them. */
    val acceptsSongs: Boolean get() = isFavorites || (smart == null && !mix)

    /** The Favoris playlist: pinned first, and neither renamed nor deleted. */
    val isFavorites: Boolean get() = id == FAVORITES_PLAYLIST_ID
}

/**
 * The Favoris playlist's id: every track given a heart in the player is in it. A real playlist in the same
 * tables as the others, so it opens, plays and lists like them, but at a fixed id, made on first need, pinned at
 * the top and kept from being renamed or deleted. Negative, so it can never be one Room hands out; not -1, which
 * the playlist screen reads as "no id".
 */
const val FAVORITES_PLAYLIST_ID = -2L
const val FAVORITES_PLAYLIST_NAME = "Favoris"

/** See [com.ikko.aura.viewmodel.LibraryUiState]'s doc comment — same issue applies here. */
@Immutable
data class PlaylistDetail(
    val id: Long,
    val name: String,
    val tracks: List<Track>,
    /** Entries whose file is gone for now (not deleted through Aura): listed, not playable, still the playlist's. */
    val unavailable: List<UnavailableEntry> = emptyList(),
    /** How the page shows [tracks], which stay in the playlist's own order. */
    val sort: PlaylistSort = PlaylistSort.MANUAL,
    /** [tracks] in the order of [sort]: what is listed, and what plays. */
    val shown: List<Track> = tracks,
    /** The rule it fills itself by, null for a playlist made by hand. */
    val smart: SmartRule? = null,
)

@Immutable
data class UnavailableEntry(val id: String, val title: String, val artist: String)

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class PlaylistRepository @Inject constructor(
    private val playlistDao: PlaylistDao,
    private val musicRepository: MusicRepository,
    private val catalogDao: CatalogDao,
    private val ytmLibrary: com.ikko.aura.source.ytm.YtmLibrary,
    private val settingsStore: com.ikko.aura.data.SettingsStore,
    private val recoDao: com.ikko.aura.reco.RecoDao,
    private val smartPlaylists: SmartPlaylists,
) {
    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** In-memory playlistId -> autoKey cache so Mix pages seed their theme/artwork synchronously on Frame 1. */
    private val autoKeyCache = java.util.concurrent.ConcurrentHashMap<Long, String>()

    init {
        repositoryScope.launch {
            // On its own: a failure here must not take the rest of the repository down, and it is tried again at the next launch.
            runCatching { removeRetiredMixes() }
            runCatching {
                // Favoris is made on demand: there before anything is said to belong to no playlist.
                ensureFavorites()
                playlistDao.deleteOrphanEntries()
            }
            for (key in AUTO_KEYS) {
                val id = settingsStore.autoPlaylist(key)?.first ?: continue
                autoKeyCache[id] = key
            }
        }
    }

    /** Synchronous O(1) lookup of a playlist's autoKey (e.g. "disc", "top", "style") for Frame-1 Hero seeding. */
    fun peekAutoKey(playlistId: Long): String? = autoKeyCache[playlistId]

    val isLoaded = MutableStateFlow(false)

    /** One observed query (with its Room relation) for every playlist and its entries, kept warm for the app lifecycle. */
    val playlists: StateFlow<List<PlaylistSummary>> = combine(
        playlistDao.observePlaylistsWithEntries().onStart { ensureFavorites() },
        smartPlaylists.rules.filterNotNull(),
        smartPlaylists.content,
        settingsStore.autoPlaylistIds,
    ) { rows, rules, content, mixes ->
        val summaries = summariesOf(rows, mixes).withSmart(rules, content)
        isLoaded.value = true
        summaries
    }
        .stateIn(repositoryScope, SharingStarted.Eagerly, emptyList())

    /** All library tracks keyed by id, cached in background for playlist mosaics without re-scanning. */
    val tracksById: StateFlow<Map<String, Track>> = musicRepository.tracks
        .map { tracks -> tracks.associateBy { it.id } }
        .stateIn(repositoryScope, SharingStarted.Eagerly, emptyMap())

    /** Streamed (YTM) library tracks keyed by id, kept warm so [peekPlaylistDetail] sees streamed mix tracks on Frame 1. */
    val streamedTracksById: StateFlow<Map<String, Track>> = ytmLibrary.observeKnown()
        .map { tracks -> tracks.associateBy { it.id } }
        .stateIn(repositoryScope, SharingStarted.Eagerly, emptyMap())

    /** The order each playlist's page is shown in; one that is not here is in its own. */
    private val playlistSorts: StateFlow<Map<Long, PlaylistSort>> = settingsStore.playlistSortNames
        .map { names -> names.mapValues { PlaylistSort.of(it.value) } }
        .stateIn(repositoryScope, SharingStarted.Eagerly, emptyMap())

    suspend fun setPlaylistSort(playlistId: Long, sort: PlaylistSort) =
        settingsStore.setPlaylistSortName(playlistId, sort.name.takeIf { sort != PlaylistSort.MANUAL })

    /** Puts the playlist's songs in the order of [trackIds], and its page back in the playlist's own order. */
    suspend fun reorderPlaylist(playlistId: Long, trackIds: List<String>) {
        playlistDao.reorderTracks(playlistId, trackIds)
        setPlaylistSort(playlistId, PlaylistSort.MANUAL)
    }

    /** Synchronous Frame-1 detail snapshot from already-warm [playlists] + [tracksById] + [streamedTracksById] caches. */
    fun peekPlaylistDetail(playlistId: Long): PlaylistDetail? {
        val summary = playlists.value.firstOrNull { it.id == playlistId } ?: return null
        val localById = tracksById.value
        val streamedById = streamedTracksById.value
        val tracks = smartPlaylists.peek(playlistId)?.tracks ?: summary.trackIds.mapNotNull { streamedById[it] ?: localById[it] }
        // Right after a launch, before the library is read: better nothing yet than an empty page.
        if (summary.smart != null && tracks.isEmpty() && summary.trackIds.isNotEmpty()) return null
        val sort = playlistSorts.value[playlistId] ?: PlaylistSort.MANUAL
        return PlaylistDetail(
            summary.id, summary.name, tracks, emptyList(), sort,
            sortedForPlaylist(tracks, summary.trackIds.zip(summary.addedAtMs).toMap(), sort),
            summary.smart,
        )
    }

    /** The ids of the tracks with a heart. */
    val favoriteTrackIds: Flow<Set<String>> = playlistDao.observeTracksForPlaylist(FAVORITES_PLAYLIST_ID)
        .map { entries -> entries.mapTo(mutableSetOf()) { it.trackId } }

    private suspend fun ensureFavorites() {
        playlistDao.insertPlaylistIfAbsent(
            PlaylistEntity(id = FAVORITES_PLAYLIST_ID, name = FAVORITES_PLAYLIST_NAME, createdAtMs = 0L),
        )
    }

    /** Gives [trackId] a heart, or takes it away. Newly added favorites always go to the bottom of Favoris. */
    suspend fun toggleFavorite(trackId: String) {
        ensureFavorites()
        playlistDao.toggleTrackAtBottom(FAVORITES_PLAYLIST_ID, trackId, System.currentTimeMillis())
    }

    /** Puts [track] in Favoris if it is not there (a song liked). A streamed song is remembered first, so that the list can show it. */
    suspend fun addFavorite(track: Track) {
        ytmLibrary.remember(listOf(track))
        addFavorite(track.id)
    }

    suspend fun addFavorite(trackId: String): Boolean {
        ensureFavorites()
        return playlistDao.addTrackAtBottom(FAVORITES_PLAYLIST_ID, trackId, System.currentTimeMillis())
    }

    /** Takes [trackId] out of Favoris, if it is there. */
    suspend fun removeFavorite(trackId: String) = playlistDao.removeTrackFromPlaylist(FAVORITES_PLAYLIST_ID, trackId)

    fun playlistDetail(playlistId: Long): Flow<PlaylistDetail?> = smartPlaylists.rules.filterNotNull()
        .map { it[playlistId] }.distinctUntilChanged()
        .flatMapLatest { rule -> if (rule == null) ownDetail(playlistId) else smartDetail(playlistId, rule) }

    private fun smartDetail(playlistId: Long, rule: SmartRule): Flow<PlaylistDetail?> = combine(
        playlistDao.observePlaylist(playlistId),
        // The list kept from the last run has no songs yet: the page waits for the ones worked out now.
        smartPlaylists.content.mapNotNull { it[playlistId]?.takeIf { c -> c.tracks != null } }.distinctUntilChanged(),
        playlistSorts.map { it[playlistId] ?: PlaylistSort.MANUAL }.distinctUntilChanged(),
    ) { playlist, content, sort ->
        val tracks = content.tracks.orEmpty()
        playlist?.let {
            PlaylistDetail(it.id, it.name, tracks, emptyList(), sort, sortedForPlaylist(tracks, content.ids.zip(content.atMs).toMap(), sort), rule)
        }
    }.flowOn(Dispatchers.Default)

    private fun ownDetail(playlistId: Long): Flow<PlaylistDetail?> = combine(
        playlistDao.observePlaylist(playlistId),
        playlistDao.observeTracksForPlaylist(playlistId),
        tracksById,
        // Only the playlist's own rows, and only re-read into a new list when one of them changed: a write elsewhere in
        // the catalogue (a scan, a streamed song remembered) no longer rebuilds the screen.
        catalogDao.observeTracksOfPlaylist(playlistId).distinctUntilChanged(),
        streamedTracksById,
    ) { playlist, entries, localById, remembered, streamedById ->
        if (playlist == null) return@combine null to emptyMap<String, Long>()
        // A streamed song is a playlist's own whether or not it was kept in the library.
        val ordered = entries.sortedBy { it.position }
        val tracks = ordered.mapNotNull { streamedById[it.trackId] ?: localById[it.trackId] }
        // Only once the library has loaded: before that every entry would look gone.
        val unavailable = if (localById.isEmpty() && streamedById.isEmpty()) emptyList() else {
            val memory = remembered.associateBy { it.key }
            ordered.filter { it.trackId !in localById && it.trackId !in streamedById }
                .mapNotNull { e -> memory[e.trackId]?.let { UnavailableEntry(e.trackId, it.title, it.artist) } }
        }
        PlaylistDetail(playlist.id, playlist.name, tracks, unavailable) to entries.associate { it.trackId to it.addedAtMs }
    }.combine(playlistSorts.map { it[playlistId] ?: PlaylistSort.MANUAL }.distinctUntilChanged()) { (detail, addedAt), sort ->
        detail?.copy(sort = sort, shown = sortedForPlaylist(detail.tracks, addedAt, sort))
    }.flowOn(Dispatchers.Default)

    /**
     * The playlist Aura keeps for [key] (a Home card: "Découverte", "Les plus écoutés"…), as the id of a real playlist
     * that opens, plays and edits like any other. It is filled again from [tracks] once a week; in between, what the
     * listener's plays do to the list is not written into it, so the playlist is the same all week. [tracks] is only
     * read when a fill is due. Made again, at once, if it was deleted.
     */
    suspend fun autoPlaylist(key: String, name: String, nowMs: Long, periodMs: Long = AUTO_PLAYLIST_PERIOD_MS, tracks: () -> List<Track>): Long {
        val known = settingsStore.autoPlaylist(key)
        val alive = known != null && playlistDao.playlistExists(known.first) > 0
        if (known != null && alive && nowMs - known.second < periodMs) {
            autoKeyCache[known.first] = key
            return known.first
        }
        val id = if (alive) known!!.first else createPlaylist(name)
        autoKeyCache[id] = key
        val list = tracks()
        // An empty pick (nothing played yet) leaves the old list rather than emptying a playlist the user may use.
        if (list.isNotEmpty()) {
            playlistDao.replaceTracks(id, list.mapIndexed { i, t -> PlaylistTrackEntity(id, t.id, i, nowMs) })
            settingsStore.setAutoPlaylist(key, id, nowMs)
        } else if (!alive) {
            settingsStore.setAutoPlaylist(key, id, 0L)
        }
        return id
    }

    /**
     * Replaces the playlist kept for [key] with [tracks] now — a recommendation renewal — creating it if it is gone.
     * Only the playlist's rows change; nothing that is playing is touched.
     */
    suspend fun replaceAutoPlaylist(key: String, name: String, tracks: List<Track>, nowMs: Long): Long {
        val known = settingsStore.autoPlaylist(key)
        val alive = known != null && playlistDao.playlistExists(known.first) > 0
        val id = if (alive) known!!.first else createPlaylist(name)
        autoKeyCache[id] = key
        playlistDao.replaceTracks(id, tracks.mapIndexed { i, t -> PlaylistTrackEntity(id, t.id, i, nowMs) })
        settingsStore.setAutoPlaylist(key, id, nowMs)
        return id
    }

    /**
     * Takes the mixes the listener no longer wants ([RETIRED_AUTO_KEYS]) out of the app: their playlist, and the songs found for them, which
     * went on filling rows of Home ("Dans ton style", "Pour se détendre", "Pour bouger"). Found by the id the app wrote down when it made them,
     * never by name: a playlist the listener called "Chill" is theirs. The key goes last, so a removal cut short is taken up again.
     */
    private suspend fun removeRetiredMixes() {
        for (key in RETIRED_AUTO_KEYS) {
            val id = settingsStore.autoPlaylist(key)?.first ?: continue
            recoDao.clearItems(key)
            deletePlaylist(id)
            settingsStore.clearAutoPlaylist(key)
        }
    }

    /** The id of the playlist kept for [key], or null if there is none (or it was deleted). */
    suspend fun autoPlaylistId(key: String): Long? =
        settingsStore.autoPlaylist(key)?.first?.takeIf { playlistDao.playlistExists(it) > 0 }

    /** Takes [trackIds] out of the playlists Aura keeps (a blocked artist's songs, a song the listener hid). */
    suspend fun removeFromAutoPlaylists(trackIds: Collection<String>) {
        if (trackIds.isEmpty()) return
        for (key in AUTO_KEYS) {
            val id = autoPlaylistId(key) ?: continue
            // One statement per playlist instead of one per track.
            trackIds.chunked(SQL_IN_CHUNK).forEach { playlistDao.removeTracksFromPlaylist(id, it) }
        }
    }

    /** The entries of Favoris for these songs, and those of every playlist the app keeps: what a refusal can take out. */
    internal suspend fun entriesARefusalTakes(trackIds: Set<String>): Pair<List<PlaylistTrackEntity>, List<PlaylistTrackEntity>> =
        playlistDao.entriesOf(FAVORITES_PLAYLIST_ID).filter { it.trackId in trackIds } to autoPlaylistIds().flatMap { playlistDao.entriesOf(it) }

    /** Puts entries back where they were; those still there are left alone. */
    internal suspend fun putBack(entries: List<PlaylistTrackEntity>) {
        if (entries.isNotEmpty()) playlistDao.insertPlaylistTracks(entries)
    }

    /** The IDs of all auto-managed playlists. */
    suspend fun autoPlaylistIds(): Set<Long> =
        AUTO_KEYS.mapNotNull { autoPlaylistId(it) }.toSet()

    /** Every entry of every playlist but Favoris and the ones Aura keeps: what the listener put somewhere on purpose. */
    suspend fun userPlaylistEntries(): List<PlaylistTrackEntity> {
        val auto = autoPlaylistIds()
        return playlistDao.allEntries().filter { it.playlistId != FAVORITES_PLAYLIST_ID && it.playlistId !in auto }
    }

    suspend fun favoriteEntries(): List<PlaylistTrackEntity> = playlistDao.entriesOf(FAVORITES_PLAYLIST_ID)

    /** Which Home card ("disc", "top", "style"…) this playlist is the list of, or null if it is not one. */
    suspend fun autoKeyOf(playlistId: Long): String? {
        autoKeyCache[playlistId]?.let { return it }
        return AUTO_KEYS.firstOrNull { settingsStore.autoPlaylist(it)?.first == playlistId }
            ?.also { autoKeyCache[playlistId] = it }
    }

    suspend fun createPlaylist(name: String): Long =
        playlistDao.insertPlaylist(PlaylistEntity(name = name, createdAtMs = System.currentTimeMillis()))

    /** A playlist that fills itself by [rule]. With no name of its own, it goes by its rule. */
    suspend fun createSmartPlaylist(name: String, rule: SmartRule): Long {
        val id = createPlaylist(name.trim().ifEmpty { rule.title })
        smartPlaylists.setRule(id, rule)
        return id
    }

    /** Another rule for a smart playlist; a name that was only the old rule's follows. */
    suspend fun setSmartRule(playlistId: Long, rule: SmartRule) {
        val was = playlists.value.firstOrNull { it.id == playlistId } ?: return
        if (was.smart == null) return
        smartPlaylists.setRule(playlistId, rule)
        if (was.name == was.smart.title) renamePlaylist(playlistId, rule.title)
    }

    /** How many songs [rule] gathers today. */
    suspend fun smartCount(rule: SmartRule): Int = smartPlaylists.countOf(rule)

    private fun isSmart(playlistId: Long): Boolean = smartPlaylists.rules.value?.containsKey(playlistId) == true

    suspend fun deletePlaylist(playlistId: Long) {
        if (playlistId == FAVORITES_PLAYLIST_ID) return
        playlistDao.deletePlaylistAndTracks(playlistId)
        // Its cover went on being listed, so its grant was never given back (see UriAccessGuard.releaseOrphanedGrants).
        runCatching { settingsStore.setPlaylistCustomArtwork(playlistId, null) }
        runCatching { settingsStore.setPlaylistSortName(playlistId, null) }
        runCatching { smartPlaylists.forget(playlistId) }
    }

    suspend fun renamePlaylist(playlistId: Long, name: String) {
        if (playlistId == FAVORITES_PLAYLIST_ID) return
        playlistDao.renamePlaylist(playlistId, name)
    }

    /** Adds a song to a playlist of the listener's. One that fills itself takes none; for Favoris, see RecommendationEngine.like. */
    suspend fun addTrack(playlistId: Long, trackId: String) {
        if (isSmart(playlistId) || playlistId in settingsStore.autoPlaylistIds.first()) return
        playlistDao.appendTrack(playlistId, trackId, System.currentTimeMillis())
    }

    suspend fun removeTrack(playlistId: Long, trackId: String) = playlistDao.removeTrackFromPlaylist(playlistId, trackId)

    fun playlistCustomArtwork(playlistId: Long): Flow<String?> = settingsStore.playlistCustomArtwork(playlistId)

    val playlistCustomArtworks: StateFlow<Map<Long, String>> = settingsStore.playlistCustomArtworks
        .stateIn(repositoryScope, SharingStarted.Eagerly, emptyMap())

    suspend fun setPlaylistCustomArtwork(playlistId: Long, uri: String?) {
        settingsStore.setPlaylistCustomArtwork(playlistId, uri)
    }
}

private const val AUTO_PLAYLIST_PERIOD_MS = 7L * 24 * 60 * 60 * 1000

/** Well under SQLite's bound-parameter limit, so a long list of ids never makes a statement fail. */
private const val SQL_IN_CHUNK = 500

/**
 * The library's playlist list: entries in their order, Favoris first, the others newest first as the query gave them,
 * and the old duplicates of Favoris ("Tes préférés", a second "Favoris") left out.
 */
internal fun summariesOf(rows: List<PlaylistWithEntries>, mixes: Set<Long> = emptySet()): List<PlaylistSummary> = rows
    .filter { row ->
        val p = row.playlist
        p.id == FAVORITES_PLAYLIST_ID ||
            (!p.name.equals("Tes préférés", ignoreCase = true) && !p.name.equals(FAVORITES_PLAYLIST_NAME, ignoreCase = true))
    }
    .map { row ->
        val entries = row.entries.sortedBy { it.position }
        PlaylistSummary(
            id = row.playlist.id,
            name = row.playlist.name,
            trackCount = row.entries.size,
            trackIds = entries.map { it.trackId },
            createdAtMs = row.playlist.createdAtMs,
            addedAtMs = entries.map { it.addedAtMs },
            mix = row.playlist.id in mixes,
        )
    }
    .sortedByDescending { it.isFavorites }

/** [this] with what each smart playlist gathers now, in place of the entries it does not have. */
internal fun List<PlaylistSummary>.withSmart(rules: Map<Long, SmartRule>, content: Map<Long, SmartContent>): List<PlaylistSummary> =
    if (rules.isEmpty()) this else map { p ->
        val rule = rules[p.id] ?: return@map p
        val c = content[p.id]
        p.copy(
            smart = rule,
            trackCount = c?.ids?.size ?: 0,
            trackIds = c?.ids.orEmpty(),
            coverUris = c?.covers.orEmpty(),
            addedAtMs = c?.atMs.orEmpty(),
        )
    }

/**
 * Every Home mix that has, or once had, an automatic playlist of its own. This says whose a playlist is, not which mixes are made:
 * those of [RETIRED_AUTO_KEYS] are still known as the app's own until they are removed. Taken out of here, they passed for playlists the
 * listener made, and the songs the app had put in them weighed in their taste (see [PlaylistRepository.userPlaylistEntries]).
 */
internal val AUTO_KEYS = listOf("disc", "top", "style", "night", "energy", "new", "chill", "daily")

/** The mixes the listener asked not to have any more: neither shown nor filled, and their playlists are deleted (see removeRetiredMixes). */
internal val RETIRED_AUTO_KEYS = retiredAutoKeys(com.ikko.aura.Edition.PUBLIC)

/** The edition for everyone has no Nuit: a backup of the other edition may bring one, which nothing would fill any more. */
internal fun retiredAutoKeys(public: Boolean): List<String> =
    listOf("style", "energy", "chill", "daily", "top") + if (public) listOf("night") else emptyList()
