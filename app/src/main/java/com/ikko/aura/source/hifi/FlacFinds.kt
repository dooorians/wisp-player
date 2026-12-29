package com.ikko.aura.source.hifi

import android.content.Context
import android.net.Uri
import com.ikko.aura.data.SettingsStore
import com.ikko.aura.data.StreamQuality
import com.ikko.aura.data.model.AudioFormat
import com.ikko.aura.data.model.Track
import com.ikko.aura.source.addon.AddonStore
import com.ikko.aura.source.ytm.FlacTwins
import com.ikko.aura.source.ytm.YtmLibrary
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Un FLAC trouvé en ligne pour un titre, tel qu'il est gardé d'un lancement à l'autre. */
@Serializable
data class FlacFind(
    val id: String,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val foundAtMs: Long,
)

/**
 * Les FLAC trouvés en ligne, par titre. La recherche se demande sur la page d'un album ; ce qu'elle a trouvé y était oublié dès que l'on quittait
 * la page, et l'album n'annonçait plus les mêmes titres en y revenant.
 */
@Singleton
class FlacFinds @Inject constructor(
    @param:ApplicationContext private val context: Context,
    addons: AddonStore,
    settings: SettingsStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }
    private val store by lazy { context.getSharedPreferences("flac_finds", Context.MODE_PRIVATE) }
    private val links by lazy { context.getSharedPreferences("flac_links", Context.MODE_PRIVATE) }
    private val finds = MutableStateFlow<Map<String, FlacFind>>(emptyMap())

    init {
        scope.launch {
            val kept = store.all.mapNotNull { (song, raw) ->
                runCatching { song to json.decodeFromString<FlacFind>(raw as String) }.getOrNull()
            }.sortedByDescending { it.second.foundAtMs }
            if (kept.size > MAX) store.edit().apply { kept.drop(MAX).forEach { remove(it.first) } }.apply()
            finds.update { kept.take(MAX).toMap() + it }
        }
    }

    /** Ce qui se télécharge : le FLAC de chaque titre, tant que la source qui l'a donné est là et allumée. */
    val found: StateFlow<Map<String, Track>> = combine(finds, addons.addons, settings.hifiEnabled) { all, installed, hifi ->
        val on = installed.filter { it.enabled }.mapTo(HashSet()) { it.id }
        all.filterValues { offered(it.id, on, hifi) }.mapValues { trackOf(it.value) }
    }.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** Ce qui se lit : la même chose, sauf quand le réglage de qualité demande des flux légers, où la source n'envoie pas son FLAC. */
    val played: StateFlow<Map<String, Track>> = combine(found, settings.streamQuality) { all, quality ->
        if (quality == StreamQuality.AUTO || quality == StreamQuality.LOSSLESS) all else emptyMap()
    }.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    fun remember(bySong: Map<String, Track>) {
        if (bySong.isEmpty()) return
        val now = System.currentTimeMillis()
        val new = bySong.mapValues { (_, t) -> FlacFind(t.id, t.contentUri.toString(), t.title, t.artist, t.album, t.durationMs, now) }
        store.edit().apply { new.forEach { (song, find) -> putString(song, json.encodeToString(FlacFind.serializer(), find)) } }.apply()
        finds.update { it + new }
    }

    /** Ce FLAC n'en était pas un : plus rien ne l'annonce. */
    fun forget(flacId: String) {
        // Dans ce qui est gardé aussi : au lancement, il n'est peut-être pas encore lu.
        val gone = finds.value.filterValues { it.id == flacId }.keys +
            store.all.filterValues { raw -> runCatching { json.decodeFromString<FlacFind>(raw as String).id == flacId }.getOrDefault(false) }.keys
        if (gone.isEmpty()) return
        store.edit().apply { gone.forEach { remove(it) } }.apply()
        finds.update { it - gone }
    }

    /** Aucune source ne donne plus le FLAC de ces titres, sous aucun identifiant. */
    fun forgetSongs(songs: Set<String>) {
        if (songs.isEmpty()) return
        store.edit().apply { songs.forEach { remove(it) } }.apply()
        finds.update { it - songs }
    }

    /** Le titre dont [id] est le FLAC ; [id] lui-même quand il n'est celui d'aucun autre. Ses écoutes, son étoile et ses playlists sont les siennes. */
    fun songOf(id: String): String =
        if (!FlacTwins.isFlacSource(id)) id
        else finds.value.entries.firstOrNull { it.value.id == id }?.key ?: links.getString(id, null) ?: id

    companion object {
        private const val MAX = 3_000

        internal fun offered(id: String, addons: Set<String>, hifi: Boolean): Boolean = when {
            id.startsWith("addon:") -> id.substringAfter(':').substringBefore('/') in addons
            id.startsWith("hifi:") -> hifi
            else -> false
        }

        private fun trackOf(find: FlacFind) = Track(
            id = find.id, title = find.title, artist = find.artist, album = find.album, artistId = 0L,
            albumId = YtmLibrary.pseudoAlbumId(find.id), artworkUri = null, contentUri = Uri.parse(find.uri),
            durationMs = find.durationMs, format = AudioFormat.FLAC,
        )

        /**
         * Les lignes d'un album, chacune avec ce que CE côté de la page donne. « Local » : le fichier de l'appareil, et sa qualité à lui. « En
         * ligne » : ce que la source envoie, donc un FLAC seulement s'il en a été trouvé un ; que l'appareil en ait un n'y change rien.
         */
        fun rows(songs: List<Track>, online: Boolean, found: Map<String, Track>, flacHere: Set<String>): List<Track> = songs.map { song ->
            when {
                !YtmLibrary.isStreamedId(song.id) -> song
                online -> found[song.id]?.asSong(song)
                    ?: if (ofUnsaidQuality(song.id) && song.format != AudioFormat.UNKNOWN) song.copy(format = AudioFormat.UNKNOWN) else song
                song.id in flacHere -> if (song.format == AudioFormat.FLAC) song else song.copy(format = AudioFormat.FLAC)
                else -> song
            }
        }

        /** Ces sources n'annoncent jamais de format : celui que porte le titre est celui de son fichier téléchargé. */
        private fun ofUnsaidQuality(id: String) = id.startsWith("ytm:") || id.startsWith("jiosaavn:")

        /** Le FLAC, avec les mots de l'album : sa source oublie souvent les invités. */
        private fun Track.asSong(song: Track) = copy(
            title = song.title, artist = song.artist, album = song.album.ifBlank { album }, artistId = song.artistId, albumId = song.albumId,
            remoteAlbumId = song.remoteAlbumId, artworkUri = song.artworkUri ?: artworkUri, trackNumber = song.trackNumber,
            discNumber = song.discNumber, year = song.year, durationMs = if (song.durationMs > 0) song.durationMs else durationMs,
        )

        /** Le mot de l'en-tête : une qualité n'y est dite que si tous les titres l'ont. */
        fun qualityOf(songs: List<Track>): String? = when {
            songs.isEmpty() -> null
            songs.all { it.isLossless } -> HI_RES
            else -> songs.map { it.format }.distinct().singleOrNull()?.takeIf { it != AudioFormat.UNKNOWN }?.name
        }

        const val HI_RES = "Hi-Res"
    }
}
