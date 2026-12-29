package com.ikko.aura.ui.screens.playlist

import com.ikko.aura.ui.components.windowPicture
import com.ikko.aura.ui.components.windowTitle
import com.ikko.aura.ui.components.backdrop.glassRestAround
import com.ikko.aura.ui.components.heroPageOut
import com.ikko.aura.ui.components.reorderHandle
import com.ikko.aura.ui.components.reorderRow
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.ikko.aura.ui.components.pressScale
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.sp
import com.ikko.aura.ui.components.coverArrival
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.background
import com.ikko.aura.ui.components.heroTarget
import com.ikko.aura.ui.components.heroRise
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.components.suppressEdgeBackRipple
import com.ikko.aura.ui.components.listTopBlur
import com.ikko.aura.ui.components.AuraMenu
import com.ikko.aura.ui.components.DesignMenu
import com.ikko.aura.ui.components.DesignMenuDivider
import com.ikko.aura.ui.components.DesignMenuRow
import androidx.compose.animation.core.VisibilityThreshold
import com.ikko.aura.ui.components.glassMenuAnchor
import com.ikko.aura.ui.components.rememberGlassMenuState
import com.ikko.aura.data.playlist.FAVORITES_PLAYLIST_ID
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import com.ikko.aura.ui.components.backdrop.backdrops.layerBackdrop
import com.ikko.aura.ui.components.backdrop.backdrops.rememberLayerBackdrop
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import com.ikko.aura.ui.components.albumThemeFromBitmap
import com.ikko.aura.ui.screens.album.AlbumGround
import com.ikko.aura.ui.screens.album.StatusBarScrim
import com.ikko.aura.ui.screens.home.cardAmbienceOf
import com.ikko.aura.ui.screens.home.rememberMixArt
import com.ikko.aura.ui.theme.LocalPageTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import com.ikko.aura.ui.components.MediaContextHost
import com.ikko.aura.ui.screens.album.AlbumTrackRow
import com.ikko.aura.ui.screens.album.ART_SHAPE
import com.ikko.aura.ui.screens.album.ART_SIZE
import com.ikko.aura.ui.screens.album.CircleAction
import com.ikko.aura.ui.components.ImageRowSize
import com.ikko.aura.ui.components.TextScale
import com.ikko.aura.ui.screens.album.HEADER_TOP_BELOW_STATUS
import com.ikko.aura.ui.screens.album.PAGE_PADDING
import com.ikko.aura.ui.screens.album.PlayAllButton
import com.ikko.aura.ui.screens.album.ShuffleButton
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import com.ikko.aura.ui.components.rememberPlayerAccent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.data.model.Track
import com.ikko.aura.i18n.LocalIsEnglish
import com.ikko.aura.i18n.formatTrackCount
import com.ikko.aura.i18n.localizedPlaylistName
import com.ikko.aura.i18n.t
import com.ikko.aura.i18n.tr
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.GradientScreenScaffold
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.ui.theme.AuraShapes
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.data.playlist.UnavailableEntry
import com.ikko.aura.viewmodel.PlaylistDetailViewModel
import com.ikko.aura.ui.components.AuraButton
import com.ikko.aura.ui.components.ButtonTone
import androidx.compose.ui.unit.sp
import com.ikko.aura.ui.components.AuraIconButton

/**
 * A playlist, laid out as an album page is (the albums are the standard): the cover, the title and a line of details at the
 * top, the play / shuffle buttons and the menu under them, then numbered rows with their durations, the playing one marked.
 * Removing a title is in its long-press menu; renaming and deleting the playlist are in the menu.
 */
