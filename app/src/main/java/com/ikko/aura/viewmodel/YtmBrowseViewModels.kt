package com.ikko.aura.viewmodel

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.ExperimentalCoroutinesApi
import dagger.hilt.android.qualifiers.ApplicationContext
import com.ikko.aura.ui.components.buildAlbumTheme
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.FavoritesStore
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ikko.aura.data.model.Track
import com.ikko.aura.i18n.tr
import com.ikko.aura.source.ytm.AlbumOnDevice
import com.ikko.aura.source.ytm.YtmAlbumRef
import com.ikko.aura.source.ytm.YtmClient
import com.ikko.aura.source.ytm.YtmLibrary
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class YtmAlbumState(
    val loading: Boolean = true,
    val failed: Boolean = false,
    /** With [failed]: the source answered, and does not have this album. */
    val notFound: Boolean = false,
    /** The reference of the page to open instead of this one, when the album was found on another source. */
    val elsewhere: String? = null,
    val title: String = "",
    val artist: String = "",
    val coverUrl: String? = null,
    val tracks: List<Track> = emptyList(),
    /** Le côté dont viennent [tracks]. Dans le même état qu'eux : le sélecteur, la liste et la coche ne peuvent plus se contredire. */
    val online: Boolean = false,
    /** [tracks] est tout l'album. */
    val whole: Boolean = false,
) {
    /**
     * Le même album, nommé comme sur l'appareil ([onDevice] : ce qu'il en a) quand il y est tout entier : une source écrit « Skye Riley »,
     * l'autre « Skye Riley, Naomi Scott », et la page changeait selon le chemin pris. Incomplet, il garde les noms de sa source.
     */
    fun namedAs(onDevice: List<Track>): YtmAlbumState {
        val first = onDevice.firstOrNull() ?: return this
        val here = onDevice.mapTo(HashSet()) { it.id }
        if (tracks.isEmpty() || tracks.any { it.id !in here }) return this
        return copy(title = first.album.ifBlank { title }, artist = first.artist.ifBlank { artist })
    }
}

@Immutable
data class YtmArtistState(
    val loading: Boolean = true,
    val failed: Boolean = false,
    val name: String = "",
    val coverUrl: String? = null,
    val tracks: List<Track> = emptyList(),
    val albums: List<YtmAlbumRef> = emptyList(),
    /** What each album of [albums] is, by its id, when the artist's discography says: an album, a single or an EP. */
    val types: Map<String, com.ikko.aura.reco.authority.ReleaseType> = emptyMap(),
    /** The year each album of [albums] came out, by its id, when the discography says. */
    val years: Map<String, Int> = emptyMap(),
    /** The album each song of [tracks] is on, by the song's id, as the page finds them on the source. */
    val albumOf: Map<String, String> = emptyMap(),
    /** The whole line under each of the first songs ("Album - Single · 2026"), by the song's id, when the catalogue gave it with the page. */
    val subtitleOf: Map<String, String> = emptyMap(),
    /** Artists close to this one, the closest first. */
    val similar: List<SimilarArtist> = emptyList(),
    /** « Apparaît sur »: other artists' albums the artist is credited on, and soundtracks (see [sortAppearances]). */
    val appearsOn: List<YtmAlbumRef> = emptyList(),
    /** The year each album of [appearsOn] came out, by its id, when MusicBrainz says. */
    val appearsYears: Map<String, Int> = emptyMap(),
    /** Whether « Apparaît sur » was looked for to the end: a page left before is looked for again when it is opened again. */
    val appearsDone: Boolean = false,
    /** Whether the discography was completed to the end: like [appearsDone], a page left before goes on when it is opened again. */
    val albumsDone: Boolean = false,
)

/** What an album's page opens on, decided from the one read of what the device has of the album. */
internal sealed interface AlbumOpening {
    /** The page is the album on the device, final: its downloaded songs, no network. */
    data class OnDevice(val tracks: List<Track>) : AlbumOpening

    /** What the app knows of the album, shown while the source answers. */
    data class Provisional(val tracks: List<Track>) : AlbumOpening

