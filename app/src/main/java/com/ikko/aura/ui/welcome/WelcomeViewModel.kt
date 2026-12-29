package com.ikko.aura.ui.welcome

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ikko.aura.data.MusicRepository
import com.ikko.aura.data.SettingsStore
import com.ikko.aura.reco.RecommendationEngine
import com.ikko.aura.startup.WelcomeGate
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** How the first mixes are getting on. */
enum class FirstMixes { WAITING, MAKING, READY, LATER }

@HiltViewModel
class WelcomeViewModel @Inject constructor(
    private val settings: SettingsStore,
    private val engine: RecommendationEngine,
    private val library: MusicRepository,
) : ViewModel() {
    private val _mixes = MutableStateFlow(FirstMixes.WAITING)
    val mixes: StateFlow<FirstMixes> = _mixes.asStateFlow()

    suspend fun isNew(): Boolean = WelcomeGate.isNew(
        settings.profileFirstName.first(), settings.profileImageUri.first(), settings.ytmEnabled.first(), engine.consent.first(),
    )

    /**
     * The app as it is meant to be seen: the glass mini player, and the pages changed by a swipe. The settings' own defaults are the older look,
     * whose button to the library is on the mini player: with nothing played yet there is no mini player, so no way to the library.
     */
    fun takeStyle() {
        viewModelScope.launch {
            settings.setMiniPlayerGlass(true)
            settings.setPageSwitchButton(false)
        }
    }

    /** Reads the device's music as soon as it may be: the artists offered and the first mixes come from it too. Home, which reads it otherwise, is not there yet. */
    fun readLibrary() { viewModelScope.launch { library.refresh() } }

    /** Whether there is music on the device to make mixes from, artists chosen or not. */
    fun hasMusic(): Boolean = library.tracks.value.isNotEmpty()

    /**
     * The first mixes, from the artists just chosen ([picked]) and the music on the device. Choosing them has begun it already: that renewal is
     * followed, a second one would ask it all again.
     */
    fun makeMixes(picked: Boolean) {
        if (_mixes.value != FirstMixes.WAITING) return
        _mixes.value = FirstMixes.MAKING
        viewModelScope.launch {
            val since = System.currentTimeMillis()
            val begun = picked && withTimeoutOrNull(BEGINS_WITHIN_MS) { engine.refreshing.first { it } } != null
            if (begun) engine.refreshing.first { !it } else engine.refreshNow()
            _mixes.value = if (engine.status.first().values.any { it.generatedAtMs >= since - BEGINS_WITHIN_MS }) FirstMixes.READY else FirstMixes.LATER
        }
    }

    private companion object { const val BEGINS_WITHIN_MS = 3_000L }
}