@Composable
fun PlaylistScreen(
    playlistId: String,
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    playlistDetailViewModel: PlaylistDetailViewModel = hiltViewModel(),
) {
    val detail by playlistDetailViewModel.detail.collectAsStateWithLifecycle()
    val reco by playlistDetailViewModel.reco.collectAsStateWithLifecycle()
    val recoRefreshing by playlistDetailViewModel.refreshing.collectAsStateWithLifecycle()
    val menuState = rememberGlassMenuState()
    var menuSorts by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(menuState.isOpen) { if (!menuState.isOpen) menuSorts = false }
    var mode by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(PlaylistMode.Page) }
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    // Set by the menu, read once by the search bar: the keyboard comes when the search is asked for, not each time its bar is back on screen.
    val askKeyboard = remember { booleanArrayOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val isEnglish = LocalIsEnglish.current
    if (deleting) com.ikko.aura.ui.components.ConfirmDialog(
        title = t("Supprimer la playlist ?", "Delete Playlist?"),
        message = t(
            "« ${detail?.name.orEmpty()} » sera supprimée. Ses titres restent dans ta bibliothèque.",
            "“${detail?.name.orEmpty()}” will be deleted. Its songs will stay in your library.",
        ),
        confirmLabel = t("Supprimer", "Delete"),
        onConfirm = { playlistDetailViewModel.delete(); navController.popBackStack() },
        onDismiss = { deleting = false },
    )
    val nowPlayingState = remember(playerViewModel) {
        playerViewModel.uiState.map { playerViewModel.songIdOf(it.currentTrack) to it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = playerViewModel.uiState.value.let { playerViewModel.songIdOf(it.currentTrack) to it.isPlaying },
    )
    val nowPlayingProvider: () -> Pair<String?, Boolean> = remember(nowPlayingState) { { nowPlayingState.value } }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    val context = androidx.compose.ui.platform.LocalContext.current
    val customArtwork by playlistDetailViewModel.customArtwork.collectAsStateWithLifecycle()
    val photoPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        playlistDetailViewModel.setCustomArtwork(uri.toString())
    }
    val m3uScope = androidx.compose.runtime.rememberCoroutineScope()
    val m3uExportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("audio/x-mpegurl"),
    ) { uri ->
        val tracks = detail?.shown.orEmpty()
        if (uri != null && tracks.isNotEmpty()) {
            m3uScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val ok = runCatching {
                    val m3u = com.ikko.aura.data.playlist.M3uCodec.exportM3u(tracks)
                    context.contentResolver.openOutputStream(uri)?.use { it.write(m3u.toByteArray(Charsets.UTF_8)) }
                }.isSuccess
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    com.ikko.aura.ui.components.Notice.say(
                        if (ok) tr("Playlist exportée (.m3u)", "Playlist exported (.m3u)")
                        else tr("Échec de l'export", "Export failed"),
                    )
                }
            }
        }
    }
    val customBitmap by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(null, customArtwork) {
        val uriStr = customArtwork
        if (uriStr.isNullOrBlank()) {
            value = null
            return@produceState
        }
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val uri = android.net.Uri.parse(uriStr)
                val source = android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
                android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    // The page's colours are read from this picture: in graphics memory, its pixels cannot be (it closed the app).
                    decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                    val longest = maxOf(info.size.width, info.size.height)
                    if (longest > 128) {
                        val scale = 128f / longest
                        decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
                    }
                }
            }.getOrNull()
        }
    }
    val autoKey by playlistDetailViewModel.autoKey.collectAsStateWithLifecycle()
    val ambience = autoKey?.let { cardAmbienceOf(it) }
    val playlistIdLong = playlistId.toLongOrNull() ?: -1L
    val mixCoverResId = com.ikko.aura.ui.components.mixCoverForPlaylist(
        playlistIdLong,
        detail?.name.orEmpty(),
        autoKey,
    )
    val mixCoverState by androidx.compose.runtime.produceState(
        initialValue = mixCoverResId?.let { res ->
            val peeked = com.ikko.aura.ui.components.MixPageArtCache.peek(res)
            MixCoverLoad(resId = res, bitmap = peeked, settled = peeked != null)
        } ?: MixCoverLoad(resId = null, bitmap = null, settled = true),
        key1 = mixCoverResId,
    ) {
        val res = mixCoverResId
        if (res == null) {
            value = MixCoverLoad(resId = null, bitmap = null, settled = true)
            return@produceState
        }
        val cached = com.ikko.aura.ui.components.MixPageArtCache.peek(res)
        if (cached != null) {
            value = MixCoverLoad(resId = res, bitmap = cached, settled = true)
            return@produceState
        }
        value = MixCoverLoad(resId = res, bitmap = null, settled = false)
        val decoded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.ikko.aura.ui.components.MixPageArtCache.get(context, res)
        }
        value = MixCoverLoad(resId = res, bitmap = decoded, settled = true)
    }
    val mixCoverBitmap = if (mixCoverResId == null) {
        null
    } else if (mixCoverState.resId == mixCoverResId) {
        mixCoverState.bitmap
    } else {
        com.ikko.aura.ui.components.MixPageArtCache.peek(mixCoverResId)
    }
    val currentCustomBmp = customBitmap
    val mixCoverSettled = mixCoverResId == null || mixCoverBitmap != null ||
        (mixCoverState.resId == mixCoverResId && mixCoverState.settled)
    val awaitingMixCover = mixCoverResId != null && !mixCoverSettled && currentCustomBmp == null
    // Mix playlists take their art from their WebP cover; the others, from their poster or gradient.
    val artwork = if (mixCoverBitmap != null || awaitingMixCover) null else com.ikko.aura.ui.components.mixArtworkForPlaylist(
        playlistIdLong,
        detail?.name.orEmpty(),
        autoKey,
    )
    val poster by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(null, artwork?.poster) {
        val res = artwork?.poster ?: return@produceState
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            android.graphics.BitmapFactory.decodeResource(context.resources, res)
        }
    }
    val cardArt = if (awaitingMixCover) {
        null
    } else {
        mixCoverBitmap ?: poster ?: ambience?.let { rememberMixArt(it, detail?.tracks.orEmpty()) }
    }
    val artSeed = (ambience?.ordinal ?: 0) * 31 + 7
    val firstTrack = detail?.tracks?.firstOrNull()
    var pictureTheme by remember {
        mutableStateOf<com.ikko.aura.ui.components.AlbumTheme?>(
            if (awaitingMixCover) null else com.ikko.aura.ui.components.PictureThemes.peek(currentCustomBmp ?: cardArt)
                // Its first title's, when nothing else is to come that would change them.
                ?: firstTrack?.takeIf { customArtwork.isNullOrBlank() && artwork == null && ambience == null && mixCoverResId == null }
                    ?.let { com.ikko.aura.ui.components.peekAlbumTheme(it) },
        )
    }
    androidx.compose.runtime.LaunchedEffect(currentCustomBmp, cardArt, ambience, firstTrack?.albumId, firstTrack?.artworkUri, detail != null, mixCoverResId, awaitingMixCover) {
        if (awaitingMixCover) return@LaunchedEffect
        val made = when {
            currentCustomBmp != null -> com.ikko.aura.ui.components.PictureThemes.of(currentCustomBmp, seed = 42)
            cardArt != null && (mixCoverBitmap != null || ambience != null || artwork != null) ->
                com.ikko.aura.ui.components.PictureThemes.of(cardArt, seed = artSeed)
            firstTrack != null -> com.ikko.aura.ui.components.buildAlbumTheme(context, firstTrack)
            detail != null -> com.ikko.aura.ui.components.AlbumTheme.Neutral
            else -> null
        }
        if (made != null) pictureTheme = made
    }
    val theme = pictureTheme
    val localPageThemeState = remember { mutableStateOf(theme) }
    androidx.compose.runtime.SideEffect {
        if (localPageThemeState.value != theme) localPageThemeState.value = theme
    }
    com.ikko.aura.ui.components.TellsWindow(theme)
    com.ikko.aura.ui.components.HoldsPageColours(theme)
    val hero = com.ikko.aura.ui.components.LocalHero.current
    val pageEnd = com.ikko.aura.ui.components.LocalWindowPageEnd.current
    com.ikko.aura.PageBackHandler(
        follows = { mode == PlaylistMode.Page && hero.windowed && pageEnd != null && hero.window.end === pageEnd },
    ) {
        // Out of the search, or of the arranging, before out of the page.
        if (mode != PlaylistMode.Page) {
            mode = PlaylistMode.Page
            return@PageBackHandler
        }
        navController.currentBackStackEntry.let { hero.leave(it?.id, it?.destination?.route, it?.arguments) }
        navController.popBackStack()
    }
    val listState = rememberLazyListState()
    com.ikko.aura.ui.components.TrackScrollPace { listState.isScrollInProgress }
    com.ikko.aura.ui.components.TellsWindowHead(listState)
    // The search and the arranging take the header's place, at the top of the list; the page comes back from its top.
    val lastMode = remember { arrayOf(mode) }
    if (lastMode[0] != mode) {
        lastMode[0] = mode
        query = ""
        androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { listState.requestScrollToItem(0) }
    }
    val accent = rememberUpdatedState(theme?.accent ?: AuraColors.TextPrimary.copy(alpha = 0.9f))

    detail?.smart?.takeIf { editingRule }?.let { rule ->
        com.ikko.aura.ui.components.CreatePlaylistDialog(
            onDismiss = { editingRule = false },
            onCreate = { _, _ -> },
            onCreateSmart = { _, _, changed ->
                editingRule = false
                playlistDetailViewModel.setRule(changed)
            },
            countOf = playlistDetailViewModel::smartCount,
            editing = rule,
        )
    }

    val pageInk = com.ikko.aura.ui.theme.rememberPageVibrantInk(localPageThemeState)
    androidx.compose.runtime.CompositionLocalProvider(LocalPageTheme provides localPageThemeState, com.ikko.aura.ui.theme.LocalVibrantInk provides pageInk) {
    MediaContextHost(navController = navController, playerViewModel = playerViewModel) { menu ->
        GradientScreenScaffold(applyStatusBarInset = false) {
            val current = detail
            if (current == null) {
                Box(modifier = Modifier.fillMaxSize())
                return@GradientScreenScaffold
            }
            val resolvedTheme = theme ?: com.ikko.aura.ui.components.AlbumTheme.Neutral
            val isFavorites = current.id == FAVORITES_PLAYLIST_ID
            val displayName = localizedPlaylistName(current.id, current.name, autoKey = autoKey, isEnglish = isEnglish).trim()
            val markSpace = remember(current.tracks) { com.ikko.aura.ui.components.hasSongMarks(current.tracks) }
            val meta = remember(current.tracks, isEnglish) {
                val count = formatTrackCount(current.tracks.size, isEnglish)
                val length = com.ikko.aura.util.durationWords(current.tracks.sumOf { it.durationMs })
                if (current.tracks.isEmpty()) count else "$count · $length"
            }

            val groundArrival = com.ikko.aura.ui.components.rememberHeroGround()
            // Stage track rows 1 per frame during opening (matching AlbumScreen) so Frame 1 only builds the header + ActionBar.
            val rowsBuiltState = com.ikko.aura.ui.components.rememberRowsBuilt()
            val mixBgResId = remember(playlistIdLong, current.name, autoKey, currentCustomBmp) {
                if (currentCustomBmp != null) null
                else com.ikko.aura.ui.components.mixBgForPlaylist(playlistIdLong, current.name, autoKey)
            }
            val editorialMix = mixBgResId != null
            val mixHeroBitmapState = androidx.compose.runtime.produceState<android.graphics.Bitmap?>(
                initialValue = mixBgResId?.let { com.ikko.aura.ui.components.MixPageArtCache.peekFadedHero(it) },
                key1 = mixBgResId,
                key2 = theme != null,
            ) {
                val res = mixBgResId ?: return@produceState
                com.ikko.aura.ui.components.MixPageArtCache.peekFadedHero(res)?.let {
                    value = it
                    return@produceState
                }
                val lit = theme ?: return@produceState
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    com.ikko.aura.ui.components.MixPageArtCache.getFadedHero(context, res, lit)
                }
            }
            val likedIdsState = playerViewModel.favoriteTrackIds.collectAsStateWithLifecycle()
            val likedProvider: () -> Set<String> = remember(likedIdsState) { { likedIdsState.value } }
            val mixHeroBitmap = mixHeroBitmapState.value
            val mixHeroBackdrop = rememberLayerBackdrop()
            val hasMixBackdrop = editorialMix && mixHeroBitmap != null
            // Keep ActionBar's glass buttons settled while the header scrolls off-screen (matching AlbumScreen),
            // but wait until the editorial mix theme, hero bitmap AND mixHeroBackdrop (version > 0) are ready
            // before freezing so glass buttons always bake the true mix wave before heroRise(1) reveals them.
            val parentGlassSettle = com.ikko.aura.ui.components.backdrop.LocalGlassSettle.current
            val headerGlassSettle = remember { com.ikko.aura.ui.components.backdrop.GlassSettle() }
            androidx.compose.runtime.LaunchedEffect(listState, parentGlassSettle, editorialMix, mixHeroBackdrop) {
                var warmed = !editorialMix
                androidx.compose.runtime.snapshotFlow {
                    val ready = !editorialMix || (
                        localPageThemeState.value != null &&
                            mixHeroBitmapState.value != null &&
                            mixHeroBackdrop.version > 0
                        )
                    val wantFreeze = (parentGlassSettle?.isFrozen == true) ||
                        // Over a mix's picture the glass follows it as the page scrolls; elsewhere what it shows moves with it, and it is held.
                        (!editorialMix && listState.firstVisibleItemIndex == 0 && listState.isScrollInProgress)
                    ready to wantFreeze
                }.collect { (ready, wantFreeze) ->
                    if (!ready) {
                        headerGlassSettle.heroFrozen = false
                    } else {
                        if (!warmed) {
                            headerGlassSettle.heroFrozen = false
                            androidx.compose.runtime.withFrameNanos { }
                            androidx.compose.runtime.withFrameNanos { }
                            warmed = true
                        }
                        headerGlassSettle.heroFrozen = wantFreeze
                    }
                }
            }
            val groundReady = !editorialMix || (theme != null && mixHeroBitmap != null)
            val groundLate = remember(mixBgResId) { !groundReady }
            val heroNow = com.ikko.aura.ui.components.LocalHero.current
            val mixGroundReveal = androidx.compose.animation.core.animateFloatAsState(
                targetValue = if (groundReady) 1f else 0f,
                // At once while the page is on its way: see comesIn.
                animationSpec = if (androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { heroNow.window.moving }) androidx.compose.animation.core.snap()
                else androidx.compose.animation.core.tween(220),
                label = "mix-ground-reveal",
            )
            val combinedGroundArrival = remember(groundArrival, mixGroundReveal) {
                object : androidx.compose.runtime.State<Float> {
                    override val value: Float get() = groundArrival.value * mixGroundReveal.value
                }
            }
            val mixArtistsPreview = remember(current.tracks, editorialMix) {
                if (!editorialMix || current.tracks.isEmpty()) ""
                else current.tracks
                    .map { com.ikko.aura.reco.ArtistNames.primary(it.artist) }
                    .filter {
                        it.isNotBlank() &&
                            !it.equals("Artiste inconnu", ignoreCase = true) &&
                            !it.equals("Unknown Artist", ignoreCase = true) &&
                            !it.equals("Unknown", ignoreCase = true)
                    }
                    .distinctBy { com.ikko.aura.reco.ArtistNames.key(it) }
                    .take(3)
                    .joinToString(", ")
            }
            val alwaysFull = remember {
                object : androidx.compose.runtime.State<Float> {
                    override val value: Float get() = 1f
                }
            }
            val stretchScope = androidx.compose.runtime.rememberCoroutineScope()
            val pullAnim = remember { androidx.compose.animation.core.Animatable(0f) }
            val maxPullPx = with(androidx.compose.ui.platform.LocalDensity.current) { 180.dp.toPx() }
            val maxBottomPullPx = with(androidx.compose.ui.platform.LocalDensity.current) { 130.dp.toPx() }
            val maxFlingBumpPx = with(androidx.compose.ui.platform.LocalDensity.current) { 52.dp.toPx() }
            androidx.compose.runtime.LaunchedEffect(pullAnim, maxPullPx, maxBottomPullPx) {
                pullAnim.updateBounds(lowerBound = -maxBottomPullPx, upperBound = maxPullPx)
            }
            val settleSpring = remember {
                androidx.compose.animation.core.spring<Float>(
                    dampingRatio = 0.88f,
                    stiffness = 210f,
                    visibilityThreshold = 0.25f,
                )
            }
            val stretchyNestedScroll = remember(listState, hasMixBackdrop, maxPullPx, maxBottomPullPx, maxFlingBumpPx, settleSpring) {
                object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
                    override fun onPreScroll(
                        available: androidx.compose.ui.geometry.Offset,
                        source: androidx.compose.ui.input.nestedscroll.NestedScrollSource,
                    ): androidx.compose.ui.geometry.Offset {
                        if (!hasMixBackdrop) return androidx.compose.ui.geometry.Offset.Zero
                        val cur = pullAnim.value
                        if (source == androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput &&
                            available.y > 0f &&
                            !listState.canScrollBackward &&
                            cur >= 0f
                        ) {
                            val resistance = 1f / (1f + (cur / maxPullPx) * 2.1f)
                            val next = (cur + available.y * 0.58f * resistance).coerceIn(0f, maxPullPx)
                            stretchScope.launch { pullAnim.snapTo(next) }
                            return androidx.compose.ui.geometry.Offset(0f, available.y)
                        }
                        if (source == androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput &&
                            available.y < 0f &&
                            !listState.canScrollForward &&
                            cur <= 0f
                        ) {
                            val resistance = 1f / (1f + (-cur / maxBottomPullPx) * 2.1f)
                            val next = (cur + available.y * 0.52f * resistance).coerceIn(-maxBottomPullPx, 0f)
                            stretchScope.launch { pullAnim.snapTo(next) }
                            return androidx.compose.ui.geometry.Offset(0f, available.y)
                        }
                        if (available.y < 0f && cur > 0f) {
                            val next = (cur + available.y).coerceAtLeast(0f)
                            val consumedY = next - cur
                            stretchScope.launch { pullAnim.snapTo(next) }
                            return androidx.compose.ui.geometry.Offset(0f, consumedY)
                        }
                        if (available.y > 0f && cur < 0f) {
                            val next = (cur + available.y).coerceAtMost(0f)
                            val consumedY = next - cur
                            stretchScope.launch { pullAnim.snapTo(next) }
                            return androidx.compose.ui.geometry.Offset(0f, consumedY)
                        }
                        return androidx.compose.ui.geometry.Offset.Zero
                    }

                    override fun onPostScroll(
                        consumed: androidx.compose.ui.geometry.Offset,
                        available: androidx.compose.ui.geometry.Offset,
                        source: androidx.compose.ui.input.nestedscroll.NestedScrollSource,
                    ): androidx.compose.ui.geometry.Offset {
                        if (!hasMixBackdrop) return androidx.compose.ui.geometry.Offset.Zero
                        if (source != androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput) {
                            return androidx.compose.ui.geometry.Offset.Zero
                        }
                        val cur = pullAnim.value
                        if (available.y > 0f && !listState.canScrollBackward) {
                            val resistance = 1f / (1f + (cur.coerceAtLeast(0f) / maxPullPx) * 2.1f)
                            val next = (cur + available.y * 0.58f * resistance).coerceIn(0f, maxPullPx)
                            stretchScope.launch { pullAnim.snapTo(next) }
                            return androidx.compose.ui.geometry.Offset(0f, available.y)
                        }
                        if (available.y < 0f && !listState.canScrollForward) {
                            val resistance = 1f / (1f + ((-cur).coerceAtLeast(0f) / maxBottomPullPx) * 2.1f)
                            val next = (cur + available.y * 0.52f * resistance).coerceIn(-maxBottomPullPx, 0f)
                            stretchScope.launch { pullAnim.snapTo(next) }
                            return androidx.compose.ui.geometry.Offset(0f, available.y)
                        }
                        return androidx.compose.ui.geometry.Offset.Zero
                    }

                    override suspend fun onPreFling(available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
                        if (pullAnim.value != 0f) {
                            val initV = (available.y * 0.36f).coerceIn(-maxFlingBumpPx * 18f, maxFlingBumpPx * 18f)
                            stretchScope.launch {
                                pullAnim.animateTo(0f, settleSpring, initialVelocity = initV)
                            }
                            return androidx.compose.ui.unit.Velocity(0f, available.y)
                        }
                        return androidx.compose.ui.unit.Velocity.Zero
                    }

                    override suspend fun onPostFling(
                        consumed: androidx.compose.ui.unit.Velocity,
                        available: androidx.compose.ui.unit.Velocity,
                    ): androidx.compose.ui.unit.Velocity {
                        if (!hasMixBackdrop) return androidx.compose.ui.unit.Velocity.Zero
                        val atTopBounce = available.y > 120f && !listState.canScrollBackward
                        val atBottomBounce = available.y < -120f && !listState.canScrollForward
                        if (pullAnim.value != 0f || atTopBounce || atBottomBounce) {
                            val initV = if (atTopBounce || atBottomBounce) {
                                (available.y * 0.36f).coerceIn(-maxFlingBumpPx * 20f, maxFlingBumpPx * 20f)
                            } else {
                                0f
                            }
                            stretchScope.launch {
                                pullAnim.animateTo(0f, settleSpring, initialVelocity = initV)
                            }
                            return androidx.compose.ui.unit.Velocity(0f, available.y)
                        }
                        return androidx.compose.ui.unit.Velocity.Zero
                    }
                }
            }
            // The mix's picture goes up with the list, and swells when it is pulled: these very values, for it and for the glass that shows it.
            val mixHeroHeight = com.ikko.aura.ui.components.designUnit() * 1080f * (mixHeroBitmap?.let { it.height / it.width.toFloat() } ?: 0.69f)
            val mixHeroPx = with(androidx.compose.ui.platform.LocalDensity.current) { mixHeroHeight.toPx() }
            val headerPx = remember { androidx.compose.runtime.mutableIntStateOf(0) }
            val firstRowPx = remember { intArrayOf(0) }
            val mixScroll: () -> Float = remember(listState, mixHeroPx) {
                {
                    val index = listState.firstVisibleItemIndex
                    if (index == 1) androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation {
                        listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 1 }?.let { firstRowPx[0] = it.size }
                    }
                    com.ikko.aura.ui.components.HeroPhotoBackdrop.goneBy(
                        index, if (index <= 2) listState.firstVisibleItemScrollOffset else 0, headerPx.intValue, mixHeroPx, firstRowPx[0],
                    )
                }
            }
            val mixInView by remember(mixScroll, mixHeroPx) { androidx.compose.runtime.derivedStateOf { mixScroll() < mixHeroPx } }
            val mixPull: () -> Float = remember(listState, pullAnim) {
                { if (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) pullAnim.value.coerceAtLeast(0f) else 0f }
            }
            val pageGlass = com.ikko.aura.ui.components.rememberPageGlass(resolvedTheme)
            val pageColours = com.ikko.aura.ui.components.rememberThemeBackdrop(resolvedTheme)
            val barRest = remember(hero) { com.ikko.aura.ui.components.backdrop.GlassRest { hero.phase != com.ikko.aura.ui.components.HeroPhase.Idle } }
            val mixGlass = remember(pageColours, mixHeroBackdrop, barRest, mixScroll, mixPull) {
                com.ikko.aura.ui.components.HeroPhotoBackdrop(
                    ground = pageColours, photo = mixHeroBackdrop, rest = barRest, shown = { mixHeroBitmapState.value != null }, scroll = mixScroll, pull = mixPull,
                )
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .suppressEdgeBackRipple()
                    .then(if (hasMixBackdrop) Modifier.nestedScroll(stretchyNestedScroll) else Modifier)
                    .heroRipple(pageKey = "playlist:$playlistId")
                    .heroPageOut(),
            ) {
            // Put the arrival fade OUTSIDE layerBackdrop with coerceAtLeast(0.001f) so Compose never skips
            // drawing layerBackdrop at alpha=0 on Frame 0: mixHeroBackdrop immediately records the 100%
            // full-color resting wave (version > 0) while remaining visually invisible (0.001*255 = 0/255).
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (hasMixBackdrop) {
                            alpha = combinedGroundArrival.value.coerceAtLeast(0.001f)
                            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                        }
                    },
            ) {
            AlbumGround(
                ground = resolvedTheme.deep,
                listState = listState,
                arrival = if (hasMixBackdrop) alwaysFull else combinedGroundArrival,
            )
            if (hasMixBackdrop) {
                val heroBmp = remember(mixHeroBitmap) { mixHeroBitmap.asImageBitmap() }
                // It goes up with the page, whole, as an artist's photo does; its foot melts into the page's colours (see PhotoFoot.bake).
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(mixHeroHeight)
                        .align(Alignment.TopCenter)
                        .onGloballyPositioned { mixGlass.place.frame = it }
                        .windowPicture()
                        .graphicsLayer {
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
                            val scale = com.ikko.aura.ui.components.HeroPhotoBackdrop.zoomOf(mixPull(), size.height)
                            scaleX = scale
                            scaleY = scale
                            translationY = if (scale == 1f) -mixScroll() else 0f
                            alpha = if (mixInView) 1f else 0f
                        }
                        // What the glass of the buttons reads: the picture as it is here, before the page moves it.
                        .layerBackdrop(mixHeroBackdrop),
                ) {
                    androidx.compose.foundation.Image(
                        bitmap = heroBmp,
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            }
            // What is listed: the songs in the page's order, those the search finds, or the order being made.
            val found by androidx.compose.runtime.produceState(current.shown, current.shown, query) {
                value = if (query.isBlank()) current.shown else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    current.shown.filter { com.ikko.aura.ui.screens.library.matchesLibraryQuery(query, it.title, it.artist, it.album) }
                }
            }
            val tracksNow = rememberUpdatedState(current.tracks)
            var arranged by remember(mode) {
                mutableStateOf<List<String>>(if (mode == PlaylistMode.Reorder) current.tracks.map { it.id } else emptyList())
            }
            val rows = when (mode) {
                PlaylistMode.Page -> current.shown
                PlaylistMode.Search -> if (query.isBlank()) current.shown else found
                PlaylistMode.Reorder -> remember(arranged, current.tracks) { com.ikko.aura.data.playlist.arrangedBy(arranged, current.tracks) }
            }
            val reorder = com.ikko.aura.ui.components.rememberListReorder(
                listState,
                move = { id, by ->
                    val ids = com.ikko.aura.data.playlist.arrangedBy(arranged, tracksNow.value).mapTo(ArrayList()) { it.id }
                    val from = ids.indexOf(id)
                    val to = (from + by).coerceIn(0, ids.lastIndex.coerceAtLeast(0))
                    if (from < 0 || to == from) 0 else {
                        ids.add(to, ids.removeAt(from))
                        arranged = ids
                        to - from
                    }
                },
                onDrop = { playlistDetailViewModel.reorder(arranged) },
            )
            val activeHeaderBackdrop: com.ikko.aura.ui.components.backdrop.Backdrop = if (hasMixBackdrop) mixGlass else pageGlass
            LazyColumn(
                state = listState,
                modifier = Modifier
                    // First of the element: elsewhere the list stays marked as moved for good once pulled, and every scroll pays for it.
                    .graphicsLayer {
                        translationY = pullAnim.value
                    }
                    .fillMaxSize(),
                contentPadding = PaddingValues(bottom = LocalPlayerPillHeight.current + 12.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
                userScrollEnabled = reorder.held == null,
                flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
                overscrollEffect = if (hasMixBackdrop) com.ikko.aura.ui.components.rememberGlideEdgeBelow(listState) else androidx.compose.foundation.rememberOverscrollEffect(),
            ) {
                val rowsBuilt = rowsBuiltState.value
                if (mode != PlaylistMode.Page) item(key = "tools", contentType = "tools") {
                    androidx.compose.runtime.CompositionLocalProvider(
                        com.ikko.aura.ui.components.LocalAuraBackdrop provides activeHeaderBackdrop,
                        com.ikko.aura.ui.components.LocalWispBackdrop provides activeHeaderBackdrop,
                    ) {
                        Box(Modifier.onSizeChanged { headerPx.intValue = it.height }) {
                            PlaylistTools(mode, query, askKeyboard, onQuery = { query = it }, onClose = { mode = PlaylistMode.Page }, top = statusTop)
                        }
                    }
                }
                if (mode == PlaylistMode.Page) item(key = "header", contentType = "header") {
                    androidx.compose.runtime.CompositionLocalProvider(
                        com.ikko.aura.ui.components.backdrop.LocalGlassSettle provides headerGlassSettle,
                        com.ikko.aura.ui.components.LocalAuraBackdrop provides activeHeaderBackdrop,
                        com.ikko.aura.ui.components.LocalWispBackdrop provides activeHeaderBackdrop,
                        com.ikko.aura.ui.components.backdrop.LocalGlassRest provides (if (hasMixBackdrop) barRest else null),
                    ) {
                    val u = com.ikko.aura.ui.components.designUnit()
                    // Mix pages use Wisp's full-bleed editorial header (no square cover card); regular playlists stay unchanged.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged { headerPx.intValue = it.height }
                            .padding(
                                start = u * 40f,
                                end = u * 40f,
                                top = if (editorialMix) statusTop + HEADER_TOP_BELOW_STATUS + u * 24f else statusTop + HEADER_TOP_BELOW_STATUS,
                                // The first cover's own room in its row is all there is under the buttons' line.
                                bottom = 0.dp,
                            ),
                    ) {
                        val heroKey = "playlist:$playlistId"
                        val heroNameStyle = androidx.compose.ui.text.TextStyle(
                            fontFamily = com.ikko.aura.ui.theme.AuraFontFamily, fontWeight = FontWeight.ExtraBold,
                            fontSize = com.ikko.aura.ui.components.designSp(TextScale.PAGE),
                            lineHeight = com.ikko.aura.ui.components.designSp(74f),
                            letterSpacing = com.ikko.aura.ui.components.designSp(TextScale.PAGE * -0.02f),
                        )
                        val heroKindStyle = androidx.compose.ui.text.TextStyle(
                            fontFamily = com.ikko.aura.ui.theme.AuraFontFamily, fontWeight = FontWeight.Bold,
                            fontSize = com.ikko.aura.ui.components.designSp(TextScale.NAME),
                            lineHeight = com.ikko.aura.ui.components.designSp(48f),
                        )
                        val kindText = when {
                            editorialMix && mixArtistsPreview.isNotEmpty() -> mixArtistsPreview
                            current.smart != null -> t("Playlist intelligente", "Smart Playlist")
                            else -> "Playlist"
                        }
                        val kindColor = com.ikko.aura.ui.theme.vibrantSubtitle(androidx.compose.ui.graphics.lerp(rememberPlayerAccent(), Color.White, 0.55f))
                        val nameInk = com.ikko.aura.ui.theme.vibrantTitle(Color.White).let { it.copy(alpha = it.alpha * 0.84f) }
                        val metaInk = com.ikko.aura.ui.theme.vibrantMeta(Color.White.copy(alpha = 0.78f))
                        if (editorialMix) {
                            Column(
                                modifier = Modifier.fillMaxWidth().heroRise(0),
                                verticalArrangement = Arrangement.spacedBy(u * 8f),
                            ) {
                                Text(
                                    text = displayName,
                                    style = heroNameStyle.copy(color = nameInk),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .offset(x = (-1.5).dp)
                                        .windowTitle(heroNameStyle)
                                        .heroTarget(
                                            heroKey,
                                            text = com.ikko.aura.ui.components.HeroText(displayName, androidx.compose.ui.geometry.Rect.Zero, heroNameStyle, nameInk, maxLines = 2),
                                        ),
                                )
                                Text(
                                    text = kindText,
                                    style = heroKindStyle.copy(color = kindColor),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.heroTarget(
                                        heroKey,
                                        isSub = true,
                                        text = com.ikko.aura.ui.components.HeroText(kindText, androidx.compose.ui.geometry.Rect.Zero, heroKindStyle, kindColor),
                                    ),
                                )
                                Text(
                                    text = meta,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = com.ikko.aura.ui.components.designSp(TextScale.SUB),
                                    lineHeight = com.ikko.aura.ui.components.designSp(40f),
                                    color = metaInk,
                                    maxLines = 1,
                                )
                            }
                        } else Row(
                            modifier = Modifier.heroRise(0),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val coverModifier = Modifier
                                .heroTarget(heroKey, radiusPx = with(androidx.compose.ui.platform.LocalDensity.current) { 8.dp.toPx() })
                                .windowPicture()
                                .size(u * 240f)
                            val shownArt = currentCustomBmp ?: cardArt
                            if (shownArt != null) {
                                androidx.compose.foundation.Image(
                                    bitmap = remember(shownArt) { shownArt.asImageBitmap() },
                                    contentDescription = displayName,
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                    modifier = coverModifier.clip(AuraShapes.AlbumCover),
                                )
                            } else if (firstTrack != null) {
                                AlbumArt(
                                    uri = firstTrack.artworkUri,
                                    contentDescription = displayName,
                                    shape = AuraShapes.AlbumCover,
                                    modifier = coverModifier,
                                    targetSizeDp = u * 240f,
                                    cacheKey = firstTrack.albumId.toString(),
                                )
                            } else {
                                Box(coverModifier.clip(AuraShapes.AlbumCover).background(Color.White.copy(alpha = 0.10f)))
                            }
                            Spacer(Modifier.width(u * 40f))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(u * 6f)) {
                                // heroTarget reads c.size.width directly in layout; no mutableIntStateOf needed (avoids Frame-2 header recomposition).
                                Text(
                                    text = displayName,
                                    style = heroNameStyle.copy(color = nameInk),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .offset(x = (-1.5).dp)
                                        .windowTitle(heroNameStyle)
                                        .heroTarget(
                                            heroKey,
                                        text = com.ikko.aura.ui.components.HeroText(displayName, androidx.compose.ui.geometry.Rect.Zero, heroNameStyle, nameInk, maxLines = 2),
                                    ),
                                )
                                Text(
                                    text = kindText,
                                    style = heroKindStyle.copy(color = kindColor),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.heroTarget(
                                        heroKey,
                                        isSub = true,
                                        text = com.ikko.aura.ui.components.HeroText(kindText, androidx.compose.ui.geometry.Rect.Zero, heroKindStyle, kindColor),
                                    ),
                                )
                                Text(
                                    text = meta,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = com.ikko.aura.ui.components.designSp(TextScale.SUB),
                                    lineHeight = com.ikko.aura.ui.components.designSp(40f),
                                    color = metaInk,
                                    maxLines = 1,
                                )
                            }
                        }
                        // A recommended playlist says when it was made, and can be made again now: the listener's
                        // answers and the profile are kept.
                        reco?.let { page ->
                            val updated = remember(page.updatedAtMs, isEnglish) {
                                if (page.updatedAtMs > 0) {
                                    val formatted = java.time.Instant.ofEpochMilli(page.updatedAtMs)
                                        .atZone(java.time.ZoneId.systemDefault())
                                        .format(if (isEnglish) UPDATED_DATE_FORMAT_EN else UPDATED_DATE_FORMAT)
                                    if (isEnglish) "Updated $formatted" else "Mis à jour le $formatted"
                                } else {
                                    if (isEnglish) "Not updated yet" else "Pas encore mis à jour"
                                }
                            }
                            val statusSuffix = when (page.status) {
                                "unavailable" -> t(" · sources indisponibles, liste conservée", " · sources unavailable, list kept")
                                else -> if (page.status.startsWith("kept")) t(" · pas assez de nouveautés, liste conservée", " · not enough new tracks, list kept") else ""
                            }
                            Row(
                                modifier = Modifier
                                    .padding(top = u * 24f)
                                    .heroRise(0),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(u * 20f),
                            ) {
                                Text(
                                    text = updated + statusSuffix,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = com.ikko.aura.ui.components.designSp(30f),
                                    lineHeight = com.ikko.aura.ui.components.designSp(36f),
                                    color = Color.White.copy(alpha = 0.7f),
                                    modifier = Modifier.weight(1f, fill = false),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (recoRefreshing) t("Mise à jour…", "Updating…") else t("Actualiser", "Refresh"),
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = com.ikko.aura.ui.components.designSp(30f),
                                    lineHeight = com.ikko.aura.ui.components.designSp(36f),
                                    color = Color.White,
                                    modifier = Modifier
                                        .clip(androidx.compose.foundation.shape.CircleShape)
                                        .clickable(enabled = !recoRefreshing) { playlistDetailViewModel.refresh() }
                                        .padding(horizontal = u * 6f, vertical = u * 6f),
                                )
                            }
                        }
                        androidx.compose.animation.AnimatedVisibility(
                            visible = renaming,
                            enter = androidx.compose.animation.expandVertically(
                                androidx.compose.animation.core.spring(dampingRatio = 0.88f, stiffness = 480f),
                            ) + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180)),
                            exit = androidx.compose.animation.shrinkVertically(
                                androidx.compose.animation.core.tween(180, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                            ) + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)),
                        ) {
                            RenameField(
                                initialName = current.name,
                                onConfirm = { name -> playlistDetailViewModel.rename(name); renaming = false },
                                onCancel = { renaming = false },
                            )
                        }
                        Spacer(Modifier.height(if (editorialMix) u * 32f else u * 40f))
                        val hasTracks = current.tracks.isNotEmpty()
                        val isPlaylistFavorite by playlistDetailViewModel.isFavorite.collectAsStateWithLifecycle()
                        // Show the more button on all editorial mixes (even Favorites) so the ActionBar stays consistent.
                        if (hasTracks || !isFavorites) com.ikko.aura.ui.components.ActionBar(
                            online = false,
                            onSource = {},
                            source = false,
                            playback = hasTracks,
                            favorite = if (isFavorites) null else isPlaylistFavorite,
                            onFavorite = playlistDetailViewModel::toggleFavorite,
                            onShuffle = { playerViewModel.playShuffled(current.shown, context = autoKey, shortcut = playlistIdLong.takeIf { it != -1L }?.let(com.ikko.aura.data.RecentShortcutKey::playlist)) },
                            onPlay = { playerViewModel.playQueue(current.shown, 0, context = autoKey, shortcut = playlistIdLong.takeIf { it != -1L }?.let(com.ikko.aura.data.RecentShortcutKey::playlist)) },
                            // Its glass is taken as if it were already at rest: taken where it stood on its way up, it wore another part of the
                            // picture until the page had arrived, then jumped to its own. Before the picture is there, the buttons wait for it.
                            modifier = Modifier.glassRestAround(barRest, Modifier.heroRise(1)).then(
                                if (editorialMix && groundLate) Modifier.graphicsLayer { alpha = mixGroundReveal.value.coerceAtLeast(0.001f) } else Modifier,
                            ),
                            add = if (isFavorites && !editorialMix && !hasTracks) null else ({
                                Box(Modifier.glassMenuAnchor(menuState)) {
                                    com.ikko.aura.ui.components.MoreButton(onClick = { menuState.open() })
                                    DesignMenu(state = menuState, shade = 0.24f) {
                                        if (menuSorts) {
                                            DesignMenuRow(t("Trier par", "Sort By"), { menuSorts = false }, iconName = "chevron_left", keepOpen = true)
                                            DesignMenuDivider()
                                            com.ikko.aura.data.playlist.PlaylistSort.entries.forEach { sort ->
                                                DesignMenuRow(
                                                    label = playlistSortLabel(sort, current.smart != null, isEnglish),
                                                    onClick = {
                                                        menuState.close()
                                                        playlistDetailViewModel.setSort(sort)
                                                    },
                                                    selected = current.sort == sort,
                                                )
                                            }
                                            return@DesignMenu
                                        }
                                        if (current.tracks.size > 1) {
                                            DesignMenuRow(t("Rechercher", "Search"), { menuState.close(); askKeyboard[0] = true; mode = PlaylistMode.Search }, icon = CupertinoIcons.Search)
                                            DesignMenuRow(
                                                t("Trier par", "Sort By"),
                                                { menuSorts = true },
                                                icon = CupertinoIcons.Sort,
                                                subtitle = if (current.sort == com.ikko.aura.data.playlist.PlaylistSort.MANUAL) null else playlistSortLabel(current.sort, current.smart != null, isEnglish),
                                                chevron = true,
                                                keepOpen = true,
                                            )
                                            // A mix is made again every week, a smart playlist all the time: an order given to them would not last.
                                            if (autoKey == null && current.smart == null) {
                                                DesignMenuRow(t("Réorganiser", "Reorder"), { menuState.close(); mode = PlaylistMode.Reorder }, icon = CupertinoIcons.DragHandle)
                                            }
                                            DesignMenuDivider()
                                        }
                                        if (isFavorites) {
                                            if (hasTracks) {
                                                DesignMenuRow(
                                                    label = t("Lire ensuite", "Play Next"),
                                                    onClick = {
                                                        menuState.close()
                                                        playerViewModel.playNext(current.shown)
                                                    },
                                                    icon = CupertinoIcons.PlayNext,
                                                )
                                                DesignMenuRow(
                                                    label = t("Ajouter à la file d'attente", "Add to Queue"),
                                                    onClick = {
                                                        menuState.close()
                                                        playerViewModel.addToQueue(current.shown)
                                                    },
                                                    icon = CupertinoIcons.Queue,
                                                )
                                            }
                                        }
                                        if (!isFavorites) {
                                            DesignMenuRow(
                                                label = if (isPlaylistFavorite) t("Retirer des favoris", "Remove from Favorites") else t("Ajouter aux favoris", "Add to Favorites"),
                                                onClick = {
                                                    menuState.close()
                                                    playlistDetailViewModel.toggleFavorite()
                                                },
                                                icon = if (isPlaylistFavorite) CupertinoIcons.StarFilled else CupertinoIcons.Star,
                                            )
                                        }
                                        val menuActive = menuState.isOpen || menuState.visible
                                        val toDownload = if (menuActive) current.shown.filter { com.ikko.aura.source.ytm.YtmLibrary.isStreamed(it) && playerViewModel.downloadStates.value[it.id]?.onDevice != true } else emptyList()
                                        if (toDownload.isNotEmpty()) DesignMenuRow(
                                            label = t("Télécharger la playlist", "Download Playlist"),
                                            subtitle = formatTrackCount(toDownload.size, isEnglish),
                                            onClick = { menuState.close(); playerViewModel.downloadBest(toDownload) },
                                            icon = CupertinoIcons.ArrowDownCircle,
                                        )
                                        val isPersonal = autoKey == null && !isFavorites
                                        if (hasTracks) {
                                            DesignMenuDivider()
                                            DesignMenuRow(
                                                label = t("Exporter (.m3u)", "Export (.m3u)"),
                                                onClick = {
                                                    menuState.close()
                                                    val safeName = current.name.replace(Regex("[^a-zA-Z0-9_-]+"), "_").ifBlank { "playlist" }
                                                    m3uExportLauncher.launch("$safeName.m3u")
                                                },
                                                icon = CupertinoIcons.Share,
                                            )
                                        }
                                        if (isPersonal) {
                                            DesignMenuDivider()
                                            DesignMenuRow(
                                                label = t("Changer la pochette", "Change Cover"),
                                                onClick = {
                                                    menuState.close()
                                                    photoPicker.launch(arrayOf("image/*"))
                                                },
                                                icon = CupertinoIcons.Album,
                                            )
                                            if (customArtwork != null) {
                                                DesignMenuRow(
                                                    label = t("Retirer la pochette", "Remove Cover"),
                                                    onClick = {
                                                        menuState.close()
                                                        playlistDetailViewModel.setCustomArtwork(null)
                                                    },
                                                    icon = CupertinoIcons.Delete,
                                                )
                                            }
                                        }
                                        // A mix is made again by itself: a name or a removal would not last.
                                        if (isPersonal) {
                                            DesignMenuDivider()
                                            if (current.smart != null) {
                                                DesignMenuRow(t("Modifier la règle", "Edit Rule"), { menuState.close(); editingRule = true }, icon = CupertinoIcons.AutoAwesome)
                                            }
                                            DesignMenuRow(t("Renommer", "Rename"), { menuState.close(); renaming = true }, icon = CupertinoIcons.Pencil)
                                            DesignMenuRow(
                                                t("Supprimer la playlist", "Delete Playlist"),
                                                {
                                                    menuState.close()
                                                    deleting = true
                                                },
                                                icon = CupertinoIcons.Delete,
                                                danger = true,
                                            )
                                        }
                                    }
                                }
                            }),
                        )
                        // As on an album's page: the mark of the song playing, on the first row, does not touch the line under the buttons.
                        Spacer(Modifier.height(u * com.ikko.aura.ui.components.NumberRowSize.FIRST_GAP))
                    }
                    }
                }
                if (current.tracks.isEmpty() && current.unavailable.isEmpty()) {
                    item(key = "empty", contentType = "empty") {
                        Text(
                            text = if (current.smart != null) t("Aucun titre pour le moment", "No songs yet")
                            else if (isFavorites) t("Touche l'étoile dans le lecteur", "Tap the star in the player")
                            else t("Ajoute des titres depuis un album", "Add songs from an album"),
                            style = MaterialTheme.typography.bodyLarge,
                            color = AuraColors.TextSecondary,
                            modifier = Modifier
                                .heroRise(2)
                                .padding(horizontal = com.ikko.aura.ui.components.designUnit() * 40f, vertical = 24.dp),
                        )
                    }
                }
                itemsIndexed(
                    if (rowsBuilt < rows.size) rows.subList(0, rowsBuilt) else rows,
                    key = { _, track -> track.id },
                    contentType = { _, _ -> "track" },
                ) { index, track ->
                    val arranging = mode == PlaylistMode.Reorder
                    val lifted by remember(track.id, reorder) {
                        androidx.compose.runtime.derivedStateOf { reorder.held == track.id || reorder.landing == track.id }
                    }
                    Box(
                        if (!arranging) Modifier.heroRise(index, rows = true)
                        // The others slide out of the way; the one that is held is the finger's.
                        else (if (lifted) Modifier.animateItem(null, null, null) else Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null))
                            .zIndex(if (lifted) 1f else 0f)
                            .reorderRow(reorder, track.id)
                            // Over the others, not through them: their words and its own were read together.
                            .then(if (lifted) Modifier.background(resolvedTheme.deep, RoundedCornerShape(16.dp)) else Modifier),
                    ) {
                    val isCurrent by remember(track.id) { androidx.compose.runtime.derivedStateOf { nowPlayingProvider().first == track.id } }
                    val isPlaying by remember(track.id) {
                        androidx.compose.runtime.derivedStateOf {
                            val np = nowPlayingProvider()
                            np.first == track.id && np.second
                        }
                    }
                    // The icons are read here: the menu's lines are made in the press, outside composition.
                    val checkIcon = CupertinoIcons.Check
                    val deleteIcon = CupertinoIcons.Delete
                    val personIcon = CupertinoIcons.Person
                    val isFav by remember(track.id, isFavorites) {
                        androidx.compose.runtime.derivedStateOf { !isFavorites && track.id in likedProvider() }
                    }
                    AlbumTrackRow(
                        number = index + 1,
                        track = track,
                        albumArtist = "",
                        isCurrent = isCurrent,
                        // Only the current row shows it: the others keep false, so play/pause does not recompose every row.
                        isPlaying = isPlaying,
                        accent = accent,
                        // Inside the Favoris mix itself every track is already a favorite, so never show a star badge there.
                        isFavorite = isFav,
                        markSpace = markSpace,
                        // A song found by the search plays with the whole playlist around it, not with the other results.
                        onClick = {
                            if (!arranging) {
                                val at = if (mode == PlaylistMode.Search) current.shown.indexOfFirst { it.id == track.id } else index
                                playerViewModel.playQueue(current.shown, at.coerceAtLeast(0), context = autoKey, shortcut = playlistIdLong.takeIf { it != -1L && mode != PlaylistMode.Search }?.let(com.ikko.aura.data.RecentShortcutKey::playlist))
                            }
                        },
                        // What the row's end button used to do is in its long-press menu: taking it out of this playlist, or a
                        // recommendation's own answers.
                        onLongClick = {
                            if (!arranging) menu.show(
                                track,
                                if (reco != null) com.ikko.aura.ui.components.MenuExtras(
                                    rows = listOf(
                                        com.ikko.aura.ui.components.MenuExtra(tr("Déjà connu", "Already Know"), checkIcon) { playlistDetailViewModel.markKnown(track) },
                                        com.ikko.aura.ui.components.MenuExtra(tr("Masquer ce titre", "Hide This Song"), deleteIcon) { playlistDetailViewModel.hide(track) },
                                        com.ikko.aura.ui.components.MenuExtra(tr("Bloquer ${track.artist.take(24)}", "Block ${track.artist.take(24)}"), personIcon, danger = true) {
                                            playlistDetailViewModel.blockArtist(track.artist)
                                        },
                                    ),
                                    onDislike = { playlistDetailViewModel.dislike(track) },
                                ) else if (current.smart != null) com.ikko.aura.ui.components.MenuExtras.None
                                else com.ikko.aura.ui.components.MenuExtras(
                                    rows = listOf(
                                        com.ikko.aura.ui.components.MenuExtra(tr("Retirer de la playlist", "Remove from Playlist"), deleteIcon, danger = true) {
                                            playlistDetailViewModel.removeTrack(track.id)
                                        },
                                    ),
                                ),
                            )
                        },
                        onQueueNext = if (arranging) null else ({ playerViewModel.playNext(listOf(track)) }),
                        trailing = if (!arranging) null else ({
                            Box(
                                Modifier.fillMaxSize().reorderHandle(reorder, track.id),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    CupertinoIcons.DragHandle,
                                    contentDescription = t("Déplacer ${track.title}", "Reorder ${track.title}"),
                                    tint = Color.White.copy(alpha = if (lifted) 1f else 0.6f),
                                    modifier = Modifier.size(com.ikko.aura.ui.components.designUnit() * 46f),
                                )
                            }
                        }),
                        leading = {
                            val artSize = com.ikko.aura.ui.components.designUnit() * ImageRowSize.IMAGE
                            Box(Modifier.size(artSize).clip(com.ikko.aura.ui.theme.AuraShapes.AlbumCover)) {
                                AlbumArt(
                                    uri = track.artworkUri,
                                    contentDescription = null,
                                    shape = com.ikko.aura.ui.theme.AuraShapes.AlbumCover,
                                    modifier = Modifier.fillMaxSize(),
                                    targetSizeDp = artSize,
                                    cacheKey = track.albumId.toString(),
                                )
                                if (isCurrent) {
                                    com.ikko.aura.ui.components.PlayingCoverVeil(
                                        color = accent.value,
                                        isPlaying = isPlaying,
                                        width = 28.dp,
                                        height = 22.dp,
                                        barWidth = 3.0.dp,
                                    )
                                }
                            }
                        },
                        extraLine = reco?.reasons?.get(track.id),
                    )
                    }
                }
                if (mode == PlaylistMode.Search) {
                    if (rows.isEmpty()) item(key = "nothing", contentType = "empty") {
                        Text(
                            text = t("Aucun titre trouvé", "No songs found"),
                            style = MaterialTheme.typography.bodyLarge,
                            color = AuraColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = com.ikko.aura.ui.components.designUnit() * 40f, vertical = 24.dp),
                        )
                    }
                    // The last songs can come up from under the keyboard.
                    item(key = "keyboard", contentType = "gap") { Spacer(Modifier.imePadding()) }
                }
                if (mode == PlaylistMode.Page) items(current.unavailable, key = { "gone-${it.id}" }, contentType = { "unavailable" }) { entry ->
                    Box(Modifier.heroRise(9)) {
                        UnavailableTrackRow(entry, onRemove = { playlistDetailViewModel.removeTrack(entry.id) })
                    }
                }
            }
            }
        }
    }
    }
}

