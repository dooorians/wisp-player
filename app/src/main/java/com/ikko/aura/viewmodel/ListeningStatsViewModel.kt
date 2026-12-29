package com.ikko.aura.viewmodel

import androidx.lifecycle.ViewModel
import com.ikko.aura.data.MusicRepository
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Artist
import com.ikko.aura.data.model.Track
import com.ikko.aura.i18n.AppLocale
import com.ikko.aura.reco.ArtistIdentityEntity
import com.ikko.aura.reco.ListenEntity
import com.ikko.aura.reco.RecoDao
import com.ikko.aura.reco.SmartDao
import com.ikko.aura.reco.SongFeaturesEntity
import com.ikko.aura.reco.TrackMetaDao
import com.ikko.aura.reco.TrackStatsEntity
import com.ikko.aura.reco.TrackTagsEntity
import com.ikko.aura.source.ytm.YtmLibrary
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Feeds the Statistiques screen and Library's Statistiques folder reactively from on-device
 * listening history (`reco_listens`), track stats, tags, MusicBrainz artist origins, and audio features.
 */
@HiltViewModel
class ListeningStatsViewModel @Inject constructor(figures: ListeningFigures) : ViewModel() {
    val uiState: StateFlow<ListeningStatsUiState> = figures.uiState
}

/**
 * The figures, worked out once for the whole app and kept. Each page had its own: the one of the statistics read the whole history again, and worked it
 * out again, as it opened, 330 ms of work over its way; it opened on empty figures, and had them in the middle of it.
 */
