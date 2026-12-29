package com.ikko.aura.ui.screens.ytm

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import androidx.navigation.NavHostController
import com.ikko.aura.data.model.Track
import com.ikko.aura.i18n.t
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.source.ytm.YtmAlbumRef
import com.ikko.aura.ui.components.collectOnceArrived
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.AuraButton
import com.ikko.aura.ui.components.ButtonTone
import com.ikko.aura.ui.components.GradientScreenScaffold
import com.ikko.aura.ui.components.MediaContextHost
import com.ikko.aura.ui.components.TrackListItem
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.ui.theme.AuraShapes
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.ui.screens.album.AlbumPageContent
import com.ikko.aura.ui.screens.album.StreamedAlbumControls
import com.ikko.aura.ui.screens.artist.ArtistPageContent
import com.ikko.aura.viewmodel.RemoteAlbumViewModel
import com.ikko.aura.viewmodel.RemoteArtistViewModel
import com.ikko.aura.viewmodel.YtmAlbumViewModel
import com.ikko.aura.viewmodel.YtmArtistViewModel

/** An album of YouTube Music, drawn by the very page a local album uses. */
@Composable
fun YtmAlbumScreen(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    viewModel: YtmAlbumViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectOnceArrived(showsPlaceholders = true) { !it.loading }
    val uiState by viewModel.uiState.collectOnceArrived(showsPlaceholders = true) { !it.loading }
    val page by viewModel.page.collectOnceArrived(showsPlaceholders = true) { it != null && it.tags.settled }
    // With the songs of its side, never before them.
    val online by viewModel.onlineFlow.collectOnceArrived { !uiState.loading }
    val hasLocal by viewModel.hasLocal.collectOnceArrived { !uiState.loading }
    val decided by viewModel.decided.collectOnceArrived { it }
    // The last downloaded song going (the download removed from the check's menu) leaves nothing on the device to list: the page
    // goes to the whole album, where the plus is to download it again.
    val hadLocal = androidx.compose.runtime.remember { booleanArrayOf(hasLocal) }
    androidx.compose.runtime.LaunchedEffect(hasLocal) {
        if (hadLocal[0] && !hasLocal && !online) viewModel.setOnline(true)
        hadLocal[0] = hasLocal
    }
    val kept by playerViewModel.keptStreamedIds.collectAsStateWithLifecycle()
    val downloadsState = playerViewModel.downloadStates.collectAsStateWithLifecycle()
    val hero = com.ikko.aura.ui.components.LocalHero.current
    // The cover the trip carried: kept for the life of the page, so when the source's own picture arrives it does not replace
    // the one on show (that swap was a blink of the cover as the page opened).
    // Kept with the page: come back to from another one, it has the same cover and the same colours.
    val tripCover = androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf<android.net.Uri?>(if (hero.phase == com.ikko.aura.ui.components.HeroPhase.Opening) hero.uri else null) }.value
    val tripCoverKey = androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf<String?>(if (hero.phase == com.ikko.aura.ui.components.HeroPhase.Opening) hero.cacheKey else null) }.value
    androidx.compose.runtime.LaunchedEffect(state.elsewhere) {
        val ref = state.elsewhere ?: return@LaunchedEffect
        navController.popBackStack()
        navController.navigate(com.ikko.aura.navigation.streamedAlbumRoute(ref, online = true))
    }

    when {
        state.failed -> GradientScreenScaffold {
            Failed(
                if (state.notFound) t("« ${state.title} » n'est pas sur YouTube Music", "“${state.title}” isn’t on YouTube Music") else null,
                onRetry = viewModel::load,
            )
        }
        else -> {
            val effectiveUiState = if (uiState.loading && uiState.title.isBlank()) {
                com.ikko.aura.viewmodel.AlbumUiState(
                    title = hero.pageTitle ?: hero.srcTitle?.text.orEmpty(),
                    artist = hero.pageArtist.orEmpty(),
                    coverUri = hero.uri,
                    loading = true,
                )
            } else {
                uiState.copy(coverUri = tripCover ?: uiState.coverUri)
            }
            // What the app knows of its style and year is under the title from the first frame, before the songs are in.
            val openingTags = remember(effectiveUiState.title, effectiveUiState.artist) { viewModel.openedAs(effectiveUiState.title, effectiveUiState.artist) }
            val pageTheme = com.ikko.aura.ui.components.rememberStreamedPageTheme(tripCover, tripCoverKey, page?.theme)
            // Not before the page's read of what is on the device is in (a few frames, inside the trip): it opens on the right buttons, the
            // check or the switch, and does not turn one into the other as it opens.
            // Opening in a window, it is made meanwhile, and shown then.
            val effectivePage = if (!com.ikko.aura.ui.components.madeAhead(decided)) null else pageTheme?.let { com.ikko.aura.viewmodel.AlbumPage(it, page?.tags ?: openingTags) }

            val tracks = effectiveUiState.tracks
            AlbumPageContent(
                uiState = effectiveUiState,
                page = effectivePage,
                navController = navController,
                playerViewModel = playerViewModel,
                onFavorite = viewModel::toggleFavorite,
                streamed = StreamedAlbumControls(
                    kept = tracks.isNotEmpty() && tracks.all { it.id in kept },
                    onKeep = {
                        playerViewModel.keepStreamed(tracks)
                    },
                    downloadsState = downloadsState,
                    onDownloadAlbum = { playerViewModel.downloadStreamed(tracks) },
                    onDownload = playerViewModel::downloadStreamed,
                    onDownloadFlac = playerViewModel::downloadFlac,
                    onRetryFlac = playerViewModel::retryFlac,
                    prepare = { playerViewModel.rememberForUse(tracks) },
                    // Opened from the library, the page lists what is on the device: the whole album is one step away.
                    // The source switch changes the songs of this page, in place: it is the same page, with the same header.
                    onShowFullAlbum = if (online) null else { { viewModel.setOnline(true) } },
                    onShowLocal = if (online) { { viewModel.setOnline(false) } } else null,
                    localAvailable = hasLocal,
                    decided = decided,
                ),
            )
        }
    }
}

