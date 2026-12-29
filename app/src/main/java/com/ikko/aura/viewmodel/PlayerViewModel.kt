package com.ikko.aura.viewmodel

import com.ikko.aura.data.RecentShortcutKey
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.palette.graphics.Palette
import com.ikko.aura.data.coverKey
import com.ikko.aura.ui.components.AlbumTheme
import com.ikko.aura.ui.components.albumThemeFromBitmap
import com.ikko.aura.data.MusicRepository
import com.ikko.aura.data.RecentlyPlayedTracker
import com.ikko.aura.data.SettingsStore
import com.ikko.aura.data.model.AudioOutputState
import com.ikko.aura.data.model.Track
import com.ikko.aura.player.AudioOutputMonitor
import com.ikko.aura.player.PlayerController
import com.ikko.aura.player.QueueSnapshotStore
import com.ikko.aura.ui.components.AlbumArtCache
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.source.ytm.YtmLibrary
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

enum class RepeatMode { OFF, ALL, ONE }

/**
 * See [LibraryUiState]'s doc comment — same `List<T>` stability-inference issue applies here.
 *
 * `positionMs` and `durationMs` are deliberately absent: they tick every 500 ms during playback,
 * and including them here would force every collector of [PlayerUiState] to recompose on every
 * tick even if it only cares about track metadata or queue state. They live in dedicated flows
 * ([positionMs] and [durationMs]) so only the composables that actually display the playback
 * position subscribe to them.
 */
@Immutable
data class PlayerUiState(
    val currentTrack: Track? = null,
    val queue: List<Track> = emptyList(),
    /** One stable key per entry of [queue], same order (see [QueueKeys]): the same song can be queued twice. */
    val queueKeys: List<Long> = emptyList(),
    /** The entries of [queue] (by their [queueKeys]) that the automatic playback of similar music added: the queue's list sets them apart as recommendations. */
    val autoplayKeys: Set<Long> = emptySet(),
    val queueIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val isFavorite: Boolean = false,
    val meshColors: List<Color> = AuraColors.DefaultMesh,
    /** The one colour the cover is "about", for the tint at the top of every screen. */
    val primaryColor: Color = AuraColors.DefaultPrimary,
    val audioOutput: AudioOutputState = AudioOutputState(),
    val automixEnabled: Boolean = false,
    /** The queue is topped up with similar music when few songs are left (the "Lecture automatique de musique similaire" switch). */
    val autoplaySimilar: Boolean = false,
    /** True while similar tracks are being fetched for Autoplay so the Queue UI can show inline loading feedback. */
    val autoplayLoading: Boolean = false,
    /** What the app's background is lit with: the playing cover's colours. */
    val albumTheme: AlbumTheme = AlbumTheme.Neutral,
    /** Playback speed multiplier (0.5f..2.0f) and pitch multiplier (0.75f..1.25f). */
    val playbackSpeed: Float = 1f,
    val playbackPitch: Float = 1f,
    /** Optional A-B loop range in milliseconds. */
    val loopStartMs: Long? = null,
    val loopEndMs: Long? = null,
)

/** What only changes when playback itself does: the transport's buttons read this and nothing else. */
@Immutable
data class PlaybackFlags(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val isFavorite: Boolean = false,
    val automixEnabled: Boolean = false,
    val autoplaySimilar: Boolean = false,
    val playbackSpeed: Float = 1f,
    val playbackPitch: Float = 1f,
    val loopStartMs: Long? = null,
    val loopEndMs: Long? = null,
)

/** The queue and where the player is in it. */
@Immutable
data class QueueState(val queue: List<Track> = emptyList(), val keys: List<Long> = emptyList(), val index: Int = -1)

