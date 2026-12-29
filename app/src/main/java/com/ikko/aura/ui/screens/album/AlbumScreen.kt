package com.ikko.aura.ui.screens.album

import com.ikko.aura.ui.components.windowPicture
import com.ikko.aura.ui.components.windowTitle
import com.ikko.aura.ui.components.slideTo
import com.ikko.aura.ui.screens.artist.warmsArtistPage
import com.ikko.aura.ui.components.GlassSheet
import com.ikko.aura.ui.components.Sheet
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.sheetStyle
import com.ikko.aura.ui.components.SheetCard
import com.ikko.aura.ui.components.SheetChoice
import com.ikko.aura.ui.components.SheetRule
import com.ikko.aura.ui.components.heroPageOut
import com.ikko.aura.ui.components.heroRise
import com.ikko.aura.ui.components.arrivesAfterLoading
import com.ikko.aura.ui.components.heroAnchor
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.components.coverArrival
import com.ikko.aura.ui.components.heroTarget
import com.ikko.aura.ui.components.suppressEdgeBackRipple
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.ikko.aura.ui.components.rememberPlayerAccent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import com.ikko.aura.source.ytm.DownloadEntry
import com.ikko.aura.source.ytm.DownloadState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.Immutable
import com.ikko.aura.ui.components.AuraMenu
import com.ikko.aura.viewmodel.AlbumPage
import kotlinx.coroutines.launch
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.data.model.AudioFormat
import com.ikko.aura.data.model.Track
import com.ikko.aura.i18n.AppLocale
import com.ikko.aura.i18n.LocalIsEnglish
import com.ikko.aura.i18n.formatTrackCount
import com.ikko.aura.i18n.t
import com.ikko.aura.i18n.tCount
import com.ikko.aura.i18n.tr
import com.ikko.aura.navigation.streamedArtistRoute
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.ui.components.ImageRowSize
import com.ikko.aura.ui.components.NumberRowSize
import com.ikko.aura.ui.components.TextScale
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.HiResMark
import com.ikko.aura.ui.components.FillableIcon
import com.ikko.aura.ui.components.AuraButton
import com.ikko.aura.ui.components.AuraIconButton
import com.ikko.aura.ui.components.ButtonTone
import com.ikko.aura.ui.components.GradientScreenScaffold
import com.ikko.aura.ui.components.MediaContextHost
import androidx.compose.animation.togetherWith
import com.ikko.aura.ui.components.glassMenuAnchor
import com.ikko.aura.ui.components.pressScale
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.ui.theme.AuraShapes
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.LocalPageTheme
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.viewmodel.AlbumUiState
import com.ikko.aura.viewmodel.FileTags
import com.ikko.aura.viewmodel.AlbumViewModel
import com.ikko.aura.viewmodel.PlayerViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map

internal val PAGE_PADDING = 16.dp
internal val ART_SIZE = 89.dp
internal val ART_SHAPE = AuraShapes.AlbumCoverDetail

private val ROW_RADIUS = 16.dp

/** How far the playing row's highlight reaches past the page's margin on each side. */
private val HIGHLIGHT_OUTSET = 8.dp

@Composable
fun AlbumScreen(
    albumId: String,
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    albumViewModel: AlbumViewModel = hiltViewModel(),
) {
    val uiState by albumViewModel.uiState.collectAsStateWithLifecycle()
    val page by albumViewModel.page.collectAsStateWithLifecycle()
    AlbumPageContent(
        uiState = uiState,
        page = page,
        navController = navController,
        playerViewModel = playerViewModel,
        onFavorite = albumViewModel::toggleFavorite,
    )
}

/** What a streamed album adds to the page: a way to keep it in the library, and to make its songs known first. */
@Immutable
class StreamedAlbumControls(
    val kept: Boolean,
    /** Puts the album in the library. */
    val onKeep: () -> Unit,
    /**
     * Each song's download, by id, as a state that is read where it is shown: a running download publishes its progress five times a second,
     * and handed over as a value it rebuilt this object, so the whole page (header, every row) recomposed with each one.
     */
    private val downloadsState: androidx.compose.runtime.State<Map<String, DownloadEntry>>,
    val onDownloadAlbum: () -> Unit,
    /** Ces titres, en qualité ordinaire. */
    val onDownload: (List<Track>) -> Unit,
    /** Pour chaque titre (le second), le FLAC trouvé ailleurs (le premier) : il devient son fichier. */
    val onDownloadFlac: (List<Pair<Track, Track>>) -> Unit = {},
    /** Les FLAC de ces titres qui n'ont pas abouti, encore une fois. */
    val onRetryFlac: (List<Track>) -> Unit = {},
    /** Run before the songs are handed to something that only knows their ids (the add-to-playlist dialog). */
    val prepare: suspend () -> Unit,
    /** To the page of the whole album, when this one lists only what is on the device. */
    val onShowFullAlbum: (() -> Unit)? = null,
    /** To the page of what is on the device, when this one lists the whole album. */
    val onShowLocal: (() -> Unit)? = null,
    /** Whether anything of the album is on the device: the "Local" side of the source switch has nothing to show otherwise. */
    val localAvailable: Boolean = true,
    /** Whether the initial read of what is downloaded on device has completed (prevents SourceSwitch -> Check morph on open). */
    val decided: Boolean = true,
) {
    val downloads: Map<String, DownloadEntry> get() = downloadsState.value
}

/**
 * The album page itself, for any album: a local one from [AlbumScreen], a YouTube Music one from its own screen. One
 * layout, so the two cannot drift apart.
 */
