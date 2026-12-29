package com.ikko.aura.viewmodel

import kotlinx.coroutines.flow.filter
import com.ikko.aura.data.home.HomeShortcuts
import com.ikko.aura.data.home.HomeShortcut
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ikko.aura.startup.whenCalm
import com.ikko.aura.data.AlbumPlayEntity
import com.ikko.aura.data.FavoritesStore
import com.ikko.aura.data.MusicRepository
import com.ikko.aura.data.RecentlyPlayedTracker
import com.ikko.aura.data.SettingsStore
import com.ikko.aura.data.home.CardAmbience
import com.ikko.aura.data.home.HomePick
import com.ikko.aura.data.home.HomePicks
import com.ikko.aura.data.home.HomeSourceData
import com.ikko.aura.data.home.HomeWidget
import com.ikko.aura.data.home.HomeWidgetResolver
import com.ikko.aura.data.home.HomeWidgetRules
import com.ikko.aura.data.home.WidgetContent
import com.ikko.aura.data.home.WidgetKind
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Track
import com.ikko.aura.data.playlist.PlaylistRepository
import com.ikko.aura.data.playlist.PlaylistSummary
import com.ikko.aura.i18n.AppLocale
import com.ikko.aura.i18n.formatTrackCount
import com.ikko.aura.i18n.localizedPlaylistName
import com.ikko.aura.i18n.tr
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.navigation.route
import com.ikko.aura.source.ytm.YtmLibrary
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import com.ikko.aura.util.coalesced
import com.ikko.aura.util.runCatchingCancellable
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.delay

/** One "Pour toi" card: what it says, the mood it is dressed in, and what it plays or opens. */
@Immutable
data class ForYouCard(
    val id: String,
    val ambience: CardAmbience,
    val heading: String,
    val kicker: String,
    val artists: String,
    val content: WidgetContent,
    /** The album it stands for, when the listener put one in its place (see [HomePicks]). */
    val album: Album? = null,
)

@Immutable
data class UserPlaylistCard(
    val id: Long,
    val name: String,
    val trackCount: Int,
    val artworkUris: List<android.net.Uri> = emptyList(),
)

@Immutable
data class ForYouUiState(
    /** False until the library has been read: nothing is drawn before that, rather than an empty Home. */
    val loaded: Boolean = false,
    val cards: List<ForYouCard> = emptyList(),
    /** The two cards at the top of Home, "À la une": what the listener put there, one of [cards] otherwise. */
    val featured: List<HomePicks.Placed<ForYouCard>> = emptyList(),
    /** The albums played lately, most recent first. */
    val recent: List<Album> = emptyList(),
    /** What the rows were drawn from: asked again for what takes the place of a refused album when a row's reserve has run out. */
    val rotation: com.ikko.aura.data.home.RotationContext? = null,
    /** Onglet "Reprendre": derniers albums/titres écoutés. */
    val resumeAlbums: List<Album> = emptyList(),
    /** The albums among Home's shortcuts, pinned or listened to last (see [com.ikko.aura.data.home.HomeShortcuts]). */
    val shortcutAlbums: List<Album> = emptyList(),
    /** When each album was last played (epoch ms), for the "Il y a 2 h" line of the recents. */
    val lastPlayedAt: Map<Long, Long> = emptyMap(),
    /**
     * False while an album played last has its songs in the library but not yet its album (the albums are grouped apart from the songs and can
     * come a moment after them at launch): [resumeAlbums] then leaves it out, and is not the listener's recents.
     */
    val recentsResolved: Boolean = true,
    /** Onglet "Favoris": albums favoris + albums des titres favoris + albums les plus écoutés. */
    val favoriteAlbums: List<Album> = emptyList(),
    /** Onglet "Nouveautés": albums les plus récents. */
    val newAlbums: List<Album> = emptyList(),
    /** Onglet "Découvertes": albums à redécouvrir. */
    val discoveryAlbums: List<Album> = emptyList(),
    /** Titres "En boucle" (derniers titres écoutés / favoris / plus écoutés). */
    val quickTracks: List<Track> = emptyList(),
    /** Playlists créées par l'utilisateur. */
    val userPlaylists: List<UserPlaylistCard> = emptyList(),
    /** Every card there is, in the listener's order, hidden ones included: what the organiser shows. */
    val layout: List<CardSlot> = emptyList(),
    /** The rows under the mixes: what is played again and what the external sources offer for it (see [HomeSections]). */
    val sections: List<com.ikko.aura.data.home.HomeSection> = emptyList(),
    /** The draw [sections] were made with: they are kept still once seen, and made again only when this changes. */
    val sectionsSeed: Long = 0L,
    /** Whether [sections] were made with the recommendations on: off, they are the library's own (see [com.ikko.aura.data.home.LocalSections]). */
    val recommended: Boolean = true,
    /** [sections] only stand in for the recommended ones, not found yet: they are not held. */
    val provisional: Boolean = false,
)

@Immutable
data class CardSlot(val id: String, val heading: String, val hidden: Boolean)

/**
 * The state of the Home: the "Pour toi" cards, each one a selection of the library the resolver already knows how to
 * make (favourites, what has not been played lately, the most played, the day's mix, albums by the artists you play most),
 * and the albums played lately.
 */
