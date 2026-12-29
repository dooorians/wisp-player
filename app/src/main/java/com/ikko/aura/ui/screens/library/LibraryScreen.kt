package com.ikko.aura.ui.screens.library

import androidx.lifecycle.repeatOnLifecycle
import com.ikko.aura.ui.components.rowHairline
import com.ikko.aura.ui.components.slideTo
import com.ikko.aura.ui.components.WindowKind
import com.ikko.aura.ui.components.WindowStart
import com.ikko.aura.ui.components.windowCard
import com.ikko.aura.ui.components.pressBeforeWindow
import com.ikko.aura.ui.components.underPicture
import com.ikko.aura.ui.components.groundUnderPicture
import com.ikko.aura.ui.components.warmsMixPage
import com.ikko.aura.ui.screens.artist.warmsArtistPage
import com.ikko.aura.ui.screens.album.warmsAlbumPage
import com.ikko.aura.ui.screens.home.underHeaderScrim
import com.ikko.aura.ui.components.tabFade
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.components.heroRise
import com.ikko.aura.ui.components.heroPageOut
import com.ikko.aura.ui.components.pictureWhile
import com.ikko.aura.ui.components.heroSideLine
import com.ikko.aura.ui.components.heroAnchor
import androidx.compose.foundation.layout.fillMaxHeight
import com.ikko.aura.ui.components.TabMotion
import com.ikko.aura.ui.components.tabStagger
import com.ikko.aura.ui.components.tabTextRise
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.border
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.toArgb
import com.ikko.aura.ui.theme.LocalSearchOpener
import com.ikko.aura.ui.components.frosted
import com.ikko.aura.ui.components.AuraMenu
import com.ikko.aura.ui.theme.AuraMotion
import androidx.compose.animation.togetherWith
import com.ikko.aura.ui.components.LibraryContextTarget
import com.ikko.aura.ui.components.MediaContextHost
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.rememberCoroutineScope
import com.ikko.aura.ui.components.AlphabetIndex
import com.ikko.aura.ui.components.indexLetterOf
import com.ikko.aura.ui.components.rememberScrollTarget
import com.ikko.aura.ui.components.LocalIndexStripShift
import com.ikko.aura.ui.components.ScrollTarget
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import com.ikko.aura.data.AlbumLayoutMode
import com.ikko.aura.data.TrackLayoutMode
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Artist
import com.ikko.aura.data.model.Track
import com.ikko.aura.data.playlist.PlaylistSummary
import com.ikko.aura.i18n.AppLocale
import com.ikko.aura.i18n.LocalIsEnglish
import com.ikko.aura.i18n.formatAlbumCount
import com.ikko.aura.i18n.formatTrackCount
import com.ikko.aura.i18n.localizedPlaylistName
import com.ikko.aura.i18n.t
import com.ikko.aura.i18n.tr
import com.ikko.aura.i18n.trCount
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.navigation.route
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.collapsingHeight
import com.ikko.aura.ui.components.rememberCollapseOffset
import com.ikko.aura.ui.components.GradientScreenScaffold
import com.ikko.aura.ui.components.SquircleCard
import com.ikko.aura.ui.components.TrackListItem
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.ui.theme.AuraShapes
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.viewmodel.LibraryFilter
import com.ikko.aura.viewmodel.LibrarySort
import com.ikko.aura.viewmodel.LibraryViewModel
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.viewmodel.PlaylistsViewModel
import kotlin.math.roundToInt
import com.ikko.aura.ui.theme.CoverText
import com.ikko.aura.ui.theme.LocalCoverColors
import com.ikko.aura.ui.theme.LibraryTypography
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.paddingFromBaseline
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.WindowInsets
import com.ikko.aura.ui.components.libraryTabIndex
import com.ikko.aura.ui.components.rememberCapsuleScrollConnection
import com.ikko.aura.ui.components.TabCapsuleState
import com.ikko.aura.ui.components.LocalTabCapsule
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.lazy.grid.itemsIndexed
import com.ikko.aura.ui.components.LocalPageMotion
import com.ikko.aura.ui.components.PageMotionSpec
import com.ikko.aura.ui.components.scrollTopBlur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import com.ikko.aura.ui.components.AuraChip
import com.ikko.aura.ui.components.AuraIconButton
import com.ikko.aura.ui.components.AuraIconGroup
import com.ikko.aura.ui.components.AuraGroupIcon
import com.ikko.aura.ui.components.GlassMenu
import com.ikko.aura.ui.components.GlassMenuItem
import com.ikko.aura.ui.components.GlassMenuState
import androidx.compose.animation.core.VisibilityThreshold
import com.ikko.aura.ui.components.glassMenuAnchor
import com.ikko.aura.ui.components.pressScale
import com.ikko.aura.ui.components.windowCaption
import com.ikko.aura.ui.components.windowElement
import com.ikko.aura.ui.components.rememberGlassMenuState
import com.ikko.aura.ui.components.ButtonTone
import androidx.compose.foundation.layout.width

private val STRIP_RELATIVE_TOP = 78.dp

private val ITEM_FADE_IN_SPEC = tween<Float>(180)
private val ITEM_FADE_OUT_SPEC = tween<Float>(140)
private val ITEM_PLACEMENT_SPEC = androidx.compose.animation.core.spring(
    dampingRatio = 0.88f,
    stiffness = 460f,
    visibilityThreshold = IntOffset.VisibilityThreshold,
)

