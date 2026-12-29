package com.ikko.aura.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ikko.aura.data.FavoritesStore
import com.ikko.aura.data.MusicRepository
import com.ikko.aura.data.model.Track
import android.content.Context
import android.media.MediaMetadataRetriever
import com.ikko.aura.ui.components.AlbumTheme
import com.ikko.aura.ui.components.buildAlbumTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

/** See [LibraryUiState]'s doc comment — same `List<T>` stability-inference issue applies here. */
@Immutable
data class AlbumUiState(
    val title: String = "",
    val artist: String = "",
    val tracks: List<Track> = emptyList(),
    val isFavorite: Boolean = false,
    /** The album's cover when no song carries it yet (a page that is still being fetched). */
    val coverUri: android.net.Uri? = null,
    /** The page is a placeholder: what the card it came from knows, in the places the real page will fill. */
    val loading: Boolean = false,
    /** Le côté dont viennent ces titres (la source, ou l'appareil) : il arrive avec eux, jamais avant. */
    val songsOnline: Boolean = false,
    /** Ces titres sont tout l'album, et non ce que l'app en connaît. */
    val whole: Boolean = false,
)

/** Everything the album page needs before it can be drawn in one go. See [AlbumViewModel.page]. */
@Immutable
data class AlbumPage(val theme: AlbumTheme, val tags: FileTags)

/** Pages already worked out, so opening an album a second time is instant. */
private object AlbumPageCache {
    private val cache = android.util.LruCache<Long, AlbumPage>(32)
    fun get(albumId: Long): AlbumPage? = cache.get(albumId)
    fun put(albumId: Long, page: AlbumPage) { cache.put(albumId, page) }
    fun forget(albumId: Long) { cache.remove(albumId) }
}

/** The cover of [albumId] is another one: the colours its page was opened with are not its own any more. */
internal fun forgetAlbumPage(albumId: Long) = AlbumPageCache.forget(albumId)

@HiltViewModel
class AlbumViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    repository: MusicRepository,
    private val favoritesStore: FavoritesStore,
    @param:ApplicationContext private val context: Context,
) : ViewModel() {

    private val albumId: Long = savedStateHandle.get<String>("albumId")?.toLongOrNull() ?: -1L

    private fun stateFor(tracks: List<Track>, favoriteIds: Set<Long>): AlbumUiState {
        val albumTracks = AlbumTracksLookup.of(tracks, albumId)
        return AlbumUiState(
            title = albumTracks.firstOrNull()?.album?.let(com.ikko.aura.data.LibraryNormalizer::displayTitle) ?: "",
            artist = com.ikko.aura.data.LibraryNormalizer.albumArtistOf(albumTracks.map { it.artist }),
            tracks = albumTracks,
            isFavorite = albumId in favoriteIds,
        )
    }

    /**
     * Seeded from what the repository already holds rather than from an empty state: the album's
     * tracks are in memory, so the page's first frame can have its list, and starting empty made the
     * rows arrive a beat after the header — the page assembling itself in front of you.
     */
    val uiState: StateFlow<AlbumUiState> = combine(
        repository.tracks,
        favoritesStore.favoriteAlbumIds,
    ) { tracks, favoriteIds -> stateFor(tracks, favoriteIds) }
        .flowOn(Dispatchers.Default)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            stateFor(repository.tracks.value, favoritesStore.favoriteAlbumIds.value),
        )

    /**
     * The album's colours and its file tags, worked out together and handed over only when both are
     * ready — null until then, and the screen draws nothing of the page until it is not. The colours
     * and the genre line were arriving separately, a fraction of a second after the page, and every
     * one of those arrivals was a visible change: the buttons changing colour, a caption appearing
     * and pushing the list down. Held as a unit, the page appears complete.
     *
     * Read off the cover once and cached; keyed on the cover rather than on the track list, which is
     * re-emitted every time the background scan finishes another file. Genre and year come from the
     * first file itself — MediaStore's own genre column is a sub-query per row and slowed the whole
     * library scan for the sake of one line on one page.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val page: StateFlow<AlbumPage?> = uiState
        .map { it.tracks.firstOrNull() }
        .distinctUntilChangedBy { it?.albumId to it?.artworkUri }
        .transformLatest { track ->
            if (track == null) {
                emit(AlbumPage(AlbumTheme.Neutral, FileTags()))
                return@transformLatest
            }
            // Worked out ahead (the finger went down on the album's card, see AlbumPagePrewarm): what it found is this page's, as soon as it has it.
            val warming = AlbumPagePrewarm.warming(albumId)
            if (warming != null) {
                val first = warming.first.await()
                if (first != null) {
                    emit(first)
                    warming.job.join()
                    AlbumPageCache.get(albumId)?.let { emit(it) }
                    return@transformLatest
                }
            }
            val cached = AlbumPageCache.get(albumId)
            if (cached != null) {
                emit(cached)
                return@transformLatest
            }
            // 1. Build theme fast (~10-15ms), with the genre and year read from the file before (see AlbumTagsDisk): the genre line is there
            // as the page opens, instead of arriving a moment after it.
            val initial = firstAlbumPage(context, albumId, track)
            if (initial.tags.settled) AlbumPageCache.put(albumId, initial)
            emit(initial)

            // 2. Read tags in background without blocking transition (the file may have changed since)
            val updated = albumPageWithFileTags(context, albumId, track, initial)
            if (updated != null) {
                AlbumPageCache.put(albumId, updated)
                emit(updated)
            }
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            AlbumPageCache.get(albumId) ?: uiState.value.tracks.firstOrNull()?.let {
                AlbumPage(AlbumTheme.Neutral, AlbumTagsDisk.get(context, albumId, it.id) ?: FileTags(null, it.year, settled = false))
            } ?: AlbumPage(AlbumTheme.Neutral, FileTags(settled = false)),
        )

    fun toggleFavorite() = favoritesStore.toggle(albumId)

    init {
        // The other albums of the library have theirs read ahead, quietly, so the next page opens with its genre too.
        AlbumTagsDisk.warm(context, repository.tracks.value)
    }
}

/** The first page of an album: its colours, with the genre and year read from its file before (see [AlbumTagsDisk]). */
private suspend fun firstAlbumPage(context: Context, albumId: Long, track: Track): AlbumPage {
    val known = withContext(Dispatchers.IO) { AlbumTagsDisk.get(context, albumId, track.id) }
    val theme = withContext(Dispatchers.Default) { buildAlbumTheme(context, track) }
    return AlbumPage(theme, known ?: FileTags(null, track.year, settled = false))
}