@HiltViewModel
class HomeWidgetsViewModel @Inject constructor(
    @param:dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context,
    private val repository: MusicRepository,
    private val recentlyPlayedTracker: RecentlyPlayedTracker,
    favoritesStore: FavoritesStore,
    private val ytmLibrary: YtmLibrary,
    private val playlistRepository: PlaylistRepository,
    private val settingsStore: SettingsStore,
    private val recommendations: com.ikko.aura.reco.RecommendationEngine,
    private val ytmClient: com.ikko.aura.source.ytm.YtmClient,
    private val artistAuthority: com.ikko.aura.reco.authority.ArtistAuthority,
    private val albumRefs: com.ikko.aura.source.ytm.AlbumRefResolver,
    private val albumFinder: com.ikko.aura.source.HomeAlbumFinder,
    private val smartDao: com.ikko.aura.reco.SmartDao,
    private val enricher: com.ikko.aura.reco.LastFmEnricher,
    private val deezer: com.ikko.aura.data.deezer.DeezerClient,
    private val acoustics: com.ikko.aura.reco.AcousticBridge,
    private val poolsCache: com.ikko.aura.data.home.HomePoolsCache,
    private val pageFacts: com.ikko.aura.data.PageFacts,
    private val localGenres: com.ikko.aura.reco.LocalGenres,
) : ViewModel() {

    /**
     * What draws the rows between the fixed ones (see [com.ikko.aura.data.home.HomeRotation]): chosen once for the session, so Home
     * does not rearrange itself on a recomposition or a trip to another page; [reshuffleSections] draws another set.
     */
    private val rotationSeed = MutableStateFlow(kotlin.random.Random.nextLong())

    /** "Ne plus recommander": the artist is blocked (everywhere, with those that sound like them), and the renewal makes up for it. */
    fun blockArtist(name: String) {
        viewModelScope.launch {
            runCatching { recommendations.blockArtist(name) }
            recommendations.refreshInBackground()
        }
    }

    val refusedAlbumKeys: kotlinx.coroutines.flow.Flow<Set<String>> get() = recommendations.refusedAlbumKeys
    val blockedArtists: kotlinx.coroutines.flow.Flow<List<com.ikko.aura.reco.BlockedArtist>> get() = recommendations.blockedArtists

    fun poolFor(sectionId: String): List<com.ikko.aura.data.home.SectionAlbum> {
        val ctx = uiState.value.rotation ?: return emptyList()
        return com.ikko.aura.data.home.HomeRotation.pool(sectionId, ctx).filter(::mayShow)
    }

    /** The albums most listened to in each genre of the catalogue, from Deezer's charts, fetched once and in the background. */
    private val chartAlbums = MutableStateFlow<Map<Int, List<com.ikko.aura.data.deezer.DeezerChartAlbum>>>(emptyMap())
    /** The albums of the artists the listener chose, from their discographies: what the rows of Home are made from beside what the engine found. */
    private val chosenAlbums = MutableStateFlow<List<com.ikko.aura.data.deezer.DeezerChartAlbum>>(emptyList())
    /** Set once every chart has been asked for (found or not), and once the styles of the first artists have been looked up. */
    private val chartsDone = MutableStateFlow(false)
    private val tagsDone = MutableStateFlow(false)
    private val chosenDone = MutableStateFlow(false)

    /** Artist key → the tags Last.fm gives it, for the artists the sources offer: the rows of themes are drawn from them. */
    private val externalTags = MutableStateFlow<Map<String, Set<String>>>(emptyMap())

    /** Pre-loaded database state so [uiState]'s combine never blocks on synchronous Room or DataStore reads. */
    private data class AuxHomeData(
        val knownStreams: Map<String, Track> = emptyMap(),
        /** The songs played last that are streamed, read by their ids: most are in none of the lists above (not kept, not among the known). */
        val recentStreams: Map<String, Track> = emptyMap(),
        val listenRows: List<com.ikko.aura.data.home.ListenRow> = emptyList(),
        val tasteTags: Map<String, Double> = emptyMap(),
        val autoPlaylistIds: Map<String, Long> = emptyMap(),
        val slowBpms: Map<String, Double> = emptyMap(),
        val relatedArtistKeys: Set<String> = emptySet(),
        /** The genres the files say, read only when the recommendations are off. */
        val genres: Map<String, String> = emptyMap(),
    )

    private val auxData = MutableStateFlow(AuxHomeData())
    private val startupReady = MutableStateFlow(false)

    /** Loaded asynchronously on [Dispatchers.IO] in [init] so frame 0/1 never blocks Main thread on disk/JSON I/O. */
    private val snapshotUiState = MutableStateFlow<ForYouUiState?>(null)

    /** Session-stable random seed for picking 3 distinct Mix covers per launch (never changes mid-session). */
    private val mixCoverSeed: Long = System.nanoTime()

    private fun pickMixCovers(
        cardId: String,
        tracks: List<Track>,
        snapshotUris: List<String> = emptyList(),
    ): List<com.ikko.aura.data.home.WidgetArt> {
        val withArt = tracks
            .filter { it.artworkUri != null }
            .distinctBy { if (it.albumId != 0L && it.albumId != -1L) "a:${it.albumId}" else "u:${it.artworkUri}" }
        if (withArt.isEmpty()) {
            return snapshotUris.take(3).mapNotNull { u ->
                u.takeIf(String::isNotBlank)?.let { com.ikko.aura.data.home.WidgetArt(android.net.Uri.parse(it), it) }
            }
        }
        // Keep the exact snapshot covers if all 3 are still valid in live tracks -> ZERO cover swap when live replaces snapshot!
        if (snapshotUris.size >= 3) {
            val available = withArt.mapNotNull { it.artworkUri?.toString() }.toHashSet()
            if (snapshotUris.take(3).all { it in available }) {
                return snapshotUris.take(3).map { u ->
                    com.ikko.aura.data.home.WidgetArt(android.net.Uri.parse(u), u)
                }
            }
        }
        return withArt
            .shuffled(kotlin.random.Random(mixCoverSeed xor cardId.hashCode().toLong()))
            .take(3)
            .mapNotNull { t ->
                t.artworkUri?.let { uri -> com.ikko.aura.data.home.WidgetArt(uri, uri.toString()) }
            }
    }

    private fun buildSnapshotUiState(snap: com.ikko.aura.data.home.HomePoolsCache.UiSnapshot): ForYouUiState? =
        if (snap.resumeAlbums.isEmpty() || snap.cards.isEmpty() || snap.sections.isEmpty()) null
        else {
            val specById = CARDS.associateBy { it.id }
            ForYouUiState(
                loaded = true,
                resumeAlbums = snap.resumeAlbums,
                cards = snap.cards.map { c ->
                    val amb = runCatching { CardAmbience.valueOf(c.ambience) }.getOrDefault(CardAmbience.entries.first())
                    val spec = specById[c.id]
                    val heading = spec?.heading ?: when (c.heading) {
                        "Favoris", "Favorites" -> tr("Favoris", "Favorites")
                        else -> c.heading
                    }
                    val kicker = if (spec != null && c.kicker in spec.allKickers) spec.kicker else c.kicker
                    ForYouCard(
                        id = c.id,
                        ambience = amb,
                        heading = heading,
                        kicker = kicker,
                        artists = c.artists,
                        content = WidgetContent(
                            title = heading,
                            subtitle = null,
                            artwork = c.artworkUris.mapNotNull { u ->
                                u.takeIf(String::isNotBlank)?.let { com.ikko.aura.data.home.WidgetArt(android.net.Uri.parse(it), it) }
                            },
                            tracks = emptyList(),
                            openRoute = c.openRoute,
                            hue = 0f,
                        ),
                    )
                },
                sections = snap.sections,
            )
        }

    /** Cache for [com.ikko.aura.data.home.HomeRotation.arrange] so playback-volatile updates never recompute settled sections. */
    private val rotationCache = com.ikko.aura.data.home.HomeRotationCache()

    private class LibraryIndex(
        val tracks: List<Track>,
        val albums: List<Album>,
        val ytmDownloads: List<String>,
        val kept: List<Track>,
        val allTracks: List<Track>,
        val allAlbums: List<Album>,
        val byId: Map<String, Track>,
        val keptById: Map<String, Track>,
        val tracksByAlbum: Map<Long, List<Track>>,
        val albumsById: Map<Long, Album>,
        val allTracksAndKeptById: Map<String, Track>,
    )

    /** The rows of Home once they have settled for this session; starts null so startup arranges fresh rows with [rotationSeed]. */
    private val sectionsHeld = MutableStateFlow<List<com.ikko.aura.data.home.HomeSection>?>(null)
    private val sectionsSettled = MutableStateFlow(false)
    private var freezeJob: kotlinx.coroutines.Job? = null

    /** The carousels as the listener first saw them: what is played meanwhile does not move them (see [refreshCarousels]). */
    private val frozenCarousels = MutableStateFlow<ForYouUiState?>(null)

    /** Albums of the sources that were found to open (a page that loads, songs that play): the only ones that may be offered or take a place. */
    private val opened: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet<String>())

    /** Albums of the sources that were tapped and had no page, no song to play: not offered again until the next arrangement of Home. */
    /** Card id -> the day its playlist was last looked at: [keepAutoPlaylist] asks the repository once a day, not at every emission. */
    private val autoPlaylistAsked = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /**
     * Keeps the playlist of a card the library fills (not the recommendations): made if it is missing, filled again from [tracks] when
     * [periodMs] has passed since its last fill ([PlaylistRepository.autoPlaylist] decides), and its id given to the state.
     */
    private fun keepAutoPlaylist(key: String, name: String, tracks: List<Track>, periodMs: Long, day: Long) {
        if (tracks.isEmpty() || autoPlaylistAsked.put(key, day) == day) return
        viewModelScope.launch(Dispatchers.IO) {
            val id = runCatching {
                playlistRepository.autoPlaylist(key, name, System.currentTimeMillis(), periodMs) { tracks }
            }.getOrNull()
            if (id == null) {
                autoPlaylistAsked.remove(key)
            } else {
                auxData.update { cur ->
                    if (cur.autoPlaylistIds[key] == id) cur
                    else cur.copy(autoPlaylistIds = cur.autoPlaylistIds + (key to id))
                }
            }
        }
    }

    /** How many albums may still be looked for behind Home at this launch. */
    private val homeChecks = java.util.concurrent.atomic.AtomicInteger()
    private val unopenable: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet<String>())

    private val preparing = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Deferred<Boolean>>()
    private val spacesRegex = Regex("\\s+")

    /** Whether a renewal is running, and a manual renewal of everything. */
    val recoRefreshing: StateFlow<Boolean> = recommendations.refreshing

    val profileImageUri: StateFlow<String?> = settingsStore.profileImageUri
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun startBackgroundLoad(hasSnapshot: Boolean) {
        // Use Dispatchers.IO while the launch splash is holding so live Home data finishes well before MAX_HOLD_MS
        // instead of stalling on the 2-thread THREAD_PRIORITY_BACKGROUND pool.
        val loadDispatcher = if (com.ikko.aura.startup.StartupGate.holding) Dispatchers.IO else com.ikko.aura.startup.StartupBackground.dispatcher
        viewModelScope.launch(loadDispatcher) {
            if (hasSnapshot) {
                com.ikko.aura.startup.FirstFrame.await()
                if (!com.ikko.aura.startup.StartupGate.holding) delay(1_400L)
                while (!com.ikko.aura.startup.StartupGate.holding &&
                    android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 700L
                ) {
                    delay(200L)
                }
            }
            val snap = poolsCache.read()
            albumRefs.seed(snap.albumRefs)
            opened.addAll(snap.openedKeys)
            if (snap.chartAlbums.isNotEmpty()) chartAlbums.value = snap.chartAlbums
            if (snap.chosenAlbums.isNotEmpty()) chosenAlbums.value = snap.chosenAlbums
            if (snap.externalTags.isNotEmpty()) externalTags.value = snap.externalTags

            kotlinx.coroutines.withTimeoutOrNull(if (hasSnapshot) 4_000L else 1_200L) {
                kotlinx.coroutines.coroutineScope {
                    launch { repository.refresh() }
                    val scanJob = async {
                        runCatching { repository.awaitScannedTracks() }.getOrDefault(emptyList())
                    }
                    val keptJob = async { runCatching { ytmLibrary.observeKept().first() }.getOrDefault(emptyList()) }
                    val doneJob = async { runCatching { ytmLibrary.observeDoneKeys().first() }.getOrDefault(emptyList()) }
                    val playlistsJob = async { runCatching { playlistRepository.isLoaded.first { it } } }
                    val recoJob = async { runCatching { recommendations.items.first() }.getOrDefault(emptyMap()) }
                    val tagsJob = async {
                        if (snap.externalTags.isNotEmpty()) emptyMap()
                        else runCatching { enricher.cachedTagsSnapshot() }.getOrDefault(emptyMap())
                    }
                    val chartsJob = async {
                        if (snap.chartAlbums.size >= CHART_GENRES.size) snap.chartAlbums
                        else CHART_GENRES.mapNotNull { id ->
                            val list = snap.chartAlbums[id]?.takeIf { it.isNotEmpty() } ?: deezer.cachedChartAlbums(id)
                            if (list.isNotEmpty()) id to list else null
                        }.toMap()
                    }
                    val artistsMetaJob = async {
                        if (snap.tasteTags.isNotEmpty() && snap.chosenAlbums.isNotEmpty()) emptyList()
                        else runCatching { smartDao.allArtists() }.getOrDefault(emptyList())
                    }
                    val knownStreamsJob = async { runCatching { ytmLibrary.known() }.getOrDefault(emptyList()).associateBy { it.id } }
                    val listensJob = async {
                        runCatching { recommendations.listensSince(System.currentTimeMillis() - 365L * MILLIS_PER_DAY) }
                            .getOrDefault(emptyList())
                            .map { com.ikko.aura.data.home.ListenRow(it.trackId, it.title, it.artist, it.album, it.year, it.outcome, it.endedAtMs, it.origin) }
                    }
                    val genresJob = async {
                        if (recommendations.consent.first()) emptyMap() else { scanJob.await(); localGenres.byTrackId() }
                    }
                    val autoIdsJob = async {
                        CARDS.mapNotNull { spec ->
                            runCatching { playlistRepository.autoPlaylistId(spec.id) }.getOrNull()?.let { spec.id to it }
                        }.toMap()
                    }
                    val chosenPoolJob = async {
                        if (snap.chosenAlbums.isNotEmpty()) snap.chosenAlbums
                        else {
                            val picked = runCatching { recommendations.pickedArtists.first() + recommendations.seedArtists.first() }.getOrDefault(emptyList())
                            val meta = artistsMetaJob.await()
                            val topPlayed = meta.filter { !it.isBlocked && it.affinityScore > 0.0 }
                                .sortedByDescending { it.affinityScore }.take(PLAYED_ARTISTS_ASKED).map { it.name }
                            val names = (picked + topPlayed).filter { it.isNotBlank() }
                                .distinctBy { com.ikko.aura.reco.ArtistNames.primaryKey(it) }.take(CHOSEN_ARTISTS_ASKED)
                            names.flatMap { name ->
                                val profile = runCatching { artistAuthority.cachedDeezerArtist(com.ikko.aura.reco.ArtistNames.askName(name)) }.getOrNull()
                                profile?.let { deezer.cachedArtistAlbumsWithCovers(it.id, it.name) }.orEmpty()
                            }.distinctBy { "${it.id}:${it.title}:${it.artist}" }
                        }
                    }

                    scanJob.await()
                    keptJob.await()
                    doneJob.await()
                    playlistsJob.await()
                    recoJob.await()

                    val extraTags = tagsJob.await()
                    if (extraTags.isNotEmpty()) {
                        val mergedTags = HashMap(snap.externalTags)
                        for ((k, v) in extraTags) {
                            if (v.isNotEmpty()) mergedTags[k] = (mergedTags[k].orEmpty() + v)
                        }
                        externalTags.value = mergedTags
                    }

                    val mergedCharts = chartsJob.await()
                    if (mergedCharts.isNotEmpty()) chartAlbums.update { it + mergedCharts }

                    val mergedChosen = chosenPoolJob.await()
                    if (mergedChosen.isNotEmpty()) chosenAlbums.value = mergedChosen

                    val tasteTags = if (snap.tasteTags.isNotEmpty()) {
                        snap.tasteTags
                    } else {
                        val map = HashMap<String, Double>()
                        for (meta in artistsMetaJob.await()) {
                            if (meta.affinityScore <= 0.0 || meta.isBlocked) continue
                            val arr = runCatching { org.json.JSONArray(meta.genresJson) }.getOrNull() ?: continue
                            for (i in 0 until arr.length()) map.merge(arr.getString(i).lowercase(), meta.affinityScore, Double::plus)
                        }
                        map
                    }

                    val knownStreams = knownStreamsJob.await()
                    val listenRows = listensJob.await()
                    val autoIds = autoIdsJob.await()
                    val genres = genresJob.await()
                    auxData.update { cur ->
                        cur.copy(
                            knownStreams = knownStreams,
                            listenRows = listenRows,
                            tasteTags = tasteTags,
                            genres = genres,
                            autoPlaylistIds = cur.autoPlaylistIds + autoIds,
                            slowBpms = snap.slowBpms,
                            relatedArtistKeys = cur.relatedArtistKeys + snap.relatedArtistKeys,
                        )
                    }
                }
            }
            sectionsSettled.value = true
            startupReady.value = true
            // L'Accueil chargé : un des deux signaux qui lèvent l'écran de lancement (voir StartupGate).
            launch {
                uiState.first { it.loaded }
                // Its rows are on the screen a few frames after they are known, and only then does the page ask for their covers (see HomeScreen).
                kotlinx.coroutines.delay(ROWS_SEEN_MS)
                com.ikko.aura.startup.StartupGate.homeLoaded = true
            }

            // The streamed songs played last, read by their ids each time that list changes, for the recents.
            launch {
                recentlyPlayedTracker.recentTrackIds.coalesced(RECENTS_GAP_MS).collectLatest { ids ->
                    val streamed = ids.filter(YtmLibrary::isStreamedId)
                    val map = runCatching { ytmLibrary.tracksOf(streamed) }.getOrDefault(emptyList()).associateBy { it.id }
                    auxData.update { it.copy(recentStreams = map) }
                }
            }
            // Keep knownStreams live in the background as new streamed songs are played.
            launch {
                ytmLibrary.observeKnown().collect { list ->
                    val map = list.associateBy { it.id }
                    auxData.update { it.copy(knownStreams = map) }
                }
            }
            // Refresh tasteTags and slowBpms in the background after initial startup settles (Phase 2).
            launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
                com.ikko.aura.startup.FirstFrame.await()
                kotlinx.coroutines.delay(com.ikko.aura.startup.StartupBackground.LOCAL_REFRESH_DELAY_MS)
                val tasteTags = HashMap<String, Double>()
                for (meta in runCatching { smartDao.allArtists() }.getOrDefault(emptyList())) {
                    if (meta.affinityScore <= 0.0 || meta.isBlocked) continue
                    val arr = runCatching { org.json.JSONArray(meta.genresJson) }.getOrNull() ?: continue
                    for (i in 0 until arr.length()) tasteTags.merge(arr.getString(i).lowercase(), meta.affinityScore, Double::plus)
                }
                val localTrackIds = repository.tracks.value.filter { !YtmLibrary.isStreamed(it) }.map { it.id }
                val sound = runCatching { acoustics.of(localTrackIds) }.getOrDefault(emptyMap())
                    .mapNotNull { (k, v) -> v.bpm.takeIf { it > 0.0 }?.let { k to it } }.toMap()
                auxData.update { it.copy(tasteTags = tasteTags, slowBpms = sound) }
                persistPools()
            }
        }

        // Background network enrichment: staggered onto low-priority background threads (Phase 3)
        // so Deezer charts + 180 artist fetches never saturate CPU/GC during the first seconds after launch.
        viewModelScope.launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
            com.ikko.aura.startup.FirstFrame.await()
            startupReady.first { it }
            kotlinx.coroutines.delay(com.ikko.aura.startup.StartupBackground.NETWORK_POOLS_DELAY_MS)
            // Off, Home is made of the library alone: nothing of this is asked for, until they are turned on.
            recommendations.consent.first { it }
            val gate = kotlinx.coroutines.sync.Semaphore(2)
            val fetched = kotlinx.coroutines.coroutineScope {
                CHART_GENRES.map { id ->
                    async {
                        gate.withPermit {
                            id to runCatchingCancellable { deezer.chartAlbums(id) }.getOrDefault(emptyList())
                        }
                    }
                }.awaitAll()
            }.filter { it.second.isNotEmpty() }.toMap()
            if (fetched.isNotEmpty()) {
                chartAlbums.update { it + fetched }
            }
            chartsDone.value = true
            persistPools()
        }
        recommendations.pinChosenArtists()
        viewModelScope.launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
            com.ikko.aura.startup.FirstFrame.await()
            startupReady.first { it }
            kotlinx.coroutines.delay(com.ikko.aura.startup.StartupBackground.NETWORK_POOLS_DELAY_MS + 1_500L)
            recommendations.consent.first { it }
            val names = (recommendations.pickedArtists.first() + recommendations.seedArtists.first())
                .filter { it.isNotBlank() }.distinctBy { com.ikko.aura.reco.ArtistNames.primaryKey(it) }.take(CHOSEN_ARTISTS_ASKED)
            val gate = kotlinx.coroutines.sync.Semaphore(2)
            val found = java.util.Collections.synchronizedList(ArrayList<com.ikko.aura.data.deezer.DeezerArtistProfile>())
            val batchAlbums = kotlinx.coroutines.coroutineScope {
                names.map { name ->
                    async {
                        gate.withPermit {
                            val profile = runCatching { artistAuthority.deezerArtist(com.ikko.aura.reco.ArtistNames.askName(name)) }.getOrNull()
                            profile?.let { found += it }
                            profile?.let { runCatching { deezer.artistAlbumsWithCovers(it.id, it.name) }.getOrDefault(emptyList()) }.orEmpty()
                        }
                    }
                }.awaitAll().flatten()
            }
            if (batchAlbums.isNotEmpty()) {
                chosenAlbums.update { cur -> (cur + batchAlbums).distinctBy { "${it.id}:${it.title}:${it.artist}" } }
            }
            chosenDone.value = true
            persistPools()
            runCatching { growStock(names, found.toList(), gate) }
            persistPools()
        }
    }

    private fun persistPools() {
        poolsCache.write(
            chartAlbums = chartAlbums.value,
            chosenAlbums = chosenAlbums.value,
            externalTags = externalTags.value,
            resolverRefs = albumRefs.snapshot(),
            tasteTags = auxData.value.tasteTags,
            slowBpms = auxData.value.slowBpms,
            relatedArtistKeys = auxData.value.relatedArtistKeys,
        )
    }

    /**
     * More albums for Home, once the first have come in: the artists the listener really plays (the engine's affinity, beyond the ones they
     * chose), then the artists Deezer lists as close to the ones they like most, with their albums. A few artists at a time and published by
     * batch, so Home is not drawn again for every one of them. Nothing here is blocked, refused or owned: that is set aside where the albums are used.
     */
    private suspend fun growStock(
        asked: List<String>,
        chosen: List<com.ikko.aura.data.deezer.DeezerArtistProfile>,
        gate: kotlinx.coroutines.sync.Semaphore,
    ) {
        val seed = rotationSeed.value
        val blocked = recommendations.blockedArtists.first().mapTo(HashSet()) { it.key }
        val done = asked.mapTo(HashSet()) { com.ikko.aura.reco.ArtistNames.primaryKey(it) }
        val allMeta = runCatching { smartDao.allArtists() }.getOrDefault(emptyList())
            .filter { !it.isBlocked && it.affinityScore > 0.0 && it.artistKey !in blocked }
            .sortedByDescending { it.affinityScore }
        val primaryTagOf = HashMap<String, String>()
        val tagSetOf = HashMap<String, Set<String>>()
        for (m in allMeta) {
            val arr = runCatching { org.json.JSONArray(m.genresJson) }.getOrNull() ?: continue
            val tags = LinkedHashSet<String>()
            for (i in 0 until arr.length()) arr.optString(i).trim().lowercase().takeIf { it.isNotEmpty() }?.let { tags += it }
            if (tags.isNotEmpty()) {
                tagSetOf[m.artistKey] = tags
                primaryTagOf[m.artistKey] = tags.first()
            }
        }
        val allPlayed = allMeta.filter { it.artistKey !in done }
        // Guarantee at least one played artist per distinct tag/scene before rotating the rest of the played pool.
        val tagDiverse = ArrayList<com.ikko.aura.reco.ArtistMetaEntity>()
        val seenPrimaryTags = HashSet<String>()
        for (m in allPlayed) {
            val tag = primaryTagOf[m.artistKey] ?: continue
            if (seenPrimaryTags.add(tag)) tagDiverse += m
            if (tagDiverse.size >= PLAYED_DIVERSE_CAP) break
        }
        val diverseKeys = tagDiverse.mapTo(HashSet()) { it.artistKey }
        val played = (
            allPlayed.take(PLAYED_ANCHORS) +
                tagDiverse +
                allPlayed.drop(PLAYED_ANCHORS).filter { it.artistKey !in diverseKeys }
                    .sortedBy { ((it.artistKey.hashCode().toLong() * 2_654_435_761L) xor seed).hashCode() }
            ).distinctBy { it.artistKey }.take(PLAYED_ARTISTS_ASKED)
        val playedProfiles = java.util.Collections.synchronizedList(ArrayList<com.ikko.aura.data.deezer.DeezerArtistProfile>())
        played.chunked(STOCK_BATCH).forEach { batch ->
            if (rowsSettled()) com.ikko.aura.startup.Calm.await()
            val albums = kotlinx.coroutines.coroutineScope {
                batch.map { meta ->
                    async {
                        gate.withPermit {
                            val profile = runCatching { artistAuthority.deezerArtist(com.ikko.aura.reco.ArtistNames.askName(meta.name)) }.getOrNull()
                            profile?.let { playedProfiles += it }
                            profile?.let { runCatching { deezer.artistAlbumsWithCovers(it.id, it.name) }.getOrDefault(emptyList()) }.orEmpty()
                        }
                    }
                }.awaitAll().flatten()
            }
            if (albums.isNotEmpty()) chosenAlbums.update { cur -> (albums + cur).distinctBy { "${it.id}:${it.title}:${it.artist}" }.take(MAX_CHOSEN_ALBUMS) }
            fetchTags(batch.map { it.name })
        }
        // Ensure related-artist expansion covers every distinct scene/style the listener likes, plus rotated seeds.
        val allProfiles = (chosen + playedProfiles).distinctBy { it.id }
        val sceneCoveredSeeds = ArrayList<com.ikko.aura.data.deezer.DeezerArtistProfile>()
        val coveredTags = HashSet<String>()
        for (p in allProfiles.sortedBy { ((it.id * 2_654_435_761L) xor seed).hashCode() }) {
            val pKey = com.ikko.aura.reco.ArtistNames.primaryKey(p.name)
            val tags = externalTags.value[pKey].orEmpty() + tagSetOf[pKey].orEmpty()
            val primary = tags.firstOrNull { !com.ikko.aura.reco.GenreNormalizer.isGeneric(it) } ?: continue
            if (coveredTags.add(primary)) sceneCoveredSeeds += p
            if (sceneCoveredSeeds.size >= RELATED_DIVERSE_CAP) break
        }
        val seeds = (
            allProfiles.take(RELATED_ANCHORS) +
                sceneCoveredSeeds +
                allProfiles.drop(RELATED_ANCHORS).sortedBy { ((it.id * 2_654_435_761L) xor seed).hashCode() }
            ).distinctBy { it.id }.take(RELATED_FROM)
        val known = (done + allPlayed.map { it.artistKey } + blocked).toHashSet()
        val related = kotlinx.coroutines.coroutineScope {
            seeds.map { s ->
                async {
                    gate.withPermit {
                        runCatchingCancellable { deezer.getRelatedArtists(s.id, RELATED_PER_ARTIST) }.getOrDefault(emptyList())
                    }
                }
            }.awaitAll().flatten()
        }
            .distinctBy { it.id }
            .filter {
                it.nbFan >= MIN_RELATED_FANS &&
                    !com.ikko.aura.reco.Eligibility.isJunkArtist(it.name) &&
                    com.ikko.aura.reco.ArtistNames.primaryKey(it.name).let { k -> k.isNotEmpty() && k !in known }
            }
            .sortedBy { ((it.id * 2_654_435_761L) xor seed).hashCode() }
            .take(RELATED_ARTISTS_ASKED)
        if (related.isNotEmpty()) {
            val relKeys = related.mapTo(HashSet()) { com.ikko.aura.reco.ArtistNames.primaryKey(it.name) }
            auxData.update { it.copy(relatedArtistKeys = it.relatedArtistKeys + relKeys) }
        }
        related.chunked(STOCK_BATCH).forEach { batch ->
            if (rowsSettled()) com.ikko.aura.startup.Calm.await()
            val albums = kotlinx.coroutines.coroutineScope {
                batch.map { p -> async { gate.withPermit { runCatching { deezer.artistAlbumsWithCovers(p.id, p.name, limit = RELATED_ALBUMS) }.getOrDefault(emptyList()) } } }.awaitAll().flatten()
            }
            if (albums.isNotEmpty()) chosenAlbums.update { cur -> (albums + cur).distinctBy { "${it.id}:${it.title}:${it.artist}" }.take(MAX_CHOSEN_ALBUMS) }
            fetchTags(batch.map { it.name })
        }
        // The artists of the genres' charts: they fill a row of a style, so each is placed by its own tags first.
        fetchTags(chartAlbums.value.values.flatten().map { it.artist })
    }

    /** Whether Home holds its rows: what comes in after is for the next time, and can wait. */
    private fun rowsSettled(): Boolean = sectionsHeld.value != null

    /** An explicit refresh: another set of rows. */
    fun reshuffleSections() {
        rotationCache.clear()
        sectionsHeld.value = null
        rotationSeed.value = kotlin.random.Random.nextLong()
        refreshCarousels()
        freezeSectionsWhenReady()
    }

    /**
     * Fetches, a few at a time, the tags of artists whose albums Home may offer and whose tags are not known yet: without them an album cannot be
     * placed in a row of a style (and is left out of it, rather than put where it does not belong).
     */
    private suspend fun fetchTags(names: Collection<String>) {
        if (rowsSettled()) com.ikko.aura.startup.Calm.await()
        val missing = names.filter { it.isNotBlank() }.distinctBy { com.ikko.aura.reco.ArtistNames.key(it) }
            .filter { externalTags.value[com.ikko.aura.reco.ArtistNames.key(it)].isNullOrEmpty() }
            .take(TAGS_PER_ROUND)
        if (missing.isEmpty()) return
        val gate = kotlinx.coroutines.sync.Semaphore(8)
        kotlinx.coroutines.coroutineScope {
            missing.chunked(20).forEach { batch ->
                val found = batch.map { n -> async { gate.withPermit { com.ikko.aura.reco.ArtistNames.key(n) to runCatching { enricher.tagsOf(n) }.getOrDefault(emptySet()) } } }
                    .awaitAll().filter { it.second.isNotEmpty() }
                if (found.isNotEmpty()) externalTags.update { it + found }
            }
        }
    }

    private fun startTagEnrichment() {
        viewModelScope.launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
            com.ikko.aura.startup.FirstFrame.await()
            startupReady.first { it }
            kotlinx.coroutines.delay(com.ikko.aura.startup.StartupBackground.BACKLOG_DELAY_MS)
            // What Last.fm says of the library's artists is fetched in the background after startup settles.
            enricher.enrichLibrary()
            recommendations.items.collect { items ->
                val gate = kotlinx.coroutines.sync.Semaphore(3)
                val chosenNames = (recommendations.pickedArtists.first() + recommendations.seedArtists.first()).map { com.ikko.aura.reco.ArtistNames.askName(it) }
                val missing = (chosenNames + items.values.flatten().map { com.ikko.aura.reco.ArtistNames.primary(it.artist) })
                    .filter { it.isNotBlank() }.distinctBy { com.ikko.aura.reco.ArtistNames.key(it) }
                    .filter { com.ikko.aura.reco.ArtistNames.key(it) !in externalTags.value || externalTags.value[com.ikko.aura.reco.ArtistNames.key(it)].isNullOrEmpty() }
                    .take(220)
                kotlinx.coroutines.coroutineScope {
                    missing.chunked(20).forEach { batch ->
                        val found = batch.map { n -> async { gate.withPermit { com.ikko.aura.reco.ArtistNames.key(n) to runCatching { enricher.tagsOf(n) }.getOrDefault(emptySet()) } } }
                            .awaitAll().filter { it.second.isNotEmpty() }
                        if (found.isNotEmpty()) externalTags.update { it + found }
                    }
                }
                tagsDone.value = true
                persistPools()
            }
        }
    }

    /** The page reference of a Home album (see [com.ikko.aura.source.HomeAlbumFinder]). */
    suspend fun albumRefOf(item: com.ikko.aura.data.home.SectionAlbum): String? {
        ytmClient.rememberAlbumName(item.ref, item.title, item.artist)
        return albumFinder.refOf(item)
    }

    suspend fun prepareAlbum(ref: String): Boolean {
        if (ref.contains(':')) return true
        // One read at a time for a page, whoever asks (the finger going down on it, then the tap): the second asks wait for the first.
        val job = preparing.getOrPut(ref) {
            viewModelScope.async(Dispatchers.IO) {
                runCatching { ytmClient.album(ref).songs.isNotEmpty() }.getOrDefault(false) ||
                    runCatching { ytmLibrary.downloadedOfAlbum(ref).isNotEmpty() }.getOrDefault(false)
            }.also { d -> d.invokeOnCompletion { preparing.remove(ref) } }
        }
        return job.await()
    }

    /** A tile whose page was not found when tapped: it goes from Home at once, and the next of its row's reserve takes its place. */
    private fun markUnopenable(item: com.ikko.aura.data.home.SectionAlbum) {
        unopenable += item.sameAs
        dropShownBatch(setOf(item.sameAs))
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<ForYouUiState> = run {
        var cachedLibraryIndex: LibraryIndex? = null
        var lastLang: Boolean? = null
        startupReady.flatMapLatest { ready ->
            if (!ready) return@flatMapLatest flowOf(ForYouUiState(loaded = false))
            combine(
                repository.tracks,
                repository.albums,
                // At most once a second while the songs change (a few a second when skipping): the whole Home is arranged anew at each of these, and that
                // took a third of the processor, on the very threads the screen needs.
                // Not before the albums played before this launch are read back: an empty list there made the recents from the last songs alone.
                recentlyPlayedTracker.seededAlbumIds.coalesced(RECENTS_GAP_MS),
                favoritesStore.favoriteAlbumIds,
                recentlyPlayedTracker.playCounts.coalesced(RECENTS_GAP_MS),
                recentlyPlayedTracker.recentTrackIds.coalesced(RECENTS_GAP_MS),
                ytmLibrary.observeDoneKeys(),
                ytmLibrary.observeKept(),
                playlistRepository.playlists,
                settingsStore.homeCardOrder,
                settingsStore.homeCardHidden,
                recommendations.items,
                recommendations.consent,
                recommendations.status,
                rotationSeed,
                // The stock its rows are drawn from grows by itself for a while after a launch: once the rows are settled, taken when nothing moves.
                externalTags.whenCalm(STOCK_GAP_MS, ::rowsSettled),
                chartAlbums.whenCalm(STOCK_GAP_MS, ::rowsSettled),
                recommendations.blockedArtists,
                recommendations.refusedAlbumKeys,
                recommendations.pickedArtists,
                recommendations.seedArtists,
                chosenAlbums.whenCalm(STOCK_GAP_MS, ::rowsSettled),
                startupReady,
                auxData,
                AppLocale.isEnglishFlow,
            ) { values ->
                val isReady = values[22] as Boolean
                if (!isReady) return@combine ForYouUiState(loaded = false)
                val isEnglish = values[24] as Boolean
                val langChanged = lastLang != null && lastLang != isEnglish
                lastLang = isEnglish

            @Suppress("UNCHECKED_CAST") val tracks = values[0] as List<Track>
            @Suppress("UNCHECKED_CAST") val albums = values[1] as List<Album>
            @Suppress("UNCHECKED_CAST") val recentAlbumIds = values[2] as List<Long>
            @Suppress("UNCHECKED_CAST") val favoriteIds = values[3] as Set<Long>
            @Suppress("UNCHECKED_CAST") val plays = values[4] as List<AlbumPlayEntity>
            @Suppress("UNCHECKED_CAST") val recentTrackIds = values[5] as List<String>
            @Suppress("UNCHECKED_CAST") val ytmDownloads = values[6] as List<String>
            @Suppress("UNCHECKED_CAST") val kept = values[7] as List<Track>
            @Suppress("UNCHECKED_CAST") val playlists = values[8] as List<PlaylistSummary>
            @Suppress("UNCHECKED_CAST") val order = values[9] as List<String>
            @Suppress("UNCHECKED_CAST") val hidden = values[10] as Set<String>
            @Suppress("UNCHECKED_CAST") val recoItems = values[11] as Map<String, List<com.ikko.aura.reco.RecoItem>>
            val recoConsent = values[12] as Boolean
            @Suppress("UNCHECKED_CAST") val recoStatus = values[13] as Map<String, com.ikko.aura.reco.RecoStatus>
            val seed = values[14] as Long
            @Suppress("UNCHECKED_CAST") val sourceTags = values[15] as Map<String, Set<String>>
            @Suppress("UNCHECKED_CAST") val charts = values[16] as Map<Int, List<com.ikko.aura.data.deezer.DeezerChartAlbum>>
            @Suppress("UNCHECKED_CAST") val blockedNow = values[17] as List<com.ikko.aura.reco.BlockedArtist>
            @Suppress("UNCHECKED_CAST") val refusedAlbums = values[18] as Set<String>
            @Suppress("UNCHECKED_CAST") val pickedArtists = values[19] as List<String>
            @Suppress("UNCHECKED_CAST") val seedArtists = values[20] as List<String>
            val chosenArtists = if (seedArtists.isEmpty()) pickedArtists else if (pickedArtists.isEmpty()) seedArtists else pickedArtists + seedArtists
            @Suppress("UNCHECKED_CAST") val chosenPool = values[21] as List<com.ikko.aura.data.deezer.DeezerChartAlbum>
            val aux = values[23] as AuxHomeData

            // Streamed songs count only as kept ones (not everything ever played from a source), and only the downloaded among
            // them: one whose download was deleted is not a file any more, and its album used to linger in the recents.
            val prevIndex = cachedLibraryIndex
            val index = if (
                prevIndex != null &&
                prevIndex.tracks === tracks &&
                prevIndex.albums === albums &&
                prevIndex.ytmDownloads === ytmDownloads &&
                prevIndex.kept === kept
            ) {
                prevIndex
            } else {
                val downloadedKeys = ytmDownloads.toHashSet()
                val keptDownloaded = kept.filter { it.id in downloadedKeys }
                val builtAllTracks = (tracks + keptDownloaded).distinctBy { it.id }
                val builtAllAlbums = (albums + YtmLibrary.albumsOf(keptDownloaded)).distinctBy { it.id }
                val builtById = builtAllTracks.associateBy { it.id }
                val builtKeptById = kept.associateBy { it.id }
                val builtAllAndKeptById = HashMap<String, Track>(builtById.size + builtKeptById.size).apply {
                    putAll(builtById)
                    putAll(builtKeptById)
                }
                LibraryIndex(
                    tracks = tracks,
                    albums = albums,
                    ytmDownloads = ytmDownloads,
                    kept = kept,
                    allTracks = builtAllTracks,
                    allAlbums = builtAllAlbums,
                    byId = builtById,
                    keptById = builtKeptById,
                    tracksByAlbum = builtAllTracks.groupBy { it.albumId },
                    albumsById = builtAllAlbums.associateBy { it.id },
                    allTracksAndKeptById = builtAllAndKeptById,
                ).also { cachedLibraryIndex = it }
            }
            val allTracks = index.allTracks
            val allAlbums = index.allAlbums
            val byId = index.byId
            val keptById = index.keptById
            val albumsById = index.albumsById
            val data = HomeSourceData(
                allTracks = allTracks,
                tracksByAlbum = index.tracksByAlbum,
                albums = allAlbums,
                favoriteAlbums = allAlbums.filter { it.id in favoriteIds },
                recentTracks = recentTrackIds.mapNotNull { byId[it] },
                recentAlbumIds = recentAlbumIds.toSet(),
                albumPlays = plays.associate { it.albumId to it.playCount },
                playlists = playlists,
                day = System.currentTimeMillis() / MILLIS_PER_DAY,
                bpm = aux.slowBpms,
            )
        val ranked = CARDS.sortedBy { spec -> order.indexOf(spec.id).let { if (it < 0) Int.MAX_VALUE else it } }
        val snapCardsById = snapshotUiState.value?.cards.orEmpty().associateBy { it.id }
        val built = ranked.mapNotNull { spec ->
                val snapUris = snapCardsById[spec.id]?.content?.artwork?.mapNotNull { it.uri?.toString() }.orEmpty()
                // "Tes préférés": the songs the listener hearted, in the playlist they live in (which the card opens).
                if (spec.id == "fav") {
                    val liked = playlists.firstOrNull { it.isFavorites }?.trackIds.orEmpty()
                        .mapNotNull { byId[it] ?: keptById[it] ?: aux.knownStreams[it] }
                    if (liked.isEmpty()) return@mapNotNull null
                    val favTracks = liked.take(MIX_SIZE)
                    return@mapNotNull ForYouCard(
                        spec.id, spec.ambience, spec.heading, spec.kicker, artistsOf(liked),
                        WidgetContent(
                            title = spec.heading, subtitle = null,
                            artwork = pickMixCovers(spec.id, favTracks, snapUris),
                            tracks = favTracks, hue = 0f,
                            openRoute = AuraDestination.PlaylistPattern.route(com.ikko.aura.data.playlist.FAVORITES_PLAYLIST_ID.toString()),
                        ),
                    )
                }
                // The recommended playlists: what the engine made from external sources, when the listener agreed
                // to it and there is something; the selection from the library (below) otherwise.
                val generated = if (recoConsent && com.ikko.aura.reco.RecoKind.ofKey(spec.id) != null) recoItems[spec.id].orEmpty() else emptyList()
                if (generated.isNotEmpty()) {
                    val tracks = generated.map { with(com.ikko.aura.reco.RecoItemTracks) { it.toTrack() } }.take(MIX_SIZE)
                    val playlistId = aux.autoPlaylistIds[spec.id]
                    val existingCount = playlistId?.let { id -> playlists.firstOrNull { it.id == id }?.trackCount } ?: 0
                    if (playlistId == null || existingCount == 0) {
                        viewModelScope.launch(Dispatchers.IO) {
                            val id = runCatching {
                                playlistRepository.replaceAutoPlaylist(spec.id, spec.dbName, tracks, System.currentTimeMillis())
                            }.getOrNull()
                            if (id != null) {
                                auxData.update { cur ->
                                    if (cur.autoPlaylistIds[spec.id] == id) cur
                                    else cur.copy(autoPlaylistIds = cur.autoPlaylistIds + (spec.id to id))
                                }
                            }
                        }
                    }
                    val updatedAt = recoStatus[spec.id]?.generatedAtMs ?: 0L
                    val kicker = if (updatedAt > 0) {
                        val date = java.time.Instant.ofEpochMilli(updatedAt)
                            .atZone(java.time.ZoneId.systemDefault())
                            .format(
                                java.time.format.DateTimeFormatter.ofPattern(
                                    if (isEnglish) "MMM d" else "d MMM",
                                    if (isEnglish) java.util.Locale.US else java.util.Locale.FRENCH,
                                ),
                            )
                        if (isEnglish) "Updated $date" else "Mis à jour le $date"
                    } else spec.kicker
                    return@mapNotNull ForYouCard(
                        spec.id, spec.ambience, spec.heading, kicker, artistsOf(tracks),
                        WidgetContent(
                            title = spec.heading, subtitle = null,
                            artwork = pickMixCovers(spec.id, tracks, snapUris),
                            tracks = tracks.take(MIX_SIZE), hue = 0f,
                            openRoute = playlistId?.let { AuraDestination.PlaylistPattern.route(it.toString()) },
                        ),
                    )
                }
                // What the card says it is, and nothing else: a short list is left short rather than filled with songs drawn at random,
                // which made "Nuit" or "Les plus écoutés" anything at all.
                var content = if (spec.pick != null) {
                    val picked = spec.pick.invoke(data).take(MIX_SIZE)
                    WidgetContent(title = spec.heading, subtitle = null, artwork = emptyList(), tracks = picked, hue = 0f)
                } else {
                    val resolved = HomeWidgetResolver.resolve(HomeWidget(spec.id, spec.kind!!), data)
                    resolved.copy(tracks = resolved.tracks.take(MIX_SIZE))
                }
                if ((spec.weekly || spec.id == "daily") && !content.isEmpty) {
                    val existingId = aux.autoPlaylistIds[spec.id]
                    val existing = existingId?.let { id -> playlists.firstOrNull { it.id == id } }
                    val fresh = content.tracks
                    if (existing != null && existing.trackCount > 0) {
                        val saved = existing.trackIds.mapNotNull { byId[it] ?: keptById[it] ?: aux.knownStreams[it] }
                        content = content.copy(
                            tracks = saved.ifEmpty { fresh }.take(MIX_SIZE),
                            openRoute = AuraDestination.PlaylistPattern.route(existing.id.toString()),
                        )
                    } else if (existingId != null) {
                        content = content.copy(openRoute = AuraDestination.PlaylistPattern.route(existingId.toString()))
                    }
                    val recoOwned = recoConsent && com.ikko.aura.reco.RecoKind.ofKey(spec.id) != null
                    if (!recoOwned || existing == null) {
                        keepAutoPlaylist(spec.id, spec.dbName, fresh, if (spec.id == "daily") MILLIS_PER_DAY else 7L * MILLIS_PER_DAY, data.day)
                    }
                }
                if (content.isEmpty) null else {
                    val finalContent = content.copy(artwork = pickMixCovers(spec.id, content.tracks, snapUris))
                    ForYouCard(spec.id, spec.ambience, spec.heading, spec.kicker, artistsOf(finalContent.tracks), finalContent)
                }
        }
        // A song streamed and not kept is in none of the library's albums: its album is made from the song itself (as the library makes a
        // kept one's), so what was just listened to is in the recents whatever its source. Without it the row only had downloaded albums.
        val recentSongs = recentTrackIds.mapNotNull { byId[it] ?: keptById[it] ?: aux.recentStreams[it] ?: aux.knownStreams[it] }
        val streamedRecentAlbums = recentSongs
            .filter { it.albumId !in albumsById && it.remoteAlbumId != null }
            .groupBy { it.albumId }
            .mapValues { (id, songs) -> YtmLibrary.albumsOf(songs).first().copy(id = id) }
        val albumOf = { id: Long -> albumsById[id] ?: streamedRecentAlbums[id] }
        val recentAlbums = recentAlbumIds.mapNotNull(albumOf).oneOfEach().take(MAX_RECENT)
        val recentsResolved = recentAlbumIds.all { id -> albumOf(id) != null || index.tracksByAlbum[id].isNullOrEmpty() }
        val resumeAlbums = (recentAlbums + recentSongs.mapNotNull { albumOf(it.albumId) })
            .oneOfEach()
            .ifEmpty { allAlbums }
            .take(MAX_RECENT)

        val favTrackAlbumIds = playlists.firstOrNull { it.isFavorites }?.trackIds.orEmpty().mapNotNull { byId[it]?.albumId }
        val topPlayedAlbumIds = plays.sortedByDescending { it.playCount }.map { it.albumId }
        val favoriteAlbums = (
            allAlbums.filter { it.id in favoriteIds } +
                favTrackAlbumIds.mapNotNull { albumsById[it] } +
                topPlayedAlbumIds.mapNotNull { albumsById[it] }
            )
            .distinctBy { it.id }
            .ifEmpty { allAlbums }
            .take(MAX_RECENT)

        val newAlbums = com.ikko.aura.data.home.HomeSelectionHelpers.selectNewAlbums(
            allTracks = allTracks,
            albumsById = albumsById,
            allAlbums = allAlbums,
            day = data.day,
            limit = MAX_RECENT,
        )

        val discoveryAlbums = (
            HomeWidgetResolver.resolve(HomeWidget("disc", WidgetKind.REDISCOVER), data).tracks
                .mapNotNull { albumsById[it.albumId] } +
                allAlbums.filter { it.id !in data.recentAlbumIds }
                    .sortedBy { HomeWidgetRules.dailyRank(it.id.toString(), data.day) }
            )
            .distinctBy { it.id }
            .ifEmpty { allAlbums }
            .take(MAX_RECENT)

        val autoIds = aux.autoPlaylistIds.values.toSet()
        val autoHeadings = CARDS.flatMap { it.allHeadings }.toSet() + setOf(
            "Découverte", "Discovery Mix",
            "Favoris", "Favorites",
            "Tes préférés", "Your Top Songs",
            "Dans ton style", "Your Sound",
            "Mix du jour", "Daily Mix",
            "Ça bouge !", "Upbeat Mix",
            "Chill", "Chill Mix",
            "Nuit", "Late Night",
            "Nouveautés", "New Releases",
        )
        val allTracksAndKeptById = index.allTracksAndKeptById
        val userPlaylists = playlists
            .filter { !it.isFavorites && it.id !in autoIds && it.name !in autoHeadings }
            .map { p ->
                UserPlaylistCard(
                    id = p.id,
                    name = localizedPlaylistName(p.id, p.name),
                    trackCount = p.trackCount,
                    artworkUris = p.trackIds.mapNotNull { (allTracksAndKeptById[it] ?: aux.knownStreams[it])?.artworkUri }.distinct().take(4),
                )
            }

        val favTracks = playlists.firstOrNull { it.isFavorites }?.trackIds.orEmpty().mapNotNull { byId[it] ?: keptById[it] ?: aux.knownStreams[it] }
        val topTracks = HomeWidgetResolver.resolve(HomeWidget("top", WidgetKind.TOP_PLAYED), data).tracks
        val quickTracks = com.ikko.aura.data.home.HomeSelectionHelpers.selectQuickTracks(
            recentTracks = data.recentTracks,
            favTracks = favTracks,
            topTracks = topTracks,
            allTracks = allTracks,
            limit = MAX_RECENT,
        )

        val rotationKey = com.ikko.aura.data.home.RotationInputsKey(
            seed = seed,
            recoConsent = recoConsent,
            recoItems = recoItems,
            externalTags = sourceTags,
            chartAlbums = charts,
            blockedArtists = blockedNow,
            refusedAlbums = refusedAlbums,
            chosenArtists = chosenArtists,
            chosenPool = chosenPool,
            allAlbums = allAlbums,
            kept = kept,
            aux = aux to isEnglish,
            unopenableCount = unopenable.size,
        )
        fun ownRows(): List<com.ikko.aura.data.home.HomeSection> {
            val blockedKeys = blockedNow.mapTo(HashSet()) { it.key }
            return com.ikko.aura.data.home.LocalSections.arrange(
                com.ikko.aura.data.home.LocalShelf(
                    albums = allAlbums.filterNot { com.ikko.aura.data.home.SectionHold.gone(com.ikko.aura.data.home.SectionAlbum(it.title, it.artist, album = it), blockedKeys, refusedAlbums) },
                    tracksByAlbum = index.tracksByAlbum,
                    plays = data.albumPlays,
                    lastPlayedAt = plays.associate { it.albumId to it.lastPlayedAtMs },
                    genres = aux.genres,
                    slow = slowAlbumsFromMap(allTracks, albumsById, aux.slowBpms),
                    nowMs = System.currentTimeMillis(),
                    year = java.time.LocalDate.now().year,
                    seed = seed,
                ),
            )
        }
        val rotationResult = rotationCache.getOrCompute(
            sectionsSettled = sectionsHeld.value != null && !langChanged,
            key = rotationKey,
        ) {
            if (!recoConsent) {
                return@getOrCompute com.ikko.aura.data.home.CachedRotationResult(
                    ownRows(),
                    com.ikko.aura.data.home.RotationContext(
                        base = emptyList(), loop = emptyList(), listens = emptyList(), external = emptyList(),
                        artistTags = emptyMap(), recoItems = emptyMap(), nowMs = System.currentTimeMillis(), seed = seed,
                    ),
                )
            }
            val knownStreams = aux.knownStreams
            val listenRows = aux.listenRows
            fun unwanted(artist: String) = com.ikko.aura.data.home.HomeRotation.isUnwantedStyle(sourceTags[com.ikko.aura.reco.ArtistNames.primaryKey(artist)].orEmpty())
            fun ofCloseArtist(artist: String) = !unwanted(artist)
            val discographyOf: Map<String, Set<String>> = chosenPool
                .groupBy { com.ikko.aura.reco.ArtistNames.primaryKey(it.artist) }
                .mapValues { (_, albums) -> albums.mapTo(HashSet()) { com.ikko.aura.reco.TrackIdentity.baseKey(it.title) } }
            fun ofTheirDiscography(artist: String, album: String, title: String): Boolean {
                val titles = discographyOf[com.ikko.aura.reco.ArtistNames.primaryKey(artist)] ?: return true
                return com.ikko.aura.reco.TrackIdentity.baseKey(album) in titles || com.ikko.aura.reco.TrackIdentity.baseKey(title) in titles
            }
            val offered = if (recoConsent) {
                recoItems.mapValues { (_, list) ->
                    list.filter {
                        !com.ikko.aura.data.home.HomeSections.isExcludedAlbum(it.title) &&
                            !com.ikko.aura.data.home.HomeSections.isExcludedAlbum(it.album) &&
                            ofCloseArtist(it.artist) &&
                            (it.verified || it.reason?.code == com.ikko.aura.reco.ReasonCode.NEW_FROM_ARTIST || it.reason?.code == com.ikko.aura.reco.ReasonCode.NEW_RELEASE || ofTheirDiscography(it.artist, it.album, it.title))
                    }
                }
            } else emptyMap()
            val base = com.ikko.aura.data.home.HomeSections.build(
                items = offered, library = allAlbums, recentAlbumIds = recentAlbumIds, topPlayedAlbumIds = topPlayedAlbumIds,
                maxSections = 40,
            )
            fun place(r: com.ikko.aura.data.home.ListenRow): com.ikko.aura.data.home.SectionAlbum? {
                val track = byId[r.trackId]
                if (track != null) return albumsById[track.albumId]?.let { com.ikko.aura.data.home.SectionAlbum(it.title, it.artist, album = it) }
                val stream = knownStreams[r.trackId] ?: return null
                val ref = stream.remoteAlbumId
                fun cleanAlbum(s: String) = if (s.equals("YouTube Music", ignoreCase = true) || s.equals("JioSaavn", ignoreCase = true)) "" else s.trim()
                val realAlbumName = cleanAlbum(stream.album).ifBlank { cleanAlbum(r.album) }
                val displayAlbum = realAlbumName.ifBlank { stream.title.ifBlank { r.title } }.ifBlank { return null }
                val item = com.ikko.aura.reco.RecoItem(
                    trackId = stream.id,
                    title = stream.title,
                    artist = stream.artist,
                    album = realAlbumName,
                    durationMs = stream.durationMs,
                    artworkUrl = stream.artworkUri?.toString().orEmpty(),
                    albumRef = ref.orEmpty(),
                    sourceId = stream.id.substringBefore(':'),
                    sourceName = stream.id.substringBefore(':'),
                    reason = null,
                    verified = true,
                )
                return com.ikko.aura.data.home.SectionAlbum(
                    title = displayAlbum, artist = stream.artist, ref = ref,
                    artworkUrl = stream.artworkUri?.toString().orEmpty(),
                    items = listOf(item),
                )
            }
            val now = System.currentTimeMillis()
            val zone = java.time.ZoneId.systemDefault()
            val slowAlbums = slowAlbumsFromMap(allTracks, albumsById, aux.slowBpms)
            val loop = com.ikko.aura.data.home.ListeningAlbums.looped(listenRows, now, zone, ::place).map { it.album }
            val everything = com.ikko.aura.data.home.ListeningAlbums.group(listenRows, zone, ::place)
            val owned = HashSet<String>().apply {
                allAlbums.forEach { add(com.ikko.aura.data.home.recordKeyOf(it.title, it.artist)) }
                listenRows.forEach { r ->
                    if (r.album.isNotBlank()) add(com.ikko.aura.data.home.recordKeyOf(r.album, r.artist))
                    if (r.title.isNotBlank()) add(com.ikko.aura.data.home.recordKeyOf(r.title, r.artist))
                }
                kept.forEach { t ->
                    if (t.album.isNotBlank()) add(com.ikko.aura.data.home.recordKeyOf(t.album, t.artist))
                }
                knownStreams.values.forEach { t ->
                    if (t.album.isNotBlank()) add(com.ikko.aura.data.home.recordKeyOf(t.album, t.artist))
                }
            }
            val blockedKeys = blockedNow.mapTo(HashSet()) { it.key }
            val rotation = com.ikko.aura.data.home.RotationContext(
                base = base, loop = loop, listens = everything,
                external = (
                    com.ikko.aura.data.home.HomeSections.externalAlbums(offered) +
                        chosenPool.filter { a ->
                            !unwanted(a.artist) && !com.ikko.aura.data.home.HomeSections.isExcludedAlbum(a.title) &&
                                com.ikko.aura.reco.ArtistNames.split(a.artist).none { it in blockedKeys } &&
                                com.ikko.aura.reco.AlbumKeys.ofName(a.title, a.artist) !in refusedAlbums
                        }.map { a -> com.ikko.aura.data.home.SectionAlbum(a.title, a.artist, artworkUrl = a.coverXl) }
                    ).distinctBy { it.sameAs }.filter { it.sameAs !in owned && it.sameAs !in unopenable },
                artistTags = sourceTags, recoItems = offered, nowMs = now, seed = seed, zone = zone,
                artistPlays = com.ikko.aura.data.home.HomeRotation.artistPlays(listenRows),
                slowAlbums = slowAlbums,
                tasteTags = aux.tasteTags,
                chartAlbums = charts.mapValues { (_, list) ->
                    list.filter { a ->
                        !com.ikko.aura.data.home.HomeSections.isExcludedAlbum(a.title) &&
                            ofCloseArtist(a.artist) &&
                            com.ikko.aura.reco.ArtistNames.split(a.artist).none { it in blockedKeys } &&
                            com.ikko.aura.reco.AlbumKeys.ofName(a.title, a.artist) !in refusedAlbums &&
                            com.ikko.aura.data.home.recordKeyOf(a.title, a.artist) !in owned
                    }.map { a -> com.ikko.aura.data.home.SectionAlbum(a.title, a.artist, artworkUrl = a.coverXl) }
                },
                knownArtists = (
                    allAlbums.map { it.artist } +
                        chosenArtists +
                        listenRows.map { it.artist } +
                        kept.map { it.artist } +
                        knownStreams.values.map { it.artist }
                    ).flatMap { name -> com.ikko.aura.reco.ArtistNames.split(name) + com.ikko.aura.reco.ArtistNames.primaryKey(name) }.filter { it.isNotEmpty() }.toSet(),
                relatedArtists = (
                    aux.relatedArtistKeys +
                        offered.values.flatten()
                            .filter { it.reason?.code == com.ikko.aura.reco.ReasonCode.RELATED_TO }
                            .flatMap { com.ikko.aura.reco.ArtistNames.split(it.artist) + com.ikko.aura.reco.ArtistNames.primaryKey(it.artist) }
                    ).filter { it.isNotEmpty() }.toSet(),
            )
            val arranged = applyCachedCovers(com.ikko.aura.data.home.HomeRotation.arrange(rotation))
            com.ikko.aura.data.home.CachedRotationResult(arranged, rotation)
        }
        val arrangedSections = rotationResult.sections
        val rotationOut = rotationResult.context
        if (langChanged) {
            sectionsHeld.value = arrangedSections.takeIf { it.isNotEmpty() }
            val localizedCards = built.filter { it.id !in hidden }
            frozenCarousels.update { cur -> cur?.copy(cards = localizedCards, sections = arrangedSections) }
        } else if (arrangedSections.isNotEmpty()) {
            sectionsHeld.update { it ?: arrangedSections }
        }
        ForYouUiState(
            loaded = true,
            cards = built.filter { it.id !in hidden },
            recent = recentAlbums,
            resumeAlbums = resumeAlbums,
            shortcutAlbums = (recentlyPlayedTracker.pinnedShortcuts.value + recentlyPlayedTracker.recentShortcuts.value)
                .mapNotNull { key -> com.ikko.aura.data.RecentShortcutKey.albumIdOf(key)?.let(albumOf) },
            lastPlayedAt = plays.associate { it.albumId to it.lastPlayedAtMs },
            recentsResolved = recentsResolved,
            favoriteAlbums = favoriteAlbums,
            newAlbums = newAlbums,
            discoveryAlbums = discoveryAlbums,
            quickTracks = quickTracks,
            userPlaylists = userPlaylists,
            layout = built.map { CardSlot(it.id, it.heading, it.id in hidden) },
            sectionsSeed = seed,
            recommended = recoConsent,
            // Nothing found yet (a first opening, no network): the listener's own music meanwhile, never held in the place of what is to come.
            provisional = recoConsent && arrangedSections.isEmpty(),
            sections = arrangedSections.ifEmpty { if (recoConsent) ownRows() else emptyList() },
            rotation = rotationOut,
        )
        }
    }.flowOn(com.ikko.aura.startup.StartupBackground.dispatcher).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ForYouUiState())
    }

    /** What the listener put at the top of Home, and the card of each playlist and album among it. */
    private class PickedCards(
        val picks: List<HomePick?>,
        val cards: Map<String, ForYouCard>,
        /** The playlists and albums that are not there any more: their places go back to the mixes. */
        val gone: Set<String>,
    )

    private val pickedCards: StateFlow<PickedCards?> = combine(
        combine(settingsStore.homePicks, AppLocale.isEnglishFlow) { picks, _ -> picks },
        playlistRepository.playlists,
        combine(playlistRepository.tracksById, playlistRepository.streamedTracksById) { local, streamed -> local to streamed },
        playlistRepository.playlistCustomArtworks,
        combine(repository.albums, startupReady) { albums, ready -> albums to ready },
    ) { picks, playlists, (local, streamed), artworks, (albums, ready) ->
        val cards = HashMap<String, ForYouCard>()
        val gone = HashSet<String>()
        for (pick in picks.filterNotNull()) when (pick.kind) {
            HomePick.Kind.MIX -> Unit
            HomePick.Kind.PLAYLIST -> {
                val playlist = playlists.firstOrNull { it.id.toString() == pick.key }
                if (playlist == null) {
                    // The favourites are always there: an empty list is one not read yet.
                    if (playlists.isNotEmpty()) gone += pick.cardId
                } else {
                    val songs = playlist.trackIds.mapNotNull { streamed[it] ?: local[it] }
                    // Until everything is read, the card saved at the last launch stays rather than one with half its covers.
                    if (ready || songs.size == playlist.trackIds.size) cards[pick.cardId] = playlistCard(pick, playlist, songs, artworks[playlist.id])
                }
            }
            HomePick.Kind.ALBUM -> {
                val saved = Album(
                    id = pick.key.toLongOrNull() ?: 0L, title = pick.title, artist = pick.artist, artistId = 0L,
                    artworkUri = pick.cover?.let(android.net.Uri::parse), trackCount = 0, year = 0, remoteId = pick.remoteId,
                )
                val album = if (pick.remoteId != null) saved else {
                    albums.firstOrNull { it.id == saved.id }
                        // The media store numbers its albums anew when a card is read again: the same record under another number.
                        ?: albums.firstOrNull { it.title.equals(pick.title, true) && it.artist.equals(pick.artist, true) }
                }
                if (album == null && ready) gone += pick.cardId else cards[pick.cardId] = albumCard(pick, album ?: saved)
            }
        }
        PickedCards(picks, cards, gone)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private fun playlistCard(pick: HomePick, playlist: PlaylistSummary, songs: List<Track>, artwork: String?): ForYouCard {
        val covers = if (!artwork.isNullOrBlank()) listOf(artwork) else songs.asSequence()
            .filter { it.artworkUri != null }
            .distinctBy { if (it.albumId != 0L && it.albumId != -1L) "a:${it.albumId}" else "u:${it.artworkUri}" }
            .mapNotNull { it.artworkUri?.toString() }.distinct().take(3).toList()
        val names = songs.asSequence().map { it.artist.substringBefore(',').trim() }
            .filter { it.isNotBlank() && !it.equals("Unknown", ignoreCase = true) }.distinct().take(2).joinToString(", ")
        val displayName = localizedPlaylistName(playlist.id, playlist.name)
        val count = formatTrackCount(playlist.trackCount)
        return ForYouCard(
            pick.cardId, CardAmbience.FAVORIS, displayName, count, names.ifEmpty { count },
            WidgetContent(
                title = displayName, subtitle = null,
                artwork = covers.map { com.ikko.aura.data.home.WidgetArt(android.net.Uri.parse(it), it) },
                tracks = emptyList(), hue = 0f, openRoute = AuraDestination.PlaylistPattern.route(playlist.id.toString()),
            ),
        )
    }

    private fun albumCard(pick: HomePick, album: Album): ForYouCard {
        val title = com.ikko.aura.reco.TrackCredits.withoutPerformer(album.title)
        return ForYouCard(
            pick.cardId, CardAmbience.FAVORIS, title, album.artist, album.artist,
            WidgetContent(
                title = title, subtitle = null,
                artwork = listOfNotNull(album.artworkUri?.let { com.ikko.aura.data.home.WidgetArt(it, it.toString()) }),
                tracks = emptyList(), hue = 0f, openRoute = album.route(),
            ),
            album = album,
        )
    }

    /** [state] with its two cards at the top: those picked, from [saved] (the last launch's) as long as they are not read. */
    private fun withFeatured(state: ForYouUiState, picked: PickedCards, saved: List<ForYouCard>): ForYouUiState {
        val mixes = state.cards.filter { ':' !in it.id }
        return state.copy(
            featured = HomePicks.place(picked.picks, mixes.map { it.id }) { pick ->
                if (pick.kind == HomePick.Kind.MIX) mixes.firstOrNull { it.id == pick.key }
                else picked.cards[pick.cardId] ?: if (pick.cardId in picked.gone) null else saved.firstOrNull { it.id == pick.cardId }
            },
        )
    }

    /** Puts [pick] in the place [slot] of the top of Home, and keeps its card for the next launch. */
    fun feature(slot: Int, pick: HomePick) {
        viewModelScope.launch {
            val shown = homeState.value.featured.associate { it.slot to it.card.id }
            val picks = HomePicks.put(pickedCards.value?.picks ?: HomePicks.NONE, shown, slot, pick)
            settingsStore.setHomePicks(picks)
            pickedCards.first { it != null && it.picks == picks }
            val live = uiState.value
            if (live.loaded) withContext(Dispatchers.IO) { persistUiSnapshot(recentsToSave(live), live.cards, sectionsHeld.value ?: live.sections) }
        }
    }

    /** The albums that can be put at the top of Home: the library's, downloaded or kept. */
    val pickableAlbums: StateFlow<List<Album>> = combine(repository.albums, ytmLibrary.observeKept()) { albums, kept ->
        (albums + YtmLibrary.albumsOf(kept)).filter { it.title.isNotBlank() }.oneOfEach().sortedBy { it.title.lowercase() }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** The songs the button of [card] plays, in the order its page lists them. */
    suspend fun songsOf(card: ForYouCard, fromSource: suspend (String) -> List<Track>): List<Track> {
        val album = card.album
        return when {
            album == null && card.id.startsWith("playlist:") ->
                card.id.substringAfter(':').toLongOrNull()?.let { playlistRepository.peekPlaylistDetail(it)?.shown }.orEmpty()
            album == null -> card.content.tracks
            album.remoteId != null -> {
                // All of it on the device: it plays at once, with or without a network. Otherwise the whole album, and what is here without one.
                val here = ytmLibrary.albumOnDevice(album.remoteId, album.title to album.artist)
                if (here.complete) here.downloaded
                else kotlinx.coroutines.withTimeoutOrNull(8_000L) { fromSource(album.remoteId) }.orEmpty().ifEmpty { here.downloaded }
            }
            else -> repository.tracks.first().filter { it.albumId == album.id }.sortedWith(compareBy({ it.discNumber }, { it.trackNumber }))
        }
    }

    /** Applies any YouTube Music album cover URLs already cached on disk so tiles wear their album cover on the first frame. */
    private fun applyCachedCovers(sections: List<com.ikko.aura.data.home.HomeSection>): List<com.ikko.aura.data.home.HomeSection> {
        val covers = poolsCache.albumCovers
        if (covers.isEmpty()) return sections
        return sections.map { s ->
            s.copy(albums = s.albums.map { a ->
                val ref = a.ref
                val cachedCover = if (!ref.isNullOrBlank()) covers[ref] else null
                if (cachedCover != null && a.albumCoverUrl == null) a.copy(albumCoverUrl = cachedCover) else a
            })
        }
    }

    /** [live], with [held]'s recents while [live]'s are not complete yet (see [ForYouUiState.recentsResolved]). */
    private fun withRecentsOf(live: ForYouUiState, held: ForYouUiState?): ForYouUiState =
        if (live.recentsResolved || held == null || held.resumeAlbums.isEmpty()) live
        else live.copy(resumeAlbums = held.resumeAlbums, recent = held.recent, lastPlayedAt = held.lastPlayedAt)

    /** The recents to save for the next launch: [live]'s once complete, else the ones on screen. */
    private fun recentsToSave(live: ForYouUiState): List<Album> =
        if (live.recentsResolved) live.resumeAlbums else frozenCarousels.value?.resumeAlbums?.takeIf { it.isNotEmpty() } ?: live.resumeAlbums

    private fun persistUiSnapshot(
        resumeAlbums: List<Album>,
        cards: List<ForYouCard>,
        sections: List<com.ikko.aura.data.home.HomeSection>,
    ) {
        if (resumeAlbums.isEmpty() || cards.isEmpty() || sections.isEmpty()) return
        poolsCache.writeUiSnapshot(
            resumeAlbums = resumeAlbums,
            cards = (cards + pickedCards.value?.cards?.values.orEmpty()).distinctBy { it.id }.map { c ->
                val coverUris = c.content.artwork.mapNotNull { it.uri?.toString() }.take(3)
                    .ifEmpty {
                        c.content.tracks
                            .filter { it.artworkUri != null }
                            .distinctBy { if (it.albumId != 0L && it.albumId != -1L) "a:${it.albumId}" else "u:${it.artworkUri}" }
                            .take(3)
                            .mapNotNull { it.artworkUri?.toString() }
                    }
                com.ikko.aura.data.home.HomePoolsCache.CachedCard(
                    id = c.id,
                    ambience = c.ambience.name,
                    heading = c.heading,
                    kicker = c.kicker,
                    artists = c.artists,
                    openRoute = c.content.openRoute,
                    artworkUris = coverUris,
                )
            },
            sections = sections,
        )
    }

    /** Takes the arrangement of Home as it is once settled, and holds it; cover enrichment and spare validation run behind it. */
    private fun freezeSectionsWhenReady() {
        freezeJob?.cancel()
        freezeJob = viewModelScope.launch {
            val seed = rotationSeed.value
            sectionsSettled.first { it }
            val live = uiState.first { it.loaded && it.sectionsSeed == seed }
            // An empty arrangement is not one to hold: it kept Home without a row for the whole session, whatever was found after.
            val initial = if (live.provisional) emptyList() else applyCachedCovers(live.sections)
            if (initial.isNotEmpty()) sectionsHeld.update { it ?: initial }
            if (initial.isNotEmpty()) {
                launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
                    com.ikko.aura.startup.FirstFrame.await()
                    kotlinx.coroutines.delay(com.ikko.aura.startup.StartupBackground.WARMUP_DELAY_MS)
                    persistUiSnapshot(recentsToSave(live), live.cards, initial)
                    kotlinx.coroutines.delay(
                        (com.ikko.aura.startup.StartupBackground.LOCAL_REFRESH_DELAY_MS - com.ikko.aura.startup.StartupBackground.WARMUP_DELAY_MS)
                            .coerceAtLeast(1_500L),
                    )
                    val currentHeld = sectionsHeld.value ?: initial
                    val enrichedHeld = enrichSectionCovers(currentHeld)
                    val coverBySameAs = HashMap<String, String>()
                    for (s in enrichedHeld) {
                        for (a in s.albums) {
                            val cov = a.albumCoverUrl
                            if (!cov.isNullOrBlank()) coverBySameAs[a.sameAs] = cov
                        }
                    }
                    if (coverBySameAs.isNotEmpty()) {
                        sectionsHeld.update { current ->
                            current?.map { s ->
                                var changed = false
                                val updatedAlbums = s.albums.map { a ->
                                    val cov = coverBySameAs[a.sameAs]
                                    if (cov != null && a.albumCoverUrl == null) {
                                        changed = true
                                        a.copy(albumCoverUrl = cov)
                                    } else a
                                }
                                if (changed) s.copy(albums = updatedAlbums) else s
                            }
                        }
                    }
                    val enrichedNext = if (currentHeld === initial) enrichedHeld else enrichSectionCovers(initial)
                    val latestLive = uiState.value.takeIf { it.loaded } ?: live
                    persistUiSnapshot(recentsToSave(latestLive), latestLive.cards, enrichedNext)
                    persistPools()
                }
                launch(com.ikko.aura.startup.StartupBackground.dispatcher + com.ikko.aura.source.ytm.YtmClient.door.inBackground) {
                    fillSpares(sectionsHeld.value ?: initial, live.sections)
                }
                launch(com.ikko.aura.startup.StartupBackground.dispatcher) { learnPageFacts(sectionsHeld.value ?: initial) }
            }
        }
    }

    /** Whether an album may be shown: any tile not found to be unopenable. */
    private fun mayShow(a: com.ikko.aura.data.home.SectionAlbum): Boolean =
        a.sameAs !in unopenable

    /**
     * The album as it will open, or null when it will not (or when it could not be told): its page is found on the source.
     */
    private suspend fun opens(item: com.ikko.aura.data.home.SectionAlbum): com.ikko.aura.data.home.SectionAlbum? {
        if (item.album != null || item.isArtist || item.playsItems) return item
        if (item.sameAs in unopenable) return null
        // Known already: nothing to ask. Else one of the few looked for at this launch.
        if (!albumFinder.knows(item) && homeChecks.getAndDecrement() <= 0) return null
        val door = com.ikko.aura.source.ytm.YtmClient.door
        // Dozens of albums are looked for behind Home: at their turn, and not at all while YouTube refuses. Asked all at once at each launch,
        // they were what made it refuse, and then no album opened, not even the ones tapped.
        door.turn(HOME_SPARE)
        if (door.backgroundRestMs() > 0L) return null
        val unanswered = door.unanswered
        var looked = false
        val checked = kotlinx.coroutines.withTimeoutOrNull(12_000L) {
            // Its page being listed by the source is enough: reading it as well tripled what was asked, for pages mostly never opened.
            val ref = runCatching { albumRefOf(item) }.getOrNull()
            looked = true
            ref?.let { if (item.ref == null) item.copy(ref = it) else item }
        }
        if (checked != null) {
            opened += checked.sameAs
            poolsCache.openedKeys += checked.sameAs
        } else if (looked && com.ikko.aura.net.NetGuard.isOnline() && door.unanswered == unanswered) {
            // Only when everything asked was answered: good albums were taken off Home for a source that kept silent.
            unopenable += item.sameAs
        }
        return checked
    }

    /** The style and the year of the albums on Home, then of those kept, learnt while the screen is left alone: their pages open with them. */
    private suspend fun learnPageFacts(held: List<com.ikko.aura.data.home.HomeSection>) {
        com.ikko.aura.startup.FirstFrame.await()
        kotlinx.coroutines.delay(com.ikko.aura.startup.StartupBackground.NETWORK_POOLS_DELAY_MS)
        val shown = held.flatMap { it.albums }.filter { it.album == null && !it.isArtist && !it.playsItems }
            .map { com.ikko.aura.data.AlbumAsk(it.ref.orEmpty(), it.title, it.artist) }
        val kept = runCatching { ytmLibrary.keptAlbumsWithoutYear() }.getOrDefault(emptyList())
        pageFacts.learnAhead(shown + kept) {
            while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 1_500L) kotlinx.coroutines.delay(300L)
        }
    }

    /**
     * What was shown on trust is looked for behind the rows after the first frame, one album at a time. An album the source does not have
     * goes at once, and the next album of the row's reserve takes its place. What is found is kept from one launch to the next.
     */
    private suspend fun fillSpares(held: List<com.ikko.aura.data.home.HomeSection>, original: List<com.ikko.aura.data.home.HomeSection>) {
        com.ikko.aura.startup.FirstFrame.await()
        kotlinx.coroutines.delay(com.ikko.aura.startup.StartupBackground.NETWORK_POOLS_DELAY_MS + 3_000L)
        if (!com.ikko.aura.net.NetGuard.isOnline()) return
        // A tile looks for its own page when it is tapped. Looking for all of them behind Home, at each launch, was most of what YouTube was
        // asked, for pages mostly never opened: a few albums now, and not again for a few hours.
        if (!poolsCache.checksDue(HOME_CHECKS_EVERY_MS)) return
        homeChecks.set(HOME_CHECKS)
        val gate = kotlinx.coroutines.sync.Semaphore(1)
        val toCheck = held.flatMap { it.albums }.filter { it.album == null && !it.isArtist && !it.playsItems && !albumFinder.knows(it) }
        val results = kotlinx.coroutines.coroutineScope {
            toCheck.map { a ->
                async { a to gate.withPermit { opens(a) } }
            }.awaitAll()
        }
        val badKeys = results.mapNotNull { (a, ok) -> if (ok == null && a.sameAs in unopenable) a.sameAs else null }.toHashSet()
        if (badKeys.isNotEmpty()) dropShownBatch(badKeys)
        persistPools()
        val additionsBySection = kotlinx.coroutines.coroutineScope {
            held.map { section ->
                async {
                    val currentSection = sectionsHeld.value?.firstOrNull { it.id == section.id } ?: return@async null
                    val existingSpare = currentSection.spare
                    val needed = SPARES_READY - existingSpare.size
                    if (needed <= 0) return@async null
                    val source = original.firstOrNull { it.id == section.id } ?: return@async null
                    val skipKeys = currentSection.albums.mapTo(HashSet()) { it.sameAs }.apply {
                        existingSpare.forEach { add(it.sameAs) }
                    }
                    val candidates = source.spare.filter { it.sameAs !in skipKeys && it.sameAs !in unopenable }
                    if (candidates.isEmpty()) return@async null
                    val collected = ArrayList<com.ikko.aura.data.home.SectionAlbum>(needed)
                    var offset = 0
                    while (collected.size < needed && offset < candidates.size && homeChecks.get() > 0 && com.ikko.aura.source.ytm.YtmClient.door.backgroundRestMs() == 0L) {
                        val stillNeeded = needed - collected.size
                        val windowSize = stillNeeded.coerceAtMost(candidates.size - offset)
                        val batch = candidates.subList(offset, offset + windowSize)
                        offset += windowSize
                        val batchOk = batch.map { candidate ->
                            async { gate.withPermit { opens(candidate) } }
                        }.awaitAll().filterNotNull()
                        for (ok in batchOk) {
                            if (collected.size >= needed) break
                            if (collected.none { it.sameAs == ok.sameAs }) collected += ok
                        }
                    }
                    if (collected.isEmpty()) null else section.id to collected
                }
            }.awaitAll().filterNotNull().toMap()
        }
        if (additionsBySection.isNotEmpty()) {
            sectionsHeld.update { current ->
                current?.map { s ->
                    val extra = additionsBySection[s.id] ?: return@map s
                    if (s.spare.size >= SPARES_READY) return@map s
                    val seen = s.spare.mapTo(HashSet()) { it.sameAs }
                    val toAdd = ArrayList<com.ikko.aura.data.home.SectionAlbum>()
                    for (ok in extra) {
                        if (s.spare.size + toAdd.size >= SPARES_READY) break
                        if (seen.add(ok.sameAs)) toAdd += ok
                    }
                    if (toAdd.isEmpty()) s else s.copy(spare = s.spare + toAdd)
                }
            }
        }
        persistPools()
    }

    /** Shown albums that do not open go in one batch: the first eligible albums from each row's reserve take their place, or the row goes when none remain. */
    private fun dropShownBatch(badKeys: Set<String>) {
        if (badKeys.isEmpty()) return
        sectionsHeld.update { current ->
            current?.mapNotNull { s ->
                if (s.albums.none { it.sameAs in badKeys }) return@mapNotNull s
                // Each refused album is replaced where it stood, so the others do not move and only its place changes.
                val kept = s.albums.filter { it.sameAs !in badKeys }
                var spare = s.spare
                val sameArtistAllowed = s.id.startsWith("artist:")
                val keptArtists = if (sameArtistAllowed) HashSet() else kept.flatMapTo(HashSet()) { com.ikko.aura.data.home.HomeRotation.rowArtists(it) }
                val chosen = ArrayList<com.ikko.aura.data.home.SectionAlbum>(kept)
                val albums = s.albums.map { old ->
                    if (old.sameAs !in badKeys) return@map old
                    val next = spare.firstOrNull { cand ->
                        mayShow(cand) && chosen.none { k -> k.sameAs == cand.sameAs } &&
                            (sameArtistAllowed || com.ikko.aura.data.home.HomeRotation.rowArtists(cand).none { it in keptArtists })
                    } ?: return@mapNotNull null
                    chosen += next
                    if (!sameArtistAllowed) keptArtists += com.ikko.aura.data.home.HomeRotation.rowArtists(next)
                    spare = spare.filter { it.sameAs != next.sameAs }
                    next
                }
                s.copy(albums = albums, spare = spare)
            }
        }
    }

    /**
     * External tiles show the album's own cover once it is known, not the thumbnail of the song they were made from
     * (a video frame, a single's art): what the tile promises is the album, so it wears the album's cover. Resolved in
     * the background, a few at a time, and tolerant of failure — without it the tile keeps the song's artwork.
     */
    private suspend fun enrichSectionCovers(sections: List<com.ikko.aura.data.home.HomeSection>): List<com.ikko.aura.data.home.HomeSection> =
        withContext(com.ikko.aura.startup.StartupBackground.dispatcher + com.ikko.aura.source.ytm.YtmClient.door.inBackground) {
            val gate = kotlinx.coroutines.sync.Semaphore(2)
            val left = java.util.concurrent.atomic.AtomicInteger(HOME_COVERS)
            kotlinx.coroutines.coroutineScope {
                sections.map { section ->
                    async {
                        val enrichedAlbums = section.albums.map { item ->
                            async {
                                val ref = item.ref
                                if (item.album != null || item.isArtist || item.playsItems || ref.isNullOrBlank() || ref.contains(':') || item.albumCoverUrl != null) {
                                    item
                                } else {
                                    val cached = poolsCache.albumCovers[ref]
                                    val cover = cached ?: if (left.getAndDecrement() <= 0) null else gate.withPermit { com.ikko.aura.source.ytm.YtmClient.door.turn(20); runCatchingCancellable { ytmClient.album(ref).ref.thumbnailUrl }.getOrNull() }
                                        ?.also { if (it.isNotBlank()) poolsCache.albumCovers[ref] = it }
                                    if (cover.isNullOrBlank()) item else item.copy(albumCoverUrl = cover)
                                }
                            }
                        }.awaitAll()
                        section.copy(albums = enrichedAlbums)
                    }
                }.awaitAll()
            }
        }

    /**
     * [uiState] with the Home carousels (the four tabs and their "il y a 2 h") held as they were when last
     * [refreshCarousels]'d: a song played while Home is on screen, or an album opened and left, does not reorder them
     * under the finger or under a returning transition.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val homeState: StateFlow<ForYouUiState> = combine(
        uiState,
        frozenCarousels,
        sectionsHeld,
        snapshotUiState,
        startupReady.flatMapLatest { ready ->
            if (!ready) flowOf(emptyList())
            else recommendations.blockedArtists.let { f -> kotlinx.coroutines.flow.flow<List<com.ikko.aura.reco.BlockedArtist>> { emit(emptyList()); f.collect { emit(it) } } }
        },
        startupReady.flatMapLatest { ready ->
            if (!ready) flowOf(emptySet())
            else recommendations.refusedAlbumKeys.let { f -> kotlinx.coroutines.flow.flow<Set<String>> { emit(emptySet()); f.collect { emit(it) } } }
        },
        // Waited for: a mix must not be seen for an instant where the listener put something else.
        pickedCards.filterNotNull(),
    ) { values ->
        val live = values[0] as ForYouUiState
        val held = values[1] as ForYouUiState?
        @Suppress("UNCHECKED_CAST") val rows = values[2] as List<com.ikko.aura.data.home.HomeSection>?
        val snap = values[3] as ForYouUiState?
        @Suppress("UNCHECKED_CAST") val blocked = values[4] as List<com.ikko.aura.reco.BlockedArtist>
        @Suppress("UNCHECKED_CAST") val refused = values[5] as Set<String>
        val picked = values[6] as PickedCards
        val saved = snap?.cards.orEmpty()
        if (!live.loaded) {
            val fallback = held?.takeIf { it.loaded } ?: snap
            return@combine if (fallback != null && fallback.loaded) {
                withFeatured(fallback.copy(sections = rows ?: fallback.sections), picked, saved)
            } else {
                ForYouUiState(loaded = false)
            }
        }
        val effectiveRows = rows ?: live.sections
        val sections = com.ikko.aura.data.home.SectionHold.reconcile(
            effectiveRows,
            live.sections.map { s -> s.copy(albums = s.albums.filter(::mayShow), spare = s.spare.filter(::mayShow)) },
            blocked.mapTo(HashSet()) { b -> b.key }, refused,
            poolOf = { id -> live.rotation?.let { ctx -> com.ikko.aura.data.home.HomeRotation.pool(id, ctx) }.orEmpty().filter(::mayShow) },
        )
        // Nothing held until there is something to hold: a library still being read must not freeze empty carousels.
        if (held == null || (held.resumeAlbums.isEmpty() && held.favoriteAlbums.isEmpty() && held.newAlbums.isEmpty() && held.discoveryAlbums.isEmpty())) {
            withFeatured(live.copy(loaded = true, sections = sections), picked, saved)
        } else {
            val frozenCards = held.cards.takeIf { it.isNotEmpty() } ?: live.cards
            val shown = live.copy(
                loaded = true,
                resumeAlbums = held.resumeAlbums,
                cards = frozenCards,
                lastPlayedAt = held.lastPlayedAt,
                favoriteAlbums = held.favoriteAlbums,
                newAlbums = held.newAlbums,
                discoveryAlbums = held.discoveryAlbums,
                sections = sections,
            )
            withFeatured(shown, picked, saved)
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, ForYouUiState())

    // ---- the four shortcuts at the top ----

    /** The shortcuts as they are now ([arranged]), and the card of any of them. */
    private class ShortcutsNow(
        /** False while the library is still being read: some of the albums may not be known yet. */
        val settled: Boolean,
        val pinned: List<String>,
        val isEnglish: Boolean,
        val arranged: List<HomeShortcut>,
        val cardOf: (String) -> HomeShortcut?,
    )

    private val shortcutsNow = MutableStateFlow<ShortcutsNow?>(null)
    private val _shortcuts = MutableStateFlow<List<HomeShortcut>>(emptyList())

    /**
     * The four shortcuts Home shows: what the listener pinned, then what was listened to last. Those of the last launch until everything is read;
     * then they keep their places while Home is in front (see [refreshRecents]): the cover coming back flies to the tile it left.
     */
    val shortcuts: StateFlow<List<HomeShortcut>> = _shortcuts

    val pinnedKeys: StateFlow<List<String>> get() = recentlyPlayedTracker.pinnedShortcuts

    /** Pins the shortcut, or lets it go: true when it is now pinned, null when all the places are already taken by others. */
    fun togglePin(key: String): Boolean? = recentlyPlayedTracker.togglePin(key)

    private fun showShortcuts(cards: List<HomeShortcut>) {
        if (cards.isEmpty() || cards == _shortcuts.value) return
        _shortcuts.value = cards
        viewModelScope.launch(Dispatchers.IO) { recentlyPlayedTracker.saveShortcutCards(HomeShortcuts.encode(cards)) }
    }

    private suspend fun followShortcuts() {
        val saved = HomeShortcuts.decode(recentlyPlayedTracker.savedShortcutCards())
            // None yet (the first launch with them): the albums Home last showed.
            .ifEmpty { snapshotUiState.value?.resumeAlbums.orEmpty().take(HomeShortcuts.PLACES).map(HomeShortcuts::of) }
        if (saved.isNotEmpty()) _shortcuts.value = saved
        combine(
            recentlyPlayedTracker.recentShortcuts,
            recentlyPlayedTracker.pinnedShortcuts,
            uiState.filter { it.loaded }
                .map {
                    ForYouUiState(
                        resumeAlbums = it.resumeAlbums, shortcutAlbums = it.shortcutAlbums, userPlaylists = it.userPlaylists, recentsResolved = it.recentsResolved,
                    )
                }
                .distinctUntilChanged(),
            playlistRepository.playlistCustomArtworks,
            combine(recommendations.blockedArtists, AppLocale.isEnglishFlow) { b, en -> b to en },
        ) { recents, pinned, state, artworks, (blocked, isEnglish) ->
            val before = (saved + _shortcuts.value).associateBy { it.key }
            val albums = (state.shortcutAlbums + state.resumeAlbums).associateBy { it.id }
            val playlists = state.userPlaylists.associateBy { it.id }
            val blockedKeys = blocked.mapTo(HashSet()) { it.key }
            val cardOf: (String) -> HomeShortcut? = { key ->
                val albumId = com.ikko.aura.data.RecentShortcutKey.albumIdOf(key)
                val playlistId = com.ikko.aura.data.RecentShortcutKey.playlistIdOf(key)
                val artist = com.ikko.aura.data.RecentShortcutKey.artistNameOf(key)
                when {
                    // A streamed album that is not kept is known by its songs heard lately only: past them, by its own card.
                    albumId != null -> albums[albumId]?.let(HomeShortcuts::of) ?: before[key]?.takeIf { !state.recentsResolved || it.album?.remoteId != null }
                    playlistId == com.ikko.aura.data.playlist.FAVORITES_PLAYLIST_ID -> {
                        val favLabel = if (isEnglish) "Favorites" else "Favoris"
                        HomeShortcut(key, favLabel, playlist = PlaylistSummary(playlistId, favLabel, 0), customCover = artworks[playlistId])
                    }
                    // The mixes have their own place, right under: they are not among these.
                    playlistId != null -> playlists[playlistId]?.let { p ->
                        val pName = localizedPlaylistName(p.id, p.name, isEnglish = isEnglish)
                        HomeShortcut(
                            key, pName, customCover = artworks[playlistId],
                            playlist = PlaylistSummary(p.id, pName, p.trackCount, coverUris = p.artworkUris.map { it.toString() }),
                        )
                    }
                    artist != null && com.ikko.aura.reco.ArtistNames.key(artist) !in blockedKeys ->
                        HomeShortcut(key, com.ikko.aura.reco.TrackCredits.shownArtist(artist))
                    else -> null
                }
            }
            ShortcutsNow(state.recentsResolved, pinned, isEnglish, HomeShortcuts.arrange(pinned, recents, state.resumeAlbums, cardOf), cardOf)
        }.flowOn(Dispatchers.Default).collect { now ->
            val previous = shortcutsNow.value
            shortcutsNow.value = now
            // Once the library is read, and when the listener pins one, they are taken as they are; otherwise they hold their places.
            val held = if (previous == null || (now.settled && !previous.settled) || previous.pinned != now.pinned || previous.isEnglish != now.isEnglish) null else HomeShortcuts.hold(_shortcuts.value, now.cardOf)
            showShortcuts(held ?: now.arranged)
        }
    }

    init {
        viewModelScope.launch { followShortcuts() }
        // An album's page that looked for itself and does not exist: its tile goes, the next of its row takes the place.
        viewModelScope.launch { com.ikko.aura.source.WantedAlbums.notFound.collect(::markUnopenable) }
        viewModelScope.launch(Dispatchers.IO) {
            val snapState = poolsCache.readUiSnapshot()?.let(::buildSnapshotUiState)
            if (snapState != null) {
                snapshotUiState.value = snapState
                frozenCarousels.update { current -> current ?: snapState }
            }
            startBackgroundLoad(hasSnapshot = snapState != null)
        }
        startTagEnrichment()
        freezeSectionsWhenReady()
        // Turned on or off in the settings: Home is made again at once, from what it is now to be made of.
        viewModelScope.launch {
            startupReady.first { it }
            recommendations.consent.distinctUntilChanged().drop(1).collectLatest { on ->
                if (!on) {
                    val genres = localGenres.byTrackId()
                    auxData.update { it.copy(genres = genres) }
                }
                uiState.first { it.loaded && it.recommended == on }
                reshuffleSections()
            }
        }
        viewModelScope.launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
            com.ikko.aura.startup.FirstFrame.await()
            kotlinx.coroutines.delay(com.ikko.aura.startup.StartupBackground.LOCAL_REFRESH_DELAY_MS)
            recommendations.consent.collect { on -> if (on) recommendations.launchRefreshIfDue() }
        }
        viewModelScope.launch {
            // Whether the recents held have been taken from the library at least once: until then they are the snapshot's, those of the last
            // time Home was left, and whichever branch below keeps the launch's rows must not keep them (the snapshot's cards often have
            // their tracks already, so the first branch is not always the one taken).
            var recentsLive = false
            uiState.collect { live ->
                if (!live.loaded) return@collect
                frozenCarousels.updateAndGet { current ->
                    if (current == null || (!current.cards.any { it.content.tracks.isNotEmpty() } && live.cards.isNotEmpty())) {
                        if (current != null && current.resumeAlbums.isNotEmpty()) {
                            // The rows the launch was drawn with stay; the recents do not: the ones saved with the last snapshot are those of
                            // the last time Home was left, and kept for the whole session they missed whatever was played since.
                            val rows = sectionsHeld.value ?: current.sections
                            if (live.recentsResolved) live.copy(sections = rows)
                            else live.copy(sections = rows, resumeAlbums = current.resumeAlbums, recent = current.recent, lastPlayedAt = current.lastPlayedAt)
                        } else {
                            live
                        }
                    } else if (live.sections.size > current.sections.size && sectionsHeld.value == null) {
                        withRecentsOf(live, current)
                    } else {
                        current
                    }
                }.let { held ->
                    if (!recentsLive && held != null && live.resumeAlbums.isNotEmpty() && live.recentsResolved) {
                        recentsLive = true
                        if (held.resumeAlbums != live.resumeAlbums || held.lastPlayedAt != live.lastPlayedAt) refreshRecents()
                    }
                }
            }
        }
    }

    /**
     * Takes the four recents (and their "il y a 2 h") up to date, and nothing else: called once Home is back in front after a page opened over it
     * (an album, the search) and the return has settled. A song played there is what the listener expects to find on coming back; the other rows
     * stay as they were, as they do for a song played while Home is on screen.
     */
    fun refreshRecents() {
        shortcutsNow.value?.let { showShortcuts(it.arranged) }
        val live = uiState.value
        if (!live.loaded || !live.recentsResolved) return
        frozenCarousels.update { current ->
            if (current == null || (current.resumeAlbums == live.resumeAlbums && current.lastPlayedAt == live.lastPlayedAt)) current
            else current.copy(resumeAlbums = live.resumeAlbums, recent = live.recent, lastPlayedAt = live.lastPlayedAt)
        }
    }

    /**
     * Takes the carousels up to date: called when Home is out of sight (another page, the app in the background). "En boucle" is brought up to date
     * with them: it says what is looped now, which a row held for the whole session cannot.
     */
    fun refreshCarousels() {
        shortcutsNow.value?.let { showShortcuts(it.arranged) }
        val live = uiState.value
        if (live.loaded) frozenCarousels.update { current -> withRecentsOf(live, current) }
        val loop = live.sections.lastOrNull { it.id == "loop" }
        sectionsHeld.update { current -> current?.let { com.ikko.aura.data.home.SectionHold.withLoop(it, loop) } }
        if (live.loaded) {
            val rows = sectionsHeld.value ?: live.sections
            viewModelScope.launch(Dispatchers.IO) {
                persistUiSnapshot(recentsToSave(live), live.cards, rows)
            }
        }
    }

    /** The albums of the library whose songs, as far as Automix has measured them, are slow: a median under [com.ikko.aura.data.home.HomeRotation.SLOW_BPM] BPM over at least three songs. */
    private fun slowAlbumsFromMap(tracks: List<Track>, albumsById: Map<Long, Album>, sound: Map<String, Double>): List<com.ikko.aura.data.home.SectionAlbum> {
        if (sound.isEmpty()) return emptyList()
        return tracks.filter { (sound[it.id] ?: 0.0) > 0.0 }.groupBy { it.albumId }.mapNotNull { (albumId, list) ->
            val bpms = list.mapNotNull { sound[it.id] }.sorted()
            val median = bpms[bpms.size / 2]
            val album = albumsById[albumId]
            if (album != null && bpms.size >= SLOW_MIN_SONGS && median < com.ikko.aura.data.home.HomeRotation.SLOW_BPM) {
                com.ikko.aura.data.home.SectionAlbum(album.title, album.artist, album = album)
            } else null
        }
    }

    /** One card. [kind] is a selection the resolver knows; [pick] a selection made here, from the library's songs. */
    private class Spec(
        val id: String,
        val kind: WidgetKind?,
        val ambience: CardAmbience,
        private val frHeading: String,
        private val enHeading: String,
        private val frKicker: String,
        private val enKicker: String,
        val weekly: Boolean = false,
        val pick: ((HomeSourceData) -> List<Track>)? = null,
    ) {
        val dbName: String get() = frHeading
        val heading: String get() = tr(frHeading, enHeading)
        val kicker: String get() = tr(frKicker, enKicker)
        val allHeadings: List<String> get() = listOf(frHeading, enHeading)
        val allKickers: List<String> get() = listOf(frKicker, enKicker)
    }

    /**
     * One entry per album: a streamed album that was then downloaded is on the device as well, as the file's own album, and
     * both turn up in what was played - the stream's under its own id, the file's under the media store's. They are the same
     * record (the same title by the same artist): the first place either holds is kept, as the downloaded one when there is
     * one (it plays without a network and opens the album as the library has it).
     */
    private fun List<Album>.oneOfEach(): List<Album> {
        fun key(a: Album) = a.title.trim().lowercase() + "\u0000" + a.artist.trim().lowercase()
        val bestOf = groupBy(::key).mapValues { (_, same) -> same.firstOrNull { it.remoteId == null } ?: same.first() }
        return distinctBy(::key).map { bestOf.getValue(key(it)) }
    }

    private fun artistsOf(tracks: List<Track>): String {
        val names = tracks.map { it.artist.replace(spacesRegex, " ").trim() }.filter { it.isNotBlank() }.distinct()
        if (names.isEmpty()) return ""
        return names.take(3).joinToString(", ") + if (names.size > 3) tr(" et plus", " & more") else ""
    }

    private companion object {
        const val MILLIS_PER_DAY = 24L * 60 * 60 * 1000
        const val MAX_RECENT = 12
        /** The favourites' new releases: how many artists are asked, how far back a release is "new", and how many more than a line are kept for the row's page. */
        const val FAVORITE_RELEASE_ARTISTS = 12
        const val FAVORITE_RELEASE_DAYS = 120L
        const val FAVORITE_RELEASE_SPARE = 9
        const val MIX_SIZE = 45
        // Focused curated mixes (Energique, Chill, Dans ton style, Mix du jour and Les plus écoutés removed so all
        // recommendation budget goes toward fuller, more accurate core mixes).
        val CARDS = listOf(
            Spec("fav", WidgetKind.FAVORITE_ALBUMS, CardAmbience.FAVORIS, "Favoris", "Favorites", "Ce que tu aimes", "Songs you love"),
            // What the listener has never played: albums with no play at all, in a new order each day.
            Spec("disc", null, CardAmbience.DECOUVERTE, "Découverte", "Discovery Mix", "Une sélection pour toi", "Picked for you", weekly = true) { d ->
                d.allTracks.filter { (d.albumPlays[it.albumId] ?: 0) == 0 && it.albumId !in d.recentAlbumIds }
                    .sortedBy { HomeWidgetRules.dailyRank(it.id, d.day) }
            },
            // Without the recommendations: what came out this year or the last, then what was added to the library last.
            Spec("new", null, CardAmbience.NOUVEAUTES, "Nouveautés", "New Releases", "Fait pour toi", "Made for you", weekly = true) { d -> HomeWidgetRules.newOfLibrary(d, java.time.LocalDate.now().year) },
            // Chosen on the tempo Automix measured (or the tags state), never on the length.
            Spec("night", null, CardAmbience.NUIT, "Nuit", "Late Night", "Ambiance du moment", "Set the mood", weekly = true) { d -> HomeWidgetRules.byTempo(d, HomeWidgetRules.Tempo.NIGHT) },
        ).filter { it.id != "night" || !com.ikko.aura.Edition.PUBLIC }
    }
}