@Composable
fun LibraryScreen(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    libraryViewModel: LibraryViewModel = hiltViewModel(),
    playlistsViewModel: PlaylistsViewModel = hiltViewModel(),
) {
    val uiState by libraryViewModel.uiState.collectAsStateWithLifecycle()
    val genres by libraryViewModel.genres.collectAsStateWithLifecycle()
    val playlists by playlistsViewModel.playlists.collectAsStateWithLifecycle()
    val isLoaded by playlistsViewModel.isLoaded.collectAsStateWithLifecycle()
    val customArtworks by playlistsViewModel.customArtworks.collectAsStateWithLifecycle()
    val tracksById by libraryViewModel.tracksById.collectAsStateWithLifecycle()
    val statsViewModel: com.ikko.aura.viewmodel.ListeningStatsViewModel = hiltViewModel()
    val statsUi by statsViewModel.uiState.collectAsStateWithLifecycle()

    val density = LocalDensity.current
    val statusBarTop = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
    // The header folds away with the status bar's height included: the page runs under the bar (see HomeScreen),
    // so once folded the list goes on up beneath it and melts into it. At rest the list starts where it did.
    val headerHeight = com.ikko.aura.ui.components.designUnit() * 236f
    val headerHeightPx = with(density) { headerHeight.toPx() }
    var headerOffsetPx by rememberCollapseOffset()
    val sharedHeaderOffset = com.ikko.aura.LocalLibraryHeaderOffsetPx.current
    androidx.compose.runtime.SideEffect {
        sharedHeaderOffset?.floatValue = headerOffsetPx
    }

    val scope = rememberCoroutineScope()
    val hero = com.ikko.aura.ui.components.LocalHero.current
    // Where each row of the menu is, for the trip a page starts from it.
    val rowAnchors = remember { HashMap<LibraryFilter, com.ikko.aura.ui.components.HeroAnchor>() }
    // Shared by the sort button and the menu laid over the page: the menu grows out of the button, and the button
    // empties while it does.
    val sortMenu = rememberGlassMenuState()
    val reduceMotion = LocalPageMotion.current?.reduceMotion == true
    val tracksGridState = rememberLazyGridState()
    val albumsGridState = rememberLazyGridState()
    val artistsListState = rememberLazyGridState()
    val playlistsListState = rememberLazyGridState()
    com.ikko.aura.ui.components.TrackScrollPace {
        tracksGridState.isScrollInProgress ||
            albumsGridState.isScrollInProgress ||
            artistsListState.isScrollInProgress ||
            playlistsListState.isScrollInProgress
    }

    // The 4 sub-menus' header goes (up and out) on a scroll down and comes back on a slight scroll up, and is always there at the very top of the list.
    // Built again after an album (the library is not kept while one is on screen), with its lists where they were left.
    val subMenuHeaderVisible = remember {
        val listsScrolled = androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation {
            tracksGridState.firstVisibleItemIndex > 0 || albumsGridState.firstVisibleItemIndex > 0 ||
                artistsListState.firstVisibleItemIndex > 0 || playlistsListState.firstVisibleItemIndex > 0
        }
        androidx.compose.animation.core.Animatable(if (listsScrolled) 0f else 1f)
    }
    val subMenuScrollAccumulator = remember { floatArrayOf(0f) }
    val densityFactor = density.density
    val subMenuScrollConnection = remember(densityFactor) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val dy = available.y
                if (dy < -4f) {
                    // Scrolling down (finger moves up, list moves down) -> hide header
                    if (subMenuScrollAccumulator[0] > 0f) subMenuScrollAccumulator[0] = 0f
                    subMenuScrollAccumulator[0] += dy
                    if (subMenuScrollAccumulator[0] < -10f * densityFactor && subMenuHeaderVisible.targetValue > 0f) {
                        scope.launch {
                            subMenuHeaderVisible.animateTo(
                                0f,
                                androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 400f),
                            )
                        }
                    }
                } else if (dy > 2f) {
                    // Scrolling up (finger moves down, scrolling back to top) -> instantly reappear on very slight scroll
                    if (subMenuScrollAccumulator[0] < 0f) subMenuScrollAccumulator[0] = 0f
                    subMenuScrollAccumulator[0] += dy
                    if (subMenuScrollAccumulator[0] > 4f * densityFactor && subMenuHeaderVisible.targetValue < 1f) {
                        scope.launch {
                            subMenuHeaderVisible.animateTo(
                                1f,
                                androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 400f),
                            )
                        }
                    }
                }
                return Offset.Zero
            }
        }
    }

    // The library is a menu; its four pages (Titres, Albums, Artistes, Playlists) grow out of the pastille they open
    // from. `shown` is the page that is up (kept with the screen, so coming back from an album finds it where it was),
    // `clip` how far open it is: 0 at the pastille, 1 as a whole page.
    var shown by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val page = shown?.let { name -> LibraryFilter.values().firstOrNull { it.name == name } }
    // What is typed in the page's own search bar: the page's list keeps only what answers it. Kept with the page (back from an album, the
    // search is still there), emptied when a page is opened or closed.
    var pageQuery by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val clip = remember { androidx.compose.animation.core.Animatable(if (page != null) 1f else 0f) }
    var origin by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    var closing by remember { mutableStateOf(false) }
    val containerOrigin = remember { arrayOf(Offset.Zero) }
    var creatingPlaylist by remember { mutableStateOf(false) }
    fun ms(v: Int) = if (reduceMotion) (v * 0.2f).toInt().coerceAtLeast(1) else v

    // Where each row of the menu is, for a page asked for from elsewhere (Home's "Tout voir") to open from its row.
    val rowBounds = remember { HashMap<LibraryFilter, androidx.compose.ui.geometry.Rect>() }
    // Each page is opened from its top: what was scrolled before is forgotten, as it would be for any new screen.
    fun resetScrolls() {
        tracksGridState.requestScrollToItem(0)
        albumsGridState.requestScrollToItem(0)
        artistsListState.requestScrollToItem(0)
        playlistsListState.requestScrollToItem(0)
    }
    // One more for each page opened: each is a page of its own (see below), kept with the screen as what the page holds is kept under it.
    var pagesOpened by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0) }
    val closingJob = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    fun pageGone() {
        shown = null
        headerOffsetPx = 0f
        sharedHeaderOffset?.floatValue = 0f
        resetScrolls()
        closing = false
        creatingPlaylist = false
        pageQuery = ""
    }
    fun openPage(filter: LibraryFilter, bounds: androidx.compose.ui.geometry.Rect) {
        if (shown != null) {
            // The page that is on its last pixels is gone: its folder, or another, is not waited for.
            // Nor is the moment between the end of its way and its being put away: a tap was lost there.
            val landed = hero.phase == com.ikko.aura.ui.components.HeroPhase.Idle && clip.value == 0f
            val landing = hero.windowed && hero.window.sameScreen && hero.phase == com.ikko.aura.ui.components.HeroPhase.Closing
            if (!closing || !(landed || landing)) return
            closingJob[0]?.cancel()
            if (landing) hero.reset()
            pageGone()
        }
        if (filter == LibraryFilter.RECENT || filter == LibraryFilter.GENRES) {
            // A page that is a screen of its own: the same trip from the row, then the route.
            // What it shows is handed to it, as the artist's page hands its releases to the page of all of them.
            com.ikko.aura.ui.screens.settings.LibraryPageData.recent = uiState.recentlyAdded
            com.ikko.aura.ui.screens.settings.LibraryPageData.genres = genres
            val route = AuraDestination.LibraryPagePattern.route(if (filter == LibraryFilter.RECENT) "recent" else "genres")
            val rowAnchor = rowAnchors[filter]
            if (rowAnchor == null || hero.begin(
                    key = libraryTripKey(filter), uri = null, cacheKey = null, cover = rowAnchor, radiusPx = 0f,
                    title = null, sub = null, drawCover = false,
                    window = com.ikko.aura.ui.components.WindowStart(com.ikko.aura.ui.components.WindowKind.Folder),
                )
            ) navController.navigate(route) { launchSingleTop = true }
            return
        }
        // The page opens as the settings' pages do: a trip from the touched row. What is on the menu steps back and clears from
        // it, and the page rises in its place. A second tap while it opens is ignored.
        val rowAnchor = rowAnchors[filter]
        if (rowAnchor != null && !hero.begin(
                key = libraryTripKey(filter), uri = null, cacheKey = null, cover = rowAnchor, radiusPx = 0f,
                title = null, sub = null, drawCover = false,
                window = com.ikko.aura.ui.components.WindowStart(com.ikko.aura.ui.components.WindowKind.Folder, sameScreen = true),
            )
        ) return
        resetScrolls()
        pageQuery = ""
        origin = bounds.translate(-containerOrigin[0])
        headerOffsetPx = 0f
        sharedHeaderOffset?.floatValue = 0f
        closing = false
        // Another page, on another trip, even when the one before it was put away on this very frame: taken for that one, it drew nothing in its window.
        pagesOpened++
        shown = filter.name
        scope.launch { if (hero.windowed) clip.snapTo(1f) }
        scope.launch { subMenuHeaderVisible.snapTo(1f) }
        subMenuScrollAccumulator[0] = 0f
    }
    // The page was closed while another trip (an album's return) was still running: when that trip ends, the library's own is put back at
    // rest under a page that is no longer there. It is let go, or it would be pushed under the next one.
    // The trip's phase and key are followed here, not read by the page: read by it, every album opened or closed from Home rebuilt the whole
    // library, out of sight, four times (each phase of the trip), 1.5 to 3 ms in the frames of the trip.
    androidx.compose.runtime.LaunchedEffect(shown) {
        if (shown != null) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow {
            hero.phase == com.ikko.aura.ui.components.HeroPhase.Settled && hero.key?.startsWith("settings:library/") == true
        }.collect { if (it) hero.reset() }
    }
    androidx.compose.runtime.LaunchedEffect(shown) {
        if (shown != null && hero.windowed) {
            // The window is what brings it in.
            clip.snapTo(1f)
            // Persist selected filter after the folder window lands so LibraryUiState doesn't trigger a 2nd full
            // LibraryScreen recomposition on Frame 1 of the opening animation.
            androidx.compose.runtime.snapshotFlow { !hero.window.opens }.first { it }
            runCatching { LibraryFilter.valueOf(shown!!) }.getOrNull()?.let { libraryViewModel.setFilter(it) }
        } else if (shown != null && clip.value < 1f) {
            runCatching { LibraryFilter.valueOf(shown!!) }.getOrNull()?.let { libraryViewModel.setFilter(it) }
            if (ms(PUSH_MS) < PUSH_MS) {
                clip.animateTo(1f, tween(ms(PUSH_MS), easing = PushEasing))
            } else {
                clip.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 240f, visibilityThreshold = 0.001f))
            }
        }
    }
    val openRequest by libraryViewModel.openRequest.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(openRequest) {
        val wanted = openRequest ?: return@LaunchedEffect
        libraryViewModel.clearOpenRequest()
        if (shown == null) openPage(wanted, rowBounds[wanted] ?: androidx.compose.ui.geometry.Rect.Zero)
    }
    fun closePage() {
        if (shown == null || closing) return
        closing = true
        // Its trip is closed: the page leaves in a breath, and the menu comes back from the row it left from.
        // Pressed while the return of an element (an album, an artist, a playlist) is still running: that return is cut short and the
        // page's own trip, put back under it, is the one that closes. Without this the page had no return of its own, and went in one frame.
        if (page != null && hero.phase == com.ikko.aura.ui.components.HeroPhase.Closing && !hero.fromPlayer &&
            !hero.matchesTarget(libraryTripKey(page))
        ) hero.reset()
        if (page != null && hero.canClose && hero.matchesTarget(libraryTripKey(page))) hero.startClosing()
        // The page leaves as it is (scrolled, its header folded): what is put back to the top is put back once it is gone.
        // Except the common header's fold (shared with the page's), which it has no reason to keep: the header is on its way
        // back as the page goes, and must not wait for the end of it, slid up and faded, to appear.
        sharedHeaderOffset?.floatValue = 0f
        val inWindow = hero.windowed && hero.window.sameScreen && hero.phase == com.ikko.aura.ui.components.HeroPhase.Closing
        closingJob[0] = scope.launch {
            if (inWindow) {
                // The page is the window until it has landed; the menu is there under it, whole, with its header.
                val trip = hero.tripId
                clip.snapTo(0f)
                androidx.compose.runtime.snapshotFlow { hero.phase == com.ikko.aura.ui.components.HeroPhase.Closing && hero.tripId == trip }.first { !it }
            } else if (ms(PUSH_MS) < PUSH_MS) {
                clip.animateTo(0f, tween(ms(PUSH_MS), easing = PushEasing))
            } else {
                clip.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 280f, visibilityThreshold = 0.001f))
            }
            pageGone()
        }
    }
    /**
     * Puts the header where the new scroll position says it should be, after a jump the nested
     * scroll never saw. At the top the header belongs open; anywhere else it belongs out of the
     * way, which is the whole reason the strip and the back-to-top button exist.
     */
    fun settleHeaderAfterJump(atTop: Boolean) {
        val next = if (atTop) 0f else -headerHeightPx
        headerOffsetPx = next
        sharedHeaderOffset?.floatValue = next
    }
    // The player opened over the page owns the back; a page of the library is closed by it otherwise.
    LibraryBackHandler(
        pageUp = shown != null,
        follows = { page != null && !closing && hero.windowed && hero.window.sameScreen && hero.matchesTarget(libraryTripKey(page)) },
    ) { closePage() }
    // The common header (search, profile) gives way to the page's own while it is up.
    val pageProgress = com.ikko.aura.LocalLibraryPageProgress.current
    // How far a page of the library is up is known from the very first composition, not a moment after it: the page is built anew when it
    // comes back from an album (the library is not kept while the album is on screen), and for the frames before an effect had said so, the
    // common header ("Bibliothèque") showed over the page's own.
    // Pulled by the finger, the page is in its window, its own header with it: the common one is there under it.
    val progressNow = { if (hero.window.pulled && hero.window.sameScreen) 0f else clip.value }
    androidx.compose.runtime.SideEffect { pageProgress?.floatValue = progressNow() }
    androidx.compose.runtime.LaunchedEffect(clip) {
        androidx.compose.runtime.snapshotFlow { progressNow() }.collect { pageProgress?.floatValue = it }
    }
    // Left while a page is up (an album opened from it is on top): the header stays hidden for the length of the album, as the page is
    // still the one it comes back to. Only a page that was closed gives the header back.
    val pageUp = androidx.compose.runtime.rememberUpdatedState(shown != null)
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { if (!pageUp.value) pageProgress?.floatValue = 0f } }

    // Pre-warm the top 9 visible Artist portraits & Album covers ONLY while settled on the Library root tab
    // (never while resting on Home or during a Home <-> Library swipe).
    val prewarmContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val prewarmUnit = com.ikko.aura.ui.components.designUnit()
    val prewarmDensity = LocalDensity.current
    val pageMotion = com.ikko.aura.ui.components.LocalPageMotion.current
    androidx.compose.runtime.LaunchedEffect(page, uiState.artists, uiState.albums, uiState.artistLayoutMode, uiState.albumLayoutMode, pageMotion) {
        if (page != null) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow {
            !hero.window.moving && (pageMotion == null || (!pageMotion.inTransit && pageMotion.p >= 0.5f))
        }.first { it }
        kotlinx.coroutines.delay(700L)
        val artistArtDp = when (uiState.artistLayoutMode) {
            com.ikko.aura.data.ArtistLayoutMode.LIST -> prewarmUnit * com.ikko.aura.ui.components.ImageRowSize.IMAGE
            com.ikko.aura.data.ArtistLayoutMode.GRID_2 -> prewarmUnit * 487f
            com.ikko.aura.data.ArtistLayoutMode.GRID_3 -> prewarmUnit * 316f
        }
        val albumArtDp = when (uiState.albumLayoutMode) {
            AlbumLayoutMode.LIST -> prewarmUnit * com.ikko.aura.ui.components.ImageRowSize.IMAGE
            AlbumLayoutMode.GRID_2 -> prewarmUnit * 487f
            AlbumLayoutMode.GRID_3 -> prewarmUnit * 316f
        }
        val artistPx = with(prewarmDensity) { artistArtDp.toPx().toInt().coerceAtLeast(1) }
        val albumPx = with(prewarmDensity) { albumArtDp.toPx().toInt().coerceAtLeast(1) }
        val images = dagger.hilt.EntryPoints.get(prewarmContext, com.ikko.aura.data.ArtistImagesEntryPoint::class.java).artistImages()
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            for (artist in uiState.artists.take(9)) {
                while (hero.window.moving || pageMotion?.inTransit == true ||
                    android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 400L
                ) {
                    kotlinx.coroutines.delay(80L)
                }
                val photo = images.peek(artist.name)?.let(android.net.Uri::parse) ?: continue
                if (com.ikko.aura.ui.components.AlbumArtCache.peek(photo.toString(), artistPx) == null) {
                    com.ikko.aura.ui.components.AlbumArtCache.load(prewarmContext, photo, artistPx, photo.toString(), shrink = true)
                }
            }
            for (album in uiState.albums.take(9)) {
                while (hero.window.moving || pageMotion?.inTransit == true ||
                    android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 400L
                ) {
                    kotlinx.coroutines.delay(80L)
                }
                val uri = album.artworkUri ?: continue
                val key = album.id.toString()
                if (com.ikko.aura.ui.components.AlbumArtCache.peek(key, albumPx) == null) {
                    com.ikko.aura.ui.components.AlbumArtCache.load(prewarmContext, uri, albumPx, key, shrink = true)
                }
            }
        }
    }

    val counts = remember(uiState.tracks.size, uiState.albums.size, uiState.artists.size, playlists.size, uiState.recentlyAdded.size, genres.size) {
        listOf(
            LibraryFilter.TRACKS to uiState.tracks.size,
            LibraryFilter.ALBUMS to uiState.albums.size,
            LibraryFilter.ARTISTS to uiState.artists.size,
            LibraryFilter.PLAYLISTS to playlists.size,
            // Two pages that are screens of their own (the albums added last, the genres of the files): they open by their route.
            LibraryFilter.RECENT to uiState.recentlyAdded.size,
            LibraryFilter.GENRES to genres.size,
        )
    }
    MediaContextHost(
        navController = navController,
        playerViewModel = playerViewModel,
        onLibraryChanged = libraryViewModel::rescan,
    ) { context ->
    val m3uContext = androidx.compose.ui.platform.LocalContext.current
    val m3uPlaylistsVm: com.ikko.aura.viewmodel.PlaylistsViewModel = hiltViewModel()
    var selectingTracks by remember { mutableStateOf(false) }
    val selectedTrackIds = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    val stripTopPx = with(density) { (statusBarTop + STRIP_RELATIVE_TOP).toPx() }
    val listTopBasePx = headerHeightPx
    val albumDevice by libraryViewModel.albumDeviceState.collectAsStateWithLifecycle()
    val offDevice = remember(albumDevice) { OffDevice(albumDevice.off, albumDevice.whole) }
    val favTrackIds by libraryViewModel.favoriteTrackIds.collectAsStateWithLifecycle()
    val favAlbumIds by libraryViewModel.favoriteAlbumIds.collectAsStateWithLifecycle()
    val likedArtistKeys by libraryViewModel.likedArtistKeys.collectAsStateWithLifecycle()
    val favoriteMarks = remember(favTrackIds, favAlbumIds, likedArtistKeys) {
        FavoriteMarks(favTrackIds, favAlbumIds, likedArtistKeys)
    }
    androidx.compose.runtime.CompositionLocalProvider(
        // The strip holds still on the screen while the header above the list folds.
        LocalIndexStripShift provides { stripTopPx - (listTopBasePx + headerOffsetPx) },
        LocalOffDevice provides offDevice,
        LocalFavorites provides favoriteMarks,
    ) {
    Box(Modifier.fillMaxSize()) {
    GradientScreenScaffold(
        applyStatusBarInset = false,
    ) {
        val rootScrollState = androidx.compose.foundation.rememberScrollState()
        com.ikko.aura.ui.components.TrackScrollPace { rootScrollState.isScrollInProgress }
        val sharedLibScroll = com.ikko.aura.LocalLibraryScrollPx.current
        val tracksScrolled = remember { com.ikko.aura.ui.components.ScrollFromTop() }
        val albumsScrolled = remember { com.ikko.aura.ui.components.ScrollFromTop() }
        val artistsScrolled = remember { com.ikko.aura.ui.components.ScrollFromTop() }
        val playlistsScrolled = remember { com.ikko.aura.ui.components.ScrollFromTop() }
        androidx.compose.runtime.LaunchedEffect(page, rootScrollState, tracksGridState, albumsGridState, artistsListState, playlistsListState) {
            androidx.compose.runtime.snapshotFlow {
                if (page == null) {
                    rootScrollState.value.toFloat()
                } else {
                    when (page) {
                        LibraryFilter.TRACKS -> tracksScrolled.of(tracksGridState)
                        LibraryFilter.ALBUMS -> albumsScrolled.of(albumsGridState)
                        LibraryFilter.ARTISTS -> artistsScrolled.of(artistsListState)
                        LibraryFilter.PLAYLISTS -> playlistsScrolled.of(playlistsListState)
                        // Screens of their own (see openPage): never the page that is up here.
                        LibraryFilter.RECENT, LibraryFilter.GENRES -> 0f
                    }
                }
            }.collect { px ->
                sharedLibScroll?.floatValue = px
                if (px <= 2f && subMenuHeaderVisible.targetValue < 1f) {
                    scope.launch {
                        subMenuHeaderVisible.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 400f))
                    }
                }
            }
        }
        val scanning = uiState.isScanning && uiState.tracks.isEmpty()
        Box(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { containerOrigin[0] = it.positionInRoot() },
        ) {
            // Back from an album to the page that is over it, the menu (out of sight) is built once that trip is over, and not with it.
            val menuReturned by com.ikko.aura.ui.components.rememberBuiltAfterReturn(afterMs = 200)
            val menuBuilt = remember { booleanArrayOf(false) }
            if (menuReturned || page == null || closing) menuBuilt[0] = true
            // The menu stays composed under the page (taken out it would have to be rebuilt as the page leaves, one frame
            // late). Material's shared axis: it goes 30 dp to the left as the page comes in, and fades back - not all the way:
            // it stays in sight under the page.
            // Out of sight under its page, the menu is not drawn; the pictures of its folders are kept by the pager (see KeptLayers).
            run {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            // Only while the page's own trip opens or closes it: any other trip (an album's return, say) leaves the slide to
                            // the page's clock, so a page closed in the middle of it still goes out as a page does, not in one frame.
                            if (libraryTripRunning(hero)) return@graphicsLayer
                            val c = clip.value
                            // Settled under its page the menu is covered by the page's own ground (opaque): it is not drawn at all (below), and
                            // so not drawn through a layer at a fraction of its opacity, which cost two full-screen passes at every frame.
                            alpha = if (c >= 0.999f) 1f else 1f - (1f - AXIS_MENU_REST) * c
                        }
                        .drawWithContent {
                            if (!(page != null && !libraryTripRunning(hero) && (clip.value >= 0.999f || (hero.windowed && !closing)))) drawContent()
                        },
                ) {
                    if (!menuBuilt[0]) Unit
                    else if (scanning) {
                        ScanningState()
                    } else {
                        val favoriteAlbums by libraryViewModel.favoriteAlbums.collectAsStateWithLifecycle()
                        val folderOrder by libraryViewModel.libraryFolderOrder.collectAsStateWithLifecycle()
                        val favoritePlaylistIds by playlistsViewModel.favoritePlaylistIds.collectAsStateWithLifecycle()
                        val favoritePlaylists = remember(playlists, favoritePlaylistIds) {
                            playlists.filter { !it.isFavorites && it.id in favoritePlaylistIds }
                        }
                        if (LIBRARY_STYLE == LibraryStyle.FOLDERS) {
                            val favorites = remember(playlists) { playlists.firstOrNull { it.isFavorites } }
                            val menuAnchors = remember(rowBounds, rowAnchors) { LibraryMenuAnchors(rowBounds, rowAnchors) }
                            val latestOpenPage by androidx.compose.runtime.rememberUpdatedState(::openPage)
                            val stableOpenPage: (LibraryFilter, androidx.compose.ui.geometry.Rect) -> Unit = remember {
                                { filter, bounds -> latestOpenPage(filter, bounds) }
                            }
                            val latestOpenStats by androidx.compose.runtime.rememberUpdatedState {
                                navController.navigate(AuraDestination.LibraryPagePattern.route("stats")) { launchSingleTop = true }
                            }
                            val stableOpenStats: () -> Unit = remember { { latestOpenStats() } }
                            val latestAlbumLongPress by androidx.compose.runtime.rememberUpdatedState { album: Album ->
                                context.show(LibraryContextTarget.AlbumTarget(album, albumTracksInOrder(uiState.tracks, album.id)))
                            }
                            val stableAlbumLongPress: (Album) -> Unit = remember { { album -> latestAlbumLongPress(album) } }
                            LibraryFoldersRoot(
                                counts = counts,
                                favorites = favorites,
                                statsWeek = statsUi.week,
                                playlists = playlists,
                                customArtworks = customArtworks,
                                tracksById = tracksById,
                                tracks = uiState.tracks,
                                artists = uiState.artists,
                                albums = uiState.recentlyAdded,
                                favoriteAlbums = favoriteAlbums,
                                favoritePlaylists = favoritePlaylists,
                                genres = genres,
                                onOpen = stableOpenPage,
                                onOpenStats = stableOpenStats,
                                folderOrder = folderOrder,
                                onReorderFolders = libraryViewModel::setLibraryFolderOrder,
                                menuAnchors = menuAnchors,
                                scrollState = rootScrollState,
                                navController = navController,
                                onAlbumLongPress = stableAlbumLongPress,
                            )
                        } else if (LIBRARY_STYLE == LibraryStyle.TILES) {
                            val favorites = playlists.firstOrNull { it.isFavorites }
                            LibraryTilesRoot(
                                counts = counts,
                                favorites = favorites,
                                playlists = playlists,
                                customArtworks = customArtworks,
                                tracksById = tracksById,
                                artists = uiState.artists,
                                albums = uiState.recentlyAdded,
                                onOpen = ::openPage,
                                // The Favoris page: the favourite albums and the favourite songs, there before the first heart too.
                                onOpenFavorites = { navController.navigate(AuraDestination.LibraryPagePattern.route("favorites")) { launchSingleTop = true } },
                                rowBounds = rowBounds,
                                rowAnchors = rowAnchors,
                                scrollState = rootScrollState,
                            )
                        } else {
                            LibraryRoot(
                                counts = counts,
                                favoriteAlbums = favoriteAlbums,
                                favoritePlaylists = favoritePlaylists,
                                customArtworks = customArtworks,
                                tracksById = tracksById,
                                navController = navController,
                                onAlbumLongPress = { album ->
                                    context.show(LibraryContextTarget.AlbumTarget(album, albumTracksInOrder(uiState.tracks, album.id)))
                                },
                                onOpen = ::openPage,
                                rowBounds = rowBounds,
                                rowAnchors = rowAnchors,
                                scrollState = rootScrollState,
                            )
                        }
                    }
                }
            }

            if (page != null) androidx.compose.runtime.key(pagesOpened) { com.ikko.aura.ui.components.WindowPage(hero) {
                // A page of the library opens and closes by the trip of the row it came from (the page rises, the menu clears): it never
                // slides. Where no trip runs (a page asked for from elsewhere with no row to leave) it only fades. [clip] is how far in
                // it is, 0 gone, 1 in place.
                Box(
                    Modifier
                        .fillMaxSize()
                        // On its way back in a window it is only looked at: it is put out of reach of the finger, which is on the menu.
                        .pictureWhile { hero.windowed && hero.window.sameScreen && hero.phase == com.ikko.aura.ui.components.HeroPhase.Closing }
                        .graphicsLayer {
                            // With a trip the page does not slide: its ground comes in and leaves with it, its parts rise.
                            if (libraryTripRunning(hero)) return@graphicsLayer
                            alpha = clip.value
                        },
                ) {
                    androidx.compose.runtime.CompositionLocalProvider(LocalLibraryPageKey provides libraryTripKey(page)) {
                    Box(Modifier.fillMaxSize().heroPageOut()) {
                    LibraryPageArrival {
                        // Only the page that is up is filtered, and only while something is typed: otherwise its list is handed as it is.
                        val q = pageQuery
                        val shownTracks = remember(uiState.tracks, q, page) {
                            if (page != LibraryFilter.TRACKS || q.isBlank()) uiState.tracks
                            else uiState.tracks.filter { matchesLibraryQuery(q, it.title, it.artist) }
                        }
                        val shownAlbums = remember(uiState.albums, q, page) {
                            if (page != LibraryFilter.ALBUMS || q.isBlank()) uiState.albums
                            else uiState.albums.filter { matchesLibraryQuery(q, it.title, it.artist) }
                        }
                        val shownArtists = remember(uiState.artists, q, page) {
                            if (page != LibraryFilter.ARTISTS || q.isBlank()) uiState.artists
                            else uiState.artists.filter { matchesLibraryQuery(q, it.name) }
                        }
                        val isEnglish = LocalIsEnglish.current
                        val shownPlaylists = remember(playlists, q, page, isEnglish) {
                            if (page != LibraryFilter.PLAYLISTS || q.isBlank()) playlists
                            else playlists.filter { matchesLibraryQuery(q, localizedPlaylistName(it.id, it.name, isEnglish = isEnglish), it.name) }
                        }
                        val pageCount = when (page) {
                            LibraryFilter.PLAYLISTS -> shownPlaylists.size
                            LibraryFilter.ALBUMS -> shownAlbums.size
                            LibraryFilter.ARTISTS -> shownArtists.size
                            LibraryFilter.TRACKS -> shownTracks.size
                            LibraryFilter.RECENT, LibraryFilter.GENRES -> 0
                        }
                        // A new search starts the list from its top (a new sort, below, leaves it where it is).
                        val lastSearched = remember { arrayOf(q) }
                        if (q != lastSearched[0]) {
                            lastSearched[0] = q
                            androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation {
                                when (page) {
                                    LibraryFilter.TRACKS -> tracksGridState.requestScrollToItem(0)
                                    LibraryFilter.ALBUMS -> albumsGridState.requestScrollToItem(0)
                                    LibraryFilter.ARTISTS -> artistsListState.requestScrollToItem(0)
                                    LibraryFilter.PLAYLISTS -> playlistsListState.requestScrollToItem(0)
                                    LibraryFilter.RECENT, LibraryFilter.GENRES -> Unit
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .nestedScroll(subMenuScrollConnection),
                        ) {
                            when (page) {
                                LibraryFilter.TRACKS -> tracksGridState
                                LibraryFilter.ALBUMS -> albumsGridState
                                LibraryFilter.ARTISTS -> artistsListState
                                LibraryFilter.PLAYLISTS -> playlistsListState
                                LibraryFilter.RECENT, LibraryFilter.GENRES -> null
                            }?.let { com.ikko.aura.ui.components.TellsWindowHead(it) }
                            com.ikko.aura.ui.components.EndTabEntryWhenScrolled {
                                when (page) {
                                    LibraryFilter.TRACKS -> tracksGridState.isScrollInProgress
                                    LibraryFilter.ALBUMS -> albumsGridState.isScrollInProgress
                                    LibraryFilter.ARTISTS -> artistsListState.isScrollInProgress
                                    LibraryFilter.PLAYLISTS -> playlistsListState.isScrollInProgress
                                    LibraryFilter.RECENT, LibraryFilter.GENRES -> false
                                }
                            }
                            // The queue is the list as it is shown: a song touched in a search plays from the search's songs.
                            val currentTracksState = androidx.compose.runtime.rememberUpdatedState(shownTracks)
                            val onTrackClick: (Int) -> Unit = remember(playerViewModel) {
                                { index ->
                                    if (selectingTracks) {
                                        val id = currentTracksState.value.getOrNull(index)?.id
                                        if (id != null) {
                                            if (selectedTrackIds.contains(id)) selectedTrackIds.remove(id)
                                            else selectedTrackIds.add(id)
                                        }
                                    } else {
                                        playerViewModel.playQueue(currentTracksState.value, index)
                                    }
                                }
                            }
                            val onTrackLongPress: (Track) -> Unit = remember(context) { { context.show(it) } }
                            when (page) {
                                LibraryFilter.TRACKS -> Box(Modifier.fillMaxSize()) {
                                    val nowPlayingState = remember(playerViewModel) {
                                        playerViewModel.uiState.map { playerViewModel.songIdOf(it.currentTrack) to it.isPlaying }.distinctUntilChanged()
                                    }.collectAsStateWithLifecycle(
                                        initialValue = playerViewModel.uiState.value.let { playerViewModel.songIdOf(it.currentTrack) to it.isPlaying },
                                    )
                                    val nowPlayingProvider: () -> Pair<String?, Boolean> = remember(nowPlayingState) { { nowPlayingState.value } }
                                    val isTrackSelected: (String) -> Boolean = remember(selectingTracks, selectedTrackIds) {
                                        if (!selectingTracks) {
                                            { false }
                                        } else {
                                            { id -> selectedTrackIds.contains(id) }
                                        }
                                    }
                                    TrackList(
                                        tracks = shownTracks,
                                        sort = uiState.sort,
                                        layoutMode = uiState.trackLayoutMode,
                                        gridState = tracksGridState,
                                        nowPlayingProvider = nowPlayingProvider,
                                        onTrackClick = onTrackClick,
                                        onTrackLongPress = onTrackLongPress,
                                        onQueueNext = remember(playerViewModel) { { t: Track -> playerViewModel.playNext(listOf(t)) } },
                                        onJumped = ::settleHeaderAfterJump,
                                        filtering = q.isNotEmpty(),
                                        isTrackSelected = isTrackSelected,
                                    )
                                    val pickedTracks = remember(selectingTracks, selectedTrackIds.size, shownTracks) {
                                        if (!selectingTracks || selectedTrackIds.isEmpty()) emptyList()
                                        else {
                                            val idSet = selectedTrackIds.toSet()
                                            shownTracks.filter { it.id in idSet }
                                        }
                                    }
                                    com.ikko.aura.ui.components.MultiSelectBar(
                                        visible = selectingTracks,
                                        selectedCount = selectedTrackIds.size,
                                        allSelected = shownTracks.isNotEmpty() && selectedTrackIds.size == shownTracks.size,
                                        hasStreamed = pickedTracks.any(com.ikko.aura.source.ytm.YtmLibrary::isStreamed),
                                        onToggleSelectAll = {
                                            if (selectedTrackIds.size == shownTracks.size) selectedTrackIds.clear()
                                            else {
                                                selectedTrackIds.clear()
                                                selectedTrackIds.addAll(shownTracks.map { it.id })
                                            }
                                        },
                                        onPlayNext = {
                                            if (pickedTracks.isNotEmpty()) playerViewModel.playNext(pickedTracks)
                                            selectingTracks = false; selectedTrackIds.clear()
                                        },
                                        onAddToQueue = {
                                            if (pickedTracks.isNotEmpty()) playerViewModel.addToQueue(pickedTracks)
                                            selectingTracks = false; selectedTrackIds.clear()
                                        },
                                        onAddToPlaylist = {
                                            if (pickedTracks.isNotEmpty()) {
                                                val playlistName = tr("Sélection", "Selection")
                                                m3uPlaylistsVm.createPlaylistAndAddTracks(playlistName, pickedTracks.map { it.id })
                                                com.ikko.aura.ui.components.Notice.say(
                                                    trCount(
                                                        pickedTracks.size,
                                                        "${pickedTracks.size} titre ajouté à « $playlistName »",
                                                        "${pickedTracks.size} titres ajoutés à « $playlistName »",
                                                        "1 song added to “$playlistName”",
                                                        "${pickedTracks.size} songs added to “$playlistName”",
                                                    ),
                                                )
                                            }
                                            selectingTracks = false; selectedTrackIds.clear()
                                        },
                                        onDownload = {
                                            val streamed = pickedTracks.filter(com.ikko.aura.source.ytm.YtmLibrary::isStreamed)
                                            if (streamed.isNotEmpty()) playerViewModel.downloadBest(streamed)
                                            selectingTracks = false; selectedTrackIds.clear()
                                        },
                                        onDelete = {
                                            if (pickedTracks.isNotEmpty()) context.delete(pickedTracks)
                                            selectingTracks = false; selectedTrackIds.clear()
                                        },
                                        onClose = { selectingTracks = false; selectedTrackIds.clear() },
                                        modifier = Modifier.align(Alignment.BottomCenter),
                                    )
                                }
                                LibraryFilter.ALBUMS -> {
                                    val onGridAlbumLongPress = remember(context, uiState.tracks) {
                                        { album: Album ->
                                            context.show(
                                                LibraryContextTarget.AlbumTarget(
                                                    album = album,
                                                    tracks = albumTracksInOrder(uiState.tracks, album.id),
                                                ),
                                            )
                                        }
                                    }
                                    AlbumGrid(
                                        albums = shownAlbums,
                                        sort = uiState.sort,
                                        layoutMode = uiState.albumLayoutMode,
                                        gridState = albumsGridState,
                                        navController = navController,
                                        onAlbumLongPress = onGridAlbumLongPress,
                                        onJumped = ::settleHeaderAfterJump,
                                        filtering = q.isNotEmpty(),
                                    )
                                }
                                LibraryFilter.ARTISTS -> ArtistList(
                                    artists = shownArtists,
                                    sort = uiState.sort,
                                    layoutMode = uiState.artistLayoutMode,
                                    listState = artistsListState,
                                    navController = navController,
                                    onJumped = ::settleHeaderAfterJump,
                                    filtering = q.isNotEmpty(),
                                )
                                LibraryFilter.PLAYLISTS -> PlaylistsList(
                                    playlists = shownPlaylists,
                                    sort = uiState.sort,
                                    layoutMode = uiState.playlistLayoutMode,
                                    customArtworks = customArtworks,
                                    tracksById = tracksById,
                                    listState = playlistsListState,
                                    creating = false,
                                    onCreate = { name -> playlistsViewModel.createPlaylist(name); creatingPlaylist = false },
                                    onCancelCreate = { creatingPlaylist = false },
                                    onOpen = { id -> navController.navigate(AuraDestination.PlaylistPattern.route(id.toString())) },
                                    isLoaded = isLoaded,
                                )
                                LibraryFilter.RECENT, LibraryFilter.GENRES -> Unit
                            }
                            // Rien à montrer : le dire, une fois sûr que ce n'est pas la liste qui arrive. Les playlists ont leur propre phrase.
                            val nothing = pageCount == 0 && !uiState.isScanning && page in EMPTY_WORDS
                            val settledEmpty by androidx.compose.runtime.produceState(false, nothing, page) {
                                value = false
                                if (nothing) { kotlinx.coroutines.delay(400); value = true }
                            }
                            if (pageCount == 0 && (q.isNotBlank() || settledEmpty)) {
                                val u = com.ikko.aura.ui.components.designUnit()
                                val emptyMessage = if (q.isNotBlank()) {
                                    t("Aucun résultat", "No Results")
                                } else if (uiState.originFilter == com.ikko.aura.viewmodel.LibraryOriginFilter.ALL) {
                                    when (page) {
                                        LibraryFilter.TRACKS -> t("Aucun titre pour le moment", "No songs yet")
                                        LibraryFilter.ALBUMS -> t("Aucun album pour le moment", "No albums yet")
                                        LibraryFilter.ARTISTS -> t("Aucun artiste pour le moment", "No artists yet")
                                        else -> ""
                                    }
                                } else {
                                    when (page) {
                                        LibraryFilter.TRACKS -> t("Aucun titre avec ce filtre", "No songs match this filter")
                                        LibraryFilter.ALBUMS -> t("Aucun album avec ce filtre", "No albums match this filter")
                                        LibraryFilter.ARTISTS -> t("Aucun artiste avec ce filtre", "No artists match this filter")
                                        else -> ""
                                    }
                                }
                                androidx.compose.material3.Text(
                                    emptyMessage,
                                    color = com.ikko.aura.ui.theme.rememberListInk().title.copy(alpha = 0.6f),
                                    style = androidx.compose.ui.text.TextStyle(
                                        fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
                                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                        fontSize = com.ikko.aura.ui.components.designSp(40f),
                                    ),
                                    modifier = Modifier.padding(start = u * 40f, top = u * 260f),
                                )
                            }
                        }

                        // The search bar goes up with the list's scroll and leaves, as the first line of the page does (the buttons do not move).
                        // Mounted on stage >= 1 (0.16f, before any grid row) via a boolean derivedStateOf so stage 0 never stacks
                        // root glass pills on Frame 1, and stages 2..3 never recompose the WindowPage body.
                        val pageScroll = com.ikko.aura.LocalLibraryScrollPx.current
                        val barState = com.ikko.aura.ui.components.LocalBarPart.current
                        val headerReady = remember(barState) {
                            androidx.compose.runtime.derivedStateOf { (barState?.value ?: com.ikko.aura.ui.components.BAR_WHOLE) >= 1 }
                        }
                        if (headerReady.value) LibraryPageHeader(
                            filter = page,
                            count = pageCount,
                            sort = uiState.sort,
                            sortMenu = sortMenu,
                            onBack = ::closePage,
                            query = pageQuery,
                            onQueryChange = { pageQuery = it },
                            onShuffle = {
                                scope.launch {
                                    val queue = libraryViewModel.smartShuffle()
                                    if (queue.isNotEmpty()) playerViewModel.playQueue(queue, 0, shuffle = true, alreadyShuffled = true)
                                }
                            },
                            onCreate = { creatingPlaylist = true },
                            visibleProgress = { subMenuHeaderVisible.value },
                            listScrolled = {
                                when (page) {
                                    LibraryFilter.TRACKS -> tracksGridState.firstVisibleItemIndex > 0 || tracksGridState.firstVisibleItemScrollOffset > 0
                                    LibraryFilter.ALBUMS -> albumsGridState.firstVisibleItemIndex > 0 || albumsGridState.firstVisibleItemScrollOffset > 0
                                    LibraryFilter.ARTISTS -> artistsListState.firstVisibleItemIndex > 0 || artistsListState.firstVisibleItemScrollOffset > 0
                                    LibraryFilter.PLAYLISTS -> playlistsListState.firstVisibleItemIndex > 0 || playlistsListState.firstVisibleItemScrollOffset > 0
                                    LibraryFilter.RECENT, LibraryFilter.GENRES -> false
                                }
                            },
                            onScrollToTop = {
                                scope.launch {
                                    // Fast-path return to top: when deep in a long list, jumping first to ~3 rows below
                                    // the top skips composing/decoding hundreds of intermediate items while the IME slides up,
                                    // then smoothly glides the final 3 rows into item 0 at 96 Hz.
                                    suspend fun smoothToTop(state: androidx.compose.foundation.lazy.grid.LazyGridState, cols: Int) {
                                        val jumpIdx = cols * 3
                                        if (state.firstVisibleItemIndex > jumpIdx) {
                                            state.scrollToItem(jumpIdx)
                                        }
                                        state.animateScrollToItem(0)
                                    }
                                    when (page) {
                                        LibraryFilter.TRACKS -> smoothToTop(tracksGridState, if (uiState.trackLayoutMode == TrackLayoutMode.LIST) 1 else 2)
                                        LibraryFilter.ALBUMS -> smoothToTop(
                                            albumsGridState,
                                            when (uiState.albumLayoutMode) {
                                                AlbumLayoutMode.LIST -> 1
                                                AlbumLayoutMode.GRID_2 -> 2
                                                AlbumLayoutMode.GRID_3 -> 3
                                            },
                                        )
                                        LibraryFilter.ARTISTS -> smoothToTop(
                                            artistsListState,
                                            when (uiState.artistLayoutMode) {
                                                com.ikko.aura.data.ArtistLayoutMode.LIST -> 1
                                                com.ikko.aura.data.ArtistLayoutMode.GRID_2 -> 2
                                                com.ikko.aura.data.ArtistLayoutMode.GRID_3 -> 3
                                            },
                                        )
                                        LibraryFilter.PLAYLISTS -> smoothToTop(
                                            playlistsListState,
                                            when (uiState.playlistLayoutMode) {
                                                AlbumLayoutMode.LIST -> 1
                                                AlbumLayoutMode.GRID_2 -> 2
                                                AlbumLayoutMode.GRID_3 -> 3
                                            },
                                        )
                                        LibraryFilter.RECENT, LibraryFilter.GENRES -> Unit
                                    }
                                    settleHeaderAfterJump(true)
                                    subMenuHeaderVisible.snapTo(1f)
                                }
                            },
                            pageAlpha = { if (libraryTripRunning(hero)) 1f else clip.value },
                        )
                    }
                    }
                    }
                }
            } }
        }
    }
    if (creatingPlaylist) {
        com.ikko.aura.ui.components.CreatePlaylistDialog(
            onDismiss = { creatingPlaylist = false },
            onCreate = { name, artworkUri ->
                playlistsViewModel.createPlaylist(name, artworkUri)
                creatingPlaylist = false
            },
            onCreateSmart = { name, artworkUri, rule ->
                playlistsViewModel.createSmartPlaylist(name, artworkUri, rule)
                creatingPlaylist = false
            },
            countOf = playlistsViewModel::smartCount,
        )
    }
    // Over the whole page and outside the header's clip: the glass has to be able to leave the header's bounds.
    // The design's sort menu: a check button above it, three rows, the chosen one on a lit bed in the accent.
    // A new sort leaves each list where it stood: the same place on the page, its contents in the new order. Asked for in the composition that
    // brings the new order, before it is laid out: the lists are keyed, and left to themselves they followed the row that was at their top to
    // wherever the new order put it (a jump into the middle of the albums), and an effect a frame later sent them all back to the top.
    val lastSortedBy = remember { arrayOf(uiState.sort) }
    if (uiState.sort != lastSortedBy[0]) {
        lastSortedBy[0] = uiState.sort
        androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation {
            tracksGridState.requestScrollToItem(tracksGridState.firstVisibleItemIndex, tracksGridState.firstVisibleItemScrollOffset)
            albumsGridState.requestScrollToItem(albumsGridState.firstVisibleItemIndex, albumsGridState.firstVisibleItemScrollOffset)
            artistsListState.requestScrollToItem(artistsListState.firstVisibleItemIndex, artistsListState.firstVisibleItemScrollOffset)
            playlistsListState.requestScrollToItem(playlistsListState.firstVisibleItemIndex, playlistsListState.firstVisibleItemScrollOffset)
        }
    }
    fun pickSort(target: LibrarySort) {
        libraryViewModel.setSort(target)
        sortMenu.close()
    }
    var menuSubPage by remember { mutableStateOf(0) } // 0 = root, 1 = sort, 2 = filter
    androidx.compose.runtime.LaunchedEffect(sortMenu.isOpen) { if (!sortMenu.isOpen) menuSubPage = 0 }
    val currentSortState = androidx.compose.runtime.rememberUpdatedState(uiState.sort)
    val currentPageState = androidx.compose.runtime.rememberUpdatedState(page)
    val currentOriginState = androidx.compose.runtime.rememberUpdatedState(uiState.originFilter)
    val currentAlbumLayoutState = androidx.compose.runtime.rememberUpdatedState(uiState.albumLayoutMode)
    val currentTrackLayoutState = androidx.compose.runtime.rememberUpdatedState(uiState.trackLayoutMode)
    val currentArtistLayoutState = androidx.compose.runtime.rememberUpdatedState(uiState.artistLayoutMode)
    val currentPlaylistLayoutState = androidx.compose.runtime.rememberUpdatedState(uiState.playlistLayoutMode)
    val m3uScope = androidx.compose.runtime.rememberCoroutineScope()
    val m3uImportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        m3uScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val text = runCatching {
                m3uContext.contentResolver.openInputStream(uri)?.use { it.bufferedReader(Charsets.UTF_8).readText() }
            }.getOrNull().orEmpty()
            val imported = com.ikko.aura.data.playlist.M3uCodec.importM3u(text, uiState.tracks)
            val fileName = runCatching {
                m3uContext.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
            }.getOrNull()
            val plName = com.ikko.aura.data.playlist.M3uCodec.nameOf(fileName, uri.lastPathSegment)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                if (imported.tracks.isEmpty()) {
                    com.ikko.aura.ui.components.Notice.say(tr("Aucun titre trouvé", "No songs found"))
                } else {
                    m3uPlaylistsVm.createPlaylistAndAddTracks(plName, imported.tracks.map { it.id })
                    com.ikko.aura.ui.components.Notice.say(imported.summary(plName), long = true)
                }
            }
        }
    }

    com.ikko.aura.ui.components.DesignMenu(
        state = sortMenu,
        shade = 0.16f,
        closeIcon = CupertinoIcons.Check,
    ) {
        val currentSort = currentSortState.value
        val currentPage = currentPageState.value
        val currentOrigin = currentOriginState.value
        val hasArtistSort = currentPage == LibraryFilter.TRACKS || currentPage == LibraryFilter.ALBUMS
        val hasOriginFilter = currentPage == LibraryFilter.TRACKS || currentPage == LibraryFilter.ALBUMS || currentPage == LibraryFilter.ARTISTS

        val sortLabel = when {
            currentSort == LibrarySort.DATE_ADDED -> t("Ajoutés récemment", "Recently Added")
            hasArtistSort && currentSort == LibrarySort.ARTIST -> t("Artiste", "Artist")
            currentPage == LibraryFilter.TRACKS && currentSort == LibrarySort.DURATION -> t("Durée", "Duration")
            else -> if (hasArtistSort) t("Titre", "Title") else t("Nom", "Name")
        }
        val originLabel = when (currentOrigin) {
            com.ikko.aura.viewmodel.LibraryOriginFilter.ALL -> null
            com.ikko.aura.viewmodel.LibraryOriginFilter.FAVORITES -> t("Favoris", "Favorites")
            com.ikko.aura.viewmodel.LibraryOriginFilter.ON_DEVICE -> t("Sur l'appareil", "On Device")
            com.ikko.aura.viewmodel.LibraryOriginFilter.DOWNLOADED -> t("Téléchargés", "Downloaded")
            com.ikko.aura.viewmodel.LibraryOriginFilter.ONLINE -> t("En ligne", "Online")
        }

        when (menuSubPage) {
            1 -> {
                com.ikko.aura.ui.components.DesignMenuRow(
                    label = t("Trier par", "Sort By"),
                    iconName = "chevron_left",
                    keepOpen = true,
                    onClick = { menuSubPage = 0 },
                )
                com.ikko.aura.ui.components.DesignMenuDivider()
                com.ikko.aura.ui.components.DesignMenuRow(
                    label = if (hasArtistSort) t("Titre", "Title") else t("Nom", "Name"),
                    onClick = { pickSort(LibrarySort.NAME) },
                    selected = when (currentPage) {
                        LibraryFilter.TRACKS -> currentSort == LibrarySort.NAME
                        LibraryFilter.ALBUMS -> currentSort == LibrarySort.NAME || currentSort == LibrarySort.DURATION
                        else -> currentSort != LibrarySort.DATE_ADDED
                    },
                )
                if (hasArtistSort) {
                    com.ikko.aura.ui.components.DesignMenuRow(
                        label = t("Artiste", "Artist"),
                        onClick = { pickSort(LibrarySort.ARTIST) },
                        selected = currentSort == LibrarySort.ARTIST,
                    )
                }
                com.ikko.aura.ui.components.DesignMenuRow(
                    label = t("Ajoutés récemment", "Recently Added"),
                    onClick = { pickSort(LibrarySort.DATE_ADDED) },
                    selected = currentSort == LibrarySort.DATE_ADDED,
                )
                if (currentPage == LibraryFilter.TRACKS) {
                    com.ikko.aura.ui.components.DesignMenuRow(
                        label = t("Durée", "Duration"),
                        onClick = { pickSort(LibrarySort.DURATION) },
                        selected = currentSort == LibrarySort.DURATION,
                    )
                }
            }
            2 -> {
                com.ikko.aura.ui.components.DesignMenuRow(
                    label = t("Filtrer par", "Filter By"),
                    iconName = "chevron_left",
                    keepOpen = true,
                    onClick = { menuSubPage = 0 },
                )
                com.ikko.aura.ui.components.DesignMenuDivider()
                com.ikko.aura.ui.components.DesignMenuRow(
                    label = t("Tous", "All"),
                    onClick = { libraryViewModel.setOriginFilter(com.ikko.aura.viewmodel.LibraryOriginFilter.ALL); sortMenu.close() },
                    selected = currentOrigin == com.ikko.aura.viewmodel.LibraryOriginFilter.ALL,
                )
                com.ikko.aura.ui.components.DesignMenuRow(
                    label = t("Favoris", "Favorites"),
                    onClick = { libraryViewModel.setOriginFilter(com.ikko.aura.viewmodel.LibraryOriginFilter.FAVORITES); sortMenu.close() },
                    selected = currentOrigin == com.ikko.aura.viewmodel.LibraryOriginFilter.FAVORITES,
                )
                com.ikko.aura.ui.components.DesignMenuRow(
                    label = t("Sur l'appareil", "On Device"),
                    onClick = { libraryViewModel.setOriginFilter(com.ikko.aura.viewmodel.LibraryOriginFilter.ON_DEVICE); sortMenu.close() },
                    selected = currentOrigin == com.ikko.aura.viewmodel.LibraryOriginFilter.ON_DEVICE,
                )
                com.ikko.aura.ui.components.DesignMenuRow(
                    label = t("Téléchargés", "Downloaded"),
                    onClick = { libraryViewModel.setOriginFilter(com.ikko.aura.viewmodel.LibraryOriginFilter.DOWNLOADED); sortMenu.close() },
                    selected = currentOrigin == com.ikko.aura.viewmodel.LibraryOriginFilter.DOWNLOADED,
                )
                com.ikko.aura.ui.components.DesignMenuRow(
                    label = t("En ligne", "Online"),
                    onClick = { libraryViewModel.setOriginFilter(com.ikko.aura.viewmodel.LibraryOriginFilter.ONLINE); sortMenu.close() },
                    selected = currentOrigin == com.ikko.aura.viewmodel.LibraryOriginFilter.ONLINE,
                )
            }
            else -> {
                // Visual layout strip at the top (Liste / Grille 2×2 / Grille 3×3 or Liste / 2 colonnes).
                when (currentPage) {
                    LibraryFilter.ALBUMS -> {
                        val mode = currentAlbumLayoutState.value
                        com.ikko.aura.ui.components.DesignMenuTiles(
                            listOf(
                                com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord(
                                    id = "album_list",
                                    label = t("Liste", "List"),
                                    icon = "list",
                                    selected = mode == AlbumLayoutMode.LIST,
                                    keepOpen = true,
                                    onSelect = { libraryViewModel.setAlbumLayoutMode(AlbumLayoutMode.LIST) },
                                ),
                                com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord(
                                    id = "album_grid2",
                                    label = t("Grille 2×2", "2×2 Grid"),
                                    icon = "grid",
                                    selected = mode == AlbumLayoutMode.GRID_2,
                                    keepOpen = true,
                                    onSelect = { libraryViewModel.setAlbumLayoutMode(AlbumLayoutMode.GRID_2) },
                                ),
                                com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord(
                                    id = "album_grid3",
                                    label = t("Grille 3×3", "3×3 Grid"),
                                    icon = "grid3",
                                    selected = mode == AlbumLayoutMode.GRID_3,
                                    keepOpen = true,
                                    onSelect = { libraryViewModel.setAlbumLayoutMode(AlbumLayoutMode.GRID_3) },
                                ),
                            ),
                        )
                        com.ikko.aura.ui.components.DesignMenuDivider()
                    }
                    LibraryFilter.TRACKS -> {
                        val mode = currentTrackLayoutState.value
                        com.ikko.aura.ui.components.DesignMenuTiles(
                            listOf(
                                com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord(
                                    id = "track_list",
                                    label = t("Liste", "List"),
                                    icon = "list",
                                    selected = mode == TrackLayoutMode.LIST,
                                    keepOpen = true,
                                    onSelect = { libraryViewModel.setTrackLayoutMode(TrackLayoutMode.LIST) },
                                ),
                                com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord(
                                    id = "track_grid2",
                                    label = t("2 colonnes", "2 Columns"),
                                    icon = "columns2",
                                    selected = mode == TrackLayoutMode.GRID_2,
                                    keepOpen = true,
                                    onSelect = { libraryViewModel.setTrackLayoutMode(TrackLayoutMode.GRID_2) },
                                ),
                            ),
                        )
                        com.ikko.aura.ui.components.DesignMenuDivider()
                    }
                    LibraryFilter.ARTISTS -> {
                        val mode = currentArtistLayoutState.value
                        com.ikko.aura.ui.components.DesignMenuTiles(
                            listOf(
                                com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord(
                                    id = "artist_list",
                                    label = t("Liste", "List"),
                                    icon = "list",
                                    selected = mode == com.ikko.aura.data.ArtistLayoutMode.LIST,
                                    keepOpen = true,
                                    onSelect = { libraryViewModel.setArtistLayoutMode(com.ikko.aura.data.ArtistLayoutMode.LIST) },
                                ),
                                com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord(
                                    id = "artist_grid2",
                                    label = t("Grille 2×2", "2×2 Grid"),
                                    icon = "grid",
                                    selected = mode == com.ikko.aura.data.ArtistLayoutMode.GRID_2,
                                    keepOpen = true,
                                    onSelect = { libraryViewModel.setArtistLayoutMode(com.ikko.aura.data.ArtistLayoutMode.GRID_2) },
                                ),
                                com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord(
                                    id = "artist_grid3",
                                    label = t("Grille 3×3", "3×3 Grid"),
                                    icon = "grid3",
                                    selected = mode == com.ikko.aura.data.ArtistLayoutMode.GRID_3,
                                    keepOpen = true,
                                    onSelect = { libraryViewModel.setArtistLayoutMode(com.ikko.aura.data.ArtistLayoutMode.GRID_3) },
                                ),
                            ),
                        )
                        com.ikko.aura.ui.components.DesignMenuDivider()
                    }
                    LibraryFilter.PLAYLISTS -> {
                        val mode = currentPlaylistLayoutState.value
                        com.ikko.aura.ui.components.DesignMenuTiles(
                            listOf(
                                com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord(
                                    id = "playlist_list",
                                    label = t("Liste", "List"),
                                    icon = "list",
                                    selected = mode == AlbumLayoutMode.LIST,
                                    keepOpen = true,
                                    onSelect = { libraryViewModel.setPlaylistLayoutMode(AlbumLayoutMode.LIST) },
                                ),
                                com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord(
                                    id = "playlist_grid2",
                                    label = t("Grille 2×2", "2×2 Grid"),
                                    icon = "grid",
                                    selected = mode == AlbumLayoutMode.GRID_2,
                                    keepOpen = true,
                                    onSelect = { libraryViewModel.setPlaylistLayoutMode(AlbumLayoutMode.GRID_2) },
                                ),
                                com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord(
                                    id = "playlist_grid3",
                                    label = t("Grille 3×3", "3×3 Grid"),
                                    icon = "grid3",
                                    selected = mode == AlbumLayoutMode.GRID_3,
                                    keepOpen = true,
                                    onSelect = { libraryViewModel.setPlaylistLayoutMode(AlbumLayoutMode.GRID_3) },
                                ),
                            ),
                        )
                        com.ikko.aura.ui.components.DesignMenuDivider()
                    }
                    else -> Unit
                }

                com.ikko.aura.ui.components.DesignMenuRow(
                    label = t("Trier par", "Sort By"),
                    subtitle = sortLabel,
                    iconName = "sort",
                    chevron = true,
                    keepOpen = true,
                    onClick = { menuSubPage = 1 },
                )

                if (hasOriginFilter) {
                    com.ikko.aura.ui.components.DesignMenuRow(
                        label = t("Filtrer par", "Filter By"),
                        subtitle = originLabel,
                        iconName = "filter",
                        chevron = true,
                        keepOpen = true,
                        onClick = { menuSubPage = 2 },
                    )
                    if (currentOrigin != com.ikko.aura.viewmodel.LibraryOriginFilter.ALL) {
                        com.ikko.aura.ui.components.DesignMenuDivider()
                        com.ikko.aura.ui.components.DesignMenuRow(
                            label = t("Réinitialiser les filtres", "Reset Filters"),
                            iconName = "sliders",
                            onClick = {
                                libraryViewModel.setOriginFilter(com.ikko.aura.viewmodel.LibraryOriginFilter.ALL)
                                sortMenu.close()
                            },
                        )
                    }
                }
                if (currentPage == LibraryFilter.TRACKS) {
                    com.ikko.aura.ui.components.DesignMenuDivider()
                    com.ikko.aura.ui.components.DesignMenuRow(
                        label = t("Sélectionner", "Select"),
                        icon = CupertinoIcons.Check,
                        onClick = {
                            sortMenu.close()
                            selectingTracks = true
                        },
                    )
                    com.ikko.aura.ui.components.DesignMenuRow(
                        label = t("Parcourir par dossiers", "Browse Folders"),
                        iconName = "folder",
                        chevron = true,
                        onClick = {
                            sortMenu.close()
                            navController.slideTo(hero, com.ikko.aura.navigation.AuraDestination.LibraryPagePattern.route("folders"))
                        },
                    )
                    com.ikko.aura.ui.components.DesignMenuRow(
                        label = t("Détecter les doublons", "Find Duplicates"),
                        iconName = "copy",
                        chevron = true,
                        onClick = {
                            sortMenu.close()
                            navController.slideTo(hero, com.ikko.aura.navigation.AuraDestination.Duplicates.route)
                        },
                    )
                } else if (currentPage == LibraryFilter.PLAYLISTS) {
                    com.ikko.aura.ui.components.DesignMenuDivider()
                    com.ikko.aura.ui.components.DesignMenuRow(
                        label = t("Importer (.m3u)", "Import (.m3u)"),
                        icon = CupertinoIcons.PlaylistAdd,
                        onClick = {
                            sortMenu.close()
                            m3uImportLauncher.launch(arrayOf("audio/x-mpegurl", "audio/mpegurl", "text/plain", "*/*"))
                        },
                    )
                }
            }
        }
    }
    }
    }
    }
}