@Composable
fun AlbumPageContent(
    uiState: AlbumUiState,
    page: AlbumPage?,
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    onFavorite: () -> Unit,
    streamed: StreamedAlbumControls? = null,
) {
    var showAddToPlaylist by remember { mutableStateOf(false) }
    val moreMenuState = com.ikko.aura.ui.components.rememberGlassMenuState()
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    com.ikko.aura.ui.components.TrackScrollPace { listState.isScrollInProgress }
    com.ikko.aura.ui.components.TellsWindowHead(listState)

    // The page of the whole album, from a page that lists only what is on the device: the library's own, or a source's.
    val links: com.ikko.aura.viewmodel.AlbumLinksViewModel = androidx.hilt.navigation.compose.hiltViewModel()
    val context = androidx.compose.ui.platform.LocalContext.current
    val customAlbumId = remember(uiState.tracks) { uiState.tracks.firstOrNull()?.albumId ?: -1L }
    val covers by com.ikko.aura.data.AlbumCovers.chosen.collectAsStateWithLifecycle()
    val customArtwork = remember(covers, uiState.tracks) { com.ikko.aura.data.AlbumCovers.of(uiState.tracks, covers) }
    var showFlacSearch by remember { mutableStateOf(false) }
    // Demandée depuis « Local » : seuls les titres de ce côté-là se cherchent en FLAC. Depuis « En ligne », c'est tout l'album.
    var flacLocalOnly by remember { mutableStateOf(false) }
    val albumPhotoPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            // Copied, as from the window "Modifier": the picture stays when the original goes, and is told apart from the one it replaces.
            val copy = com.ikko.aura.data.CoverQualityFinder.copyPickedImage(context, uri)
            if (copy == null) com.ikko.aura.ui.components.Notice.say(tr("Image illisible", "Couldn’t read image"))
            else playerViewModel.saveAlbumMetadataOverride(customAlbumId, uiState.tracks, null, null, null, copy)
        }
    }
    // An album of the library switches source in place: the page stays, its songs become the whole album's (fetched here), and back.
    var showOnline by remember { mutableStateOf(false) }
    var onlineTracks by remember { mutableStateOf<List<Track>?>(null) }
    val localInput = uiState
    val uiState = if (streamed == null && showOnline) onlineTracks?.let { localInput.copy(tracks = it) } ?: localInput else localInput
    // Tout l'album est sur l'appareil : il n'a plus deux côtés, même si des FLAC restent à prendre (voir le menu de la coche).
    // Derived, so a download's progress (read inside) does not recompose the whole page: only a flip of this does.
    // Il se lit sur les titres affichés et sur ce qui est arrivé avec eux, jamais sur le côté que l'on vient de toucher : la page montrait la
    // coche le temps que l'album en ligne arrive.
    val fullyDownloaded by remember(streamed != null, uiState.loading, uiState.tracks, uiState.whole) {
        derivedStateOf {
            streamed != null && com.ikko.aura.source.ytm.AlbumOnDevice.showsCheck(uiState.loading, uiState.tracks, uiState.whole, streamed.downloads)
        }
    }
    val downloadsRead by remember(streamed != null) { derivedStateOf { streamed == null || streamed.downloads !== com.ikko.aura.source.ytm.DownloadsNotRead } }
    // Le côté de la page : ce qui est sur l'appareil, ou l'album tel que sa source le donne.
    val online = if (streamed != null) uiState.songsOnline && !fullyDownloaded else showOnline && onlineTracks != null
    val flacFound by playerViewModel.flacFound.collectAsStateWithLifecycle()
    val flacPlayed by playerViewModel.flacPlayed.collectAsStateWithLifecycle()
    // Les titres dont le fichier est un FLAC. Dérivé : l'avancement d'un téléchargement, lu ici, ne recompose pas la page.
    val flacHere by remember(streamed != null, uiState.tracks) {
        derivedStateOf<Set<String>> {
            if (streamed == null) emptySet()
            else uiState.tracks.filter { t -> streamed.downloads[t.id]?.let { it.onDevice && it.flac } == true }.mapTo(HashSet()) { it.id }
        }
    }
    // Ce que chaque ligne lit, et donc ce que son badge dit (voir FlacFinds.rows).
    val displayTracks = remember(uiState.tracks, online, flacPlayed, flacHere) {
        com.ikko.aura.source.hifi.FlacFinds.rows(uiState.tracks, online, flacPlayed, flacHere)
    }
    // Ce que l'on demande pour ces titres-là, quand certains n'ont pas de FLAC (voir FlacPlan).
    var flacChoice by remember { mutableStateOf<List<Track>?>(null) }
    fun download(songs: List<Track>) {
        val controls = streamed ?: return
        val plan = com.ikko.aura.source.ytm.FlacPlan.of(songs, flacFound, controls.downloads)
        when {
            plan.mustAsk -> flacChoice = songs
            plan.flacCount > 0 -> controls.onDownloadFlac(plan.ready)
            songs.size == uiState.tracks.size -> controls.onDownloadAlbum()
            else -> controls.onDownload(songs)
        }
    }
    // Ce qui a été demandé pendant que la page est là : quand tout a fini, elle dit les fichiers qui ne sont pas arrivés, et ce qu'ont eu leurs titres.
    // « Local » ne montre que ce qui est sur l'appareil : chaque titre y garde le numéro qu'il a sur l'album.
    val numbers = remember(uiState.tracks) { com.ikko.aura.source.ytm.AlbumTitles.numbersOf(uiState.tracks.map { if (com.ikko.aura.source.ytm.YtmLibrary.isStreamed(it)) it.trackNumber else 0 }) }
    val wideNumbers = remember(numbers) { numbers.any { it >= 100 } }
    var asked by remember { mutableStateOf<Map<String, Asked>>(emptyMap()) }
    var outcome by remember { mutableStateOf<Pair<String, String>?>(null) }
    val askedNow by remember(streamed != null, uiState.tracks) {
        derivedStateOf<Map<String, Asked>> {
            if (streamed == null) emptyMap()
            else uiState.tracks.mapNotNull { t ->
                streamed.downloads[t.id]?.takeIf { it.state == DownloadState.QUEUED || it.state == DownloadState.DOWNLOADING }
                    ?.let { t.id to Asked(flac = it.asFlac || it.flacFailed, had = it.onDevice) }
            }.toMap()
        }
    }
    LaunchedEffect(askedNow) {
        // La première demande compte : un FLAC refusé, dont le titre est repris en qualité ordinaire, reste un FLAC demandé.
        if (askedNow.isNotEmpty()) { asked = askedNow + asked; return@LaunchedEffect }
        if (asked.isEmpty() || streamed == null) return@LaunchedEffect
        // Le temps que le dernier état soit écrit.
        delay(700)
        val songs = uiState.tracks.filter { it.id in asked }
        fun entry(t: Track) = streamed.downloads[t.id]
        val (flacs, plain) = songs.partition { asked.getValue(it.id).flac }
        val refused = flacs.filter { t -> entry(t)?.let { it.flacFailed || it.asFlac && it.state == DownloadState.FAILED } == true }
        val lost = plain.filter { entry(it)?.state == DownloadState.FAILED }
        val had = refused.filter { asked.getValue(it.id).had }.mapTo(HashSet()) { it.id }
        val replaced = refused.filter { it.id !in had && entry(it)?.onDevice == true }.mapTo(HashSet()) { it.id }
        val arrived = flacs.count { t -> entry(t)?.let { it.onDevice && it.flac } == true }
        asked = emptyMap()
        val words = com.ikko.aura.source.ytm.FlacWords
        outcome = when {
            refused.isNotEmpty() -> tr("FLAC non disponible", "FLAC Unavailable") to listOfNotNull(words.outcome(arrived, refused, had, replaced), lost.takeIf { it.isNotEmpty() }?.let(words::nowhere)).joinToString("\n\n")
            lost.isNotEmpty() -> tr("Téléchargement impossible", "Download Failed") to words.nowhere(lost)
            else -> return@LaunchedEffect
        }
    }
    // The page was opened: a song of it heard from now on puts the album in Home's recents (see RecentlyPlayedTracker.albumsOpened).
    LaunchedEffect(uiState.tracks) { if (uiState.tracks.isNotEmpty()) playerViewModel.albumPageOpened(uiState.tracks) }
    // A page that opened as placeholders: what comes in once it has loaded arrives softly, in the places the placeholders held.
    val beganLoading = remember { uiState.loading }
    val rowsArrival = com.ikko.aura.ui.components.rememberRowsArrival(uiState.loading, minOf(SKELETON_ROWS, displayTracks.size))
    val knownRef = localInput.tracks.firstNotNullOfOrNull { it.remoteAlbumId }
    val fullAlbum: (() -> Unit)? = when {
        streamed != null -> streamed.onShowFullAlbum
        localInput.title.isNotBlank() -> { {
            showOnline = true
            if (onlineTracks == null) scope.launch {
                // The page of the album on the source: known from its songs, or found by its title and its artist.
                val ref = knownRef ?: links.onlineRefOf(localInput.title, localInput.artist)
                val found = ref?.let { runCatching { playerViewModel.streamedAlbumTracks(it) }.getOrDefault(emptyList()) }.orEmpty()
                if (found.isNotEmpty()) onlineTracks = found
                // Revenu sur « Local » entre-temps : plus rien à dire.
                else if (showOnline) {
                    showOnline = false
                    com.ikko.aura.ui.components.Notice.say(tr("Album introuvable en ligne", "Album not found online"))
                }
            }
        } }
        else -> null
    }

    // Narrowed to the two things a row cares about, read inside per-row derivedStateOf so track taps/skips
    // recompose only the two affected rows instead of the whole album page.
    val nowPlayingState = remember(playerViewModel) {
        playerViewModel.uiState.map { playerViewModel.songIdOf(it.currentTrack) to it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = playerViewModel.uiState.value.let { playerViewModel.songIdOf(it.currentTrack) to it.isPlaying },
    )
    val nowPlayingProvider: () -> Pair<String?, Boolean> = remember(nowPlayingState) { { nowPlayingState.value } }

    val likedIdsState = playerViewModel.favoriteTrackIds.collectAsStateWithLifecycle()
    val likedProvider: () -> Set<String> = remember(likedIdsState) { { likedIdsState.value } }
    var showEditAlbumInfo by remember { mutableStateOf(false) }

    // Nothing of the page is drawn until its colours and tags are ready — a few frames, inside the
    // transition that brought us here — so it appears whole instead of assembling itself: buttons
    // changing colour, a caption arriving and pushing the list down, were what read as flicker.
    val current = page
    if (current == null) {
        Box(Modifier.fillMaxSize())
        return
    }
    val theme = current.theme
    val fileTags = current.tags

    // The background behind this page is lit with this album, not with what is playing.
    val localPageThemeState = remember { mutableStateOf<com.ikko.aura.ui.components.AlbumTheme?>(theme) }
    androidx.compose.runtime.SideEffect {
        if (localPageThemeState.value != theme) localPageThemeState.value = theme
    }
    com.ikko.aura.ui.components.TellsWindow(theme)
    com.ikko.aura.ui.components.HoldsPageColours(theme)

    val inkTitle = com.ikko.aura.ui.theme.LocalVibrantInk.current?.title?.copy(alpha = 1f)
    val accent = rememberUpdatedState(if (theme.isAchromatic) theme.accent else inkTitle ?: theme.accent)
    val accentSoft = rememberUpdatedState(theme.accentSoft)

    val density = LocalDensity.current
    val statusBarTop = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
    val hero = com.ikko.aura.ui.components.LocalHero.current

    // Not while the player is open over this page: its own back closes the player, and this one would leave the page too
    // (and play the page's return) from under it.
    val leavePage = {
        // The whole album, opened from the page of what is downloaded of it, has no trip of its own to close: the one
        // that is open belongs to the page under it (closing it here would hide that page for good).
        val under = navController.previousBackStackEntry?.destination?.route.orEmpty()
        val overAlbum = under.startsWith("album/") || under.startsWith("ytm_album/") || under.startsWith("remote_album/")
        navController.currentBackStackEntry.let { hero.leave(it?.id, it?.destination?.route, it?.arguments, unknown = !overAlbum) }
        navController.popBackStack()
    }
    com.ikko.aura.PageBackHandler { leavePage() }
    val checkMenuState = com.ikko.aura.ui.components.rememberGlassMenuState()

    val pageInk = com.ikko.aura.ui.theme.rememberPageVibrantInk(localPageThemeState)
    androidx.compose.runtime.CompositionLocalProvider(LocalPageTheme provides localPageThemeState, com.ikko.aura.ui.theme.LocalVibrantInk provides pageInk) {
    MediaContextHost(navController = navController, playerViewModel = playerViewModel) { menu ->
        GradientScreenScaffold(
            applyStatusBarInset = false,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .suppressEdgeBackRipple(),
            ) {
                val groundArrival = com.ikko.aura.ui.components.rememberHeroGround()
                // The header on the first frame, the rows on the next ones, before any of them shows.
                // Held as State<Int> and read only inside LazyColumn so each staging frame does not recompose the outer Box/AlbumGround.
                val rowsBuiltState = com.ikko.aura.ui.components.rememberRowsBuilt()
                // Keep ActionBar's 4 glass buttons settled while the header scrolls off the top of the screen,
                // avoiding 4 full AGSL glass shader + blur passes per scroll frame (~5-7ms RenderThread Issue).
                val parentGlassSettle = com.ikko.aura.ui.components.backdrop.LocalGlassSettle.current
                val headerGlassSettle = remember { com.ikko.aura.ui.components.backdrop.GlassSettle() }
                LaunchedEffect(listState, parentGlassSettle) {
                    androidx.compose.runtime.snapshotFlow {
                        (parentGlassSettle?.isFrozen == true) ||
                            (listState.firstVisibleItemIndex == 0 && listState.isScrollInProgress)
                    }.collect { headerGlassSettle.heroFrozen = it }
                }
                AlbumGround(ground = theme.deep, listState = listState, arrival = groundArrival)
                run {

                val buttonGlass = com.ikko.aura.ui.components.rememberPageGlass(theme)
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .heroRipple(pageKey = "album:")
                        .heroPageOut(),
                    contentPadding = PaddingValues(bottom = LocalPlayerPillHeight.current + 12.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                    flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
                ) {
                    val rowsBuilt = rowsBuiltState.value
                    item(key = "header", contentType = "header") {
                        androidx.compose.runtime.CompositionLocalProvider(
                            com.ikko.aura.ui.components.backdrop.LocalGlassSettle provides headerGlassSettle,
                            com.ikko.aura.ui.components.LocalWispBackdrop provides buttonGlass,
                        ) {
                        val firstTrack = uiState.tracks.firstOrNull()
                        val streamedArtist = firstTrack != null && com.ikko.aura.source.ytm.YtmLibrary.isStreamed(firstTrack)
                        AlbumHeader(
                            // The artist's page opens the way an album's does: the name travels, the page rises round it.
                            artistTripKey = firstTrack?.let { if (streamedArtist) "artist:${it.artist}" else "artist:${it.artistId}" },
                            artistTripAnyOfKind = streamedArtist,
                            onArtist = {
                                uiState.tracks.firstOrNull()?.let { t ->
                                    navController.navigate(
                                        if (com.ikko.aura.source.ytm.YtmLibrary.isStreamed(t)) t.streamedArtistRoute()
                                        else AuraDestination.ArtistPattern.route(t.artistId.toString()),
                                    )
                                }
                            },
                            uiState = uiState,
                            quality = remember(displayTracks) { com.ikko.aura.source.hifi.FlacFinds.qualityOf(displayTracks) },
                            fileTags = fileTags,
                            customArtworkUri = customArtwork?.let(android.net.Uri::parse),
                            accentSoft = accentSoft,
                            onPlayAll = {
                                if (displayTracks.isNotEmpty()) {
                                    playerViewModel.playQueue(displayTracks, 0, shortcut = com.ikko.aura.data.RecentShortcutKey.ALBUM_OF_TRACK)
                                }
                            },
                            onShuffle = {
                                if (displayTracks.isNotEmpty()) {
                                    playerViewModel.playShuffled(displayTracks, shortcut = com.ikko.aura.data.RecentShortcutKey.ALBUM_OF_TRACK)
                                }
                            },
                            onFavorite = onFavorite,
                            // The source switch: this page lists what is on the device (local) or the whole album (online).
                            // Known from the first frame: a streamed page says which side it opens on (its route), loaded or not. Only a page with no such
                            // information (the placeholder) shows the online side while it loads. The switch used to open on "En ligne" and slide to
                            // "Local" once the album was in.
                            // Nothing of it on the device: there is only the online side, whatever is still being looked for.
                            online = if (streamed != null) streamed.onShowFullAlbum == null || (uiState.loading && !streamed.localAvailable) else if (uiState.loading) true else showOnline,
                            onlineAvailable = fullAlbum != null || (streamed != null && (streamed.onShowFullAlbum == null || uiState.loading)),
                            localAvailable = streamed?.localAvailable ?: true,
                            onSource = { toOnline ->
                                if (uiState.loading) Unit
                                else if (toOnline) fullAlbum?.invoke()
                                else if (streamed == null) showOnline = false
                                else streamed.onShowLocal?.invoke()
                            },
                            hasDownload = streamed != null,
                            streamedPage = streamed != null,
                            // With nothing of the album on the device its buttons are known: they are there with the page, not after its songs.
                            actionBarReady = streamed == null || (streamed.decided && if (uiState.loading) !streamed.localAvailable else downloadsRead),
                            deviceRead = streamed?.decided ?: true,
                            downloadSlot = {
                                if (streamed != null) {
                                    AlbumDownloadButton(uiState.tracks, streamed, onDownload = { if (!uiState.loading) download(uiState.tracks) })
                                }
                            },
                            // An album wholly downloaded (and not mixed with another): the switch gives its place to a check, which opens
                            // what can be done with the download. The online side lists the whole album, so all of it downloaded is
                            // known there; the local side lists only what is on the device, and the page says whether that is all of it.
                            checkSlot = if (fullyDownloaded && streamed != null) { {
                                // Compté d'avance : un menu en train de s'ouvrir ne prend plus de nouvelle ligne.
                                val flacLeft by remember(uiState.tracks, flacFound) {
                                    derivedStateOf { com.ikko.aura.source.ytm.FlacPlan.of(uiState.tracks, flacFound, streamed.downloads).flacCount }
                                }
                                val flacRefused by remember(uiState.tracks, flacFound) {
                                    derivedStateOf { com.ikko.aura.source.ytm.FlacPlan.of(uiState.tracks, flacFound, streamed.downloads).ready.isEmpty() }
                                }
                                Box(Modifier.glassMenuAnchor(checkMenuState)) {
                                    com.ikko.aura.ui.components.CheckButton(onClick = { checkMenuState.open() })
                                    DownloadedMenu(
                                        state = checkMenuState,
                                        flacLeft = flacLeft,
                                        flacRefused = flacRefused,
                                        onFlac = {
                                            val plan = com.ikko.aura.source.ytm.FlacPlan.of(uiState.tracks, flacFound, streamed.downloads)
                                            if (plan.ready.isNotEmpty()) streamed.onDownloadFlac(plan.ready)
                                            if (plan.again.isNotEmpty()) streamed.onRetryFlac(plan.again)
                                        },
                                        onRemoveFiles = { menu.deleteDownloads(uiState.tracks) },
                                        onRemoveFromLibrary = { menu.delete(uiState.tracks, then = { leavePage() }) },
                                    )
                                }
                            } } else null,
                            onMore = { if (!uiState.loading) moreMenuState.open() },
                            moreAnchor = Modifier.glassMenuAnchor(moreMenuState),
                            moreMenu = {
                                val menuActive = moreMenuState.isOpen || moreMenuState.visible
                                val playlistsVm: com.ikko.aura.viewmodel.PlaylistsViewModel? = if (menuActive) {
                                    androidx.hilt.navigation.compose.hiltViewModel()
                                } else null
                                val playlists = playlistsVm?.playlists?.collectAsStateWithLifecycle()?.value.orEmpty()
                                val recentPlaylistIds = playlistsVm?.recentIds?.collectAsStateWithLifecycle()?.value.orEmpty()
                                AlbumMoreMenu(
                                    state = moreMenuState,
                                    isFavorite = uiState.isFavorite,
                                    onFavorite = onFavorite,
                                    onAddToPlaylist = {
                                        if (streamed != null) scope.launch { streamed.prepare(); showAddToPlaylist = true }
                                        else showAddToPlaylist = true
                                    },
                                    playlists = playlists,
                                    recentPlaylistIds = recentPlaylistIds,
                                    onSelectPlaylist = { playlist ->
                                        val vm = playlistsVm ?: return@AlbumMoreMenu
                                        scope.launch {
                                            streamed?.prepare()
                                            vm.addTracks(playlist.id, uiState.tracks.map { it.id })
                                        }
                                    },
                                    onPlayNext = { playerViewModel.playNext(displayTracks) },
                                    streamed = streamed,
                                    tracks = uiState.tracks,
                                    onDeleteFromLibrary = { menu.delete(uiState.tracks) },
                                    onDeleteDownloads = { menu.deleteDownloads(uiState.tracks) },
                                    onShowFullAlbum = fullAlbum,
                                    hasCustomArtwork = !customArtwork.isNullOrBlank(),
                                    onChangeArtwork = { albumPhotoPicker.launch(arrayOf("image/*")) },
                                    onRemoveCustomArtwork = {
                                        playerViewModel.removeAlbumCover(customAlbumId, uiState.tracks)
                                    },
                                    onEditMetadata = { showEditAlbumInfo = true },
                                    onDownloadAlbum = { download(uiState.tracks) },
                                    // Un FLAC trouvé est un FLAC en ligne : c'est de ce côté-là, où l'album est entier, qu'il se cherche et se montre.
                                    onSearchFlac = if (displayTracks.any { !it.isLossless }) { {
                                        flacLocalOnly = !online && !fullyDownloaded
                                        // Des fichiers que l'app n'a pas téléchargés : leurs FLAC se montrent sur la page en ligne, pour ces titres-là seulement.
                                        if (flacLocalOnly && streamed == null) fullAlbum?.invoke()
                                        showFlacSearch = true
                                    } } else null,
                                    flacScope = if (fullyDownloaded || fullAlbum == null && !online) null else if (online) t("Tout l'album", "Full album") else t("Titres locaux", "Local songs"),
                                )
                            },
                        )
                        }
                    }
                    // The placeholders and the rows that take their place are the same items: made anew, the first ones were made twice.
                    val waiting = uiState.loading || rowsArrival.shownAt == 0L
                    items(
                        minOf(rowsBuilt, if (uiState.loading) SKELETON_ROWS else if (waiting) minOf(SKELETON_ROWS, displayTracks.size) else displayTracks.size),
                        key = { index -> if (beganLoading && index < SKELETON_ROWS) "row_$index" else "${uiState.tracks.getOrNull(index)?.id}_$index" },
                        contentType = { "track" },
                    ) { index ->
                        val track = displayTracks.getOrNull(index)
                        // Le titre de l'album, dont [track] est ce qui se lit : ses favoris, son menu et son téléchargement sont les siens.
                        val song = uiState.tracks.getOrNull(index) ?: track
                        Box(
                            Modifier
                                .heroRise(index, rows = true),
                        ) {
                        com.ikko.aura.ui.components.TakesThePlace(rowsArrival, index, placeholder = { if (index < SKELETON_ROWS) AlbumSkeletonRow() }) {
                        if (track == null || song == null) { AlbumSkeletonRow(); return@TakesThePlace }
                        // Lancé sous son nom ou sous celui de son FLAC en ligne, c'est le même titre (voir PlayerViewModel.songIdOf).
                        val names = remember(song.id, track.id) { setOf(song.id, track.id) }
                        val isCurrent by remember(names) { derivedStateOf { nowPlayingProvider().first in names } }
                        val isPlaying by remember(names) { derivedStateOf { nowPlayingProvider().let { it.first in names && it.second } } }
                        val isFav by remember(song.id) { derivedStateOf { song.id in likedProvider() } }
                        AlbumTrackRow(
                            number = numbers.getOrElse(index) { index + 1 },
                            track = track,
                            albumArtist = uiState.artist,
                            isCurrent = isCurrent,
                            // Only the current row shows it: the others keep false, so play/pause does not recompose every row.
                            isPlaying = isPlaying,
                            accent = accent,
                            isFavorite = isFav,
                            onClick = {
                                playerViewModel.playQueue(displayTracks, index, shortcut = com.ikko.aura.data.RecentShortcutKey.ALBUM_OF_TRACK)
                            },
                            onLongClick = { menu.show(song, com.ikko.aura.ui.components.MenuExtras(playedAs = if (track.year > 0) track else track.copy(year = fileTags.year))) },
                            onQueueNext = { playerViewModel.playNext(listOf(track)) },
                            songId = song.id,
                            markSpace = streamed != null,
                            tintedChecks = true,
                            onDownload = if (streamed == null) null else ({ download(listOf(song)) }),
                            wideNumbers = wideNumbers,
                        )
                        }
                        }
                    }
                }

                }
            }
        }

        if (showEditAlbumInfo) {
            com.ikko.aura.ui.components.EditAlbumMetadataDialog(
                albumTitle = uiState.title,
                albumArtist = uiState.artist,
                albumYear = albumYear(uiState.tracks, fileTags),
                albumArtworkUri = uiState.coverUri ?: uiState.tracks.firstOrNull()?.artworkUri,
                albumCacheKey = (customAlbumId.takeIf { it != -1L } ?: uiState.tracks.firstOrNull()?.albumId ?: -1L).toString(),
                onDismiss = { showEditAlbumInfo = false },
                onSave = { newTitle, newArtist, newYear, newCoverUri ->
                    val targetAlbumId = customAlbumId.takeIf { it != -1L } ?: uiState.tracks.firstOrNull()?.albumId ?: -1L
                    playerViewModel.saveAlbumMetadataOverride(
                        albumId = targetAlbumId,
                        tracks = uiState.tracks,
                        albumTitle = newTitle,
                        albumArtist = newArtist,
                        year = newYear,
                        customArtworkUri = newCoverUri,
                    )
                    showEditAlbumInfo = false
                    com.ikko.aura.ui.components.Notice.say(tr("Modifications enregistrées", "Changes saved"))
                },
                onReset = {
                    val targetAlbumId = customAlbumId.takeIf { it != -1L } ?: uiState.tracks.firstOrNull()?.albumId ?: -1L
                    playerViewModel.clearAlbumMetadataOverride(targetAlbumId, uiState.tracks)
                    showEditAlbumInfo = false
                    com.ikko.aura.ui.components.Notice.say(tr("Infos rétablies", "Info restored"))
                },
            )
        }
        if (showAddToPlaylist) {
            val playlistsVm: com.ikko.aura.viewmodel.PlaylistsViewModel = androidx.hilt.navigation.compose.hiltViewModel()
            com.ikko.aura.ui.components.CreatePlaylistDialog(
                onDismiss = { showAddToPlaylist = false },
                onCreate = { name, artworkUri ->
                    playlistsVm.createPlaylistAndAddTracks(name, uiState.tracks.map { it.id }, artworkUri)
                    showAddToPlaylist = false
                },
            )
        }
        flacChoice?.let { songs ->
            val controls = streamed ?: return@let
            val plan = remember(songs, flacFound) { com.ikko.aura.source.ytm.FlacPlan.of(songs, flacFound, controls.downloads) }
            if (plan.flacCount > 0) FlacChoiceDialog(
                plan = plan,
                controls = controls,
                onDismiss = { flacChoice = null },
            )
        }
        outcome?.let { (title, words) ->
            com.ikko.aura.ui.screens.settings.SettingsGlassDialog(
                title = title,
                subtitle = words,
                onDismiss = { outcome = null },
                actions = { com.ikko.aura.ui.screens.settings.SettingsPillButton(t("D'accord", "OK"), { outcome = null }, Modifier.weight(1f), primary = true) },
            ) {}
        }
        if (showFlacSearch) {
            val opening = streamed == null && showOnline && onlineTracks == null
            val wanted = remember(uiState.tracks, flacLocalOnly, streamed != null) {
                if (!flacLocalOnly || streamed != null) uiState.tracks
                else uiState.tracks.filter { t -> localInput.tracks.any { com.ikko.aura.source.ytm.FlacTwins.sameTitle(it.title, t.title) } }
            }
            FlacSearchDialog(
                // L'album n'existe pas en ligne : il n'y a rien à y chercher (la page l'a dit).
                nothing = streamed == null && !online && !opening,
                cover = uiState.coverUri ?: uiState.tracks.firstOrNull()?.artworkUri,
                coverKey = (customAlbumId.takeIf { it != -1L } ?: uiState.tracks.firstOrNull()?.albumId ?: -1L).toString(),
                title = uiState.title,
                artist = uiState.artist,
                // Ceux qui ont déjà leur FLAC ne sont pas à chercher.
                songs = if ((online || streamed != null) && !uiState.loading) wanted.filter { it.id !in flacHere }.ifEmpty { wanted } else emptyList(),
                albumSize = wanted.size,
                localOnly = flacLocalOnly,
                here = remember(uiState.tracks) { uiState.tracks.filter { streamed?.downloads?.get(it.id)?.onDevice == true }.mapTo(HashSet()) { it.id } },
                onFound = { hit ->
                    showFlacSearch = false
                    if (hit.found.isNotEmpty()) {
                        playerViewModel.rememberFlac(hit.found)
                        // De ce côté, la page ne lit que les fichiers de l'appareil : un FLAC trouvé n'y sert qu'à être téléchargé.
                        if (streamed != null && !online) flacChoice = uiState.tracks.filter { it.id in hit.found }
                    }
                    else hit.route?.let { navController.slideTo(hero, it) }
                },
                onDismiss = { showFlacSearch = false },
            )
        }
    }
    }
}

