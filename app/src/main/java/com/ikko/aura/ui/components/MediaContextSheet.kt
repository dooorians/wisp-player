package com.ikko.aura.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.layout
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Track
import com.ikko.aura.i18n.t
import com.ikko.aura.source.ytm.DownloadEntry
import com.ikko.aura.source.ytm.DownloadState
import com.ikko.aura.ui.theme.AuraShapes
import com.ikko.aura.ui.theme.CupertinoIcons
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** What a long press landed on. The menu's contents follow from it. */
@androidx.compose.runtime.Immutable
sealed interface LibraryContextTarget {
    data class TrackTarget(val track: Track) : LibraryContextTarget
    data class AlbumTarget(val album: Album, val tracks: List<Track>) : LibraryContextTarget

    /** An album of an external source, not in the library: its songs are fetched when an action needs them. */
    data class RemoteAlbumTarget(
        val ref: String?, val title: String, val artist: String, val artworkUrl: String?,
        /** The songs, when the source gave them with the album and it has no page to fetch them from. */
        val tracks: List<Track> = emptyList(),
    ) : LibraryContextTarget
}

/**
 * Everything you can do to a track or an album without leaving the list, as BitChord lays it out: the screen behind goes dark
 * and soft, a card shows what was pressed (a song's cover and names, or an album's large cover), and under it a panel of
 * actions in groups. A song's panel begins with three quick answers (Ajouter aux favoris, Je n'aime pas, Partager). The panel is the
 * three-dots menu's own - its colour taken from the page, its rim and light edge - and scrolls, fading at its ends, when it
 * is taller than the screen allows.
 *
 * Deletion is last and red, and it is the only entry that leads anywhere destructive: it hands off to the system's own
 * confirmation, which is both required on modern Android for media the app did not write and the right place for that
 * decision to be made.
 */
