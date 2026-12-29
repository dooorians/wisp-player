package com.ikko.aura.source.ytm

import android.content.Context
import android.content.Intent
import android.os.Environment
import androidx.core.content.ContextCompat
import com.ikko.aura.catalog.DownloadDao
import com.ikko.aura.catalog.YtmDownloadEntity
import com.ikko.aura.data.model.Track
import com.ikko.aura.net.NetGuard
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.withLock

enum class DownloadState { QUEUED, DOWNLOADING, DONE, FAILED }

/** What the screens show of a song's download: its state, and how far a running one has got (0..1). */
data class DownloadEntry(
    val state: DownloadState,
    val progress: Float = 0f,
    /** Le titre a un fichier sur l'appareil, même pendant qu'un FLAC se télécharge pour le remplacer ou après que ce FLAC a échoué. */
    val onDevice: Boolean = state == DownloadState.DONE,
    /** Ce fichier est un FLAC. */
    val flac: Boolean = false,
    /** [state] est celui d'un FLAC demandé pour ce titre. */
    val asFlac: Boolean = false,
    /** Un FLAC demandé pour ce titre n'est pas arrivé ; son fichier d'avant est resté. */
    val flacFailed: Boolean = false,
)

/** Les téléchargements tels que l'app les connaît avant d'avoir lu la base : rien n'est dit d'aucun titre. */
val DownloadsNotRead: Map<String, DownloadEntry> = mapOf("" to DownloadEntry(DownloadState.QUEUED))

/**
 * L'état de chaque titre. Un FLAC demandé pour un titre ([links] : clé du FLAC → clé du titre) se montre sur ce titre : son avancement tant
 * qu'il se télécharge, et son échec ; si le titre a déjà un fichier, il reste ce qu'il était, l'échec noté à part ([DownloadEntry.flacFailed]).
 */
internal fun downloadEntriesOf(rows: List<YtmDownloadEntity>, links: Map<String, String>, progress: Map<String, Float>): Map<String, DownloadEntry> {
    fun stateOf(row: YtmDownloadEntity) = runCatching { DownloadState.valueOf(row.state) }.getOrDefault(DownloadState.FAILED)
    val out = HashMap<String, DownloadEntry>(rows.size * 2)
    for (row in rows) {
        val state = stateOf(row)
        out[row.key] = DownloadEntry(
            state = state,
            progress = progress[row.key] ?: if (state == DownloadState.DONE) 1f else 0f,
            flac = state == DownloadState.DONE && row.mime.contains("flac", ignoreCase = true),
            asFlac = FlacTwins.isFlacSource(row.key),
        )
    }
    if (links.isEmpty()) return out
    val asked = rows.filter { it.key in links && stateOf(it) != DownloadState.DONE }
    for (row in asked.sortedBy { if (stateOf(it) == DownloadState.FAILED) 0 else 1 }) {
        val song = links.getValue(row.key)
        val own = out[song]
        val entry = out.getValue(row.key)
        if (entry.state == DownloadState.FAILED && own != null && own.state != DownloadState.FAILED) {
            if (!own.flac) out[song] = own.copy(flacFailed = true)
            continue
        }
        out[song] = entry.copy(onDevice = own?.onDevice == true, flac = own?.flac == true, asFlac = true)
    }
    // Une file d'attente peut encore nommer un titre par la clé de son FLAC.
    for ((flac, song) in links) if (flac !in out) out[song]?.takeIf { it.flac }?.let { out[flac] = it }
    return out
}

/**
 * Songs kept as files. A download is the same best audio-only stream the player would play, written whole into the
 * app's own music folder as it came (Opus in WebM, or AAC in MP4): no conversion, no tags — the catalogue holds the
 * title, artist and cover. A downloaded song plays from its file whatever the network, and the source being switched
 * off, and is a local file as far as Automix is concerned.
 *
 * A [DownloadService] keeps the process alive while the queue runs; this class holds the queue (in Room, so it
 * survives a kill) and does the work.
 */