/** The colours the playing cover gives the player. */
@Immutable
data class PlayerLook(
    val meshColors: List<Color> = AuraColors.DefaultMesh,
    val primaryColor: Color = AuraColors.DefaultPrimary,
    val albumTheme: AlbumTheme = AlbumTheme.Neutral,
)

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val playerController: PlayerController,
    private val audioOutputMonitor: AudioOutputMonitor,
    private val recentlyPlayedTracker: RecentlyPlayedTracker,
    private val musicRepository: MusicRepository,
    private val queueSnapshotStore: QueueSnapshotStore,
    private val settingsStore: SettingsStore,
    private val playlistRepository: com.ikko.aura.data.playlist.PlaylistRepository,
    private val ytmLibrary: dagger.Lazy<com.ikko.aura.source.ytm.YtmLibrary>,
    private val ytmDownloads: dagger.Lazy<com.ikko.aura.source.ytm.YtmDownloads>,
    private val recommendations: dagger.Lazy<com.ikko.aura.reco.RecommendationEngine>,
    private val albumResolver: dagger.Lazy<com.ikko.aura.source.StreamedAlbumResolver>,
    private val smartEngine: dagger.Lazy<com.ikko.aura.reco.SmartRecommendationEngine>,
    private val ytmClient: dagger.Lazy<com.ikko.aura.source.ytm.YtmClient>,
    private val remoteSources: dagger.Lazy<com.ikko.aura.source.remote.RemoteSources>,
    private val jioSaavnClient: dagger.Lazy<com.ikko.aura.source.jiosaavn.JioSaavnClient>,
    private val enricher: dagger.Lazy<com.ikko.aura.reco.LastFmEnricher>,
    private val flacFinds: com.ikko.aura.source.hifi.FlacFinds,
    @param:ApplicationContext private val appContext: Context,
) : ViewModel() {

    /**
     * The recommended playlist (its [com.ikko.aura.reco.RecoKind.key]) the queue was started from, if it was: a skip
     * made in "Nuit" is evidence about "Nuit", not about the listener's taste in general.
     */
    private var listeningContext: String? = null

    /** The Home shortcut (album, playlist, artist) the queue was started from, if the listener chose it: see [RecentListenGate]. */
    private var listeningShortcut: String? = null
    private val listenGate = com.ikko.aura.data.RecentListenGate()
    private var refilling = false
    private var refillJob: Job? = null
    private var pendingRefillAfterFlight = false
    private var queueEpoch = 0L

    /** When a search for songs to add found none (nothing online, or offline): short retry if queue is empty, else 60s. */
    private var refillFoundNothingAtMs = 0L

    private var lastAutoplayTrackId: String? = null

    /** Public trigger called when opening the Queue UI while Autoplay is ON so it never sits empty. */
    fun ensureAutoplayFilled() {
        val state = _uiState.value
        if (!state.autoplaySimilar || refilling) return
        val remaining = state.queue.size - state.queueIndex - 1
        val upcomingAutoplayCount = (state.queueIndex + 1 until state.queue.size).count {
            state.queueKeys.keyAt(it) in state.autoplayKeys
        }
        if (remaining == 0 || upcomingAutoplayCount < com.ikko.aura.reco.RecommendationConfig.REFILL_BELOW) {
            if (remaining == 0) refillFoundNothingAtMs = 0L
            refillIfNeeded()
        }
    }

    /**
     * Keeps the queue going infinitely with similar music (live YouTube Music Radio + local taste fallback):
     *  - Populates immediately when Autoplay is already ON (even at startup / on a fresh queue) if fewer than
     *    [RecommendationConfig.REFILL_BELOW] upcoming Autoplay tracks are present at the end of the queue.
     *  - Each batch of 5 starts from what the listener queued themself (see [com.ikko.aura.reco.AutoplayPicks]), never from autoplay's own picks.
     */
    private fun refillIfNeeded(force: Boolean = false) {
        val state = _uiState.value
        val current = state.currentTrack ?: return
        if (!state.autoplaySimilar) return
        if (refilling) {
            pendingRefillAfterFlight = true
            return
        }
        if (lastAutoplayTrackId != current.id) {
            lastAutoplayTrackId = current.id
            refillFoundNothingAtMs = 0L
        }
        val remaining = state.queue.size - state.queueIndex - 1
        val upcomingAutoplayCount = if (state.autoplayKeys.isEmpty()) 0 else (state.queueIndex + 1 until state.queue.size).count {
            state.queueKeys.keyAt(it) in state.autoplayKeys
        }
        val needsMore = remaining < com.ikko.aura.reco.RecommendationConfig.REFILL_BELOW ||
            upcomingAutoplayCount < com.ikko.aura.reco.RecommendationConfig.REFILL_BELOW
        if (!force && !needsMore) return
        val retryCooldownMs = if (remaining == 0) 5_000L else REFILL_RETRY_MS
        if (!force && refillFoundNothingAtMs > 0L && nowMs() - refillFoundNothingAtMs < retryCooldownMs) return
        refilling = true
        pendingRefillAfterFlight = false
        val startedEpoch = queueEpoch
        // Capture immutable references on Main; all heavy AutoplayPicks / ArtistNames / TrackIdentity regex work
        // runs on Dispatchers.Default so track taps never block the UI thread for 70-130 ms.
        val queueSnapshot = state.queue
        val keysSnapshot = state.queueKeys
        val autoplayKeysSnapshot = state.autoplayKeys
        val qIndexSnapshot = state.queueIndex
        refillJob = viewModelScope.launch {
            try {
                // When the user is spamming tracks and plenty of songs remain, wait briefly before computing
                // seeds/exclusions and calling recommendation engines so cancelled taps cost zero CPU.
                if (remaining > 0) delay(250L)
                if (queueEpoch != startedEpoch || !_uiState.value.autoplaySimilar) return@launch
                _uiState.update { it.copy(autoplayLoading = true) }
                val next = withContext(Dispatchers.Default) {
                    val artistKeyOf: (Track) -> String = { com.ikko.aura.reco.ArtistNames.primaryKey(it.artist) }
                    val albumKeyOf: (Track) -> String = { it.album.trim().lowercase() }
                    val pool = com.ikko.aura.reco.AutoplayPicks.seedPool(queueSnapshot, qIndexSnapshot) { keysSnapshot.keyAt(it) in autoplayKeysSnapshot }
                    val seeds = com.ikko.aura.reco.AutoplayPicks.pickSeeds(pool, artistKeyOf).ifEmpty { listOf(current) }
                    val after = queueSnapshot.lastOrNull()
                    val excludeIds = queueSnapshot.mapTo(HashSet(queueSnapshot.size)) { it.id }
                    val excludeCanon = queueSnapshot.mapTo(HashSet(queueSnapshot.size)) { com.ikko.aura.reco.TrackIdentity.key(it.title, it.artist) }
                    val found = kotlinx.coroutines.coroutineScope {
                        seeds.map { seed ->
                            async {
                                runCatching {
                                    smartEngine.get().nextTracks(
                                        current = seed,
                                        count = com.ikko.aura.reco.RecommendationConfig.REFILL_COUNT,
                                        allowStreaming = true,
                                        streamedOnly = false,
                                        excludeIds = excludeIds,
                                        excludeCanonKeys = excludeCanon,
                                    )
                                }.getOrDefault(emptyList())
                            }
                        }.awaitAll()
                    }
                    val seenCanon = HashSet<String>()
                    val merged = com.ikko.aura.reco.AutoplayPicks.interleave(found)
                        .distinctBy { it.id }
                        .filter { seenCanon.add(com.ikko.aura.reco.TrackIdentity.key(it.title, it.artist)) }
                    com.ikko.aura.reco.AutoplayPicks.spread(
                        after, merged, com.ikko.aura.reco.RecommendationConfig.REFILL_COUNT, artistKeyOf, albumKeyOf,
                    )
                }
                if (next.isEmpty()) {
                    refillFoundNothingAtMs = nowMs()
                } else {
                    val latest = _uiState.value
                    if (queueEpoch == startedEpoch && latest.autoplaySimilar && latest.queue.isNotEmpty()) {
                        refillFoundNothingAtMs = 0L
                        val existingIds = latest.queue.mapTo(HashSet(latest.queue.size)) { it.id }
                        val existingCanon = latest.queue.mapTo(HashSet(latest.queue.size)) { com.ikko.aura.reco.TrackIdentity.key(it.title, it.artist) }
                        val fresh = next.filter { t ->
                            t.id !in existingIds && com.ikko.aura.reco.TrackIdentity.key(t.title, t.artist) !in existingCanon
                        }
                        if (fresh.isNotEmpty()) {
                            addToQueue(fresh, origin = com.ikko.aura.reco.PlayOrigin.AUTOPLAY)
                        }
                    }
                }
            } finally {
                if (queueEpoch == startedEpoch) {
                    refilling = false
                    _uiState.update { it.copy(autoplayLoading = false) }
                    if (pendingRefillAfterFlight && _uiState.value.autoplaySimilar) {
                        pendingRefillAfterFlight = false
                        refillIfNeeded()
                    }
                }
            }
        }
    }

    private var paletteJob: Job? = null
    private var palettePrefetchJob: Job? = null
    private var lastPaletteExtractMs: Long = 0L

    /**
     * The palettes of the covers seen or about to be (the neighbours of the track playing are made ahead): a track that changes has its colours
     * in the very frame it changes, with nothing to decode.
     */
    private val paletteCache = object : LinkedHashMap<String, CoverPalette>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CoverPalette>?) = size > PALETTE_CACHE_SIZE
    }

    private fun paletteKey(track: Track) = "${track.albumId}|${track.artworkUri}"

    private fun cachedPalette(track: Track): CoverPalette? = synchronized(paletteCache) { paletteCache[paletteKey(track)] }

    /**
     * Applies [track]'s cached palette atomically inside the same [_uiState] update that sets [currentTrack],
     * so full-screen and mini-player ink/colors switch on the exact same frame as the title and cover (0 ms gap).
     */
    private fun PlayerUiState.withTrackPalette(played: Track): PlayerUiState {
        // Started from a list that shows its source's picture: the cover chosen for its album is the one it plays under.
        val track = com.ikko.aura.data.AlbumCovers.under(played)
        return if (track === played) coloursOf(track) else copy(currentTrack = track).coloursOf(track)
    }

    private fun PlayerUiState.coloursOf(track: Track): PlayerUiState {
        if (track.artworkUri == null) {
            return copy(
                meshColors = AuraColors.DefaultMesh,
                primaryColor = AuraColors.DefaultPrimary,
                albumTheme = AlbumTheme.Neutral,
            )
        }
        val cached = cachedPalette(track) ?: return this
        return copy(
            meshColors = cached.mesh,
            primaryColor = cached.primary,
            albumTheme = cached.theme,
        )
    }

    /** Set once [PlayerController.awaitPlayer] resolves; every read below happens after that. */
    private var boundPlayer: Player? = null

    /**
     * Where playback is right now, read off the player itself rather than from the twice-a-second value the screens
     * observe. The lyrics ask it on every frame to choose the line and to sweep a word, so a line changes when it is
     * sung and not up to half a second after.
     */
    /** How long ago the last beat of the music being heard was; null until its tempo has been found. */
    fun sinceBeat(): Double? = com.ikko.aura.player.beat.BeatGrids.sinceBeat()

    fun livePositionMs(): Long = boundPlayer?.currentPosition?.coerceAtLeast(0L) ?: _positionMs.value

    private val entryKeys = QueueKeys()
    private var originalQueue: List<Track> = emptyList()
    private var originalQueueKeys: List<Long> = emptyList()
    /** Original list reference passed to [playQueue] before Autoplay appends recommendations to the tail. */
    private var sourceQueueRef: List<Track>? = null
    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private fun <T> narrow(initial: T, pick: (PlayerUiState) -> T): StateFlow<T> =
        _uiState.map(pick).distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    val currentTrack: StateFlow<Track?> = narrow(null) { it.currentTrack }

    val playback: StateFlow<PlaybackFlags> = narrow(PlaybackFlags()) {
        PlaybackFlags(
            it.isPlaying, it.isBuffering, it.shuffleEnabled, it.repeatMode, it.isFavorite,
            it.automixEnabled, it.autoplaySimilar, it.playbackSpeed, it.playbackPitch, it.loopStartMs, it.loopEndMs,
        )
    }

    val queueState: StateFlow<QueueState> = narrow(QueueState()) { QueueState(it.queue, it.queueKeys, it.queueIndex) }

    val look: StateFlow<PlayerLook> = narrow(PlayerLook()) { PlayerLook(it.meshColors, it.primaryColor, it.albumTheme) }

    /** The album page of a streamed song, looked up when the song does not carry its album (see [com.ikko.aura.source.StreamedAlbumResolver]). */
    suspend fun streamedAlbumRouteOf(track: Track): String? = albumResolver.get().routeOf(track)

    /** Resolves an artist name from the player's menu against the local library first (works offline). */
    fun localArtistIdByName(name: String): Long? {
        val target = com.ikko.aura.reco.ArtistNames.key(name)
        if (target.isEmpty()) return null
        return musicRepository.artists.value.firstOrNull { com.ikko.aura.reco.ArtistNames.key(it.name) == target }?.id
    }

    /** Whether YouTube Music is currently enabled for falling back to an online artist page. */
    fun isYtmEnabled(): Boolean = ytmClient.get().isEnabled()

    /** Les FLAC trouvés en ligne : ceux qui se téléchargent, et ceux qui se lisent (voir [com.ikko.aura.source.hifi.FlacFinds]). */
    val flacFound: StateFlow<Map<String, Track>> get() = flacFinds.found
    val flacPlayed: StateFlow<Map<String, Track>> get() = flacFinds.played
    fun rememberFlac(bySong: Map<String, Track>) = flacFinds.remember(bySong)

    /** Le titre des listes que joue [track] : lui-même, ou celui dont il est le FLAC en ligne. */
    fun songIdOf(track: Track?): String? = track?.id?.let(flacFinds::songOf)

    /** Le même, entier : c'est à lui que vont l'étoile, « J'aime » et les playlists. */
    suspend fun songOf(track: Track): Track {
        val id = flacFinds.songOf(track.id)
        return if (id == track.id) track
        else withContext(Dispatchers.IO) { runCatching { ytmLibrary.get().findById(id) }.getOrNull() } ?: track.copy(id = id)
    }

    init {
        // What plays leads to its album and its artist: their pages have their line as they open. Not for a song only skipped through.
        viewModelScope.launch {
            _uiState.map { it.currentTrack }.distinctUntilChanged { a, b -> a?.id == b?.id }.collectLatest { track ->
                if (track == null) return@collectLatest
                delay(1_500L)
                val facts = com.ikko.aura.data.PageFacts.shared ?: return@collectLatest
                track.remoteAlbumId?.let { facts.seen(com.ikko.aura.data.AlbumAsk(it, track.album, track.artist)) }
                facts.seen(com.ikko.aura.data.AlbumAsk("", "", track.artist))
            }
        }
    }

    /**
     * The songs of an album of an external source, by its reference (a YouTube Music playlist id, or `<source>:<id>`): what the
     * menu of an album that is not in the library acts on. Empty when the source does not answer.
     */
    suspend fun streamedAlbumTracks(ref: String): List<Track> = withContext(Dispatchers.IO) {
        runCatching {
            if (ref.contains(':')) {
                val source = ref.substringBefore(':')
                val id = ref.substringAfter(':')
                if (source == "jiosaavn") {
                    val raw = jioSaavnClient.get().albumDetails(id) ?: return@runCatching emptyList<Track>()
                    val title = com.ikko.aura.source.jiosaavn.JioSaavnTracks.unescape(raw.title)
                    raw.songs.mapIndexed { index, song ->
                        com.ikko.aura.source.jiosaavn.JioSaavnTracks.trackOf(song).copy(
                            album = title,
                            remoteAlbumId = ref,
                            albumId = com.ikko.aura.source.jiosaavn.jioSaavnAlbumId(id, song.id),
                            trackNumber = index + 1,
                        )
                    }
                } else {
                    val client = remoteSources.get().client(source) ?: return@runCatching emptyList<Track>()
                    val page = client.album(id)
                    page.songs.map { song ->
                        com.ikko.aura.source.remote.RemoteTracks.trackOf(
                            source, song.copy(albumId = id, album = page.album.title.ifEmpty { song.album }), client,
                        )
                    }
                }
            } else {
                ytmLibrary.get().albumNameOf(ref)?.let { (title, artist) -> ytmClient.get().rememberAlbumName(ref, title, artist) }
                ytmClient.get().album(ref).songs.map(com.ikko.aura.source.ytm.YtmLibrary::trackOf)
            }
        }.getOrDefault(emptyList())
    }

    /**
     * "Lancer la radio": the song plays at once, and what resembles it is added behind it as soon as a source has said what:
     * what JioSaavn and YouTube Music list as close to it, else the artist's other songs of the library.
     */
    fun startRadio(track: Track) {
        // The song plays at once; the artist's own songs and close candidates are gathered off the main thread.
        playQueue(listOf(track), 0)
        viewModelScope.launch(Dispatchers.IO) {
            val key = com.ikko.aura.reco.ArtistNames.primaryKey(track.artist)
            val ownNow = musicRepository.tracks.value.filter { it.id != track.id && isOfArtist(it, key) }.shuffled().take(8)
            val shown = ownNow.mapTo(hashSetOf(track.id)) { it.id }
            val own = runCatching { artistOwnSongs(track.artist) }.getOrDefault(emptyList()).filter { it.id !in shown }.shuffled()
            val close = ofSeedStyle(
                track.artist,
                runCatching { radioCandidates(track) }.getOrDefault(emptyList()).filter { it.id !in shown && !isOfArtist(it, key) },
            )
            // What the listener refused stays out (see RefusalGate): the songs and albums refused everywhere, the blocked artists among the
            // songs of others (the seed's own artist was asked for by name).
            val reco = recommendations.get()
            val refused = com.ikko.aura.reco.RefusalGate(emptySet(), reco.refusedSongIds.first(), reco.refusedAlbumKeys.first())
            val gate = com.ikko.aura.reco.RefusalGate(reco.blockedArtists.first().mapTo(HashSet()) { it.key }, refused.refusedSongs, refused.refusedAlbums)
            val more = (ownNow.filter(refused::allows) + com.ikko.aura.reco.RadioMix.mix(own.filter(refused::allows), close.filter(gate::allows)))
                .distinctBy { it.id }.take(RADIO_SIZE)
            if (more.isEmpty()) return@launch
            withContext(Dispatchers.Main) {
                // Not if something else was started meanwhile.
                if (_uiState.value.currentTrack?.id == track.id) {
                    addToQueue(more, origin = com.ikko.aura.reco.PlayOrigin.AUTOPLAY)
                }
            }
        }
    }

    /**
     * What a station goes on with, reduced to what is of the seed's style (see [com.ikko.aura.reco.StationCoherence]): the tags of the
     * seed's artist and of each artist proposed, from Last.fm (kept on the device), a few at a time.
     */
    private suspend fun ofSeedStyle(seedArtist: String, songs: List<Track>): List<Track> {
        if (songs.isEmpty()) return songs
        val gate = kotlinx.coroutines.sync.Semaphore(6)
        suspend fun tags(name: String): Set<String> = gate.withPermit {
            withTimeoutOrNull(6_000L) { runCatching { enricher.get().tagsOf(com.ikko.aura.reco.ArtistNames.askName(name)) }.getOrDefault(emptySet()) }.orEmpty()
        }
        val seedTags = tags(seedArtist)
        if (com.ikko.aura.reco.StyleFit.families(seedTags).isEmpty()) return songs
        val byKey = HashMap<String, Set<String>>()
        kotlinx.coroutines.coroutineScope {
            songs.distinctBy { com.ikko.aura.reco.ArtistNames.primaryKey(it.artist) }.take(STATION_ARTISTS_ASKED)
                .map { t -> async { com.ikko.aura.reco.ArtistNames.primaryKey(t.artist) to tags(t.artist) } }
                .awaitAll().forEach { (k, v) -> byKey[k] = v }
        }
        return com.ikko.aura.reco.StationCoherence.keep(seedTags, songs, { it.artist }, { byKey[it] })
    }

    /** Whether [t] is by the artist whose key is [key], as its first or second credit. */
    private fun isOfArtist(t: Track, key: String): Boolean =
        key.isNotEmpty() && key in com.ikko.aura.reco.ArtistNames.creditsOf(t.artist, t.title).take(2)

    /** The songs of [artist] the library and the sources have, so that their radio is theirs. */
    private suspend fun artistOwnSongs(artist: String): List<Track> {
        val key = com.ikko.aura.reco.ArtistNames.primaryKey(artist)
        val library = musicRepository.tracks.first().filter { isOfArtist(it, key) }
        val online = if (ytmClient.get().isEnabled()) {
            runCatching {
                ytmClient.get().artistSongs(com.ikko.aura.reco.ArtistNames.primary(artist, beforeAmpersand = true))
                    .map(com.ikko.aura.source.ytm.YtmLibrary::trackOf).filter { isOfArtist(it, key) }
            }.getOrDefault(emptyList())
        } else emptyList()
        return (library + online).distinctBy { com.ikko.aura.reco.TrackIdentity.key(it.title, it.artist) }
    }

    /**
     * The radio of one artist (a station of Home): their songs lead and play at once, with a little of what is close to them between
     * them. [found] is what the engine already found for it.
     */
    fun startArtistRadio(artist: String, found: List<Track>, context: String?) {
        val key = com.ikko.aura.reco.ArtistNames.primaryKey(artist)
        viewModelScope.launch(Dispatchers.IO) {
            val ownFound = found.filter { isOfArtist(it, key) }.distinctBy { it.id }
            // Their songs are looked for before the queue starts, when the engine found few: a queue started with what it had would be
            // other artists' after the first three, and the automix would fill it before the radio could add theirs.
            val extra = if (ownFound.size >= RADIO_OWN_ENOUGH) emptyList() else
                kotlinx.coroutines.withTimeoutOrNull(5_000L) { runCatching { artistOwnSongs(artist) }.getOrDefault(emptyList()) }.orEmpty()
            val own = (ownFound + extra).distinctBy { it.id }.shuffled()
            val others = ofSeedStyle(artist, found.filterNot { isOfArtist(it, key) }.distinctBy { it.id })
            val queue = com.ikko.aura.reco.RadioMix.mix(own, others).take(RADIO_SIZE)
            if (queue.isEmpty()) return@launch
            val shown = queue.mapTo(HashSet()) { it.id }
            withContext(Dispatchers.Main) { playQueue(queue, 0, context = context) }
            // A little of what is close to them, from the source, behind it.
            val close = ofSeedStyle(
                artist,
                runCatching { radioCandidates(queue.first()) }.getOrDefault(emptyList()).filter { it.id !in shown && !isOfArtist(it, key) }.distinctBy { it.id },
            ).take(RADIO_SIZE / 2)
            if (close.isEmpty()) return@launch
            withContext(Dispatchers.Main) {
                // Not if something else was started meanwhile.
                if (_uiState.value.currentTrack?.id in shown) addToQueue(close)
            }
        }
    }

    private suspend fun radioCandidates(t: Track): List<Track> {
        fun clean(list: List<Track>): List<Track> = list.filter { track ->
            !com.ikko.aura.reco.Eligibility.isJunkArtist(track.artist) &&
                !com.ikko.aura.reco.authority.CompilationTitles.matches(track.title)
        }
        if (t.id.startsWith("jiosaavn:")) {
            return clean(jioSaavnClient.get().recommendationsOrThrow(t.id.substringAfter(':')).map(com.ikko.aura.source.jiosaavn.JioSaavnTracks::trackOf))
        }
        if (ytmClient.get().isEnabled()) {
            val videoId = if (t.id.startsWith("ytm:")) t.id.substringAfter(':')
            else ytmClient.get().search("${t.title} ${t.artist}").songs.firstOrNull()?.videoId
            if (videoId != null) {
                val related = clean(ytmClient.get().related(videoId).map(com.ikko.aura.source.ytm.YtmLibrary::trackOf))
                if (related.isNotEmpty()) return related
            }
        }
        val library = musicRepository.tracks.first()
        return library.filter { it.artist == t.artist }.shuffled() + library.shuffled().take(RADIO_SIZE)
    }

    /** The songs of Favoris: the star of the player, of the lists and of the menus. Starring a song is liking it, one and the same thing. */
    val favoriteTrackIds: StateFlow<Set<String>> = playlistRepository.favoriteTrackIds
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** One star after the other: two quick presses end as the second one asked. */
    private val starring = kotlinx.coroutines.sync.Mutex()

    /** The albums liked as a whole, by every key each answers to (see [com.ikko.aura.reco.AlbumKeys]). */
    val likedAlbumKeys: StateFlow<Set<String>> = flow { emitAll(recommendations.get().likedAlbumKeys) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** Likes an album as a whole, or takes the like back: it counts for the album even when none of its songs is known. */
    fun toggleLikeAlbum(ref: String?, title: String, artist: String, tracks: List<Track>) {
        viewModelScope.launch {
            if (com.ikko.aura.reco.AlbumKeys.of(ref, title, artist).any { it in likedAlbumKeys.value }) recommendations.get().unlikeAlbum(ref, title, artist, tracks)
            else recommendations.get().likeAlbum(ref, title, artist, tracks, listeningContext)
        }
    }

    /** Adds any song to Favoris, or takes it out: it counts for taste, and the like goes with the star. */
    fun toggleFavoriteOf(track: Track) {
        val favorite = track.id !in favoriteTrackIds.value
        viewModelScope.launch { star(track, favorite) }
    }

    private suspend fun star(track: Track, favorite: Boolean) = starring.withLock {
        if (favorite) recommendations.get().like(track, listeningContext) else recommendations.get().unlike(track)
    }

    /** "Je n'aime pas": the song is not proposed again. */
    fun dislike(track: Track) {
        viewModelScope.launch { recommendations.get().dislike(songOf(track), listeningContext) }
    }

    /** "Je n'aime pas" on an album of a source: all its songs, and the album itself, are not proposed again. */
    fun dislikeAlbum(ref: String?, title: String, artist: String, tracks: List<Track>, page: suspend () -> List<Track> = { emptyList() }) {
        viewModelScope.launch { recommendations.get().dislikeAlbum(ref, title, artist, tracks, listeningContext, page) }
    }

    /** What was just refused: the message at the foot of the screen, and its two answers. */
    val refusal: kotlinx.coroutines.flow.Flow<com.ikko.aura.reco.Refusal?> = flow { emitAll(recommendations.get().refusal) }
    fun takeBackRefusal(refusal: com.ikko.aura.reco.Refusal) { viewModelScope.launch { recommendations.get().takeBack(refusal.id) } }
    fun blockRefusedArtist(refusal: com.ikko.aura.reco.Refusal) {
        val name = refusal.artist ?: return
        viewModelScope.launch { recommendations.get().refuseArtist(name) }
    }

    /** "Je n'aime pas" in the player: the song goes at once, is never proposed again, and counts against it in the profile. */
    fun dislikeCurrent() {
        val track = _uiState.value.currentTrack ?: return
        dislike(track)
        skipGuard.pressedNext(nowMs())
        playerController.skipNext()
    }

    /** Isolated from [uiState] so only the composables that display the seek bar and lyrics subscribe. */
    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    /** Isolated for the same reason: only [WavyProgressBar] and the lyrics clock need it. */
    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    /** Wakes the position ticker below at once, rather than at the end of its paused sleep. */
    private val tickerWake = Channel<Unit>(Channel.CONFLATED)

    /** The song a queue just asked for, until the player names it: what it names before is the old song (see [PendingQueueGuard]). */
    private val queueGuard = PendingQueueGuard()
    private val skipGuard = SkipRegressionGuard()
    /** Short optimistic window after a user Play/Pause tap so the morph starts on frame 0 without bouncing on stale IPC. */
    private var optimisticPlayingUntilMs = 0L
    private var optimisticPlayingValue = false
    private fun nowMs() = android.os.SystemClock.elapsedRealtime()

    /** What the screens show of "playing": not interrupted by the moment the player loads the next song (see [shownAsPlaying]). */
    private fun syncShownPlaying(player: Player, isPlaying: Boolean) {
        val shown = shownAsPlaying(isPlaying, player.playWhenReady, player.playbackState) || queueGuard.isExpecting(nowMs())
        val now = nowMs()
        if (now < optimisticPlayingUntilMs) {
            if (shown == optimisticPlayingValue) {
                optimisticPlayingUntilMs = 0L
            } else {
                return
            }
        }
        _uiState.update { if (it.isPlaying == shown) it else it.copy(isPlaying = shown) }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            boundPlayer?.let { syncShownPlaying(it, isPlaying) } ?: _uiState.update { it.copy(isPlaying = isPlaying) }
            tickerWake.trySend(Unit)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            _uiState.update { it.copy(isBuffering = playbackState == Player.STATE_BUFFERING) }
            // Leaving the loading of a song for the end or for nothing (an error): no "is playing" change follows, and the screens
            // that were kept on "playing" for the loading must now say it is not.
            boundPlayer?.let { syncShownPlaying(it, it.isPlaying) }
            if (playbackState == Player.STATE_ENDED && _uiState.value.autoplaySimilar) {
                refillFoundNothingAtMs = 0L
                refillIfNeeded(force = true)
            }
            tickerWake.trySend(Unit)
        }

        // Told just before the item changes: where the song being left actually stopped. With the ticker slowed down in
        // the background, this keeps what the listening history records of it exact.
        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            val leaving = oldPosition.mediaItem?.mediaId ?: return
            if (leaving != newPosition.mediaItem?.mediaId && leaving == _uiState.value.currentTrack?.id) {
                _positionMs.value = oldPosition.positionMs.coerceAtLeast(0L)
            }
        }

        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
            tickerWake.trySend(Unit)
            val player = boundPlayer ?: return
            val rawIndex = player.currentMediaItemIndex
            val mediaId = mediaItem?.mediaId ?: player.currentMediaItem?.mediaId
            if (queueGuard.isStale(mediaId, nowMs())) return
            val queue = _uiState.value.queue
            // When lazyQueue is chunk-loading a large queue, ExoPlayer's index is window-local;
            // resolve the true index in [queue] by mediaId so queueIndex never resets to 0.
            val index = if (queue.getOrNull(rawIndex)?.id == mediaId) {
                rawIndex
            } else if (mediaId != null) {
                queue.indexOfFirst { it.id == mediaId }.takeIf { it >= 0 } ?: rawIndex
            } else {
                rawIndex
            }
            if (skipGuard.isStale(index, _uiState.value.queueIndex, queue.lastIndex, nowMs())) return
            val track = queue.getOrNull(index)?.takeIf { mediaId == null || it.id == mediaId }
                ?: queue.firstOrNull { it.id == mediaId }
            if (track == null) return
            if (track.id == _uiState.value.currentTrack?.id && index == _uiState.value.queueIndex) {
                // Even if reconcileCurrentItem already updated currentTrack, ensure Autoplay checks the new queue tail.
                refillIfNeeded()
                return
            }
            clearAbLoop()
            _uiState.update {
                it.copy(
                    currentTrack = track,
                    queueIndex = index.coerceIn(0, (it.queue.size - 1).coerceAtLeast(0)),
                ).withTrackPalette(track)
            }
            refillIfNeeded()
            _positionMs.value = 0L
            _durationMs.value = player.duration.takeIf { it > 0L && it != androidx.media3.common.C.TIME_UNSET }
                ?: track.durationMs.coerceAtLeast(0L)
            extractPalette(track, recordPlayed = true)
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            // Intentionally no-op: ExoPlayer's internal shuffle mode is kept disabled.
            // Queue-based shuffle state is managed directly via PlayerViewModel.
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            _uiState.update { it.copy(repeatMode = repeatMode.toRepeatMode()) }
        }
    }

    init {
        // A download queue the process was killed in the middle of picks up again.
        // Not needed for the first screen: waits for cold-start UI to settle.
        viewModelScope.launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
            com.ikko.aura.startup.FirstFrame.await()
            delay(com.ikko.aura.startup.StartupBackground.WARMUP_DELAY_MS)
            // Les FLAC téléchargés comme des titres à part retrouvent leur titre et son album, avant que la file ne reprenne.
            runCatching { ytmDownloads.get().gatherFlac() }.onFailure { android.util.Log.w("YtmDownloads", "FLAC non rangés", it) }
            runCatching { ytmDownloads.get().resume() }
            // Then the covers of the songs downloaded before covers were kept with them (see YtmDownloads.pinMissingCovers).
            delay(20_000L)
            runCatching { ytmDownloads.get().pinMissingCovers() }
        }
        viewModelScope.launch {
            // No connection after the retries (see PlayerController): nothing to observe, and not a crash.
            val player = try {
                playerController.awaitPlayer()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                return@launch
            }
            boundPlayer = player
            // Listening and ticking start now. Rebuilding the queue may wait for the device's first scan (when it holds
            // local files), and the screens must not wait with it.
            player.addListener(playerListener)
            // A screen coming back into view wants the position now, not at the end of the background sleep.
            launch {
                _positionMs.subscriptionCount.collect { if (it > 0) tickerWake.trySend(Unit) }
            }
            launch {
                adoptExistingQueue(player)
                restoreSavedQueue(player)
            }
            // One continuous ticker for the ViewModel's lifetime rather than one restarted from
            // onIsPlayingChanged: isPlaying only flips on genuine play/pause, not on every track
            // change (seekToNextMediaItem keeps it true throughout), so an event-triggered ticker
            // only ever starts once per app session — any race that drops that single start (e.g.
            // a transient buffering blip right at the first play() call) leaves position frozen
            // for the rest of the session with no further event to recover it.
            //
            // Paused, or with no screen showing the position (app in the background), it does not wake twice a second: it
            // sleeps until the player says something changed, or a screen starts watching again. See [PositionTickPolicy].
            PositionTickPolicy.run(
                isPlaying = { player.isPlaying },
                watched = { _positionMs.subscriptionCount.value > 0 },
                wake = tickerWake,
            ) {
                val expectedId = _uiState.value.currentTrack?.id
                val playerMediaId = player.currentMediaItem?.mediaId
                if (expectedId == null || playerMediaId == expectedId) {
                    _positionMs.value = player.currentPosition.coerceAtLeast(0L)
                    val dur = player.duration
                    if (dur > 0L && dur != androidx.media3.common.C.TIME_UNSET) {
                        _durationMs.value = dur
                    }
                }
                reconcileCurrentItem(player)
                listenGate.onTick(player.isPlaying, nowMs())?.let(recentlyPlayedTracker::recordShortcut)
            }
        }
        viewModelScope.launch {
            settingsStore.automixEnabled.collect { enabled ->
                _uiState.update { it.copy(automixEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            var wasOn: Boolean? = null
            settingsStore.autoplaySimilarEnabled.collect { enabled ->
                _uiState.update { it.copy(autoplaySimilar = enabled) }
                // Turned on mid-queue: reset cooldown and immediately populate similar tracks if none are queued yet.
                if (enabled) {
                    refillFoundNothingAtMs = 0L
                    val cur = _uiState.value
                    val hasUpcomingAutoplay = (cur.queueIndex + 1 until cur.queue.size).any { cur.queueKeys.keyAt(it) in cur.autoplayKeys }
                    refillIfNeeded(force = !hasUpcomingAutoplay)
                }
                // Turned off: what it had added and has not played yet goes (the song playing goes on). Not at start-up, where the setting is only read.
                if (wasOn == true && !enabled) removeUpcomingRecommendations()
                wasOn = enabled
            }
        }
        // Reactive safety net: whenever Autoplay is ON and the active track, queue index, queue size,
        // or upcoming autoplay count changes (startup restore, natural advance, Automix crossfade, skip,
        // removal, or cold-start DataStore race), ensure similar tracks are refilled automatically.
        viewModelScope.launch {
            _uiState
                .map { s ->
                    val upcomingAuto = if (s.autoplayKeys.isEmpty() || s.queue.isEmpty()) 0
                    else (s.queueIndex + 1 until s.queue.size).count { s.queueKeys.keyAt(it) in s.autoplayKeys }
                    Triple(s.autoplaySimilar, s.currentTrack?.id, Triple(s.queueIndex, s.queue.size, upcomingAuto))
                }
                .distinctUntilChanged()
                .collect { (enabled, trackId, _) ->
                    if (enabled && trackId != null) {
                        refillIfNeeded()
                    }
                }
        }
        viewModelScope.launch {
            settingsStore.shuffleEnabled.collect { enabled ->
                _uiState.update { it.copy(shuffleEnabled = enabled) }
            }
        }
        // The heart shows whether the track playing is in Favoris — for each track, and kept on disk. It used to be
        // a flag in memory only, the same for every track and gone when the app closed.
        viewModelScope.launch {
            kotlinx.coroutines.flow.combine(
                _uiState.map { songIdOf(it.currentTrack) }.distinctUntilChanged(),
                playlistRepository.favoriteTrackIds,
            ) { id, favorites -> id != null && id in favorites }
                .collect { favorite -> _uiState.update { it.copy(isFavorite = favorite) } }
        }
        viewModelScope.launch {
            audioOutputMonitor.state.collect { output ->
                _uiState.update { it.copy(audioOutput = output) }
            }
        }
    }

    private fun reconcileCurrentItem(player: Player) {
        val mediaId = player.currentMediaItem?.mediaId ?: return
        if (queueGuard.isStale(mediaId, nowMs())) return
        val state = _uiState.value
        val rawIndex = player.currentMediaItemIndex
        val index = if (state.queue.getOrNull(rawIndex)?.id == mediaId) {
            rawIndex
        } else {
            state.queue.indexOfFirst { it.id == mediaId }.takeIf { it >= 0 } ?: return
        }
        val track = state.queue.getOrNull(index) ?: return
        if (skipGuard.isStale(index, state.queueIndex, state.queue.lastIndex, nowMs())) return
        if (track.id == state.currentTrack?.id && index == state.queueIndex) return
        _uiState.update {
            it.copy(
                currentTrack = track,
                queueIndex = index,
            ).withTrackPalette(track)
        }
        _positionMs.value = player.currentPosition.coerceAtLeast(0L)
        val dur = player.duration
        _durationMs.value = if (dur > 0L && dur != androidx.media3.common.C.TIME_UNSET) dur else track.durationMs.coerceAtLeast(0L)
        extractPalette(track, recordPlayed = true)
        refillIfNeeded()
    }

    /**
     * Rebuilds this view model's picture of the queue from whatever the player is already doing.
     *
     * The service outlives the UI: close Aura while a track is playing and the foreground service
     * keeps going, but the activity — and this view model with it — is built again from nothing on
     * the way back. [queue] was in memory only, so it came back empty, [currentTrack] stayed null,
     * and the pill never appeared over music that was audibly still playing. Nothing short of
     * starting a new queue brought it back.
     *
     * The player's media items carry ids, not tracks, so they are resolved against the library.
     * That waits for the first scan to land — hence [MusicRepository.tracks]'s first non-empty
     * emission rather than a snapshot, which on a cold start is empty for a second or two.
     */
    private suspend fun adoptExistingQueue(player: Player) {
        if (player.mediaItemCount == 0) return
        val ids = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
        // Which of them the automatic playback added (the player's items carry it): kept, so the queue's list can set them apart.
        val addedByAutoplay = (0 until player.mediaItemCount).map {
            player.getMediaItemAt(it).mediaMetadata.extras?.getString(com.ikko.aura.player.ListenExtras.ORIGIN) == com.ikko.aura.reco.PlayOrigin.AUTOPLAY.name
        }
        val byId = resolveQueueEntries(
            ids = ids,
            idOf = Track::id,
            streamed = { ytmLibrary.get().songsOf(it) },
            local = { musicRepository.awaitScannedTracks() },
        )
        // This view model's queue mirrors the player's position for position, so an item the library does not know
        // (a file deleted since the queue was written) is taken out of the player as well, not just left out here:
        // dropped on this side only, every index after it would point at the wrong track.
        ids.indices.reversed().filter { ids[it] !in byId }.forEach { player.removeMediaItem(it) }
        val queue = ids.mapNotNull { byId[it] }
        if (queue.isEmpty()) return
        val index = player.currentMediaItemIndex.coerceIn(0, queue.lastIndex)
        val keys = entryKeys.fresh(queue.size)
        originalQueue = queue
        originalQueueKeys = keys
        // The entries that stayed, in order, are the ones `queue` holds: their flags, the same way.
        val keptFlags = ids.indices.filter { ids[it] in byId }.map { addedByAutoplay[it] }
        val track = queue[index]
        _uiState.update {
            it.copy(
                queue = queue,
                queueKeys = keys,
                autoplayKeys = keys.filterIndexed { i, _ -> keptFlags.getOrNull(i) == true }.toSet(),
                queueIndex = index,
                currentTrack = track,
                isPlaying = player.isPlaying,
            ).withTrackPalette(track)
        }
        _positionMs.value = player.currentPosition.coerceAtLeast(0L)
        _durationMs.value = player.duration.coerceAtLeast(0L)
        queue[index].let(::extractPalette)
        refillIfNeeded()
    }

    /**
     * Brings back the queue that was playing when the process was killed — loaded and paused where it was left, as the
     * pill and the lock-screen notification show it — when the player has nothing of its own to adopt.
     *
     * Resolved against the library first, then handed to the player and kept here as the very same list: what the
     * library no longer has is left out of both, so the two stay in step. Waits for the first scan like
     * [adoptExistingQueue].
     */
    private suspend fun restoreSavedQueue(player: Player) {
        if (player.mediaItemCount > 0) return
        val saved = queueSnapshotStore.read() ?: return
        val byId = resolveQueueEntries(
            ids = saved.items.map { it.id },
            idOf = Track::id,
            streamed = { ytmLibrary.get().songsOf(it) },
            local = { musicRepository.awaitScannedTracks() },
        )
        val snapshot = saved.surviving { it in byId } ?: return
        // Something may have started playing while the library was loading (a media button, say): that is the queue
        // then, and not this one — adopted here, since the first look found the player empty.
        if (player.mediaItemCount > 0) {
            adoptExistingQueue(player)
            return
        }
        val queue = snapshot.items.mapNotNull { byId[it.id] }
        if (queue.size != snapshot.items.size) return
        val track = queue[snapshot.index]
        val keys = entryKeys.fresh(queue.size)
        originalQueue = queue
        originalQueueKeys = keys
        _uiState.update {
            it.copy(
                queue = queue,
                queueKeys = keys,
                autoplayKeys = keys.filterIndexed { i, _ -> snapshot.items[i].autoplay }.toSet(),
                queueIndex = snapshot.index,
                currentTrack = track,
                isPlaying = false,
                shuffleEnabled = snapshot.shuffle,
                repeatMode = snapshot.repeat.toRepeatMode(),
            ).withTrackPalette(track)
        }
        _positionMs.value = snapshot.positionMs
        _durationMs.value = track.durationMs
        playerController.restoreQueue(queue, snapshot.index, snapshot.positionMs, snapshot.shuffle, snapshot.repeat, autoplay = { snapshot.items[it].autoplay })
        extractPalette(track)
        refillIfNeeded()
    }

    /** Streamed songs of a queue are remembered as they enter it, so a playlist, a heart or a restored queue can name them. */
    private fun rememberStreamed(tracks: List<Track>) {
        viewModelScope.launch(Dispatchers.IO) {
            if (tracks.none(YtmLibrary::isStreamed)) return@launch
            runCatching { ytmLibrary.get().remember(tracks) }
        }
    }

    /** The streamed songs kept in the library. */
    val keptStreamedIds: StateFlow<Set<String>> = flow { emitAll(ytmLibrary.get().observeKeptIds()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** Remembered first when a streamed song is about to be named by something else (the add-to-playlist dialog). */
    suspend fun rememberForUse(tracks: List<Track>) = withContext(Dispatchers.IO) { runCatching { ytmLibrary.get().remember(tracks) } }

    /** Whether [track] (the song it is of, when a FLAC plays in its place) is in the library: a streamed one only met is not. */
    fun inLibrary(track: Track): kotlinx.coroutines.flow.Flow<Boolean> = flow {
        val id = songOf(track).id
        emitAll(keptStreamedIds.map { id in it })
    }.distinctUntilChanged()

    /** Puts the song playing in the library. One the app already knows is only marked: its genre, its year and its place on the album stay. */
    suspend fun addToLibrary(track: Track) = withContext(Dispatchers.IO) {
        val song = songOf(track)
        runCatching {
            val library = ytmLibrary.get()
            if (!song.id.startsWith("jiosaavn:") && library.findById(song.id) != null) library.keepKnown(listOf(song.id)) else library.keep(listOf(song))
        }
    }

    suspend fun canAddAlbum(ref: String): Boolean = withContext(Dispatchers.IO) { runCatching { ytmLibrary.get().canAddAlbum(ref) }.getOrDefault(true) }

    fun keepStreamed(tracks: List<Track>) {
        viewModelScope.launch(Dispatchers.IO) { runCatching { ytmLibrary.get().keep(tracks) } }
    }

    /** Taking a streamed song out of the library takes its downloaded file with it. */
    fun unkeepStreamed(tracks: List<Track>) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { ytmDownloads.get().remove(tracks.map { it.id }) }
            runCatching { ytmLibrary.get().unkeep(tracks.map { it.id }) }
        }
    }

    /** Every streamed song's download state, for the pages that show it. */
    val downloadStates: StateFlow<Map<String, com.ikko.aura.source.ytm.DownloadEntry>> =
        flow { emitAll(ytmDownloads.get().entries) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, com.ikko.aura.source.ytm.DownloadsNotRead)

    /** Télécharge pour chaque titre (le second) le FLAC trouvé ailleurs (le premier). */
    fun downloadFlac(pairs: List<Pair<Track, Track>>) {
        viewModelScope.launch(Dispatchers.IO) { runCatching { ytmDownloads.get().enqueueFlac(pairs) } }
    }

    /** Redemande les FLAC de ces titres qui n'ont pas abouti. */
    fun retryFlac(tracks: List<Track>) {
        viewModelScope.launch(Dispatchers.IO) { runCatching { ytmDownloads.get().retryFlac(tracks.map { it.id }) } }
    }

    /** Télécharge ces titres comme l'app les donne à écouter : en FLAC pour ceux dont un FLAC est connu, en qualité ordinaire pour les autres. */
    fun downloadBest(tracks: List<Track>) {
        val found = flacFinds.found.value
        val (flac, plain) = tracks.partition { it.id in found && downloadStates.value[it.id]?.onDevice != true }
        if (flac.isNotEmpty()) downloadFlac(flac.map { found.getValue(it.id) to it })
        if (plain.isNotEmpty()) downloadStreamed(plain)
    }

    fun downloadStreamed(tracks: List<Track>) {
        viewModelScope.launch(Dispatchers.IO) { runCatching { ytmDownloads.get().enqueue(tracks) } }
    }

    /** Only the downloaded files go: the songs stay in the library, as streams, and can be downloaded again. */
    fun removeDownloadFiles(tracks: List<Track>) {
        viewModelScope.launch(Dispatchers.IO) { runCatching { ytmDownloads.get().remove(tracks.map { it.id }) } }
    }

    fun playQueue(
        tracks: List<Track>,
        startIndex: Int,
        shuffle: Boolean = false,
        context: String? = null,
        alreadyShuffled: Boolean = false,
        /** The Home shortcut this queue comes from ([com.ikko.aura.data.RecentShortcutKey]): it joins Home's 4 once heard for a while. */
        shortcut: String? = null,
    ) {
        if (tracks.isEmpty()) return
        clearAbLoop()
        skipGuard.pressedOther()
        listeningContext = context
        val safeStartIndex = startIndex.coerceIn(0, tracks.lastIndex)
        val startTrack = tracks[safeStartIndex]
        val from = if (shortcut == RecentShortcutKey.ALBUM_OF_START) startTrack.albumShortcut() else shortcut
        // Another song of the same page goes on with the same listening.
        if (from != listeningShortcut) listenGate.reset()
        listeningShortcut = from
        queueGuard.expect(startTrack.id, nowMs())
        _positionMs.value = 0L
        _durationMs.value = startTrack.durationMs.coerceAtLeast(0L)

        // Fast path: tapping another track in the exact same queue (e.g. Morceaux) — even after
        // Autoplay appended recommendations to the tail — skips reallocating 2,000+ entryKeys and
        // preserves autoplay recommendations while seeking in place.
        val currentQueue = _uiState.value.queue
        val sameQueue = (originalQueue === tracks && currentQueue === tracks) ||
            (sourceQueueRef === tracks && currentQueue.size >= tracks.size && currentQueue.getOrNull(safeStartIndex)?.id == startTrack.id)
        if (!shuffle && !alreadyShuffled && !_uiState.value.shuffleEnabled && sameQueue) {
            _uiState.update {
                it.copy(
                    currentTrack = startTrack,
                    isPlaying = true,
                    queueIndex = safeStartIndex,
                ).withTrackPalette(startTrack)
            }
            extractPalette(startTrack, recordPlayed = true)
            if (playerController.canSeekQueueIndex(safeStartIndex)) {
                playerController.seekToQueueIndex(safeStartIndex)
            } else {
                playerController.playQueue(tracks, safeStartIndex, context = context)
            }
            refillFoundNothingAtMs = 0L
            refillIfNeeded()
            return
        }

        rememberStreamed(tracks)
        queueEpoch++
        refillJob?.cancel()
        refillJob = null
        refilling = false
        pendingRefillAfterFlight = false
        refillFoundNothingAtMs = 0L
        originalQueue = tracks
        sourceQueueRef = if (shuffle) null else tracks
        val sameSizeKeys = originalQueueKeys.size == tracks.size
        val keys = if (sameSizeKeys) originalQueueKeys else entryKeys.fresh(tracks.size)
        originalQueueKeys = keys

        if (shuffle) {
            val newQueue: List<Track>
            val newKeys: List<Long>
            val newIndex: Int
            if (alreadyShuffled) {
                newQueue = tracks
                newKeys = keys
                newIndex = safeStartIndex
            } else {
                val startKey = keys[safeStartIndex]
                val remainderIndices = tracks.indices.filter { it != safeStartIndex }.shuffled()
                newQueue = listOf(startTrack) + remainderIndices.map { tracks[it] }
                newKeys = listOf(startKey) + remainderIndices.map { keys[it] }
                newIndex = 0
            }
            _uiState.update {
                it.copy(
                    currentTrack = startTrack,
                    isPlaying = true,
                    queue = newQueue,
                    queueKeys = newKeys,
                    autoplayKeys = emptySet(),
                    autoplayLoading = false,
                    queueIndex = newIndex,
                    shuffleEnabled = true,
                ).withTrackPalette(startTrack)
            }
            extractPalette(startTrack, recordPlayed = true)
            viewModelScope.launch { settingsStore.setShuffleEnabled(true) }
            playerController.playQueue(newQueue, newIndex, context = context)
            refillIfNeeded()
        } else {
            _uiState.update {
                it.copy(
                    currentTrack = startTrack,
                    isPlaying = true,
                    queue = tracks,
                    queueKeys = keys,
                    autoplayKeys = emptySet(),
                    autoplayLoading = false,
                    queueIndex = safeStartIndex,
                    shuffleEnabled = false,
                ).withTrackPalette(startTrack)
            }
            extractPalette(startTrack, recordPlayed = true)
            viewModelScope.launch { settingsStore.setShuffleEnabled(false) }
            playerController.playQueue(tracks, safeStartIndex, context = context)
            refillIfNeeded()
        }
    }

    fun playShuffled(tracks: List<Track>, startIndex: Int? = null, context: String? = null, shortcut: String? = null) {
        if (tracks.isEmpty()) return
        val start = startIndex?.takeIf { it in tracks.indices } ?: tracks.indices.random()
        playQueue(tracks, start, shuffle = true, context = context, shortcut = shortcut)
    }

    /** Plays an external audio URI opened via `ACTION_VIEW` ("Ouvrir avec Wisp"). */
    fun playExternalUri(uri: android.net.Uri) {
        viewModelScope.launch {
            val track = withContext(Dispatchers.IO) {
                val retriever = android.media.MediaMetadataRetriever()
                try {
                    retriever.setDataSource(appContext, uri)
                    val title = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_TITLE)
                        ?.takeIf { it.isNotBlank() }
                        ?: uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')
                        ?: "Fichier audio"
                    val artist = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST)
                        ?.takeIf { it.isNotBlank() } ?: "Artiste inconnu"
                    val album = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ALBUM)
                        ?.takeIf { it.isNotBlank() } ?: "Fichier externe"
                    val durationMs = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull() ?: 0L
                    Track(
                        id = "ext:$uri",
                        title = title,
                        artist = artist,
                        album = album,
                        artistId = -1L,
                        albumId = -1L,
                        artworkUri = null,
                        contentUri = uri,
                        durationMs = durationMs,
                    )
                } catch (_: Exception) {
                    Track(
                        id = "ext:$uri",
                        title = uri.lastPathSegment?.substringAfterLast('/') ?: "Fichier audio",
                        artist = "Artiste inconnu",
                        album = "Fichier externe",
                        artistId = -1L,
                        albumId = -1L,
                        artworkUri = null,
                        contentUri = uri,
                        durationMs = 0L,
                    )
                } finally {
                    runCatching { retriever.release() }
                }
            }
            playQueue(listOf(track), 0)
        }
    }

    private var abLoopJob: Job? = null

    fun setPlaybackSpeed(speed: Float) {
        val s = speed.coerceIn(0.5f, 2.0f)
        val p = _uiState.value.playbackPitch
        _uiState.update { it.copy(playbackSpeed = s) }
        playerController.setPlaybackParameters(s, p)
    }

    fun setPlaybackPitch(pitch: Float) {
        val p = pitch.coerceIn(0.75f, 1.25f)
        val s = _uiState.value.playbackSpeed
        _uiState.update { it.copy(playbackPitch = p) }
        playerController.setPlaybackParameters(s, p)
    }

    fun resetSpeedPitch() {
        _uiState.update { it.copy(playbackSpeed = 1f, playbackPitch = 1f) }
        playerController.setPlaybackParameters(1f, 1f)
    }

    fun setLoopPointA() {
        val a = livePositionMs().coerceAtLeast(0L)
        val existingB = _uiState.value.loopEndMs
        val keepB = existingB?.takeIf { it > a + 500L }
        _uiState.update { it.copy(loopStartMs = a, loopEndMs = keepB) }
        if (keepB == null) abLoopJob?.cancel() else startAbLoopJob(a, keepB)
    }

    fun setLoopPointB() {
        val b = livePositionMs().coerceAtLeast(0L)
        val a = _uiState.value.loopStartMs ?: 0L
        if (b <= a + 500L) return
        _uiState.update { it.copy(loopStartMs = a, loopEndMs = b) }
        startAbLoopJob(a, b)
    }

    fun clearAbLoop() {
        abLoopJob?.cancel()
        abLoopJob = null
        if (_uiState.value.loopStartMs != null || _uiState.value.loopEndMs != null) {
            _uiState.update { it.copy(loopStartMs = null, loopEndMs = null) }
        }
    }

    private fun startAbLoopJob(startMs: Long, endMs: Long) {
        abLoopJob?.cancel()
        abLoopJob = viewModelScope.launch {
            while (isActive) {
                val p = boundPlayer
                if (p != null && p.isPlaying && p.currentPosition >= endMs) {
                    p.seekTo(startMs)
                }
                delay(120L)
            }
        }
    }

    private fun applyOptimisticTrackSwitch(targetIndex: Int): Track? {
        val state = _uiState.value
        val track = state.queue.getOrNull(targetIndex) ?: return null
        clearAbLoop()
        queueGuard.expect(track.id, nowMs())
        _uiState.update {
            it.copy(
                currentTrack = track,
                queueIndex = targetIndex.coerceIn(0, (it.queue.size - 1).coerceAtLeast(0)),
            ).withTrackPalette(track)
        }
        _positionMs.value = 0L
        _durationMs.value = track.durationMs.coerceAtLeast(0L)
        refillIfNeeded()
        extractPalette(track, recordPlayed = true)
        return track
    }

    fun togglePlayPause() {
        queueGuard.clear()
        val targetPlaying = !_uiState.value.isPlaying
        optimisticPlayingValue = targetPlaying
        optimisticPlayingUntilMs = nowMs() + 450L
        _uiState.update { it.copy(isPlaying = targetPlaying) }
        playerController.togglePlayPause()
    }
    fun skipNext() {
        val state = _uiState.value
        val nextIndex = when {
            state.queueIndex + 1 < state.queue.size -> state.queueIndex + 1
            state.repeatMode == RepeatMode.ALL && state.queue.isNotEmpty() -> 0
            else -> -1
        }
        skipGuard.pressedNext(nowMs())
        if (nextIndex >= 0 && playerController.canSeekQueueIndex(nextIndex) && applyOptimisticTrackSwitch(nextIndex) != null) {
            playerController.seekToQueueIndex(nextIndex)
        } else {
            playerController.skipNext()
        }
    }

    fun skipPrevious() {
        // A press that only starts the song again (past the first seconds) goes nowhere: nothing to guard.
        if (playerController.previousRestartsSong()) {
            skipGuard.pressedOther()
            _positionMs.value = 0L
            playerController.skipPrevious()
            return
        }
        val state = _uiState.value
        val prevIndex = when {
            state.queueIndex > 0 -> state.queueIndex - 1
            state.repeatMode == RepeatMode.ALL && state.queue.isNotEmpty() -> state.queue.lastIndex
            else -> -1
        }
        skipGuard.pressedPrevious(nowMs())
        if (prevIndex >= 0 && playerController.canSeekQueueIndex(prevIndex) && applyOptimisticTrackSwitch(prevIndex) != null) {
            playerController.seekToQueueIndex(prevIndex)
        } else {
            playerController.skipPrevious()
        }
    }
    fun seekTo(positionMs: Long) {
        // Against the player's own length for the track now loaded, not the one last copied into the UI state.
        val length = boundPlayer?.duration?.takeIf { it > 0L && it != androidx.media3.common.C.TIME_UNSET }
        val target = if (length != null) positionMs.coerceIn(0L, length - 1L) else positionMs.coerceAtLeast(0L)
        playerController.seekTo(target)
        _positionMs.value = target
        if (length != null) _durationMs.value = length
    }

    /**
     * Automix, from the player rather than only from Réglages. It changes how the *next* track
     * arrives, which is a decision you make while listening, not while configuring.
     */
    /** The queue goes on with similar music when few songs are left (the radio button of the queue), or stops where it ends. */
    fun toggleAutoplaySimilar() {
        viewModelScope.launch { settingsStore.setAutoplaySimilarEnabled(!_uiState.value.autoplaySimilar) }
    }

    fun toggleAutomix() {
        viewModelScope.launch { settingsStore.setAutomixEnabled(!_uiState.value.automixEnabled) }
    }

    fun toggleShuffle() {
        sourceQueueRef = null
        val state = _uiState.value
        val currentQueue = state.queue
        if (currentQueue.isEmpty()) return
        val currentIndex = state.queueIndex
        val upcomingStart = currentIndex + 1
        val willEnable = !state.shuffleEnabled

        if (willEnable) {
            if (originalQueue.isEmpty() || originalQueue.size != currentQueue.size) {
                originalQueue = currentQueue
                originalQueueKeys = state.queueKeys
            }
            if (upcomingStart < currentQueue.size) {
                val pastAndCurrent = currentQueue.take(upcomingStart)
                val pastAndCurrentKeys = state.queueKeys.take(upcomingStart)

                val upcoming = currentQueue.drop(upcomingStart)
                val upcomingKeys = state.queueKeys.drop(upcomingStart)
                val shuffledIndices = upcoming.indices.shuffled()

                val newUpcoming = shuffledIndices.map { upcoming[it] }
                val newUpcomingKeys = shuffledIndices.map { upcomingKeys[it] }

                val newQueue = pastAndCurrent + newUpcoming
                val newKeys = pastAndCurrentKeys + newUpcomingKeys

                _uiState.update {
                    it.copy(
                        queue = newQueue,
                        queueKeys = newKeys,
                        shuffleEnabled = true,
                    )
                }
                viewModelScope.launch { settingsStore.setShuffleEnabled(true) }
                playerController.replaceUpcoming(upcomingStart, newUpcoming, autoplay = { newUpcomingKeys[it] in state.autoplayKeys })
            } else {
                _uiState.update { it.copy(shuffleEnabled = true) }
                viewModelScope.launch { settingsStore.setShuffleEnabled(true) }
            }
        } else {
            // Turning shuffle OFF: restore upcoming tracks to their original order
            if (upcomingStart < currentQueue.size && originalQueue.isNotEmpty()) {
                val pastAndCurrent = currentQueue.take(upcomingStart)
                val pastAndCurrentKeys = state.queueKeys.take(upcomingStart)

                val upcoming = currentQueue.drop(upcomingStart)
                val upcomingKeys = state.queueKeys.drop(upcomingStart)
                val origKeyOrder = originalQueueKeys.withIndex().associate { it.value to it.index }

                val restoredPairs = upcoming.zip(upcomingKeys).sortedBy { (_, key) ->
                    origKeyOrder[key] ?: Int.MAX_VALUE
                }

                val restoredUpcoming = restoredPairs.map { it.first }
                val newQueue = pastAndCurrent + restoredUpcoming
                val newKeys = pastAndCurrentKeys + restoredPairs.map { it.second }

                _uiState.update {
                    it.copy(
                        queue = newQueue,
                        queueKeys = newKeys,
                        shuffleEnabled = false,
                    )
                }
                viewModelScope.launch { settingsStore.setShuffleEnabled(false) }
                val restoredKeys = restoredPairs.map { it.second }
                playerController.replaceUpcoming(upcomingStart, restoredUpcoming, autoplay = { restoredKeys[it] in state.autoplayKeys })
            } else {
                _uiState.update { it.copy(shuffleEnabled = false) }
                viewModelScope.launch { settingsStore.setShuffleEnabled(false) }
            }
        }
    }

    fun jumpToQueueIndex(index: Int) {
        skipGuard.pressedOther()
        if (index in _uiState.value.queue.indices) {
            applyOptimisticTrackSwitch(index)
        }
        playerController.seekToQueueIndex(index)
    }

    fun playNext(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        sourceQueueRef = null
        rememberStreamed(tracks)
        playerController.playNext(tracks, listeningContext)
        _uiState.update { state ->
            if (state.queue.isEmpty()) {
                val keys = entryKeys.fresh(tracks.size)
                originalQueue = tracks
                originalQueueKeys = keys
                state.copy(queue = tracks, queueKeys = keys, queueIndex = 0)
            } else {
                val at = (state.queueIndex + 1).coerceIn(0, state.queue.size)
                val newKeys = entryKeys.inserted(state.queueKeys, at, tracks.size)
                val newQueue = state.queue.toMutableList().apply { addAll(at, tracks) }
                if (originalQueue.isNotEmpty()) {
                    originalQueue = originalQueue.toMutableList().apply { addAll(at.coerceIn(0, size), tracks) }
                    originalQueueKeys = entryKeys.inserted(originalQueueKeys, at.coerceIn(0, originalQueueKeys.size), tracks.size)
                }
                state.copy(
                    queue = newQueue,
                    queueKeys = newKeys,
                )
            }
        }
    }

    fun addToQueue(tracks: List<Track>, origin: com.ikko.aura.reco.PlayOrigin = com.ikko.aura.reco.PlayOrigin.QUEUE) {
        if (tracks.isEmpty()) return
        if (origin != com.ikko.aura.reco.PlayOrigin.AUTOPLAY) sourceQueueRef = null
        rememberStreamed(tracks)
        playerController.addToQueue(tracks, origin, listeningContext)
        _uiState.update { state ->
            if (state.queue.isEmpty()) {
                val keys = entryKeys.fresh(tracks.size)
                originalQueue = tracks
                originalQueueKeys = keys
                state.copy(
                    queue = tracks, queueKeys = keys, queueIndex = 0,
                    autoplayKeys = if (origin == com.ikko.aura.reco.PlayOrigin.AUTOPLAY) keys.toSet() else emptySet(),
                )
            } else {
                val newKeys = entryKeys.appended(state.queueKeys, tracks.size)
                val newQueue = state.queue + tracks
                if (originalQueue.isNotEmpty()) {
                    originalQueue = originalQueue + tracks
                    originalQueueKeys = entryKeys.appended(originalQueueKeys, tracks.size)
                }
                state.copy(
                    queue = newQueue, queueKeys = newKeys,
                    autoplayKeys = if (origin == com.ikko.aura.reco.PlayOrigin.AUTOPLAY) state.autoplayKeys + newKeys.takeLast(tracks.size) else state.autoplayKeys,
                )
            }
        }
    }

    /**
     * Moves a queued track. The local list is reordered alongside the player's so the screen
     * that asked for the move does not wait a tick to show it, and [queueIndex] follows the
     * *playing* track rather than staying on a slot whose occupant has changed.
     */
    fun moveInQueue(from: Int, to: Int) {
        if (from == to) return
        sourceQueueRef = null
        playerController.moveInQueue(from, to)
        _uiState.update { state ->
            val queue = state.queue.toMutableList()
            if (from !in queue.indices) return@update state
            val target = to.coerceIn(0, queue.lastIndex)
            queue.add(target, queue.removeAt(from))
            val playing = when {
                state.queueIndex == from -> target
                from < state.queueIndex && target >= state.queueIndex -> state.queueIndex - 1
                from > state.queueIndex && target <= state.queueIndex -> state.queueIndex + 1
                else -> state.queueIndex
            }
            state.copy(queue = queue, queueKeys = entryKeys.moved(state.queueKeys, from, to), queueIndex = playing)
        }
    }

    /**
     * What to do once the system has confirmed a deletion: take the tracks out of the library and
     * out of the queue, then reconcile with MediaStore.
     *
     * Both halves matter. Left in the queue, a deleted file is a row that plays silence and a
     * track change that fails; left in the library, it is a row that does nothing when tapped.
     */
    fun onTracksDeleted(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val ids = tracks.mapTo(mutableSetOf()) { it.id }
        musicRepository.forget(ids)
        _uiState.value.queue
            .withIndex()
            .filter { it.value.id in ids }
            .sortedByDescending { it.index }
            .forEach { removeFromQueue(it.index) }
        viewModelScope.launch { musicRepository.refresh(forceRescan = true) }
    }

    /** Removes all upcoming tracks after the currently playing one while keeping playback history intact. */
    fun clearUpcoming() {
        val state = _uiState.value
        val cur = state.queueIndex
        if (cur < 0 || cur >= state.queue.lastIndex) return
        refillFoundNothingAtMs = 0L
        for (i in state.queue.lastIndex downTo cur + 1) {
            removeFromQueue(i, triggerRefill = false)
        }
        refillIfNeeded()
    }

    /** Removes all already-played tracks before the currently playing one while keeping upcoming tracks intact. */
    fun clearHistory() {
        val state = _uiState.value
        val cur = state.queueIndex
        if (cur <= 0) return
        for (i in cur - 1 downTo 0) {
            removeFromQueue(i, triggerRefill = false)
        }
    }

    /** Shuffles only the upcoming tracks after the currently playing song. */
    fun shuffleUpcoming() {
        val state = _uiState.value
        val cur = state.queueIndex
        val start = cur + 1
        if (cur < 0 || state.queue.size - start <= 1) return
        val upcomingPairs = (start until state.queue.size).map { state.queue[it] to state.queueKeys.keyAt(it) }.shuffled()
        val newUpcomingTracks = upcomingPairs.map { it.first }
        val newUpcomingKeys = upcomingPairs.map { it.second }
        playerController.replaceUpcoming(start, newUpcomingTracks)
        _uiState.update { s ->
            val keptTracks = s.queue.take(start)
            val keptKeys = s.queueKeys.take(start)
            s.copy(
                queue = keptTracks + newUpcomingTracks,
                queueKeys = keptKeys + newUpcomingKeys,
            )
        }
    }

    /** Removes duplicate tracks (same id or canonical title+artist) from the upcoming queue. */
    fun removeDuplicatesInUpcoming(): Int {
        val state = _uiState.value
        val cur = state.queueIndex
        if (cur < 0 || cur >= state.queue.lastIndex) return 0
        val seenIds = HashSet<String>()
        val seenCanon = HashSet<String>()
        state.queue.getOrNull(cur)?.let { c ->
            seenIds += c.id
            seenCanon += com.ikko.aura.reco.TrackIdentity.key(c.title, c.artist)
        }
        val toRemove = ArrayList<Int>()
        for (i in cur + 1 until state.queue.size) {
            val t = state.queue[i]
            val canon = com.ikko.aura.reco.TrackIdentity.key(t.title, t.artist)
            if (!seenIds.add(t.id) || !seenCanon.add(canon)) {
                toRemove += i
            }
        }
        for (i in toRemove.asReversed()) {
            removeFromQueue(i, triggerRefill = false)
        }
        if (toRemove.isNotEmpty()) refillIfNeeded()
        return toRemove.size
    }

    /** Replaces upcoming Autoplay recommendations with a fresh batch of similar tracks. */
    fun refreshAutoplaySimilar() {
        if (!_uiState.value.autoplaySimilar) return
        refillFoundNothingAtMs = 0L
        removeUpcomingRecommendations()
        refillIfNeeded(force = true)
    }

    /** Saves the current track and all upcoming tracks as a new user playlist. */
    fun saveQueueAsPlaylist(name: String, onSaved: (Long?) -> Unit = {}) {
        val state = _uiState.value
        val cur = state.queueIndex.coerceAtLeast(0)
        val tracks = if (cur in state.queue.indices) state.queue.subList(cur, state.queue.size).toList() else state.queue
        if (tracks.isEmpty()) {
            onSaved(null)
            return
        }
        viewModelScope.launch {
            val id = runCatching {
                val created = playlistRepository.createPlaylist(name.trim().ifBlank { "File d'attente" })
                tracks.forEach { playlistRepository.addTrack(created, it.id) }
                created
            }.getOrNull()
            onSaved(id)
        }
    }

    /**
     * The songs the automatic playback of similar music added and that have not played yet, out of the queue: the option is off, and they are not wanted.
     * From the last to the first, so that every index still holds when it is used.
     */
    private fun removeUpcomingRecommendations() {
        val state = _uiState.value
        (state.queueIndex + 1 until state.queue.size)
            .filter { state.queueKeys.keyAt(it) in state.autoplayKeys }
            .asReversed()
            .forEach { removeFromQueue(it, triggerRefill = false) }
    }

    fun removeFromQueue(index: Int, triggerRefill: Boolean = true) {
        sourceQueueRef = null
        skipGuard.pressedOther()
        playerController.removeFromQueue(index)
        _uiState.update { state ->
            val removedKey = state.queueKeys.getOrNull(index)
            if (removedKey != null && originalQueueKeys.isNotEmpty()) {
                val origIdx = originalQueueKeys.indexOf(removedKey)
                if (origIdx != -1) {
                    originalQueue = originalQueue.toMutableList().apply { removeAt(origIdx) }
                    originalQueueKeys = originalQueueKeys.toMutableList().apply { removeAt(origIdx) }
                }
            }
            val newQueue = state.queue.toMutableList().apply { if (index in indices) removeAt(index) }
            val newIndex = if (index < state.queueIndex) state.queueIndex - 1 else state.queueIndex
            val newAutoplay = if (removedKey != null) state.autoplayKeys - removedKey else state.autoplayKeys
            state.copy(
                queue = newQueue,
                queueKeys = entryKeys.removed(state.queueKeys, index),
                autoplayKeys = newAutoplay,
                queueIndex = newIndex,
            )
        }
        if (triggerRefill) {
            refillFoundNothingAtMs = 0L
            refillIfNeeded()
        }
    }

    fun cycleRepeatMode() {
        val next = when (_uiState.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        playerController.setRepeatMode(next.toPlayerRepeatMode())
    }

    /** An album page was opened with these songs: its album may now be one of Home's recents, once one of them is heard. */
    fun albumPageOpened(tracks: List<Track>) {
        recentlyPlayedTracker.albumsOpened(tracks.mapTo(HashSet()) { it.albumForPlays() })
        // Already playing one of its songs (the page opened from the player): heard, so it counts now.
        _uiState.value.currentTrack?.let { t -> if (tracks.any { it.id == songIdOf(t) }) recentlyPlayedTracker.recordRecent(t.albumForPlays()) }
    }

    /** Adds the track playing to Favoris, or takes it out. The star answers at once; the playlist and the like follow. */
    fun toggleFavorite() {
        val playing = _uiState.value.currentTrack ?: return
        val favorite = !_uiState.value.isFavorite
        _uiState.update { it.copy(isFavorite = favorite) }
        viewModelScope.launch {
            val song = songOf(playing)
            // Un titre jamais gardé n'est connu que de la page : la playlist ne sait le nommer qu'une fois retenu.
            if (song.id != playing.id) rememberForUse(listOf(song))
            star(song, favorite)
        }
    }

    /** Routes playback to one of the outputs in [PlayerUiState.audioOutput], or back to the system's. */
    fun selectAudioOutput(deviceId: Int?) = audioOutputMonitor.select(deviceId)

    /** What is kept of the old cover goes before the new one is announced: a page told of it at once found the old picture still there. */
    private suspend fun setAlbumCover(ids: Set<Long>, uri: String?) {
        val albumIds = com.ikko.aura.data.AlbumCovers.withSameCover(ids)
        albumIds.forEach { id ->
            com.ikko.aura.ui.components.AlbumArtCache.evict(id.toString())
            forgetAlbumPage(id)
        }
        albumIds.forEach { settingsStore.setAlbumCustomArtwork(it, uri) }
        if (uri == null) ownCoversBack(albumIds)
    }

    /** The covers chosen for these albums are taken back: the songs of the queue that were given them have their own picture again. */
    private suspend fun ownCoversBack(albumIds: Set<Long>) {
        fun gaveUp(t: Track) = t.albumId in albumIds && com.ikko.aura.data.AlbumCovers.isChosen(t.artworkUri)
        val given = _uiState.value.let { it.queue + listOfNotNull(it.currentTrack) }.filter(::gaveUp).mapTo(LinkedHashSet()) { it.id }
        if (given.isEmpty()) return
        // Told of it first: until then the album's old cover would be put back on them.
        kotlinx.coroutines.withTimeoutOrNull(2_000L) { com.ikko.aura.data.AlbumCovers.chosen.first { covers -> albumIds.none { it in covers } } }
        val own = withContext(Dispatchers.IO) {
            val streamed = runCatching { ytmLibrary.get().songsOf(given.filter(YtmLibrary::isStreamedId)) }.getOrDefault(emptyList())
            val files = given.filterNotTo(HashSet()) { YtmLibrary.isStreamedId(it) }
            val device = if (files.isEmpty()) emptyList() else kotlinx.coroutines.withTimeoutOrNull(2_000L) {
                musicRepository.tracks.first { list -> list.none { it.id in files && gaveUp(it) } }
            }.orEmpty().filter { it.id in files }
            (streamed + device).associate { it.id to it.artworkUri }
        }
        fun back(t: Track) = if (gaveUp(t) && t.id in own) t.copy(artworkUri = own[t.id]) else t
        _uiState.update { it.copy(currentTrack = it.currentTrack?.let(::back), queue = it.queue.map(::back)) }
        _uiState.value.currentTrack?.takeIf { it.id in own }?.let { extractPalette(it) }
    }

    fun saveTrackMetadataOverride(
        trackId: String,
        override: com.ikko.aura.data.TrackMetaOverride,
        albumIdForCover: Long? = null,
        albumArtworkUri: String? = null,
    ) {
        viewModelScope.launch {
            val forAlbum = albumIdForCover != null && albumIdForCover != -1L && !albumArtworkUri.isNullOrBlank()
            // A song that has a cover of its own keeps it when only its words were changed.
            val own = override.artworkUri ?: if (forAlbum) null else settingsStore.trackMetadataOverrides.first()[trackId]?.artworkUri
            settingsStore.setTrackMetadataOverride(trackId, override.copy(artworkUri = own))
            if (forAlbum) setAlbumCover(setOf(albumIdForCover!!), albumArtworkUri)
        }
        val effectiveArtUri = (override.artworkUri ?: albumArtworkUri)?.let(android.net.Uri::parse)
        _uiState.update { state ->
            val cur = state.currentTrack
            val updatedQueue = if (albumIdForCover != null && albumIdForCover != -1L && effectiveArtUri != null) {
                state.queue.map { q ->
                    when {
                        q.id == trackId -> q.copy(
                            title = override.title?.takeIf { it.isNotBlank() } ?: q.title,
                            artist = override.artist?.takeIf { it.isNotBlank() } ?: q.artist,
                            album = override.album?.takeIf { it.isNotBlank() } ?: q.album,
                            year = override.year ?: q.year,
                            trackNumber = override.trackNumber ?: q.trackNumber,
                            artworkUri = effectiveArtUri,
                        )
                        q.albumId == albumIdForCover -> q.copy(artworkUri = effectiveArtUri)
                        else -> q
                    }
                }
            } else {
                state.queue.map { q ->
                    if (q.id != trackId) q
                    else q.copy(
                        title = override.title?.takeIf { it.isNotBlank() } ?: q.title,
                        artist = override.artist?.takeIf { it.isNotBlank() } ?: q.artist,
                        album = override.album?.takeIf { it.isNotBlank() } ?: q.album,
                        year = override.year ?: q.year,
                        trackNumber = override.trackNumber ?: q.trackNumber,
                        artworkUri = effectiveArtUri ?: q.artworkUri,
                    )
                }
            }
            val updatedCur = when {
                cur == null -> null
                cur.id == trackId -> cur.copy(
                    title = override.title?.takeIf { it.isNotBlank() } ?: cur.title,
                    artist = override.artist?.takeIf { it.isNotBlank() } ?: cur.artist,
                    album = override.album?.takeIf { it.isNotBlank() } ?: cur.album,
                    year = override.year ?: cur.year,
                    trackNumber = override.trackNumber ?: cur.trackNumber,
                    artworkUri = effectiveArtUri ?: cur.artworkUri,
                )
                albumIdForCover != null && albumIdForCover != -1L && cur.albumId == albumIdForCover && effectiveArtUri != null ->
                    cur.copy(artworkUri = effectiveArtUri)
                else -> cur
            }
            state.copy(currentTrack = updatedCur, queue = updatedQueue)
        }
        val curAfter = _uiState.value.currentTrack
        if (curAfter != null && effectiveArtUri != null && (curAfter.id == trackId || curAfter.albumId == albumIdForCover)) {
            extractPalette(curAfter, recordPlayed = false)
        }
    }

    fun clearTrackMetadataOverride(trackId: String, albumId: Long = -1L) {
        viewModelScope.launch {
            settingsStore.clearTrackMetadataOverride(trackId)
            if (albumId != -1L) setAlbumCover(setOf(albumId), null)
        }
    }

    fun saveAlbumMetadataOverride(
        albumId: Long,
        tracks: List<Track>,
        albumTitle: String?,
        albumArtist: String?,
        year: Int?,
        customArtworkUri: String?,
    ) {
        val cleanAlbum = albumTitle?.trim()?.takeIf { it.isNotEmpty() }
        val cleanArtist = albumArtist?.trim()?.takeIf { it.isNotEmpty() }
        val cleanArt = customArtworkUri?.trim()?.takeIf { it.isNotEmpty() }
        val trackIds = tracks.mapTo(HashSet(tracks.size)) { it.id }
        // One album goes by several ids, one per source: the song playing may be of another than the page's.
        val albumIds = com.ikko.aura.data.AlbumCovers.withSameCover(com.ikko.aura.data.AlbumCovers.idsOf(albumId, tracks))
        viewModelScope.launch {
            if (cleanArt != null) setAlbumCover(com.ikko.aura.data.AlbumCovers.idsOf(albumId, tracks), cleanArt)
            val currentMap = settingsStore.trackMetadataOverrides.first().toMutableMap()
            for (t in tracks) {
                val prev = currentMap[t.id]
                currentMap[t.id] = com.ikko.aura.data.TrackMetaOverride(
                    title = prev?.title,
                    artist = cleanArtist ?: prev?.artist,
                    album = cleanAlbum ?: prev?.album,
                    year = year ?: prev?.year,
                    trackNumber = prev?.trackNumber,
                    artworkUri = if (cleanArt != null) null else prev?.artworkUri,
                )
            }
            settingsStore.replaceTrackMetadataOverrides(currentMap)
        }
        val parsedArt = cleanArt?.let(android.net.Uri::parse)
        _uiState.update { state ->
            fun patch(t: Track): Track {
                val match = t.id in trackIds || t.albumId in albumIds
                if (!match) return t
                return t.copy(
                    artist = cleanArtist ?: t.artist,
                    album = cleanAlbum ?: t.album,
                    year = year ?: t.year,
                    artworkUri = parsedArt ?: t.artworkUri,
                )
            }
            state.copy(
                currentTrack = state.currentTrack?.let(::patch),
                queue = state.queue.map(::patch),
            )
        }
        val curAfter = _uiState.value.currentTrack
        if (curAfter != null && parsedArt != null && (curAfter.id in trackIds || curAfter.albumId in albumIds)) {
            extractPalette(curAfter, recordPlayed = false)
        }
    }

    /** The album has its own cover back; its words stay as the listener wrote them. */
    fun removeAlbumCover(albumId: Long, tracks: List<Track>) {
        viewModelScope.launch { setAlbumCover(com.ikko.aura.data.AlbumCovers.idsOf(albumId, tracks), null) }
    }

    fun clearAlbumMetadataOverride(albumId: Long, tracks: List<Track>) {
        viewModelScope.launch {
            setAlbumCover(com.ikko.aura.data.AlbumCovers.idsOf(albumId, tracks), null)
            val currentMap = settingsStore.trackMetadataOverrides.first().toMutableMap()
            var changed = false
            for (t in tracks) {
                if (currentMap.remove(t.id) != null) changed = true
            }
            if (changed) settingsStore.replaceTrackMetadataOverrides(currentMap)
        }
    }

    /** The Home shortcut [played] is heard from, if it is: an album counts for its own songs only, a playlist or an artist for all their queue. */
    private fun shortcutOf(played: Track): String? {
        val chosen = listeningShortcut ?: return null
        val album = played.albumShortcut()
        return when {
            chosen == RecentShortcutKey.ALBUM_OF_TRACK -> album
            RecentShortcutKey.albumIdOf(chosen) != null -> chosen.takeIf { it == album }
            else -> chosen
        }
    }

    private fun Track.albumShortcut(): String? = albumForPlays().takeIf { it != 0L }?.let(RecentShortcutKey::album)

    private fun PlayerUiState.onAutoplay(): Boolean = autoplayKeys.isNotEmpty() && queueIndex in queueKeys.indices && queueKeys.keyAt(queueIndex) in autoplayKeys

    /** A song is now playing: the gate decides when the Home shortcut it comes from has really been listened to. */
    private fun noteShortcutListen(played: Track) = listenGate.onSong(shortcutOf(played), played.id, nowMs(), _uiState.value.onAutoplay())

    /** Whether the music plays, as the buttons show it. */
    val musicPlaying: StateFlow<Boolean> = _uiState.map { it.isPlaying }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), _uiState.value.isPlaying)

    /** The Home shortcut the music comes from now, for its tile to say so; the album of the song when it was not started from one. */
    val playingShortcut: StateFlow<String?> = _uiState
        .map { state -> state.currentTrack?.let { t -> (if (state.onAutoplay()) null else shortcutOf(t)) ?: t.albumShortcut() } }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun extractPalette(played: Track, recordPlayed: Boolean = false) {
        if (recordPlayed) noteShortcutListen(played)
        val track = com.ikko.aura.data.AlbumCovers.under(played)
        val artworkUri = track.artworkUri ?: run {
            _uiState.update { it.copy(meshColors = AuraColors.DefaultMesh, albumTheme = AlbumTheme.Neutral) }
            if (recordPlayed) recentlyPlayedTracker.recordPlayed(track.albumForPlays(), track.id)
            return
        }
        // Cancels the previous one: swiping through the queue used to start a decode, a palette
        // pass and a JPEG encode for every track flicked past, all landing at once on the same
        // cores the UI and render threads need. The colours are now made at once (a track that changes has them in its own frame: from the
        // cache when the track was made ahead, else on the spot, off the main thread); what waits for the track to hold still is the rest,
        // the notification's cover, and the neighbours' palettes.
        paletteJob?.cancel()
        val ready = cachedPalette(track)
        val nowExtract = nowMs()
        val isSpamMiss = ready == null && (nowExtract - lastPaletteExtractMs) < 450L
        lastPaletteExtractMs = nowExtract
        paletteJob = viewModelScope.launch {
            var bitmap: Bitmap? = null
            if (ready == null) {
                // On rapid spam past the +12/-4 pre-cached window, wait 100ms before disk decode + Palette.generate()
                // so tracks flicked past cleanly cancel without piling up background decodes/GC or second recompositions.
                // Single skips and all cached tracks still apply colors in 0ms.
                if (isSpamMiss) delay(100L)
                // Not yet in paletteCache: peek RAM cache first (0 ms) before disk/network load, then publish immediately.
                bitmap = AlbumArtCache.peek(track.coverKey(), PALETTE_SIZE_PX, derive = true)
                    ?: AlbumArtCache.load(
                        context = appContext,
                        uri = artworkUri,
                        targetSizePx = PALETTE_SIZE_PX,
                        cacheKey = track.coverKey(),
                    )
                val palette = bitmap?.let { readPalette(it, track.albumId.hashCode()) }?.also { made ->
                    synchronized(paletteCache) { paletteCache[paletteKey(track)] = made }
                }
                _uiState.update { state ->
                    if (state.currentTrack?.id != track.id) return@update state
                    state.copy(
                        meshColors = palette?.mesh ?: AuraColors.DefaultMesh,
                        primaryColor = palette?.primary ?: AuraColors.DefaultPrimary,
                        albumTheme = palette?.theme ?: AlbumTheme.Neutral,
                    )
                }
            }
            prefetchPalettes()
            // After the player's ground has finished changing: wait until the user has been idle for 2s
            // before recording plays (which triggers HomeWidgetsViewModel / HomeScreen recomposition)
            // and encoding the notification cover, so post-spam single skips never collide with them.
            delay(NOTIFICATION_COVER_DELAY_MS)
            while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 2_000L) {
                delay(250)
            }
            if (recordPlayed) recentlyPlayedTracker.recordPlayed(track.albumForPlays(), track.id)
            // The notification's and lock screen's cover is not the palette's 192 px picture (which made it soft whatever the
            // source): it is read at its own size, and cut to a square — a video's 16:9 frame holds its art in the middle.
            val cover = AlbumArtCache.load(
                context = appContext,
                uri = artworkUri,
                targetSizePx = NOTIFICATION_COVER_PX,
                cacheKey = track.coverKey(),
                shrink = true,
                keep = false,
            ) ?: bitmap
            cover?.let {
                val squaredCover = withContext(Dispatchers.Default) { squared(it) }
                playerController.updateItemArtwork(track.id, squaredCover)
            }
            // While the song plays, its album page is found in the background: a tap on its title then opens at once.
            if (YtmLibrary.isStreamed(track) && track.remoteAlbumId == null) {
                delay(ALBUM_WARM_DELAY_MS)
                runCatching { albumResolver.get().warm(track) }
            }
        }
    }

    /**
     * Pre-computes palettes for surrounding tracks in the queue (5 ahead + 3 behind)
     * off the main thread once touch/animation settles so skips find cached palettes on frame 0
     * without triggering 70MB/s bitmap-decode GC storms mid-animation.
     */
    private fun prefetchPalettes() {
        // Cancel any stale prefetch still warming around an old queueIndex from before a spam burst
        // so the immediate neighbors (+1/-1..+12) of the *current* track are always pre-cached in RAM.
        palettePrefetchJob?.cancel()
        palettePrefetchJob = viewModelScope.launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
            delay(PALETTE_PREFETCH_DELAY_MS)
            val state = _uiState.value
            val startIdx = state.queueIndex
            val offsets = listOf(1, -1, 2, -2, 3, -3, 4, 5, 6, 7, 8, -4, 9, 10, 11, 12)
            val around = offsets.mapNotNull { state.queue.getOrNull(startIdx + it)?.let { t -> com.ikko.aura.data.AlbumCovers.under(t) } }
            around.forEach { next ->
                // Never decode neighbor bitmaps while the user is actively tapping/swiping or animating.
                while (true) {
                    val touchAge = android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt
                    if (touchAge >= 600L) break
                    delay((600L - touchAge).coerceAtLeast(60L))
                }
                val uri = next.artworkUri ?: return@forEach
                if (cachedPalette(next) != null) return@forEach
                val bitmap = AlbumArtCache.peek(next.coverKey(), PALETTE_SIZE_PX, derive = true)
                    ?: AlbumArtCache.load(
                        context = appContext,
                        uri = uri,
                        targetSizePx = PALETTE_SIZE_PX,
                        cacheKey = next.coverKey(),
                    ) ?: return@forEach
                val made = readPalette(bitmap, next.albumId.hashCode())
                synchronized(paletteCache) { paletteCache[paletteKey(next)] = made }
                // If the user just skipped onto this track while we were warming it, publish immediately.
                if (_uiState.value.currentTrack?.id == next.id) {
                    _uiState.update { cur ->
                        if (cur.currentTrack?.id != next.id) cur
                        else cur.copy(
                            meshColors = made.mesh,
                            primaryColor = made.primary,
                            albumTheme = made.theme,
                        )
                    }
                }
                delay(40L)
            }
        }
    }

    /** [source] cut to the square at its centre (itself when it already is one). */
    private fun squared(source: Bitmap): Bitmap {
        if (source.width == source.height) return source
        val side = minOf(source.width, source.height)
        return runCatching {
            Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
        }.getOrDefault(source)
    }

    private class CoverPalette(val mesh: List<Color>, val primary: Color, val theme: AlbumTheme)

    private suspend fun readPalette(bitmap: Bitmap, seed: Int): CoverPalette = withContext(Dispatchers.Default) {
        // A backdrop gradient needs a handful of dominant colours, not a full 16-swatch
        // analysis of every pixel; both knobs cut the pass to a fraction of its default cost.
        val palette = Palette.from(bitmap)
            .maximumColorCount(8)
            .resizeBitmapArea(96 * 96)
            .generate()
        val mesh = listOfNotNull(
            palette.vibrantSwatch?.rgb,
            palette.darkVibrantSwatch?.rgb,
            palette.mutedSwatch?.rgb,
            palette.darkMutedSwatch?.rgb ?: palette.dominantSwatch?.rgb,
        ).map { Color(it) }.ifEmpty { AuraColors.DefaultMesh }

        // Vibrant before dominant: the dominant swatch of a cover that is mostly white paper is
        // white, which says nothing about the record. The vibrant one is the colour someone would
        // name if you asked them what the sleeve looks like.
        val primary = (
            palette.vibrantSwatch
                ?: palette.darkVibrantSwatch
                ?: palette.mutedSwatch
                ?: palette.dominantSwatch
            )?.rgb?.let { Color(it) } ?: AuraColors.DefaultPrimary

        CoverPalette(mesh, primary, albumThemeFromBitmap(bitmap, seed))
    }

    override fun onCleared() {
        boundPlayer?.removeListener(playerListener)
        super.onCleared()
    }

    companion object {
        /**
         * The same size the backdrop loads at, deliberately — and therefore the same cache
         * entry. At 256 this decoded the identical cover a second time on every track change,
         * ~35ms of MediaProvider round trip traced per call, for numbers that are then computed
         * over a 96x96 resample anyway. The notification's own thumbnail is encoded from this
         * too, and does not need more.
         */
        private const val PALETTE_SIZE_PX = 192

        /** What the notification's cover is read at: crisp on lock screen while 4x faster to decode/JPEG-encode than 1024px. */
        private const val NOTIFICATION_COVER_PX = 512

        /**
         * After the player's ground has finished changing: its settle in a run of skips (140 ms), its dissolve (260 ms), and a
         * margin. The notification's cover — a 1024 px decode, a JPEG encode, the session's rebuild that follows — is made once
         * those frames are over, not on them.
         */
        private const val NOTIFICATION_COVER_DELAY_MS = 500L
        private const val PALETTE_PREFETCH_DELAY_MS = 450L
        private const val PALETTE_CACHE_SIZE = 128
        private const val REFILL_RETRY_MS = 60_000L
        private const val ALBUM_WARM_DELAY_MS = 1_500L
    }
}

private fun Int.toRepeatMode(): RepeatMode = when (this) {
    Player.REPEAT_MODE_ONE -> RepeatMode.ONE
    Player.REPEAT_MODE_ALL -> RepeatMode.ALL
    else -> RepeatMode.OFF
}

private fun RepeatMode.toPlayerRepeatMode(): Int = when (this) {
    RepeatMode.OFF -> Player.REPEAT_MODE_OFF
    RepeatMode.ALL -> Player.REPEAT_MODE_ALL
    RepeatMode.ONE -> Player.REPEAT_MODE_ONE
}

/** The album a play counts for: a streamed song that is not known through an album has none. */
private fun Track.albumForPlays(): Long = if (YtmLibrary.isStreamed(this) && remoteAlbumId == null) 0L else albumId

private const val RADIO_SIZE = 40
/** How many of a station's artists have their style looked up (the rest are judged on what is known of them). */
private const val STATION_ARTISTS_ASKED = 60

/** With this many songs of the artist found, their radio does not wait to look for more. */
private const val RADIO_OWN_ENOUGH = 8