    /** Nothing to show yet: grey rows until the source answers (or the page that is there stays, when only the source switch was pressed). */
    data object Waiting : AlbumOpening

    companion object {
        fun of(view: AlbumOnDevice, online: Boolean, keepPage: Boolean): AlbumOpening = when {
            !online && view.downloaded.isNotEmpty() -> OnDevice(view.downloaded)
            // La page est là : ses titres ne laissent leur place qu'à l'album entier, jamais à une partie.
            if (keepPage) view.allKnown else view.known.isNotEmpty() -> Provisional(view.known)
            else -> Waiting
        }
    }
}

/** An album's page made of these songs: named by the first of them. */
internal fun pageOf(tracks: List<Track>, online: Boolean, whole: Boolean) = YtmAlbumState(
    loading = false,
    title = tracks.first().album,
    artist = tracks.first().artist,
    coverUrl = tracks.first().artworkUri?.toString(),
    tracks = tracks,
    online = online,
    whole = whole,
)

/** The page of an album as it opens, before anything is asked of its source. */
internal fun AlbumOnDevice.opensOn(online: Boolean): YtmAlbumState = when (val opening = AlbumOpening.of(this, online, keepPage = false)) {
    is AlbumOpening.OnDevice -> pageOf(opening.tracks, online = false, whole = complete)
    is AlbumOpening.Provisional -> pageOf(opening.tracks, online = true, whole = allKnown)
    AlbumOpening.Waiting -> YtmAlbumState()
}

internal fun YtmAlbumState.asPage(favorites: Set<Long>) = AlbumUiState(
    title = title,
    artist = artist,
    tracks = tracks,
    isFavorite = tracks.firstOrNull()?.albumId?.let { it in favorites } == true,
    loading = loading,
    songsOnline = online,
    whole = whole,
)

/** La page de l'appareil avec ce qu'il a maintenant de l'album ; la même si elle montre l'autre côté, ou si rien n'y est plus. */
internal fun YtmAlbumState.withLocal(view: AlbumOnDevice): YtmAlbumState =
    if (loading || online || view.downloaded.isEmpty()) this
    else copy(tracks = if (view.downloaded.map { it.id } == tracks.map { it.id }) tracks else view.downloaded, whole = view.complete)