/** Cherche les titres de l'album en FLAC. Ce qui est choisi ici est retenu (voir FlacFinds) : la page l'annonce encore quand on y revient. */
@Composable
private fun FlacSearchDialog(
    nothing: Boolean,
    cover: android.net.Uri?,
    coverKey: String,
    title: String,
    artist: String,
    /** Les titres qui n'ont pas encore leur FLAC, sur les [albumSize] que la recherche concerne : l'album, ou ([localOnly]) ses titres locaux ; [here] : ceux qui ont un fichier sur l'appareil. */
    songs: List<Track>,
    albumSize: Int,
    localOnly: Boolean,
    here: Set<String>,
    onFound: (com.ikko.aura.source.hifi.FlacAlbumHit) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val finder = remember(context) {
        dagger.hilt.EntryPoints.get(context.applicationContext, com.ikko.aura.source.hifi.FlacAlbumFinderEntryPoint::class.java).flacAlbumFinder()
    }
    var result by remember { mutableStateOf<com.ikko.aura.source.hifi.FlacAlbumCheckResult?>(null) }
    var checked by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val ids = remember(songs) { songs.map { it.id } }
    LaunchedEffect(ids) {
        if (ids.isEmpty()) return@LaunchedEffect
        // La page passe d'abord par les titres qu'elle connaît, puis par l'album entier : une seule recherche, sur le dernier.
        delay(400)
        result = null
        checked = null
        result = finder.search(title, artist, songs) { done, total -> checked = done to total }
    }
    GlassSheet(title = "FLAC", onDismiss = onDismiss) { close ->
        LaunchedEffect(nothing) { if (nothing) close(onDismiss) }
        val u = designUnit()
        val res = result
        // L'album et ce qu'on en dit dans une seule carte : une marge, une ligne de départ, du début de la recherche à sa réponse.
        SheetCard {
            com.ikko.aura.ui.components.SheetSong(title, artist, inCard = true) {
                AlbumArt(cover, title, Modifier.fillMaxSize(), shape = AuraShapes.AlbumCover, targetSizeDp = 44.dp, cacheKey = coverKey)
            }
            SheetRule()
            when {
                res == null -> Column(
                    Modifier.padding(start = u * Sheet.LINE_U, end = u * Sheet.LINE_U, top = u * 28f, bottom = u * 34f),
                    verticalArrangement = Arrangement.spacedBy(u * 22f),
                ) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(if (checked == null) t("Recherche du FLAC", "Searching for FLAC") else t("Vérification", "Verifying"), Modifier.weight(1f), style = sheetStyle(line = Sheet.TEXT_LINE_U))
                        checked?.let { (done, total) -> Text(t("$done sur $total", "$done of $total"), style = sheetStyle(line = Sheet.TEXT_LINE_U, color = Color.White.copy(alpha = 0.56f))) }
                    }
                    com.ikko.aura.ui.components.SheetProgress(checked?.let { (done, total) -> done.toFloat() / total.coerceAtLeast(1) })
                }
                !res.hasAnyFlacSource -> FlacAnswer(t("Aucune source FLAC. Tu peux en ajouter une dans les réglages.", "No FLAC source available. You can add one in Settings."))
                res.hits.isEmpty() -> FlacAnswer(
                    if (res.refused.isNotEmpty()) com.ikko.aura.source.ytm.FlacWords.announcedOnly(songs.filter { it.id in res.refused }, res.refusedBy, here)
                    else com.ikko.aura.source.ytm.FlacWords.notFound(title, songs, albumSize, localOnly),
                )
                else -> {
                    res.hits.forEachIndexed { at, hit ->
                        if (at > 0) SheetRule()
                        SheetChoice(hit.title, "${hit.sourceName} · ${hit.subtitle}", if (hit.found.isNotEmpty()) CupertinoIcons.Check else CupertinoIcons.ChevronRight, under = true) { close { onFound(hit) } }
                    }
                    if (res.refused.isNotEmpty()) {
                        SheetRule()
                        FlacAnswer(com.ikko.aura.source.ytm.FlacWords.announcedOnly(songs.filter { it.id in res.refused }, res.refusedBy, here))
                    }
                }
            }
        }
    }
}

