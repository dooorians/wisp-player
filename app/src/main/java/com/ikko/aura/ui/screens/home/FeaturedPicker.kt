package com.ikko.aura.ui.screens.home

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ikko.aura.data.home.HomePick
import com.ikko.aura.catalog.LocalSearch
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.playlist.PlaylistSummary
import com.ikko.aura.i18n.LocalIsEnglish
import com.ikko.aura.i18n.localizedPlaylistName
import com.ikko.aura.i18n.t
import com.ikko.aura.reco.TrackCredits
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.GlassListSheet
import com.ikko.aura.ui.components.GlassListSheetState
import com.ikko.aura.ui.components.Haptic
import com.ikko.aura.ui.components.PlaylistPickerRow
import com.ikko.aura.ui.components.PlaylistSheetSearchBar
import com.ikko.aura.ui.components.SheetPickerRow
import com.ikko.aura.ui.components.SheetSectionTitle
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.rememberGlideFling
import com.ikko.aura.ui.components.rememberHaptics
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.AuraShapes
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.viewmodel.ForYouCard
import com.ikko.aura.viewmodel.HomeWidgetsViewModel
import com.ikko.aura.viewmodel.PlaylistsViewModel

/** What to put in place of [current], at the top of Home: one of the mixes, one of the playlists, or an album of the library or played lately. */
@Composable
internal fun FeaturedPicker(
    current: ForYouCard,
    onPick: (HomePick) -> Unit,
    onDismiss: () -> Unit,
    viewModel: HomeWidgetsViewModel,
    playlistsViewModel: PlaylistsViewModel = hiltViewModel(),
) {
    val live by viewModel.uiState.collectAsStateWithLifecycle()
    val albums by viewModel.pickableAlbums.collectAsStateWithLifecycle()
    val playlists by playlistsViewModel.playlists.collectAsStateWithLifecycle()
    val customArtworks by playlistsViewModel.customArtworks.collectAsStateWithLifecycle()
    val tracksById by playlistsViewModel.tracksById.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    val listState = rememberLazyListState()
    val sheet = remember { GlassListSheetState() }
    var query by remember { mutableStateOf("") }
    val q = query.trim()
    val isEnglish = LocalIsEnglish.current
    val currentTitle = remember(current.id, current.heading, isEnglish) {
        val currentId = current.content.openRoute?.substringAfter("playlist/", "")?.toLongOrNull()
            ?: if (current.id == "fav") com.ikko.aura.data.playlist.FAVORITES_PLAYLIST_ID else -1L
        if (current.album == null) localizedPlaylistName(currentId, current.heading, autoKey = current.id, isEnglish = isEnglish)
        else current.heading
    }

    // A mix is listed under its playlist, which has its cover and its real length.
    val (favorites, mixes) = remember(live.cards, playlists, q, isEnglish) {
        val cards = live.cards.map { card ->
            val id = card.content.openRoute?.substringAfter("playlist/", "")?.toLongOrNull()
            val displayName = localizedPlaylistName(id ?: -1L, card.heading, autoKey = card.id, isEnglish = isEnglish)
            card.id to (playlists.firstOrNull { it.id == id }?.copy(name = displayName) ?: PlaylistSummary(-1L, displayName, card.content.tracks.size))
        }
        LocalSearch.answering(q, cards) { listOf(it.second.name) }.partition { it.second.isFavorites }
    }
    val own = remember(live.userPlaylists, playlists, q, isEnglish) {
        val ids = live.userPlaylists.mapTo(HashSet()) { it.id }
        LocalSearch.answering(q, playlists.filter { it.id in ids }) {
            listOf(localizedPlaylistName(it.id, it.name, isEnglish = isEnglish), it.name)
        }
    }
    val recent = remember(live.resumeAlbums, q) { LocalSearch.answering(q, live.resumeAlbums) { it.names }.take(RECENT_SHOWN) }
    val library = remember(albums, recent, q) {
        val already = recent.mapTo(HashSet()) { it.id }
        LocalSearch.answering(q, albums.filter { it.id !in already }) { it.names }
    }

    fun pick(pick: HomePick) {
        haptics.perform(Haptic.Confirm)
        if (pick.cardId != current.id) onPick(pick)
        sheet.close()
    }

    GlassListSheet(
        state = sheet,
        title = t("Mettre à la une", "Feature on Home"),
        subtitle = t("À la place de $currentTitle", "Replacing $currentTitle"),
        onDismiss = onDismiss,
        action = { Spacer(Modifier.size(40.dp)) },
    ) {
        PlaylistSheetSearchBar(query = query, onChange = { query = it }, hint = t("Mix, playlist ou album", "Mix, playlist, or album"))
        Spacer(Modifier.height(6.dp))
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = com.ikko.aura.ui.components.listSheetPadding(),
            flingBehavior = rememberGlideFling(),
        ) {
            if (mixes.isNotEmpty()) {
                item(key = "h-mixes", contentType = "section_title") { SheetSectionTitle(t("Mixes", "Mixes")) }
                items(mixes, key = { "m${it.first}" }, contentType = { "playlist_row" }) { (id, playlist) ->
                    PlaylistPickerRow(
                        playlist, tracksById, customArtworks[playlist.id], playing = !listState.isScrollInProgress,
                        onClick = { pick(HomePick.mix(id)) }, icon = checkIf(current.id == id),
                    )
                }
            }
            if (own.isNotEmpty() || favorites.isNotEmpty()) {
                item(key = "h-playlists", contentType = "section_title") { SheetSectionTitle(t("Playlists", "Playlists")) }
                // Favoris is no mix: it is the first of the playlists.
                items(favorites, key = { "m${it.first}" }, contentType = { "playlist_row" }) { (id, playlist) ->
                    PlaylistPickerRow(
                        playlist, tracksById, customArtworks[playlist.id], playing = !listState.isScrollInProgress,
                        onClick = { pick(HomePick.mix(id)) }, icon = checkIf(current.id == id),
                    )
                }
                items(own, key = { "p${it.id}" }, contentType = { "playlist_row" }) { playlist ->
                    val pick = HomePick(HomePick.Kind.PLAYLIST, playlist.id.toString(), playlist.name)
                    val shown = playlist.copy(name = localizedPlaylistName(playlist.id, playlist.name, isEnglish = isEnglish))
                    PlaylistPickerRow(
                        shown, tracksById, customArtworks[playlist.id], playing = !listState.isScrollInProgress,
                        onClick = { pick(pick) }, icon = checkIf(current.id == pick.cardId),
                    )
                }
            }
            if (recent.isNotEmpty()) {
                item(key = "h-recent", contentType = "section_title") { SheetSectionTitle(t("Albums écoutés récemment", "Recently Played Albums")) }
                items(recent, key = { "r${it.id}" }, contentType = { "album_row" }) { AlbumRow(it, current, ::pick) }
            }
            if (library.isNotEmpty()) {
                item(key = "h-albums", contentType = "section_title") { SheetSectionTitle(t("Albums de la bibliothèque", "Library Albums")) }
                items(library, key = { "a${it.id}" }, contentType = { "album_row" }) { AlbumRow(it, current, ::pick) }
            }
            if (mixes.isEmpty() && favorites.isEmpty() && own.isEmpty() && recent.isEmpty() && library.isEmpty()) {
                item(key = "none", contentType = "empty") {
                    Text(
                        t("Aucun résultat", "No Results"),
                        style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                        color = Color.White.copy(alpha = 0.50f),
                        modifier = Modifier.padding(vertical = 18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AlbumRow(album: Album, current: ForYouCard, onPick: (HomePick) -> Unit) {
    val u = designUnit()
    val shape = AuraShapes.AlbumCover
    val pick = remember(album) {
        HomePick(HomePick.Kind.ALBUM, album.id.toString(), album.title, album.artist, album.artworkUri?.toString(), album.remoteId)
    }
    SheetPickerRow(
        title = TrackCredits.withoutPerformer(album.title),
        subtitle = album.artist,
        icon = checkIf(current.id == pick.cardId),
        onClick = { onPick(pick) },
    ) {
        AlbumArt(
            uri = album.artworkUri, contentDescription = null, shape = shape,
            modifier = Modifier.fillMaxSize(), targetSizeDp = u * 116f, cacheKey = album.id.toString(),
        )
    }
}

@Composable
private fun checkIf(chosen: Boolean) = if (chosen) CupertinoIcons.Check else null

private val Album.names get() = listOf(title, artist)

private const val RECENT_SHOWN = 6
