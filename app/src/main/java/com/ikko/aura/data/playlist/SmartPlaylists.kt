package com.ikko.aura.data.playlist

import android.content.Context
import com.ikko.aura.data.MusicRepository
import com.ikko.aura.data.SettingsStore
import com.ikko.aura.data.model.Track
import com.ikko.aura.reco.FeedbackKind
import com.ikko.aura.reco.RecoDao
import com.ikko.aura.reco.TrackIdentity
import com.ikko.aura.source.ytm.YtmLibrary
import com.ikko.aura.viewmodel.STATS_QUIET_MS
import com.ikko.aura.viewmodel.settledLatest
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Ce qu'une playlist intelligente contient en ce moment. [tracks] est null tant que ce n'est que la liste retenue du dernier lancement. */
data class SmartContent(val ids: List<String>, val atMs: List<Long>, val covers: List<String>, val tracks: List<Track>?)

/**
 * Les playlists intelligentes : leur règle est un réglage (gardé, et donc sauvegardé, avec les autres), et leur contenu se calcule. Rien n'est
 * écrit dans les titres des playlists : ce qu'une règle ramasse n'est pas un choix de l'utilisateur, et ne doit pas peser sur ses goûts.
 *
 * Sans playlist intelligente, rien n'est lu ni calculé.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class SmartPlaylists @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settings: SettingsStore,
    private val music: MusicRepository,
    private val ytm: YtmLibrary,
    private val playlistDao: PlaylistDao,
    private val recoDao: RecoDao,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** La règle de chaque playlist intelligente ; null tant que les réglages ne sont pas lus. */
    val rules: StateFlow<Map<Long, SmartRule>?> = settings.smartRules
        .map { written -> written.mapNotNull { (id, text) -> SmartRule.read(text)?.let { id to it } }.toMap() }
        .stateIn(scope, SharingStarted.Eagerly, null)

    private val keys = ConcurrentHashMap<Pair<String, String>, String>()

    /** Réduire un titre à sa clé coûte ; les mêmes titres reviennent à chaque calcul. */
    private fun keyOf(artist: String, title: String): String {
        if (keys.size > MAX_KEYS) keys.clear()
        return keys.getOrPut(artist to title) { TrackIdentity.canonicalKey(artist, title) }
    }

    private class Raw(
        val library: List<Track>, val known: List<Track>, val favorites: List<PlaylistTrackEntity>,
        val answers: List<SongAnswer>, val plays: List<SongPlay>, val finished: List<SongFinished>,
    )

    private val raw: Flow<Raw> = flow {
        // Avant la première lecture de la bibliothèque, tout paraîtrait vide.
        music.awaitScannedTracks()
        val history = combine(
            recoDao.observeSongAnswers().distinctUntilChanged(),
            recoDao.observeSongPlays().distinctUntilChanged(),
            recoDao.observeSongsFinished().distinctUntilChanged(),
            ::Triple,
        )
        emitAll(
            combine(
                music.tracks, ytm.observeKnown(), playlistDao.observeTracksForPlaylist(FAVORITES_PLAYLIST_ID).distinctUntilChanged(), history, today(),
            ) { library, known, favorites, (answers, plays, finished), _ -> Raw(library, known, favorites, answers, plays, finished) },
        )
    }.conflate().shareIn(scope, SharingStarted.WhileSubscribed(SHARE_MS, replayExpirationMillis = 0), replay = 1)

    /** Change avec le jour : « ce mois-ci » n'est plus le même le premier du mois, même sans rien écouter. */
    private fun today(): Flow<LocalDate> = flow {
        while (true) {
            emit(LocalDate.now())
            delay(DAY_CHECK_MS)
        }
    }.distinctUntilChanged()

    private suspend fun inputOf(raw: Raw): SmartInput {
        val byId = HashMap<String, Track>((raw.library.size + raw.known.size) * 2)
        raw.known.associateByTo(byId) { it.id }
        raw.library.associateByTo(byId) { it.id }
        // Un titre écouté en ligne sans être gardé n'est pas toujours parmi les titres connus, dont le nombre est limité.
        if (settings.ytmEnabled.first()) {
            raw.plays.mapTo(LinkedHashSet()) { it.trackId }.filter { YtmLibrary.isStreamedId(it) && it !in byId }
                .chunked(IDS_AT_ONCE).forEach { ids -> ytm.tracksOf(ids).associateByTo(byId) { it.id } }
        }
        val likedAt = raw.answers.filter { it.kind == FeedbackKind.LIKE.name }.associate { it.subject to it.atMs }
        return SmartInput(
            library = raw.library,
            byId = byId,
            // Un « j'aime » a pu être donné avant que le titre n'entre dans les Favoris : c'est sa date qui compte.
            likes = raw.favorites.associate { f -> f.trackId to minOf(f.addedAtMs, likedAt[f.trackId] ?: f.addedAtMs) },
            plays = raw.plays,
            finished = raw.finished,
            refused = raw.answers.filter { it.kind == FeedbackKind.DISLIKE.name || it.kind == FeedbackKind.HIDE.name }.mapTo(HashSet()) { it.subject },
            keyOf = ::keyOf,
        )
    }

    private fun contentOf(rule: SmartRule, input: SmartInput): SmartContent {
        val songs = smartSongs(rule, input, System.currentTimeMillis(), ZoneId.systemDefault())
        return SmartContent(
            ids = songs.map { it.track.id },
            atMs = songs.map { it.atMs },
            covers = songs.asSequence().mapNotNull { it.track.artworkUri?.toString() }.distinct().take(COVERS).toList(),
            tracks = songs.map { it.track },
        )
    }

    /** Le dernier contenu connu de chacune, montré en attendant le calcul. */
    @Volatile private var kept: Map<Long, SmartContent>? = null
    private val keptFile get() = File(context.cacheDir, "smart_playlists.json")

    private suspend fun kept(): Map<Long, SmartContent> = kept ?: withContext(Dispatchers.IO) {
        runCatching { SmartNotes.read(keptFile.readText()) }.getOrDefault(emptyMap())
    }.also { if (kept == null) kept = it }

    private suspend fun keep(content: Map<Long, SmartContent>) {
        val was = kept
        kept = content
        if (was?.mapValues { it.value.ids } == content.mapValues { it.value.ids }) return
        withContext(Dispatchers.IO) { runCatching { keptFile.writeText(SmartNotes.write(content)) } }
    }

    /**
     * Le contenu de chaque playlist intelligente, tenu à jour. Une rafale de changements (des « suivant » enchaînés) ne coûte qu'un calcul,
     * une fois l'écran tranquille.
     */
    val content: Flow<Map<Long, SmartContent>> = rules.filterNotNull().flatMapLatest { rules ->
        if (rules.isEmpty()) flowOf(emptyMap())
        else flow {
            emit(kept().filterKeys { it in rules })
            emitAll(
                raw.settledLatest(STATS_QUIET_MS) { it }.map { raw ->
                    val input = inputOf(raw)
                    rules.mapValues { contentOf(it.value, input) }.also { keep(it) }
                },
            )
        }
    }.distinctUntilChanged().shareIn(scope, SharingStarted.Eagerly, replay = 1)

    /** Ce que la playlist contient, sans attendre ; null si elle n'est pas intelligente, ou pas encore lue. */
    fun peek(playlistId: Long): SmartContent? = if (rules.value?.containsKey(playlistId) == true) kept?.get(playlistId) else null

    /** Combien de titres [rule] ramasse aujourd'hui. */
    suspend fun countOf(rule: SmartRule): Int = withContext(Dispatchers.Default) { contentOf(rule, inputOf(raw.first())).ids.size }

    /** Donne [rule] à la playlist [playlistId]. Son contenu est prêt avant : elle n'apparaît pas vide le temps du calcul. */
    suspend fun setRule(playlistId: Long, rule: SmartRule) {
        runCatching {
            val content = withContext(Dispatchers.Default) { contentOf(rule, inputOf(raw.first())) }
            kept = kept() + (playlistId to content)
        }
        settings.setSmartRule(playlistId, rule.written())
    }

    suspend fun forget(playlistId: Long) = settings.setSmartRule(playlistId, null)

    private companion object {
        const val SHARE_MS = 10_000L
        const val DAY_CHECK_MS = 15 * 60_000L
        const val IDS_AT_ONCE = 500
        const val COVERS = 4
        const val MAX_KEYS = 30_000
    }
}

/** Le contenu des playlists intelligentes écrit sur l'appareil, et relu au lancement suivant. */
internal object SmartNotes {
    fun write(content: Map<Long, SmartContent>): String = JSONObject().apply {
        content.forEach { (id, c) ->
            put(id.toString(), JSONObject().put("ids", JSONArray(c.ids)).put("at", JSONArray(c.atMs)).put("covers", JSONArray(c.covers)))
        }
    }.toString()

    fun read(text: String): Map<Long, SmartContent> {
        val all = JSONObject(text)
        return all.keys().asSequence().mapNotNull { key ->
            val o = all.getJSONObject(key)
            val ids = o.getJSONArray("ids").let { a -> List(a.length()) { a.getString(it) } }
            val at = o.getJSONArray("at").let { a -> List(a.length()) { a.getLong(it) } }
            val covers = o.getJSONArray("covers").let { a -> List(a.length()) { a.getString(it) } }
            key.toLongOrNull()?.takeIf { ids.size == at.size }?.let { it to SmartContent(ids, at, covers, tracks = null) }
        }.toMap()
    }
}