/** Ce que la recherche a donné, en mots, comme une ligne de la carte. */
@Composable
private fun FlacAnswer(text: String) {
    val u = designUnit()
    Text(
        text, Modifier.padding(start = u * Sheet.LINE_U, end = u * Sheet.LINE_U, top = u * 28f, bottom = u * 34f),
        style = sheetStyle(line = Sheet.TEXT_LINE_U, color = Color.White.copy(alpha = 0.72f)),
    )
}

/**
 * The album's "more" menu: favourite, then playlist and play-next, then what removes things. For an album from another
 * source the download is in it too, and "remove from the library" is that source's own keep/unkeep.
 */
@Composable
private fun AlbumMoreMenu(
    state: com.ikko.aura.ui.components.GlassMenuState,
    isFavorite: Boolean,
    onFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    playlists: List<com.ikko.aura.data.playlist.PlaylistSummary>,
    recentPlaylistIds: List<Long>,
    onSelectPlaylist: (com.ikko.aura.data.playlist.PlaylistSummary) -> Unit,
    onPlayNext: () -> Unit,
    streamed: StreamedAlbumControls?,
    tracks: List<Track>,
    /** Takes the album out of the library, files included, once the user agreed. */
    onDeleteFromLibrary: () -> Unit,
    /** Deletes only its downloaded files, once the user agreed. */
    onDeleteDownloads: () -> Unit,
    onShowFullAlbum: (() -> Unit)? = null,
    hasCustomArtwork: Boolean = false,
    onChangeArtwork: () -> Unit = {},
    onRemoveCustomArtwork: () -> Unit = {},
    onEditMetadata: (() -> Unit)? = null,
    onSearchFlac: (() -> Unit)? = null,
    /** Ce que cette recherche concerne, quand l'album a deux côtés. */
    flacScope: String? = null,
    onDownloadAlbum: () -> Unit = {},
) {
    var showingPlaylists by remember { mutableStateOf(false) }
    LaunchedEffect(state.isOpen, state.visible) {
        if (!state.isOpen && !state.visible) {
            showingPlaylists = false
        }
    }
    com.ikko.aura.ui.components.DesignMenu(state = state, shade = 0.30f) {
        val go: (() -> Unit) -> () -> Unit = { action -> { state.close(); action() } }
        if (showingPlaylists) {
            com.ikko.aura.ui.components.AddToPlaylistMenuRows(
                playlists = playlists,
                recentIds = recentPlaylistIds,
                onBack = { showingPlaylists = false },
                onSelectPlaylist = { playlist -> state.close(); onSelectPlaylist(playlist) },
                onCreateNew = go(onAddToPlaylist),
            )
        } else {
        com.ikko.aura.ui.components.DesignMenuRow(
            if (isFavorite) t("Retirer des favoris", "Remove from Favorites") else t("Ajouter aux favoris", "Add to Favorites"),
            go(onFavorite),
            icon = if (isFavorite) CupertinoIcons.StarFilled else CupertinoIcons.Star,
        )
        com.ikko.aura.ui.components.DesignMenuRow(
            t("Ajouter à une playlist", "Add to a Playlist"),
            { showingPlaylists = true },
            icon = CupertinoIcons.PlaylistAdd,
            chevron = true,
            keepOpen = true,
        )
        com.ikko.aura.ui.components.DesignMenuRow(t("Lire ensuite", "Play Next"), go(onPlayNext), icon = CupertinoIcons.PlayNext)
        if (onShowFullAlbum != null) {
            com.ikko.aura.ui.components.DesignMenuRow(t("Voir l'album complet", "Show Complete Album"), go(onShowFullAlbum), icon = CupertinoIcons.Album, chevron = true)
        }
        if (onEditMetadata != null) {
            com.ikko.aura.ui.components.DesignMenuRow(t("Modifier les infos", "Edit Info"), go(onEditMetadata), icon = CupertinoIcons.Pencil)
        }
        com.ikko.aura.ui.components.DesignMenuRow(t("Changer la pochette", "Change Artwork"), go(onChangeArtwork), icon = CupertinoIcons.Album)
        if (hasCustomArtwork) {
            com.ikko.aura.ui.components.DesignMenuRow(t("Retirer la pochette", "Remove Artwork"), go(onRemoveCustomArtwork), icon = CupertinoIcons.Delete)
        }
        if (onSearchFlac != null) {
            com.ikko.aura.ui.components.DesignMenuRow(
                label = t("Chercher en FLAC", "Find in FLAC"),
                onClick = go(onSearchFlac),
                icon = CupertinoIcons.Search,
                subtitle = flacScope,
            )
        }
        if (streamed != null) {
            val downloadedAll by remember(streamed, tracks) {
                derivedStateOf {
                    tracks.isNotEmpty() && tracks.all { streamed.downloads[it.id]?.onDevice == true }
                }
            }
            if (!downloadedAll) {
                com.ikko.aura.ui.components.DesignMenuRow(t("Télécharger l'album", "Download Album"), go(onDownloadAlbum), icon = CupertinoIcons.ArrowDownCircle)
            }
            if (!streamed.kept) {
                com.ikko.aura.ui.components.DesignMenuRow(t("Ajouter à la bibliothèque", "Add to Library"), go(streamed.onKeep), icon = CupertinoIcons.Add)
            }
            com.ikko.aura.ui.components.DesignMenuDivider()
            if (downloadedAll) {
                com.ikko.aura.ui.components.DesignMenuRow(t("Supprimer le téléchargement", "Remove Download"), go(onDeleteDownloads), icon = CupertinoIcons.ArrowDownCircle, danger = true)
            }
            if (streamed.kept) {
                com.ikko.aura.ui.components.DesignMenuRow(t("Retirer de la bibliothèque", "Remove from Library"), go(onDeleteFromLibrary), icon = CupertinoIcons.Delete, danger = true)
            }
        } else {
            com.ikko.aura.ui.components.DesignMenuDivider()
            com.ikko.aura.ui.components.DesignMenuRow(tCount(tracks.size, "Supprimer le fichier", "Supprimer les fichiers", "Delete File", "Delete Files"), go(onDeleteFromLibrary), icon = CupertinoIcons.Delete, danger = true)
        }
        }
    }
}

