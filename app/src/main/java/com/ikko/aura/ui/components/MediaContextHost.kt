package com.ikko.aura.ui.components

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.Immutable
import android.app.Activity
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.ikko.aura.source.ytm.YtmLibrary
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.AuraShapes
import com.ikko.aura.ui.theme.CupertinoIcons
import kotlinx.coroutines.coroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import com.ikko.aura.data.coverKey
import com.ikko.aura.data.model.Track
import com.ikko.aura.i18n.LocalIsEnglish
import com.ikko.aura.i18n.t
import com.ikko.aura.i18n.tr
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.navigation.route
import com.ikko.aura.navigation.streamedAlbumRoute
import com.ikko.aura.navigation.streamedArtistRoute
import com.ikko.aura.viewmodel.PlayerViewModel
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect

/**
 * Plain non-snapshot holder for the last touch coordinates in window space so 96 Hz pointer moves
 * during scrolling perform zero Compose Snapshot writes.
 */
internal class PressTracker {
    var rootPos: Offset = Offset.Zero
        private set
    var press: Offset? = null
        private set

    fun updateRoot(pos: Offset) {
        rootPos = pos
    }

    fun updatePress(localPosition: Offset) {
        press = localPosition + rootPos
    }

    fun clear() {
        press = null
    }
}

/** Opens the context menu. Handed to [MediaContextHost]'s content so any row can raise one. */
@Stable
class MediaContextController internal constructor(
    private val onShow: (LibraryContextTarget, MenuExtras) -> Unit,
    private val onDelete: (List<Track>, () -> Unit) -> Unit = { _, _ -> },
    private val onDeleteDownloads: (List<Track>) -> Unit = {},
) {
    /** Takes these songs out of the library with their files, once the user agreed. [then] runs only when they are gone. */
    fun delete(tracks: List<Track>, then: () -> Unit = {}) = onDelete(tracks, then)

    /** Deletes only the downloaded files of these songs, once the user agreed: the songs stay in the library. */
    fun deleteDownloads(tracks: List<Track>) = onDeleteDownloads(tracks)
    fun show(target: LibraryContextTarget) = onShow(target, MenuExtras.None)
    /** Any target's menu with a line or two of the page's own (Home's shortcuts add "Épingler à l'accueil"). */
    fun show(target: LibraryContextTarget, extras: MenuExtras) = onShow(target, extras)
    fun show(track: Track) = onShow(LibraryContextTarget.TrackTarget(track), MenuExtras.None)

    /** A song's menu with what only the page it was pressed on can do (take it out of this playlist, a recommendation's answers). */
    fun show(track: Track, extras: MenuExtras) = onShow(LibraryContextTarget.TrackTarget(track), extras)
}

/** One line a page adds to a song's menu. */
@Immutable
data class MenuExtra(val label: String, val icon: ImageVector, val danger: Boolean = false, val onClick: () -> Unit)

/**
 * What a page adds to a song's long-press menu: its own lines, shown before the menu's last part, and, for a recommended
 * song, its own "Je n'aime pas" (which also tells that playlist).
 */
@Immutable
data class MenuExtras(
    val rows: List<MenuExtra> = emptyList(),
    val onDislike: (() -> Unit)? = null,
    /** Ce que la ligne lit vraiment (le FLAC en ligne du titre) : c'est de cela que parle sa fiche d'informations. */
    val playedAs: Track? = null,
) {
    companion object { val None = MenuExtras() }
}

/**
 * Everything a long press needs, in one place: the sheet, the playlist picker, and the system's
 * deletion confirmation with the rescan that follows it.
 *
 * It exists because the same menu belongs on every list of tracks — the library, an album, the
 * search results, the queue — and the deletion half of it is three moving parts (a
 * [MediaStore.createDeleteRequest], a launcher for the system's answer, and a rescan) that no
 * screen should have to assemble for itself. A screen wraps its content in this and calls
 * [MediaContextController.show]; nothing else about the menu is its business.
 *
 * [onLibraryChanged] fires after a confirmed deletion, for screens whose own list has to be
 * rebuilt from MediaStore rather than just redrawn.
 */