@Singleton
class ListeningFigures @Inject constructor(
    recoDao: RecoDao,
    smartDao: SmartDao,
    trackMetaDao: TrackMetaDao,
    repository: MusicRepository,
    ytmLibrary: YtmLibrary,
    acoustics: com.ikko.aura.reco.AcousticBridge,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * The tempos Automix measured. A song already read is not read again (see AcousticBridge). The first figures wait for them a moment, so the card of
     * the sound is there with the others instead of pushing them down after; past [TEMPO_WAIT_MS] the page goes without and has them next.
     */
    private val measuredBpm = recoDao.observeRecentListens(6_000)
        .map { rows -> rows.mapTo(HashSet()) { it.trackId } }
        .distinctUntilChanged()
        .let { played ->
            channelFlow {
                var given = false
                played.collectLatest { ids ->
                    coroutineScope {
                        val read = async { runCatching { acoustics.of(ids) }.getOrDefault(emptyMap()).filterValues { it.bpm > 0.0 }.mapValues { it.value.bpm } }
                        if (!given && withTimeoutOrNull(TEMPO_WAIT_MS) { read.join() } == null) send(emptyMap())
                        given = true
                        send(read.await())
                    }
                }
            }
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    private val inputs = combine<Any?, Array<Any?>>(
        recoDao.observeRecentListens(6_000),
        smartDao.observeAllStats(),
        repository.tracks,
        ytmLibrary.observeKnown(),
        repository.albums,
        repository.artists,
        trackMetaDao.observeAllTags(),
        trackMetaDao.observeAllIdentities(),
        trackMetaDao.observeAllSongFeatures(),
        measuredBpm,
    ) { values -> values }

    @Volatile private var computedEnglish: Boolean? = null

    // Chaque morceau joué ou passé change l'historique : recalculer tout (6 000 écoutes, toute la bibliothèque) à chaque fois prenait
    // les cœurs de l'interface pendant un enchaînement de « suivant » et l'ouverture du lecteur qui le suit. Voir settledLatest.
    // Language switches bypass the settle delay via combine() so Stats labels refresh instantaneously.
    val uiState: StateFlow<ListeningStatsUiState> = combine(
        inputs.settledLatest(STATS_QUIET_MS, alreadyShown = { shown() }) { it },
        AppLocale.isEnglishFlow,
    ) { values, isEnglish ->
        computedEnglish = isEnglish
        computeFrom(values, isEnglish)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = scope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ListeningStatsUiState(),
        )

    /** Figures are there already, from the last time: new ones wait until nothing moves (unless language changed). */
    private fun shown(): Boolean = uiState.value.loaded && computedEnglish == AppLocale.isEnglish
}

/** How long the first figures wait for the tempos: they are read in a few milliseconds once the app has them in memory. */
internal const val TEMPO_WAIT_MS = 400L

/** Le silence de l'historique attendu avant de recalculer les statistiques : bien après un enchaînement de « suivant ». */
internal const val STATS_QUIET_MS = 2_000L

/** Et l'écran laissé tranquille depuis au moins ce temps : un calcul ne tombe pas sous le doigt. */
internal const val STATS_UNTOUCHED_MS = 1_000L

/** Tant qu'on touche l'écran, à quel rythme on regarde s'il a été lâché. */
internal const val STATS_TOUCH_POLL_MS = 200L

/**
 * [compute] de la dernière valeur : la première tout de suite (l'écran s'ouvre), les suivantes une fois que rien n'est venu pendant [quietMs]
 * (une rafale de changements ne coûte qu'un calcul, à sa fin), et que l'écran n'a pas été touché depuis [STATS_UNTOUCHED_MS].
 * [alreadyShown] : il y a déjà des chiffres à l'écran, gardés de la fois d'avant ; même le premier calcul attend alors.
 * [sinceTouchMs] : depuis combien de temps l'écran n'a pas été touché ; l'horloge du téléphone dans l'appli, la leur dans les tests.
 */
internal fun <T, R> kotlinx.coroutines.flow.Flow<T>.settledLatest(
    quietMs: Long,
    sinceTouchMs: () -> Long = { android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt },
    alreadyShown: () -> Boolean = { false },
    compute: (T) -> R,
): kotlinx.coroutines.flow.Flow<R> =
    kotlinx.coroutines.flow.flow {
        var computed = alreadyShown()
        emitAll(
            this@settledLatest.transformLatest { value ->
                if (computed) {
                    kotlinx.coroutines.delay(quietMs)
                    while (sinceTouchMs() < STATS_UNTOUCHED_MS) {
                        kotlinx.coroutines.delay(STATS_TOUCH_POLL_MS)
                    }
                }
                emit(compute(value))
                // Seulement une fois donnée : une première valeur remplacée pendant son calcul n'a rien montré, la suivante est encore immédiate.
                computed = true
            },
        )
    }

private fun computeFrom(values: Array<Any?>, isEnglish: Boolean): ListeningStatsUiState {
        @Suppress("UNCHECKED_CAST") val listens = values[0] as List<ListenEntity>
        @Suppress("UNCHECKED_CAST") val stats = values[1] as List<TrackStatsEntity>
        @Suppress("UNCHECKED_CAST") val localTracks = values[2] as List<Track>
        @Suppress("UNCHECKED_CAST") val knownStreamed = values[3] as List<Track>
        @Suppress("UNCHECKED_CAST") val albums = values[4] as List<Album>
        @Suppress("UNCHECKED_CAST") val artists = values[5] as List<Artist>
        @Suppress("UNCHECKED_CAST") val tags = values[6] as List<TrackTagsEntity>
        @Suppress("UNCHECKED_CAST") val identities = values[7] as List<ArtistIdentityEntity>
        @Suppress("UNCHECKED_CAST") val features = values[8] as List<SongFeaturesEntity>
        @Suppress("UNCHECKED_CAST") val bpm = values[9] as Map<String, Double>
    return ListeningStatsCalculator.compute(
            listens = listens,
            trackStats = stats,
            localTracks = localTracks,
            knownStreamedTracks = knownStreamed,
            localAlbums = albums,
            localArtists = artists,
            trackTags = tags,
            artistIdentities = identities,
            songFeatures = features,
            measuredBpm = bpm,
            isEnglish = isEnglish,
        )
}