/**
 * What turns the background behind this page into an album page: the aurora shows through at the top,
 * and a gradient over it gives way to one flat, dark shade of the record below.
 *
 * It rides up with the header as the list scrolls — the aurora is on a surface of its own behind the
 * window and cannot move, so the ground is what slides over it, and by the time the header has gone
 * the whole screen is the flat colour. Drawn as three fills that never change, so scrolling costs
 * the translation of one layer.
 */
@Composable
internal fun AlbumGround(ground: Color, listState: LazyListState, arrival: androidx.compose.runtime.State<Float>? = null) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                // Arrives in 460 ms after a trip, leaves in 380 on the way back; always there otherwise.
                alpha = arrival?.value ?: 1f
                // One fill and nothing over it: its opacity goes straight into it, with no layer the size of the screen at every frame.
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
            }
            .drawWithCache {
                // One gradient over the whole page, from the clear aurora under the header to the record's shade at the
                // foot: no flat band. It stays put while the rows scroll over it.
                val fadeStart = GROUND_CLEAR_DP.dp.toPx().coerceAtMost(size.height * 0.5f)
                val brush = Brush.verticalGradient(
                    0f to ground.copy(alpha = 0f),
                    0.35f to ground.copy(alpha = 0.32f),
                    0.7f to ground.copy(alpha = 0.7f),
                    1f to ground.copy(alpha = 0.92f),
                    startY = fadeStart,
                    endY = size.height,
                )
                onDrawBehind {
                    drawRect(
                        brush = brush,
                        topLeft = Offset(0f, fadeStart),
                        size = Size(size.width, size.height - fadeStart),
                    )
                }
            },
    )
}

/** Where the aurora is fully clear, and where the flat colour is fully there, from the top. */
// 205 when the header started 54 dp under the status bar: the clear aurora keeps its place under the header (34 dp higher).
private const val GROUND_CLEAR_DP = 171

/**
 * Keeps the clock and battery readable once rows scroll up under the status bar: nothing at rest,
 * the resting colour fading in as the header leaves.
 */
private val BITCHORD_FADE_HEIGHT = 180.dp
private const val BITCHORD_STOPS = 16

/**
 * Exactly as BitChord's progressive top fade scrim (BottomFadeScrim rotated 180°):
 * 16 stops with EaseInCubic easing from top to bottom over 180.dp.
 */
@Composable
fun ProgressiveTopScrim(
    strength: Float,
    modifier: Modifier = Modifier,
    pageColor: Color = Color.Black,
    height: androidx.compose.ui.unit.Dp = BITCHORD_FADE_HEIGHT,
) {
    if (strength <= 0.001f) return
    val brush = remember(pageColor) {
        Brush.verticalGradient(
            colorStops = Array(BITCHORD_STOPS) { i ->
                val t = i / (BITCHORD_STOPS - 1f)
                t to pageColor.copy(alpha = androidx.compose.animation.core.EaseInCubic.transform(1f - t))
            },
        )
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer { alpha = strength.coerceIn(0f, 1f) }
            .background(brush),
    )
}

@Composable
internal fun StatusBarScrim(
    solid: Color,
    listState: LazyListState,
    arrival: androidx.compose.runtime.State<Float>? = null,
) {
    // No-op: the top fade scrim is now rendered once at the app root in MainLayout.
}

/**
 * Where an album's or a playlist's cover starts, under the status bar: the height of the artist page's picture (20 dp of
 * padding), so the pages that open on a cover all open on the same line.
 */
internal val HEADER_TOP_BELOW_STATUS = 20.dp

private const val SKELETON_ROWS = 7