@HiltViewModel
class YtmAlbumViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val client: YtmClient,
    private val library: YtmLibrary,
    private val finder: com.ikko.aura.source.HomeAlbumFinder,
    private val downloads: com.ikko.aura.source.ytm.YtmDownloads,
    private val favoritesStore: FavoritesStore,
    private val facts: com.ikko.aura.data.PageFacts,
    @param:ApplicationContext private val context: Context,
) : ViewModel() {
    private val asked: String = savedStateHandle.get<String>("albumId").orEmpty()
    /** The album this page was opened for by its name alone: the page finds its reference itself (see [com.ikko.aura.source.WantedAlbums]). */
    private val wanted = com.ikko.aura.source.WantedAlbums.read(asked)
    /** The album's reference; empty until it is found, for an album asked for by its name. */
    @Volatile private var albumId: String = if (wanted == null) asked else ""
    /** The name it was asked for by: what was learnt ahead of the album is kept under it. */
    private val askedAs = wanted?.let { com.ikko.aura.data.AlbumAsk(it.ref.orEmpty(), it.title, it.artist) }
    /** What was read of it as the finger went down on its card, if it was. */
    private val ahead = StreamedAlbumPrewarm.of(asked)
    /** Opened from the search, which is explicitly online: the album as the source has it. Everywhere else, what is on the device wins. */
    private val _online = MutableStateFlow((savedStateHandle.get<Boolean>("online") ?: false) || ahead?.view?.hasLocal == false)
    /** Which side of the source switch is on: the whole album on the source (true), or what is on the device. The page stays; its songs change. */
    val onlineFlow: StateFlow<Boolean> = _online.asStateFlow()
    val online: Boolean get() = _online.value
    private val _hasLocal = MutableStateFlow(ahead?.view?.hasLocal == true)
    /** Whether any of the album is on the device: what the "Local" side of the switch has to show. */
    val hasLocal: StateFlow<Boolean> = _hasLocal.asStateFlow()
    private val _decided = MutableStateFlow(ahead != null)
    /**
     * Whether the page's first read of what the device has of the album is done. Until it is, the page is not drawn: drawn before, it would
     * show the source switch and, as the read lands a few frames later, turn it into the check. Drawn after, it opens on the right buttons.
     */
    val decided: StateFlow<Boolean> = _decided.asStateFlow()

    /**
     * One read of what the device has of the album. What it says (whether any of it is there, whether all of it is) is published at once, before
     * any of the page's songs, so the page that gets its songs already knows whether it shows the check or the source switch: it does not show
     * one and then, a few frames later and in the middle of the page's arrival, change it for the other.
     */
    private suspend fun refreshLocal(): AlbumOnDevice {
        val view = library.albumOnDevice(albumId, wanted?.let { it.title to it.artist } ?: client.albumNameOf(albumId) ?: ahead?.name)
        _hasLocal.value = view.hasLocal
        _decided.value = true
        return view
    }

    fun setOnline(on: Boolean) {
        if (on == _online.value) return
        _online.value = on
        load(keepPage = true)
    }
    /** The album's reference on its source, for the page that lists all of it. */
    val ref: String get() = albumId
    /** Le chargement en cours. Déclaré avant le premier, que l'ouverture lance. */
    private var loading: kotlinx.coroutines.Job? = null
    private val _state = MutableStateFlow(ahead?.view?.opensOn(_online.value) ?: YtmAlbumState())
    val state: StateFlow<YtmAlbumState> = _state.asStateFlow()
    /** The album under the cover the listener chose for it, if they did: its songs play under that one, and the page takes its colour. */
    private val shown = combine(_state, com.ikko.aura.data.AlbumCovers.chosen) { s, covers -> s.copy(tracks = com.ikko.aura.data.AlbumCovers.on(s.tracks, covers)) }
    /** The page as it opens: whole from its first frame when it was read as the finger went down. */
    private val opened = _state.value.let { s -> s.copy(tracks = com.ikko.aura.data.AlbumCovers.on(s.tracks, com.ikko.aura.data.AlbumCovers.chosen.value)) }

    /** The same state a local album page is drawn from, so the page can be the same. */
    val uiState: StateFlow<AlbumUiState> = combine(shown, favoritesStore.favoriteAlbumIds) { album, favorites -> album.asPage(favorites) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, opened.asPage(favoritesStore.favoriteAlbumIds.value))

    private val openedAt = System.nanoTime()
    /** The line as the page wrote it in its first frame, when it was known: it is not written another way once the songs are in. */
    @Volatile private var early: FileTags? = null

    /** The page opens under this name: its line, whole, if it is known; else it is asked for now, while the songs are on their way. */
    fun openedAs(title: String, artist: String): FileTags {
        early?.let { return it }
        val album = askedAs ?: com.ikko.aura.data.AlbumAsk(asked, title, artist)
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
            val trackYear = s.tracks.maxOf { it.year }
            val first = early ?: withContext(Dispatchers.IO) { facts.known(album, trackYear, askedAs) }
            val theme = ahead?.themeOf(s.tracks.first()) ?: buildAlbumTheme(context, s.tracks.first())
            emit(AlbumPage(theme, first))
            if (!first.settled) emit(AlbumPage(theme, facts.completeForPage(album, trackYear, askedAs, (System.nanoTime() - openedAt) / 1_000_000L)))
        }
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            ahead?.themeOf(opened.tracks.firstOrNull())?.let { AlbumPage(it, openedAs(opened.title, opened.artist)) },
        )

    init {
        // Asked for by its name: its style and year are looked for while its page is, not after.
        askedAs?.let { viewModelScope.launch { runCatching { facts.complete(it) } } }
        load()
        // The "Local" side opens as soon as a song of this album is on the device (downloaded), and closes when the last one goes:
        // it is not worked out once, when the page opens. Drop the initial emission since load() already runs refreshLocal().
        viewModelScope.launch {
            library.observeDoneKeys().drop(1).collect { val view = refreshLocal(); _state.update { it.withLocal(view) } }
        }
    }

    fun toggleFavorite() {
        _state.value.tracks.firstOrNull()?.let { favoritesStore.toggle(it.albumId) }
    }

    /** Asks the source for the album's order, keeps it, and puts the device's page in it if that page is still the one shown. */
    private fun learnOrder() {
        viewModelScope.launch {
            val album = runCatching { withContext(Dispatchers.IO + YtmClient.door.inBackground) { client.album(albumId) } }.getOrNull() ?: return@launch
            if (album.songs.isEmpty()) return@launch
            library.saveTrackNumbers(albumId, album.songs.map { YtmLibrary.trackOf(it).id })
            library.saveArtists(album)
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
            if (wanted != null && albumId.isEmpty()) {
                refreshLocal()
                val unanswered = YtmClient.door.unanswered
                val looking = viewModelScope.async { runCatching { finder.refOf(wanted) }.getOrNull() }
                val found = kotlinx.coroutines.withTimeoutOrNull(FIND_WAIT_MS) { looking.await() }
                if (found != null && found.contains(':')) {
                    // Its page is on another source: that one opens in the place of this.
                    _state.value = YtmAlbumState(title = wanted.title, artist = wanted.artist, elsewhere = found)
                    return@launch
                }
                if (found.isNullOrEmpty()) {
                    // Looked for to the end, by a source that answers: it does not exist there. Otherwise it is only for later.
                    val none = looking.isCompleted && com.ikko.aura.net.NetGuard.isOnline() && YtmClient.door.unanswered == unanswered
                    if (none) com.ikko.aura.source.WantedAlbums.sayMissing(wanted)
                    _state.value = YtmAlbumState(loading = false, failed = true, notFound = none, title = wanted.title, artist = wanted.artist)
                    return@launch
                }
                client.rememberAlbumName(found, wanted.title, wanted.artist)
                albumId = found
            }
            val localView = refreshLocal()
            localView.known.firstOrNull()?.let { client.rememberAlbumName(albumId, it.album, it.artist) }
            if (!_online.value && localView.downloaded.isEmpty()) {
                _online.value = true
            }
            val opening = AlbumOpening.of(localView, online = _online.value, keepPage = keepPage)
            // Once any of it is downloaded, the album is the one on the device: its downloaded songs, no network, from
            // wherever it is opened but the search. That is the page's final state: it does not first show the songs the app knows
            // (not the same list, nor in the same order) to replace them a moment later.
            if (opening is AlbumOpening.OnDevice) {
                _state.value = pageOf(opening.tracks, online = false, whole = localView.complete)
                // Songs saved before the app kept their place on the album: the album's order is asked of the source once, kept, and the
                // page put in it. Once kept, the album opens in its order straight away, with no network.
                if (localView.size == 0 || opening.tracks.any { it.trackNumber <= 0 }) learnOrder()
                return@launch
            }
            // What the app already knows of the album is on the page at once, while the source answers (a second or more for an album it
            // has not met): a page that opened on grey rows and then filled in all at once, as the trip ended, read as a stutter.
            val provisional = (opening as? AlbumOpening.Provisional)?.tracks
            if (provisional != null && (keepPage || _state.value.tracks.isEmpty())) {
                _state.value = pageOf(provisional, online = true, whole = localView.allKnown)
            }
            val album = runCatching { withContext(Dispatchers.IO) { client.album(albumId) } }.getOrNull()
            ensureActive()
            _state.value = if (album == null || album.songs.isEmpty()) {
                // No answer (no network, the source off): the downloaded or known songs of this album are used so the page
                // can still be drawn from them.
                offlineAlbum(refreshLocal()) { _online.value = false; if (keepPage) sayNoAnswer(context) }
            } else {
                val answered = album.songs.map(YtmLibrary::trackOf).mapIndexed { index, track -> track.copy(trackNumber = index + 1) }
                library.saveTrackNumbers(albumId, answered.map { it.id })
                library.saveArtists(album)
                // Des FLAC de cet album téléchargés avant qu'il ne soit connu y prennent leur place.
                viewModelScope.launch(Dispatchers.IO) { runCatching { downloads.gatherFlac(answered) } }
                val songs = library.asOnDevice(answered, album.ref.title)
                // Ouvert par une référence jamais vue, l'album n'avait pas encore de nom : ce que l'appareil en a est relu sous celui qu'il porte.
                client.rememberAlbumName(albumId, album.ref.title, album.ref.artist)
                val here = refreshLocal()
                ensureActive()
                val shown = _state.value
                // The same songs, in the same order, as the page already shows: it stays as it is (nothing blinks).
                if (provisional != null && !shown.loading && shown.tracks.map { it.id to it.artist } == songs.map { it.id to it.artist }) shown.copy(online = true, whole = true)
                else YtmAlbumState(
                    loading = false,
                    title = album.ref.title,
                    artist = album.ref.artist,
                    coverUrl = album.ref.thumbnailUrl,
                    tracks = songs,
                    online = true,
                    whole = true,
                ).namedAs(here.downloaded)
            }
        }
    }
}