@Singleton
class YtmDownloads @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: DownloadDao,
    private val client: YtmClient,
    private val library: YtmLibrary,
    private val remote: com.ikko.aura.source.remote.RemoteSources,
    private val jioSaavn: com.ikko.aura.source.jiosaavn.JioSaavnClient,
    private val hiFi: com.ikko.aura.source.hifi.HiFiClient,
    private val addonStore: com.ikko.aura.source.addon.AddonStore,
    private val addonClient: com.ikko.aura.source.addon.AddonClient,
    private val finds: com.ikko.aura.source.hifi.FlacFinds,
    private val elsewhere: com.ikko.aura.source.SongElsewhere,
    private val listens: com.ikko.aura.reco.RecoDao,
    private val stats: com.ikko.aura.reco.SmartDao,
) {
    private val running = MutableStateFlow<Map<String, Float>>(emptyMap())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** How many times each failed song has been asked again without the user asking (see [DownloadRetry]). */
    private val retries by lazy { context.getSharedPreferences("download_retries", Context.MODE_PRIVATE) }

    @Volatile private var queueRuns = false

    /**
     * De quel titre chaque FLAC demandé est le fichier : clé du FLAC → clé du titre. Gardé d'un lancement à l'autre, pour qu'un téléchargement
     * repris plus tard retrouve son titre, et qu'une file d'attente qui nomme encore le FLAC trouve son fichier.
     */
    private val linkStore by lazy { context.getSharedPreferences("flac_links", Context.MODE_PRIVATE) }
    private val links by lazy { MutableStateFlow(linkStore.all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()) }

    private fun link(pairs: Map<String, String>) {
        if (pairs.isEmpty()) return
        linkStore.edit().apply { pairs.forEach { (flac, song) -> putString(flac, song) } }.apply()
        links.update { it + pairs }
    }

    /** Every song with a download row, with its state; a running one carries its progress. */
    val entries: Flow<Map<String, DownloadEntry>> = combine(
        dao.observeAll().distinctUntilChanged(), flow { emitAll(links) }, running,
    ) { rows, links, progress -> downloadEntriesOf(rows, links, progress) }.conflate().distinctUntilChanged().flowOn(kotlinx.coroutines.Dispatchers.Default) // Rebuilt off the main thread, whoever is listening.

    val doneBytes: Flow<Long> = dao.observeAll().map { rows -> rows.filter { it.state == "DONE" }.sumOf { it.bytes } }
    val failedCount: Flow<Int> = dao.observeAll().map { rows -> rows.count { it.state == "FAILED" } }
    val doneCount: Flow<Int> = dao.observeAll().map { rows -> rows.count { it.state == "DONE" } }

    private val directory: File
        get() = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir, "ytm").apply { mkdirs() }

    /** The file of a finished download, or null: not downloaded, or its file has gone. */
    suspend fun fileFor(key: String): Pair<File, String>? {
        val row = dao.get(key)?.takeIf { it.state == "DONE" }
            // Un titre en file d'attente sous la clé de son FLAC : ce FLAC est devenu le fichier du titre.
            ?: return if (FlacTwins.isFlacSource(key)) links.value[key]?.let { fileFor(it) }?.takeIf { it.second.contains("flac", ignoreCase = true) } else null
        val file = File(row.filePath)
        if (!file.exists() || file.length() == 0L) {
            dao.delete(listOf(key))
            return null
        }
        return file to row.mime
    }

    /** Queues these songs (those already queued or done are left as they are) and starts the service. */
    suspend fun enqueue(tracks: List<Track>) {
        val (fromFlac, ordinary) = tracks.filter(YtmLibrary::isStreamed).distinctBy { it.id }.partition { FlacTwins.isFlacSource(it.id) }
        val streamed = ordinary + if (fromFlac.isEmpty()) emptyList() else withoutTwin(fromFlac)
        if (streamed.isEmpty()) return
        // Demandés en qualité ordinaire : leurs FLAC qui n'ont pas abouti ne sont plus attendus.
        dao.delete(flacRowsOf(ordinary.map { it.id }).filter { it.state == DownloadState.FAILED.name }.map { it.key })
        // A downloaded song is a kept one, and one the app must be able to name.
        library.remember(streamed)
        library.keep(streamed)
        val now = System.currentTimeMillis()
        dao.insertIfAbsent(streamed.map { YtmDownloadEntity(it.id, DownloadState.QUEUED.name, "", "", 0, 0, now) })
        dao.requeueFailed(streamed.map { it.id }, now)
        start()
    }

    /** Télécharge en FLAC ceux de ces titres que l'app connaît déjà ; rend les autres, rangés dans leur album. */
    private suspend fun withoutTwin(flacs: List<Track>): List<Track> {
        val songs = library.songsToMatch()
        val alone = ArrayList<Track>()
        val pairs = ArrayList<Pair<Track, Track>>()
        for (flac in flacs) {
            val twin = (links.value[flac.id] ?: FlacTwins.twinOf(songOf(flac), songs)?.key)?.let { library.findById(it) }
            if (twin != null) { pairs += flac to twin; continue }
            val home = FlacTwins.albumOf(songOf(flac), songs)
            alone += when {
                home != null -> flac.copy(remoteAlbumId = home.first, album = home.second)
                flac.remoteAlbumId != null || flac.album.isBlank() -> flac
                else -> flac.copy(remoteAlbumId = FlacTwins.ownAlbumRef(flac.album, flac.artist))
            }
        }
        enqueueFlac(pairs)
        return alone
    }

    private fun songOf(t: Track) = SongToMatch(t.id, t.title, t.artist, t.album, t.remoteAlbumId.orEmpty(), t.durationMs, t.trackNumber, inLibrary = false)

    /**
     * Télécharge pour chaque titre (le second) le FLAC trouvé ailleurs (le premier). Le titre reste lui-même, avec son album et sa place dans les
     * playlists ; le fichier qu'il a déjà n'est remplacé qu'une fois le FLAC entier et vérifié (voir [download]).
     */
    suspend fun enqueueFlac(pairs: List<Pair<Track, Track>>) {
        if (pairs.isEmpty()) return
        val rows = dao.all().associateBy { it.key }
        val wanted = pairs.filter { (_, song) -> rows[song.id]?.let { it.state == DownloadState.DONE.name && it.mime.contains("flac", true) } != true }
        if (wanted.isEmpty()) return
        val songs = wanted.map { it.second }
        val flacs = wanted.map { it.first }
        library.remember(songs + flacs)
        // Ceux de la bibliothèque y gardent leur place : un FLAC n'est pas un ajout. Les autres y entrent aujourd'hui.
        val kept = library.keptAmong(songs.map { it.id })
        library.keep(songs.filter { it.id !in kept })
        library.unkeep(flacs.map { it.id })
        link(wanted.associate { (flac, song) -> flac.id to song.id })
        // Un même titre n'est pas demandé deux fois : ni en qualité ordinaire, ni à une autre source.
        val asked = flacs.mapTo(HashSet()) { it.id }
        dao.delete(flacRowsOf(songs.map { it.id }).filter { it.key !in asked && it.state != DownloadState.DOWNLOADING.name }.map { it.key })
        dao.delete(songs.map { it.id }.filter { key -> rows[key]?.let { it.state != DownloadState.DONE.name } == true })
        val now = System.currentTimeMillis()
        // Déjà téléchargé et mis de côté comme double (voir [gatherFlac]) : il n'y a qu'à le rendre à son titre.
        for ((flac, song) in wanted) {
            val spare = rows[flac.id]?.takeIf { it.state == DownloadState.DONE.name } ?: continue
            if (File(spare.filePath).exists()) handOver(spare, song.id) else dao.delete(listOf(flac.id))
        }
        dao.insertIfAbsent(flacs.filterNot { f -> rows[f.id]?.let { it.state == DownloadState.DONE.name && File(it.filePath).exists() } == true }.map { YtmDownloadEntity(it.id, DownloadState.QUEUED.name, "", "", 0, 0, now) })
        dao.requeueFailed(flacs.map { it.id }, now)
        retries.edit().apply { flacs.forEach { remove(it.id) } }.apply()
        start()
    }

    /** Redemande les FLAC de ces titres qui n'ont pas abouti. */
    suspend fun retryFlac(songs: Collection<String>) {
        val failed = flacRowsOf(songs).filter { it.state == DownloadState.FAILED.name }.map { it.key }
        if (failed.isEmpty()) return
        retries.edit().apply { failed.forEach { remove(it) } }.apply()
        dao.requeueFailed(failed, System.currentTimeMillis())
        start()
    }

    /** Les FLAC demandés pour ces titres et pas encore devenus leur fichier. */
    private suspend fun flacRowsOf(songs: Collection<String>): List<YtmDownloadEntity> {
        if (links.value.isEmpty() || songs.isEmpty()) return emptyList()
        val keys = songs.toHashSet()
        return dao.fromFlacSources().filter { it.state != DownloadState.DONE.name && links.value[it.key] in keys }
    }

    private val gathering = kotlinx.coroutines.sync.Mutex()

    /** Ce que les FLAC ont dérangé avant que l'app ne sache faire : la date de leurs titres, et des écoutes notées sous leur nom. */
    private suspend fun settleFlac() {
        val once = context.getSharedPreferences("flac_repairs", Context.MODE_PRIVATE)
        if (!once.getBoolean("dates", false)) {
            dao.giveBackFlacDates()
            once.edit().putBoolean("dates", true).apply()
        }
        if (!once.getBoolean("refused", false)) {
            dao.fromFlacSources().filter { it.state == DownloadState.FAILED.name }.forEach { finds.forget(it.key) }
            once.edit().putBoolean("refused", true).apply()
        }
        for (flac in (listens.flacsHeard() + stats.flacsCounted()).distinct()) {
            val song = finds.songOf(flac).takeIf { it != flac }?.let { library.findById(it) } ?: continue
            listens.giveListens(flac, song.id, song.title, song.artist, song.album)
            stats.giveStats(flac, song.id)
        }
    }

    /**
     * Rend à leur titre les FLAC téléchargés comme des titres à part, sans album ([met] : des titres que l'on vient de voir, en plus de ceux du
     * catalogue). Aucun fichier n'est effacé, sauf l'ancienne copie du titre une fois que le FLAC a pris sa place.
     */
    suspend fun gatherFlac(met: List<Track> = emptyList()) = gathering.withLock {
        val asked = dao.fromFlacSources()
        // Un FLAC échoué dont le titre a, depuis, le sien par une autre source : il n'est plus à redemander.
        settleFlac()
        val answered = asked.filter { row ->
            row.state == DownloadState.FAILED.name && links.value[row.key]?.let { dao.get(it) }?.let { it.state == DownloadState.DONE.name && it.mime.contains("flac", ignoreCase = true) } == true
        }.map { it.key }
        if (answered.isNotEmpty()) dao.delete(answered)
        val loose = asked.filter { it.key !in links.value }.sortedBy { it.updatedAt }
        if (loose.isEmpty()) return@withLock
        val metKeys = met.associateBy { it.id }
        val songs = met.map(::songOf) + library.songsToMatch().filter { it.key !in metKeys }
        val byKey = songs.associateBy { it.key }
        for (row in loose) {
            val twin = byKey[row.key]?.let { FlacTwins.twinOf(it, songs) } ?: continue
            val done = row.state == DownloadState.DONE.name
            if (done && (!row.mime.contains("flac", ignoreCase = true) || !File(row.filePath).exists())) continue
            metKeys[twin.key]?.let { library.remember(listOf(it)) }
            val own = dao.get(twin.key)?.takeIf { it.state == DownloadState.DONE.name && File(it.filePath).exists() }
            // Le titre a déjà un FLAC : celui-ci est un double. Il n'est plus listé, mais son fichier reste.
            if (done && own?.mime?.contains("flac", ignoreCase = true) != true) {
                library.keepKnown(listOf(twin.key))
                handOver(row, twin.key)
            }
            link(mapOf(row.key to twin.key))
            library.unkeep(listOf(row.key))
            android.util.Log.i("YtmDownloads", "${row.key} (${row.state}) est ${twin.key}")
        }
    }

    /** Le fichier de [flac] devient celui du titre [song] ; l'ancien fichier du titre s'en va ensuite. */
    private suspend fun handOver(flac: YtmDownloadEntity, song: String) {
        val old = dao.get(song)
        // Un meilleur fichier n'est pas un nouveau titre : il reste à sa place dans la bibliothèque.
        val at = old?.takeIf { it.state == DownloadState.DONE.name }?.updatedAt ?: dao.addedAt(song)?.takeIf { it > 0L } ?: flac.updatedAt
        dao.handOver(flac.copy(key = song, updatedAt = at), goneKey = flac.key)
        old?.filePath?.takeIf { it.isNotEmpty() && it != flac.filePath }?.let { File(it).delete() }
    }

    /** Remet dans la file tous les téléchargements échoués, dont ceux dont le fichier manquait après une restauration. */
    suspend fun retryFailed() {
        val failed = dao.all().filter { it.state == DownloadState.FAILED.name }.map { it.key }
        if (failed.isEmpty()) return
        // Asked for by hand: they have all their tries again.
        retries.edit().clear().apply()
        val now = System.currentTimeMillis()
        failed.chunked(500).forEach { dao.requeueFailed(it, now) }
        start()
    }

    /** Deletes these downloads and their files; a running one is stopped. */
    suspend fun remove(asked: Collection<String>) {
        if (asked.isEmpty()) return
        // Un titre peut être nommé par la clé de son FLAC (la file d'attente) ; et avec lui s'en vont les FLAC demandés pour lui, arrivés ou non.
        val songs = (asked + asked.mapNotNull { links.value[it] }).toHashSet()
        val keys = songs + dao.fromFlacSources().filter { links.value[it.key] in songs }.map { it.key }
        val rows = dao.all().filter { it.key in keys }
        dao.delete(keys)
        rows.forEach { row -> if (row.filePath.isNotEmpty()) File(row.filePath).delete() }
        keys.forEach { File(directory, "${stem(it)}.part").delete() }
    }

    suspend fun removeAll() = remove(dao.all().map { it.key })

    /**
     * Picks the queue up again: after the process was killed in the middle of it, when the network comes back, and when YouTube answers
     * again. The songs that failed are asked again with it, a few at a time and not for ever (see [DownloadRetry]).
     */
    suspend fun resume() {
        if (queueRuns || !NetGuard.isOnline()) return
        dao.requeueInterrupted()
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
        if (cm != null && !cm.isActiveNetworkMetered) {
            val now = System.currentTimeMillis()
            val due = DownloadRetry.due(dao.all(), now, ytmRefuses = YtmClient.door.blockedForMs() > 0) { retries.getInt(it, 0) }
            if (due.isNotEmpty()) {
                retries.edit().apply { due.forEach { putInt(it, retries.getInt(it, 0) + 1) } }.apply()
                dao.requeueFailed(due, now)
            }
        }
        if (dao.pendingCount() > 0) start()
    }

    /**
     * Refused when the app is no longer in the foreground (Android 12+): the rows stay pending, and [resume] starts
     * the queue again the next time the app is opened instead of the refusal crashing the process.
     */
    private fun start() {
        com.ikko.aura.util.ForegroundStart.attempt {
            ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
        }
    }

    suspend fun pending(): Int = dao.pendingCount()

    /**
     * Works through the queue, one song at a time, until it is empty. [onStep] is told how many are done of how many. With no network, or
     * while YouTube refuses to answer, a song has not failed: it stays in the queue, taken up again when either is back.
     */
    suspend fun runQueue(onStep: (done: Int, total: Int, title: String) -> Unit) {
        var done = 0
        val postponed = HashSet<String>()
        queueRuns = true
        try {
            while (true) {
                val row = nextPending(postponed) ?: break
                val total = done + (dao.pendingCount() - postponed.size).coerceAtLeast(1)
                onStep(done, total, titleOf(row.key))
                val outcome = attempt(row)
                // Removed while it ran: no row any more, nothing to record.
                if (outcome != DownloadRetry.Outcome.DONE && dao.get(row.key) != null) {
                    if (outcome == DownloadRetry.Outcome.FAILED) askOrdinary(row.key)
                    val state = if (outcome == DownloadRetry.Outcome.LATER) DownloadState.QUEUED else DownloadState.FAILED
                    dao.upsert(row.copy(state = state.name, updatedAt = System.currentTimeMillis()))
                }
                if (outcome == DownloadRetry.Outcome.DONE) retries.edit().remove(row.key).apply()
                if (outcome == DownloadRetry.Outcome.LATER) postponed += row.key else done++
                running.value = running.value - row.key
            }
        } finally {
            queueRuns = false
        }
        val refusal = YtmClient.door.blockedForMs()
        if (postponed.isNotEmpty() && refusal > 0) scope.launch {
            delay(refusal + AFTER_REFUSAL_MS)
            runCatching { resume() }
        }
    }

    /** Le FLAC [key] n'est pas arrivé : si son titre n'a aucun fichier, il est téléchargé en qualité ordinaire plutôt que de manquer. */
    private suspend fun askOrdinary(key: String) {
        val song = links.value[key]?.takeIf { FlacTwins.isFlacSource(key) } ?: return
        if (dao.get(song)?.state == DownloadState.DONE.name) return
        val now = System.currentTimeMillis()
        dao.insertIfAbsent(listOf(YtmDownloadEntity(song, DownloadState.QUEUED.name, "", "", 0, 0, now)))
        dao.requeueFailed(listOf(song), now)
    }

    private suspend fun nextPending(postponed: Set<String>): YtmDownloadEntity? =
        if (postponed.isEmpty()) dao.nextPending()
        else dao.all().filter { (it.state == DownloadState.QUEUED.name || it.state == DownloadState.DOWNLOADING.name) && it.key !in postponed }
            .minByOrNull { it.updatedAt }

    /** One song, asked twice when the connection was cut: the second goes on from what the first had written. */
    private suspend fun attempt(row: YtmDownloadEntity): DownloadRetry.Outcome {
        var again = true
        while (true) {
            val error = try {
                return if (download(row)) DownloadRetry.Outcome.DONE else DownloadRetry.Outcome.FAILED
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                e
            }
            val cut = DownloadRetry.isCut(error)
            if (cut && again) {
                // Long enough for the system to say that the network has gone, or for a change of network to be over.
                again = false
                delay(CUT_PAUSE_MS)
                if (NetGuard.isOnline()) continue
            }
            android.util.Log.w("YtmDownloads", "${row.key} not downloaded: $error")
            // La source l'annonçait et ne le donne pas : il n'est plus annoncé, ni en ligne ni dans les menus.
            if (!cut && FlacTwins.isFlacSource(row.key) && NetGuard.isOnline()) finds.forget(row.key)
            return DownloadRetry.outcomeOf(error, NetGuard.isOnline())
        }
    }

    @Volatile private var coversChecked = false

    /**
     * The covers of the songs downloaded before covers were kept with them, fetched once per launch when the network is not metered (a cover
     * shared by an album's songs is fetched once). What could not be had is tried again at the next launch.
     */
    suspend fun pinMissingCovers() {
        if (coversChecked) return
        coversChecked = true
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
        if (cm == null || cm.isActiveNetworkMetered || cm.activeNetwork == null) { coversChecked = false; return }
        val done = dao.observeAll().first().filter { it.state == DownloadState.DONE.name }
        val seen = HashSet<String>()
        for (row in done) {
            val cover = library.findById(row.key)?.artworkUri ?: continue
            if (!seen.add(cover.toString())) continue
            if (com.ikko.aura.ui.components.AlbumArtCache.isCoverPinned(context, cover)) continue
            while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 1_500L) kotlinx.coroutines.delay(300L)
            runCatching { com.ikko.aura.ui.components.AlbumArtCache.pinCover(context, cover) }
            kotlinx.coroutines.delay(50L)
        }
    }

    private suspend fun titleOf(key: String): String = songFor(key)?.title.orEmpty()

    /** Le titre de [key] ; pour un FLAC dont le catalogue n'a plus la fiche (il n'est gardé que par son titre), ce titre. */
    private suspend fun songFor(key: String): Track? = library.findById(key) ?: links.value[key]?.let { library.findById(it) }

    private data class ResolvedStream(val url: String, val mime: String?, val fallbackUrl: String? = null, val videoId: String? = null,
        /** Trouvé ailleurs que là où il était demandé ; son début doit dire que c'est un FLAC, et sa durée que c'est ce titre. */
        val mustBeFlac: Boolean = false,
    )

    /** L'adresse où [key] se lit en ligne, et son type si la source le dit. */
    suspend fun addressOf(key: String): Pair<String, String?> = resolve(key).let { it.url to it.mime }

    /** Where to fetch [key] from, and its file type if the source already says it. */
    private suspend fun resolve(key: String): ResolvedStream = when {
        key.startsWith("${YTM.value}:") ->
            streamOf(key).let { (id, stream) -> ResolvedStream(stream.url, stream.mimeType, videoId = id) }
        key.startsWith("jiosaavn:") -> {
            val stream = jioSaavn.getStreamUrl(key.substringAfter(':'))
                ?: throw IOException("No JioSaavn stream for $key")
            ResolvedStream(stream.url, jioSaavnMime(stream.url), stream.fallbackUrl)
        }
        key.startsWith("hifi:") -> {
            val stream = hiFi.getStreamUrl(key.substringAfter(':'))
                ?: throw IOException("No HiFi stream for $key")
            ResolvedStream(stream.url, stream.mimeType, stream.fallbackUrl)
        }
        key.startsWith("addon:") -> {
            val rest = key.substringAfter(':')
            val addonId = rest.substringBefore('/')
            val trackId = rest.substringAfter('/')
            val known = songFor(key)
            val stream = addonClient.resolveWithFailover(
                primaryAddonId = addonId,
                trackId = trackId,
                quality = com.ikko.aura.source.addon.AudioQualityTier.LOSSLESS,
                addons = addonStore.addons.value,
                titleHint = known?.title.orEmpty(),
                artistHint = known?.artist.orEmpty(),
            ) ?: throw IOException("No extension stream for $key")
            ResolvedStream(stream.url, if (stream.format.equals("flac", true)) "audio/flac" else stream.format.takeIf { it.isNotBlank() }?.let { "audio/${it.lowercase()}" })
        }
        else -> ResolvedStream(remote.streamFor(key), null)
    }

    /**
     * The stream of [key], or of the same recording under another id: YouTube Music lists a song once per release it is on, and one of
     * them can be refused (a film's album not released here) while the others play.
     */
    private suspend fun streamOf(key: String): Pair<String, YtmStream> {
        val id = key.substringAfter(':')
        val refused = try {
            return id to client.stream(id)
        } catch (e: Exception) {
            if (!DownloadRetry.isUnavailable(e)) throw e
            e
        }
        val song = library.findById(key) ?: throw refused
        val twin = elsewhere.onYouTube(song, setOf(id)).firstOrNull() ?: throw refused
        android.util.Log.i("YtmDownloads", "$key is refused ($refused): taken from $twin")
        return twin to client.stream(twin)
    }

    private fun jioSaavnMime(url: String): String {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return when {
            path.endsWith(".mp3") -> "audio/mpeg"
            path.endsWith(".aac") -> "audio/aac"
            else -> "audio/mp4"
        }
    }

    /** A name for the song's file that no source's id can break. */
    private fun stem(key: String) = key.replace(Regex("[^A-Za-z0-9._-]"), "_")

    private fun extensionFor(mime: String): String = when (mime.substringBefore(';').trim().lowercase()) {
        "audio/webm" -> "webm"
        "audio/flac", "audio/x-flac" -> "flac"
        "audio/mpeg", "audio/mp3" -> "mp3"
        "audio/mp4", "audio/x-m4a", "audio/aac" -> "m4a"
        "audio/ogg", "application/ogg" -> "ogg"
        "audio/opus" -> "opus"
        "audio/wav", "audio/x-wav" -> "wav"
        else -> "audio"
    }

    /**
     * Le fichier du titre : celui de sa source, ou, si elle le refuse, le même enregistrement pris ailleurs. Un titre que l'on peut écouter en
     * ligne n'était parfois pas téléchargeable, et l'album restait incomplet sur l'appareil.
     */
    private suspend fun download(row: YtmDownloadEntity): Boolean {
        val tried = hashSetOf(row.key.substringAfter(':'))
        var error: Exception = try {
            return take(row, tried, other = false) { resolve(row.key) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            e
        }
        if (!DownloadRetry.isRefused(error)) throw error
        // Le FLAC d'un titre connu : c'est ce titre qui est repris, sous son nom (voir [askOrdinary]).
        if (FlacTwins.isFlacSource(row.key) && row.key in links.value) throw error
        val song = library.findById(row.key) ?: throw error
        android.util.Log.i("YtmDownloads", "${row.key} is refused ($error): looked for elsewhere")
        for (place in listOf<suspend () -> List<suspend () -> ResolvedStream>>({ onYouTube(song, tried) }, { onSaavn(song) }, { onExtensions(song) })) {
            val there = try {
                place()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!DownloadRetry.isRefused(e)) error = e
                continue
            }
            for (stream in there) {
                // Annulé pendant la recherche : il ne revient pas.
                if (dao.get(row.key) == null) return true
                try {
                    return take(row, tried, other = true, stream)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Un morceau du fichier d'une source ne se continue pas avec celui d'une autre.
                    File(directory, "${stem(row.key)}.part").delete()
                    if (!DownloadRetry.isRefused(e)) error = e
                }
            }
        }
        throw error
    }

    private fun onYouTube(song: Track, tried: Set<String>): List<suspend () -> ResolvedStream> = elsewhere.onYouTube(song, tried).map { id ->
        { client.stream(id).let { ResolvedStream(it.url, it.mimeType, videoId = id) } }
    }

    private suspend fun onSaavn(song: Track): List<suspend () -> ResolvedStream> = elsewhere.onSaavn(song).map { id ->
        {
            val stream = jioSaavn.getStreamUrl(id) ?: throw IOException("No JioSaavn stream for $id")
            ResolvedStream(stream.url, jioSaavnMime(stream.url), stream.fallbackUrl)
        }
    }

    /** En dernier, le FLAC d'une extension : plus lourd que ce qui était demandé, mais c'est bien ce titre. */
    private suspend fun onExtensions(song: Track): List<suspend () -> ResolvedStream> {
        val addons = addonStore.addons.value.filter { it.enabled }
        if (addons.isEmpty() || FlacTwins.isFlacSource(song.id) || flacRowsOf(listOf(song.id)).any { it.state == DownloadState.FAILED.name }) return emptyList()
        val known = finds.found.value[song.id]?.id?.takeIf { it.startsWith("addon:") }?.substringAfter(':')
        return listOf {
            val stream = addonClient.resolveWithFailover(
                known?.substringBefore('/').orEmpty(), known?.substringAfter('/').orEmpty(), com.ikko.aura.source.addon.AudioQualityTier.LOSSLESS,
                addons, titleHint = song.title, artistHint = song.artist,
            ) ?: throw IOException("No extension stream for ${song.id}")
            ResolvedStream(stream.url, "audio/flac", mustBeFlac = true)
        }
    }

    /** The song's stream, in `Range` chunks, appended to a `.part` file that is renamed once whole. [other]: it is not from the song's own source. */
    private suspend fun take(row: YtmDownloadEntity, tried: MutableSet<String>, other: Boolean, source: suspend () -> ResolvedStream): Boolean {
        val key = row.key
        var attempts = 0
        while (true) {
            val resolved = source()
            resolved.videoId?.let { tried += it }
            val part = File(directory, "${stem(key)}.part")
            val fromFlac = FlacTwins.isFlacSource(key)
            // Une extension peut répondre par une autre source que la dernière fois : la suite d'un autre fichier ne se colle pas à celui-ci.
            if (fromFlac || other) part.delete()
            dao.upsert(row.copy(state = DownloadState.DOWNLOADING.name, updatedAt = System.currentTimeMillis()))
            try {
                val (usedUrl, fetched) = try {
                    resolved.url to fetch(resolved.url, part, key)
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    val fallback = resolved.fallbackUrl?.takeIf { it.isNotBlank() } ?: throw e
                    part.delete()
                    fallback to fetch(fallback, part, key)
                }
                if (dao.get(key) == null) { part.delete(); return true } // removed meanwhile
                val resolvedMime = if (usedUrl != resolved.url || !other && key.startsWith("jiosaavn:")) jioSaavnMime(usedUrl) else resolved.mime
                // Coupé avant la fin : ce n'est pas un titre, et il ne remplace rien.
                if (fetched.total > 0 && part.length() < fetched.total) throw IOException("cut at ${part.length()} of ${fetched.total}")
                val song = if (fromFlac) links.value[key] else null
                val header = if (fromFlac || resolved.mustBeFlac) runCatching { part.inputStream().buffered().use(FlacHeader::read) }.getOrNull() else null
                if (resolved.mustBeFlac && (header == null || kotlin.math.abs(header.durationMs - (songFor(key)?.durationMs ?: 0L)) > SAME_LENGTH_MS)) throw IOException(NOT_FLAC)
                if (fromFlac && !other) {
                    val expected = songFor(key)?.durationMs ?: 0L
                    val gap = if (header != null && header.durationMs > 0 && expected > 0) header.durationMs - expected else 0L
                    // Un extrait ; ou, pour un fichier qui en remplacerait un autre, une autre version.
                    val stranger = gap < -OTHER_LENGTH_MS || (song != null && gap > OTHER_LENGTH_MS)
                    if (stranger || (header == null && song != null)) {
                        part.delete()
                        // Ce que la source annonçait était faux : la page de l'album ne l'annonce plus.
                        finds.forget(key)
                        throw IOException(if (stranger) "$NOT_FLAC of this song: ${gap / 1000} s apart" else NOT_FLAC)
                    }
                }
                val mime = (if (header != null) "audio/flac" else resolvedMime?.takeUnless { fromFlac && !other }) ?: fetched.contentType?.takeIf { it.startsWith("audio/", ignoreCase = true) } ?: "audio/mpeg"
                val target = File(directory, "${stem(key)}.${extensionFor(mime)}")
                if (!part.renameTo(target)) throw IOException("cannot rename")
                val whole = row.copy(state = DownloadState.DONE.name, filePath = target.absolutePath, mime = mime, bytes = target.length(), totalBytes = fetched.total, updatedAt = System.currentTimeMillis())
                if (song != null) handOver(whole, song) else dao.upsert(whole)
                // Its cover is kept with it: offline, the cache of the web's covers may not have it, or no longer.
                runCatching { library.findById(song ?: key)?.artworkUri?.let { com.ikko.aura.ui.components.AlbumArtCache.pinCover(context, it) } }
                return true
            } catch (e: ExpiredAddress) {
                // The address was refused (403/410): asked again, twice at most.
                resolved.videoId?.let(client::invalidate)
                part.delete()
                if (++attempts > (if (other) 1 else 2)) throw IOException("${DownloadRetry.REFUSED}: $key")
            }
        }
    }

    private class Fetched(val total: Long, val contentType: String?)

    private class ExpiredAddress : IOException()

    private suspend fun fetch(url: String, part: File, key: String): Fetched {
        val prevPriority = runCatching { android.os.Process.getThreadPriority(android.os.Process.myTid()) }.getOrNull()
        runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }
        try {
            var contentType: String? = null
            var position = if (part.exists()) part.length() else 0L
            var total = -1L
            var lastPublishedAt = 0L
            var lastPublishedStep = -1
            val buffer = ByteArray(128 * 1024)
            fun publish(pos: Long, force: Boolean) {
                if (total <= 0) return
                val now = System.currentTimeMillis()
                val frac = (pos.toFloat() / total).coerceIn(0f, 1f)
                val step = (frac * 50f).toInt() // 2% steps: keeps progress smooth without spamming Compose
                if (!force) {
                    if (step == lastPublishedStep) return
                    if (now - lastPublishedAt < 250L) return
                    // Avoid triggering UI recompositions during active touch / scroll / page transitions.
                    if (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 300L) return
                }
                lastPublishedAt = now
                lastPublishedStep = step
                running.update { it + (key to frac) }
            }
            RandomAccessFile(part, "rw").use { out ->
                out.seek(position)
                while (total < 0 || position < total) {
                    if (dao.get(key) == null) return Fetched(total, contentType) // removed: stop
                    val connection = URL(url).openConnection() as HttpURLConnection
                    try {
                        connection.connectTimeout = 15_000
                        connection.readTimeout = 20_000
                        connection.setRequestProperty("User-Agent", USER_AGENT)
                        connection.setRequestProperty("Range", "bytes=$position-${position + CHUNK - 1}")
                        val code = connection.responseCode
                        if (code == 403 || code == 410) throw ExpiredAddress()
                        if (code == 416) break // past the end: it was whole
                        if (code != 200 && code != 206) throw IOException("HTTP $code")
                        contentType = contentType ?: connection.contentType
                        connection.getHeaderField("Content-Range")?.substringAfter('/')?.toLongOrNull()?.let { total = it }
                        if (code == 200) { // The server ignored the range: it sends everything; start over with it.
                            out.setLength(0); out.seek(0); position = 0
                            total = connection.contentLengthLong
                        }
                        connection.inputStream.use { input ->
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                out.write(buffer, 0, read)
                                position += read
                                publish(position, force = false)
                            }
                        }
                        publish(position, force = true)
                        if (code == 200) break
                    } finally {
                        connection.disconnect()
                    }
                }
            }
            return Fetched(if (total > 0) total else position, contentType)
        } finally {
            if (prevPriority != null) runCatching { android.os.Process.setThreadPriority(prevPriority) }
        }
    }

    private companion object {
        const val CHUNK = 1024 * 1024L
        const val CUT_PAUSE_MS = 3_000L
        const val AFTER_REFUSAL_MS = 5_000L

        /** Une durée qui s'écarte d'au moins cela : ce n'est pas le titre demandé. */
        const val OTHER_LENGTH_MS = 10_000L
        const val SAME_LENGTH_MS = 3_000L
        const val NOT_FLAC = DownloadRetry.NOT_FLAC
        const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; rv:128.0) Gecko/20100101 Firefox/128.0"
    }
}