/** A row of the page before its songs are in: the row itself, with bars for its words. */
@Composable
private fun AlbumSkeletonRow(modifier: Modifier = Modifier) {
    val u = com.ikko.aura.ui.components.designUnit()
    com.ikko.aura.ui.components.NumberRow(
        wide = false,
        modifier = modifier.fillMaxWidth().padding(horizontal = u * ImageRowSize.MARGIN),
        wave = false,
        number = { com.ikko.aura.ui.components.SkeletonBar(Modifier.width(u * 24f).height(u * 30f)) },
        title = { com.ikko.aura.ui.components.SkeletonBar(Modifier.fillMaxWidth(0.6f).height(u * 30f)) },
        sub = null,
        end = {
            Row {
                com.ikko.aura.ui.components.SkeletonBar(Modifier.width(u * 74f).height(u * 26f))
                Spacer(Modifier.width(u * com.ikko.aura.ui.components.RowEndSpot.LENGTH_RIGHT))
            }
        },
    )
}

@Composable
private fun AlbumHeader(
    uiState: AlbumUiState,
    /** La qualité de tous ses titres, s'ils ont la même. */
    quality: String?,
    fileTags: FileTags,
    customArtworkUri: android.net.Uri? = null,
    accentSoft: State<Color>,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
    onFavorite: () -> Unit,
    online: Boolean,
    onlineAvailable: Boolean,
    localAvailable: Boolean,
    onSource: (toOnline: Boolean) -> Unit,
    onMore: () -> Unit,
    moreMenu: @Composable () -> Unit = {},
    moreAnchor: Modifier = Modifier,
    downloadSlot: @Composable () -> Unit = {},
    hasDownload: Boolean = false,
    /** A streamed page: its buttons are the compact ones even while it loads (the download button comes with the songs). */
    streamedPage: Boolean = false,
    /** False until a streamed album's on-device state is decided so ActionBar mounts directly on Check or SourceSwitch without morphing. */
    actionBarReady: Boolean = true,
    /** Whether that state has been read: before it has, the page is only being made, and none of it is seen. */
    deviceRead: Boolean = true,
    checkSlot: (@Composable () -> Unit)? = null,
    onArtist: () -> Unit = {},
    artistTripKey: String? = null,
    artistTripAnyOfKind: Boolean = false,
) {
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val isEnglish = LocalIsEnglish.current
    val meta = remember(uiState.tracks, fileTags, quality, isEnglish) { albumMeta(uiState.tracks, fileTags, quality, isEnglish) }
    // The artist's page is one tap away.
    com.ikko.aura.ui.components.LearnsPageFacts(null, "", uiState.artist)
    // What the header's line of facts shows once the page has loaded arrives softly where its placeholder was.
    val beganLoading = remember { uiState.loading }
    val loadedAt = remember { LongArray(1) }
    if (beganLoading && !uiState.loading && loadedAt[0] == 0L) loadedAt[0] = System.nanoTime()

    // As the design: the cover on the left, the title / artist (in the accent) / count beside it, then one row of actions.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = com.ikko.aura.ui.components.designUnit() * 40f,
                end = com.ikko.aura.ui.components.designUnit() * 40f,
                top = statusTop + HEADER_TOP_BELOW_STATUS,
                bottom = com.ikko.aura.ui.components.designUnit() * NumberRowSize.FIRST_GAP,
            ),
    ) {
        val u = com.ikko.aura.ui.components.designUnit()
        val accentInk = rememberPlayerAccent()
        Row(
            modifier = Modifier.heroRise(0),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val activeHero = com.ikko.aura.ui.components.LocalHero.current
            val tripKey = activeHero.key?.takeIf { it.startsWith("album:") && activeHero.matchesTarget(it) }
            val firstAlbumId = uiState.tracks.firstOrNull()?.albumId
            val heroKey = tripKey
                ?: if (firstAlbumId != null) "album:$firstAlbumId"
                else activeHero.key?.takeIf { it.startsWith("album:") } ?: "album:unknown"
            val heroDensity = androidx.compose.ui.platform.LocalDensity.current
            val heroTitleStyle = androidx.compose.ui.text.TextStyle(
                fontFamily = com.ikko.aura.ui.theme.AuraFontFamily, fontWeight = FontWeight.ExtraBold,
                fontSize = com.ikko.aura.ui.components.designSp(TextScale.PAGE), lineHeight = com.ikko.aura.ui.components.designSp(76f),
                letterSpacing = com.ikko.aura.ui.components.designSp(TextScale.PAGE * -0.02f),
            )
            val heroSubStyle = androidx.compose.ui.text.TextStyle(
                fontFamily = com.ikko.aura.ui.theme.AuraFontFamily, fontWeight = FontWeight.Bold,
                fontSize = com.ikko.aura.ui.components.designSp(TextScale.NAME), lineHeight = com.ikko.aura.ui.components.designSp(48f),
            )
            // An album of a source: the cover the trip carried stays, with the key it was drawn under while the page loaded. Switching
            // to the first song's own picture, under that song's key, drew the placeholder in between (normal, grey, normal).
            val keepTripCover = uiState.coverUri != null && uiState.tracks.firstOrNull()?.let(com.ikko.aura.source.ytm.YtmLibrary::isStreamed) == true
            val artistAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
            val inkTitle = com.ikko.aura.ui.theme.vibrantTitle(Color.White).let { it.copy(alpha = it.alpha * 0.84f) }
            val inkSub = com.ikko.aura.ui.theme.vibrantSubtitle(androidx.compose.ui.graphics.lerp(accentInk, Color.White, 0.55f))
            val inkMeta = com.ikko.aura.ui.theme.vibrantMeta(Color.White.copy(alpha = 0.78f))
            val artistColor = inkSub
            val hero = com.ikko.aura.ui.components.LocalHero.current
            // Taken once and held: read off the trip each time, it was lost as soon as another trip left from this page (its artist touched), and the
            // cover was loaded again under another key, an empty square in the meantime.
            val tripCoverKey = androidx.compose.runtime.saveable.rememberSaveable(uiState.coverUri?.toString()) {
                hero.cacheKey?.takeIf { hero.uri == uiState.coverUri }.orEmpty()
            }.ifEmpty { null }
            AlbumArt(
                uri = customArtworkUri ?: if (keepTripCover) uiState.coverUri else uiState.tracks.firstOrNull()?.artworkUri ?: uiState.coverUri,
                contentDescription = uiState.title,
                shape = com.ikko.aura.ui.theme.AuraShapes.AlbumCover,
                modifier = Modifier
                    .heroTarget(heroKey, radiusPx = with(heroDensity) { 8.dp.toPx() })
                    .windowPicture()
                    .size(u * 240f),
                targetSizeDp = u * 240f,
                cacheKey = if (customArtworkUri != null) {
                    "album_custom:$customArtworkUri"
                } else if (keepTripCover) {
                    tripCoverKey
                } else {
                    uiState.tracks.firstOrNull()?.albumId?.toString()
                },
            )
            Spacer(Modifier.width(u * 40f))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(u * 6f)) {
              if (uiState.loading && uiState.title.isBlank()) {
                // A page that is still being fetched, from a place that did not say what it is: the lines' own heights, in grey.
                Box(Modifier.height(u * 76f), contentAlignment = Alignment.CenterStart) { com.ikko.aura.ui.components.SkeletonBar(Modifier.fillMaxWidth(0.7f).height(u * 44f)) }
                Box(Modifier.height(u * 48f), contentAlignment = Alignment.CenterStart) { com.ikko.aura.ui.components.SkeletonBar(Modifier.fillMaxWidth(0.45f).height(u * 30f)) }
                Box(Modifier.height(u * 40f), contentAlignment = Alignment.CenterStart) { com.ikko.aura.ui.components.SkeletonBar(Modifier.fillMaxWidth(0.3f).height(u * 24f)) }
              } else {
                Text(
                    text = com.ikko.aura.reco.TrackCredits.withoutPerformer(uiState.title.trim()),
                    // The very TextStyle the hero's copy uses. Built from loose parameters, the text is merged with the
                    // theme's defaults while the copy is not, and the two measure a hair apart: the gap accumulates over
                    // the words and the last letters slide during the trip (the bug seen from Home and the library). One
                    // style for both, and the copy lands exactly on the text.
                    style = heroTitleStyle.copy(color = inkTitle),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        // Compensate the wider left sidebearing of the 66f ExtraBold title so its visible ink aligns flush with the subtitle below.
                        .offset(x = (-1.5).dp)
                        .windowTitle(heroTitleStyle)
                        // heroTarget captures c.size.width directly inside onGloballyPositioned so AlbumHeader never
                        // triggers a second full recomposition on Frame 2 just to report titleWidth.
                        .heroTarget(heroKey, text = com.ikko.aura.ui.components.HeroText(com.ikko.aura.reco.TrackCredits.withoutPerformer(uiState.title.trim()), androidx.compose.ui.geometry.Rect.Zero, heroTitleStyle, inkTitle, maxLines = 2)),
                )
                Text(
                    text = com.ikko.aura.reco.TrackCredits.shownArtist(uiState.artist.trim()),
                    style = heroSubStyle.copy(color = inkSub),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .heroTarget(heroKey, isSub = true, text = com.ikko.aura.ui.components.HeroText(com.ikko.aura.reco.TrackCredits.shownArtist(uiState.artist.trim()), androidx.compose.ui.geometry.Rect.Zero, heroSubStyle, inkSub))
                        .then(
                            if (artistTripKey != null) Modifier.heroAnchor(artistTripKey, artistAnchor, com.ikko.aura.ui.components.HeroState.ROLE_TITLE)
                            else Modifier,
                        )
                        .warmsArtistPage(uiState.artist)
                        .pressScale()
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                if (artistTripKey == null) {
                                    onArtist()
                                } else if (activeHero.begin(
                                        key = artistTripKey,
                                        uri = null,
                                        cacheKey = null,
                                        // The name is also where the ripple starts: what is on the page steps back from it, and returns from it.
                                        cover = artistAnchor,
                                        radiusPx = 0f,
                                        title = artistAnchor to com.ikko.aura.ui.components.HeroText(
                                            com.ikko.aura.reco.TrackCredits.shownArtist(uiState.artist.trim()), androidx.compose.ui.geometry.Rect.Zero, heroSubStyle, artistColor,
                                        ),
                                        sub = null,
                                        drawCover = false,
                                        anyOfKind = artistTripAnyOfKind,
                                    )
                                ) onArtist()
                            },
                        ),
                )
                if (uiState.loading && (meta.isEmpty() || !fileTags.settled)) {
                    Box(Modifier.height(u * 40f), contentAlignment = Alignment.CenterStart) { com.ikko.aura.ui.components.SkeletonBar(Modifier.fillMaxWidth(0.3f).height(u * 24f)) }
                } else Text(
                    text = meta.ifEmpty { formatTrackCount(uiState.tracks.size, isEnglish) },
                    fontWeight = FontWeight.Bold,
                    fontSize = com.ikko.aura.ui.components.designSp(TextScale.SUB),
                    lineHeight = com.ikko.aura.ui.components.designSp(40f),
                    color = inkMeta,
                    maxLines = 1,
                    modifier = Modifier.arrivesAfterLoading(loadedAt, beganLoading).writtenOnce(fileTags.settled),
                )
              }
            }
        }

        Spacer(Modifier.height(u * 40f))

        // Once there they stay.
        val barThere = remember { booleanArrayOf(false) }
        val barAtFirst = remember(deviceRead) { actionBarReady }
        if (actionBarReady) barThere[0] = true
        if (barThere[0]) {
            com.ikko.aura.ui.components.ActionBar(
                online = online,
                onSource = onSource,
                onlineAvailable = onlineAvailable,
                localAvailable = localAvailable,
                onShuffle = onShuffle,
                onPlay = onPlayAll,
                modifier = Modifier.heroRise(1).then(if (barAtFirst) Modifier else Modifier.arrivesAfterLoading(loadedAt, beganLoading)),
                favorite = uiState.isFavorite,
                onFavorite = onFavorite,
                check = checkSlot,
                download = if (hasDownload && checkSlot == null) downloadSlot else null,
                compact = streamedPage && checkSlot == null,
                // The three dots open the page's menu: add to a playlist, play next, download, the whole album...
                add = {
                    Box(moreAnchor) {
                        com.ikko.aura.ui.components.MoreButton(onClick = onMore)
                        moreMenu()
                    }
                },
            )
        } else {
            Spacer(Modifier.height(u * 104f))
        }
    }
}

