package com.ikko.aura.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ikko.aura.reco.BlockedArtist
import com.ikko.aura.reco.RecommendationEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The recommendations' section of Réglages: the consent, the blocked artists, the typed-in ones, a reset. */
@HiltViewModel
class RecoSettingsViewModel @Inject constructor(
    private val engine: RecommendationEngine,
    private val exporter: com.ikko.aura.reco.HistoryExporter,
    private val releaseAlerts: com.ikko.aura.data.releases.ReleaseAlerts,
    settings: com.ikko.aura.data.SettingsStore,
) : ViewModel() {

    val consent: StateFlow<Boolean> = engine.consent.stateInFromLast(viewModelScope, "reco-consent", false)
    val blocked: StateFlow<List<BlockedArtist>> = engine.blockedArtists.stateInFromLast(viewModelScope, "reco-blocked", emptyList())
    val seeds: StateFlow<List<String>> = engine.seedArtists.stateInFromLast(viewModelScope, "reco-seeds", emptyList())
    val refreshing: StateFlow<Boolean> = engine.refreshing

    /** What "Ton profil" shows: the profile the recommendations are drawn from. */
    val profileSummary: StateFlow<com.ikko.aura.reco.TasteSummary?> =
        kotlinx.coroutines.flow.flow { emit(engine.profileSummary()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val alerts: StateFlow<Boolean> = settings.releaseAlerts.stateInFromLast(viewModelScope, "reco-alerts", true)

    fun setAlerts(on: Boolean) { viewModelScope.launch { releaseAlerts.setEnabled(on) } }
    fun setConsent(on: Boolean) { viewModelScope.launch { engine.setConsent(on) } }
    fun unblock(key: String) { viewModelScope.launch { engine.unblockArtist(key) } }
    fun block(name: String) { viewModelScope.launch { engine.blockArtist(name) } }
    fun setSeeds(names: List<String>) { viewModelScope.launch { engine.setSeedArtists(names) } }
    fun refresh() { viewModelScope.launch { engine.refreshNow() } }
    fun reset() { viewModelScope.launch { engine.resetProfile() } }

    /** Writes the listening history and the library to [uri], a file the listener chose; [onDone] gets the number of listens, or null when the write failed. */
    fun exportHistory(uri: android.net.Uri, onDone: (Int?) -> Unit) { viewModelScope.launch { onDone(exporter.writeTo(uri)) } }
}
