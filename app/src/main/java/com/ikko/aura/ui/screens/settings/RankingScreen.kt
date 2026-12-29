package com.ikko.aura.ui.screens.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.data.model.Track
import com.ikko.aura.i18n.t
import com.ikko.aura.reco.TrackCredits
import com.ikko.aura.ui.components.GradientScreenScaffold
import com.ikko.aura.ui.components.MediaContextHost
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.components.heroRise
import com.ikko.aura.ui.components.rememberPlayerAccent
import com.ikko.aura.ui.screens.library.LibraryListRow
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.viewmodel.PlayerViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * What an artist's page hands to the ranking page it opens: the songs in their order, and the line under each (its album, a
 * single's kind, its year). Held in memory for the one page that follows; a page reached without it (the app was restarted
 * on it) simply closes.
 */
object ArtistRanking {
    @Volatile var tracks: List<Track> = emptyList()
    @Volatile var subtitles: Map<String, String> = emptyMap()
    @Volatile var artist: String = ""
}

/**
 * The line under a song of an artist's ranking, on the artist's page and on the ranking's own. [base]: the album as the sources name it (a single says so)
 * and its year; before it, who else is on the song: its guests on the artist's own, its main artist on someone else's.
 */
internal fun rankingLine(track: Track, base: String, credits: List<String>?, artist: String): String = when {
    // Still waiting for its album: the row waits whole.
    base.isEmpty() -> base
    // No album found: the artist line, guests included.
    base == track.artist -> TrackCredits.libraryLine(track.title, track.artist, credits)
    else -> TrackCredits.artistLead(track.title, track.artist, credits, artist)?.let { "$it · $base" } ?: base
}

/** "Classement des titres": every song of the artist the page ranks, as the library's songs are drawn. */
@Composable
fun RankingScreen(navController: NavHostController, playerViewModel: PlayerViewModel) {
    // Once each: the rows are keyed on the song's id, and a song listed twice crashed the page as it was scrolled to.
    val tracks = remember { ArtistRanking.tracks.distinctBy { it.id } }
    val markSpace = remember(tracks) { com.ikko.aura.ui.components.hasSongMarks(tracks) }
    val subtitles = remember { ArtistRanking.subtitles }
    val artist = remember { ArtistRanking.artist }
    val likedIds = playerViewModel.favoriteTrackIds.collectAsStateWithLifecycle()
    if (tracks.isEmpty()) {
        LaunchedEffect(Unit) { navController.popBackStack() }
        return
    }
    val u = designUnit()
    val pageKey = rememberSettingsPageKey()
    val accent = rememberPlayerAccent()
    val nowPlayingState = remember(playerViewModel) {
        playerViewModel.uiState.map { playerViewModel.songIdOf(it.currentTrack) to it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = playerViewModel.uiState.value.let { playerViewModel.songIdOf(it.currentTrack) to it.isPlaying })
    val nowPlayingProvider: () -> Pair<String?, Boolean> = remember(nowPlayingState) { { nowPlayingState.value } }

    GradientScreenScaffold(applyStatusBarInset = false) {
        MediaContextHost(navController = navController, playerViewModel = playerViewModel) { menu ->
            Box(Modifier.fillMaxSize()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().settingsPageBody(),
                    contentPadding = PaddingValues(bottom = LocalPlayerPillHeight.current + u * 60f),
                    flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
                ) {
                    item(key = "ranking_header", contentType = "header") {
                        SettingsHeader(t("Classement des titres", "Top Songs")) {}
                    }
                    itemsIndexed(tracks, key = { _, it -> it.id }, contentType = { _, _ -> "track" }) { index, track ->
                        Box(
                            Modifier
                                .heroRipple(pageKey = pageKey)
                                .heroRise(index, rows = true)
                                .padding(horizontal = u * 40f),
                        ) {
                            val isPlayingTrack by remember(track.id) { androidx.compose.runtime.derivedStateOf { nowPlayingProvider().first == track.id } }
                            val isPlayingAudio by remember(track.id) {
                                androidx.compose.runtime.derivedStateOf {
                                    val np = nowPlayingProvider()
                                    np.first == track.id && np.second
                                }
                            }
                            val credits = com.ikko.aura.ui.components.rememberCredits(track)
                            val isFav by remember(track.id) { androidx.compose.runtime.derivedStateOf { track.id in likedIds.value } }
                            LibraryListRow(
                                coverUri = track.artworkUri, coverKey = track.albumId.toString(), coverDescription = track.album,
                                title = remember(track.title) { TrackCredits.cleanTitle(track.title) },
                                subtitle = remember(track.id, credits) { rankingLine(track, subtitles[track.id].orEmpty(), credits, artist) },
                                trailingText = remember(track.durationMs) { com.ikko.aura.ui.components.songLength(track.durationMs) }, trackId = track.id, markSpace = markSpace,
                                playing = isPlayingTrack, isPlayingAudio = isPlayingAudio, accent = accent, compact = false,
                                favorite = isFav, scaled = true,
                                onClick = { playerViewModel.playQueue(tracks, index) },
                                onLongClick = { menu.show(track) },
                            )
                        }
                    }
                }
            }
        }
    }
}