internal data class AlbumButtonColors(
    val primaryFill: Color,
    val primaryInk: Color,
    val secondaryFill: Color,
    val secondaryBorder: Color,
    val secondaryContent: Color,
)

@Composable
internal fun rememberAlbumButtonColors(): AlbumButtonColors {
    val pageTheme = com.ikko.aura.ui.theme.LocalPageTheme.current.value
    val vibrantInk = com.ikko.aura.ui.theme.LocalVibrantInk.current
    val fallbackAccent = rememberPlayerAccent()
    return remember(pageTheme, vibrantInk, fallbackAccent) {
        if (pageTheme != null && !pageTheme.isAchromatic) {
            // Lock buttons onto the exact HCT hue family as LocalVibrantInk (page text)
            // so Play, Check, SourceSwitch and secondary icons always share the text's colour.
            val inkOpaque = (vibrantInk?.title ?: pageTheme.accentSoft).copy(alpha = 1f)
            val inkHct = com.ikko.aura.ui.theme.Hct.of(inkOpaque)
            val fill = if (inkHct.chroma >= 4.0) {
                com.ikko.aura.ui.theme.Hct.color(inkHct.hue, (inkHct.chroma * 1.15).coerceIn(8.0, 42.0), 86.0)
            } else {
                Color(0xFFF2F2F2)
            }
            val deepInk = if (inkHct.chroma >= 4.0) {
                com.ikko.aura.ui.theme.Hct.color(inkHct.hue, (inkHct.chroma * 1.35).coerceIn(10.0, 46.0), 14.0)
            } else {
                Color(0xFF0E0E0E)
            }
            val deepVelvet = androidx.compose.ui.graphics.lerp(Color(0xFF07080C), pageTheme.solid, 0.35f)
            val tonalBorder = fill.copy(alpha = 0.32f)
            AlbumButtonColors(
                primaryFill = fill,
                primaryInk = deepInk,
                secondaryFill = deepVelvet,
                secondaryBorder = tonalBorder,
                secondaryContent = inkOpaque,
            )
        } else {
            AlbumButtonColors(
                primaryFill = Color(0xFFF2F2F2),
                primaryInk = Color(0xFF0E0E0E),
                secondaryFill = Color(0xFF141414),
                secondaryBorder = Color.White.copy(alpha = 0.16f),
                secondaryContent = Color(0xFFF2F2F2),
            )
        }
    }
}

private const val ACTION_BTN_HEIGHT_U = 94f