/** An artist of YouTube Music, drawn by the very page a local artist uses. */
@Composable
fun YtmArtistScreen(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    preferLocal: Boolean = false,
    viewModel: YtmArtistViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectOnceArrived(showsPlaceholders = true) { !it.loading }
    val uiState by viewModel.uiState.collectOnceArrived(showsPlaceholders = true) { !state.loading }
    // One call for the page while it loads and once it has loaded, so the page is the same one throughout: it is there at
    // once (its parts grey), and the cover has a place to land on without waiting for the source.
    // Nothing found, or no answer: said under the head of the page, which keeps its photo. The whole page used to go for a line of text.
    val note: (@Composable () -> Unit)? = when {
        state.failed -> ({ Failed(onRetry = viewModel::load) })
        !state.loading && state.tracks.isEmpty() && state.albums.isEmpty() -> ({ Centered(t("Rien trouvé pour ${state.name}", "Nothing found for ${state.name}")) })
        else -> null
    }
    ArtistPageContent(uiState, navController, playerViewModel, loading = state.loading, online = true, preferLocal = preferLocal, heroKey = "artist:${uiState.name}", note = note)
}

/** An album of an added source, drawn by the very page a local album uses. */
@Composable
fun RemoteAlbumScreen(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    viewModel: RemoteAlbumViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectOnceArrived(showsPlaceholders = true) { !it.loading }
    val uiState by viewModel.uiState.collectOnceArrived(showsPlaceholders = true) { !it.loading }
    val page by viewModel.page.collectOnceArrived(showsPlaceholders = true) { it != null && it.tags.settled }
    // With the songs of its side, never before them.
    val online by viewModel.onlineFlow.collectOnceArrived { !uiState.loading }
    val hasLocal by viewModel.hasLocal.collectOnceArrived { !uiState.loading }
    val decided by viewModel.decided.collectOnceArrived { it }
    // The last downloaded song going (the download removed from the check's menu) leaves nothing on the device to list: the page
    // goes to the whole album, where the plus is to download it again.
    val hadLocal = androidx.compose.runtime.remember { booleanArrayOf(hasLocal) }
    androidx.compose.runtime.LaunchedEffect(hasLocal) {
        if (hadLocal[0] && !hasLocal && !online) viewModel.setOnline(true)
        hadLocal[0] = hasLocal
    }
    val kept by playerViewModel.keptStreamedIds.collectAsStateWithLifecycle()
    val downloadsState = playerViewModel.downloadStates.collectAsStateWithLifecycle()
    val hero = com.ikko.aura.ui.components.LocalHero.current
    // The cover the trip carried: kept for the life of the page, so when the source's own picture arrives it does not replace
    // the one on show (that swap was a blink of the cover as the page opened).
    // Kept with the page: come back to from another one, it has the same cover and the same colours.
    val tripCover = androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf<android.net.Uri?>(if (hero.phase == com.ikko.aura.ui.components.HeroPhase.Opening) hero.uri else null) }.value
    val tripCoverKey = androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf<String?>(if (hero.phase == com.ikko.aura.ui.components.HeroPhase.Opening) hero.cacheKey else null) }.value

    when {
        state.failed -> GradientScreenScaffold { Failed(onRetry = viewModel::load) }
        else -> {
            val effectiveUiState = if (uiState.loading && uiState.title.isBlank()) {
                com.ikko.aura.viewmodel.AlbumUiState(
                    title = hero.pageTitle ?: hero.srcTitle?.text.orEmpty(),
                    artist = hero.pageArtist.orEmpty(),
                    coverUri = hero.uri,
                    loading = true,
                )
            } else {
                uiState.copy(coverUri = tripCover ?: uiState.coverUri)
            }
            // What the app knows of its style and year is under the title from the first frame, before the songs are in.
            val openingTags = remember(effectiveUiState.title, effectiveUiState.artist) { viewModel.openedAs(effectiveUiState.title, effectiveUiState.artist) }
            val pageTheme = com.ikko.aura.ui.components.rememberStreamedPageTheme(tripCover, tripCoverKey, page?.theme)
            // Not before the page's read of what is on the device is in (a few frames, inside the trip): it opens on the right buttons, the
            // check or the switch, and does not turn one into the other as it opens.
            // Opening in a window, it is made meanwhile, and shown then.
            val effectivePage = if (!com.ikko.aura.ui.components.madeAhead(decided)) null else pageTheme?.let { com.ikko.aura.viewmodel.AlbumPage(it, page?.tags ?: openingTags) }

            val tracks = effectiveUiState.tracks
            AlbumPageContent(
                uiState = effectiveUiState,
                page = effectivePage,
                navController = navController,
                playerViewModel = playerViewModel,
                onFavorite = viewModel::toggleFavorite,
                streamed = StreamedAlbumControls(
                    kept = tracks.isNotEmpty() && tracks.all { it.id in kept },
                    onKeep = {
                        playerViewModel.keepStreamed(tracks)
                    },
                    downloadsState = downloadsState,
                    onDownloadAlbum = { playerViewModel.downloadStreamed(tracks) },
                    onDownload = playerViewModel::downloadStreamed,
                    onDownloadFlac = playerViewModel::downloadFlac,
                    onRetryFlac = playerViewModel::retryFlac,
                    prepare = { playerViewModel.rememberForUse(tracks) },
                    // Opened from the library, the page lists what is on the device: the whole album is one step away.
                    // The source switch changes the songs of this page, in place: it is the same page, with the same header.
                    onShowFullAlbum = if (online) null else { { viewModel.setOnline(true) } },
                    onShowLocal = if (online) { { viewModel.setOnline(false) } } else null,
                    localAvailable = hasLocal,
                    decided = decided,
                ),
            )
        }
    }
}