/** Deezer's ids of the genres whose chart fills a row (see HomeRotation): pop, rock, rap, electro, dance, jazz, funk, metal, reggae, folk, classical, blues, African music. */
private val CHART_GENRES = listOf(132, 152, 116, 106, 113, 169, 464, 144, 466, 98, 153, 2)

/** How often the Home may be arranged anew for the songs the listener plays, in milliseconds. */
private const val RECENTS_GAP_MS = 1_000L
/** The batches of the stock that come within this long are taken together (see [com.ikko.aura.startup.whenCalm]). */
const val STOCK_GAP_MS = 2_000L

/** How many of the chosen artists have their albums looked up. */
private const val CHOSEN_ARTISTS_ASKED = 48

/** The artists the listener plays beyond the chosen ones, how many anchors and rotated neighbours are asked. */
private const val PLAYED_ANCHORS = 14
private const val PLAYED_DIVERSE_CAP = 14
private const val PLAYED_ARTISTS_ASKED = 44
private const val RELATED_ANCHORS = 5
private const val RELATED_DIVERSE_CAP = 10
private const val RELATED_FROM = 24
private const val RELATED_PER_ARTIST = 15
private const val MIN_RELATED_FANS = 500
private const val RELATED_ARTISTS_ASKED = 90
private const val RELATED_ALBUMS = 12
private const val MAX_CHOSEN_ALBUMS = 1_200

/** Artists whose albums are loaded together before Home is drawn again. */
private const val STOCK_BATCH = 8

/** The least number of measured songs for an album to count as slow. */
private const val SLOW_MIN_SONGS = 3

/** The artists whose tags are asked for in one go. */
private const val TAGS_PER_ROUND = 160

/** What the albums looked for behind Home leave of the source's credit to what is tapped (see YtmDoor.turn). */
private const val HOME_SPARE = 15
private const val HOME_CHECKS = 5
private const val HOME_CHECKS_EVERY_MS = 4 * 3_600_000L
private const val HOME_COVERS = 4
private const val ROWS_SEEN_MS = 64L

/** The albums of a row found ahead, to take the place of one set aside. */
private const val SPARES_READY = 3

