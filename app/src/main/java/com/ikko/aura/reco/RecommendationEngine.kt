package com.ikko.aura.reco

import androidx.room.withTransaction
import com.ikko.aura.data.model.Track
import com.ikko.aura.data.playlist.AuraDatabase
import com.ikko.aura.data.playlist.PlaylistRepository
import com.ikko.aura.reco.authority.CompilationTitles
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A song of a generated playlist with the reason it is there. */
@androidx.compose.runtime.Immutable
data class RecoItem(
    val trackId: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artworkUrl: String,
    val albumRef: String,
    val sourceId: String,
    val sourceName: String,
    val reason: Reason?,
    val verified: Boolean,
) {
    val credits: List<String> = ArtistNames.creditsOf(artist, title)
}

data class BlockedArtist(val key: String, val name: String, val atMs: Long)

/** When a playlist was last made and how its last attempt went. */
data class RecoStatus(val generatedAtMs: Long, val attemptedAtMs: Long, val status: String)

/**
 * The recommendations of the app: owns the renewal, the listener's answers and what the UI reads. The renewal itself
 * is [RecoPipeline]; this class adds consent, a single run at a time, and the answers.
 */
@Singleton
class RecommendationEngine @Inject constructor(
    private val database: AuraDatabase,
    private val dao: RecoDao,
    private val store: RecoStoreImpl,
    private val sources: ExternalSources,
    private val prefs: RecoPreferences,
    private val playlists: PlaylistRepository,
    insight: com.ikko.aura.listenbrainz.ListenBrainzInsight,
    private val smart: SmartTracker,
    val authority: com.ikko.aura.reco.authority.ArtistAuthority,
    val verifier: com.ikko.aura.reco.authority.DiscographyVerifier,
    val deezerClient: com.ikko.aura.data.deezer.DeezerClient,
    private val songFeatures: SongFeatureService,
    private val ytmLibrary: com.ikko.aura.source.ytm.YtmLibrary,
    private val ytm: dagger.Lazy<com.ikko.aura.source.ytm.YtmClient>,
    private val jioSaavn: dagger.Lazy<com.ikko.aura.source.jiosaavn.JioSaavnClient>,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val pipeline = RecoPipeline(
        store = store,
        sources = { sources.all() },
        log = { android.util.Log.i("Reco", it) },
        insight = insight,
        authority = authority,
        verifier = verifier,
        deezerClient = deezerClient,
        features = songFeatures,
    )

    init {
        scope.launch(com.ikko.aura.startup.StartupBackground.dispatcher) {
            try {
                // Built with the home screen: the renewal (network, the database, scoring) waits until startup settles.
                com.ikko.aura.startup.FirstFrame.await()
                kotlinx.coroutines.delay(com.ikko.aura.startup.StartupBackground.LOCAL_REFRESH_DELAY_MS)
                // Under the renewal's lock: run beside a renewal, the upgrade was done twice (and its one-time repairs with it).
                mutex.withLock { ensureCurrentRules() }
                runCatching { linkPastLikes() }.onFailure { android.util.Log.w("Reco", "linking past likes failed", it) }
                if (prefs.consent.first()) {
                    refreshIfDue()
                }
            } catch (e: Exception) {
                android.util.Log.w("Reco", "Startup renewal failed", e)
            }
        }
    }

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    val consent: Flow<Boolean> = prefs.consent
    val seedArtists: Flow<List<String>> = prefs.seedArtists

    /** Every answer's kind and subject, asked once however many screens read it. */
    private val feedbackKeys: SharedFlow<List<FeedbackKey>> =
        dao.observeFeedbackKeys().shareIn(scope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    private fun subjectsOf(kind: FeedbackKind): Flow<Set<String>> =
        feedbackKeys.map { rows -> rows.filter { it.kind == kind.name }.mapTo(HashSet()) { it.subject } }
            .distinctUntilChanged()

    /** The last generated songs of each playlist, without the artists blocked since. */
    val items: Flow<Map<String, List<RecoItem>>> = kotlinx.coroutines.flow.combine(dao.observeAllItems(), dao.observeBlocked(), feedbackKeys) { rows, blocked, feedback ->
        val keys = blocked.mapTo(HashSet()) { it.subject }
        // What was refused stays out of what is shown, whatever a renewal put back: the albums, and the songs one by one.
        val refusedAlbums = feedback.filter { it.kind == FeedbackKind.DISLIKE_ALBUM.name }.mapTo(HashSet()) { it.subject }
        val refusedSongs = feedback.filter { it.kind == FeedbackKind.DISLIKE.name || it.kind == FeedbackKind.HIDE.name }.mapTo(HashSet()) { it.subject }
        rows.groupBy { it.kindKey }.mapValues { (_, list) ->
            list.map { r ->
                RecoItem(
                    r.trackId, r.title, r.artist, r.album, r.durationMs, r.artworkUrl, r.albumRef, r.sourceId, r.sourceName,
                    Reason.decode(r.reason), r.verified,
                )
            }.filterNot { ArtistNames.involves(it.credits, it.artist, keys) }
             .filterNot { r -> CompilationTitles.matches(r.album) || CompilationTitles.matches(r.title) }
             .filterNot { r -> r.trackId in refusedSongs || AlbumKeys.of(r.albumRef, r.album, r.artist).any { it in refusedAlbums } }
        }
    }.flowOn(Dispatchers.Default)

    val status: Flow<Map<String, RecoStatus>> = dao.observeStates().map { list ->
        list.associate { it.kindKey to RecoStatus(it.generatedAtMs, it.attemptedAtMs, it.status) }
    }

    /** The albums the listener refused as a whole: what must stay out of every row, whoever offers it. */
    val refusedAlbumKeys: Flow<Set<String>> = subjectsOf(FeedbackKind.DISLIKE_ALBUM)

    /** The songs the listener refused, by id, one by one ("Je n'aime pas"), hidden, or set aside with their album: what no queue may propose again. */
    val refusedSongIds: Flow<Set<String>> =
        feedbackKeys.map { rows -> rows.filter { it.kind == FeedbackKind.DISLIKE.name || it.kind == FeedbackKind.HIDE.name }.mapTo(HashSet()) { it.subject } }
            .distinctUntilChanged()

    /** The albums the listener liked as a whole: the keys each answers to, for the menu to show a liked album as liked. */
    val likedAlbumKeys: Flow<Set<String>> = subjectsOf(FeedbackKind.LIKE_ALBUM)

    val blockedArtists: Flow<List<BlockedArtist>> = dao.observeBlocked().map { rows -> rows.map { BlockedArtist(it.subject, it.artist, it.atMs) } }

    /** Renews what is due, when the listener agreed to it. Safe to call as often as wanted. */
    suspend fun refreshIfDue(): RunResult? {
        if (!prefs.consent.first()) return null
        return run(null, force = false)
    }

    /** A renewal now, of [kind] or of all seven, that keeps every preference. */
    suspend fun refreshNow(kind: RecoKind? = null): RunResult? {
        if (!prefs.consent.first()) return null
        return run(kind?.let { setOf(it) }, force = true)
    }

    /**
     * Playlists made by older selection rules are not kept "because a source failed": when the rules change, the renewal
     * state is cleared so they are made again on the next run without blanking existing playlists to 0 tracks in the meantime.
     */
    private suspend fun ensureCurrentRules() {
        val was = prefs.algorithmVersion()
        if (was >= RULES_VERSION) return
        // Before 30, a song passed over in under a second and a half counted as refused: what that cost is given back, once.
        // The first build with it ran that twice at its first start (the upgrade then raced a renewal): the second time is taken back.
        val times = when {
            was < PASS_OVERS_PARDONED -> 1
            was == PASS_OVERS_PARDONED -> -1
            else -> 0
        }
        // Before 32: what the artists the listener plays still owed below zero, from skips older than the history kept, is let go, once.
        if (was < PENALTIES_FORGIVEN) {
            runCatching {
                val played = PassOvers.playedArtists(
                    dao.listensSince(0L, Int.MAX_VALUE).map { PassOvers.Played(it.artist, it.outcome, it.origin) },
                    com.ikko.aura.data.home.HomeRotation.MIN_ARTIST_PLAYS,
                )
                smart.forgivePlayedArtists(played)
            }.onFailure { android.util.Log.w("Reco", "forgiving old penalties failed", it) }
        }
        if (times != 0) {
            runCatching {
                val listens = dao.listensSince(0L, Int.MAX_VALUE).map { PassOvers.Listen(it.trackId, it.outcome, it.playedMs, it.endedAtMs) }
                smart.pardonPassOvers(listens, times = times)
            }.onFailure { android.util.Log.w("Reco", "pass-over pardon failed", it) }
        }
        // Before 33: the songs and artists the tests of December left below zero come back to what the skips made since then cost.
        if (was < TESTS_FORGIVEN) {
            runCatching {
                val listens = dao.listensSince(ListenHistory.TESTS_UNTIL_MS, Int.MAX_VALUE)
                val refused = dao.allFeedback().filter { it.kind == FeedbackKind.DISLIKE.name }
                smart.forgiveTests(listens, refused.groupingBy { ArtistNames.primaryKey(it.artist) }.eachCount())
            }.onFailure { android.util.Log.w("Reco", "forgiving the tests failed", it) }
        }
        // From 33 only « Découverte » was made wrong (see [QueryOrder]): the others keep their week.
        if (was == TESTS_FORGIVEN) dao.clearState(RecoKind.DISCOVERY.key) else dao.clearStates()
        prefs.setAlgorithmVersion(RULES_VERSION)
    }

    private suspend fun run(kinds: Set<RecoKind>?, force: Boolean): RunResult = mutex.withLock {
        _refreshing.value = true
        try {
            ensureCurrentRules()
            kotlinx.coroutines.withContext(com.ikko.aura.source.ytm.YtmClient.door.inBackground) { pipeline.refresh(kinds, force) }.also { android.util.Log.i("Reco", "renewal (force=$force): $it") }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("Reco", "renewal failed", e)
            RunResult(RunStatus.SOURCES_FAILED)
        } finally {
            _refreshing.value = false
        }
    }

    /** Every listen since [sinceMs], the device's and the sources' alike, newest first. */
    suspend fun listensSince(sinceMs: Long): List<ListenEntity> = dao.heardSince(ListenHistory.since(sinceMs), 6_000)

    /** What "Ton profil" shows: the profile the recommendations are drawn from, most-loved first. */
    suspend fun profileSummary(): TasteSummary = TasteProfileBuilder.build(store.profileInputs(System.currentTimeMillis())).summary()

    /** The same profile, as the search reads it: who the listener listens to, and who they blocked. */
    suspend fun searchTaste(): com.ikko.aura.catalog.SearchTaste {
        val profile = TasteProfileBuilder.build(store.profileInputs(System.currentTimeMillis()))
        return com.ikko.aura.catalog.SearchTaste(profile.artists, profile.names, store.blockedArtists())
    }

    /** A renewal that goes on in the background (a screen does not wait for it); the settings show it is running. */
    fun refreshInBackground() { scope.launch { runCatching { refreshNow() } } }

    fun launchRefreshIfDue() { scope.launch { runCatching { refreshIfDue() } } }

    suspend fun setConsent(on: Boolean) = prefs.setConsent(on)
    suspend fun setSeedArtists(names: List<String>) {
        prefs.setSeedArtists(names)
        // An artist taken out of the list is no longer a chosen one.
        val keep = names.mapTo(HashSet()) { ArtistNames.key(it) }
        prefs.setPickedArtists(prefs.pickedArtists.first().filter { ArtistNames.key(it) in keep })
    }

    val pickedArtists: Flow<List<String>> = prefs.pickedArtists

    /**
     * The taste picker's choice: these artists weigh as much as a deliberate like in everything that follows (the profile, the
     * playlists, the Home rows, the queue's next songs), and what was chosen stays in "Artistes que tu aimes".
     */
    suspend fun artistsPicked(names: List<String>) {
        val all = (names + prefs.seedArtists.first()).distinctBy { ArtistNames.key(it) }
        prefs.setSeedArtists(all)
        prefs.setPickedArtists((names + prefs.pickedArtists.first()).distinctBy { ArtistNames.key(it) })
        names.forEach { smart.artistPicked(it) }
        // Who they are exactly is settled now, while the listener is choosing, and kept.
        scope.launch { names.forEach { runCatching { authority.pin(it) } } }
    }

    /** The artists chosen before their identity was settled (an earlier version): settled now, in the background, one at a time. */
    fun pinChosenArtists() {
        scope.launch {
            val all = (prefs.seedArtists.first() + prefs.pickedArtists.first()).distinctBy { ArtistNames.key(it) }
            all.filterNot { authority.isPinned(it) }.forEach { runCatching { authority.pin(it) } }
        }
    }

    // --- the listener's answers ---

    private suspend fun answer(kind: FeedbackKind, track: Track, context: String?) {
        dao.putFeedback(FeedbackEntity(kind.name, track.id, track.artist, track.title, System.currentTimeMillis(), context))
        playlists.removeFromAutoPlaylists(listOf(track.id))
        dao.removeItems(listOf(track.id))
    }

    /** The ids of the songs the listener liked: the heart in the player. */
    val likedTrackIds: Flow<Set<String>> = subjectsOf(FeedbackKind.LIKE)

    /** A song starred: it counts for taste, and the song is a favourite, shown wherever the favourites are. */
    suspend fun like(track: Track, context: String?) {
        markLiked(track, context)
        playlists.addFavorite(track)
    }

    /** A song put in Favoris from « Ajouter à une playlist »: the same as its star. One that is there already is left as it is. */
    suspend fun likeById(trackId: String) {
        if (trackId in playlists.favoriteTrackIds.first()) return
        val track = playlists.tracksById.value[trackId] ?: ytmLibrary.findById(trackId)
        if (track != null) like(track, null) else playlists.addFavorite(trackId)
    }

    /**
     * Once: the songs liked one by one before a like made a favourite go to Favoris, those liked with their album do not. A song the app
     * no longer knows is asked of its source; with no network it waits for the next start.
     */
    private suspend fun linkPastLikes() {
        val todo = prefs.likesToLink()
            ?: SongLikes.alone(dao.allFeedback().filter { it.kind == FeedbackKind.LIKE.name }.map { it.subject to it.atMs }).also { prefs.setLikesToLink(it) }
        if (todo.isEmpty()) return
        val answers = dao.allFeedback().filter { it.kind == FeedbackKind.LIKE.name }.associateBy { it.subject }
        val waiting = ArrayList<String>()
        var added = 0
        for (id in todo) {
            // Taken back since: nothing to put anywhere.
            val like = answers[id] ?: continue
            if (ytmLibrary.findById(id) != null) { if (playlists.addFavorite(id)) added++; continue }
            com.ikko.aura.source.ytm.YtmClient.door.turn(20)
            val found = runCatching { songOf(like) }
            found.exceptionOrNull()?.let { android.util.Log.w("Reco", "liked song $id not asked: $it") }
            if (found.isFailure) waiting += id
            else found.getOrNull()?.let { playlists.addFavorite(it); added++ }
        }
        prefs.setLikesToLink(waiting)
        android.util.Log.i("Reco", "past likes put in the favourites: $added, waiting: ${waiting.size}")
    }

    /**
     * The song of [like] as its source gives it now. YouTube Music often lists a song under another id than the one liked: it is then the one
     * liked, with the cover and the length of its twin, or with neither when there is none. Throws when the source cannot be asked.
     */
    private suspend fun songOf(like: FeedbackEntity): Track? = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val id = like.subject.substringAfter(':')
        when (like.subject.substringBefore(':', "")) {
            "ytm" -> {
                val songs = ytm.get().search("${like.title} ${like.artist}").songs
                songs.firstOrNull { it.videoId == id }?.let(com.ikko.aura.source.ytm.YtmLibrary::trackOf) ?: run {
                    val twin = songs.firstOrNull { TrackIdentity.baseIdentity(it.title, it.artist) == TrackIdentity.baseIdentity(like.title, like.artist) }
                    com.ikko.aura.source.ytm.YtmLibrary.trackOf(id, like.title, like.artist, twin?.durationMs ?: 0L, twin?.thumbnailUrl.orEmpty(), null, null)
                }
            }
            "jiosaavn" -> com.ikko.aura.source.jiosaavn.JioSaavnTracks.trackOf(jioSaavn.get().songDetails(id) ?: throw java.io.IOException("no answer"))
            else -> null
        }
    }

    /** A like: a strong, lasting sign of taste — its artist and the song itself weigh in the profile from the next renewal. */
    private suspend fun markLiked(track: Track, context: String?) {
        dao.removeFeedback(FeedbackKind.DISLIKE.name, track.id)
        dao.removeFeedback(FeedbackKind.HIDE.name, track.id)
        dao.putFeedback(FeedbackEntity(FeedbackKind.LIKE.name, track.id, track.artist, track.title, System.currentTimeMillis(), context))
        smart.liked(track)
    }

    /** The like taken back: the song leaves the favourites with it. */
    suspend fun unlike(track: Track) {
        markUnliked(track)
        playlists.removeFavorite(track.id)
    }

    private suspend fun markUnliked(track: Track) {
        dao.removeFeedback(FeedbackKind.LIKE.name, track.id)
        smart.unliked(track)
    }

    /** "Je n'aime pas": this song is never proposed again, and its artist is nudged down in [context], not excluded. */
    suspend fun dislike(track: Track, context: String?) = refuse(
        Refusal.Kind.SONG, track.title, RefusalRows.blockable(track.artist), setOf(track.id), setOf(ArtistNames.primaryKey(track.artist)), renews = false,
    ) {
        // A refusal takes back a like: a song cannot be both, and it leaves the favourites, those starred before a star was a like included.
        playlists.removeFavorite(track.id)
        dao.removeFeedback(FeedbackKind.LIKE.name, track.id)
        answer(FeedbackKind.DISLIKE, track, context)
        smart.disliked(track)
    }

    /**
     * "Je n'aime pas" on an album: the album is gone from what is shown and is not proposed again, nor any of its songs. Its artist only goes
     * down a little, once: blocking them is a choice of its own, offered with the message (see [refusal]). The songs already known go at
     * once; those of the album's page, which the source may take a while to give, follow when [page] answers.
     */
    suspend fun dislikeAlbum(ref: String?, title: String, artist: String, tracks: List<Track>, context: String?, page: suspend () -> List<Track> = { emptyList() }) {
        val keys = AlbumKeys.of(ref, title, artist)
        val refused = refuse(
            Refusal.Kind.ALBUM, title, RefusalRows.blockable(artist), keys + tracks.map { it.id }, artistKeysOf(artist, tracks), renews = true,
        ) {
            keys.forEach { dao.removeFeedback(FeedbackKind.LIKE_ALBUM.name, it) }
            RefusalRows.album(ref, title, artist, System.currentTimeMillis(), context).forEach { dao.putFeedback(it) }
            setAside(tracks, context)
            dao.removeItemsOfAlbum(ref.orEmpty(), title, artist)
            smart.albumRefused(artist)
        }
        val known = tracks.mapTo(HashSet()) { it.id }
        val late = page().filter { it.id !in known }
        if (late.isEmpty()) return
        refusing.withLock {
            if (refused.id in takenBack) return
            val before = before(late.mapTo(HashSet()) { it.id }, artistKeysOf(artist, late))
            database.withTransaction { setAside(late, context) }
            if (_refusal.value?.id == refused.id) beforeRefusal = beforeRefusal?.plus(before)
        }
    }

    private fun artistKeysOf(artist: String, tracks: List<Track>) = tracks.mapTo(hashSetOf(ArtistNames.primaryKey(artist))) { ArtistNames.primaryKey(it.artist) }

    /** The songs of a refused album: out of the likes, of the favourites, and of what is proposed. */
    private suspend fun setAside(tracks: List<Track>, context: String?) {
        if (tracks.isEmpty()) return
        val all = dao.allFeedback()
        for (track in tracks) {
            playlists.removeFavorite(track.id)
            dao.removeFeedback(FeedbackKind.LIKE.name, track.id)
        }
        RefusalRows.songsOfAlbum(tracks, all, System.currentTimeMillis(), context).forEach { dao.putFeedback(it) }
        val ids = tracks.map { it.id }
        playlists.removeFromAutoPlaylists(ids)
        ids.chunked(500).forEach { dao.removeItems(it) }
        tracks.forEach { smart.setAside(it) }
    }

    // --- the last refusal, and how it is taken back ---

    private val refusing = Mutex()
    private val refusalIds = java.util.concurrent.atomic.AtomicLong()
    private val _refusal = MutableStateFlow<Refusal?>(null)

    /** What was just refused, for as long as it can be taken back; null the rest of the time. */
    val refusal: StateFlow<Refusal?> = _refusal.asStateFlow()

    // Both under [refusing].
    private var beforeRefusal: BeforeRefusal? = null
    private var renewalOwed = false
    private var owedBeforeRefusal = false
    private val takenBack = HashSet<Long>()

    /** The refusal is written at once; the playlists are made again without it only once it can no longer be taken back. */
    private suspend fun refuse(
        kind: Refusal.Kind, name: String, blockable: String?, subjects: Set<String>, artistKeys: Set<String>, renews: Boolean, write: suspend () -> Unit,
    ): Refusal = refusing.withLock {
        val before = before(subjects, artistKeys)
        // A block reads what is shown through a flow, which a transaction would not answer.
        if (kind == Refusal.Kind.ARTIST) write() else database.withTransaction { write() }
        val refused = Refusal(refusalIds.incrementAndGet(), kind, name, blockable)
        owedBeforeRefusal = renewalOwed
        renewalOwed = renewalOwed || renews
        beforeRefusal = before
        _refusal.value = refused
        scope.launch {
            kotlinx.coroutines.delay(REFUSAL_SHOWN_MS)
            val renew = refusing.withLock {
                if (_refusal.value?.id == refused.id) { _refusal.value = null; beforeRefusal = null }
                // Another refusal took its place: the renewal waits for that one.
                (renewalOwed && _refusal.value == null).also { if (it) renewalOwed = false }
            }
            if (renew) runCatching { refreshNow() }
        }
        refused
    }

    private suspend fun before(subjects: Set<String>, artistKeys: Set<String>): BeforeRefusal {
        val (favorites, kept) = playlists.entriesARefusalTakes(subjects)
        return BeforeRefusal(
            subjects, dao.allFeedback().filter { it.subject in subjects }, favorites, kept, dao.observeAllItems().first(),
            dao.states().associate { it.kindKey to it.generatedAtMs }, smart.scoresOf(subjects.filterNot { it.startsWith("album:") }, artistKeys),
        )
    }

    /** "Annuler": everything the refusal [id] changed is put back as it was. Nothing happens once its message is gone. */
    suspend fun takeBack(id: Long) = refusing.withLock {
        val before = beforeRefusal?.takeIf { _refusal.value?.id == id } ?: return@withLock
        val shown = dao.observeAllItems().first().mapTo(HashSet()) { it.kindKey to it.position }
        val unmoved = dao.states().associate { it.kindKey to it.generatedAtMs } == before.madeAt
        database.withTransaction {
            val back = RefusalRows.takeBack(before.feedback, dao.allFeedback(), before.subjects)
            back.remove.forEach { dao.removeFeedback(it.kind, it.subject) }
            back.put.forEach { dao.putFeedback(it) }
            playlists.putBack(before.favorites)
            // Made again meanwhile, the playlists are what the renewal chose: the old songs are not mixed into them.
            if (unmoved) {
                playlists.putBack(before.kept)
                dao.putItems(before.items.filter { (it.kindKey to it.position) !in shown })
            }
        }
        smart.putBack(before.scores)
        takenBack += id
        renewalOwed = owedBeforeRefusal
        beforeRefusal = null
        _refusal.value = null
    }

    /** Blocks [name] as [blockArtist] does, with a message to take it back. */
    suspend fun refuseArtist(name: String) {
        val key = ArtistNames.key(name)
        if (key.isEmpty()) return
        refuse(Refusal.Kind.ARTIST, name.trim(), null, setOf(key), setOf(key), renews = true) { blockArtist(name) }
    }

    /** "J'aime" on an album: it counts for the album itself, even when its songs cannot be fetched, and for each song known. */
    suspend fun likeAlbum(ref: String?, title: String, artist: String, tracks: List<Track>, context: String?) {
        AlbumKeys.of(ref, title, artist).forEach { key ->
            dao.removeFeedback(FeedbackKind.DISLIKE_ALBUM.name, key)
            dao.putFeedback(FeedbackEntity(FeedbackKind.LIKE_ALBUM.name, key, artist, title, System.currentTimeMillis(), context))
        }
        // Its songs are liked for taste; the favourites are what was chosen song by song.
        tracks.forEach { markLiked(it, context) }
        // The songs carry the artist's affinity when there are any; with none, the album does.
        if (tracks.isEmpty()) smart.artistLiked(artist)
    }

    suspend fun unlikeAlbum(ref: String?, title: String, artist: String, tracks: List<Track>) {
        AlbumKeys.of(ref, title, artist).forEach { dao.removeFeedback(FeedbackKind.LIKE_ALBUM.name, it) }
        tracks.forEach { markUnliked(it) }
    }

    /** Hides a song without saying anything about the artist or the genre. */
    suspend fun hide(track: Track) = answer(FeedbackKind.HIDE, track, null)

    /** "Déjà connu": not a rejection — the song just is not a discovery. */
    suspend fun markKnown(track: Track) = answer(FeedbackKind.KNOWN, track, null)

    /** Excludes [name] from all seven playlists, collaborations included, and takes their songs out of those shown. */
    suspend fun blockArtist(name: String) {
        val key = ArtistNames.key(name)
        if (key.isEmpty()) return
        dao.putFeedback(FeedbackEntity(FeedbackKind.BLOCK_ARTIST.name, key, name.trim(), "", System.currentTimeMillis(), null))
        smart.artistBlocked(name, true)
        val blocked = store.blockedArtists()
        val shown = dao.observeAllItems().first()
        val gone = shown.filter { ArtistNames.involves(ArtistNames.creditsOf(it.artist, it.title), it.artist, blocked) }.map { it.trackId }
        playlists.removeFromAutoPlaylists(gone)
        dao.removeItems(gone)
    }

    suspend fun unblockArtist(key: String) {
        dao.removeFeedback(FeedbackKind.BLOCK_ARTIST.name, key)
        smart.artistBlocked(key, false)
    }

    /**
     * Forgets what was learned: listens, likes and dislikes, what was proposed. Kept: the blocked artists, the artists
     * typed in and the consent — those are settings — and the library, the hearts and the playlists, which are the
     * listener's own and keep informing the profile.
     */
    suspend fun resetProfile() {
        database.withTransaction {
            dao.clearListens()
            dao.clearOpinions()
            dao.clearHistory()
            dao.clearStates()
            // What was proposed came from the profile that is gone: the playlists are made again from the next renewal.
            dao.clearAllItems()
        }
    }

    private companion object {
        /** Bumped when the rules that choose songs change in a way that makes earlier playlists wrong. */
        const val RULES_VERSION = 34
        /** The rules version from which nothing is owed for the tests of December (see [ListenHistory]). */
        const val TESTS_FORGIVEN = 33
        /** The rules version from which the artists played no longer carry skips older than the history kept. */
        const val PENALTIES_FORGIVEN = 32
        /** The rules version from which songs passed over in a flash stopped counting as refused. */
        const val PASS_OVERS_PARDONED = 30
        /** How long a refusal can be taken back. */
        const val REFUSAL_SHOWN_MS = 7_000L
    }
}
