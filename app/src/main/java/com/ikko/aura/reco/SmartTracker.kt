package com.ikko.aura.reco

import com.ikko.aura.data.model.Track
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray

/**
 * Keeps [TrackStatsEntity] and [ArtistMetaEntity] up to date from what the listener does, and feeds the session's memory. Every
 * write is off the main thread and one at a time, and a failed write is dropped: the player never waits on it.
 */
@Singleton
class SmartTracker @Inject constructor(
    private val dao: SmartDao,
    private val enricher: dagger.Lazy<LastFmEnricher>,
    private val acoustics: AcousticBridge,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    val session = SessionContext()
    private val skipBursts = SkipBursts.Live()
    private var lastHeardTrackId: String? = null
    private var lastHeardEndedAtMs: Long = 0L

    private fun fresh(track: Track, now: Long) = TrackStatsEntity(
        trackId = track.id,
        addedTimestamp = if (track.addedAtSec > 0) track.addedAtSec * 1000 else now,
        artistKey = ArtistNames.primaryKey(track.artist),
        albumKey = track.albumId.toString(),
        canonicalKey = TrackIdentity.canonicalKey(track.artist, track.title),
    )

    private suspend fun genresOf(artistKey: String): Set<String> =
        dao.artist(artistKey)?.genresJson?.let { runCatching { JSONArray(it) }.getOrNull() }
            ?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }.orEmpty()

    /** An artist's score moves with its songs', by [RecommendationConfig.ARTIST_ECHO]. */
    private suspend fun echo(track: Track, artistKey: String, delta: Double, blocked: Boolean? = null) {
        if (artistKey.isEmpty()) return
        val now = System.currentTimeMillis()
        dao.updateArtist(artistKey, ArtistNames.primary(track.artist)) { meta ->
            val kept = AffinityDecay.of(meta.affinityScore, meta.affinityUpdatedAt, now)
            meta.copy(affinityScore = kept + delta * RecommendationConfig.ARTIST_ECHO, affinityUpdatedAt = now, isBlocked = blocked ?: meta.isBlocked)
        }
    }

    /**
     * [track] was left: how much of it was heard, how it was left, whether the listener had started it and whether the queue only
     * reached it by itself ([autoplay]: the automix, a radio).
     */
    fun listenEnded(track: Track, playedMs: Long, durationMs: Long, transition: Transition, manualStart: Boolean, autoplay: Boolean = false) {
        val now = System.currentTimeMillis()
        val event = ListenEvent(playedMs, if (durationMs > 0) durationMs else track.durationMs, transition, manualStart, now, autoplay)
        if (AffinityScorer.isGlance(event)) return
        // Going through songs one after the other: the song is not refused, and nothing is learned of it.
        val verdictNow = ListenRules.verdict(event.playedMs, event.durationMs, event.transition)
        if (verdictNow == ListenRules.Verdict.SKIPPED_INSTANT && synchronized(skipBursts) { skipBursts.skipped(now) }) return
        scope.launch {
            runCatching {
                mutex.withLock {
                    var delta = 0.0
                    val updated = dao.updateStats(fresh(track, now)) { before ->
                        val canonical = if (before.canonicalKey.isEmpty()) before.copy(canonicalKey = TrackIdentity.canonicalKey(track.artist, track.title)) else before
                        val r = AffinityScorer.apply(canonical, event)
                        delta = r.delta
                        r.stats
                    }
                    echo(track, updated.artistKey, delta)
                    session.recordPlay(track.id, updated.artistKey)
                    val verdict = ListenRules.verdict(event.playedMs, event.durationMs, event.transition)
                    val heard = verdict == ListenRules.Verdict.COMPLETED || verdict == ListenRules.Verdict.REPLAY || verdict == ListenRules.Verdict.PARTIAL
                    if (heard) {
                        val prev = lastHeardTrackId
                        val startedAtMs = now - playedMs.coerceAtLeast(0L)
                        if (prev != null && prev != track.id && startedAtMs - lastHeardEndedAtMs < CHAIN_WINDOW_MS) {
                            dao.bumpTransition(prev, track.id, now)
                        }
                        lastHeardTrackId = track.id
                        lastHeardEndedAtMs = now
                    } else {
                        lastHeardTrackId = null
                        lastHeardEndedAtMs = 0L
                    }
                    // What Last.fm says of this artist is fetched in the background, when it is old.
                    enricher.get().listened(track.artist)
                    if (delta <= RecommendationConfig.QUICK_SKIP) {
                        session.recordQuickSkip(genresOf(updated.artistKey))
                        // Left within seconds: this song and, a little, its artist rest for a while.
                        session.recordFastSkip(track.id, updated.artistKey, now)
                    }
                    // A song heard enough to say what the session sounds like.
                    if (playedMs >= RecommendationConfig.QUICK_SKIP_MS) acoustics.of(track.id)?.let { session.recordAcoustics(it.bpm, it.energy) }
                }
            }
        }
    }

    fun liked(track: Track) = write(track) { s, now -> AffinityScorer.liked(s, now) }
    fun unliked(track: Track) = write(track) { s, now -> AffinityScorer.unliked(s, now) }
    fun disliked(track: Track) = write(track) { s, now -> AffinityScorer.disliked(s, now) }

    /** A song set aside with its album: it is not proposed again, and its artist hears of it once, by [albumRefused]. */
    fun setAside(track: Track) = write(track, echoes = false) { s, now -> AffinityScorer.disliked(s, now) }

    /** An album refused: its artist goes down by what one refused song costs, whatever the number of songs. */
    fun albumRefused(artist: String) {
        val key = ArtistNames.primaryKey(artist)
        if (key.isEmpty()) return
        scope.launch {
            runCatching {
                mutex.withLock {
                    val now = System.currentTimeMillis()
                    dao.updateArtist(key, ArtistNames.primary(artist)) { meta ->
                        val kept = AffinityDecay.of(meta.affinityScore, meta.affinityUpdatedAt, now)
                        meta.copy(affinityScore = kept + RecommendationConfig.INSTANT_SKIP * RecommendationConfig.ARTIST_ECHO, affinityUpdatedAt = now)
                    }
                }
            }
        }
    }

    /** What was known of some songs and artists at one moment; null for the ones nothing was known of. */
    class Scores internal constructor(internal val songs: Map<String, TrackStatsEntity?>, internal val artists: Map<String, ArtistMetaEntity?>) {
        internal operator fun plus(more: Scores) = Scores(more.songs + songs, more.artists + artists)
    }

    internal suspend fun scoresOf(trackIds: Collection<String>, artistKeys: Collection<String>): Scores = mutex.withLock {
        Scores(trackIds.associateWith { dao.stats(it) }, artistKeys.filter { it.isNotEmpty() }.associateWith { dao.artist(it) })
    }

    /** Puts back what the listener's answer changed in [was], and only that: the plays counted meanwhile stay counted. */
    internal suspend fun putBack(was: Scores) = mutex.withLock {
        for ((id, old) in was.songs) {
            val now = dao.stats(id) ?: continue
            val s = old ?: TrackStatsEntity(id)
            dao.putStats(now.copy(isLiked = s.isLiked, isDisliked = s.isDisliked, affinityScore = s.affinityScore, consecutiveSkips = s.consecutiveSkips, affinityAtMs = s.scoreClock))
        }
        for ((key, old) in was.artists) {
            if (dao.artist(key) == null) continue
            dao.updateArtist(key, old?.name ?: key) { it.copy(isBlocked = old?.isBlocked ?: false, affinityScore = old?.affinityScore ?: 0.0, affinityUpdatedAt = old?.affinityUpdatedAt ?: 0L) }
        }
    }

    private fun write(track: Track, echoes: Boolean = true, change: (TrackStatsEntity, Long) -> AffinityScorer.Result) {
        val now = System.currentTimeMillis()
        scope.launch {
            runCatching {
                mutex.withLock {
                    var delta = 0.0
                    val updated = dao.updateStats(fresh(track, now)) { before ->
                        val canonical = if (before.canonicalKey.isEmpty()) before.copy(canonicalKey = TrackIdentity.canonicalKey(track.artist, track.title)) else before
                        val r = change(canonical, now)
                        delta = r.delta
                        r.stats
                    }
                    if (echoes) echo(track, updated.artistKey, delta)
                }
            }
        }
    }

    /** An artist chosen in the taste picker: a strong start for its affinity, on top of what was learned. */
    fun artistPicked(name: String) {
        scope.launch {
            runCatching {
                mutex.withLock {
                    val key = ArtistNames.key(name)
                    dao.updateArtist(key, name) { meta ->
                        meta.copy(affinityScore = maxOf(meta.affinityScore, PICKED_AFFINITY), affinityUpdatedAt = System.currentTimeMillis(), isBlocked = false)
                    }
                }
                enricher.get().listened(name)
            }
        }
    }

    /** An artist whose album the listener liked, with no song of it known: the artist weighs more for it. */
    fun artistLiked(name: String) {
        scope.launch {
            runCatching {
                mutex.withLock {
                    val key = ArtistNames.key(name)
                    val now = System.currentTimeMillis()
                    dao.updateArtist(key, name) { meta ->
                        meta.copy(affinityScore = maxOf(AffinityDecay.of(meta.affinityScore, meta.affinityUpdatedAt, now), 0.0) + RecommendationConfig.LIKE, affinityUpdatedAt = now, isBlocked = false)
                    }
                }
                enricher.get().listened(name)
            }
        }
    }

    /**
     * Takes back, once, what the songs passed over in under a second and a half cost their songs and their artists before such passes
     * stopped counting (see [PassOvers]). Nothing is deleted: each score gets back exactly what those passes took, faded as it had faded.
     */
    suspend fun pardonPassOvers(listens: List<PassOvers.Listen>, nowMs: Long = System.currentTimeMillis(), times: Int = 1) = mutex.withLock {
        // [times] -1 takes back a pardon given once too often.
        val owed = PassOvers.owed(listens, nowMs).mapValues { (_, o) -> PassOvers.Owed(o.points * times, o.count * times) }
        if (owed.isEmpty()) return@withLock
        val byArtist = HashMap<String, Double>()
        val repaired = dao.allStats().mapNotNull { s ->
            val o = owed[s.trackId] ?: return@mapNotNull null
            // A song refused by name stays refused.
            if (s.isDisliked) return@mapNotNull null
            if (s.artistKey.isNotEmpty()) byArtist.merge(s.artistKey, o.points, Double::plus)
            PassOvers.repair(s, o, nowMs)
        }
        if (repaired.isNotEmpty()) dao.putAllStats(repaired)
        val artists = dao.allArtists().mapNotNull { a ->
            val points = byArtist[a.artistKey] ?: return@mapNotNull null
            if (a.isBlocked) return@mapNotNull null
            a.copy(
                affinityScore = AffinityDecay.of(a.affinityScore, a.affinityUpdatedAt, nowMs) + points * RecommendationConfig.ARTIST_ECHO,
                affinityUpdatedAt = nowMs,
            )
        }
        if (artists.isNotEmpty()) dao.putArtists(artists)
        android.util.Log.i("Reco", "pass-overs pardoned (x$times): ${repaired.size} songs, ${artists.size} artists")
    }

    /**
     * Once: the artists the listener plays ([played]) lose what their songs and they themselves still owe below zero, penalties of skips the
     * history no longer holds. A blocked artist and a song refused by name keep theirs.
     */
    suspend fun forgivePlayedArtists(played: Set<String>, nowMs: Long = System.currentTimeMillis()) = mutex.withLock {
        if (played.isEmpty()) return@withLock
        val songs = dao.allStats().mapNotNull { PassOvers.forgive(it, played, nowMs) }
        if (songs.isNotEmpty()) dao.putAllStats(songs)
        val artists = dao.allArtists().mapNotNull { a ->
            if (a.isBlocked || a.artistKey !in played) return@mapNotNull null
            if (AffinityDecay.of(a.affinityScore, a.affinityUpdatedAt, nowMs) >= 0.0) return@mapNotNull null
            a.copy(affinityScore = 0.0, affinityUpdatedAt = nowMs)
        }
        if (artists.isNotEmpty()) dao.putArtists(artists)
        android.util.Log.i("Reco", "old penalties forgiven: ${songs.size} songs, ${artists.size} artists")
    }

    /**
     * Once: the songs and the artists the tests of December left below zero (see [ListenHistory]) are set back to what the skips of
     * [sinceTests] and the songs refused ([refusedOf], by artist) cost. What is above zero, refused or blocked is not touched.
     */
    suspend fun forgiveTests(sinceTests: List<ListenEntity>, refusedOf: Map<String, Int>, nowMs: Long = System.currentTimeMillis()) = mutex.withLock {
        val owed = ListenHistory.owedSinceTests(sinceTests.map { PassOvers.Listen(it.trackId, it.outcome, it.playedMs, it.endedAtMs) }, nowMs)
        val songs = dao.allStats().mapNotNull { ListenHistory.setRight(it, owed[it.trackId], nowMs) }
        if (songs.isNotEmpty()) dao.putAllStats(songs)
        val owedByArtist = HashMap<String, Double>()
        for (l in sinceTests.distinctBy { it.trackId }) owed[l.trackId]?.let { owedByArtist.merge(ArtistNames.primaryKey(l.artist), it.points, Double::plus) }
        val artists = dao.allArtists().mapNotNull { ListenHistory.setRight(it, owedByArtist[it.artistKey] ?: 0.0, refusedOf[it.artistKey] ?: 0, nowMs) }
        if (artists.isNotEmpty()) dao.putArtists(artists)
        android.util.Log.i("Reco", "tests forgiven: ${songs.size} songs, ${artists.size} artists")
    }

    /** An artist blocked (or let back) by the listener. */
    fun artistBlocked(name: String, blocked: Boolean) {
        scope.launch {
            runCatching {
                mutex.withLock {
                    val key = ArtistNames.key(name)
                    dao.updateArtist(key, name) { meta -> meta.copy(isBlocked = blocked) }
                }
                // What Last.fm lists as close to a blocked artist is learned now: it weighs against those artists too.
                if (blocked) enricher.get().listened(name)
            }
        }
    }

    private companion object {
        const val PICKED_AFFINITY = 30.0
        const val CHAIN_WINDOW_MS = 30L * 60_000L
    }
}
