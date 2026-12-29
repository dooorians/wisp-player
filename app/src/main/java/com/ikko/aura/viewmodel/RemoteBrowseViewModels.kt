package com.ikko.aura.viewmodel

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ikko.aura.data.model.Track
import com.ikko.aura.data.FavoritesStore
import com.ikko.aura.data.model.Album
import com.ikko.aura.source.jiosaavn.JioSaavnClient
import com.ikko.aura.source.jiosaavn.JioSaavnTracks
import com.ikko.aura.source.remote.RemoteAlbumPage
import com.ikko.aura.source.remote.RemoteSources
import com.ikko.aura.source.remote.RemoteTracks
import com.ikko.aura.source.ytm.YtmAlbumRef
import com.ikko.aura.source.ytm.YtmClient
import com.ikko.aura.source.ytm.YtmLibrary
import com.ikko.aura.ui.components.buildAlbumTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val JIOSAAVN = "jiosaavn"
private const val HIFI = "hifi"

/** An album of an added source, as the shared album page is drawn from it. */
@HiltViewModel
class RemoteAlbumViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val sources: RemoteSources,
    private val library: com.ikko.aura.source.ytm.YtmLibrary,
    private val favoritesStore: FavoritesStore,
    private val jioSaavn: JioSaavnClient,
    private val hiFi: com.ikko.aura.source.hifi.HiFiClient,
    private val facts: com.ikko.aura.data.PageFacts,
    @param:ApplicationContext private val context: Context,
) : ViewModel() {
    private val sourceId: String = savedStateHandle.get<String>("source").orEmpty()
    private val albumId: String = savedStateHandle.get<String>("albumId").orEmpty()
    /** What was read of it as the finger went down on its card, if it was (see [YtmAlbumViewModel]). */
    private val ahead = StreamedAlbumPrewarm.of("$sourceId:$albumId")
    private val _online = MutableStateFlow((savedStateHandle.get<Boolean>("online") ?: false) || ahead?.view?.hasLocal == false)
    /** Which side of the source switch is on: the whole album on the source (true), or what is on the device. The page stays; its songs change. */
    val onlineFlow: StateFlow<Boolean> = _online.asStateFlow()
    val online: Boolean get() = _online.value
    private val _hasLocal = MutableStateFlow(ahead?.view?.hasLocal == true)
    /** Whether any of the album is on the device: what the "Local" side of the switch has to show. */
    val hasLocal: StateFlow<Boolean> = _hasLocal.asStateFlow()
    private val _decided = MutableStateFlow(ahead != null)
    /** Whether the page's first read of what the device has of the album is done: the page is not drawn before (see [YtmAlbumViewModel.decided]). */
    val decided: StateFlow<Boolean> = _decided.asStateFlow()

    /** Le nom que sa source lui a donné : l'appareil l'a peut-être sous une autre référence. */
    @Volatile private var named: Pair<String, String>? = ahead?.name

    /** One read of what the device has of the album, published at once (see [YtmAlbumViewModel]): the whole catalogue is no longer rebuilt for each question. */
    private suspend fun refreshLocal(): com.ikko.aura.source.ytm.AlbumOnDevice {
        val view = library.albumOnDevice(ref, named)
        _hasLocal.value = view.hasLocal
        _decided.value = true
        return view
    }
    /** The album's reference on its source, for the page that lists all of it. */
    val ref: String get() = "$sourceId:$albumId"

    fun setOnline(on: Boolean) {
        if (on == _online.value) return
        _online.value = on
        load(keepPage = true)
    }
    /** Le chargement en cours. Déclaré avant le premier, que l'ouverture lance. */
    private var loading: kotlinx.coroutines.Job? = null
    private val _state = MutableStateFlow(ahead?.view?.takeIf { !_online.value }?.opensOn(online = false) ?: YtmAlbumState())
    val state: StateFlow<YtmAlbumState> = _state.asStateFlow()
    /** The album under the cover the listener chose for it, if they did: its songs play under that one, and the page takes its colour. */
    private val shown = combine(_state, com.ikko.aura.data.AlbumCovers.chosen) { s, covers -> s.copy(tracks = com.ikko.aura.data.AlbumCovers.on(s.tracks, covers)) }
    /** The page as it opens: whole from its first frame when it was read as the finger went down. */
    private val opened = _state.value.let { s -> s.copy(tracks = com.ikko.aura.data.AlbumCovers.on(s.tracks, com.ikko.aura.data.AlbumCovers.chosen.value)) }

    val uiState: StateFlow<AlbumUiState> = combine(shown, favoritesStore.favoriteAlbumIds) { album, favorites -> album.asPage(favorites) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, opened.asPage(favoritesStore.favoriteAlbumIds.value))

    private val openedAt = System.nanoTime()
    /** The line as the page wrote it in its first frame, when it was known: it is not written another way once the songs are in. */
    @Volatile private var early: FileTags? = null

    /** The page opens under this name: its line, whole, if it is known; else it is asked for now, while the songs are on their way. */
    fun openedAs(title: String, artist: String): FileTags {
        early?.let { return it }
        val album = com.ikko.aura.data.AlbumAsk(ref, title, artist)
        val now = facts.knownNow(album) ?: ahead?.tags
        if (now != null) early = now else facts.touched(album)
        return now ?: FileTags(settled = false)
    }

    /**
     * Its colours, read off the cover as a local album's are, with the style and the year under its title; null until the album and its cover
     * are in. What the app knows of both comes with the colours, in one go; what it does not is waited for only as long as the page is opening:
     * the line is written once, with the rest, never under the listener's eyes.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val page: StateFlow<AlbumPage?> = shown
        .map { s -> s.takeIf { it.tracks.isNotEmpty() } }
        .distinctUntilChangedBy { s -> s?.tracks?.firstOrNull()?.let { it.albumId to it.artworkUri } }
        .transformLatest { s ->
            if (s == null) { emit(null); return@transformLatest }
            val album = com.ikko.aura.data.AlbumAsk(ref, s.title.ifBlank { s.tracks.first().album }, s.artist.ifBlank { s.tracks.first().artist })
            val trackYear = if (sourceId == JIOSAAVN) 0 else s.tracks.maxOf { it.year }
            val first = early ?: withContext(Dispatchers.IO) { facts.known(album, trackYear, null) }
            val theme = ahead?.themeOf(s.tracks.first()) ?: buildAlbumTheme(context, s.tracks.first())
            emit(AlbumPage(theme, first))
            if (!first.settled) emit(AlbumPage(theme, facts.completeForPage(album, trackYear, null, (System.nanoTime() - openedAt) / 1_000_000L)))
        }
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            ahead?.themeOf(opened.tracks.firstOrNull())?.let { AlbumPage(it, openedAs(opened.title, opened.artist)) },
        )

    init {
        load()
        // Downloads finishing or going change what is on the device and whether it is all there, while the page is open.
        // Drop the initial emission since load() already calls refreshLocal().
        viewModelScope.launch { library.observeDoneKeys().drop(1).collect { val view = refreshLocal(); _state.update { it.withLocal(view) } } }
    }

    fun toggleFavorite() {
        _state.value.tracks.firstOrNull()?.let { favoritesStore.toggle(it.albumId) }
    }

    /** Asks the source how many songs the album has (and JioSaavn for their order), once: the device's page then knows whether it is whole. */
    private fun learnOrder() {
        viewModelScope.launch {
            when (sourceId) {
                JIOSAAVN -> {
                    val raw = runCatching { jioSaavn.albumDetails(albumId) }.getOrNull() ?: return@launch
                    if (raw.songs.isEmpty()) return@launch
                    library.saveTrackNumbers(ref, raw.songs.map { "jiosaavn:${it.id}" })
                }
                HIFI -> {
                    val raw = runCatching { hiFi.albumDetails(albumId) }.getOrNull() ?: return@launch
                    if (raw.tracks.isEmpty()) return@launch
                    library.saveTrackNumbers(ref, raw.tracks.map { "hifi:${it.id}" })
                }
                else -> {
                    val client = sources.client(sourceId) ?: return@launch
                    val page = runCatching { withContext(Dispatchers.IO) { client.album(albumId) } }.getOrNull() ?: return@launch
                    if (page.songs.isEmpty()) return@launch
                    library.saveSize(ref, page.songs.size)
                }
            }
            val view = refreshLocal()
            _state.update { it.withLocal(view) }
        }
    }

    /** [keepPage]: the source switch changes the songs of the page that is there, it does not empty it first. */
    fun load(keepPage: Boolean = false) {
        if (!keepPage && _state.value.failed) _state.value = YtmAlbumState()
        // Un seul chargement à la fois : la réponse d'un côté que l'on a quitté remplaçait la liste de l'autre.
        loading?.cancel()
        loading = viewModelScope.launch {
            val view = refreshLocal()
            if (!_online.value) {
                if (view.hasLocal) {
                    _state.value = pageOf(view.downloaded, online = false, whole = view.complete)
                    // Songs saved before the app kept their place on the album, or how many it has: asked of its source once, kept.
                    if (view.size == 0 || sourceId == JIOSAAVN && view.downloaded.any { it.trackNumber <= 0 }) learnOrder()
                    return@launch
                }
                // Nothing downloaded on device: switch cleanly to En ligne so the switch matches what is shown.
                _online.value = true
            }
            if (keepPage && view.allKnown) _state.value = pageOf(view.known, online = true, whole = true)
            val album = answer()
            ensureActive()
            if (album == null) {
                _state.value = offlineAlbum(refreshLocal()) { _online.value = false; if (keepPage) sayNoAnswer(context) }
                return@launch
            }
            // L'album comme sa source le donne ; ce que l'appareil en a déjà par une autre source est montré comme tel.
            named = album.title to album.artist
            val here = refreshLocal().downloaded
            val songs = library.asOnDevice(album.tracks, album.title)
            ensureActive()
            _state.value = album.copy(tracks = songs, online = true, whole = true).namedAs(here)
        }
    }

    /** L'album demandé à sa source ; null quand elle ne répond pas. */
    private suspend fun answer(): YtmAlbumState? = when (sourceId) {
        JIOSAAVN -> runCatching { jioSaavn.albumDetails(albumId) }.getOrNull()?.takeIf { it.songs.isNotEmpty() }?.let { raw ->
            library.saveTrackNumbers(ref, raw.songs.map { "jiosaavn:${it.id}" })
            val title = JioSaavnTracks.unescape(raw.title)
            YtmAlbumState(
                loading = false,
                title = title,
                artist = com.ikko.aura.reco.ArtistNames.primary(raw.artist).ifBlank { raw.artist },
                coverUrl = raw.image.replace(Regex("150x150|50x50"), "500x500").replace(Regex("^http://"), "https://").ifEmpty { null },
                tracks = raw.songs.mapIndexed { index, song ->
                    // Every song carries its album, whatever the listing said.
                    JioSaavnTracks.trackOf(song).copy(
                        album = title,
                        remoteAlbumId = ref,
                        albumId = com.ikko.aura.source.jiosaavn.jioSaavnAlbumId(albumId, song.id),
                        trackNumber = index + 1,
                    )
                },
            )
        }
        HIFI -> runCatching { hiFi.albumDetails(albumId) }.getOrNull()?.takeIf { it.tracks.isNotEmpty() }?.let { raw ->
            library.saveTrackNumbers(ref, raw.tracks.map { "hifi:${it.id}" })
            YtmAlbumState(
                loading = false,
                title = raw.title,
                artist = com.ikko.aura.reco.ArtistNames.primary(raw.artist).ifBlank { raw.artist },
                coverUrl = raw.coverUrl,
                tracks = raw.tracks.mapIndexed { index, item ->
                    com.ikko.aura.source.hifi.HiFiTracks.trackOf(item).copy(
                        album = raw.title,
                        remoteAlbumId = ref,
                        trackNumber = if (item.trackNumber > 0) item.trackNumber else index + 1,
                        year = if (raw.year > 0) raw.year else (item.album?.releaseDate?.take(4)?.toIntOrNull() ?: 0),
                    )
                },
            )
        }
        else -> sources.client(sourceId)?.let { client ->
            val page: RemoteAlbumPage? = runCatching { withContext(Dispatchers.IO) { client.album(albumId) } }.getOrNull()
            page?.takeIf { it.songs.isNotEmpty() }?.let {
                library.saveSize(ref, page.songs.size)
                val tracks = page.songs.map { song ->
                    // Every song carries its album, whatever the listing said.
                    RemoteTracks.trackOf(sourceId, song.copy(albumId = albumId, album = page.album.title.ifEmpty { song.album }), client)
                }
                YtmAlbumState(
                    loading = false,
                    title = page.album.title,
                    artist = page.album.artist.ifEmpty { tracks.firstOrNull()?.artist.orEmpty() },
                    coverUrl = client.coverUrl(page.album.coverId, RemoteTracks.COVER_PX),
                    tracks = tracks,
                )
            }
        }
    }
}

