package com.ikko.aura.ui.screens.settings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.data.model.Track
import com.ikko.aura.i18n.LocalIsEnglish
import com.ikko.aura.i18n.formatTrackCount
import com.ikko.aura.i18n.t
import com.ikko.aura.i18n.tCount
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.source.ytm.YtmLibrary
import com.ikko.aura.ui.components.ActionBar
import com.ikko.aura.ui.components.MediaContextHost
import com.ikko.aura.ui.components.TrackListItem
import com.ikko.aura.ui.components.slideTo
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.rememberListInk
import com.ikko.aura.viewmodel.LibraryViewModel
import com.ikko.aura.viewmodel.PlayerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private const val INTERNAL_STORAGE_KEY = "Stockage interne"

private data class AudioFolder(
    val path: String,
    val name: String,
    val tracks: List<Track>,
)

@Composable
internal fun FoldersPage(navController: NavHostController, playerViewModel: PlayerViewModel) {
    val haptics = com.ikko.aura.ui.components.rememberHaptics()
    val hero = com.ikko.aura.ui.components.LocalHero.current
    val libraryVm: LibraryViewModel = hiltViewModel()
    val uiState by libraryVm.uiState.collectAsStateWithLifecycle()
    val folders by produceState<List<AudioFolder>>(emptyList(), uiState.tracks) {
        value = withContext(Dispatchers.Default) {
            uiState.tracks
                .filterNot(YtmLibrary::isStreamed)
                .groupBy { it.relativePath.trimEnd('/').ifBlank { INTERNAL_STORAGE_KEY } }
                .entries
                .sortedBy { it.key.lowercase() }
                .map { (path, list) ->
                    AudioFolder(
                        path = path,
                        name = path.substringAfterLast('/').ifBlank { path },
                        tracks = list.sortedBy { it.title.lowercase() },
                    )
                }
        }
    }
    // Two folders of the same name are told apart by where they are; the others need no more than their name.
    val sharedNames = remember(folders) { folders.groupingBy { it.name }.eachCount().filterValues { it > 1 }.keys }
    val u = designUnit()
    val ink = rememberListInk()
    val isEnglish = LocalIsEnglish.current
    MediaContextHost(navController, playerViewModel) { _ ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = u * 180f, bottom = LocalPlayerPillHeight.current + 16.dp, start = u * 40f, end = u * 40f),
            verticalArrangement = Arrangement.spacedBy(u * 16f),
        ) {
            item(key = "folders_header") {
                Column {
                    Text(
                        text = t("Dossiers", "Folders"),
                        color = ink.title,
                        style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(68f)),
                    )
                    Text(
                        text = tCount(folders.size, "${folders.size} dossier", "${folders.size} dossiers", "1 folder", "${folders.size} folders"),
                        color = ink.secondary,
                        style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(33f)),
                    )
                    Spacer(Modifier.height(u * 18f))
                }
            }
            itemsIndexed(folders, key = { _, f -> f.path }) { _, folder ->
                val lit = com.ikko.aura.ui.components.rememberLit(com.ikko.aura.navigation.settingsTripKey("librarypage/folder:${folder.path}"))
                val displayName = if (folder.path == INTERNAL_STORAGE_KEY) t("Stockage interne", "Internal Storage") else folder.name
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .drawBehind { val a = lit?.invoke() ?: 0f; if (a > 0f) drawRect(Color.White, alpha = 0.10f * a) }
                        .clickable {
                            haptics.perform(com.ikko.aura.ui.components.Haptic.Tap)
                            navController.slideTo(hero, AuraDestination.LibraryPagePattern.route("folder:${folder.path}"))
                        }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.10f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(CupertinoIcons.Album, contentDescription = null, tint = ink.title, modifier = Modifier.size(22.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = displayName,
                            color = ink.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(SETTINGS_TITLE_SIZE_U), lineHeight = designSp(SETTINGS_TITLE_LINE_U)),
                        )
                        Text(
                            text = formatTrackCount(folder.tracks.size, isEnglish) + if (folder.name in sharedNames) " · ${folder.path}" else "",
                            color = ink.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(33f), lineHeight = designSp(41f)),
                        )
                    }
                    Icon(CupertinoIcons.ChevronRight, contentDescription = null, tint = ink.secondary, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FolderDetailPage(folderPath: String, navController: NavHostController, playerViewModel: PlayerViewModel) {
    val libraryVm: LibraryViewModel = hiltViewModel()
    val uiState by libraryVm.uiState.collectAsStateWithLifecycle()
    val tracks by produceState<List<Track>>(emptyList(), uiState.tracks, folderPath) {
        value = withContext(Dispatchers.Default) {
            uiState.tracks
                .filterNot(YtmLibrary::isStreamed)
                .filter { it.relativePath.trimEnd('/').ifBlank { INTERNAL_STORAGE_KEY } == folderPath }
                .sortedBy { it.title.lowercase() }
        }
    }
    val nowPlaying by playerViewModel.uiState
        .map { playerViewModel.songIdOf(it.currentTrack) to it.isPlaying }
        .distinctUntilChanged()
        .collectAsStateWithLifecycle(initialValue = playerViewModel.uiState.value.let { playerViewModel.songIdOf(it.currentTrack) to it.isPlaying })
    val u = designUnit()
    val ink = rememberListInk()
    val isEnglish = LocalIsEnglish.current
    val shortName = folderPath.substringAfterLast('/').ifBlank { folderPath }
    val displayName = if (folderPath == INTERNAL_STORAGE_KEY) t("Stockage interne", "Internal Storage") else shortName
    val displayPath = if (folderPath == INTERNAL_STORAGE_KEY) t("Stockage interne", "Internal Storage") else folderPath

    MediaContextHost(navController, playerViewModel) { menu ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = u * 180f, bottom = LocalPlayerPillHeight.current + 16.dp, start = u * 40f, end = u * 40f),
        ) {
            item(key = "folder_head") {
                Column(Modifier.padding(bottom = u * 20f)) {
                    Text(
                        text = displayName,
                        color = ink.title,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(60f)),
                    )
                    Text(
                        text = "${formatTrackCount(tracks.size, isEnglish)} · $displayPath",
                        color = ink.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(33f), lineHeight = designSp(41f)),
                    )
                    Spacer(Modifier.height(u * 20f))
                    if (tracks.isNotEmpty()) {
                        ActionBar(
                            online = false,
                            onSource = {},
                            source = false,
                            playback = true,
                            onShuffle = { playerViewModel.playShuffled(tracks) },
                            onPlay = { playerViewModel.playQueue(tracks, 0) },
                        )
                    }
                }
            }
            itemsIndexed(tracks, key = { _, t -> t.id }) { index, track ->
                TrackListItem(
                    track = track,
                    isPlayingTrack = nowPlaying.first == track.id,
                    onClick = { playerViewModel.playQueue(tracks, index) },
                    onLongClick = { menu.show(track) },
                )
            }
        }
    }
}
