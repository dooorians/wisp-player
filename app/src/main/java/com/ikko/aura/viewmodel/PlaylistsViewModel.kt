package com.ikko.aura.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ikko.aura.data.playlist.PlaylistRepository
import com.ikko.aura.data.playlist.PlaylistSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class PlaylistsViewModel @Inject constructor(
    private val playlistRepository: PlaylistRepository,
    private val settingsStore: com.ikko.aura.data.SettingsStore,
    private val uriAccessGuard: com.ikko.aura.data.UriAccessGuard,
    private val favoritesStore: com.ikko.aura.data.FavoritesStore,
    private val recommendations: dagger.Lazy<com.ikko.aura.reco.RecommendationEngine>,
) : ViewModel() {

    val favoritePlaylistIds: StateFlow<Set<Long>> = favoritesStore.favoritePlaylistIds

    val playlistLayoutMode: StateFlow<com.ikko.aura.data.AlbumLayoutMode> = settingsStore.currentPlaylistLayoutMode

    private fun parseSort(name: String?): LibrarySort =
        name?.let { runCatching { LibrarySort.valueOf(it) }.getOrNull() } ?: LibrarySort.NAME

    val sort: StateFlow<LibrarySort> = settingsStore.currentLibrarySortName
        .map(::parseSort)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), parseSort(settingsStore.currentLibrarySortName.value))

    fun setSort(newSort: LibrarySort) {
        viewModelScope.launch { settingsStore.setLibrarySortName(newSort.name) }
    }

    fun setPlaylistLayoutMode(mode: com.ikko.aura.data.AlbumLayoutMode) {
        viewModelScope.launch { settingsStore.setPlaylistLayoutMode(mode) }
    }

    fun toggleFavorite(playlistId: Long) {
        favoritesStore.togglePlaylist(playlistId)
    }

    val recentIds: StateFlow<List<Long>> = settingsStore.recentPlaylistIds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val isLoaded: StateFlow<Boolean> = playlistRepository.isLoaded

    val playlists: StateFlow<List<PlaylistSummary>> = playlistRepository.playlists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), playlistRepository.playlists.value)

    val customArtworks: StateFlow<Map<Long, String>> = playlistRepository.playlistCustomArtworks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), playlistRepository.playlistCustomArtworks.value)

    val tracksById: StateFlow<Map<String, com.ikko.aura.data.model.Track>> = playlistRepository.tracksById

    fun createPlaylist(name: String, customArtworkUri: String? = null) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val id = playlistRepository.createPlaylist(trimmed)
            if (customArtworkUri != null) {
                uriAccessGuard.keep(customArtworkUri)
                playlistRepository.setPlaylistCustomArtwork(id, customArtworkUri)
            }
        }
    }

    /** A playlist that fills itself; with no name given, it takes its rule's. */
    fun createSmartPlaylist(name: String, customArtworkUri: String?, rule: com.ikko.aura.data.playlist.SmartRule) {
        viewModelScope.launch(kotlinx.coroutines.NonCancellable) {
            val id = playlistRepository.createSmartPlaylist(name, rule)
            if (customArtworkUri != null) {
                uriAccessGuard.keep(customArtworkUri)
                playlistRepository.setPlaylistCustomArtwork(id, customArtworkUri)
            }
        }
    }

    suspend fun smartCount(rule: com.ikko.aura.data.playlist.SmartRule): Int = playlistRepository.smartCount(rule)

    /** Adds songs to a playlist, in their order; in Favoris, each is starred. Carried through even if the page they come from is left. */
    fun addTracks(playlistId: Long, trackIds: List<String>) {
        viewModelScope.launch(kotlinx.coroutines.NonCancellable) {
            val favorites = playlistId == com.ikko.aura.data.playlist.FAVORITES_PLAYLIST_ID
            trackIds.forEach { if (favorites) recommendations.get().likeById(it) else playlistRepository.addTrack(playlistId, it) }
            settingsStore.markPlaylistUsed(playlistId)
        }
    }

    fun createPlaylistAndAddTracks(name: String, trackIds: List<String>, customArtworkUri: String? = null) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val id = playlistRepository.createPlaylist(trimmed)
            if (customArtworkUri != null) {
                uriAccessGuard.keep(customArtworkUri)
                playlistRepository.setPlaylistCustomArtwork(id, customArtworkUri)
            }
            trackIds.forEach { playlistRepository.addTrack(id, it) }
            settingsStore.markPlaylistUsed(id)
        }
    }
}