private fun countLabel(count: Int, noun: String): String {
    val number = java.text.NumberFormat.getIntegerInstance(AppLocale.locale).format(count)
    return "$number $noun" + if (count > 1) "s" else ""
}

@Composable
private fun TrackList(
    tracks: List<Track>,
    sort: LibrarySort,
    layoutMode: TrackLayoutMode,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    nowPlayingProvider: () -> Pair<String?, Boolean>,
    onTrackClick: (Int) -> Unit,
    onTrackLongPress: (Track) -> Unit,
    onQueueNext: (Track) -> Unit,
    onJumped: (Boolean) -> Unit,
    filtering: Boolean = false,
    isTrackSelected: (String) -> Boolean = { false },
) {
    val u = com.ikko.aura.ui.components.designUnit()
    // The setting of the Réglages: a list (one column of rows) or two columns of them.
    val columns = if (layoutMode == TrackLayoutMode.LIST) 1 else 2
    val activePageKey = LocalLibraryPageKey.current
    val rowsBuiltState = com.ikko.aura.ui.components.rememberRowsBuilt(rowsPerFrame = 3, rowsMax = 15)
    val markSpace = remember(tracks) { com.ikko.aura.ui.components.hasSongMarks(tracks) }
    val sortAnimating = rememberSortAnimating(sort)
    IndexedList(
        target = rememberScrollTarget(gridState),
        indexKeys = remember(tracks, sort) { tracks.indexKeysFor(sort, { it.title }, { it.artist }) },
        onJumped = onJumped,
    ) {
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize(),
            flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
            contentPadding = PaddingValues(
                start = u * 40f,
                end = u * 40f,
                top = u * (if (columns > 1) 236f else com.ikko.aura.ui.components.ImageRowSize.LIST_TOP),
                bottom = listBottomPadding() + 12.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(u * 40f),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            val rowsBuilt = rowsBuiltState.value
            val visibleTracks = if (rowsBuilt < tracks.size) tracks.subList(0, rowsBuilt) else tracks
            gridItemsIndexed(visibleTracks, key = { _, track -> track.id }, contentType = { _, _ -> "track" }) { index, track ->
                val isSelected by remember(track.id, isTrackSelected) { androidx.compose.runtime.derivedStateOf { isTrackSelected(track.id) } }
                Box(
                    Modifier
                        .then(
                            if (filtering || !sortAnimating) Modifier else Modifier.animateItem(
                                fadeInSpec = ITEM_FADE_IN_SPEC,
                                fadeOutSpec = ITEM_FADE_OUT_SPEC,
                                placementSpec = ITEM_PLACEMENT_SPEC,
                            ),
                        )
                        .then(
                            if (isSelected) Modifier
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.14f))
                            else Modifier,
                        )
                        .heroRipple(pageKey = activePageKey)
                        .heroRise(index, rows = true),
                ) {
                val isCurrentTrack by remember(track.id) { androidx.compose.runtime.derivedStateOf { nowPlayingProvider().first == track.id } }
                val isPlayingAudio by remember(track.id) {
                    androidx.compose.runtime.derivedStateOf {
                        val np = nowPlayingProvider()
                        np.first == track.id && np.second
                    }
                }
                com.ikko.aura.ui.components.SwipeToQueueRow(onQueueNext = if (columns > 1) null else remember(onQueueNext, track) { { onQueueNext(track) } }) {
                    LibraryTrackRow(
                    track = track,
                    playing = isCurrentTrack,
                    isPlayingAudio = isPlayingAudio,
                    compact = columns > 1,
                    onClick = remember(onTrackClick, index) { { onTrackClick(index) } },
                    onLongClick = remember(onTrackLongPress, track) { { onTrackLongPress(track) } },
                    markSpace = markSpace,
                )
                }
                }
            }
        }
    }
}

