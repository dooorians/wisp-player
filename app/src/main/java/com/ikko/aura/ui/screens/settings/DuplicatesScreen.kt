package com.ikko.aura.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.ikko.aura.i18n.t
import com.ikko.aura.i18n.tCount
import com.ikko.aura.reco.TrackIdentity
import com.ikko.aura.source.ytm.YtmLibrary
import com.ikko.aura.ui.components.MediaContextHost
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.rememberListInk
import com.ikko.aura.viewmodel.LibraryViewModel
import com.ikko.aura.viewmodel.PlayerViewModel
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class DuplicateGroup(
    val key: String,
    val title: String,
    val artist: String,
    val tracks: List<Track>,
)

@Composable
fun DuplicatesScreen(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    onBack: () -> Unit,
) {
    val haptics = com.ikko.aura.ui.components.rememberHaptics()
    val libraryVm: LibraryViewModel = hiltViewModel()
    val uiState by libraryVm.uiState.collectAsStateWithLifecycle()
    val groups by produceState<List<DuplicateGroup>>(emptyList(), uiState.tracks) {
        value = withContext(Dispatchers.Default) {
            val locals = uiState.tracks.filterNot(YtmLibrary::isStreamed)
            locals.groupBy { TrackIdentity.key(it.title, it.artist) }
                .values
                .flatMap { bucket ->
                    if (bucket.size < 2) return@flatMap emptyList()
                    val sorted = bucket.sortedByDescending { it.bitrateKbps }
                    val clusters = mutableListOf<MutableList<Track>>()
                    for (t in sorted) {
                        val target = clusters.firstOrNull { c -> abs(c.first().durationMs - t.durationMs) <= 4_000L }
                        if (target != null) target += t else clusters += mutableListOf(t)
                    }
                    clusters.filter { it.size >= 2 }.map { list ->
                        val head = list.first()
                        DuplicateGroup(
                            key = "${TrackIdentity.key(head.title, head.artist)}:${head.durationMs / 4000L}",
                            title = head.title,
                            artist = head.artist,
                            tracks = list,
                        )
                    }
                }
                .sortedByDescending { it.tracks.size }
        }
    }
    val u = designUnit()
    val ink = rememberListInk()
    val isEnglish = LocalIsEnglish.current

    MediaContextHost(navController, playerViewModel, onLibraryChanged = libraryVm::rescan) { menu ->
        SettingsPageScaffold(
            title = t("Doublons", "Duplicates"),
            subtitle = if (groups.isEmpty()) t("Aucun doublon détecté", "No duplicates found") else tCount(groups.size, "${groups.size} groupe trouvé", "${groups.size} groupes trouvés", "1 group found", "${groups.size} groups found"),
            onBack = onBack,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = u * 40f, vertical = u * 16f),
                verticalArrangement = Arrangement.spacedBy(u * 18f),
            ) {
                if (groups.isEmpty()) {
                    Text(
                        text = t("Aucun fichier en double.", "No duplicate files."),
                        color = ink.secondary,
                        style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(36f)),
                        modifier = Modifier.padding(top = 24.dp),
                    )
                }
                groups.forEach { group ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "${group.title} — ${group.artist}",
                            color = ink.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(36f)),
                        )
                        group.tracks.forEach { track ->
                            val sizeMb = if (track.fileSizeBytes > 0L) {
                                if (isEnglish) String.format(Locale.US, "%.1f MB", track.fileSizeBytes / (1024.0 * 1024.0))
                                else String.format(Locale.FRANCE, "%.1f Mo", track.fileSizeBytes / (1024.0 * 1024.0))
                            } else ""
                            val info = listOfNotNull(
                                track.format.name.takeIf { it != "UNKNOWN" },
                                (if (isEnglish) "${track.bitrateKbps} kbps" else "${track.bitrateKbps} kb/s").takeIf { track.bitrateKbps > 0 },
                                sizeMb.takeIf { it.isNotEmpty() },
                            ).joinToString(" · ")
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(Modifier.weight(1f).clickable { playerViewModel.playQueue(group.tracks, group.tracks.indexOf(track)) }) {
                                    Text(
                                        text = info.ifBlank { t("Fichier audio", "Audio file") },
                                        color = ink.title.copy(alpha = 0.9f),
                                        style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(32f)),
                                    )
                                    Text(
                                        text = track.relativePath.trimEnd('/').ifBlank { t("Stockage interne", "Internal storage") },
                                        color = ink.secondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(28f)),
                                    )
                                }
                                Text(
                                    text = t("Suppr.", "Delete"),
                                    color = Color(0xFFFF6B6B),
                                    style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(30f)),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(Color(0x33FF6B6B))
                                        .clickable { haptics.perform(com.ikko.aura.ui.components.Haptic.Tap); menu.delete(listOf(track)) }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