/**
 * La page « En ligne » quand sa source ne répond pas : l'album s'il est connu en entier, sinon ce que l'appareil en a, sous son vrai nom
 * (« Local » : [toLocal]), sinon ce que l'app en connaît.
 */
internal fun offlineAlbum(view: AlbumOnDevice, toLocal: () -> Unit): YtmAlbumState = when {
    view.allKnown -> pageOf(view.known, online = true, whole = true)
    view.hasLocal -> { toLocal(); pageOf(view.downloaded, online = false, whole = view.complete) }
    view.known.isNotEmpty() -> pageOf(view.known, online = true, whole = false)
    else -> YtmAlbumState(loading = false, failed = true)
}

internal fun sayNoAnswer(context: Context) =
    com.ikko.aura.ui.components.Notice.say(tr("La source ne répond pas", "Source not responding"))

/** How long a page asked for by its name looks for itself before saying so. */
private const val FIND_WAIT_MS = 20_000L

@HiltViewModel
class YtmArtistViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    client: YtmClient,
    discographies: com.ikko.aura.reco.authority.ArtistDiscographies,
    deezer: com.ikko.aura.data.deezer.DeezerClient,
    others: ArtistOtherSources,
) : ViewModel() {
    private val name: String = savedStateHandle.get<String>("name").orEmpty()
    private val page = OnlineArtistPage(name, client, discographies, viewModelScope, deezer, others)
    val state: StateFlow<YtmArtistState> = page.state

    /** The same state a local artist page is drawn from. */
    val uiState: StateFlow<ArtistUiState> = state.map { s -> artistUiStateOf(s) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, artistUiStateOf(page.state.value))

    init { page.start() }

    fun load() = page.load()
}