@Composable
internal fun PlayAllButton(onClick: () -> Unit, label: String = t("Lire", "Play"), modifier: Modifier = Modifier, inkOverride: Color? = null) {
    val colors = rememberAlbumButtonColors()
    val ink = inkOverride ?: colors.primaryInk
    val u = com.ikko.aura.ui.components.designUnit()
    Row(
        modifier = modifier
            .height(u * ACTION_BTN_HEIGHT_U)
            .pressScale()
            .clip(CircleShape)
            .background(colors.primaryFill)
            .clickable(onClick = onClick)
            .padding(horizontal = u * 14f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(CupertinoIcons.Play, contentDescription = null, tint = ink, modifier = Modifier.size(u * 32f))
        Spacer(Modifier.width(u * 12f))
        Text(text = label, fontSize = com.ikko.aura.ui.components.designSp(34f), lineHeight = com.ikko.aura.ui.components.designSp(40f), fontWeight = FontWeight.ExtraBold, color = ink, maxLines = 1)
    }
}

@Composable
internal fun ShuffleButton(onClick: () -> Unit) {
    val colors = rememberAlbumButtonColors()
    CircleAction(onClick = onClick) {
        Icon(CupertinoIcons.Shuffle, contentDescription = t("Aléatoire", "Shuffle"), tint = colors.secondaryContent, modifier = Modifier.size(com.ikko.aura.ui.components.designUnit() * 38f))
    }
}

/**
 * Matte velvet round button tinted by the cover's palette, with a soft tonal contour so it stands out from the ground.
 */
@Composable
internal fun CircleAction(onClick: () -> Unit, content: @Composable () -> Unit) {
    val colors = rememberAlbumButtonColors()
    val u = com.ikko.aura.ui.components.designUnit()
    Box(
        modifier = Modifier
            .size(u * ACTION_BTN_HEIGHT_U)
            .pressScale()
            .clip(CircleShape)
            .background(colors.secondaryFill)
            .border(1.dp, colors.secondaryBorder, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AlbumTrackRow(
    number: Int,
    track: Track,
    albumArtist: String,
    isCurrent: Boolean,
    isPlaying: Boolean,
    accent: State<Color>,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onQueueNext: (() -> Unit)? = null,
    /** What the row's end holds after the length and the download: the handle of a list being arranged. */
    trailing: (@Composable () -> Unit)? = null,
    /** The song whose download is shown, when it is not [track] itself (a FLAC found elsewhere plays in its place). */
    songId: String = track.id,
    /** The list shows downloads: every row keeps their place. */
    markSpace: Boolean = false,
    /** Whether the checks wear the cover's colour: on an album's page, nowhere else. */
    tintedChecks: Boolean = false,
    /** Makes the arrow of a song that is not on the device a button. */
    onDownload: (() -> Unit)? = null,
    /** Shown with a small star beside the title when the track is favorited. */
    isFavorite: Boolean = false,
    /** Replaces the track number: a playlist shows each song's cover there instead. */
    leading: (@Composable () -> Unit)? = null,
    /** An album page keeps its rows inset 12 dp inside the page margin (the highlight then fills the margin); 0 aligns them on it. */
    inset: Dp = 0.dp,
    /** A line under the artist: why a recommended song is in the playlist. */
    extraLine: String? = null,
    /** The list has a hundred songs or more: every row leaves room for three figures. */
    wideNumbers: Boolean = false,
) {
    // "Wild And Alone (feat. PinkPantheress)" is the title and its credit run together; the page
    // sets them apart, the credit small beneath the title.
    // Les invités sont ceux du titre de l'album : la source d'un FLAC ne les donne pas.
    val credits = com.ikko.aura.ui.components.rememberCredits(remember(track, songId) { if (songId == track.id) track else track.copy(id = songId) })
    val (shownTitle, subtitle) = remember(track.id, albumArtist, credits) {
        com.ikko.aura.reco.TrackCredits.cleanTitle(track.title) to
            com.ikko.aura.reco.TrackCredits.albumLine(track.title, track.artist, credits, albumArtist)
    }
    // The song playing wears it, and so does the Hi-Res mark of every song.
    val currentTint = if (isCurrent || track.isLossless) {
        val t by remember(accent) { derivedStateOf { lerp(accent.value, Color.White, 0.30f) } }
        t
    } else Color.Unspecified
    val rowTitleInk = com.ikko.aura.ui.theme.vibrantTitle(Color.White)
    val rowSubInk = com.ikko.aura.ui.theme.vibrantSubtitle(Color.White.copy(alpha = 0.78f))
    val rowMetaInk = com.ikko.aura.ui.theme.vibrantMeta(Color.White.copy(alpha = 0.78f))

    val u = com.ikko.aura.ui.components.designUnit()

    com.ikko.aura.ui.components.SwipeToQueueRow(onQueueNext = onQueueNext) {
    val touched = Modifier
            .fillMaxWidth()
            // The row (its press mark and the playing row's highlight) reaches HIGHLIGHT_OUTSET past the page's margin on each
            // side, with the mini-player's 16 dp corners; its content sits back on the margin, on the cover's and the buttons' line.
            .padding(horizontal = u * 40f - HIGHLIGHT_OUTSET)
            .pressScale(
                pressedScale = 0.965f,
                // The playing row already has its coloured mark: no grey one over it. Elsewhere the grey one has the coloured one's
                // shape and size (the whole row, its corners), so the two never differ.
                highlightAlpha = if (isCurrent) 0f else com.ikko.aura.ui.components.LIST_ROW_PRESS_ALPHA,
                highlightRadius = ROW_RADIUS,
            )
            .drawBehind {
                if (isCurrent) {
                    drawRoundRect(
                        color = accent.value.copy(alpha = 0.16f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(ROW_RADIUS.toPx()),
                    )
                }
            }
            .combinedClickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = HIGHLIGHT_OUTSET + inset)
    val nameLine = @Composable {
        com.ikko.aura.ui.components.RowName {
                Text(
                    text = shownTitle,
                    style = com.ikko.aura.ui.components.rowNameText(),
                    color = if (isCurrent) currentTint else rowTitleInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                )
                if (track.isLossless) HiResMark(currentTint, TextScale.NAME)
                if (isFavorite) {
                    com.ikko.aura.ui.screens.library.FavoriteStarMark(
                        tint = (if (isCurrent) currentTint else rowTitleInk).copy(alpha = 0.80f),
                        size = u * ImageRowSize.STAR,
                        nameSize = TextScale.NAME,
                    )
                }
        }
    }
    val sub = subtitle?.let { words ->
        @Composable { Text(words, style = com.ikko.aura.ui.components.rowSubText(), color = rowSubInk, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
    val end = @Composable {
        com.ikko.aura.ui.components.SongRowEnd(
            songId, remember(track.durationMs) { com.ikko.aura.ui.components.songLength(track.durationMs) }, markSpace, { accent.value }, onDownload, tintedChecks,
            spot = true,
        )
        if (trailing != null) {
            Box(modifier = Modifier.size(u * 88f), contentAlignment = Alignment.Center) { trailing() }
        }
    }
    if (leading != null) com.ikko.aura.ui.components.ImageRow(
        lined = false, modifier = touched, image = leading, name = nameLine, sub = sub ?: {},
        extra = extraLine?.let { words ->
            @Composable { Text(words, style = com.ikko.aura.ui.components.rowText(28f, 34f), color = rowMetaInk, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        },
        end = end,
    )
    else com.ikko.aura.ui.components.NumberRow(
        wide = wideNumbers, modifier = touched, wave = isCurrent,
        number = { com.ikko.aura.ui.components.SongNumber(number, isCurrent, isPlaying, currentTint) },
        title = nameLine, sub = sub, end = end,
    )
    }
}

/** Un téléchargement demandé pour un titre : en FLAC ou non, et s'il avait déjà un fichier. */
private data class Asked(val flac: Boolean, val had: Boolean)

/** Certains titres n'ont pas de FLAC, ou le leur n'est pas arrivé : à l'utilisateur de dire ce qu'il veut pour eux. */
@Composable
private fun FlacChoiceDialog(plan: com.ikko.aura.source.ytm.FlacPlan, controls: StreamedAlbumControls, onDismiss: () -> Unit) {
    val isEnglish = LocalIsEnglish.current
    fun songs(n: Int) = formatTrackCount(n, isEnglish)
    fun flacs() {
        if (plan.ready.isNotEmpty()) controls.onDownloadFlac(plan.ready)
        if (plan.again.isNotEmpty()) controls.onRetryFlac(plan.again)
    }
    val failed = plan.failed.size
    com.ikko.aura.ui.screens.settings.SettingsGlassDialog(
        title = if (failed > 0) t("FLAC incomplet", "Incomplete FLAC") else if (plan.ordinary.isEmpty()) t("Télécharger en FLAC", "Download in FLAC") else t("Pas de FLAC pour tout", "Not All Songs Have FLAC"),
        subtitle = listOfNotNull(
            if (failed > 0) t("Le FLAC de ${songs(failed)} n'est pas arrivé.", "FLAC failed for ${songs(failed)}.") else null,
            if (plan.ordinary.isNotEmpty()) tCount(plan.ordinary.size, "${songs(plan.ordinary.size)} n'existe pas en FLAC.", "${songs(plan.ordinary.size)} n'existent pas en FLAC.", "${songs(plan.ordinary.size)} isn’t available in FLAC.", "${songs(plan.ordinary.size)} aren’t available in FLAC.") else null,
            if (failed == 0 && plan.ordinary.isEmpty()) t("Un fichier n'est remplacé qu'une fois son FLAC arrivé.", "Existing files are only replaced once their FLAC finishes downloading.") else null,
        ).joinToString("\n"),
        onDismiss = onDismiss,
    ) {
        @Composable fun choice(label: String, primary: Boolean = false, action: () -> Unit) =
            com.ikko.aura.ui.screens.settings.SettingsPillButton(label, { onDismiss(); action() }, Modifier.fillMaxWidth(), primary = primary)
        if (plan.ordinary.isNotEmpty()) choice(t("FLAC et ${plan.ordinary.size} en ordinaire", "FLAC + ${plan.ordinary.size} Standard"), primary = true) { flacs(); controls.onDownload(plan.ordinary) }
        choice(
            if (failed > 0) t("Réessayer (${plan.flacCount})", "Retry (${plan.flacCount})") else if (plan.ordinary.isEmpty()) t("Télécharger (${plan.flacCount})", "Download (${plan.flacCount})") else t("FLAC seulement (${plan.flacCount})", "FLAC Only (${plan.flacCount})"),
            primary = plan.ordinary.isEmpty(),
        ) { flacs() }
        if (failed > 0 && plan.missing.isNotEmpty()) choice(t("Tout en ordinaire (${plan.missing.size})", "All Standard (${plan.missing.size})")) { controls.onDownload(plan.missing) }
        choice(t("Annuler", "Cancel")) {}
    }
}

/** The album's download as one icon (in the header's capsule): its arrow, its progress ring, its check. */
@Composable
internal fun AlbumDownloadButton(
    tracks: List<Track>,
    controls: StreamedAlbumControls,
    onDownload: () -> Unit = controls.onDownloadAlbum,
) {
    val states = remember(tracks, controls.downloads) { tracks.map { controls.downloads[it.id] } }
    val busy = remember(states) { states.any { it?.state == DownloadState.QUEUED || it?.state == DownloadState.DOWNLOADING } }
    androidx.compose.animation.AnimatedContent(
        targetState = busy,
        transitionSpec = {
            (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180)) +
                androidx.compose.animation.scaleIn(androidx.compose.animation.core.spring(dampingRatio = 0.68f, stiffness = 550f), initialScale = 0.78f))
                .togetherWith(
                    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(110)) +
                        androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(110), targetScale = 0.82f),
                )
        },
        contentAlignment = Alignment.Center,
        label = "album-download-button",
    ) { isBusy ->
        if (isBusy) {
            val progress = states.sumOf { (it?.progress ?: 0f).toDouble() }.toFloat() / tracks.size.coerceAtLeast(1)
            com.ikko.aura.ui.components.GlassCircle(onClick = {}) {
                CircularProgressIndicator(
                    progress = { progress.coerceIn(0.03f, 1f) },
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.2f),
                )
            }
        } else {
            com.ikko.aura.ui.components.AddButton(onClick = onDownload)
        }
    }
}

/** What the check of a downloaded album opens: nothing, only the download, or the album out of the library (the page then closes). */
@Composable
private fun DownloadedMenu(
    state: com.ikko.aura.ui.components.GlassMenuState,
    /** Combien de titres de l'album ont un FLAC en ligne et pas encore sur l'appareil. */
    flacLeft: Int,
    /** Ils ont tous déjà été demandés, et leur source ne les a pas donnés. */
    flacRefused: Boolean,
    onFlac: () -> Unit,
    onRemoveFiles: () -> Unit,
    onRemoveFromLibrary: () -> Unit,
) {
    val isEnglish = LocalIsEnglish.current
    com.ikko.aura.ui.components.DesignMenu(state = state, shade = 0.30f) {
        val go: (() -> Unit) -> () -> Unit = { action -> { state.close(); action() } }
        com.ikko.aura.ui.components.DesignMenuRow(t("Annuler", "Cancel"), go {}, icon = CupertinoIcons.Close)
        com.ikko.aura.ui.components.DesignMenuDivider()
        if (flacLeft > 0) com.ikko.aura.ui.components.DesignMenuRow(
            if (flacRefused) t("Réessayer en FLAC", "Retry in FLAC") else t("Télécharger en FLAC", "Download in FLAC"), go(onFlac), icon = CupertinoIcons.ArrowDownCircle,
            subtitle = if (flacRefused) tCount(flacLeft, "$flacLeft refusé", "$flacLeft refusés", "$flacLeft failed", "$flacLeft failed") else formatTrackCount(flacLeft, isEnglish),
        )
        com.ikko.aura.ui.components.DesignMenuDivider()
        com.ikko.aura.ui.components.DesignMenuRow(t("Supprimer le téléchargement", "Remove Download"), go(onRemoveFiles), icon = CupertinoIcons.ArrowDownCircle, danger = true)
        com.ikko.aura.ui.components.DesignMenuRow(t("Retirer de la bibliothèque", "Remove from Library"), go(onRemoveFromLibrary), icon = CupertinoIcons.Delete, danger = true)
    }
}

/** The year under the album's title, and in the window that changes it: what is known of the album, else what its songs carry; 0 when nobody knows. */
internal fun albumYear(tracks: List<Track>, tags: FileTags): Int = tags.year.takeIf { it > 0 } ?: tracks.maxOfOrNull { it.year }?.coerceAtLeast(0) ?: 0

/** "Électro · 2025 · Hi-Res": whatever of genre, year and quality the files actually carry. */
private fun albumMeta(tracks: List<Track>, tags: FileTags, quality: String?, isEnglish: Boolean = AppLocale.isEnglish): String {
    val genre = tags.genre
    val year = albumYear(tracks, tags).takeIf { it > 0 }
    // Its songs are still on their way: what is known of it already, or nothing.
    if (tracks.isEmpty()) return listOfNotNull(genre, year?.toString()).joinToString(" · ")
    // A record with no tags to speak of still gets a line, rather than a gap under the artist.
    val count = if (genre == null && year == null) formatTrackCount(tracks.size, isEnglish) else null
    return listOfNotNull(genre, year?.toString(), count, quality).joinToString(" · ")
}