/**
 * Which of the library's albums are not on the device: added to it (with the plus) but not downloaded. The lists mark them with the
 * download arrow, so an album that is only a stream is not taken for files. The songs' own marks are read by each row (see SongRowEnd).
 */
internal class OffDevice(private val offAlbums: Set<Long>, private val wholeAlbums: Set<Long>) {
    fun album(album: Album) = album.id in offAlbums
    fun albumDownloaded(album: Album) = album.id in wholeAlbums
    fun markOf(album: Album): com.ikko.aura.ui.components.SongMark? = when (album.id) {
        in offAlbums -> com.ikko.aura.ui.components.SongMark.Away
        in wholeAlbums -> com.ikko.aura.ui.components.SongMark.Here
        else -> null
    }
    /** Une marque quelque part : la liste en garde la place sur toutes ses lignes. */
    val marksAlbums: Boolean get() = offAlbums.isNotEmpty() || wholeAlbums.isNotEmpty()
}

private val EMPTY_WORDS = mapOf(LibraryFilter.TRACKS to "titre", LibraryFilter.ALBUMS to "album", LibraryFilter.ARTISTS to "artiste")

internal val LocalOffDevice = androidx.compose.runtime.compositionLocalOf { OffDevice(emptySet(), emptySet()) }

internal class FavoriteMarks(
    private val trackIds: Set<String>,
    private val albumIds: Set<Long>,
    private val artistKeys: Set<String>,
) {
    fun track(track: Track) = track.id in trackIds
    fun album(album: Album) = album.id in albumIds
    fun artist(artist: Artist) = com.ikko.aura.reco.ArtistNames.primaryKey(artist.name) in artistKeys
}