/** The page with the tags of the file as it is now, when they tell more than [initial]'s (the file may have changed since); null otherwise. */
private suspend fun albumPageWithFileTags(context: Context, albumId: Long, track: Track, initial: AlbumPage): AlbumPage? {
    val tags = withContext(Dispatchers.IO) { readFileTags(context, track) }
    AlbumTagsDisk.put(context, albumId, track.id, tags)
    if (!initial.tags.settled) return AlbumPage(initial.theme, tags)
    return if (tags != initial.tags && (tags.genre != null || (tags.year > 0 && tags.year != track.year))) AlbumPage(initial.theme, tags) else null
}

@dagger.hilt.EntryPoint
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
internal interface AlbumPageEntryPoint {
    fun musicRepository(): MusicRepository
}

/**
 * An album's page worked out from the moment a finger goes down on its card, before the page is asked for.
 *
 * The page's colours are read off its cover (10 to 30 ms), and none of it is kept from one launch to the next: the first time an album was
 * opened, its page was composed in the colours of no record, then again in its own a few frames into the trip, in the heaviest frames of
 * it, and the background set off towards grey before it turned to the record's colours. A tap lasts 80 to 120 ms: by the time the page
 * is composed its colours are already known, and it is composed once, in them.
 */
internal object AlbumPagePrewarm {
    class Warming(val first: kotlinx.coroutines.CompletableDeferred<AlbumPage?>, val job: kotlinx.coroutines.Job)

    private val running = java.util.concurrent.ConcurrentHashMap<Long, Warming>()

    /** The album's page being worked out ahead, if it is. */
    fun warming(albumId: Long): Warming? = running[albumId]

    @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
    fun warm(context: Context, albumId: Long) {
        if (albumId < 0 || AlbumPageCache.get(albumId) != null || running.containsKey(albumId)) return
        val app = context.applicationContext
        val tracks = runCatching {
            dagger.hilt.EntryPoints.get(app, AlbumPageEntryPoint::class.java).musicRepository().tracks.value
        }.getOrNull() ?: return
        // The very song the page's view model starts from (its first, in disc and track order).
        val track = AlbumTracksLookup.of(tracks, albumId).firstOrNull() ?: return
        val first = kotlinx.coroutines.CompletableDeferred<AlbumPage?>()
        val job = kotlinx.coroutines.GlobalScope.launch(Dispatchers.Default, start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                val initial = runCatching { firstAlbumPage(app, albumId, track) }.getOrNull()
                if (initial != null && initial.tags.settled) AlbumPageCache.put(albumId, initial)
                first.complete(initial)
                if (initial != null) {
                    runCatching { albumPageWithFileTags(app, albumId, track, initial) }.getOrNull()?.let { AlbumPageCache.put(albumId, it) }
                }
            } finally {
                first.complete(null)
                running.remove(albumId)
            }
        }
        if (running.putIfAbsent(albumId, Warming(first, job)) == null) job.start() else job.cancel()
    }
}