@Composable
fun MediaContextHost(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    onLibraryChanged: () -> Unit = {},
    /** Set by the full-screen player: it opens its pages over itself. */
    onOpenFromPlayer: ((String) -> Unit)? = null,
    content: @Composable (MediaContextController) -> Unit,
) {
    var target by remember { mutableStateOf<LibraryContextTarget?>(null) }
    var extras by remember { mutableStateOf(MenuExtras.None) }
    // Held across the system's confirmation dialog: the sheet is gone by the time the answer
    // comes back, so the target alone cannot say what was deleted.
    var pendingDeletion by remember { mutableStateOf<List<Track>>(emptyList()) }
    // The streamed songs deleted along with those files: they go only if the system's question is answered yes too.
    var pendingStreamed by remember { mutableStateOf<List<Track>>(emptyList()) }
    var afterDeletion by remember { mutableStateOf<() -> Unit>({}) }
    var asking by remember { mutableStateOf<RemovalAsk?>(null) }
    var playlistTargetIds by remember { mutableStateOf<List<String>?>(null) }
    var infoTrack by remember { mutableStateOf<Track?>(null) }
    var editingTrack by remember { mutableStateOf<Track?>(null) }
    var editingAlbum by remember { mutableStateOf<Pair<com.ikko.aura.data.model.Album, List<Track>>?>(null) }
    val context = LocalContext.current

    // Deleting media the app did not write needs the system's own confirmation on modern Android:
    // MediaStore hands back a PendingIntent and the user answers it, not us.
    val deleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            if (pendingStreamed.isNotEmpty()) playerViewModel.unkeepStreamed(pendingStreamed)
            playerViewModel.onTracksDeleted(pendingDeletion)
            onLibraryChanged()
            afterDeletion()
        }
        pendingDeletion = emptyList()
        pendingStreamed = emptyList()
        afterDeletion = {}
        target = null
    }

    val onDevice: (String) -> Boolean = { id -> playerViewModel.downloadStates.value[id]?.onDevice == true }

    /** The files of the device go through the system's own question; the streamed songs, which it knows nothing of, never do. */
    fun askSystem(files: List<Track>, streamed: List<Track>) {
        pendingDeletion = files
        pendingStreamed = streamed
        val request = MediaStore.createDeleteRequest(context.contentResolver, files.map { it.contentUri })
        deleteLauncher.launch(IntentSenderRequest.Builder(request.intentSender).build())
    }

    fun deleteTracks(doomed: List<Track>, then: () -> Unit = {}) {
        if (doomed.isEmpty()) return
        val ask = RemovalAsk.library(doomed, onDevice)
        afterDeletion = then
        when {
            ask.streamed.isEmpty() -> askSystem(ask.files, emptyList())
            // One song with no file: nothing is lost, and "Ajouter à la bibliothèque" puts it back.
            ask.files.isEmpty() && ask.streamed.size == 1 && ask.downloaded == 0 -> {
                playerViewModel.unkeepStreamed(ask.streamed)
                then()
            }
            else -> asking = ask
        }
        target = null
    }

    fun deleteDownloads(tracks: List<Track>) {
        val ask = RemovalAsk.downloads(tracks, onDevice)
        if (ask.streamed.isNotEmpty()) asking = ask
        target = null
    }
    val scope = rememberCoroutineScope()

    val pressTracker = remember { PressTracker() }
    var menuOrigin by remember { mutableStateOf<Offset?>(null) }
    val controller = remember {
        MediaContextController(onShow = { shown, more -> menuOrigin = pressTracker.press; extras = more; target = shown }, onDelete = { doomed, then -> deleteTracks(doomed, then) }, onDeleteDownloads = { deleteDownloads(it) })
    }
    // The last finger down, in window coordinates: the menu opens out of it.
    androidx.compose.foundation.layout.Box(
        Modifier
            .onGloballyPositioned { pressTracker.updateRoot(it.positionInWindow()) }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        e.changes.firstOrNull { it.pressed }?.let { pressTracker.updatePress(it.position) }
                    }
                }
            },
    ) { content(controller) }

    // An option that opens a page does it as a card does: a trip from the place that was pressed. What is on the page steps back and
    // clears from that point, the page it opens rises, and the way back is the trip's own. The page's key follows its route: a page of a
    // source has no id to name beforehand, and answers to its kind.
    val hero = LocalHero.current
    fun open(route: String) {
        val arg = route.substringAfter('/', "").substringBefore('?')
        val key = when {
            route.startsWith("album/") -> "album:$arg"
            route.startsWith("artist/") -> "artist:$arg"
            route.startsWith("ytm_album/") || route.startsWith("remote_album/") -> "album:menu"
            route.startsWith("ytm_artist/") || route.startsWith("remote_artist/") -> "artist:menu"
            else -> null
        }
        val at = menuOrigin ?: pressTracker.press
        // Let the glass pop-up menu collapse cleanly first (~135ms) so the page transition runs on a clear screen.
        scope.launch {
            kotlinx.coroutines.delay(135L)
            if (onOpenFromPlayer != null) {
                if (key == null || hero.beginFromPlayer(key = key, uri = null, cacheKey = null, cover = Rect.Zero, picture = null, title = null, sub = null)) {
                    onOpenFromPlayer(route)
                }
                return@launch
            }
            if (key == null || at == null) {
                navController.navigate(route)
                return@launch
            }
            val anchor = HeroAnchor().also { it.fixed = Rect(at.x - 24f, at.y - 24f, at.x + 24f, at.y + 24f) }
            if (hero.begin(
                    key = key, uri = null, cacheKey = null, cover = anchor, radiusPx = 0f,
                    title = null, sub = null, drawCover = false, anyOfKind = true,
                )
            ) navController.navigate(route)
        }
    }

    // What an action applies to: for an album of another source, its songs are fetched first.
    fun withTracks(shown: LibraryContextTarget, run: (List<Track>) -> Unit) {
        if (shown !is LibraryContextTarget.RemoteAlbumTarget) { run(shown.tracks()); return }
        scope.launch {
            val tracks = shown.ref?.let { playerViewModel.streamedAlbumTracks(it) }.orEmpty().ifEmpty { shown.tracks }
            if (tracks.isEmpty()) com.ikko.aura.ui.components.Notice.say(tr("Album indisponible", "Album unavailable"))
            else run(tracks)
        }
    }

    target?.let { shown ->
        val keptStreamed by playerViewModel.keptStreamedIds.collectAsStateWithLifecycle()
        val downloads by playerViewModel.downloadStates.collectAsStateWithLifecycle()
        val albumsVm: com.ikko.aura.viewmodel.AlbumTracksViewModel = androidx.hilt.navigation.compose.hiltViewModel()
        val playlistsVm: com.ikko.aura.viewmodel.PlaylistsViewModel = androidx.hilt.navigation.compose.hiltViewModel()
        val playlists by playlistsVm.playlists.collectAsStateWithLifecycle()
        val recentPlaylistIds by playlistsVm.recentIds.collectAsStateWithLifecycle()
        val favoriteAlbums by albumsVm.favoriteAlbumIds.collectAsStateWithLifecycle()
        val favoriteSongs by playerViewModel.favoriteTrackIds.collectAsStateWithLifecycle()
        val likedAlbums by playerViewModel.likedAlbumKeys.collectAsStateWithLifecycle()
        val remoteRef = (shown as? LibraryContextTarget.RemoteAlbumTarget)?.ref
        val canAddAlbum by androidx.compose.runtime.produceState(false, remoteRef) { value = remoteRef != null && playerViewModel.canAddAlbum(remoteRef) }
        MediaContextSheet(
            target = shown,
            onDismiss = { target = null },
            origin = menuOrigin,
            onPlayNext = { withTracks(shown) { playerViewModel.playNext(it) } },
            onAddToQueue = { withTracks(shown) { playerViewModel.addToQueue(it) } },
            // A streamed song is made known first, so the playlist can name it afterwards.
            onAddToPlaylist = {
                withTracks(shown) { tracks ->
                    scope.launch {
                        playerViewModel.rememberForUse(tracks)
                        playlistTargetIds = tracks.map { it.id }
                    }
                }
            },
            playlists = playlists,
            recentPlaylistIds = recentPlaylistIds,
            onSelectPlaylist = { playlist ->
                withTracks(shown) { tracks ->
                    scope.launch {
                        playerViewModel.rememberForUse(tracks)
                        playlistsVm.addTracks(playlist.id, tracks.map { it.id })
                    }
                }
            },
            onCreatePlaylist = {
                withTracks(shown) { tracks ->
                    scope.launch {
                        playerViewModel.rememberForUse(tracks)
                        playlistTargetIds = tracks.map { it.id }
                    }
                }
            },
            streamed = (shown as? LibraryContextTarget.TrackTarget)?.track?.let(YtmLibrary::isStreamed) == true,
            keptInLibrary = (shown as? LibraryContextTarget.TrackTarget)?.track?.id in keptStreamed,
            onToggleKeep = {
                val track = (shown as? LibraryContextTarget.TrackTarget)?.track ?: return@MediaContextSheet
                if (track.id in keptStreamed || onDevice(track.id)) deleteTracks(listOf(track)) else playerViewModel.keepStreamed(listOf(track))
            },
            download = (shown as? LibraryContextTarget.TrackTarget)?.track?.id?.let { downloads[it] },
            onDownload = { (shown as? LibraryContextTarget.TrackTarget)?.track?.let { playerViewModel.downloadBest(listOf(it)) } },
            onRemoveDownload = { deleteDownloads(shown.tracks()) },
            anyDownloaded = shown.tracks().any { downloads[it.id]?.onDevice == true },
            allDownloaded = shown.tracks().let { songs -> songs.isNotEmpty() && songs.all { downloads[it.id]?.onDevice == true } },
            // Any streamed song: one that does not carry its album has it looked up by name when asked.
            streamedHasAlbum = (shown as? LibraryContextTarget.TrackTarget)?.track?.let(YtmLibrary::isStreamed) == true,
            // On the page of an album, its own menu has no "Ouvrir l'album": the page is the album.
            inAlbumPage = navController.currentBackStackEntry?.destination?.route.orEmpty().let {
                it.startsWith("album/") || it.startsWith("ytm_album/") || it.startsWith("remote_album/")
            },
            onOpenAlbum = {
                val streamedTrack = (shown as? LibraryContextTarget.TrackTarget)?.track?.takeIf(YtmLibrary::isStreamed)
                if (streamedTrack != null) {
                    scope.launch {
                        val route = playerViewModel.streamedAlbumRouteOf(streamedTrack)
                        if (route != null) open(route)
                        else com.ikko.aura.ui.components.Notice.say(tr("Album introuvable", "Album not found"))
                    }
                    return@MediaContextSheet
                }
                (shown as? LibraryContextTarget.RemoteAlbumTarget)?.ref?.let { open(streamedAlbumRoute(it, online = true)); return@MediaContextSheet }
                (shown as? LibraryContextTarget.AlbumTarget)?.let { open(it.album.route()); return@MediaContextSheet }
                val albumId = (shown as? LibraryContextTarget.TrackTarget)?.track?.albumId
                    ?: return@MediaContextSheet
                open(AuraDestination.AlbumPattern.route(albumId.toString()))
            },
            onOpenArtist = {
                val streamedTrack = (shown as? LibraryContextTarget.TrackTarget)?.track?.takeIf(YtmLibrary::isStreamed)
                if (streamedTrack != null) {
                    open(streamedTrack.streamedArtistRoute())
                    return@MediaContextSheet
                }
                (shown as? LibraryContextTarget.RemoteAlbumTarget)?.let { remote ->
                    withTracks(remote) { open(it.first().streamedArtistRoute()) }
                    return@MediaContextSheet
                }
                val streamedAlbumArtist = (shown as? LibraryContextTarget.AlbumTarget)
                    ?.takeIf { it.album.remoteId != null }?.tracks?.firstOrNull()
                if (streamedAlbumArtist != null) {
                    open(streamedAlbumArtist.streamedArtistRoute())
                    return@MediaContextSheet
                }
                val artistId = when (shown) {
                    is LibraryContextTarget.TrackTarget -> shown.track.artistId
                    is LibraryContextTarget.AlbumTarget -> shown.album.artistId
                    is LibraryContextTarget.RemoteAlbumTarget -> return@MediaContextSheet
                }
                open(AuraDestination.ArtistPattern.route(artistId.toString()))
            },
            onOpenArtistNamed = { name ->
                val localId = playerViewModel.localArtistIdByName(name)
                if (localId != null) {
                    open(AuraDestination.ArtistPattern.route(localId.toString()))
                } else {
                    val streamedTrack = (shown as? LibraryContextTarget.TrackTarget)?.track?.takeIf(YtmLibrary::isStreamed)
                    if (streamedTrack != null && !streamedTrack.id.startsWith("ytm:") && !streamedTrack.id.startsWith("jiosaavn:")) {
                        open(AuraDestination.RemoteArtistPattern.route(streamedTrack.id.substringBefore(':'), name))
                    } else if (playerViewModel.isYtmEnabled()) {
                        open(AuraDestination.YtmArtistPattern.route(name))
                    }
                }
            },
            streamedAlbum = (shown as? LibraryContextTarget.AlbumTarget)?.album?.remoteId != null,
            albumFavorite = (shown as? LibraryContextTarget.AlbumTarget)?.takeIf { it.album.remoteId == null }?.let { it.album.id in favoriteAlbums },
            onToggleAlbumFavorite = { (shown as? LibraryContextTarget.AlbumTarget)?.let { albumsVm.toggleFavorite(it.album.id) } },
            onDelete = { deleteTracks(shown.tracks()) },
            liked = when (shown) {
                is LibraryContextTarget.TrackTarget -> shown.track.id in favoriteSongs
                is LibraryContextTarget.RemoteAlbumTarget -> com.ikko.aura.reco.AlbumKeys.of(shown.ref, shown.title, shown.artist).any { it in likedAlbums }
                else -> false
            },
            onToggleLike = {
                if (shown is LibraryContextTarget.RemoteAlbumTarget) {
                    // The album counts at once; its songs, when its page answers, count with it.
                    scope.launch {
                        val page = shown.ref?.let { playerViewModel.streamedAlbumTracks(it) }.orEmpty().ifEmpty { shown.tracks }
                        playerViewModel.toggleLikeAlbum(shown.ref, shown.title, shown.artist, page)
                    }
                } else if (shown is LibraryContextTarget.TrackTarget) {
                    playerViewModel.toggleFavoriteOf(shown.track)
                }
            },
            onDislike = {
                if (shown is LibraryContextTarget.RemoteAlbumTarget) {
                    // The album is refused whether or not its page answers: its own songs (the ones the tile holds, which are the ones
                    // that were recommended) and the page's, and the album itself, are what is kept.
                    playerViewModel.dislikeAlbum(shown.ref, shown.title, shown.artist, shown.tracks) {
                        shown.ref?.let { playerViewModel.streamedAlbumTracks(it) }.orEmpty()
                    }
                } else if (shown is LibraryContextTarget.AlbumTarget) {
                    playerViewModel.dislikeAlbum(shown.album.remoteId, shown.album.title, shown.album.artist, shown.tracks)
                } else extras.onDislike?.invoke() ?: withTracks(shown) { it.forEach(playerViewModel::dislike) }
            },
            extras = extras.rows,
            onShare = { shareMedia(context, shown) },
            onPlay = { withTracks(shown) { playerViewModel.playQueue(it, 0, shortcut = com.ikko.aura.data.RecentShortcutKey.ALBUM_OF_START) } },
            onShuffle = { withTracks(shown) { playerViewModel.playShuffled(it, shortcut = com.ikko.aura.data.RecentShortcutKey.ALBUM_OF_START) } },
            onRadio = {
                withTracks(shown) { playerViewModel.startRadio((shown as? LibraryContextTarget.TrackTarget)?.track ?: it.first()) }
            },
            onDownloadAll = when {
                shown is LibraryContextTarget.RemoteAlbumTarget -> ({ withTracks(shown) { playerViewModel.downloadBest(it) } })
                shown is LibraryContextTarget.AlbumTarget && shown.album.remoteId != null -> ({ playerViewModel.downloadBest(shown.tracks) })
                else -> null
            },
            onKeepAlbum = if (canAddAlbum) ({ withTracks(shown) { playerViewModel.keepStreamed(it) } }) else null,
            onInfo = { infoTrack = extras.playedAs ?: (shown as? LibraryContextTarget.TrackTarget)?.track },
            onEditMetadata = { editingTrack = (shown as? LibraryContextTarget.TrackTarget)?.track },
            onEditAlbumMetadata = (shown as? LibraryContextTarget.AlbumTarget)?.let { t -> { editingAlbum = t.album to t.tracks } },
            onSetRingtone = {
                (shown as? LibraryContextTarget.TrackTarget)?.track?.let {
                    com.ikko.aura.util.RingtoneHelper.setTrackAsRingtone(context, it)
                }
            },
        )
    }

    asking?.let { ask ->
        RemovalDialog(
            ask = ask,
            onConfirm = {
                when {
                    !ask.fromLibrary -> playerViewModel.removeDownloadFiles(ask.streamed)
                    ask.files.isEmpty() -> { playerViewModel.unkeepStreamed(ask.streamed); afterDeletion() }
                    else -> askSystem(ask.files, ask.streamed)
                }
            },
            onDismiss = { asking = null },
        )
    }
    infoTrack?.let { TrackInfoDialog(it) { infoTrack = null } }
    editingTrack?.let { track ->
        EditTrackMetadataDialog(
            track = track,
            onDismiss = { editingTrack = null },
            onSave = { ov, applyCoverToAlbum, albumCoverUri ->
                playerViewModel.saveTrackMetadataOverride(
                    trackId = track.id,
                    override = ov,
                    albumIdForCover = if (applyCoverToAlbum) track.albumId else null,
                    albumArtworkUri = if (applyCoverToAlbum) albumCoverUri else null,
                )
                editingTrack = null
                com.ikko.aura.ui.components.Notice.say(tr("Modifications enregistrées", "Changes saved"))
            },
            onReset = {
                playerViewModel.clearTrackMetadataOverride(track.id, track.albumId)
                editingTrack = null
                com.ikko.aura.ui.components.Notice.say(tr("Infos rétablies", "Info reset"))
            },
        )
    }
    editingAlbum?.let { (album, albumTracks) ->
        EditAlbumMetadataDialog(
            albumTitle = album.title,
            albumArtist = album.artist,
            albumYear = knownYear(albumTracks.firstOrNull(), album.year.takeIf { it > 0 } ?: albumTracks.firstOrNull { it.year > 0 }?.year ?: 0),
            albumArtworkUri = album.artworkUri,
            albumCacheKey = album.id.toString(),
            onDismiss = { editingAlbum = null },
            onSave = { newTitle, newArtist, newYear, newCoverUri ->
                playerViewModel.saveAlbumMetadataOverride(
                    albumId = album.id,
                    tracks = albumTracks,
                    albumTitle = newTitle,
                    albumArtist = newArtist,
                    year = newYear,
                    customArtworkUri = newCoverUri,
                )
                editingAlbum = null
                com.ikko.aura.ui.components.Notice.say(tr("Modifications enregistrées", "Changes saved"))
            },
            onReset = {
                playerViewModel.clearAlbumMetadataOverride(album.id, albumTracks)
                editingAlbum = null
                com.ikko.aura.ui.components.Notice.say(tr("Infos rétablies", "Info reset"))
            },
        )
    }

    playlistTargetIds?.let { ids ->
        val playlistsVm: com.ikko.aura.viewmodel.PlaylistsViewModel = androidx.hilt.navigation.compose.hiltViewModel()
        CreatePlaylistDialog(
            onDismiss = {
                playlistTargetIds = null
                target = null
            },
            onCreate = { name, artworkUri ->
                playlistsVm.createPlaylistAndAddTracks(name, ids, artworkUri)
                playlistTargetIds = null
                target = null
            },
        )
    }
}