@Composable
fun MediaContextSheet(
    target: LibraryContextTarget,
    onDismiss: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    playlists: List<com.ikko.aura.data.playlist.PlaylistSummary> = emptyList(),
    recentPlaylistIds: List<Long> = emptyList(),
    onSelectPlaylist: ((com.ikko.aura.data.playlist.PlaylistSummary) -> Unit)? = null,
    onCreatePlaylist: (() -> Unit)? = null,
    onOpenAlbum: () -> Unit,
    onOpenArtist: () -> Unit,
    onOpenArtistNamed: (String) -> Unit = { onOpenArtist() },
    onDelete: () -> Unit,
    /** A song streamed from an external source: no file to delete, and its album is looked up when asked. */
    streamed: Boolean = false,
    keptInLibrary: Boolean = false,
    onToggleKeep: () -> Unit = {},
    streamedHasAlbum: Boolean = false,
    /** The menu is opened on the page of the album itself: "Ouvrir l'album" would open the page that is already there. */
    inAlbumPage: Boolean = false,
    /** An album downloaded from another source: its menu deletes the downloads, not files of the system's. */
    streamedAlbum: Boolean = false,
    /** The streamed song's download, when it has one. */
    download: DownloadEntry? = null,
    onDownload: () -> Unit = {},
    onRemoveDownload: () -> Unit = {},
    /** At least one song of what was pressed is downloaded. */
    anyDownloaded: Boolean = false,
    /** Every song of the album is: its menu then offers to delete the download, and to download it until then, never both. */
    allDownloaded: Boolean = false,
    /** For an album of the library: whether it is a favourite, and the way to change that. Null hides the line. */
    albumFavorite: Boolean? = null,
    onToggleAlbumFavorite: () -> Unit = {},
    /** A song in Favoris (the star), or an album of a source that is liked (the heart: it only feeds the recommendations). */
    liked: Boolean = false,
    onToggleLike: () -> Unit = {},
    onDislike: () -> Unit = {},
    onShare: () -> Unit = {},
    onPlay: () -> Unit = {},
    onShuffle: () -> Unit = {},
    onInfo: () -> Unit = {},
    onEditMetadata: (() -> Unit)? = null,
    onEditAlbumMetadata: (() -> Unit)? = null,
    onSetRingtone: (() -> Unit)? = null,
    onRadio: () -> Unit = {},
    /** Where the press landed, in window coordinates: the menu grows out of it. */
    origin: androidx.compose.ui.geometry.Offset? = null,
    onDownloadAll: (() -> Unit)? = null,
    /** An album of a source that the library does not have whole: puts it there without downloading it. Null hides the line. */
    onKeepAlbum: (() -> Unit)? = null,
    /** A song's lines from the page it was pressed on (see [MenuExtras]). */
    extras: List<MenuExtra> = emptyList(),
) {
    // The glass menu of the app (see GlassMenu.kt), grown out of the place that was pressed: the rows are declared below, the window's overlay
    // draws it. It closes itself when a row is chosen, a touch lands outside it or Back is pressed; the sheet is gone when its glass is.
    val menu = rememberGlassMenuState()
    var opened by remember { mutableStateOf(false) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    LaunchedEffect(Unit) {
        // A frame for the rows to be declared, then out of the press (the middle of the screen when there was none).
        androidx.compose.runtime.withFrameNanos { }
        val at = origin ?: with(density) {
            androidx.compose.ui.geometry.Offset(configuration.screenWidthDp.dp.toPx() / 2f, configuration.screenHeightDp.dp.toPx() / 2f)
        }
        val r = with(density) { 22.dp.toPx() }
        menu.openAt(androidx.compose.ui.geometry.Rect(at.x - r, at.y - r, at.x + r, at.y + r))
        opened = true
    }
    LaunchedEffect(opened, menu.isOpen, menu.visible) {
        if (opened && !menu.isOpen && !menu.visible) onDismiss()
    }
    /** An action of the menu: the menu closes itself once a row is chosen. */
    fun act(run: () -> Unit): () -> Unit = run

    val track = (target as? LibraryContextTarget.TrackTarget)?.track
    val album = (target as? LibraryContextTarget.AlbumTarget)?.album
    val remote = target as? LibraryContextTarget.RemoteAlbumTarget
    var showingPlaylists by remember { mutableStateOf(false) }
    val inlinePlaylists = onSelectPlaylist != null && onCreatePlaylist != null

    DesignMenu(state = menu, shade = 0f) {
        if (showingPlaylists && inlinePlaylists) {
            AddToPlaylistMenuRows(
                playlists = playlists,
                recentIds = recentPlaylistIds,
                onBack = { showingPlaylists = false },
                onSelectPlaylist = { playlist -> onSelectPlaylist.invoke(playlist) },
                onCreateNew = { onCreatePlaylist.invoke() },
            )
        } else if (track != null) {
            DesignMenuTiles(
                listOf(
                    menuTile(t("Favori", "Favorite"), if (liked) CupertinoIcons.StarFilled else CupertinoIcons.Star, selected = liked, onSelect = onToggleLike),
                    menuTile(t("Je n'aime pas", "Suggest Less"), CupertinoIcons.Close, onSelect = onDislike),
                ),
            )
            DesignMenuDivider()
            DesignMenuRow(t("Lire ensuite", "Play Next"), act(onPlayNext), CupertinoIcons.PlayNext)
            DesignMenuRow(t("Ajouter à la file d'attente", "Add to Queue"), act(onAddToQueue), CupertinoIcons.Queue)
            PlaylistRow(inlinePlaylists, { showingPlaylists = true }, onAddToPlaylist)
            DesignMenuRow(t("Lancer la radio", "Start Radio"), act(onRadio), CupertinoIcons.Radio)
            if (streamed) {
                when (download?.state) {
                    DownloadState.DONE, DownloadState.QUEUED, DownloadState.DOWNLOADING -> Unit
                    else -> DesignMenuRow(t("Télécharger", "Download"), act(onDownload), CupertinoIcons.ArrowDownCircle)
                }
                if (!keptInLibrary && !anyDownloaded) DesignMenuRow(t("Ajouter à la bibliothèque", "Add to Library"), act(onToggleKeep), CupertinoIcons.Add)
            }
            DesignMenuDivider()
            if (!inAlbumPage && (!streamed || streamedHasAlbum)) {
                DesignMenuRow(t("Ouvrir l'album", "Go to Album"), act(onOpenAlbum), CupertinoIcons.Album, subtitle = track.album.ifBlank { null }, chevron = true)
            }
            ArtistRows(track.title, track.artist, rememberCredits(track), onOpenArtist, onOpenArtistNamed)
            DesignMenuRow(t("Partager", "Share"), act(onShare), CupertinoIcons.Share)
            DesignMenuRow(t("Informations sur le titre", "Song Info"), act(onInfo), CupertinoIcons.Info)
            if (onEditMetadata != null) {
                DesignMenuRow(t("Modifier les infos", "Edit Info"), act(onEditMetadata), CupertinoIcons.Pencil)
            }
            if (!streamed && onSetRingtone != null) {
                DesignMenuRow(t("Définir comme sonnerie", "Set as Ringtone"), act(onSetRingtone), CupertinoIcons.MusicNote)
            }
            DesignMenuDivider()
            extras.filterNot { it.danger }.forEach { DesignMenuRow(it.label, act(it.onClick), it.icon) }
            // What takes away is always last, in red, in its own group.
            DesignMenuDivider()
            extras.filter { it.danger }.forEach { DesignMenuRow(it.label, act(it.onClick), it.icon, danger = true) }
            if (streamed) {
                if (anyDownloaded) DesignMenuRow(t("Supprimer le téléchargement", "Remove Download"), act(onRemoveDownload), CupertinoIcons.ArrowDownCircle, danger = true)
                if (keptInLibrary || anyDownloaded) DesignMenuRow(t("Retirer de la bibliothèque", "Remove from Library"), act(onToggleKeep), CupertinoIcons.Delete, danger = true)
            } else {
                DesignMenuRow(t("Supprimer le fichier", "Delete File"), onDelete, CupertinoIcons.Delete, danger = true)
            }
        } else if (album != null || remote != null) {
            DesignMenuTiles(
                listOf(
                    menuTile(t("Lecture", "Play"), CupertinoIcons.Play, onSelect = onPlay),
                    menuTile(t("Aléatoire", "Shuffle"), CupertinoIcons.Shuffle, onSelect = onShuffle),
                ),
            )
            DesignMenuDivider()
            DesignMenuRow(t("Lire ensuite", "Play Next"), act(onPlayNext), CupertinoIcons.PlayNext)
            DesignMenuRow(t("Ajouter à la file d'attente", "Add to Queue"), act(onAddToQueue), CupertinoIcons.Queue)
            PlaylistRow(inlinePlaylists, { showingPlaylists = true }, onAddToPlaylist)
            DesignMenuRow(t("Lancer la radio", "Start Radio"), act(onRadio), CupertinoIcons.Radio)
            if (onDownloadAll != null && !allDownloaded) DesignMenuRow(t("Télécharger l'album", "Download Album"), act(onDownloadAll), CupertinoIcons.ArrowDownCircle)
            if (onKeepAlbum != null) DesignMenuRow(t("Ajouter à la bibliothèque", "Add to Library"), act(onKeepAlbum), CupertinoIcons.Add)
            DesignMenuDivider()
            if (!inAlbumPage && (album != null || remote?.ref != null)) DesignMenuRow(t("Ouvrir l'album", "Go to Album"), act(onOpenAlbum), CupertinoIcons.Album, chevron = true)
            ArtistRows("", album?.artist ?: remote?.artist.orEmpty(), null, onOpenArtist, onOpenArtistNamed)
            if (album != null && albumFavorite != null) {
                DesignMenuRow(
                    if (albumFavorite) t("Retirer des favoris", "Remove from Favorites") else t("Ajouter aux favoris", "Add to Favorites"), act(onToggleAlbumFavorite),
                    if (albumFavorite) CupertinoIcons.StarFilled else CupertinoIcons.Star,
                )
            }
            // The page's own rows (Home's shortcuts: « Épingler à l'accueil »).
            extras.forEach { DesignMenuRow(it.label, act(it.onClick), it.icon, danger = it.danger) }
            if (album != null && onEditAlbumMetadata != null) {
                DesignMenuRow(t("Modifier les infos", "Edit Info"), act(onEditAlbumMetadata), CupertinoIcons.Pencil)
            }
            DesignMenuRow(t("Partager", "Share"), act(onShare), CupertinoIcons.Share)
            DesignMenuDivider()
            if (album == null) {
                // Not in the library: what the listener thinks of it feeds the recommendations.
                DesignMenuRow(if (liked) t("Je n'aime plus", "Remove Like") else t("J'aime", "Like"), act(onToggleLike), if (liked) CupertinoIcons.HeartFilled else CupertinoIcons.Heart)
                DesignMenuRow(t("Je n'aime pas", "Suggest Less"), act(onDislike), CupertinoIcons.Close)
            } else {
                if (streamedAlbum && allDownloaded) {
                    DesignMenuRow(t("Supprimer le téléchargement", "Remove Download"), act(onRemoveDownload), CupertinoIcons.ArrowDownCircle, danger = true)
                }
                DesignMenuRow(
                    if (streamedAlbum) t("Retirer de la bibliothèque", "Remove from Library") else if (album.trackCount > 1) t("Supprimer les fichiers", "Delete Files") else t("Supprimer le fichier", "Delete File"),
                    onDelete, CupertinoIcons.Delete, danger = true,
                )
            }
        }
    }
}

/** « Ajouter à une playlist »: the page of the menu that lists them, or the window where there is none. */
@Composable
private fun PlaylistRow(inline: Boolean, onPage: () -> Unit, onWindow: () -> Unit) {
    DesignMenuRow(
        label = t("Ajouter à une playlist", "Add to Playlist"),
        onClick = if (inline) onPage else onWindow,
        icon = CupertinoIcons.PlaylistAdd,
        chevron = true,
        keepOpen = inline,
    )
}

/** « Ouvrir l'artiste »; when [artist] holds several names, a line for each, which then says whose page it opens. */
@Composable
private fun ArtistRows(title: String, artist: String, credits: List<String>?, onOpen: () -> Unit, onOpenNamed: (String) -> Unit) {
    val names = remember(title, artist, credits) { com.ikko.aura.reco.TrackCredits.names(title, artist, credits) }
    com.ikko.aura.ui.screens.artist.WarmsArtistPages(names)
    if (names.size <= 1) {
        DesignMenuRow(t("Ouvrir l'artiste", "Go to Artist"), onOpen, CupertinoIcons.Person, chevron = true)
        return
    }
    names.forEachIndexed { i, name ->
        // The song's own artist opens as it always did, a guest by its name.
        val own = i == 0 && com.ikko.aura.reco.ArtistNames.key(name) == com.ikko.aura.reco.ArtistNames.key(artist)
        DesignMenuRow(t("Ouvrir $name", "Go to $name"), { if (own) onOpen() else onOpenNamed(name) }, CupertinoIcons.Person, chevron = true)
    }
}

private val PanelShape = RoundedCornerShape(22.4.dp)