/** An artist of an added source, or across all active online sources (`unified`), by name. */
@HiltViewModel
class RemoteArtistViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val sources: RemoteSources,
    ytm: YtmClient,
    private val discographies: com.ikko.aura.reco.authority.ArtistDiscographies,
    deezer: com.ikko.aura.data.deezer.DeezerClient,
    others: ArtistOtherSources,
) : ViewModel() {
    private val sourceId: String = savedStateHandle.get<String>("source").orEmpty()
    private val name: String = savedStateHandle.get<String>("name").orEmpty()

    /**
     * Across all the sources, the artist's page is the one every other way leads to: loaded and kept once. A search opened another, which asked
     * the same questions again, kept nothing and knew less of the artist.
     */
    private val whole = if (sources.isRemoteId(sourceId)) null else OnlineArtistPage(name, ytm, discographies, viewModelScope, deezer, others)
    private val _state = MutableStateFlow(YtmArtistState(name = name))
    val state: StateFlow<YtmArtistState> = whole?.state ?: _state.asStateFlow()

    val uiState: StateFlow<ArtistUiState> = state.map { s -> uiOf(s) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, uiOf(state.value))

    init { if (whole != null) whole.start() else load() }

    private fun uiOf(s: YtmArtistState) = artistUiStateOf(s)

    /** The albums the page lacked of the artist's real discography, found afterwards: the page is there at once, they join it as they come. */
    private fun completeLater(shown: List<YtmAlbumRef>) {
        viewModelScope.launch(Dispatchers.IO + YtmClient.door.inBackground) {
            runCatching {
                discographies.completion(name, shown) { more ->
                    _state.update { s ->
                        s.copy(albums = (s.albums + more.albums).distinctBy { it.id }, types = s.types + more.types, years = s.years + more.years)
                    }
                }
            }
        }
    }

    /**
     * The page, at once, with what the name alone allows; then checked against the artist's real discography, which takes its time:
     * what is not theirs goes, and the type and the year of each release come in.
     */
    private fun present(tracks: List<Track>, albums: List<YtmAlbumRef>) {
        val (mine, theirAlbums) = discographies.byName(name, tracks, albums)
        _state.value = YtmArtistState(
            loading = false,
            name = name,
            coverUrl = mine.firstOrNull { it.artworkUri != null }?.artworkUri?.toString() ?: theirAlbums.firstOrNull { it.thumbnailUrl != null }?.thumbnailUrl,
            tracks = mine,
            albums = theirAlbums,
        )
        viewModelScope.launch(Dispatchers.IO) {
            val page = runCatching { discographies.verify(name, mine, theirAlbums) }.getOrNull() ?: return@launch
            _state.value = _state.value.copy(tracks = page.tracks, albums = page.albums, types = page.types, years = page.years)
            completeLater(page.albums)
        }
    }

    fun load() {
        if (whole != null) {
            whole.load()
            return
        }
        _state.value = YtmArtistState(name = name)
        // Looked up while the source answers, not after it.
        discographies.prefetch(viewModelScope, name)
        viewModelScope.launch {
            val client = sources.client(sourceId)
            val result = client?.let {
                runCatching {
                    withContext(Dispatchers.IO) {
                        val key = name.lowercase()
                        val songs = it.search(name).songs.filter { s ->
                            val a = s.artist.lowercase()
                            a.contains(key) || key.contains(a)
                        }
                        songs to it.artistAlbums(name)
                    }
                }.getOrNull()
            }
            if (client == null || result == null || (result.first.isEmpty() && result.second.isEmpty())) {
                _state.value = YtmArtistState(loading = false, failed = client == null || result == null, name = name)
            } else {
                present(
                    result.first.map { RemoteTracks.trackOf(sourceId, it, client) },
                    result.second.map { a -> YtmAlbumRef("$sourceId:${a.id}", a.title, a.artist, client.coverUrl(a.coverId, RemoteTracks.COVER_PX)) },
                )
            }
        }
    }
}