/** What a menu action applies to: the track itself, or every track on the album. */
internal fun LibraryContextTarget.tracks(): List<Track> = when (this) {
    is LibraryContextTarget.TrackTarget -> listOf(track)
    is LibraryContextTarget.AlbumTarget -> tracks
    is LibraryContextTarget.RemoteAlbumTarget -> emptyList()
}

/** Shares a single track: local audio file, or title/artist text for streamed tracks. */
internal fun shareTrack(context: android.content.Context, track: Track) {
    val intent = android.content.Intent(android.content.Intent.ACTION_SEND)
    if (YtmLibrary.isStreamed(track)) {
        intent.type = "text/plain"
        intent.putExtra(android.content.Intent.EXTRA_TEXT, "${track.title} - ${track.artist}")
    } else {
        intent.type = "audio/*"
        intent.putExtra(android.content.Intent.EXTRA_STREAM, track.contentUri)
        intent.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { context.startActivity(android.content.Intent.createChooser(intent, null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Shares what was pressed: a local song's file, or the names of a streamed song or an album. */
private fun shareMedia(context: android.content.Context, target: LibraryContextTarget) {
    if (target is LibraryContextTarget.TrackTarget) {
        shareTrack(context, target.track)
        return
    }
    val intent = android.content.Intent(android.content.Intent.ACTION_SEND)
    when (target) {
        is LibraryContextTarget.AlbumTarget -> {
            intent.type = "text/plain"
            intent.putExtra(android.content.Intent.EXTRA_TEXT, "${target.album.title} - ${target.album.artist}")
        }
        is LibraryContextTarget.RemoteAlbumTarget -> {
            intent.type = "text/plain"
            intent.putExtra(android.content.Intent.EXTRA_TEXT, "${target.title} - ${target.artist}")
        }
        is LibraryContextTarget.TrackTarget -> return
    }
    runCatching { context.startActivity(android.content.Intent.createChooser(intent, null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
}


/** What the app knows of a song, in Wisp's frosted Aurora glass modal. */
@Composable
internal fun TrackInfoDialog(track: Track, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()

    // Lu dans le fichier ou dans le flux, jamais deviné d'après la liste d'où l'on vient : la fiche a les mêmes lignes pour tous les titres.
    var facts by remember(track.id) { mutableStateOf<com.ikko.aura.source.SongFacts?>(null) }
    LaunchedEffect(track.id) {
        facts = dagger.hilt.EntryPoints.get(context.applicationContext, com.ikko.aura.source.hifi.FlacAlbumFinderEntryPoint::class.java).songFacts().of(track)
    }
    val isEnglish = LocalIsEnglish.current
    val lines = remember(track, facts, isEnglish) { com.ikko.aura.source.SongFacts.lines(track, facts) }

    GlassSheet(
        title = t("Informations", "Info"),
        onDismiss = onDismiss,
        action = {
            var copied by remember { mutableStateOf(false) }
            SheetPill(if (copied) t("Copié", "Copied") else t("Copier", "Copy"), onClick = {
                val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                cm?.setPrimaryClip(android.content.ClipData.newPlainText(tr("Titre", "Song"), "${track.title} - ${track.artist}"))
                copied = true
            })
        },
    ) {
        SheetSong(track.title, track.artist) {
            AlbumArt(track.artworkUri, track.title, Modifier.fillMaxSize(), shape = AuraShapes.AlbumCover, cacheKey = track.albumId.toString())
        }
        SheetCard {
            lines.forEachIndexed { at, (name, value) ->
                if (at > 0) SheetRule()
                SheetLine(name, value)
            }
        }
    }
}

/** [own], the year [track] carries, or when it has none the one its album's page shows. */
@Composable
private fun knownYear(track: Track?, own: Int): Int {
    val context = LocalContext.current
    var year by remember(track?.id, own) { mutableStateOf(own) }
    LaunchedEffect(track?.id, own) {
        if (own <= 0 && track != null) {
            year = dagger.hilt.EntryPoints.get(context.applicationContext, com.ikko.aura.source.hifi.FlacAlbumFinderEntryPoint::class.java).songFacts().yearOf(track)
        }
    }
    return year
}

/** A cover and its two names, at the top of a window, on the line of its cards' words. [trailing], a button, stands at the cards' edge. [inCard]: it is the first line of one. */
@Composable
internal fun SheetSong(title: String, artist: String, note: (@Composable () -> Unit)? = null, trailing: (@Composable () -> Unit)? = null, inCard: Boolean = false, cover: @Composable () -> Unit) {
    val u = designUnit()
    Row(
        // In a card, as far from its top as from its side (the card has 6 of its own).
        Modifier.fillMaxWidth().padding(
            start = u * Sheet.LINE_U, end = u * (if (trailing == null || inCard) Sheet.LINE_U else 0f),
            top = u * (if (inCard) Sheet.LINE_U - 6f else 0f), bottom = u * (if (inCard) 34f else 0f),
        ),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 31f),
    ) {
        Box(Modifier.size(u * 130f)) { cover() }
        Column(Modifier.weight(1f)) {
            Text(title, style = sheetStyle(42f, 52f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(artist, style = sheetStyle(35f, 44f, Color.White.copy(alpha = 0.56f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
            note?.invoke()
        }
        trailing?.invoke()
    }
}

@Composable
private fun EditTrackMetadataDialog(
    track: Track,
    onDismiss: () -> Unit,
    onSave: (override: com.ikko.aura.data.TrackMetaOverride, applyCoverToAlbum: Boolean, pickedCoverUri: String?) -> Unit,
    onReset: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()

    var title by remember(track.id) { mutableStateOf(track.title) }
    var artist by remember(track.id) { mutableStateOf(track.artist) }
    var album by remember(track.id) { mutableStateOf(track.album) }
    val knownYear = knownYear(track, track.year)
    var year by remember(track.id, knownYear) { mutableStateOf(if (knownYear > 0) knownYear.toString() else "") }
    var trackNum by remember(track.id) { mutableStateOf(if (track.trackNumber > 0) track.trackNumber.toString() else "") }

    // Cover editing state
    var pickedCoverUri by remember(track.id) { mutableStateOf<String?>(null) }
    var applyCoverToAlbum by remember(track.id) { mutableStateOf(track.albumId != -1L && track.albumId != 0L) }
    var coverResolution by remember(track.id) { mutableStateOf<Pair<Int, Int>?>(null) }
    var hdSearching by remember(track.id) { mutableStateOf(false) }
    var hdDownloadingUrl by remember(track.id) { mutableStateOf<String?>(null) }
    var copying by remember(track.id) { mutableStateOf(false) }
    var saveOnceThere by remember(track.id) { mutableStateOf<((() -> Unit) -> Unit)?>(null) }
    val coverComing = copying || hdDownloadingUrl != null
    var hdCandidates by remember(track.id) { mutableStateOf<List<com.ikko.aura.data.HdCoverCandidate>?>(null) }

    val activeCoverUri = remember(hdDownloadingUrl, pickedCoverUri, track.artworkUri) {
        (hdDownloadingUrl ?: pickedCoverUri)?.let(android.net.Uri::parse) ?: track.artworkUri
    }
    LaunchedEffect(activeCoverUri) {
        coverResolution = com.ikko.aura.data.CoverQualityFinder.measureResolution(context, activeCoverUri)
    }
    val isLowRes = remember(coverResolution) {
        val res = coverResolution ?: return@remember false
        maxOf(res.first, res.second) < com.ikko.aura.data.CoverQualityFinder.LOW_RES_THRESHOLD_PX
    }

    fun submit(close: (() -> Unit) -> Unit) {
        close {
            val trackOnlyCover = if (pickedCoverUri != null && !applyCoverToAlbum) pickedCoverUri else null
            onSave(
                com.ikko.aura.data.TrackMetaOverride(
                    title = title.trim().ifBlank { null },
                    artist = artist.trim().ifBlank { null },
                    album = album.trim().ifBlank { null },
                    year = year.toIntOrNull()?.takeIf { it > 0 },
                    trackNumber = trackNum.toIntOrNull()?.takeIf { it > 0 },
                    artworkUri = trackOnlyCover,
                ),
                pickedCoverUri != null && applyCoverToAlbum,
                pickedCoverUri,
            )
        }
    }

    /** The cover asked for is on the device, or (null) could not be had. */
    fun arrived(localUri: String?) {
        copying = false
        hdDownloadingUrl = null
        val close = saveOnceThere
        saveOnceThere = null
        if (localUri == null) { com.ikko.aura.ui.components.Notice.say(tr("Échec du téléchargement", "Download failed")); return }
        pickedCoverUri = localUri
        hdCandidates = null
        haptics.perform(Haptic.Confirm)
        if (close != null) submit(close)
    }

    val coverPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            copying = true
            arrived(com.ikko.aura.data.CoverQualityFinder.copyPickedImage(context, uri))
        }
    }

    GlassSheet(
        title = t("Modifier", "Edit"),
        onDismiss = onDismiss,
        action = { close ->
            // Touched while the cover is still coming: saved, and closed, as soon as it is there. It used to be saved without it.
            SheetRound(CupertinoIcons.Check, t("Enregistrer", "Save"), { if (coverComing) saveOnceThere = close else submit(close) }, enabled = saveOnceThere == null, filled = true)
        },
    ) { close ->
        SheetSong(
            title.ifBlank { track.title },
            artist.ifBlank { track.artist },
            note = coverResolution?.let { (w, h) ->
                { Text("$w × $h", style = sheetStyle(30f, 38f, if (isLowRes) Color(0xFFFFCA6B) else Color.White.copy(alpha = 0.44f)), maxLines = 1) }
            },
            trailing = { SheetPill(t("Rétablir", "Reset"), { close(onReset) }) },
        ) {
            AlbumArt(activeCoverUri, title, Modifier.fillMaxSize(), shape = AuraShapes.AlbumCover, cacheKey = hdDownloadingUrl ?: pickedCoverUri ?: track.coverKey())
        }
        CoverChoices(
            lowRes = isLowRes,
            searching = hdSearching,
            candidates = hdCandidates.orEmpty(),
            downloading = hdDownloadingUrl,
            forAlbum = applyCoverToAlbum.takeIf { pickedCoverUri != null && track.albumId != -1L && track.albumId != 0L },
            onForAlbum = { applyCoverToAlbum = it },
            onPick = { coverPicker.launch(arrayOf("image/*")) },
            onSearch = {
                hdSearching = true
                scope.launch {
                    val found = com.ikko.aura.data.CoverQualityFinder.findHigherQualityCovers(
                    title = title.ifBlank { track.title },
                    artist = artist.ifBlank { track.artist },
                    album = album.ifBlank { track.album },
                    )
                    hdCandidates = found
                    hdSearching = false
                    if (found.isEmpty()) com.ikko.aura.ui.components.Notice.say(tr("Aucune pochette HD trouvée", "No HD artwork found"))
                }
            },
            onCandidate = { url ->
                hdDownloadingUrl = url
                scope.launch {
                    arrived(com.ikko.aura.data.CoverQualityFinder.downloadCoverToLocal(context, url))
                }
            },
        )
        SheetCard {
            SheetField(title, { title = it }, t("Titre", "Title"), keyboardOptions = editWords)
            SheetRule()
            SheetField(artist, { artist = it }, t("Artiste", "Artist"), keyboardOptions = editWords)
            SheetRule()
            SheetField(album, { album = it }, t("Album", "Album"), keyboardOptions = editWords)
            SheetRule()
            SheetField(year, { year = it.filter(Char::isDigit).take(4) }, t("Année", "Year"), next = true, keyboardOptions = editDigits)
            SheetRule()
            SheetField(trackNum, { trackNum = it.filter(Char::isDigit).take(3) }, t("Piste", "Track"), keyboardOptions = editDigits)
        }
    }
}

private val editWords = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next)
private val editDigits = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done)

/** Another cover for a song or an album: from the gallery, or the same one finer; then, for a song ([forAlbum] not null), who it is for. */
@Composable
private fun CoverChoices(
    lowRes: Boolean,
    searching: Boolean,
    candidates: List<com.ikko.aura.data.HdCoverCandidate>,
    downloading: String?,
    forAlbum: Boolean?,
    onForAlbum: (Boolean) -> Unit,
    onPick: () -> Unit,
    onSearch: () -> Unit,
    onCandidate: (String) -> Unit,
) {
    val u = designUnit()
    val gap = Arrangement.spacedBy(u * 20f)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
        SheetPill(t("Pochette", "Artwork"), onPick, Modifier.weight(1f))
        SheetPill(
            if (searching) t("Recherche…", "Searching…") else t("Pochette HD", "HD Artwork"), onSearch, Modifier.weight(1f), enabled = !searching,
            color = if (lowRes) Color(0xFFFFDF9E) else Color.White, fill = if (lowRes) Color(0xFFFFCA6B).copy(alpha = 0.22f) else Sheet.Fill,
        )
    }
    if (candidates.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
        candidates.forEach { candidate ->
            Box(
                Modifier
                    .weight(1f)
                    .height(u * 190f)
                    .pressScale(pressedScale = 0.94f)
                    .clip(AuraShapes.AlbumCover)
                    .background(Sheet.Card)
                    .clickable(enabled = downloading == null) { onCandidate(candidate.url) },
            ) {
                AlbumArt(android.net.Uri.parse(candidate.url), candidate.title, Modifier.fillMaxSize(), shape = AuraShapes.AlbumCover, cacheKey = candidate.url)
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.56f)).padding(vertical = u * 5f), contentAlignment = Alignment.Center) {
                    Text(if (downloading == candidate.url) "…" else "${candidate.resolutionPx}px", style = sheetStyle(30f))
                }
            }
        }
    }
    if (forAlbum != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
        listOf(true to t("Tout l'album", "Entire Album"), false to t("Ce titre", "This Song")).forEach { (album, label) ->
            val chosen = forAlbum == album
            SheetPill(label, { onForAlbum(album) }, Modifier.weight(1f), color = if (chosen) windowTint().onYes else Color.White, fill = if (chosen) windowTint().yes else Sheet.Fill)
        }
    }
}

/**
 * Full-album metadata editor styled identically to [EditTrackMetadataDialog] (Wisp Aurora glass card),
 * letting the user update the album cover (gallery or HD finder), album title, artist, and release year
 * across every track in the album at once.
 */
@Composable
fun EditAlbumMetadataDialog(
    albumTitle: String,
    albumArtist: String,
    albumYear: Int,
    albumArtworkUri: android.net.Uri?,
    albumCacheKey: String,
    onDismiss: () -> Unit,
    onSave: (albumTitle: String?, albumArtist: String?, year: Int?, customArtworkUri: String?) -> Unit,
    onReset: () -> Unit,
) {
    val context = LocalContext.current
    var title by remember(albumTitle) { mutableStateOf(albumTitle) }
    var artist by remember(albumArtist) { mutableStateOf(albumArtist) }
    var year by remember(albumYear) { mutableStateOf(if (albumYear > 0) albumYear.toString() else "") }
    var pickedCoverUri by remember(albumCacheKey) { mutableStateOf<String?>(null) }
    var hdSearching by remember { mutableStateOf(false) }
    var hdDownloadingUrl by remember { mutableStateOf<String?>(null) }
    var copying by remember { mutableStateOf(false) }
    var saveOnceThere by remember { mutableStateOf<((() -> Unit) -> Unit)?>(null) }
    val coverComing = copying || hdDownloadingUrl != null
    var hdCandidates by remember { mutableStateOf<List<com.ikko.aura.data.HdCoverCandidate>?>(null) }
    var coverResolution by remember(albumCacheKey) { mutableStateOf<Pair<Int, Int>?>(null) }

    val activeCoverUri = remember(hdDownloadingUrl, pickedCoverUri, albumArtworkUri) {
        (hdDownloadingUrl ?: pickedCoverUri)?.let(android.net.Uri::parse) ?: albumArtworkUri
    }
    LaunchedEffect(activeCoverUri) {
        coverResolution = com.ikko.aura.data.CoverQualityFinder.measureResolution(context, activeCoverUri)
    }
    val isLowRes = remember(coverResolution) {
        val res = coverResolution ?: return@remember false
        maxOf(res.first, res.second) < com.ikko.aura.data.CoverQualityFinder.LOW_RES_THRESHOLD_PX
    }

    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()

    fun submit(close: (() -> Unit) -> Unit) {
        close {
            onSave(
                title.trim().takeIf { it.isNotEmpty() },
                artist.trim().takeIf { it.isNotEmpty() },
                year.trim().toIntOrNull(),
                pickedCoverUri,
            )
        }
    }

    /** The cover asked for is on the device, or (null) could not be had. */
    fun arrived(localUri: String?) {
        copying = false
        hdDownloadingUrl = null
        val close = saveOnceThere
        saveOnceThere = null
        if (localUri == null) { com.ikko.aura.ui.components.Notice.say(tr("Échec du téléchargement", "Download failed")); return }
        pickedCoverUri = localUri
        hdCandidates = null
        haptics.perform(Haptic.Confirm)
        if (close != null) submit(close)
    }

    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            copying = true
            arrived(com.ikko.aura.data.CoverQualityFinder.copyPickedImage(context, uri))
        }
    }

    GlassSheet(
        title = t("Modifier", "Edit"),
        onDismiss = onDismiss,
        action = { close ->
            // Touched while the cover is still coming: saved, and closed, as soon as it is there. It used to be saved without it.
            SheetRound(CupertinoIcons.Check, t("Enregistrer", "Save"), { if (coverComing) saveOnceThere = close else submit(close) }, enabled = saveOnceThere == null, filled = true)
        },
    ) { close ->
        SheetSong(
            title.ifBlank { albumTitle },
            artist.ifBlank { albumArtist },
            note = coverResolution?.let { (w, h) ->
                { Text("$w × $h", style = sheetStyle(30f, 38f, if (isLowRes) Color(0xFFFFCA6B) else Color.White.copy(alpha = 0.44f)), maxLines = 1) }
            },
            trailing = { SheetPill(t("Rétablir", "Reset"), { close(onReset) }) },
        ) {
            AlbumArt(activeCoverUri, title, Modifier.fillMaxSize(), shape = AuraShapes.AlbumCover, cacheKey = hdDownloadingUrl ?: pickedCoverUri ?: albumCacheKey)
        }
        CoverChoices(
            lowRes = isLowRes,
            searching = hdSearching,
            candidates = hdCandidates.orEmpty(),
            downloading = hdDownloadingUrl,
            forAlbum = null,
            onForAlbum = {},
            onPick = { coverPicker.launch(arrayOf("image/*")) },
            onSearch = {
                hdSearching = true
                scope.launch {
                    val found = com.ikko.aura.data.CoverQualityFinder.findHigherQualityCovers(
                    title = "",
                    artist = artist.ifBlank { albumArtist },
                    album = title.ifBlank { albumTitle },
                    )
                    hdCandidates = found
                    hdSearching = false
                    if (found.isEmpty()) com.ikko.aura.ui.components.Notice.say(tr("Aucune pochette HD trouvée", "No HD artwork found"))
                }
            },
            onCandidate = { url ->
                hdDownloadingUrl = url
                scope.launch {
                    arrived(com.ikko.aura.data.CoverQualityFinder.downloadCoverToLocal(context, url))
                }
            },
        )
        SheetCard {
            SheetField(title, { title = it }, t("Album", "Album"), keyboardOptions = editWords)
            SheetRule()
            SheetField(artist, { artist = it }, t("Artiste", "Artist"), keyboardOptions = editWords)
            SheetRule()
            SheetField(year, { year = it.filter(Char::isDigit).take(4) }, t("Année", "Year"), keyboardOptions = editDigits)
        }
    }
}