/** An artist of an added source, drawn by the very page a local artist uses. */
@Composable
fun RemoteArtistScreen(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    viewModel: RemoteArtistViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectOnceArrived(showsPlaceholders = true) { !it.loading }
    val uiState by viewModel.uiState.collectOnceArrived(showsPlaceholders = true) { !state.loading }
    // One call for the page while it loads and once it has loaded, so the page is the same one throughout: it is there at
    // once (its parts grey), and the cover has a place to land on without waiting for the source.
    // Nothing found, or no answer: said under the head of the page, which keeps its photo. The whole page used to go for a line of text.
    val note: (@Composable () -> Unit)? = when {
        state.failed -> ({ Failed(onRetry = viewModel::load) })
        !state.loading && state.tracks.isEmpty() && state.albums.isEmpty() -> ({ Centered(t("Rien trouvé pour ${state.name}", "Nothing found for ${state.name}")) })
        else -> null
    }
    ArtistPageContent(uiState, navController, playerViewModel, loading = state.loading, online = true, heroKey = "artist:${uiState.name}", note = note)
}

@Composable
private fun Centered(text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = AuraColors.TextSecondary)
    }
}

private const val NEXT_TRY_MS = 12_000L

@Composable
private fun Failed(text: String? = null, onRetry: () -> Unit) {
    val door = com.ikko.aura.source.ytm.YtmClient.door
    val isSilent = text == null
    var pauseMs by remember { androidx.compose.runtime.mutableLongStateOf(if (isSilent) door.blockedForMs().coerceAtMost(NEXT_TRY_MS) else 0L) }
    if (pauseMs > 0L) {
        // YouTube asked to be left alone: the page asks once in a while, alone, and opens as soon as it is answered (see YtmDoor).
        androidx.compose.runtime.LaunchedEffect(Unit) {
            while (pauseMs > 0L && door.blockedForMs() > 0L) {
                kotlinx.coroutines.delay(1_000L)
                pauseMs -= 1_000L
            }
            onRetry()
        }
        val seconds = (pauseMs + 999L) / 1_000L
        Box(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(t("YouTube limite les demandes pour l'instant", "YouTube is rate-limiting requests right now"), style = MaterialTheme.typography.bodyLarge, color = AuraColors.TextSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text(t("Nouvel essai dans $seconds s", "Retrying in ${seconds}s"), style = MaterialTheme.typography.bodyMedium, color = AuraColors.TextSecondary)
            }
        }
        return
    }
    val message = text ?: t("La source ne répond pas pour le moment", "Source isn’t responding right now")
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(message, style = MaterialTheme.typography.bodyLarge, color = AuraColors.TextSecondary)
            Spacer(Modifier.height(12.dp))
            com.ikko.aura.ui.components.SheetPill(t("Réessayer", "Try Again"), onRetry)
        }
    }
}
