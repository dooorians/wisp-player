package com.ikko.aura.data.credits

import com.ikko.aura.data.cache.RemoteCacheDao
import com.ikko.aura.data.cache.RemoteCacheEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Who is on each YouTube Music song, by its id (`ytm:<videoId>`): the artists its page lists ("Titre · Angèle · Dua Lipa"), which the
 * source's lists and album pages leave out (they name the main artist only). Read once a song, one song at a time for the whole app,
 * and kept in the remote cache (`credits:<videoId>`, the names one a line; empty: nobody else), for good: a song's credits do not change.
 *
 * What is on screen is read first ([want], the last 40 asked, the newest first); then the library ([backlog]), with a pause between two.
 * A read that fails keeps nothing: the song is asked again the next time it is shown, and backlog reads back off exponentially so offline
 * or rate-limited sessions never burn through the library.
 */
@Singleton
class TrackCreditsStore internal constructor(
    private val dao: RemoteCacheDao,
    private val read: (String) -> List<String>,
    private val scope: CoroutineScope,
    private val backlogPauseMs: Long = 800L,
    private val enabled: () -> Boolean = { true },
    private val failureBackoffBaseMs: Long = 30_000L,
    private val failureBackoffMaxMs: Long = 600_000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val awaitStart: suspend () -> Unit = {},
    private val onScreenWorkers: Int = 1,
    /** The same as [read] for several songs at once, with what the source said of others in the same answers; null: only [read]. */
    private val readTogether: ((List<String>) -> Map<String, List<String>>)? = null,
    /** How a read of the library goes, which nobody is waiting for. */
    private val aside: suspend (suspend () -> Boolean) -> Boolean = { it() },
) {
    @Inject
    constructor(dao: RemoteCacheDao, ytm: com.ikko.aura.source.ytm.YtmClient) : this(
        dao = dao,
        read = { videoId -> ytm.trackArtists(videoId) },
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        backlogPauseMs = 800L,
        enabled = { ytm.isEnabled() },
        awaitStart = { com.ikko.aura.startup.FirstFrame.await() },
        onScreenWorkers = 3,
        readTogether = ytm::creditsOf,
        aside = { read ->
            val door = com.ikko.aura.source.ytm.YtmClient.door
            door.turn(LIBRARY_SPARE)
            kotlinx.coroutines.withContext(door.inBackground) { read() }
        },
    )

    private val _credits = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    /** The credits known, by track id. */
    val credits: StateFlow<Map<String, List<String>>> = _credits.asStateFlow()

    private val lock = Any()
    private val onScreen = ArrayDeque<String>()
    private val inFlight = HashSet<String>()
    private val waiting = ArrayDeque<String>()
    private val inBacklog = HashSet<String>()
    /** Asked with others and not named in the answer: to be asked by themselves. */
    private val alone = HashSet<String>()
    private val together = if (readTogether == null) 1 else TOGETHER_MAX

    /** The next songs of [queue] to ask in one question. Under [lock]. */
    private fun take(queue: ArrayDeque<String>): List<String> {
        val out = ArrayList<String>()
        while (out.size < together && queue.isNotEmpty()) {
            val id = queue.first()
            if (id in alone && out.isNotEmpty()) break
            queue.removeFirst()
            if (!known(id) && inFlight.add(id)) out += id
            if (id in alone && out.isNotEmpty()) break
        }
        return out
    }
    private val wake = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch {
            awaitStart()
            val kept = runCatching { dao.getByPrefix(PREFIX, PREFIX_END) }.getOrDefault(emptyList())
            if (kept.isNotEmpty()) {
                val known = kept.associate { row -> YTM + row.key.removePrefix(PREFIX) to namesOf(row.value) }
                _credits.update { known + it }
            }
            // Extra lightweight workers handle on-screen want() requests in parallel (~100ms each)
            // so visible featurings populate near-instantly, while the main worker also drains the backlog politely.
            repeat((onScreenWorkers - 1).coerceAtLeast(0)) {
                launch { workOnScreenOnly() }
            }
            work()
        }
    }

    private fun known(id: String) = id in _credits.value

    /** A row on screen shows [trackId]: its credits are read before anything else, when they are not known yet. */
    fun want(trackId: String) {
        if (!trackId.startsWith(YTM) || known(trackId)) return
        synchronized(lock) {
            if (trackId in inFlight) return
            onScreen.remove(trackId)
            onScreen.addFirst(trackId)
            while (onScreen.size > ON_SCREEN_MAX) onScreen.removeLast()
        }
        wake.trySend(Unit)
    }

    /** The songs of the library: read when nothing on screen waits, one every [backlogPauseMs]. */
    fun backlog(trackIds: List<String>) {
        synchronized(lock) {
            for (id in trackIds) if (id.startsWith(YTM) && !known(id) && inBacklog.add(id)) waiting.addLast(id)
        }
        wake.trySend(Unit)
    }

    /** The rows of a list are shown one after the other in the same moment: they are asked together. */
    private suspend fun takeOnScreen(): List<String> {
        if (synchronized(lock) { onScreen.isEmpty() }) return emptyList()
        if (together > 1) delay(GATHER_MS)
        return synchronized(lock) { take(onScreen) }
    }

    private suspend fun workOnScreenOnly() {
        while (true) {
            val ids = if (enabled()) takeOnScreen() else emptyList()
            if (ids.isEmpty()) {
                wake.receive()
                continue
            }
            ask(ids, onScreen) { fetchAndStore(ids) }
        }
    }

    /** Asks [ids], taken from [queue]: those the answer leaves out go back to it, to be asked alone. */
    private suspend fun ask(ids: List<String>, queue: ArrayDeque<String>, read: suspend () -> Boolean): Boolean {
        val ok = try {
            read()
        } finally {
            synchronized(lock) { inFlight.removeAll(ids.toSet()) }
        }
        synchronized(lock) {
            if (ok && ids.size > 1) ids.filterNot(::known).forEach { alone += it; queue.addLast(it) }
        }
        if (synchronized(lock) { onScreen.isNotEmpty() }) wake.trySend(Unit)
        return ok
    }

    private suspend fun fetchAndStore(ids: List<String>): Boolean {
        val videoIds = ids.map { it.removePrefix(YTM) }
        val names = try {
            readTogether?.invoke(videoIds) ?: videoIds.associateWith(read)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return false
        val fresh = names.filterKeys { it in videoIds || !known(YTM + it) }.mapValues { (_, who) -> who.map { it.trim() }.filter { it.isNotEmpty() }.distinct() }
        val now = System.currentTimeMillis()
        runCatching { dao.putAll(fresh.map { (song, who) -> RemoteCacheEntity(PREFIX + song, who.joinToString("\n"), now) }) }
        _credits.update { it + fresh.mapKeys { (song, _) -> YTM + song } }
        return true
    }

    private suspend fun work() {
        var consecutiveBacklogFailures = 0
        var backlogRetryAtMs = 0L
        while (true) {
            val isEnabled = enabled()
            val seen = if (isEnabled) takeOnScreen() else emptyList()
            if (seen.isNotEmpty()) {
                if (ask(seen, onScreen) { fetchAndStore(seen) }) {
                    consecutiveBacklogFailures = 0
                    backlogRetryAtMs = 0L
                }
                continue
            }
            val now = clockMs()
            val ids = if (isEnabled && now >= backlogRetryAtMs) synchronized(lock) { take(waiting) } else emptyList()
            if (ids.isEmpty()) {
                val hasWaiting = synchronized(lock) { waiting.isNotEmpty() }
                if (isEnabled && hasWaiting && backlogRetryAtMs > now) {
                    withTimeoutOrNull(backlogRetryAtMs - now) { wake.receive() }
                } else {
                    wake.receive()
                }
                continue
            }
            if (ask(ids, waiting) { aside { fetchAndStore(ids) } }) {
                consecutiveBacklogFailures = 0
                backlogRetryAtMs = 0L
                delay(backlogPauseMs)
                wake.trySend(Unit)
            } else {
                // Keep the songs at the head of the backlog and back off exponentially instead of burning through the library.
                synchronized(lock) { ids.asReversed().forEach(waiting::addFirst) }
                val waitMs = (failureBackoffBaseMs * (1L shl consecutiveBacklogFailures.coerceAtMost(5)))
                    .coerceAtMost(failureBackoffMaxMs)
                consecutiveBacklogFailures++
                backlogRetryAtMs = clockMs() + waitMs
            }
        }
    }

    private fun namesOf(value: String) = value.split('\n').map { it.trim() }.filter { it.isNotEmpty() }

    private companion object {
        const val LIBRARY_SPARE = 20
        const val YTM = "ytm:"
        // Bumped to credits4: now populated directly from YTM's /youtubei/v1/next artist byline (zero producers/composers).
        const val PREFIX = "credits4:"
        /** Just past every `credits4:` key, for a range query. */
        const val PREFIX_END = "credits4;"
        const val ON_SCREEN_MAX = 40
        const val TOGETHER_MAX = 50
        const val GATHER_MS = 60L
    }
}