internal val LocalFavorites = androidx.compose.runtime.compositionLocalOf { FavoriteMarks(emptySet(), emptySet(), emptySet()) }

/** Soft translucent filled circle with a clean cutout checkmark inside (EvenOdd vector: 0 Offscreen FBOs, 0 allocations). */
internal val DownloadedCircleIcon: androidx.compose.ui.graphics.vector.ImageVector by lazy(LazyThreadSafetyMode.NONE) {
    androidx.compose.ui.graphics.vector.ImageVector.Builder(
        name = "DownloadedCircle",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        val nodes = androidx.compose.ui.graphics.vector.PathParser()
            .parsePathString(
                "M12,1 A11,11 0 1,0 12,23 A11,11 0 1,0 12,1 Z " +
                    "M17.35,8.05 A1.35,1.35 0 0,1 17.35,9.95 L11.45,15.85 A1.35,1.35 0 0,1 9.55,15.85 L6.65,12.95 A1.35,1.35 0 0,1 8.55,11.05 L10.5,13.0 L15.45,8.05 A1.35,1.35 0 0,1 17.35,8.05 Z",
            )
            .toNodes()
        addPath(
            pathData = nodes,
            pathFillType = androidx.compose.ui.graphics.PathFillType.EvenOdd,
            fill = androidx.compose.ui.graphics.SolidColor(Color.White),
        )
    }.build()
}

@Composable
internal fun DownloadedCircleBadge(
    tint: Color,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Icon(
        imageVector = DownloadedCircleIcon,
        contentDescription = t("Téléchargé", "Downloaded"),
        tint = tint,
        modifier = modifier.size(size),
    )
}

