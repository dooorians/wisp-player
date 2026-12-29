package com.ikko.aura.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ikko.aura.data.playlist.PlaylistDetail
import com.ikko.aura.data.playlist.PlaylistRepository
import com.ikko.aura.i18n.AppLocale
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What a recommended playlist's page adds to a playlist's: why each song is there, and when the list was made. */
@androidx.compose.runtime.Immutable
data class RecoPage(
    val kind: com.ikko.aura.reco.RecoKind,
    /** Track id → the explanation, written from the signal that put it there. */
    val reasons: Map<String, String>,
    val updatedAtMs: Long,
    val status: String,
)

@HiltViewModel
class PlaylistDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val playlistRepository: PlaylistRepository,
    private val recommendations: com.ikko.aura.reco.RecommendationEngine,
    private val uriAccessGuard: com.ikko.aura.data.UriAccessGuard,
    private val favoritesStore: com.ikko.aura.data.FavoritesStore,
) : ViewModel() {

    private val playlistId: Long = savedStateHandle.get<String>("playlistId")?.toLongOrNull() ?: -1L

    val isFavorite: StateFlow<Boolean> = favoritesStore.favoritePlaylistIds
        .map { playlistId in it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), playlistId in favoritesStore.favoritePlaylistIds.value)

    fun toggleFavorite() {
        favoritesStore.togglePlaylist(playlistId)
    }

    val detail: StateFlow<PlaylistDetail?> = playlistRepository.playlistDetail(playlistId)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), playlistRepository.peekPlaylistDetail(playlistId))

    val customArtwork: StateFlow<String?> = playlistRepository.playlistCustomArtwork(playlistId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), playlistRepository.playlistCustomArtworks.value[playlistId])

    /** The Home card this playlist came from, when it is one of the weekly ones: its colours are the page's. */
    val autoKey: StateFlow<String?> = kotlinx.coroutines.flow.flow { emit(playlistRepository.autoKeyOf(playlistId)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), playlistRepository.peekAutoKey(playlistId))

    /** Set when this playlist is one of the seven that are recommended, once it has been generated. */
    val reco: StateFlow<RecoPage?> = kotlinx.coroutines.flow.combine(autoKey, recommendations.items, recommendations.status, AppLocale.isEnglishFlow) { key, items, status, isEnglish ->
        val kind = com.ikko.aura.reco.RecoKind.ofKey(key) ?: return@combine null
        val mine = items[kind.key].orEmpty()
        if (mine.isEmpty()) return@combine null
        val unverified = if (isEnglish) "unverified playback" else "lecture non vérifiée"
        RecoPage(
            kind = kind,
            reasons = mine.mapNotNull { i ->
                val r = i.reason?.text()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                i.trackId to (if (i.verified) r else "$r · $unverified")
            }.toMap(),
            updatedAtMs = status[kind.key]?.generatedAtMs ?: 0L,
            status = status[kind.key]?.status ?: "",
        ).also { recoCache[playlistId] = it }
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), recoCache[playlistId])

    companion object {
        private val recoCache = java.util.concurrent.ConcurrentHashMap<Long, RecoPage>()
    }

    val refreshing: StateFlow<Boolean> = recommendations.refreshing

    fun refresh() {
        val kind = reco.value?.kind ?: return
        viewModelScope.launch { recommendations.refreshNow(kind) }
    }

    fun dislike(track: com.ikko.aura.data.model.Track) {
        val context = reco.value?.kind?.key
        viewModelScope.launch { recommendations.dislike(track, context) }
    }

    fun markKnown(track: com.ikko.aura.data.model.Track) { viewModelScope.launch { recommendations.markKnown(track) } }
    fun hide(track: com.ikko.aura.data.model.Track) { viewModelScope.launch { recommendations.hide(track) } }
    fun blockArtist(name: String) { viewModelScope.launch { recommendations.refuseArtist(name) } }

    fun removeTrack(trackId: String) {
        viewModelScope.launch {
            // Leaving Favoris is taking the like back: the star, the menus and this list say the same thing.
            val favorite = if (playlistId == com.ikko.aura.data.playlist.FAVORITES_PLAYLIST_ID) detail.value?.tracks?.firstOrNull { it.id == trackId } else null
            if (favorite != null) recommendations.unlike(favorite) else playlistRepository.removeTrack(playlistId, trackId)
        }
    }

    fun setSort(sort: com.ikko.aura.data.playlist.PlaylistSort) {
        viewModelScope.launch { playlistRepository.setPlaylistSort(playlistId, sort) }
    }

    /** The order made by hand. Written to its end even if the page is left as the row lands. */
    fun reorder(trackIds: List<String>) {
        viewModelScope.launch(kotlinx.coroutines.NonCancellable) { playlistRepository.reorderPlaylist(playlistId, trackIds) }
    }

    fun setRule(rule: com.ikko.aura.data.playlist.SmartRule) {
        viewModelScope.launch(kotlinx.coroutines.NonCancellable) { playlistRepository.setSmartRule(playlistId, rule) }
    }

    suspend fun smartCount(rule: com.ikko.aura.data.playlist.SmartRule): Int = playlistRepository.smartCount(rule)

    fun rename(newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch { playlistRepository.renamePlaylist(playlistId, trimmed) }
    }

    /** Carried through even though the page closes as it is asked: leaving it used to be able to stop the deletion half-way. */
    fun delete() {
        viewModelScope.launch(kotlinx.coroutines.NonCancellable) { playlistRepository.deletePlaylist(playlistId) }
    }

    fun setCustomArtwork(uri: String?) {
        viewModelScope.launch {
            if (uri != null) uriAccessGuard.keep(uri)
            playlistRepository.setPlaylistCustomArtwork(playlistId, uri)
            uriAccessGuard.releaseOrphanedGrants()
        }
    }
}