/** The artist page's state from what an online artist's page found: albums apart from singles and EPs, as the discography types them. */
internal fun artistUiStateOf(s: YtmArtistState): ArtistUiState = ArtistPageCache.uiStateOf(s) {
    fun albumOf(ref: YtmAlbumRef) = Album(
        id = YtmLibrary.pseudoAlbumId(ref.id),
        title = ref.title,
        artist = ref.artist,
        artistId = 0L,
        artworkUri = ref.thumbnailUrl?.let(android.net.Uri::parse),
        trackCount = 0,
        year = s.years[ref.id] ?: 0,
        remoteId = ref.id,
    )
    val (small, full) = s.albums.partition { ref ->
        when (s.types[ref.id]) {
            com.ikko.aura.reco.authority.ReleaseType.SINGLE, com.ikko.aura.reco.authority.ReleaseType.EP -> true
            com.ikko.aura.reco.authority.ReleaseType.ALBUM -> false
            null -> ref.isSingleOrEp
        }
    }
    // The most recent first; the ones with no year known after those that have one.
    fun newestFirst(list: List<YtmAlbumRef>) = list.map(::albumOf).sortedByDescending { it.year }
    val appears = s.appearsOn.map { ref -> albumOf(ref).copy(year = s.appearsYears[ref.id] ?: 0) }.sortedByDescending { it.year }
    ArtistUiState(name = s.name, albums = newestFirst(full), singles = newestFirst(small), tracks = s.tracks, albumOf = s.albumOf, subtitleOf = s.subtitleOf, similar = s.similar, appearsOn = appears)
}