/**
 * The genre and year read from each local album's first file, kept on the device: reading them takes a moment per file, and the page used to
 * show its genre line only after it had opened. Each is kept with the id of the file it was read from, and read again when that changes.
 * The albums not yet read are read once per launch in the background, a file at a time, holding off while the screen is touched.
 */
internal object AlbumTagsDisk {
    private const val PREFS = "album_file_tags"
    private const val SEP = '\u0001'
    @Volatile private var warming = false

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun get(context: Context, albumId: Long, trackId: String): FileTags? {
        val parts = prefs(context).getString(albumId.toString(), null)?.split(SEP) ?: return null
        if (parts.size != 3 || parts[0] != trackId) return null
        return FileTags(parts[1].ifEmpty { null }, parts[2].toIntOrNull() ?: 0)
    }

    fun put(context: Context, albumId: Long, trackId: String, tags: FileTags) {
        prefs(context).edit().putString(albumId.toString(), "$trackId$SEP${tags.genre.orEmpty()}$SEP${tags.year}").apply()
    }

    @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
    fun warm(context: Context, tracks: List<Track>) {
        if (warming || tracks.isEmpty()) return
        warming = true
        kotlinx.coroutines.GlobalScope.launch(Dispatchers.IO) {
            runCatching {
                val p = prefs(context)
                val albumIds = tracks.asSequence().filter { !com.ikko.aura.source.ytm.YtmLibrary.isStreamed(it) }.map { it.albumId }.toSet()
                val editor = p.edit()
                var writes = 0
                for (id in albumIds) {
                    val first = AlbumTracksLookup.of(tracks, id).firstOrNull() ?: continue
                    if (get(context, id, first.id) != null) continue
                    while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 1_500L) kotlinx.coroutines.delay(300L)
                    val tags = readFileTags(context, first)
                    editor.putString(id.toString(), "${first.id}$SEP${tags.genre.orEmpty()}$SEP${tags.year}")
                    writes++
                    kotlinx.coroutines.delay(40L)
                }
                if (writes > 0) editor.apply()
            }
        }
    }
}

/** The style and the year under an album's title. [settled]: nothing more is coming; until then the page keeps the line's place, unwritten. */
@Immutable
data class FileTags(val genre: String? = null, val year: Int = 0, val settled: Boolean = true)

private fun readFileTags(context: Context, track: Track): FileTags {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, track.contentUri)
        val genre = com.ikko.aura.data.TagText.clean(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE))
        val year = track.year.takeIf { it > 0 }
            ?: (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE))
                ?.let { Regex("\\d{4}").find(it)?.value?.toIntOrNull() }
                ?: 0
        FileTags(genre, year)
    } catch (_: Exception) {
        FileTags(null, track.year)
    } finally {
        // release() is declared to throw IOException since API 29: thrown from here it would escape the catch above.
        runCatching { retriever.release() }
    }
}

/**
 * Identity-cached O(1) album -> sorted tracks index so opening any AlbumViewModel never linearly scans
 * the entire library track list on the Main thread during frame 1.
 */
internal object AlbumTracksLookup {
    @Volatile private var snapshot: Pair<List<Track>, Map<Long, List<Track>>>? = null
    @Volatile private var buildingRef: List<Track>? = null

    fun of(tracks: List<Track>, albumId: Long): List<Track> {
        if (tracks.isEmpty()) return emptyList()
        val snap = snapshot
        if (snap != null && snap.first === tracks) return snap.second[albumId].orEmpty()
        // Never run a full-library groupBy on the Main thread: filter just this album now and build the shared map off-main.
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            if (buildingRef !== tracks) {
                buildingRef = tracks
                @Suppress("OPT_IN_USAGE")
                kotlinx.coroutines.GlobalScope.launch(Dispatchers.Default) {
                    val built = tracks.groupBy { it.albumId }.mapValues { (_, list) ->
                        if (list.size <= 1) list else list.sortedWith(compareBy({ it.discNumber }, { it.trackNumber }))
                    }
                    snapshot = tracks to built
                }
            }
            return tracks.filter { it.albumId == albumId }.let { list ->
                if (list.size <= 1) list else list.sortedWith(compareBy({ it.discNumber }, { it.trackNumber }))
            }
        }
        val built = tracks.groupBy { it.albumId }.mapValues { (_, list) ->
            if (list.size <= 1) list else list.sortedWith(compareBy({ it.discNumber }, { it.trackNumber }))
        }
        snapshot = tracks to built
        return built[albumId].orEmpty()
    }
}
