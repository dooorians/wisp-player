package com.ikko.aura.data

import android.content.Context
import android.net.Uri
import com.ikko.aura.data.playlist.FAVORITES_PLAYLIST_ID
import com.ikko.aura.data.playlist.PlaylistRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class BackupPlaylist(
    val name: String,
    val trackIds: List<String>,
    val customArtwork: String? = null,
)

@Serializable
data class BackupSettings(
    val firstName: String = "",
    val amoledBackground: Boolean = false,
    val automixEnabled: Boolean = false,
    val autoplaySimilarEnabled: Boolean = false,
    val smoothSkipEnabled: Boolean = true,
    val smoothSkipSeconds: Int = DEFAULT_SMOOTH_SKIP_SECONDS,
    val trimSilenceEnabled: Boolean = true,
    val miniPlayerGlass: Boolean = false,
    val pageSwitchButton: Boolean = true,
    val albumLayoutMode: String = AlbumLayoutMode.GRID_3.name,
    val trackLayoutMode: String = TrackLayoutMode.GRID_2.name,
    val artistLayoutMode: String = ArtistLayoutMode.GRID_2.name,
    val playlistLayoutMode: String = AlbumLayoutMode.GRID_3.name,
)

@Serializable
data class WispBackup(
    val version: Int = 1,
    val exportedAtMs: Long = 0L,
    val playlists: List<BackupPlaylist> = emptyList(),
    val favoriteTrackIds: List<String> = emptyList(),
    val favoriteAlbumIds: List<Long> = emptyList(),
    val albumCustomArtworks: Map<Long, String> = emptyMap(),
    val libraryFolderOrder: List<String> = emptyList(),
    val lyricsOffsets: Map<String, Long> = emptyMap(),
    val trackMetadataOverrides: Map<String, TrackMetaOverride> = emptyMap(),
    val settings: BackupSettings = BackupSettings(),
)

data class BackupSummary(
    val playlistsCount: Int,
    val favoritesCount: Int,
    val offsetsCount: Int,
    val overridesCount: Int,
)

/**
 * Relit les anciennes sauvegardes `.json` (playlists, favoris, pochettes, réglages), qui s'ajoutent à ce qui est déjà là. Wisp n'en
 * écrit plus : la sauvegarde complète est [com.ikko.aura.data.backup.AppBackup].
 */
@Singleton
class BackupManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settingsStore: SettingsStore,
    private val playlistRepository: PlaylistRepository,
    private val favoritesStore: FavoritesStore,
) {
    private val json = Json {
        ignoreUnknownKeys = true
    }

    suspend fun restoreFromUri(uri: Uri): Result<BackupSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("Impossible de lire le fichier")
            val text = input.use { it.bufferedReader(Charsets.UTF_8).readText() }
            val backup = json.decodeFromString(WispBackup.serializer(), text)

            // Restore playlists (create missing ones by name)
            val existingNames = playlistRepository.playlists.first()
                .filter { it.id != FAVORITES_PLAYLIST_ID && it.id > 0L }
                .mapTo(HashSet()) { it.name.lowercase() }
            var createdPlaylists = 0
            for (pl in backup.playlists) {
                if (pl.name.isBlank() || pl.name.lowercase() in existingNames) continue
                val id = playlistRepository.createPlaylist(pl.name)
                pl.trackIds.forEach { playlistRepository.addTrack(id, it) }
                if (!pl.customArtwork.isNullOrBlank()) {
                    playlistRepository.setPlaylistCustomArtwork(id, pl.customArtwork)
                }
                createdPlaylists++
            }

            // Restore favorite tracks
            val currentFavs = playlistRepository.favoriteTrackIds.first()
            backup.favoriteTrackIds.filter { it !in currentFavs }.forEach {
                playlistRepository.toggleFavorite(it)
            }

            // Restore favorite albums
            val currentFavAlbums = favoritesStore.favoriteAlbumIds.first()
            backup.favoriteAlbumIds.filter { it !in currentFavAlbums }.forEach {
                favoritesStore.toggle(it)
            }

            // Restore album custom covers, folder order, offsets & tag overrides
            backup.albumCustomArtworks.forEach { (id, coverUri) ->
                settingsStore.setAlbumCustomArtwork(id, coverUri)
            }
            if (backup.libraryFolderOrder.isNotEmpty()) {
                settingsStore.setLibraryFolderOrder(backup.libraryFolderOrder)
            }
            settingsStore.replaceLyricsOffsets(backup.lyricsOffsets)
            settingsStore.replaceTrackMetadataOverrides(backup.trackMetadataOverrides)

            // Restore core settings
            val s = backup.settings
            if (s.firstName.isNotBlank()) settingsStore.setProfileFirstName(s.firstName)
            settingsStore.setAmoledBackgroundEnabled(s.amoledBackground)
            settingsStore.setAutomixEnabled(s.automixEnabled)
            settingsStore.setAutoplaySimilarEnabled(s.autoplaySimilarEnabled)
            settingsStore.setSmoothSkipEnabled(s.smoothSkipEnabled)
            settingsStore.setSmoothSkipSeconds(s.smoothSkipSeconds)
            settingsStore.setTrimSilenceEnabled(s.trimSilenceEnabled)
            settingsStore.setMiniPlayerGlass(s.miniPlayerGlass)
            settingsStore.setPageSwitchButton(s.pageSwitchButton)
            runCatching { AlbumLayoutMode.valueOf(s.albumLayoutMode) }.getOrNull()?.let { settingsStore.setAlbumLayoutMode(it) }
            runCatching { TrackLayoutMode.valueOf(s.trackLayoutMode) }.getOrNull()?.let { settingsStore.setTrackLayoutMode(it) }
            runCatching { ArtistLayoutMode.valueOf(s.artistLayoutMode) }.getOrNull()?.let { settingsStore.setArtistLayoutMode(it) }
            runCatching { AlbumLayoutMode.valueOf(s.playlistLayoutMode) }.getOrNull()?.let { settingsStore.setPlaylistLayoutMode(it) }

            BackupSummary(
                playlistsCount = createdPlaylists,
                favoritesCount = backup.favoriteTrackIds.size + backup.favoriteAlbumIds.size,
                offsetsCount = backup.lyricsOffsets.size,
                overridesCount = backup.trackMetadataOverrides.size,
            )
        }
    }
}
