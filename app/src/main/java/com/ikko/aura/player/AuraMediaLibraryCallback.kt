package com.ikko.aura.player

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.ikko.aura.data.MusicRepository
import com.ikko.aura.data.model.Track
import com.ikko.aura.data.playlist.FAVORITES_PLAYLIST_ID
import com.ikko.aura.data.playlist.PlaylistRepository
import com.ikko.aura.i18n.localizedPlaylistName
import com.ikko.aura.i18n.tr
import com.ikko.aura.playback.TrackResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Android Auto / MediaBrowserService browse tree built on top of [AuraSessionCallback],
 * preserving 100% of existing item resolution, notification timeline trimming, and resumption behavior.
 */
class AuraMediaLibraryCallback(
    resolver: TrackResolver,
    snapshots: QueueSnapshotStore,
    private val scope: CoroutineScope,
    private val musicRepository: MusicRepository,
    private val playlistRepository: PlaylistRepository,
) : MediaLibraryService.MediaLibrarySession.Callback {

    private val delegate = AuraSessionCallback(resolver, snapshots, scope)

    override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
        delegate.onConnect(session, controller)

    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
        delegate.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)

    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
    ): ListenableFuture<MutableList<MediaItem>> =
        delegate.onAddMediaItems(mediaSession, controller, mediaItems)

    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        isForPlayback: Boolean,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
        delegate.onPlaybackResumption(mediaSession, controller, isForPlayback)

    override fun onGetLibraryRoot(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val root = folderItem(ROOT_ID, "Wisp", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
        return Futures.immediateFuture(LibraryResult.ofItem(root, params))
    }

    override fun onGetChildren(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
        scope.launch {
            val items: List<MediaItem> = runCatching {
                when {
                    parentId == ROOT_ID -> listOf(
                        folderItem(NODE_RECENT, tr("Récents", "Recents"), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                        folderItem(NODE_FAVORITES, tr("Favoris", "Favorites"), MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                        folderItem(NODE_PLAYLISTS, tr("Playlists", "Playlists"), MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                        folderItem(NODE_ALBUMS, tr("Albums", "Albums"), MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS),
                        folderItem(NODE_ARTISTS, tr("Artistes", "Artists"), MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS),
                        folderItem(NODE_TRACKS, tr("Titres", "Songs"), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                    )
                    parentId == NODE_RECENT -> musicRepository.tracks.first()
                        .sortedByDescending { it.addedAtSec }
                        .take(50)
                        .map(::trackItem)
                    parentId == NODE_FAVORITES -> {
                        val favIds = playlistRepository.favoriteTrackIds.first()
                        musicRepository.tracks.first().filter { it.id in favIds }.map(::trackItem)
                    }
                    parentId == NODE_PLAYLISTS -> playlistRepository.playlists.first()
                        .filter { it.id != FAVORITES_PLAYLIST_ID }
                        .map { folderItem("playlist:${it.id}", localizedPlaylistName(it.id, it.name), MediaMetadata.MEDIA_TYPE_PLAYLIST) }
                    parentId.startsWith("playlist:") -> {
                        val pid = parentId.removePrefix("playlist:").toLongOrNull() ?: return@runCatching emptyList()
                        val ids = playlistRepository.playlists.first().firstOrNull { it.id == pid }?.trackIds.orEmpty()
                        val byId = musicRepository.tracks.first().associateBy { it.id }
                        ids.mapNotNull { byId[it]?.let(::trackItem) }
                    }
                    parentId == NODE_ALBUMS -> musicRepository.albums.first()
                        .map { folderItem("album:${it.id}", it.title, MediaMetadata.MEDIA_TYPE_ALBUM, it.artist) }
                    parentId.startsWith("album:") -> {
                        val aid = parentId.removePrefix("album:").toLongOrNull() ?: return@runCatching emptyList()
                        musicRepository.tracks.first().filter { it.albumId == aid }.map(::trackItem)
                    }
                    parentId == NODE_ARTISTS -> musicRepository.artists.first()
                        .map { folderItem("artist:${it.id}", it.name, MediaMetadata.MEDIA_TYPE_ARTIST) }
                    parentId.startsWith("artist:") -> {
                        val aid = parentId.removePrefix("artist:").toLongOrNull() ?: return@runCatching emptyList()
                        musicRepository.tracks.first().filter { it.artistId == aid }.map(::trackItem)
                    }
                    parentId == NODE_TRACKS -> musicRepository.tracks.first().map(::trackItem)
                    else -> emptyList()
                }
            }.getOrDefault(emptyList())
            val sliced = if (pageSize > 0) {
                val from = (page * pageSize).coerceAtMost(items.size)
                val to = (from + pageSize).coerceAtMost(items.size)
                items.subList(from, to)
            } else items
            future.set(LibraryResult.ofItemList(ImmutableList.copyOf(sliced), params))
        }
        return future
    }

    override fun onGetItem(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val future = SettableFuture.create<LibraryResult<MediaItem>>()
        scope.launch {
            val found = runCatching { musicRepository.tracks.first().firstOrNull { it.id == mediaId } }.getOrNull()
            if (found != null) future.set(LibraryResult.ofItem(trackItem(found), null))
            else future.set(LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE))
        }
        return future
    }

    override fun onSearch(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> {
        val future = SettableFuture.create<LibraryResult<Void>>()
        scope.launch {
            val count = runCatching { searchTracks(query).size }.getOrDefault(0)
            session.notifySearchResultChanged(browser, query, count, params)
            future.set(LibraryResult.ofVoid(params))
        }
        return future
    }

    override fun onGetSearchResult(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
        scope.launch {
            val items = runCatching { searchTracks(query).map(::trackItem) }.getOrDefault(emptyList())
            val from = (page * pageSize).coerceAtMost(items.size)
            val to = (from + pageSize).coerceAtMost(items.size)
            future.set(LibraryResult.ofItemList(ImmutableList.copyOf(items.subList(from, to)), params))
        }
        return future
    }

    private suspend fun searchTracks(query: String): List<Track> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return musicRepository.tracks.first().filter {
            it.title.lowercase().contains(q) || it.artist.lowercase().contains(q) || it.album.lowercase().contains(q)
        }.take(40)
    }

    private fun folderItem(id: String, title: String, mediaType: Int, subtitle: String? = null): MediaItem =
        MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(mediaType)
                    .build(),
            )
            .build()

    private fun trackItem(track: Track): MediaItem =
        MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(track.contentUri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.album)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .build(),
            )
            .build()

    companion object {
        const val ROOT_ID = "root"
        private const val NODE_RECENT = "root_recent"
        private const val NODE_FAVORITES = "root_favorites"
        private const val NODE_PLAYLISTS = "root_playlists"
        private const val NODE_ALBUMS = "root_albums"
        private const val NODE_ARTISTS = "root_artists"
        private const val NODE_TRACKS = "root_tracks"
    }
}