/** The small star beside the name of a liked song, album or artist, centred to the eye on the letters of that name ([nameSize], in design units). */
@Composable
internal fun FavoriteStarMark(
    tint: Color,
    size: Dp,
    nameSize: Float,
    modifier: Modifier = Modifier,
) {
    val drop = com.ikko.aura.ui.components.designUnit() * com.ikko.aura.ui.components.starDrop(nameSize)
    Icon(
        imageVector = com.ikko.aura.ui.theme.CupertinoIcons.StarFilled,
        contentDescription = t("Favori", "Favorite"),
        tint = tint,
        modifier = modifier.offset(y = drop).size(size),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryTrackRow(
    track: Track, playing: Boolean, isPlayingAudio: Boolean, compact: Boolean,
    onClick: () -> Unit, onLongClick: () -> Unit, markSpace: Boolean = false,
) {
    // Worked out once per song, not on each composition of its row.
    val length = remember(track.durationMs) { com.ikko.aura.ui.components.songLength(track.durationMs) }
    val coverKey = remember(track.albumId) { track.albumId.toString() }
    // The guests under the title ("Angèle feat. Dua Lipa"), from the song's tags, its title, and its page once read.
    val credits = com.ikko.aura.ui.components.rememberCredits(track)
    val title = remember(track.title) { com.ikko.aura.reco.TrackCredits.cleanTitle(track.title) }
    val line = remember(track.title, track.artist, credits) { com.ikko.aura.reco.TrackCredits.libraryLine(track.title, track.artist, credits) }
    LibraryListRow(
        coverUri = track.artworkUri, coverKey = coverKey, coverDescription = track.album,
        title = title, subtitle = line,
        trailingText = length,
        playing = playing, isPlayingAudio = isPlayingAudio, accent = Color.Unspecified, compact = compact,
        onClick = onClick, onLongClick = onLongClick,
        trackId = track.id, markSpace = markSpace,
        favorite = LocalFavorites.current.track(track),
        scaled = !compact,
    )
}

/**
 * A row of the lists (songs, albums): a rounded cover, the title in bold and the line under it paler, a figure on the right
 * (a song's length, an album's count); a long press opens the menu. A hairline under it starts where the words do
 * and runs to the margin. A song that is playing has its cover veiled with the live 5-band audio waveform in the accent.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LibraryListRow(
    coverUri: android.net.Uri?, coverKey: String, coverDescription: String?,
    title: String, subtitle: String, trailingText: String?,
    playing: Boolean, accent: Color, compact: Boolean,
    onClick: () -> Unit, onLongClick: () -> Unit,
    /** Explicit playing state for the cover waveform; when null, follows live audio sink activity. */
    isPlayingAudio: Boolean? = null,
    /** The song of the row, whose download the row shows at its end (see [com.ikko.aura.ui.components.SongRowEnd]). */
    trackId: String? = null,
    /** For a row that is not a song (an album): whether it is on the device. */
    mark: com.ikko.aura.ui.components.SongMark? = null,
    /** The list shows downloads: every row keeps their place, so the figures stay on one line. */
    markSpace: Boolean = false,
    /** Shown with a small star beside the title: the song or album is favorited. */
    favorite: Boolean = false,
    /** A chevron at the end: the row opens a page and has no menu. */
    chevron: Boolean = false,
    /** The row opens a page that hangs on its cover: the trip's key, then where the row and its cover are. */
    windowKey: String? = null,
    rowAnchor: com.ikko.aura.ui.components.HeroAnchor? = null,
    coverAnchor: com.ikko.aura.ui.components.HeroAnchor? = null,
    titleAnchor: com.ikko.aura.ui.components.HeroAnchor? = null,
    /** At the app's own scale (see [com.ikko.aura.ui.components.ImageRow]); the pages of the Réglages keep the row they had. */
    scaled: Boolean = false,
) {
    val hero = com.ikko.aura.ui.components.LocalHero.current
    val opens = windowKey != null && rowAnchor != null && coverAnchor != null
    val u = com.ikko.aura.ui.components.designUnit()
    // Every album cover has Apple Music's small corners, the same everywhere (the Home's four cards and the mini player aside).
    val coverShape = com.ikko.aura.ui.theme.AuraShapes.AlbumCover
    val face = com.ikko.aura.ui.theme.AuraFontFamily
    val hairlineStart = u * (116f + 28f)
    val hairlineHeight = u * 1.5f
    val touched = Modifier
        .then(
            if (opens) Modifier.pressBeforeWindow(windowKey!!, hero, row = true).windowCard(windowKey, rowAnchor!!, hero).windowCaption(windowKey, rowAnchor, hero)
            else Modifier.pressScale(
                pressedScale = 0.965f,
                highlightAlpha = com.ikko.aura.ui.components.LIST_ROW_PRESS_ALPHA,
                highlightRadius = com.ikko.aura.ui.components.LIST_ROW_PRESS_RADIUS,
                highlightOutset = if (compact) 6.dp else 8.dp,
                highlightInsetY = 2.dp,
            ),
        )
        .combinedClickable(
            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
            indication = null,
            onClick = onClick,
            onLongClick = onLongClick,
        )
    val coverSide = u * (if (scaled) com.ikko.aura.ui.components.ImageRowSize.IMAGE else 116f)
    val cover = @Composable {
        Box(
            Modifier.size(coverSide)
                .then(if (opens) Modifier.heroAnchor(windowKey!!, coverAnchor!!).windowElement(windowKey, coverAnchor, hero) else Modifier)
                .then(if (playing) Modifier.clip(coverShape) else Modifier),
        ) {
            com.ikko.aura.ui.components.AlbumArt(
                uri = coverUri, contentDescription = coverDescription, shape = coverShape,
                modifier = Modifier.fillMaxSize(), targetSizeDp = coverSide, cacheKey = coverKey,
            )
            if (playing) {
                PlayingLevelVeil(accent = accent, isPlaying = isPlayingAudio, compact = compact)
            }
        }
    }
    // On a page lit by a cover (the artist's ranking) the type takes that page's pastel; elsewhere it keeps the library's own ink.
    val nameLine = @Composable {
        com.ikko.aura.ui.components.RowName {
            LibraryRowTitle(
                title = title,
                playing = playing,
                accent = accent,
                face = face,
                scaled = scaled,
                modifier = Modifier.weight(1f, fill = false)
                    .then(if (opens && titleAnchor != null) Modifier.heroAnchor(windowKey!!, titleAnchor, com.ikko.aura.ui.components.HeroState.ROLE_TITLE) else Modifier),
            )
            if (favorite) {
                FavoriteStarMark(
                    tint = com.ikko.aura.ui.theme.vibrantTitle(LibInk).copy(alpha = 0.80f),
                    size = u * (if (scaled) com.ikko.aura.ui.components.ImageRowSize.STAR else 28f),
                    nameSize = if (scaled) com.ikko.aura.ui.components.TextScale.NAME else 40f,
                )
            }
        }
    }
    val end = @Composable {
        val ring = @Composable { if (accent != Color.Unspecified) accent else com.ikko.aura.ui.components.rememberPlayerAccent() }
        val figure = if (compact) null else trailingText
        if (trackId != null) com.ikko.aura.ui.components.SongRowEnd(trackId, figure, markSpace, ring, spot = scaled)
        else com.ikko.aura.ui.components.SongRowEnd(mark, figure, markSpace, ring, spot = scaled)
    }
    if (scaled) {
        com.ikko.aura.ui.components.ImageRow(
            lined = true,
            modifier = Modifier.fillMaxWidth().rowHairline(u).then(touched),
            image = cover,
            name = nameLine,
            sub = {
                Text(
                    subtitle, style = com.ikko.aura.ui.components.rowSubText(), color = com.ikko.aura.ui.theme.vibrantSubtitle(LibMuted),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            },
            end = end,
        )
        return
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(u * 138f)
            .drawBehind {
                val startX = hairlineStart.toPx()
                val h = hairlineHeight.toPx()
                drawRect(
                    color = Color.White.copy(alpha = 0.16f),
                    topLeft = Offset(startX, size.height - h),
                    size = androidx.compose.ui.geometry.Size((size.width - startX).coerceAtLeast(0f), h),
                )
            },
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .then(touched),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(u * 28f),
        ) {
            cover()
            Column(Modifier.weight(1f)) {
                nameLine()
                Text(
                    subtitle, color = com.ikko.aura.ui.theme.vibrantSubtitle(LibMuted), fontFamily = face, fontWeight = FontWeight.Bold,
                    fontSize = com.ikko.aura.ui.components.designSp(32f), lineHeight = com.ikko.aura.ui.components.designSp(40f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            end()
            if (!compact) {
                if (chevron) Box(Modifier.size(u * 76f), contentAlignment = Alignment.Center) {
                    androidx.compose.material3.Icon(
                        com.ikko.aura.ui.theme.CupertinoIcons.ChevronRight, contentDescription = null,
                        tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(u * 40f),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayingLevelVeil(accent: Color, isPlaying: Boolean?, compact: Boolean) {
    val barColor = if (accent != Color.Unspecified) accent else com.ikko.aura.ui.components.rememberPlayerAccent()
    com.ikko.aura.ui.components.PlayingCoverVeil(
        color = barColor,
        isPlaying = isPlaying,
        width = if (compact) 22.dp else 26.dp,
        height = if (compact) 17.dp else 20.dp,
        barWidth = if (compact) 2.4.dp else 2.8.dp,
    )
}

@Composable
private fun LibraryRowTitle(
    title: String,
    playing: Boolean,
    accent: Color,
    face: androidx.compose.ui.text.font.FontFamily,
    modifier: Modifier = Modifier,
    scaled: Boolean = false,
) {
    val color = if (playing) {
        if (accent != Color.Unspecified) accent else com.ikko.aura.ui.components.rememberPlayerAccent()
    } else {
        com.ikko.aura.ui.theme.vibrantTitle(LibInk)
    }
    if (scaled) Text(title, modifier, color = color, style = com.ikko.aura.ui.components.rowNameText(), maxLines = 1, overflow = TextOverflow.Ellipsis)
    else Text(
        title, color = color, fontFamily = face, fontWeight = FontWeight.Bold,
        fontSize = com.ikko.aura.ui.components.designSp(40f), lineHeight = com.ikko.aura.ui.components.designSp(48f),
        maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
private fun AlbumGrid(
    albums: List<Album>,
    sort: LibrarySort,
    layoutMode: AlbumLayoutMode,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    navController: NavHostController,
    onAlbumLongPress: (Album) -> Unit,
    onJumped: (Boolean) -> Unit,
    filtering: Boolean = false,
) {
    // The setting of the Réglages: two or three columns of covers, or a list of rows.
    val isList = layoutMode == AlbumLayoutMode.LIST
    val columns = when (layoutMode) {
        AlbumLayoutMode.GRID_2 -> 2
        AlbumLayoutMode.GRID_3 -> 3
        AlbumLayoutMode.LIST -> 1
    }
    val u = com.ikko.aura.ui.components.designUnit()
    val coverShape = com.ikko.aura.ui.theme.AuraShapes.AlbumCover
    val titleFontSize = com.ikko.aura.ui.components.designSp(com.ikko.aura.ui.components.GridCellSize.name(columns))
    val titleLineHeight = com.ikko.aura.ui.components.designSp(com.ikko.aura.ui.components.GridCellSize.nameLine(columns))
    val artistFontSize = com.ikko.aura.ui.components.designSp(com.ikko.aura.ui.components.GridCellSize.sub(columns))
    val artistLineHeight = com.ikko.aura.ui.components.designSp(com.ikko.aura.ui.components.GridCellSize.subLine(columns))
    // The inks follow the background (the cover of the track playing): read here, and a change of them makes the styles anew.
    val libInk = LibInk
    val libMuted = LibMuted
    val titleStyle = remember(titleFontSize, titleLineHeight, libInk) {
        androidx.compose.ui.text.TextStyle(
            fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
            color = libInk,
            fontSize = titleFontSize,
            lineHeight = titleLineHeight,
            fontWeight = com.ikko.aura.ui.components.GridCellSize.weight(columns),
        )
    }
    val artistStyle = remember(artistFontSize, artistLineHeight, libMuted) {
        androidx.compose.ui.text.TextStyle(
            fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
            color = libMuted,
            fontSize = artistFontSize,
            lineHeight = artistLineHeight,
            fontWeight = FontWeight.Bold,
        )
    }
    // Exact 1:1 native screen pixel size for the cell width: ~2.6x faster decode & GPU upload than 260dp/180dp with identical sharpness.
    val targetArtDp = if (columns == 2) u * 487f else u * 316f
    val pageKey = LocalLibraryPageKey.current
    val rowsBuiltState = com.ikko.aura.ui.components.rememberRowsBuilt(rowsPerFrame = 3, rowsMax = 15)
    val sortAnimating = rememberSortAnimating(sort)
    IndexedList(
        target = rememberScrollTarget(gridState),
        onJumped = onJumped,
        indexKeys = remember(albums, sort) {
            albums.indexKeysFor(if (sort == LibrarySort.DURATION) LibrarySort.NAME else sort, { it.title }, { it.artist })
        },
    ) {
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = u * 40f,
                end = u * 40f,
                top = u * (if (isList) com.ikko.aura.ui.components.ImageRowSize.LIST_TOP else 236f),
                bottom = listBottomPadding() + 12.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(u * 26f),
            verticalArrangement = Arrangement.spacedBy(if (isList) 0.dp else u * 32f),
            flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
        ) {
            val rowsBuilt = rowsBuiltState.value
            val visibleAlbums = if (rowsBuilt < albums.size) albums.subList(0, rowsBuilt) else albums
            itemsIndexed(visibleAlbums, key = { _, album -> album.id }, contentType = { _, _ -> if (isList) "album_row" else "album_cell" }) { albumIndex, album ->
                Box(
                    Modifier
                        .then(
                            if (filtering || !sortAnimating) Modifier else Modifier.animateItem(
                                fadeInSpec = ITEM_FADE_IN_SPEC,
                                fadeOutSpec = ITEM_FADE_OUT_SPEC,
                                placementSpec = ITEM_PLACEMENT_SPEC,
                            ),
                        )
                        .heroRise(albumIndex, rows = true),
                ) {
                    AlbumGridCell(
                        album = album,
                        isList = isList,
                        columns = columns,
                        navController = navController,
                        onAlbumLongPress = onAlbumLongPress,
                        pageKey = pageKey,
                        hoistedTitleStyle = titleStyle,
                        hoistedArtistStyle = artistStyle,
                        hoistedTargetArtDp = targetArtDp,
                        hoistedLibInk = libInk,
                        hoistedLibMuted = libMuted,
                    )
                }
            }
        }
    }
}

/** One album of the album grid, as the library draws it: a row in the list layout, a cover with its title and artist in the grids. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AlbumGridCell(
    album: Album,
    isList: Boolean,
    columns: Int,
    navController: NavHostController,
    onAlbumLongPress: (Album) -> Unit,
    /** The hero page this grid lives in, when it is not a list of the library's own: its cells then stay while the trip that came to it rests. */
    pageKey: String? = null,
    hoistedTitleStyle: androidx.compose.ui.text.TextStyle? = null,
    hoistedArtistStyle: androidx.compose.ui.text.TextStyle? = null,
    hoistedTargetArtDp: Dp? = null,
    hoistedLibInk: Color = Color.Unspecified,
    hoistedLibMuted: Color = Color.Unspecified,
) {
    val u = com.ikko.aura.ui.components.designUnit()
    val coverShape = com.ikko.aura.ui.theme.AuraShapes.AlbumCover
    val libInk = if (hoistedLibInk != Color.Unspecified) hoistedLibInk else LibInk
    val libMuted = if (hoistedLibMuted != Color.Unspecified) hoistedLibMuted else LibMuted
    val titleStyle = hoistedTitleStyle ?: run {
        val titleFontSize = com.ikko.aura.ui.components.designSp(com.ikko.aura.ui.components.GridCellSize.name(columns))
        val titleLineHeight = com.ikko.aura.ui.components.designSp(com.ikko.aura.ui.components.GridCellSize.nameLine(columns))
        remember(titleFontSize, titleLineHeight, libInk) {
            androidx.compose.ui.text.TextStyle(
                fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
                color = libInk,
                fontSize = titleFontSize,
                lineHeight = titleLineHeight,
                fontWeight = com.ikko.aura.ui.components.GridCellSize.weight(columns),
            )
        }
    }
    val artistStyle = hoistedArtistStyle ?: run {
        val artistFontSize = com.ikko.aura.ui.components.designSp(com.ikko.aura.ui.components.GridCellSize.sub(columns))
        val artistLineHeight = com.ikko.aura.ui.components.designSp(com.ikko.aura.ui.components.GridCellSize.subLine(columns))
        remember(artistFontSize, artistLineHeight, libMuted) {
            androidx.compose.ui.text.TextStyle(
                fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
                color = libMuted,
                fontSize = artistFontSize,
                lineHeight = artistLineHeight,
                fontWeight = FontWeight.Bold,
            )
        }
    }
    val targetArtDp = hoistedTargetArtDp ?: if (columns == 2) u * 487f else u * 316f
                if (isList) {
                    // The list's rows open by a trip like the grid's tiles: the row steps back with the others and comes back by the standard.
                    val hero = com.ikko.aura.ui.components.LocalHero.current
                    val heroKey = "album:${album.id}"
                    val rowAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                    val rowCoverAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                    val rowTitleAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                    val rowDensity = androidx.compose.ui.platform.LocalDensity.current
                    AlbumListItem(
                        album = album,
                        windowKey = heroKey,
                        rowAnchor = rowAnchor,
                        coverAnchor = rowCoverAnchor,
                        titleAnchor = rowTitleAnchor,
                        onClick = {
                            if (hero.begin(
                                    key = heroKey, uri = album.artworkUri, cacheKey = album.id.toString(), cover = rowCoverAnchor,
                                    radiusPx = with(rowDensity) { 8.dp.toPx() }, title = null, sub = null,
                                    sizeDp = 116.dp, anyOfKind = album.remoteId != null, pageArtist = album.artist,
                                    window = WindowStart(
                                        WindowKind.Card, with(rowDensity) { (u * com.ikko.aura.ui.components.ImageRowSize.IMAGE).toPx().toInt() }, album.artworkUri, album.id.toString(),
                                        card = rowAnchor, cardCornerPx = with(rowDensity) { com.ikko.aura.ui.components.LIST_ROW_PRESS_RADIUS.toPx() },
                                        title = rowTitleAnchor, titleFontPx = with(rowDensity) { (u * com.ikko.aura.ui.components.TextScale.NAME).toPx() },
                                        titleLinePx = with(rowDensity) { (u * com.ikko.aura.ui.components.ImageRowSize.NAME_LINE).toPx() },
                                    ),
                                )
                            ) navController.navigate(album.route())
                        },
                        onLongClick = { onAlbumLongPress(album) },
                        modifier = Modifier.heroRipple(heroKey, pageKey = pageKey).warmsAlbumPage(album),
                    )
                } else {
                    // The "F" grid: square covers with 32 px corners and a hairline rim, then the title and the artist, in design px.
                    val hero = com.ikko.aura.ui.components.LocalHero.current
                    val heroKey = "album:${album.id}"
                    val coverAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                    val titleAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                    val subAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                    val tileDensity = androidx.compose.ui.platform.LocalDensity.current
                    Column(
                        modifier = Modifier
                            .pressBeforeWindow(heroKey, hero)
                            .heroRipple(heroKey, pageKey = pageKey).warmsAlbumPage(album),
                        verticalArrangement = Arrangement.spacedBy(u * com.ikko.aura.ui.components.GridCellSize.gap(columns)),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .combinedClickable(
                                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                    indication = null,
                                    onClick = {
                                        if (hero.begin(
                                            window = WindowStart(WindowKind.Cover, with(tileDensity) { targetArtDp.toPx().toInt() }, album.artworkUri, album.id.toString()),
                                            key = heroKey,
                                            uri = album.artworkUri,
                                            cacheKey = album.id.toString(),
                                            cover = coverAnchor,
                                            radiusPx = with(tileDensity) { 8.dp.toPx() },
                                            title = titleAnchor to com.ikko.aura.ui.components.HeroText(com.ikko.aura.reco.TrackCredits.withoutPerformer(album.title), androidx.compose.ui.geometry.Rect.Zero, titleStyle, libInk),
                                            sub = subAnchor to com.ikko.aura.ui.components.HeroText(com.ikko.aura.reco.TrackCredits.shownArtist(album.artist), androidx.compose.ui.geometry.Rect.Zero, artistStyle, libMuted),
                                            sizeDp = targetArtDp,
                                            anyOfKind = album.remoteId != null,
                                        )) navController.navigate(album.route())
                                    },
                                    onLongClick = { onAlbumLongPress(album) },
                                ),
                        ) {
                            AlbumArt(
                                uri = album.artworkUri,
                                contentDescription = album.title,
                                shape = coverShape,
                                modifier = Modifier.fillMaxSize().heroAnchor(heroKey, coverAnchor).windowElement(heroKey, coverAnchor, hero),
                                targetSizeDp = targetArtDp,
                                cacheKey = album.id.toString(),
                            )
                            Box(Modifier.matchParentSize().windowCaption(heroKey, coverAnchor, hero)) {
                            val deviceMark = LocalOffDevice.current.let { if (it.album(album)) 1 else if (it.albumDownloaded(album)) 2 else 0 }
                            if (deviceMark != 0) {
                                // On the cover's corner, on a veil so it reads on any picture.
                                Box(
                                    Modifier.align(Alignment.BottomEnd).padding(u * 14f).size(u * 52f).clip(CircleShape).background(Color(0x99000000)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (deviceMark == 1) {
                                        Icon(
                                            com.ikko.aura.ui.theme.CupertinoIcons.ArrowDownCircle,
                                            t("Pas téléchargé", "Not downloaded"), tint = Color.White, modifier = Modifier.size(u * 34f),
                                        )
                                    } else {
                                        DownloadedCircleBadge(
                                            tint = Color.White.copy(alpha = 0.90f),
                                            size = u * 34f,
                                        )
                                    }
                                }
                            }
                            }
                        }
                        val albumFav = LocalFavorites.current.album(album)
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(u * 10f),
                            ) {
                                Text(
                                    text = com.ikko.aura.reco.TrackCredits.withoutPerformer(album.title),
                                    style = titleStyle,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .heroAnchor(heroKey, titleAnchor, com.ikko.aura.ui.components.HeroState.ROLE_TITLE),
                                )
                                if (albumFav) {
                                    FavoriteStarMark(
                                        tint = libInk.copy(alpha = 0.80f),
                                        size = u * com.ikko.aura.ui.components.GridCellSize.star(columns),
                                        nameSize = com.ikko.aura.ui.components.GridCellSize.name(columns),
                                    )
                                }
                            }
                            Text(
                                text = com.ikko.aura.reco.TrackCredits.shownArtist(album.artist),
                                style = artistStyle,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.heroAnchor(heroKey, subAnchor, com.ikko.aura.ui.components.HeroState.ROLE_SUB),
                            )
                        }
                    }
                }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumListItem(
    album: Album,
    windowKey: String,
    rowAnchor: com.ikko.aura.ui.components.HeroAnchor,
    coverAnchor: com.ikko.aura.ui.components.HeroAnchor,
    titleAnchor: com.ikko.aura.ui.components.HeroAnchor,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isEnglish = LocalIsEnglish.current
    Box(modifier) {
        LibraryListRow(
            coverUri = album.artworkUri, coverKey = album.id.toString(), coverDescription = album.title,
            title = com.ikko.aura.reco.TrackCredits.withoutPerformer(album.title), subtitle = com.ikko.aura.reco.TrackCredits.shownArtist(album.artist),
            trailingText = if (album.trackCount > 0) formatTrackCount(album.trackCount, isEnglish) else null,
            playing = false, accent = Color.Unspecified, compact = false,
            onClick = onClick, onLongClick = onLongClick,
            mark = LocalOffDevice.current.markOf(album), markSpace = LocalOffDevice.current.marksAlbums,
            favorite = LocalFavorites.current.album(album),
            windowKey = windowKey, rowAnchor = rowAnchor, coverAnchor = coverAnchor, titleAnchor = titleAnchor,
            scaled = true,
        )
    }
}

@Composable
private fun ArtistList(
    artists: List<Artist>,
    sort: LibrarySort,
    layoutMode: com.ikko.aura.data.ArtistLayoutMode,
    listState: androidx.compose.foundation.lazy.grid.LazyGridState,
    navController: NavHostController,
    onJumped: (Boolean) -> Unit,
    filtering: Boolean = false,
) {
    val u = com.ikko.aura.ui.components.designUnit()
    val columns = when (layoutMode) {
        com.ikko.aura.data.ArtistLayoutMode.LIST -> 1
        com.ikko.aura.data.ArtistLayoutMode.GRID_2 -> 2
        com.ikko.aura.data.ArtistLayoutMode.GRID_3 -> 3
    }
    val isList = columns == 1
    val density = androidx.compose.ui.platform.LocalDensity.current
    // Exact 1:1 native screen pixel size for the circular portrait: ~2.6x faster decode & GPU upload than 260dp/180dp.
    val targetArtDp = when (columns) {
        1 -> u * com.ikko.aura.ui.components.ImageRowSize.IMAGE
        2 -> u * 487f
        else -> u * 316f
    }
    val photoSizePx = with(density) { targetArtDp.toPx().toInt().coerceAtLeast(1) }
    val hero = com.ikko.aura.ui.components.LocalHero.current
    val pageKey = LocalLibraryPageKey.current
    val libInk = LibInk
    val libMuted = LibMuted
    val titleFontSize = com.ikko.aura.ui.components.designSp(com.ikko.aura.ui.components.GridCellSize.name(if (isList) 2 else columns))
    val titleLineHeight = com.ikko.aura.ui.components.designSp(com.ikko.aura.ui.components.GridCellSize.nameLine(if (isList) 2 else columns))
    val subFontSize = com.ikko.aura.ui.components.designSp(com.ikko.aura.ui.components.GridCellSize.sub(if (isList) 2 else columns))
    val subLineHeight = com.ikko.aura.ui.components.designSp(com.ikko.aura.ui.components.GridCellSize.subLine(if (isList) 2 else columns))
    val nameStyle = remember(titleFontSize, titleLineHeight, libInk, columns) {
        androidx.compose.ui.text.TextStyle(
            fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
            color = libInk,
            fontWeight = com.ikko.aura.ui.components.GridCellSize.weight(if (isList) 2 else columns),
            fontSize = titleFontSize,
            lineHeight = titleLineHeight,
        )
    }
    val subStyle = remember(subFontSize, subLineHeight, libMuted) {
        androidx.compose.ui.text.TextStyle(
            fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
            color = libMuted,
            fontWeight = FontWeight.Bold,
            fontSize = subFontSize,
            lineHeight = subLineHeight,
        )
    }
    val monogramStyle = remember(isList, columns) {
        androidx.compose.ui.text.TextStyle(
            fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
            color = Color(0xFFC4C4CD),
            fontWeight = FontWeight.ExtraBold,
            fontSize = if (isList) 19.sp else if (columns == 2) 42.sp else 30.sp,
        )
    }
    // Warm artist themes & next-row photos strictly while LibraryScreen is RESUMED (auto-cancelled the
    // moment an Artist page opens on top) and strictly bounded to the visible window + 2 rows ahead so we
    // never churn 47+ full bitmaps, trigger 198ms GC pauses, or clog RenderThread during close/navigation.
    val photoContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val listLifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.LaunchedEffect(artists, photoSizePx, listLifecycle) {
        listLifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            androidx.compose.runtime.snapshotFlow { !hero.window.moving }.first { it }
            val begunAt = android.os.SystemClock.uptimeMillis()
            kotlinx.coroutines.delay(520L)
            val images = dagger.hilt.EntryPoints.get(photoContext, com.ikko.aura.data.ArtistImagesEntryPoint::class.java).artistImages()
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                suspend fun awaitIdle() {
                    if (listState.isScrollInProgress || hero.window.moving) {
                        androidx.compose.runtime.snapshotFlow { !listState.isScrollInProgress && !hero.window.moving }.first { it }
                    }
                    com.ikko.aura.startup.Calm.awaitSince(begunAt)
                }
                val startIdx = listState.firstVisibleItemIndex.coerceIn(0, (artists.size - 1).coerceAtLeast(0))
                val visibleWindow = artists.subList(startIdx, (startIdx + 9).coerceAtMost(artists.size))
                val nextRows = artists.subList(startIdx, (startIdx + 15).coerceAtMost(artists.size))
                for (artist in visibleWindow) {
                    awaitIdle()
                    val photo = images.peek(artist.name)?.let(android.net.Uri::parse) ?: continue
                    if (com.ikko.aura.ui.components.ArtistThemes.peek(photo) == null) {
                        com.ikko.aura.ui.components.ArtistThemes.of(photoContext, photo)
                        kotlinx.coroutines.delay(60L)
                    }
                }
                for (artist in nextRows) {
                    awaitIdle()
                    val photo = images.peek(artist.name)?.let(android.net.Uri::parse) ?: continue
                    if (com.ikko.aura.ui.components.AlbumArtCache.peek(photo.toString(), photoSizePx) == null) {
                        com.ikko.aura.ui.components.AlbumArtCache.load(photoContext, photo, photoSizePx, photo.toString(), shrink = true)
                        kotlinx.coroutines.delay(45L)
                    }
                }
            }
        }
    }
    val rowsBuiltState = com.ikko.aura.ui.components.rememberRowsBuilt(rowsPerFrame = 3, rowsMax = 15)
    val sortAnimating = rememberSortAnimating(sort to layoutMode)
    IndexedList(
        target = rememberScrollTarget(listState),
        indexKeys = remember(artists, sort) {
            if (sort == LibrarySort.DATE_ADDED) null else artists.map { it.name }
        },
        onJumped = onJumped,
    ) {
        LazyVerticalGrid(
            state = listState,
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = u * 40f,
                end = u * 40f,
                top = u * (if (isList) com.ikko.aura.ui.components.ImageRowSize.LIST_TOP else 236f),
                bottom = listBottomPadding() + 12.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(if (isList) 0.dp else u * 26f),
            verticalArrangement = Arrangement.spacedBy(if (isList) 0.dp else u * 32f),
            flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
        ) {
            val rowsBuilt = rowsBuiltState.value
            val visibleArtists = if (rowsBuilt < artists.size) artists.subList(0, rowsBuilt) else artists
            gridItemsIndexed(
                visibleArtists,
                key = { _, a -> a.id },
                contentType = { _, _ -> if (isList) "artist_row" else "artist_cell" },
            ) { index, artist ->
                val artistFav = LocalFavorites.current.artist(artist)
                val heroKey = "artist:${artist.id}"
                val coverAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                val titleAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                val isEnglish = LocalIsEnglish.current
                val subtitle = remember(artist.trackCount, artist.albumCount, isEnglish) {
                    buildString {
                        if (artist.trackCount > 0) append(formatTrackCount(artist.trackCount, isEnglish))
                        if (artist.albumCount > 0) {
                            if (isNotEmpty()) append(" · ")
                            append(formatAlbumCount(artist.albumCount, isEnglish))
                        }
                    }
                }
                val artistPhoto = com.ikko.aura.data.rememberArtistImage(artist.name)
                val openArtist: () -> Unit = {
                    val radiusPx = with(density) { (targetArtDp / 2f).toPx() }
                    if (hero.begin(
                            key = heroKey,
                            uri = null,
                            cacheKey = null,
                            cover = coverAnchor,
                            radiusPx = radiusPx,
                            title = titleAnchor to com.ikko.aura.ui.components.HeroText(com.ikko.aura.reco.TrackCredits.shownArtist(artist.name), androidx.compose.ui.geometry.Rect.Zero, nameStyle, libInk),
                            sub = null,
                            drawCover = false,
                            anyOfKind = artist.id < 0,
                            window = WindowStart(WindowKind.Round, photoSizePx, artistPhoto, artistPhoto?.toString()),
                        )
                    ) {
                        navController.navigate(
                            if (artist.id < 0) AuraDestination.YtmArtistPattern.route(artist.name, local = true)
                            else AuraDestination.ArtistPattern.route(artist.id.toString()),
                        )
                    }
                }
                if (isList) {
                    com.ikko.aura.ui.components.ImageRow(
                        lined = true,
                        modifier = Modifier
                            .then(
                                if (filtering || !sortAnimating) Modifier else Modifier.animateItem(
                                    fadeInSpec = ITEM_FADE_IN_SPEC,
                                    fadeOutSpec = ITEM_FADE_OUT_SPEC,
                                    placementSpec = ITEM_PLACEMENT_SPEC,
                                ),
                            )
                            .heroRise(index, rows = true)
                            .heroRipple(heroKey, pageKey = pageKey)
                            .rowHairline(u)
                            .warmsArtistPage(artist.name)
                            .pressBeforeWindow(heroKey, hero, row = true)
                            .clickable(
                                interactionSource = null,
                                indication = null,
                                onClick = openArtist,
                            ),
                        image = {
                            ArtistAvatarCircle(
                                artistName = artist.name,
                                photo = artistPhoto,
                                targetArtDp = targetArtDp,
                                photoSizePx = photoSizePx,
                                monogramStyle = monogramStyle,
                                modifier = Modifier.fillMaxSize().heroAnchor(heroKey, coverAnchor).windowElement(heroKey, coverAnchor, hero),
                            )
                        },
                        name = {
                            com.ikko.aura.ui.components.RowName {
                                Text(
                                    com.ikko.aura.reco.TrackCredits.shownArtist(artist.name),
                                    style = nameStyle,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .heroAnchor(heroKey, titleAnchor, com.ikko.aura.ui.components.HeroState.ROLE_TITLE),
                                )
                                if (artistFav) {
                                    FavoriteStarMark(
                                        tint = libInk.copy(alpha = 0.80f),
                                        size = u * com.ikko.aura.ui.components.ImageRowSize.STAR,
                                        nameSize = com.ikko.aura.ui.components.TextScale.NAME,
                                    )
                                }
                            }
                        },
                        sub = {
                            if (subtitle.isNotEmpty()) {
                                Text(
                                    subtitle,
                                    style = subStyle,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.heroSideLine(heroKey),
                                )
                            }
                        },
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .then(
                                if (filtering || !sortAnimating) Modifier else Modifier.animateItem(
                                    fadeInSpec = ITEM_FADE_IN_SPEC,
                                    fadeOutSpec = ITEM_FADE_OUT_SPEC,
                                    placementSpec = ITEM_PLACEMENT_SPEC,
                                ),
                            )
                            .heroRise(index, rows = true)
                            .pressBeforeWindow(heroKey, hero)
                            .heroRipple(heroKey, pageKey = pageKey)
                            .warmsArtistPage(artist.name)
                            .clickable(
                                interactionSource = null,
                                indication = null,
                                onClick = openArtist,
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(u * com.ikko.aura.ui.components.GridCellSize.gap(columns)),
                    ) {
                        ArtistAvatarCircle(
                            artistName = artist.name,
                            photo = artistPhoto,
                            targetArtDp = targetArtDp,
                            photoSizePx = photoSizePx,
                            monogramStyle = monogramStyle,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .heroAnchor(heroKey, coverAnchor)
                                .windowElement(heroKey, coverAnchor, hero),
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(u * 10f),
                            ) {
                                Text(
                                    text = com.ikko.aura.reco.TrackCredits.shownArtist(artist.name),
                                    style = nameStyle,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .heroAnchor(heroKey, titleAnchor, com.ikko.aura.ui.components.HeroState.ROLE_TITLE),
                                )
                                if (artistFav) {
                                    FavoriteStarMark(
                                        tint = libInk.copy(alpha = 0.80f),
                                        size = u * com.ikko.aura.ui.components.GridCellSize.star(columns),
                                        nameSize = com.ikko.aura.ui.components.GridCellSize.name(columns),
                                    )
                                }
                            }
                            if (subtitle.isNotEmpty()) {
                                Text(
                                    text = subtitle,
                                    style = subStyle,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.heroSideLine(heroKey),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistAvatarCircle(
    artistName: String,
    photo: android.net.Uri?,
    targetArtDp: Dp,
    photoSizePx: Int,
    monogramStyle: androidx.compose.ui.text.TextStyle,
    modifier: Modifier = Modifier,
) {
    val photoReady = remember(photo, photoSizePx) {
        photo != null && com.ikko.aura.ui.components.AlbumArtCache.peek(photo.toString(), photoSizePx) != null
    }
    if (photoReady && photo != null) {
        com.ikko.aura.ui.components.AlbumArt(
            uri = photo,
            contentDescription = artistName,
            shape = CircleShape,
            modifier = modifier,
            targetSizeDp = targetArtDp,
            cacheKey = photo.toString(),
        )
        return
    }
    val under = com.ikko.aura.ui.components.rememberUnderPicture()
    Box(
        modifier = modifier
            .clip(CircleShape)
            .groundUnderPicture(under, com.ikko.aura.ui.components.NoPicture),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            artistName.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#",
            style = monogramStyle,
            modifier = Modifier.underPicture(under),
        )
        photo?.let { uri ->
            com.ikko.aura.ui.components.AlbumArt(
                uri = uri,
                contentDescription = artistName,
                shape = CircleShape,
                modifier = Modifier.fillMaxSize(),
                targetSizeDp = targetArtDp,
                cacheKey = uri.toString(),
                under = under,
            )
        }
    }
}

@Composable
internal fun PlaylistsList(
    playlists: List<PlaylistSummary>,
    sort: LibrarySort = LibrarySort.DATE_ADDED,
    layoutMode: AlbumLayoutMode = AlbumLayoutMode.GRID_3,
    customArtworks: Map<Long, String> = emptyMap(),
    tracksById: Map<String, com.ikko.aura.data.model.Track> = emptyMap(),
    listState: androidx.compose.foundation.lazy.grid.LazyGridState,
    creating: Boolean,
    onCreate: (String) -> Unit,
    onCancelCreate: () -> Unit,
    onOpen: (Long) -> Unit,
    pageKey: String? = null,
    isLoaded: Boolean = true,
) {
    val u = com.ikko.aura.ui.components.designUnit()
    val isEnglish = LocalIsEnglish.current
    val isList = layoutMode == AlbumLayoutMode.LIST
    val columns = when (layoutMode) {
        AlbumLayoutMode.LIST -> 1
        AlbumLayoutMode.GRID_2 -> 2
        AlbumLayoutMode.GRID_3 -> 3
    }
    var newName by remember { mutableStateOf("") }
    val sortedPlaylists = remember(playlists, sort, isEnglish) {
        val (favs, others) = playlists.partition { it.isFavorites }
        val orderedOthers = when (sort) {
            LibrarySort.NAME, LibrarySort.ARTIST, LibrarySort.DURATION -> others.sortedBy {
                com.ikko.aura.viewmodel.sortKey(localizedPlaylistName(it.id, it.name, isEnglish = isEnglish))
            }
            LibrarySort.DATE_ADDED -> others.sortedWith(
                compareByDescending<PlaylistSummary> { it.createdAtMs }.thenBy {
                    com.ikko.aura.viewmodel.sortKey(localizedPlaylistName(it.id, it.name, isEnglish = isEnglish))
                },
            )
        }
        favs + orderedOthers
    }
    val activePageKey = pageKey ?: LocalLibraryPageKey.current
    val titleFontSize = com.ikko.aura.ui.components.designSp(com.ikko.aura.ui.components.GridCellSize.name(if (isList) 2 else columns))
    val titleLineHeight = com.ikko.aura.ui.components.designSp(com.ikko.aura.ui.components.GridCellSize.nameLine(if (isList) 2 else columns))
    val titleStyle = remember(titleFontSize, titleLineHeight, columns) {
        androidx.compose.ui.text.TextStyle(
            fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
            fontWeight = com.ikko.aura.ui.components.GridCellSize.weight(if (isList) 2 else columns),
            fontSize = titleFontSize,
            lineHeight = titleLineHeight,
        )
    }
    val subFontSize = com.ikko.aura.ui.components.designSp(com.ikko.aura.ui.components.GridCellSize.sub(if (isList) 2 else columns))
    val subLineHeight = com.ikko.aura.ui.components.designSp(com.ikko.aura.ui.components.GridCellSize.subLine(if (isList) 2 else columns))
    val subStyle = remember(subFontSize, subLineHeight, isList) {
        androidx.compose.ui.text.TextStyle(
            fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = subFontSize,
            lineHeight = subLineHeight,
        )
    }

    val rowsBuilt by com.ikko.aura.ui.components.rememberRowsBuilt(rowsPerFrame = 3, rowsMax = 15)
    val visiblePlaylists = if (rowsBuilt == Int.MAX_VALUE || sortedPlaylists.size <= rowsBuilt) sortedPlaylists else remember(sortedPlaylists, rowsBuilt) { sortedPlaylists.take(rowsBuilt) }

    // One item per playlist (1-col list, 2×2 or 3×3 grid), keyed by id so sort and layout changes animate smoothly.
    LazyVerticalGrid(
        state = listState,
        columns = GridCells.Fixed(columns),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = u * 40f, end = u * 40f, top = u * (if (isList) com.ikko.aura.ui.components.ImageRowSize.LIST_TOP else 236f), bottom = listBottomPadding() + 12.dp),
        horizontalArrangement = Arrangement.spacedBy(u * 26f),
        verticalArrangement = Arrangement.spacedBy(if (isList) 0.dp else u * 32f),
        flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
    ) {
        if (creating) item(key = "create_playlist", contentType = "create_playlist", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
            val accent = com.ikko.aura.ui.components.rememberPlayerAccent()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = { Text(t("Nom de la playlist", "Playlist name")) },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = AuraColors.TextPrimary,
                        unfocusedTextColor = AuraColors.TextPrimary,
                        focusedBorderColor = accent,
                        unfocusedBorderColor = AuraColors.GlassBorder,
                    ),
                )
                IconButton(onClick = {
                    onCreate(newName)
                    newName = ""
                }) { Icon(CupertinoIcons.Add, contentDescription = t("Créer", "Create"), tint = accent) }
                IconButton(onClick = { newName = ""; onCancelCreate() }) {
                    Icon(CupertinoIcons.Close, contentDescription = t("Annuler", "Cancel"), tint = LibMuted)
                }
            }
        }

        if (isLoaded && playlists.isEmpty() && !creating) {
            item(key = "no_playlists", contentType = "empty", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                Text(
                    text = t("Aucune playlist pour le moment", "No playlists yet"),
                    style = MaterialTheme.typography.bodyLarge,
                    color = AuraColors.TextSecondary,
                )
            }
        }

        gridItemsIndexed(visiblePlaylists, key = { _, p -> p.id }, contentType = { _, _ -> if (isList) "playlist_row" else "playlist_cell" }) { index, playlist ->
                    val hero = com.ikko.aura.ui.components.LocalHero.current
                    val heroKey = "playlist:${playlist.id}"
                    val coverAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                    val rowAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                    val titleAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                    val subAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                    val tileDensity = androidx.compose.ui.platform.LocalDensity.current
                    val libInk = LibInk
                    val libMuted = LibMuted
                    val displayName = localizedPlaylistName(playlist.id, playlist.name, isEnglish = isEnglish)
                    val titles = formatTrackCount(playlist.trackCount, isEnglish)
                    val countText = if (isList && playlist.smart != null) "${t("Intelligente", "Smart")} · $titles" else titles
                    val openPlaylist = {
                        if (hero.begin(
                            key = heroKey,
                            uri = null,
                            cacheKey = null,
                            cover = coverAnchor,
                            radiusPx = with(tileDensity) { 8.dp.toPx() },
                            title = titleAnchor to com.ikko.aura.ui.components.HeroText(displayName, androidx.compose.ui.geometry.Rect.Zero, titleStyle, libInk),
                            sub = subAnchor to com.ikko.aura.ui.components.HeroText(countText, androidx.compose.ui.geometry.Rect.Zero, subStyle, libMuted),
                            drawCover = false,
                            window = if (isList) WindowStart(
                                WindowKind.Card, card = rowAnchor, cardCornerPx = with(tileDensity) { com.ikko.aura.ui.components.LIST_ROW_PRESS_RADIUS.toPx() },
                                title = titleAnchor, titleFontPx = with(tileDensity) { titleStyle.fontSize.toPx() },
                                titleLinePx = with(tileDensity) { titleStyle.lineHeight.toPx() },
                            ) else WindowStart(WindowKind.Cover, coversOf = { com.ikko.aura.ui.components.playlistCoverColours(playlist, tracksById, customArtworks[playlist.id]) }),
                        )) onOpen(playlist.id)
                    }

                    if (isList) {
                        // The hairline is outside what a press moves: it stays where it is.
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .heroRise(index, rows = true)
                                .heroRipple(heroKey, pageKey = activePageKey)
                                .rowHairline(u),
                        ) {
                            com.ikko.aura.ui.components.ImageRow(
                                lined = true,
                                modifier = Modifier
                                    .pressBeforeWindow(heroKey, hero, row = true)
                                    .windowCard(heroKey, rowAnchor, hero)
                                    .windowCaption(heroKey, rowAnchor, hero)
                                    .warmsMixPage(playlist.id, playlist.name)
                                    .clickable(
                                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                        indication = null,
                                        onClick = openPlaylist,
                                    ),
                                image = {
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .heroAnchor(heroKey, coverAnchor)
                                            .windowElement(heroKey, coverAnchor, hero)
                                            .clip(com.ikko.aura.ui.theme.AuraShapes.AlbumCover),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        com.ikko.aura.ui.components.PlaylistSquareCover(
                                            playlist = playlist,
                                            tracksById = tracksById,
                                            customArtworkUri = customArtworks[playlist.id],
                                            playing = false,
                                            isScrolling = { listState.isScrollInProgress },
                                        )
                                    }
                                },
                                name = {
                                    Text(
                                        displayName,
                                        color = com.ikko.aura.ui.theme.vibrantTitle(libInk),
                                        style = titleStyle,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.heroAnchor(heroKey, titleAnchor, com.ikko.aura.ui.components.HeroState.ROLE_TITLE),
                                    )
                                },
                                sub = {
                                    Text(
                                        countText,
                                        color = com.ikko.aura.ui.theme.vibrantSubtitle(libMuted),
                                        style = subStyle,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.heroAnchor(heroKey, subAnchor, com.ikko.aura.ui.components.HeroState.ROLE_SUB),
                                    )
                                },
                                end = {
                                    Box(Modifier.size(u * 76f), contentAlignment = Alignment.Center) {
                                        Icon(
                                            CupertinoIcons.ChevronRight,
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.7f),
                                            modifier = Modifier.size(u * 40f),
                                        )
                                    }
                                },
                            )
                        }
                    } else {
                        Column(
                            Modifier
                                .heroRise(index / columns, rows = true)
                                .heroRipple(heroKey, pageKey = activePageKey)
                                .pressBeforeWindow(heroKey, hero)
                                .warmsMixPage(playlist.id, playlist.name)
                                .clickable(interactionSource = null, indication = null, onClick = openPlaylist),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .heroAnchor(heroKey, coverAnchor)
                                    .windowElement(heroKey, coverAnchor, hero)
                                    .clip(com.ikko.aura.ui.theme.AuraShapes.AlbumCover),
                                contentAlignment = Alignment.Center,
                            ) {
                                com.ikko.aura.ui.components.PlaylistSquareCover(
                                    playlist = playlist,
                                    tracksById = tracksById,
                                    customArtworkUri = customArtworks[playlist.id],
                                    playing = false,
                                    isScrolling = { listState.isScrollInProgress },
                                )
                            }
                            Text(
                                displayName,
                                color = libInk,
                                style = titleStyle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .padding(top = u * com.ikko.aura.ui.components.GridCellSize.gap(columns))
                                    .heroAnchor(heroKey, titleAnchor, com.ikko.aura.ui.components.HeroState.ROLE_TITLE),
                            )
                            Text(
                                countText,
                                color = libMuted,
                                style = subStyle,
                                maxLines = 1,
                                modifier = Modifier.heroAnchor(heroKey, subAnchor, com.ikko.aura.ui.components.HeroState.ROLE_SUB),
                            )
                        }
                    }
        }
    }
}

@Composable
private fun ScanningState() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = AuraColors.TextPrimary)
            Text(
                t("Scan de la bibliothèque…", "Scanning library…"),
                style = MaterialTheme.typography.bodyLarge,
                color = AuraColors.TextSecondary,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

/**
 * The names the alphabet strip files this list under, or null when the strip should not be shown
 * at all.
 *
 * Only an alphabetical ordering has letters to jump to: under "date d'ajout" the list is in no
 * relation to the alphabet, and a strip over it would take you somewhere arbitrary and look
 * broken doing it. Under "artiste" it indexes the artist, because that is what the list is
 * ordered by — indexing the title there would be the same lie.
 */
private inline fun <T> List<T>.indexKeysFor(
    sort: LibrarySort,
    byName: (T) -> String,
    byArtist: (T) -> String,
): List<String>? =
    when (sort) {
        LibrarySort.NAME -> map(byName)
        LibrarySort.ARTIST -> map(byArtist)
        LibrarySort.DATE_ADDED, LibrarySort.DURATION -> null
    }

/**
 * Wraps a list in what makes a long one navigable: PowerAmp's alphabet strip down the right edge,
 * invisible, which also takes a double tap back to the top.
 *
 * Both read the scroll position in composition, which is what they are for — but only this
 * wrapper does, so a scroll invalidates this one composable and not the list inside it.
 */
@Composable
private fun IndexedList(
    target: ScrollTarget,
    indexKeys: List<String>?,
    /**
     * Called after a jump that did not come from a finger on the list — a letter, or the double tap
     * back to the top. [atTop] says where it landed.
     *
     * The collapsing header is driven by nested scroll, and a programmatic scroll does not
     * produce any: jumping to the Ms left the header fully open above a list scrolled halfway
     * down, and jumping back to the top left it collapsed with nothing above it to collapse for.
     * Both wasted the space the header is supposed to give back.
     */
    onJumped: (atTop: Boolean) -> Unit,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    Box(modifier = Modifier.fillMaxSize()) {
        content()

        if (indexKeys != null && indexKeys.size >= MIN_ITEMS_FOR_INDEX) {
            val hero = com.ikko.aura.ui.components.LocalHero.current
            val available by androidx.compose.runtime.produceState<Set<Char>>(emptySet(), indexKeys) {
                // Mount AlphabetIndex (and its WindowManager systemGestureExclusion IPC) strictly after the folder window lands.
                if (hero.window.opens) androidx.compose.runtime.snapshotFlow { !hero.window.opens }.first { it }
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    buildSet { for (i in indexKeys.indices) add(indexLetterOf(indexKeys[i])) }
                }
            }
            if (available.isNotEmpty()) {
                val shift = LocalIndexStripShift.current
                AlphabetIndex(
                    available = available,
                    onLetterPicked = { letter ->
                        val destination = indexKeys.indexOfFirst { indexLetterOf(it) == letter }
                        if (destination >= 0) {
                            scope.launch { target.jumpTo(destination) }
                            onJumped(destination == 0)
                        }
                    },
                    // A double tap in the (invisible) strip goes back to the top: it replaced the back-to-top button.
                    onDoubleTap = {
                        scope.launch { target.animateToTop() }
                        onJumped(true)
                    },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset { IntOffset(0, shift().roundToInt()) },
                )
            }
        }
    }
}

/** Below this a list fits in a couple of flicks and the strip is only in the way. */
private const val MIN_ITEMS_FOR_INDEX = 25

/** The room a list keeps at its end: the player's. */
@Composable
private fun listBottomPadding(): androidx.compose.ui.unit.Dp = LocalPlayerPillHeight.current

/**
 * Material's shared axis on x, as a cross-fade: the pages move this far; the page's alpha is how far in it is and the menu's
 * the rest, so the two always make a whole and nothing dips in between (fading one out and then the other in left a dark moment
 * at the middle, which blinked).
 */
/** Whether the trip in progress is the library's own: the menu opening one of its pages, or closing it. */
internal fun libraryTripRunning(hero: com.ikko.aura.ui.components.HeroState): Boolean =
    (hero.phase == com.ikko.aura.ui.components.HeroPhase.Opening || hero.phase == com.ikko.aura.ui.components.HeroPhase.Closing) &&
        hero.key?.startsWith("settings:library/") == true

private const val AXIS_MENU_REST = 0.3f
private const val PUSH_MS = 300
private val PushEasing = androidx.compose.animation.core.FastOutSlowInEasing

/** A song's length in the rows, in figures of one width; one style, not one per row. */

/** An album's songs in its own order (disc, then track), not in the library's sort. */
private fun albumTracksInOrder(tracks: List<Track>, albumId: Long): List<Track> =
    tracks.filter { it.albumId == albumId }.sortedWith(compareBy({ it.discNumber }, { it.trackNumber }))

/**
 * The back of a page of the library. In a scope of its own: the tab shown and the player's card it reads change with every album opened or closed
 * from Home, and read by the library itself they rebuilt all of it, out of sight.
 */
@Composable
private fun LibraryBackHandler(pageUp: Boolean, follows: () -> Boolean, onBack: () -> Unit) {
    val tabsActive = com.ikko.aura.LocalTabsActive.current
    com.ikko.aura.PageBackHandler(enabled = pageUp && tabsActive, sideways = false, follows = follows, onBack = onBack)
}

/**
 * Enables [Modifier.animateItem] only briefly after the user changes sort order,
 * avoiding LazyLayoutItemAnimation allocations on initial open and normal scroll.
 */
@Composable
private fun rememberSortAnimating(sortKey: Any): Boolean {
    val initial = remember { sortKey }
    var active by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(sortKey) {
        if (sortKey == initial && !active) return@LaunchedEffect
        active = true
        kotlinx.coroutines.delay(400L)
        active = false
    }
    return active
}