/** What the page is doing: being a page, looking for a song, or having its order made by hand. */
private enum class PlaylistMode { Page, Search, Reorder }

/** The top of the page while it is searched or arranged, in the header's place: the search bar or what to do, and the way back. */
@Composable
private fun PlaylistTools(
    mode: PlaylistMode,
    query: String,
    askKeyboard: BooleanArray,
    onQuery: (String) -> Unit,
    onClose: () -> Unit,
    top: androidx.compose.ui.unit.Dp,
) {
    val u = com.ikko.aura.ui.components.designUnit()
    Row(
        Modifier.fillMaxWidth().padding(start = u * 40f, end = u * 40f, top = top + u * 24f, bottom = u * 24f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (mode == PlaylistMode.Search) {
            com.ikko.aura.ui.screens.library.LibraryPageSearchBar(
                query = query,
                onQueryChange = onQuery,
                placeholder = t("Rechercher dans la playlist", "Search in playlist"),
                modifier = Modifier.weight(1f).height(u * com.ikko.aura.ui.components.PageHeader.BAR_HEIGHT),
                autoFocus = remember { askKeyboard[0].also { askKeyboard[0] = false } },
            )
        } else {
            Column(Modifier.weight(1f)) {
                Text(
                    t("Réorganiser", "Reorder"),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = com.ikko.aura.ui.components.designSp(52f),
                    lineHeight = com.ikko.aura.ui.components.designSp(60f),
                    color = Color.White,
                )
                Text(
                    t("Glisse un titre par sa poignée", "Drag a song by its handle"),
                    fontWeight = FontWeight.Bold,
                    fontSize = com.ikko.aura.ui.components.designSp(32f),
                    lineHeight = com.ikko.aura.ui.components.designSp(40f),
                    color = Color.White.copy(alpha = 0.7f),
                )
            }
        }
        Spacer(Modifier.width(u * 20f))
        com.ikko.aura.ui.components.GlassButtonGroup {
            com.ikko.aura.ui.components.GroupButton(onClick = onClose) {
                Icon(
                    if (mode == PlaylistMode.Search) CupertinoIcons.Close else CupertinoIcons.Check,
                    contentDescription = if (mode == PlaylistMode.Search) t("Fermer la recherche", "Close search") else t("Terminé", "Done"),
                    tint = Color.White,
                    modifier = Modifier.size(u * 44f),
                )
            }
        }
    }
}

@Composable
private fun RenameField(initialName: String, onConfirm: (String) -> Unit, onCancel: () -> Unit) {
    var text by remember(initialName) { mutableStateOf(initialName) }
    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    val haptics = com.ikko.aura.ui.components.rememberHaptics()
    val canConfirm = text.trim().isNotEmpty()
    val fieldShape = RoundedCornerShape(16.dp)
    val glassFill = Color.White.copy(alpha = 0.12f)
    val glassBorder = Color.White.copy(alpha = 0.18f)

    androidx.compose.runtime.LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(46.dp)
                .clip(fieldShape)
                .background(glassFill)
                .border(1.dp, glassBorder, fieldShape)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) {
                    Text(
                        text = t("Nom de la playlist", "Playlist name"),
                        style = androidx.compose.ui.text.TextStyle(
                            fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                        ),
                        color = Color.White.copy(alpha = 0.46f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                androidx.compose.foundation.text.BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = Color.White,
                    ),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences,
                        imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                    ),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                        onDone = {
                            if (canConfirm) {
                                haptics.perform(com.ikko.aura.ui.components.Haptic.Confirm)
                                onConfirm(text.trim())
                            }
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
            }
            if (text.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .pressScale(pressedScale = 0.85f, immediate = true)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(Color.White.copy(alpha = 0.16f))
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                            onClick = { text = "" },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        CupertinoIcons.Close,
                        contentDescription = t("Effacer", "Clear"),
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }

        // Confirm circular glass button
        Box(
            modifier = Modifier
                .size(46.dp)
                .pressScale(pressedScale = 0.90f, highlightAlpha = 0.14f, highlightRadius = 23.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(if (canConfirm) Color.White.copy(alpha = 0.92f) else glassFill)
                .border(1.dp, if (canConfirm) Color.White.copy(alpha = 0.30f) else glassBorder, androidx.compose.foundation.shape.CircleShape)
                .clickable(
                    enabled = canConfirm,
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = {
                        haptics.perform(com.ikko.aura.ui.components.Haptic.Confirm)
                        onConfirm(text.trim())
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                CupertinoIcons.Check,
                contentDescription = t("Valider", "Save"),
                tint = if (canConfirm) Color(0xFF141418) else Color.White.copy(alpha = 0.36f),
                modifier = Modifier.size(19.dp),
            )
        }

        // Cancel circular glass button
        Box(
            modifier = Modifier
                .size(46.dp)
                .pressScale(pressedScale = 0.90f, highlightAlpha = 0.14f, highlightRadius = 23.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(glassFill)
                .border(1.dp, glassBorder, androidx.compose.foundation.shape.CircleShape)
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = {
                        haptics.perform(com.ikko.aura.ui.components.Haptic.Tap)
                        onCancel()
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                CupertinoIcons.Close,
                contentDescription = t("Annuler", "Cancel"),
                tint = Color.White.copy(alpha = 0.90f),
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

/** A title whose file is not there right now: kept in the playlist, greyed, and it comes back with the file. */
@Composable
private fun UnavailableTrackRow(entry: UnavailableEntry, onRemove: () -> Unit) {
    com.ikko.aura.ui.components.ImageRow(
        lined = false,
        modifier = Modifier.fillMaxWidth().padding(horizontal = com.ikko.aura.ui.components.designUnit() * ImageRowSize.MARGIN),
        image = {},
        name = {
            Text(entry.title, style = com.ikko.aura.ui.components.rowNameText(), color = AuraColors.TextTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        sub = {
            Text(
                t("Indisponible · ${entry.artist}", "Unavailable · ${entry.artist}"), style = com.ikko.aura.ui.components.rowSubText(), color = AuraColors.TextTertiary,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        },
        end = {
            IconButton(onClick = onRemove) {
                Icon(CupertinoIcons.Delete, contentDescription = t("Retirer de la playlist", "Remove from playlist"), tint = AuraColors.TextTertiary)
            }
        },
    )
}

private fun playlistSortLabel(sort: com.ikko.aura.data.playlist.PlaylistSort, isSmart: Boolean, isEnglish: Boolean): String = when (sort) {
    com.ikko.aura.data.playlist.PlaylistSort.MANUAL ->
        if (isSmart) (if (isEnglish) "Rule Order" else "Ordre de la règle")
        else (if (isEnglish) "Playlist Order" else "Ordre de la playlist")
    com.ikko.aura.data.playlist.PlaylistSort.TITLE -> if (isEnglish) "Title" else "Titre"
    com.ikko.aura.data.playlist.PlaylistSort.ARTIST -> if (isEnglish) "Artist" else "Artiste"
    com.ikko.aura.data.playlist.PlaylistSort.ADDED -> if (isEnglish) "Recently Added" else "Ajoutés récemment"
    com.ikko.aura.data.playlist.PlaylistSort.DURATION -> if (isEnglish) "Duration" else "Durée"
}

/** Async mix cover decode state keyed by resource id so cold cache misses wait cleanly without flashing a fallback cover/theme. */
@androidx.compose.runtime.Immutable
private data class MixCoverLoad(
    val resId: Int?,
    val bitmap: android.graphics.Bitmap?,
    val settled: Boolean,
)

/** "d MMMM" in French / "MMMM d" in English, for the line saying when a recommended playlist was made; built once, not per recomposition. */
private val UPDATED_DATE_FORMAT: java.time.format.DateTimeFormatter =
    java.time.format.DateTimeFormatter.ofPattern("d MMMM", java.util.Locale.FRENCH)

private val UPDATED_DATE_FORMAT_EN: java.time.format.DateTimeFormatter =
    java.time.format.DateTimeFormatter.ofPattern("MMMM d", java.util.Locale.US)
