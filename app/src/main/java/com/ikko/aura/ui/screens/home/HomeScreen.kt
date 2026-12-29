package com.ikko.aura.ui.screens.home

import com.ikko.aura.ui.components.CardWordsSize
import com.ikko.aura.ui.components.HomeHeadSize
import com.ikko.aura.ui.components.SectionSize
import com.ikko.aura.ui.components.TILE_NAME_LINE
import com.ikko.aura.ui.components.TextScale
import com.ikko.aura.ui.components.WordsOnFoot
import com.ikko.aura.ui.components.lettersInMiddle
import com.ikko.aura.ui.components.onBaseline
import com.ikko.aura.ui.components.WindowKind
import com.ikko.aura.ui.components.CoverTiles
import com.ikko.aura.ui.components.WindowStart
import com.ikko.aura.ui.components.windowElement
import com.ikko.aura.ui.components.windowCaption
import com.ikko.aura.ui.components.windowCard
import com.ikko.aura.ui.components.pressBeforeWindow
import com.ikko.aura.ui.components.goneInWindow
import com.ikko.aura.ui.screens.artist.warmsArtistPage
import com.ikko.aura.ui.components.pageGlass
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.asAndroidBitmap
import com.ikko.aura.ui.screens.album.warmsAlbumPage
import com.ikko.aura.ui.components.warmsMixPage
import com.ikko.aura.ui.screens.album.warmsStreamedAlbum
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.ikko.aura.ui.components.pressScale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.data.model.Album
import com.ikko.aura.i18n.LocalIsEnglish
import com.ikko.aura.i18n.localizedPlaylistName
import com.ikko.aura.i18n.t
import com.ikko.aura.i18n.tr
import com.ikko.aura.navigation.route
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.HeroAnchor
import com.ikko.aura.ui.components.HeroState
import com.ikko.aura.ui.components.HeroText
import com.ikko.aura.ui.components.LibraryContextTarget
import com.ikko.aura.ui.components.LocalHero
import com.ikko.aura.ui.components.LocalPageMotion
import com.ikko.aura.ui.components.MediaContextHost
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.slideTo
import com.ikko.aura.ui.components.heroAnchor
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.components.wispGlass
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.viewmodel.ForYouCard
import com.ikko.aura.viewmodel.HomeWidgetsViewModel
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.viewmodel.TabCapsuleViewModel
import com.ikko.aura.viewmodel.rememberAlbumTracks
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit

/** The dark glass of the validated design ("DK"): black at 26 %, a hairline of white at 7 % inside its edge, no blur. */
internal fun Modifier.darkGlass(shape: androidx.compose.ui.graphics.Shape, ring: Dp): Modifier =
    this
        .background(Color.Black.copy(alpha = 0.26f), shape)
        .border(ring, Color.White.copy(alpha = 0.07f), shape)

/**
 * A progressive black scrim under the header: opaque at the very top (status bar and header area),
 * then smoothly transitioning down to transparent so scrolling cards and content slide smoothly
 * under it without hard cuts or blur artifacts, matching the Bitchord behavior.
 */
@Composable
internal fun Modifier.underHeaderScrim(strength: () -> Float = { 1f }): Modifier = this

@Composable
internal fun Modifier.underHeaderBlur(): Modifier = this

/**
 * Where the first cards start: the library's four tiles begin at 212 + 36 under the same header; the cards take that place, so the two
 * pages leave the same room under the header.
 */
private const val HOME_TOP = 248f

/** White at its own alpha, added to the background (the vibrancy of the design's translucent titles). */
internal fun Modifier.vibrant(): Modifier = graphicsLayer { blendMode = BlendMode.Plus }

/**
 * Home, as validated (the brief's §5.1): the four albums played last, as dark-glass rectangles under the header, then
 * the rows made from what is played, and last the new releases of the favourites. A cover goes to its album's page the way it always has (the
 * hero trip); the rest of the page steps back around it and comes back with it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    viewModel: HomeWidgetsViewModel = hiltViewModel(),
) {
    val state by viewModel.homeState.collectAsStateWithLifecycle()
    // The four at the top (see [HomeWidgetsViewModel.shortcuts]), and the one the music comes from.
    val shortcuts by viewModel.shortcuts.collectAsStateWithLifecycle()
    val pinnedKeys by viewModel.pinnedKeys.collectAsStateWithLifecycle()
    val playingKey = playerViewModel.playingShortcut.collectAsStateWithLifecycle()
    // A page stands over Home, or Library is showing: nothing moves on it meanwhile.
    val underPage = remember { androidx.compose.runtime.mutableStateOf(false) }
    // What is shown catches up with what was played only out of sight: with the app away, or Library showing.
    // The activity's own lifecycle: this page's (its navigation entry's) stops each time an album is opened over it.
    var host: android.content.Context = androidx.compose.ui.platform.LocalContext.current
    while (host is android.content.ContextWrapper && host !is androidx.lifecycle.LifecycleOwner) host = host.baseContext
    (host as? androidx.lifecycle.LifecycleOwner)?.let { activity ->
        androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP, activity) { viewModel.refreshCarousels() }
    }
    // Back in front after a page opened over Home (an album, the search): once the return has settled, the four recents catch up with what was
    // played there. Not before: the returning cover flies to its tile as it was. The pages open over the tabs (which stay resumed underneath),
    // so it is the navigation that says when Home is covered and when it is back.
    LaunchedEffect(navController) {
        var covered = false
        navController.currentBackStackEntryFlow.collectLatest { entry ->
            if (entry.destination.route != com.ikko.aura.navigation.AuraDestination.Tabs.route) {
                covered = true
                underPage.value = true
            } else if (covered) {
                // Keep Home animations (PlayingCoverVeil equalizer) paused until the returning Hero window lands.
                kotlinx.coroutines.delay(RECENTS_SETTLE_MS)
                underPage.value = false
                covered = false
                viewModel.refreshRecents()
            }
        }
    }
    val pages = LocalPageMotion.current
    pages?.let { motion ->
        LaunchedEffect(motion) {
            androidx.compose.runtime.snapshotFlow { motion.p >= 0.999f }
                .collectLatest { away ->
                    if (away) {
                        // Debounce so rapid back-and-forth swipes between Home and Library never trigger disk snapshot writes mid-gesture.
                        kotlinx.coroutines.delay(600L)
                        viewModel.refreshCarousels()
                    }
                }
        }
    }
    val u = designUnit()
    val isEnglish = LocalIsEnglish.current
    val tracksOf = rememberAlbumTracks()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Drop bottom "En boucle" and "Favoris" rows and normalize "new" title even when restoring cached snapshots.
    val shownSections = remember(state.sections, isEnglish) {
        state.sections
            .filterNot { it.id == "loop" || it.id == "favnew" }
            .map { localizeHomeSection(it, isEnglish) }
    }
    val shownSectionRows = remember(shownSections) {
        shownSections.map { section -> section to section.albums.chunked(com.ikko.aura.data.home.HomeSections.PER_ROW) }
    }
    val shortcutPairs = remember(shortcuts) { shortcuts.chunked(2) }
    val homeSeen = remember(pages) { androidx.compose.runtime.derivedStateOf { !underPage.value && (pages == null || pages.p < 0.999f) } }
    val featured = state.featured
    // The place whose card is being replaced (a long press on it).
    var replacing by remember { androidx.compose.runtime.mutableStateOf<com.ikko.aura.data.home.HomePicks.Placed<ForYouCard>?>(null) }
    // The covers are decoded ahead at their size, so they are there at once.
    val context = androidx.compose.ui.platform.LocalContext.current
    val coverPx = with(androidx.compose.ui.platform.LocalDensity.current) { (u * 130f).toPx().toInt() }.coerceAtLeast(1)
    val mixLargePx = with(androidx.compose.ui.platform.LocalDensity.current) { (u * 340f).toPx().toInt() }.coerceAtLeast(1)
    val mixWholePx = with(androidx.compose.ui.platform.LocalDensity.current) { (u * 490f).toPx().toInt() }.coerceAtLeast(1)
    val mixSmallPx = with(androidx.compose.ui.platform.LocalDensity.current) { (u * 200f).toPx().toInt() }.coerceAtLeast(1)
    val sectionCoverPx = with(androidx.compose.ui.platform.LocalDensity.current) { (u * 316f).toPx().toInt() }.coerceAtLeast(1)
    val heroState = LocalHero.current
    LaunchedEffect(shortcuts, featured, shownSections, coverPx, mixLargePx, mixSmallPx, sectionCoverPx) {
        if (!state.loaded && shortcuts.isEmpty() && featured.isEmpty()) return@LaunchedEffect
        // The rows this launch settled on are not those it was first drawn with (the last ones saved): the launch screen waits for theirs too.
        if (com.ikko.aura.startup.StartupGate.holding) com.ikko.aura.startup.StartupGate.homeVisualsReady = false
        // Prewarm EVERY above-the-fold Home tile (4 recents + the 2 cards of "À la une" + pre-baked progressive blurs
        // + first visible section) BEFORE releasing StartupGate.homeVisualsReady so zero covers or blurs pop in after splash.
        kotlinx.coroutines.withTimeoutOrNull(1_400L) {
            val gate = kotlinx.coroutines.sync.Semaphore(4)
            kotlinx.coroutines.coroutineScope {
                shortcuts.forEach { shortcut ->
                    launch(kotlinx.coroutines.Dispatchers.IO) {
                        val album = shortcut.album
                        val playlist = shortcut.playlist
                        if (album != null) {
                            gate.withPermit { com.ikko.aura.ui.components.AlbumArtCache.load(context, album.artworkUri, coverPx, album.id.toString(), shrink = true) }
                        } else if (playlist != null) {
                            val own = com.ikko.aura.ui.components.mixCoverForPlaylist(playlist.id, playlist.name)
                            if (own != null) gate.withPermit { com.ikko.aura.ui.components.MixCoverCache.get(context.applicationContext, own) }
                            else playlist.coverUris.forEach { uri ->
                                gate.withPermit { com.ikko.aura.ui.components.AlbumArtCache.load(context, android.net.Uri.parse(uri), coverPx, uri, shrink = true) }
                            }
                        }
                    }
                }
                featured.forEach { (_, card) ->
                    val uris = card.content.artwork.mapNotNull { it.uri }.take(3).ifEmpty {
                        card.content.tracks
                            .filter { it.artworkUri != null }
                            .distinctBy { if (it.albumId != 0L && it.albumId != -1L) "a:${it.albumId}" else "u:${it.artworkUri}" }
                            .take(3)
                            .mapNotNull { it.artworkUri }
                    }
                    if (uris.isNotEmpty()) {
                        launch(kotlinx.coroutines.Dispatchers.IO) {
                            val decoded = uris.mapIndexedNotNull { cIdx, uri ->
                                gate.withPermit {
                                    val sizePx = if (cIdx > 0) mixSmallPx else if (uris.size == 1) mixWholePx else mixLargePx
                                    com.ikko.aura.ui.components.AlbumArtCache.load(context, uri, sizePx, uri.toString(), shrink = true)
                                }
                            }
                            if (decoded.isNotEmpty()) {
                                val blurKey = uris.joinToString("|") { it.toString() }
                                if (MIX_PROGRESSIVE_BLUR_CACHE.get(blurKey) == null) {
                                    val blurBitmaps = decoded.map { bmp ->
                                        if (bmp.width > 160 || bmp.height > 160) {
                                            android.graphics.Bitmap.createScaledBitmap(bmp, 160, 160, true)
                                        } else bmp
                                    }
                                    val baked = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                        composeProgressiveBlurredMix(blurBitmaps)
                                    }
                                    MIX_PROGRESSIVE_BLUR_CACHE.put(blurKey, baked)
                                }
                            }
                        }
                    }
                }
                // Every row, not the first alone: the ones under it were seen filling in, cover after cover, by whoever scrolled at once.
                shownSections.forEach { section ->
                    section.albums.take(com.ikko.aura.data.home.HomeSections.PER_ROW).forEach { item ->
                        val uri = item.album?.artworkUri ?: item.effectiveCover()?.let(android.net.Uri::parse)
                        val key = item.album?.id?.toString() ?: "sec:${item.key}"
                        if (uri != null) {
                            launch(kotlinx.coroutines.Dispatchers.IO) {
                                gate.withPermit {
                                    com.ikko.aura.ui.components.AlbumArtCache.load(context, uri, sectionCoverPx, key, shrink = true)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (!com.ikko.aura.startup.StartupGate.homeVisualsReady) {
            androidx.compose.runtime.withFrameNanos { }
            com.ikko.aura.startup.StartupGate.homeVisualsReady = true
        }
        // Pre-warm the next few below-the-fold sections softly on low-priority background cores once
        // initial launch settles and while the user is not touching/scrolling or animating a Hero/swipe.
        kotlinx.coroutines.delay(250L)
        val bgGate = kotlinx.coroutines.sync.Semaphore(2)
        kotlinx.coroutines.withContext(com.ikko.aura.startup.StartupBackground.dispatcher) {
            kotlinx.coroutines.coroutineScope {
                shownSections.forEach { section ->
                    section.albums.take(com.ikko.aura.data.home.HomeSections.PER_ROW).forEach { item ->
                        val uri = item.album?.artworkUri ?: item.effectiveCover()?.let(android.net.Uri::parse)
                        val key = item.album?.id?.toString() ?: "sec:${item.key}"
                        if (uri != null) {
                            launch {
                                bgGate.withPermit {
                                    while (heroState.window.moving || heroState.phase != com.ikko.aura.ui.components.HeroPhase.Idle ||
                                        pages?.inTransit == true || com.ikko.aura.ui.components.ScrollPace.isScrolling
                                    ) {
                                        kotlinx.coroutines.delay(80L)
                                    }
                                    com.ikko.aura.startup.Calm.await()
                                    if (heroState.window.moving || heroState.phase != com.ikko.aura.ui.components.HeroPhase.Idle ||
                                        pages?.inTransit == true || com.ikko.aura.ui.components.ScrollPace.isScrolling
                                    ) {
                                        kotlinx.coroutines.delay(80L)
                                    }
                                    // What had not come in time (a cover never read before), then the colours of its page: it opens on them.
                                    com.ikko.aura.ui.components.AlbumArtCache.load(context, uri, sectionCoverPx, key, shrink = true)
                                    if (item.album == null) com.ikko.aura.ui.components.AlbumCoverThemes.of(context, uri, key)
                                    kotlinx.coroutines.delay(12L)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    MediaContextHost(navController = navController, playerViewModel = playerViewModel) { menu ->
        if (!state.loaded) {
            Box(Modifier.fillMaxSize())
            return@MediaContextHost
        }
        val resolveRef: suspend (com.ikko.aura.data.home.SectionAlbum) -> String? = remember(viewModel) {
            { item -> kotlinx.coroutines.withTimeoutOrNull(8_000L) { viewModel.albumRefOf(item) } }
        }
        val prepareRef: suspend (String) -> Unit = remember(viewModel) {
            { ref -> viewModel.prepareAlbum(ref) }
        }
        val onMenuLongPress = remember(menu) { { target: LibraryContextTarget -> menu.show(target) } }
        val listInk = com.ikko.aura.ui.theme.rememberListInk()
        val titleFontSize = designSp(34f)
        val titleLineHeight = designSp(42f)
        val titleStyle = remember(titleFontSize, titleLineHeight) {
            TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = titleFontSize, lineHeight = titleLineHeight)
        }
        val subFontSize = designSp(30f)
        val subLineHeight = designSp(38f)
        val subStyle = remember(subFontSize, subLineHeight) {
            TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = subFontSize, lineHeight = subLineHeight)
        }
        val headFontSize = designSp(TextScale.SECTION)
        val headLineHeight = designSp(SectionSize.LINE)
        val headLetterSpacing = designSp(TextScale.SECTION * -0.02f)
        val headingStyle = remember(headFontSize, headLineHeight, headLetterSpacing) {
            TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = headFontSize, lineHeight = headLineHeight, letterSpacing = headLetterSpacing)
        }
        val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
        val openingState = remember { androidx.compose.runtime.mutableStateOf(false) }
        // TabPager lives persistently behind NavHost, so Activity lifecycle stays RESUMED across pushes/pops.
        // Reset openingState whenever NavHost returns to Tabs (as well as on Activity resume).
        LaunchedEffect(navController) {
            navController.currentBackStackEntryFlow.collect { entry ->
                if (entry.destination.route == com.ikko.aura.navigation.AuraDestination.Tabs.route) {
                    openingState.value = false
                }
            }
        }
        LaunchedEffect(lifecycleOwner) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) { openingState.value = false }
        }

        val featuredJob = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
        // An album that is not on the device has its songs asked of its source: a second press meanwhile starts again, not twice.
        val playFeatured: (ForYouCard) -> Unit = { card ->
            featuredJob[0]?.cancel()
            featuredJob[0] = scope.launch {
                val songs = viewModel.songsOf(card, playerViewModel::streamedAlbumTracks)
                val isMix = card.album == null && ':' !in card.id
                if (songs.isNotEmpty()) playerViewModel.playQueue(
                    songs, if (isMix) card.content.startIndex else 0, context = card.id.takeIf { isMix },
                    // The listener's own playlists and albums join the shortcuts; the mixes have their place here already.
                    shortcut = if (card.album != null) com.ikko.aura.data.RecentShortcutKey.ALBUM_OF_START
                    else card.id.takeIf { com.ikko.aura.data.RecentShortcutKey.playlistIdOf(it) != null },
                )
                else if (!isMix) card.content.openRoute?.let { navController.navigate(it) }
            }
        }
        replacing?.let { placed ->
            FeaturedPicker(
                current = placed.card,
                onPick = { viewModel.feature(placed.slot, it) },
                onDismiss = { replacing = null },
                viewModel = viewModel,
            )
        }

        val homeListState = androidx.compose.foundation.lazy.rememberLazyListState()
        com.ikko.aura.ui.components.TrackScrollPace { homeListState.isScrollInProgress }
        val glassSettle = com.ikko.aura.ui.components.backdrop.LocalGlassSettle.current
        androidx.compose.runtime.LaunchedEffect(homeListState, glassSettle) {
            if (glassSettle == null) return@LaunchedEffect
            try {
                androidx.compose.runtime.snapshotFlow { homeListState.isScrollInProgress }.collect { scrolling ->
                    glassSettle.scrollFrozen = scrolling
                }
            } finally {
                glassSettle.scrollFrozen = false
            }
        }
        val sharedHomeScroll = com.ikko.aura.LocalHomeScrollPx.current
        val homeScrolled = remember { com.ikko.aura.ui.components.ScrollFromTop() }
        androidx.compose.runtime.LaunchedEffect(homeListState) {
            androidx.compose.runtime.snapshotFlow { homeScrolled.of(homeListState) }.collect { px ->
                sharedHomeScroll?.floatValue = px
            }
        }
        // The shortcuts known after the rest: they take their place at the top and push it down. The list would stay on what it showed first, and
        // leave them above the screen.
        val shortcutsPlaced = remember { booleanArrayOf(false) }
        androidx.compose.runtime.SideEffect {
            if (!shortcutsPlaced[0] && shortcutPairs.isNotEmpty()) {
                shortcutsPlaced[0] = true
                if (homeListState.firstVisibleItemIndex == 0 && homeListState.firstVisibleItemScrollOffset == 0) homeListState.requestScrollToItem(0)
            }
        }
        Box(Modifier.fillMaxSize()) {
        val homeDensity = androidx.compose.ui.platform.LocalDensity.current
        val navBarBottomPx = WindowInsets.navigationBars.getBottom(homeDensity)
        val bannerHeight = if (com.ikko.aura.Edition.PUBLIC && navBarBottomPx > 0) {
            val navBarDp = with(homeDensity) { navBarBottomPx.toDp() }
            (u * 340f - navBarDp * 0.55f).coerceIn(u * 250f, u * 340f)
        } else {
            u * 340f
        }
        LazyColumn(
            state = homeListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = u * HOME_TOP, bottom = LocalPlayerPillHeight.current + u * 24f),
            flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
        ) {
            // The four shortcuts, two by two: albums, playlists and artists, those pinned first.
            itemsIndexed(shortcutPairs, key = { row, _ -> "recent_row_$row" }, contentType = { _, _ -> "recent_pair" }) { row, pair ->
                if (row > 0) Spacer(Modifier.height(u * 18f))
                val pinIcon = CupertinoIcons.Pin
                val unpinIcon = CupertinoIcons.PinSlash
                Row(Modifier.padding(horizontal = u * 40f), horizontalArrangement = Arrangement.spacedBy(u * 20f)) {
                    pair.forEach { shortcut ->
                        val togglePin = {
                            com.ikko.aura.ui.components.Notice.say(
                                when (viewModel.togglePin(shortcut.key)) {
                                    true -> tr("Épinglé à l'accueil", "Pinned to Home")
                                    false -> tr("Plus épinglé", "Unpinned")
                                    null -> tr("Quatre épingles au plus", "Up to 4 pinned items")
                                },
                            )
                        }
                        val album = shortcut.album
                        HomeShortcutRect(
                            shortcut = shortcut,
                            ink = listInk.title,
                            playingKey = playingKey,
                            seen = homeSeen,
                            modifier = Modifier.weight(1f),
                            artistIdOf = playerViewModel::localArtistIdByName,
                            // It opens its page, and nothing else: it is the listener who starts the music from there.
                            onOpen = navController::navigate,
                            // A playlist and an artist have no menu of their own: the long press pins them, and says so.
                            onLongClick = if (album == null) togglePin else {
                                {
                                    val songs = tracksOf(album.id)
                                    // A streamed album the library does not keep (a song only listened to): the menu fetches its songs from
                                    // its source, as a Home card of a source's album does, rather than acting on none.
                                    val remote = album.remoteId
                                    val pinned = shortcut.key in pinnedKeys
                                    menu.show(
                                        if (songs.isEmpty() && remote != null) {
                                            LibraryContextTarget.RemoteAlbumTarget(remote, album.title, album.artist, album.artworkUri?.toString())
                                        } else {
                                            LibraryContextTarget.AlbumTarget(album, songs)
                                        },
                                        com.ikko.aura.ui.components.MenuExtras(
                                            rows = listOf(
                                                com.ikko.aura.ui.components.MenuExtra(
                                                    if (pinned) tr("Ne plus épingler", "Unpin") else tr("Épingler à l'accueil", "Pin to Home"), if (pinned) unpinIcon else pinIcon, onClick = togglePin,
                                                ),
                                            ),
                                        ),
                                    )
                                }
                            },
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            // "À la une" (it was "Mixes pour toi") is always at the top, right under the four recents: the listener wants it there, never drawn
            // elsewhere. Its two cards are the mixes "Favoris" and "Découvertes" until a long press puts something else in their place.
            fun androidx.compose.foundation.lazy.LazyListScope.featuredItem(top: Float) {
                item(key = "mixes_header_and_row", contentType = "mixes") {
                    Spacer(Modifier.height(u * top))
                    val hero = LocalHero.current
                    val allKey = com.ikko.aura.navigation.settingsTripKey(com.ikko.aura.navigation.AuraDestination.Playlists.route)
                    val allAnchor = remember { HeroAnchor() }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = u * 40f)
                            .heroRipple()
                            .heroAnchor(allKey, allAnchor)
                            .pressScale(pressedScale = 0.965f)
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                if (hero.begin(
                                        key = allKey, uri = null, cacheKey = null, cover = allAnchor, radiusPx = 0f,
                                        title = null, sub = null, drawCover = false,
                                    )
                                ) navController.navigate(com.ikko.aura.navigation.AuraDestination.Playlists.route) { launchSingleTop = true }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            t("À la une", "Featured"),
                            color = listInk.title,
                            maxLines = 1,
                            style = headingStyle,
                            modifier = Modifier.weight(1f).onBaseline(u * HomeHeadSize.HEIGHT, u * HomeHeadSize.BASELINE),
                        )
                        // Its drawing ends 151/512 short of its box: moved by that, it ends where the cards do.
                        Icon(
                            CupertinoIcons.ChevronRight, contentDescription = null, tint = listInk.secondary,
                            modifier = Modifier.offset(x = u * (HomeHeadSize.ARROW * SectionSize.ARROW_SHORT)).size(u * HomeHeadSize.ARROW),
                        )
                    }
                    Spacer(Modifier.height(u * 18f))
                    Row(
                        Modifier.padding(horizontal = u * 40f),
                        horizontalArrangement = Arrangement.spacedBy(u * 20f),
                    ) {
                        featured.forEach { placed ->
                            val card = placed.card
                            androidx.compose.runtime.key(placed.slot) {
                                MixBanner(
                                    card = card,
                                    modifier = Modifier.weight(1f),
                                    height = bannerHeight,
                                    onOpen = {
                                        val route = card.content.openRoute
                                        if (route != null) navController.navigate(route) else playFeatured(card)
                                    },
                                    onPlay = { playFeatured(card) },
                                    onReplace = { replacing = placed },
                                )
                            }
                        }
                        if (featured.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            if (featured.isNotEmpty()) featuredItem(38f)

            // Nothing played, no mix and nothing from online: said, rather than a page with nothing on it.
            if (shortcutPairs.isEmpty() && featured.isEmpty() && shownSectionRows.isEmpty()) item(key = "nothing_yet", contentType = "nothing_yet") {
                androidx.compose.foundation.layout.Column(
                    Modifier.fillMaxWidth().padding(start = u * 80f, end = u * 80f, top = u * 250f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(t("Rien ici pour l'instant", "Nothing here yet"), color = listInk.title, style = headingStyle, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Spacer(Modifier.height(u * 12f))
                    Text(
                        t("Cherche un titre, ou glisse vers ta bibliothèque.", "Search for a song, or swipe to your library."),
                        color = listInk.secondary, style = subStyle, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }

            // Granular LazyColumn items (one header + one 3-tile row per item instead of a whole 6..9-tile section block)
            // so composition/layout work stays spread across frames during fast vertical flings.
            shownSectionRows.forEachIndexed { sectionIdx, (section, albumRows) ->
                item(key = "sec_head_${section.id}", contentType = "section_header") {
                    HomeSectionHeader(
                        section = section,
                        navController = navController,
                        listInk = listInk,
                        headingStyle = headingStyle,
                        subStyle = subStyle,
                    )
                }
                itemsIndexed(
                    albumRows,
                    key = { rowIdx, _ -> "sec_row_${section.id}_$rowIdx" },
                    contentType = { _, _ -> "section_row" },
                ) { rowIdx, pair ->
                    if (rowIdx > 0) Spacer(Modifier.height(u * 32f))
                    // Three by three, as the library's grid: tiles of 316 with 26 between them.
                    Row(
                        Modifier
                            .padding(horizontal = u * 40f),
                        horizontalArrangement = Arrangement.spacedBy(u * 26f),
                    ) {
                        for (slot in 0 until com.ikko.aura.data.home.HomeSections.PER_ROW) {
                            TileSwap(pair.getOrNull(slot), Modifier.weight(1f)) { item ->
                            if (item != null) {
                                SectionTile(
                                    item = item,
                                    section = section,
                                    modifier = Modifier.fillMaxWidth(),
                                    navController = navController,
                                    playerViewModel = playerViewModel,
                                    resolveRef = resolveRef,
                                    onLongPress = onMenuLongPress,
                                    tracksOf = tracksOf,
                                    onBlockArtist = viewModel::blockArtist,
                                    prepareRef = prepareRef,
                                    sharedScope = scope,
                                    sharedListInk = listInk,
                                    sharedTitleStyle = titleStyle,
                                    sharedSubStyle = subStyle,
                                    sharedOpeningState = openingState,
                                )
                            } else {
                                Spacer(Modifier.fillMaxWidth())
                            }
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

/**
 * One place of a Home row. When its album changes (refused with "Je n'aime pas", or found unopenable), the old one shrinks
 * and fades, then the one that takes its place grows in. Nothing runs while the album stays the same: no transition object
 * per tile as AnimatedContent had (it was taken out for the scroll's sake), only a value read at drawing.
 */
@Composable
private fun TileSwap(
    item: com.ikko.aura.data.home.SectionAlbum?,
    modifier: Modifier,
    content: @Composable (com.ikko.aura.data.home.SectionAlbum?) -> Unit,
) {
    var shown by remember { androidx.compose.runtime.mutableStateOf(item) }
    var animating by remember { androidx.compose.runtime.mutableStateOf(false) }
    if (item?.key != shown?.key && !animating) {
        animating = true
    }
    if (!animating) {
        Box(modifier) { content(item) }
        return
    }
    val visible = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(item?.key) {
        visible.animateTo(0f, androidx.compose.animation.core.tween(170))
        shown = item
        visible.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.82f, stiffness = 420f))
        if (shown?.key == item?.key) animating = false
    }
    Box(
        modifier.graphicsLayer {
            val v = visible.value
            alpha = v
            val s = 0.85f + 0.15f * v
            scaleX = s
            scaleY = s
        },
    ) { content(shown) }
}

/** Heading of a Home section, emitted as its own LazyColumn item so rows compose incrementally. */
@Composable
private fun HomeSectionHeader(
    section: com.ikko.aura.data.home.HomeSection,
    navController: NavHostController,
    listInk: com.ikko.aura.ui.theme.ListInk,
    headingStyle: TextStyle,
    subStyle: TextStyle,
) {
    val u = designUnit()
    val ink = listInk.title
    val soft = listInk.secondary
    Spacer(Modifier.height(u * 54f))
    // "Plus de <artist>" headings jump straight to that artist's page; other rows open the full section grid.
    val hero = LocalHero.current
    val isPlusArtist = section.id.startsWith("artist:")
    val artistTripKey = "artist:${section.title}"
    val allKey = if (isPlusArtist) artistTripKey else com.ikko.aura.navigation.settingsTripKey("homesection/${section.id}")
    val allAnchor = remember { HeroAnchor() }
    val photo = if (section.id.startsWith("artist:") || section.id.startsWith("similar:")) com.ikko.aura.data.rememberArtistImage(section.title) else null
    Row(
        Modifier.fillMaxWidth().padding(horizontal = u * 40f).pressScale(pressedScale = 0.965f)
            .heroRipple()
            .heroAnchor(allKey, allAnchor)
            .warmsArtistPage(section.title.takeIf { isPlusArtist })
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                if (isPlusArtist) {
                    // The arrow at its end says where it goes: the artist's page comes in from the right, as those of the other headings do.
                    navController.slideTo(hero, com.ikko.aura.navigation.AuraDestination.YtmArtistPattern.route(section.title), pageTitle = section.title)
                } else {
                    com.ikko.aura.ui.screens.settings.HomeSectionAll.section = section
                    if (hero.begin(
                            key = allKey, uri = null, cacheKey = null, cover = allAnchor, radiusPx = 0f,
                            title = null, sub = null, drawCover = false,
                        )
                    ) navController.navigate(com.ikko.aura.navigation.AuraDestination.HomeSectionPattern.route(section.id)) { launchSingleTop = true }
                }
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 24f),
    ) {
        // "Plus de <artist>": the artist's own photo, round. A row that is not about an artist has none: the first album's cover
        // is right under it, and showing it twice only repeats.
        if (photo != null) {
            val headShape = androidx.compose.foundation.shape.RoundedCornerShape(50)
            Box(Modifier.size(u * 96f).clip(headShape)) {
                AlbumArt(
                    uri = photo, contentDescription = null, shape = headShape, modifier = Modifier.fillMaxSize(),
                    targetSizeDp = u * 96f, cacheKey = photo.toString(),
                )
            }
        }
        Column(Modifier.weight(1f)) {
            if (section.kicker != null) {
                Text(
                    section.kicker, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = subStyle,
                )
            }
            Text(
                section.title, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = headingStyle,
                modifier = Modifier.onBaseline(u * HomeHeadSize.HEIGHT, u * HomeHeadSize.BASELINE),
            )
            if (section.subtitle != null) {
                Text(
                    section.subtitle, color = soft, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = subStyle,
                )
            }
        }
        // Where the heading leads: to the whole row, its drawing at the right edge (see SectionSize.ARROW_SHORT).
        Icon(
            CupertinoIcons.ChevronRight, contentDescription = null, tint = soft,
            modifier = Modifier.offset(x = u * (HomeHeadSize.ARROW * SectionSize.ARROW_SHORT)).size(u * HomeHeadSize.ARROW),
        )
    }
    Spacer(Modifier.height(u * 24f))
}

/**
 * One tile of a row of Home (an album of the library, an album of a source, an artist, a radio): its cover, its title and its
 * line, what a tap and a long press do, and the trip of the cover and the words to the page it opens. Shared by the rows of
 * Home and by the page of all the albums of a row ([pageKey]: the hero page the tile lives in, when it is not Home itself).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SectionTile(
    item: com.ikko.aura.data.home.SectionAlbum,
    section: com.ikko.aura.data.home.HomeSection,
    modifier: Modifier,
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    resolveRef: suspend (com.ikko.aura.data.home.SectionAlbum) -> String?,
    onLongPress: (LibraryContextTarget) -> Unit,
    tracksOf: (Long) -> List<com.ikko.aura.data.model.Track>,
    onBlockArtist: (String) -> Unit,
    prepareRef: suspend (String) -> Unit,
    pageKey: String? = null,
    sharedScope: kotlinx.coroutines.CoroutineScope? = null,
    sharedListInk: com.ikko.aura.ui.theme.ListInk? = null,
    sharedTitleStyle: TextStyle? = null,
    sharedSubStyle: TextStyle? = null,
    sharedOpeningState: androidx.compose.runtime.MutableState<Boolean>? = null,
) {
    val u = designUnit()
    val context = androidx.compose.ui.platform.LocalContext.current
    // The radio of one artist whose long press asked to stop recommending them: confirmed before it is done.
    var artistToBlock by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    val scope = sharedScope ?: androidx.compose.runtime.rememberCoroutineScope()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val hero = LocalHero.current
    // The same inks as the section's header, and the very ones the words that fly to the page start from.
    val listInk = sharedListInk ?: com.ikko.aura.ui.theme.rememberListInk()
    val ink = listInk.title
    val soft = listInk.secondary
    val coverShape = com.ikko.aura.ui.theme.AuraShapes.AlbumCover
    val titleStyle = sharedTitleStyle ?: run {
        val titleFontSize = designSp(34f)
        val titleLineHeight = designSp(42f)
        remember(titleFontSize, titleLineHeight) {
            TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = titleFontSize, lineHeight = titleLineHeight)
        }
    }
    val subStyle = sharedSubStyle ?: run {
        val subFontSize = designSp(30f)
        val subLineHeight = designSp(38f)
        remember(subFontSize, subLineHeight) {
            TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = subFontSize, lineHeight = subLineHeight)
        }
    }
    val local = item.album
    // An album of a source has no page key yet: it is given one of the kind, the page answers to it by its kind.
    val heroKey = if (item.isArtist) "artist:${item.title}" else "album:" + (local?.id?.toString() ?: "ext-${item.key}")
    val coverAnchor = remember { HeroAnchor() }
    val titleAnchor = remember { HeroAnchor() }
    val subAnchor = remember { HeroAnchor() }
    // The finger going down on an album of a source: its page is found and read already, so the tap opens it at once.
    // Only attach pointerInput for remote album tiles; local albums, artists, and stations need no touch listener node.
    // And as the tile comes on screen, the style and the year its page will show are learnt.
    if (local == null && !item.playsItems) {
        if (item.isArtist) com.ikko.aura.ui.components.LearnsPageFacts(null, "", item.title)
        else com.ikko.aura.ui.components.LearnsPageFacts(item.ref, item.title, item.artist)
    }
    val warmOnTouch = if (local == null && !item.isArtist && !item.playsItems) {
        Modifier.pointerInput(item.key) {
            awaitPointerEventScope {
                while (true) {
                    awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    com.ikko.aura.data.PageFacts.shared?.touched(com.ikko.aura.data.AlbumAsk(item.ref.orEmpty(), item.title, item.artist))
                    // Not for a finger that scrolls: each scroll begun on a tile used to fetch that album.
                    val ahead = scope.launch {
                        kotlinx.coroutines.delay(40L)
                        (item.ref ?: resolveRef(item))?.let { prepareRef(it) }
                    }
                    if (waitForUpOrCancellation(androidx.compose.ui.input.pointer.PointerEventPass.Initial) == null) ahead.cancel()
                }
            }
        }
    } else Modifier
    // One tap opens one page. A tile of a source is looked up before it opens (a second or two), and a finger that taps again meanwhile
    // used to start a second page, and a third, each on top of the other with a trip of its own. Taps are ignored while a page is
    // being opened, and once this page is no longer the one in front.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val myRoute = remember { navController.currentDestination?.route }
    val openingHolder = sharedOpeningState ?: remember { androidx.compose.runtime.mutableStateOf(false) }.also { localOpening ->
        LaunchedEffect(navController, myRoute) {
            navController.currentBackStackEntryFlow.collect { entry ->
                if (myRoute == null || entry.destination.route == myRoute) localOpening.value = false
            }
        }
        LaunchedEffect(lifecycleOwner) {
            // Back in front (the page it opened has been left): it can open another.
            lifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) { localOpening.value = false }
        }
    }
    var opening by openingHolder
    val tilePx = with(density) { (u * 316f).toPx().toInt() }
    // The artist's own photo, never an album's cover (it would not look like them); a plain disc with their initial while it is not known.
    val tilePhoto = if (item.isArtist) com.ikko.aura.data.rememberArtistImage(item.title) else null
    val onItemClick: () -> Unit = click@{
        if (opening || !lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return@click
        if (myRoute != null && navController.currentDestination?.route != myRoute) return@click
        if (item.isArtist) {
            // An artist opens as every page does (the name travels, the list comes back by the standard): the page answers to this very key.
            if (hero.begin(
                    key = heroKey, uri = null, cacheKey = null, cover = coverAnchor,
                    radiusPx = with(density) { (u * 158f).toPx() },
                    title = titleAnchor to HeroText(if (item.isArtist) com.ikko.aura.reco.TrackCredits.shownArtist(item.title) else com.ikko.aura.reco.TrackCredits.withoutPerformer(item.title), Rect.Zero, titleStyle, ink),
                    sub = null, drawCover = false,
                    window = WindowStart(WindowKind.Round, tilePx, tilePhoto, tilePhoto?.toString()),
                )
            ) {
                opening = true
                navController.navigate(com.ikko.aura.navigation.AuraDestination.YtmArtistPattern.route(item.title))
            }
        } else if (local != null) {
            if (hero.begin(
                    key = heroKey, uri = local.artworkUri, cacheKey = local.id.toString(), cover = coverAnchor,
                    radiusPx = with(density) { 8.dp.toPx() },
                    title = titleAnchor to HeroText(local.title, Rect.Zero, titleStyle, ink),
                    sub = subAnchor to HeroText(local.artist, Rect.Zero, subStyle, soft),
                    sizeDp = u * 316f,
                    visibleFromY = with(density) { (u * 236f).toPx() },
                    anyOfKind = local.remoteId != null,
                    window = WindowStart(WindowKind.Cover, tilePx, local.artworkUri, local.id.toString()),
                )
            ) {
                opening = true
                navController.navigate(local.route())
            }
        } else if (item.playsItems) {
            // A radio or a mood: its songs play, there is no page to open.
            val songs = item.items.map { with(com.ikko.aura.reco.RecoItemTracks) { it.toTrack() } }
            val radioOf = item.blockableArtist
            // A radio of one artist is that artist's own songs, with a little of what is close to them.
            if (radioOf != null) playerViewModel.startArtistRadio(radioOf, songs, section.id)
            else playerViewModel.playQueue(songs, 0, context = section.id)
        } else {
            // An album of a source opens its page, and nothing else. Its page is the one the source gave, or found from its title and
            // its artist; either way the trip of the cover and the words goes with it, there and back.
            var went = false
            fun openOnline(route: String) {
                if (hero.begin(
                        key = heroKey, uri = item.artworkUrl.takeIf { it.isNotEmpty() }?.let(android.net.Uri::parse),
                        cacheKey = "sec:${item.key}", cover = coverAnchor,
                        radiusPx = with(density) { 8.dp.toPx() },
                        title = titleAnchor to HeroText(if (item.isArtist) com.ikko.aura.reco.TrackCredits.shownArtist(item.title) else com.ikko.aura.reco.TrackCredits.withoutPerformer(item.title), Rect.Zero, titleStyle, ink),
                        sub = subAnchor to HeroText(com.ikko.aura.reco.TrackCredits.shownArtist(item.artist), Rect.Zero, subStyle, soft),
                        sizeDp = u * 316f,
                        visibleFromY = with(density) { (u * 236f).toPx() },
                        anyOfKind = true,
                        window = WindowStart(WindowKind.Cover, tilePx, item.artworkUrl.takeIf { it.isNotEmpty() }?.let(android.net.Uri::parse), "sec:${item.key}"),
                    )
                ) {
                    went = true
                    navController.navigate(route)
                }
            }
            opening = true
            val directRef = item.ref
            if (directRef != null) {
                openOnline(com.ikko.aura.navigation.streamedAlbumRoute(directRef, online = true))
                if (!went) opening = false
            } else {
                scope.launch {
                    // An album tile opens its page, never plays. The page found as the finger went down opens as itself; one still looked
                    // for opens at once all the same, and finds itself (see WantedAlbums): a tap is never left without an answer.
                    val looking = scope.async { runCatching { resolveRef(item) }.getOrNull() }
                    val ref = kotlinx.coroutines.withTimeoutOrNull(16L) { looking.await() }
                    if (ref != null) openOnline(com.ikko.aura.navigation.streamedAlbumRoute(ref, online = true))
                    else if (com.ikko.aura.net.NetGuard.isOnline()) openOnline(com.ikko.aura.source.WantedAlbums.routeOf(item))
                    else com.ikko.aura.ui.components.Notice.say(tr("Album indisponible hors ligne", "Album unavailable offline"))
                    // Nothing was opened: the tile can be tapped again.
                    if (!went) opening = false
                }
            }
        }
    }
    val onItemLongClick: () -> Unit = {
        if (item.blockableArtist != null) artistToBlock = item.blockableArtist
        else if (local != null) onLongPress(LibraryContextTarget.AlbumTarget(local, tracksOf(local.id)))
        else if (!item.playsItems && !item.isArtist) scope.launch {
            // An album of a source: the menu acts on its songs, fetched when an action needs them.
            val ref = resolveRef(item)
            val own = item.items.map { with(com.ikko.aura.reco.RecoItemTracks) { it.toTrack() } }
            if (ref != null || own.isNotEmpty()) {
                onLongPress(LibraryContextTarget.RemoteAlbumTarget(ref, item.title, item.artist, item.artworkUrl.takeIf { u -> u.isNotEmpty() }, own))
            }
        }
    }
    Column(
        modifier
            .pressBeforeWindow(heroKey, hero)
            .heroRipple(heroKey, pageKey = pageKey)
            .then(if (local == null && !item.isArtist && !item.playsItems) Modifier.warmsStreamedAlbum(
                item.ref, item.title, item.artist, item.artworkUrl.takeIf { it.isNotEmpty() }?.let(android.net.Uri::parse), "sec:${item.key}",
            ) else Modifier)
            .then(warmOnTouch)
            // An album of the library: its page is worked out from the finger going down (see warmsAlbumPage).
            .then(if (local != null) Modifier.warmsAlbumPage(local) else Modifier)
            .warmsArtistPage(item.title.takeIf { item.isArtist })
            .combinedClickable(onClick = onItemClick, onLongClick = onItemLongClick),
        verticalArrangement = Arrangement.spacedBy(u * 12f),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .heroAnchor(heroKey, coverAnchor)
                .windowElement(heroKey, coverAnchor, hero)
                .clip(coverShape),
        ) {
            if (item.isArtist) {
                val photo = tilePhoto
                if (photo != null) {
                    AlbumArt(
                        uri = photo, contentDescription = item.title, shape = CircleShape, modifier = Modifier.fillMaxSize(),
                        targetSizeDp = u * 316f, cacheKey = photo.toString(),
                    )
                } else {
                    Box(Modifier.fillMaxSize().clip(CircleShape).background(Color.White.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
                        Text(
                            item.title.take(1).uppercase(), color = Color.White.copy(alpha = 0.5f),
                            style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = designSp(110f)),
                        )
                    }
                }
            } else if (item.artist == "Station") {
                RadioStationTile(
                    item = item,
                    targetSizeDp = u * 316f,
                    shape = coverShape,
                )
            } else {
                AlbumArt(
                    uri = local?.artworkUri ?: item.effectiveCover()?.let(android.net.Uri::parse),
                    contentDescription = item.title, shape = coverShape, modifier = Modifier.fillMaxSize(),
                    targetSizeDp = u * 316f, cacheKey = local?.id?.toString() ?: "sec:${item.key}",
                )
            }
        }
        Column {
            val isStation = item.artist == "Station"
            val isEnglish = LocalIsEnglish.current
            val shownTitle = when {
                item.isArtist -> com.ikko.aura.reco.TrackCredits.shownArtist(item.title)
                isStation && isEnglish && item.title.endsWith(" et autres artistes") ->
                    "${item.title.removeSuffix(" et autres artistes")} & More"
                else -> com.ikko.aura.reco.TrackCredits.withoutPerformer(item.title)
            }
            Text(
                shownTitle, color = ink, style = titleStyle,
                maxLines = if (isStation) 2 else 1,
                softWrap = isStation,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.heroAnchor(heroKey, titleAnchor, HeroState.ROLE_TITLE),
            )
            if (isStation) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(u * 8f),
                    modifier = Modifier.heroAnchor(heroKey, subAnchor, HeroState.ROLE_SUB),
                ) {
                    StationWaveIcon(color = soft, size = u * 28f)
                    Text(
                        "Station", color = soft, style = subStyle,
                        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Text(
                    com.ikko.aura.reco.TrackCredits.shownArtist(item.artist), color = soft, style = subStyle, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.heroAnchor(heroKey, subAnchor, HeroState.ROLE_SUB),
                )
            }
        }
    }
    artistToBlock?.let { artist ->
        com.ikko.aura.ui.components.ConfirmDialog(
            title = t("Ne plus recommander $artist ?", "Suggest less of $artist?"),
            message = t(
                "$artist et les artistes proches ne seront plus proposés. À débloquer dans Réglages > Recommandations.",
                "$artist and similar artists will no longer be recommended. You can unblock them in Settings > Recommendations.",
            ),
            confirmLabel = t("Bloquer", "Block"),
            onConfirm = { onBlockArtist(artist) },
            onDismiss = { artistToBlock = null },
        )
    }
}

/** 490 x 150: the cover (138, corners 22) 6 px in, then the title, in the ink, on two lines at most. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeShortcutRect(
    shortcut: com.ikko.aura.data.home.HomeShortcut,
    ink: Color,
    /** The shortcut the music comes from: read here alone, so that a new song touches one tile and not the page. */
    playingKey: androidx.compose.runtime.State<String?>,
    seen: androidx.compose.runtime.State<Boolean>,
    modifier: Modifier,
    artistIdOf: (String) -> Long?,
    onOpen: (String) -> Unit,
    onLongClick: () -> Unit,
) {
    val album = shortcut.album
    val playlist = shortcut.playlist
    val artist = com.ikko.aura.data.RecentShortcutKey.artistNameOf(shortcut.key)
    val photo = if (artist != null) com.ikko.aura.data.rememberArtistImage(artist) else null
    val isEnglish = LocalIsEnglish.current
    val artistId = remember(artist) { artist?.let(artistIdOf)?.takeIf { it >= 0L } }
    val title = when {
        album != null -> com.ikko.aura.reco.TrackCredits.withoutPerformer(shortcut.title)
        playlist != null -> localizedPlaylistName(playlist.id, shortcut.title, isEnglish = isEnglish)
        else -> shortcut.title
    }
    val u = designUnit()
    val hero = LocalHero.current
    // The key its page answers to.
    val heroKey = when {
        album != null -> "album:${album.id}"
        playlist != null -> "playlist:${playlist.id}"
        else -> "artist:${artistId ?: artist}"
    }
    val coverAnchor = remember { HeroAnchor() }
    val cardAnchor = remember { HeroAnchor() }
    val titleAnchor = remember { HeroAnchor() }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val shape = remember { RoundedCornerShape(u * 38f) }
    // The prototype's corner (22): about 16 % of the cover, the proportion every album cover takes (see the library).
    val coverShape = remember(artist == null) { if (artist == null) RoundedCornerShape(u * 22f) else CircleShape }
    val recFontSize = designSp(TextScale.NAME)
    val recLineHeight = designSp(TILE_NAME_LINE)
    val recLetterSpacing = designSp(TextScale.NAME * -0.01f)
    val titleStyle = remember(recFontSize, recLineHeight, recLetterSpacing) {
        TextStyle(
            fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold,
            fontSize = recFontSize, lineHeight = recLineHeight, letterSpacing = recLetterSpacing,
        )
    }
    Row(
        modifier
            .height(u * 150f)
            .heroRipple(heroKey)
            .then(
                when {
                    album != null -> Modifier.warmsAlbumPage(album)
                    playlist != null -> Modifier.warmsMixPage(playlist.id, playlist.name)
                    artist != null -> Modifier.warmsArtistPage(artist, photo)
                    else -> Modifier
                },
            )
            .pressBeforeWindow(heroKey, hero)
            .then(if (artist == null) Modifier.windowCard(heroKey, cardAnchor, hero) else Modifier)
            // The buttons' glass itself, lit edge and all, as the mini player and the search bar are.
            // 0.55x resolution scale + cacheEffect bakes post-AGSL output so scrolling/swiping never re-runs 4 shaders/frame.
            .wispGlass(shape, resolutionScale = 0.55f, cacheEffect = true)
            .then(if (artist == null) Modifier.windowCaption(heroKey, cardAnchor, hero) else Modifier)
            .clip(shape)
            .combinedClickable(
                onClick = {
                    if (hero.begin(
                            key = heroKey,
                            uri = album?.artworkUri,
                            cacheKey = album?.id?.toString(),
                            cover = coverAnchor,
                            radiusPx = with(density) { (u * if (artist == null) 22f else 65f).toPx() },
                            title = titleAnchor to HeroText(title, Rect.Zero, titleStyle, ink, maxLines = 2),
                            sub = null,
                            sizeDp = u * 130f,
                            drawCover = album != null,
                            visibleFromY = with(density) { (u * 236f).toPx() },
                            anyOfKind = if (album != null) album.remoteId != null else artist != null && artistId == null,
                            pageArtist = album?.artist,
                            // An album and a playlist: the whole card goes, and comes back. An artist: the photo becomes the page's, as everywhere.
                            window = if (artist != null) WindowStart(WindowKind.Round, with(density) { (u * 130f).toPx().toInt() }, photo, photo?.toString() ?: artist)
                            else WindowStart(
                                WindowKind.Card, album?.let { with(density) { (u * 130f).toPx().toInt() } }, album?.artworkUri, album?.id?.toString(),
                                card = cardAnchor, cardCornerPx = with(density) { (u * 38f).toPx() },
                                title = titleAnchor, titleFontPx = with(density) { recFontSize.toPx() }, titleLinePx = with(density) { recLineHeight.toPx() },
                            ),
                        )
                    ) onOpen(
                        when {
                            album != null -> album.route()
                            playlist != null -> com.ikko.aura.navigation.AuraDestination.PlaylistPattern.route(playlist.id.toString())
                            artistId != null -> com.ikko.aura.navigation.AuraDestination.ArtistPattern.route(artistId.toString())
                            else -> com.ikko.aura.navigation.AuraDestination.YtmArtistPattern.route(artist.orEmpty())
                        },
                    )
                },
                onLongClick = onLongClick,
            )
            .padding(start = u * 10f, end = u * 20f), // 10 around the cover, as in the mock-up
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 24f),
    ) {
        // The cover of the mock-up: its own corners and a fine light ring inside its edge, over the picture.
        Box(
            Modifier.size(u * 130f).heroAnchor(heroKey, coverAnchor).windowElement(heroKey, coverAnchor, hero).clip(coverShape)
                .border(u * 1f, Color.White.copy(alpha = 0.3f), coverShape),
        ) {
            if (playlist != null) {
                com.ikko.aura.ui.components.PlaylistSquareCover(playlist, tracksById = emptyMap(), customArtworkUri = shortcut.customCover, playing = false)
            } else {
                AlbumArt(
                    uri = if (album != null) album.artworkUri else photo,
                    contentDescription = title,
                    shape = coverShape,
                    modifier = Modifier.fillMaxSize(),
                    targetSizeDp = u * 130f,
                    cacheKey = album?.id?.toString() ?: photo?.toString() ?: shortcut.key,
                    keepLoading = true,
                )
            }
            // The music comes from here: the same mark as on the cover of a song playing. Not while it cannot be seen.
            val playing by remember(shortcut.key) { androidx.compose.runtime.derivedStateOf { playingKey.value == shortcut.key } }
            if (playing) com.ikko.aura.ui.components.PlayingCoverVeil(
                color = com.ikko.aura.ui.components.rememberPlayerAccent(), width = 22.dp, height = 17.dp, barWidth = 2.4.dp, active = seen.value,
            )
        }
        Text(
            title, color = ink, style = titleStyle, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.lettersInMiddle(TextScale.NAME, u).heroAnchor(heroKey, titleAnchor, HeroState.ROLE_TITLE),
        )
    }
}

private val MIX_PROGRESSIVE_BLUR_CACHE = android.util.LruCache<String, androidx.compose.ui.graphics.ImageBitmap>(16)

private fun drawCenterCropped(
    canvas: android.graphics.Canvas,
    bmp: android.graphics.Bitmap,
    dst: android.graphics.RectF,
    paint: android.graphics.Paint,
) {
    val srcW = bmp.width.toFloat().coerceAtLeast(1f)
    val srcH = bmp.height.toFloat().coerceAtLeast(1f)
    val dstW = dst.width().coerceAtLeast(1f)
    val dstH = dst.height().coerceAtLeast(1f)
    val srcAspect = srcW / srcH
    val dstAspect = dstW / dstH
    val srcRect = if (srcAspect > dstAspect) {
        val cropW = srcH * dstAspect
        val left = (srcW - cropW) * 0.5f
        android.graphics.Rect(left.toInt(), 0, (left + cropW).toInt(), bmp.height)
    } else {
        val cropH = srcW / dstAspect
        val top = (srcH - cropH) * 0.5f
        android.graphics.Rect(0, top.toInt(), bmp.width, (top + cropH).toInt())
    }
    canvas.drawBitmap(bmp, srcRect, dst, paint)
}

private fun composeProgressiveBlurredMix(
    bitmaps: List<android.graphics.Bitmap>,
): androidx.compose.ui.graphics.ImageBitmap {
    val w = 180
    val h = 125
    val composite = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(composite)
    val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    val b0 = bitmaps[0]
    val b1 = bitmaps.getOrElse(1) { b0 }
    val b2 = bitmaps.getOrElse(2) { b1 }
    val splitX = w * (1.45f / 2.45f)
    val halfH = h * 0.5f
    if (bitmaps.size == 1) {
        drawCenterCropped(canvas, b0, android.graphics.RectF(0f, 0f, w.toFloat(), h.toFloat()), paint)
        return buildProgressiveBlurredCover(composite)
    }
    drawCenterCropped(canvas, b0, android.graphics.RectF(0f, 0f, splitX, h.toFloat()), paint)
    drawCenterCropped(canvas, b1, android.graphics.RectF(splitX, 0f, w.toFloat(), halfH), paint)
    drawCenterCropped(canvas, b2, android.graphics.RectF(splitX, halfH, w.toFloat(), h.toFloat()), paint)
    return buildProgressiveBlurredCover(composite)
}

private fun buildProgressiveBlurredCover(src: android.graphics.Bitmap): androidx.compose.ui.graphics.ImageBitmap {
    val w = src.width
    val h = src.height
    if (w <= 1 || h <= 1) return src.asImageBitmap()
    val pixels = IntArray(w * h)
    src.getPixels(pixels, 0, w, 0, 0, w, h)
    val scratch = IntArray(w * h)
    val radius = 8.coerceAtMost((w.coerceAtMost(h) - 1).coerceAtLeast(1))
    repeat(3) {
        mixBoxBlurAxis(pixels, scratch, w, h, radius)
        mixBoxBlurAxis(scratch, pixels, h, w, radius)
    }
    // Bake a smooth vertical progressive alpha fade into the lower 60% of the blurred bitmap
    // so it renders as a single zero-FBO quad with no per-frame blur cost while scrolling.
    for (y in 0 until h) {
        val frac = y.toFloat() / (h - 1).coerceAtLeast(1)
        val t = ((frac - 0.38f) / 0.44f).coerceIn(0f, 1f)
        val smooth = t * t * (3f - 2f * t)
        val alpha = (smooth * 255f).toInt().coerceIn(0, 255)
        val alphaMask = alpha shl 24
        val row = y * w
        for (x in 0 until w) {
            pixels[row + x] = (pixels[row + x] and 0x00FFFFFF) or alphaMask
        }
    }
    return android.graphics.Bitmap.createBitmap(pixels, w, h, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
}

private fun mixBoxBlurAxis(src: IntArray, dst: IntArray, width: Int, height: Int, radius: Int) {
    val window = radius * 2 + 1
    for (y in 0 until height) {
        val row = y * width
        var r = 0
        var g = 0
        var b = 0
        for (i in -radius..radius) {
            val c = src[row + i.coerceIn(0, width - 1)]
            r += (c shr 16) and 0xFF
            g += (c shr 8) and 0xFF
            b += c and 0xFF
        }
        for (x in 0 until width) {
            dst[x * height + y] = (0xFF shl 24) or ((r / window) shl 16) or ((g / window) shl 8) or (b / window)
            val add = src[row + (x + radius + 1).coerceAtMost(width - 1)]
            val sub = src[row + (x - radius).coerceAtLeast(0)]
            r += ((add shr 16) and 0xFF) - ((sub shr 16) and 0xFF)
            g += ((add shr 8) and 0xFF) - ((sub shr 8) and 0xFF)
            b += (add and 0xFF) - (sub and 0xFF)
        }
    }
}

/** The words on a featured card let through as much of what is behind them as the title and the artist of the full-screen player do. */
private val BannerTitleInk = Color.White.copy(alpha = com.ikko.aura.ui.theme.VibrantInk.TITLE_ALPHA * 0.84f)
private val BannerSubInk = Color.White.copy(alpha = com.ikko.aura.ui.theme.VibrantInk.SUBTITLE_ALPHA * 0.84f)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MixBanner(
    card: ForYouCard,
    modifier: Modifier,
    height: androidx.compose.ui.unit.Dp? = null,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onReplace: () -> Unit,
) {
    val u = designUnit()
    val context = androidx.compose.ui.platform.LocalContext.current
    val hero = LocalHero.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val shape = remember { RoundedCornerShape(u * 38f) }
    val tracks = card.content.tracks
    val coverUris = remember(card.content.artwork, tracks) {
        card.content.artwork
            .mapNotNull { it.uri }
            .distinctBy { it.toString() }
            .take(3)
            .ifEmpty {
                tracks.filter { it.artworkUri != null }
                    .distinctBy { if (it.albumId != 0L && it.albumId != -1L) "a:${it.albumId}" else "u:${it.artworkUri}" }
                    .take(3)
                    .mapNotNull { it.artworkUri }
            }
    }
    val leadUri = coverUris.firstOrNull()
    val isEnglish = LocalIsEnglish.current
    val displayHeading = remember(card.id, card.heading, card.album, card.content.openRoute, isEnglish) {
        if (card.album != null) card.heading
        else {
            val playlistId = card.content.openRoute?.substringAfter("playlist/", "")?.toLongOrNull()
                ?: if (card.id == "fav") com.ikko.aura.data.playlist.FAVORITES_PLAYLIST_ID else -1L
            localizedPlaylistName(playlistId, card.heading, autoKey = card.id, isEnglish = isEnglish)
        }
    }
    val artistsLine = remember(tracks, card.artists, card.id, isEnglish) {
        tracks.map { it.artist.substringBefore(',').trim() }
            .filter { it.isNotBlank() && !it.equals("Unknown", ignoreCase = true) && !it.equals("Artiste inconnu", ignoreCase = true) }
            .distinct()
            .take(2)
            .joinToString(", ")
            .ifEmpty { card.artists.takeIf { it.isNotBlank() } ?: mixLine(card) }
    }
    val blurKey = remember(coverUris) {
        if (coverUris.isEmpty()) null else coverUris.joinToString("|") { it.toString() }
    }
    val blurredOverlay = remember(blurKey) {
        androidx.compose.runtime.mutableStateOf(blurKey?.let { MIX_PROGRESSIVE_BLUR_CACHE.get(it) })
    }
    LaunchedEffect(blurKey) {
        val key = blurKey ?: return@LaunchedEffect
        MIX_PROGRESSIVE_BLUR_CACHE.get(key)?.let {
            blurredOverlay.value = it
            return@LaunchedEffect
        }
        val bitmaps = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            coverUris.mapNotNull { uri ->
                runCatching {
                    com.ikko.aura.ui.components.AlbumArtCache.load(context, uri, 160, uri.toString(), keep = false, prepareGpu = false)
                }.getOrNull()
            }
        }
        if (bitmaps.isEmpty()) return@LaunchedEffect
        val baked = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            composeProgressiveBlurredMix(bitmaps)
        }
        MIX_PROGRESSIVE_BLUR_CACHE.put(key, baked)
        blurredOverlay.value = baked
    }

    val route = card.content.openRoute
    val album = card.album
    val heroKey = if (album != null) "album:${album.id}"
    else route?.takeIf { it.startsWith("playlist/") }?.let { "playlist:" + it.substringAfter("playlist/") }
    val coverAnchor = remember { HeroAnchor() }
    val titleAnchor = remember { HeroAnchor() }
    val subAnchor = remember { HeroAnchor() }
    val bannerTitleFontSize = designSp(TextScale.NAME)
    val bannerTitleLineHeight = designSp(46f)
    val bannerTitleLetterSpacing = designSp(TextScale.NAME * -0.02f)
    val titleStyle = remember(bannerTitleFontSize, bannerTitleLineHeight, bannerTitleLetterSpacing) {
        TextStyle(
            fontFamily = AuraFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = bannerTitleFontSize,
            lineHeight = bannerTitleLineHeight,
            letterSpacing = bannerTitleLetterSpacing,
            shadow = androidx.compose.ui.graphics.Shadow(
                color = Color.Black.copy(alpha = 0.30f),
                offset = androidx.compose.ui.geometry.Offset(0f, 2f),
                blurRadius = 12f,
            ),
        )
    }
    val bannerSubFontSize = designSp(TextScale.SUB)
    val bannerSubLineHeight = designSp(42f)
    val subStyle = remember(bannerSubFontSize, bannerSubLineHeight) {
        TextStyle(
            fontFamily = AuraFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = bannerSubFontSize,
            lineHeight = bannerSubLineHeight,
        )
    }
    val glassBevel = remember {
        Brush.linearGradient(
            colorStops = arrayOf(
                0.00f to Color.White.copy(alpha = 0.46f),
                0.32f to Color.White.copy(alpha = 0.14f),
                0.60f to Color.White.copy(alpha = 0.05f),
                1.00f to Color.White.copy(alpha = 0.24f),
            ),
        )
    }
    val progressiveScrim = remember {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0.00f to Color.Transparent,
                0.42f to Color.Transparent,
                0.70f to Color.Black.copy(alpha = 0.30f),
                1.00f to Color.Black.copy(alpha = 0.68f),
            ),
        )
    }

    Box(
        modifier
            .height(height ?: (u * 340f))
            // Faded as one picture: layer by layer, the sharp cover showed through its own blur, which seemed to come in after the rest.
            .heroRipple(heroKey ?: "mix:${card.id}", offscreen = true)
            .then(if (heroKey != null) Modifier.pressBeforeWindow(heroKey, hero).heroAnchor(heroKey, coverAnchor) else Modifier.pressScale())
            .then(if (album != null) Modifier.warmsAlbumPage(album) else Modifier)
            .clip(shape)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onLongClickLabel = t("Remplacer", "Replace"),
                onLongClick = onReplace,
            ) {
                if (heroKey == null) onOpen()
                else if (hero.begin(
                        key = heroKey,
                        uri = leadUri,
                        cacheKey = leadUri?.toString(),
                        cover = coverAnchor,
                        radiusPx = with(density) { (u * 38f).toPx() },
                        title = titleAnchor to HeroText(displayHeading, Rect.Zero, titleStyle, BannerTitleInk, maxLines = 1),
                        sub = subAnchor to HeroText(artistsLine, Rect.Zero, subStyle, BannerSubInk, maxLines = 1),
                        drawCover = leadUri != null,
                        sizeDp = u * 340f,
                        visibleFromY = with(density) { (u * 236f).toPx() },
                        anyOfKind = album?.remoteId != null,
                        pageArtist = album?.artist,
                        // As it is on the card: one cover, or three.
                        window = WindowStart(WindowKind.Banner, coversOf = {
                            val covers = coverUris.map { com.ikko.aura.ui.components.AlbumArtCache.peekAny(it.toString()) }
                            if (covers.size == 1) covers[0]
                            else CoverTiles.picture(List(3) { covers.getOrElse(it) { covers.last() } }, CoverTiles.featured)
                        }),
                    )
                ) onOpen()
            },
    ) {
        val element = if (heroKey != null) Modifier.windowElement(heroKey, coverAnchor, hero) else Modifier
        val caption = if (heroKey != null) Modifier.windowCaption(heroKey, coverAnchor, hero) else Modifier
        Box(Modifier.fillMaxSize().then(element)) {
        // 1. Edge-to-edge multi-cover composition : one large on the left, two small stacked on the right. A single cover (an album, a playlist
        // with a picture of its own) has the whole card rather than being there three times.
        if (coverUris.size == 1) {
            AlbumArt(
                uri = coverUris[0],
                contentDescription = displayHeading,
                shape = remember { RoundedCornerShape(0.dp) },
                modifier = Modifier.fillMaxSize(),
                targetSizeDp = u * 490f,
                cacheKey = coverUris[0].toString(),
                keepLoading = true,
            )
        } else if (coverUris.isNotEmpty()) {
            val c0 = coverUris[0]
            val c1 = coverUris.getOrElse(1) { c0 }
            val c2 = coverUris.getOrElse(2) { c1 }
            val squareShape = remember { RoundedCornerShape(0.dp) }
            // The covers touch: a dark line between them read as a border round each.
            Row(Modifier.fillMaxSize()) {
                AlbumArt(
                    uri = c0,
                    contentDescription = displayHeading,
                    shape = squareShape,
                    modifier = Modifier
                        .weight(1.45f)
                        .fillMaxHeight(),
                    targetSizeDp = u * 340f,
                    cacheKey = c0.toString(),
                    keepLoading = true,
                )
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    AlbumArt(
                        uri = c1,
                        contentDescription = null,
                        shape = squareShape,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        targetSizeDp = u * 200f,
                        cacheKey = c1.toString(),
                        keepLoading = true,
                    )
                    AlbumArt(
                        uri = c2,
                        contentDescription = null,
                        shape = squareShape,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        targetSizeDp = u * 200f,
                        cacheKey = c2.toString(),
                        keepLoading = true,
                    )
                }
            }
        } else {
            Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.06f)))
        }

        // 2. Progressive frosted blur of the cover itself over the lower half (zero per-frame blur cost)
        blurredOverlay.value?.let { blurBmp ->
            androidx.compose.foundation.Image(
                bitmap = blurBmp,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        }

        Box(Modifier.fillMaxSize().then(caption)) {
        // 3. Soft luminance scrim matching NowPlayingScreen legibility
        Box(
            Modifier
                .fillMaxSize()
                .background(progressiveScrim),
        )

        // 4. Bottom-left Aura typography + bottom-right Liquid Glass Play button
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = u * 26f, end = u * 22f),
            // The button sits in the corner, as far from the card's foot as from its side; the words stop before it.
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(u * 16f),
        ) {
            WordsOnFoot(CardWordsSize.BANNER_NAME, CardWordsSize.BANNER_SUB, Modifier.weight(1f)) {
                Text(
                    displayHeading,
                    color = BannerTitleInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = titleStyle,
                    modifier = if (heroKey != null) Modifier.heroAnchor(heroKey, titleAnchor, HeroState.ROLE_TITLE) else Modifier,
                )
                Text(
                    artistsLine,
                    color = BannerSubInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = subStyle,
                    modifier = if (heroKey != null) Modifier.heroAnchor(heroKey, subAnchor, HeroState.ROLE_SUB) else Modifier,
                )
            }
            val viewConfiguration = androidx.compose.ui.platform.LocalViewConfiguration.current
            val exactTouch = remember(viewConfiguration) {
                object : androidx.compose.ui.platform.ViewConfiguration by viewConfiguration {
                    override val minimumTouchTargetSize = androidx.compose.ui.unit.DpSize.Zero
                }
            }
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalViewConfiguration provides exactTouch) {
                // The glass takes the colour of the cover's foot, where it lies, and the page's while there is no cover to read.
                val cover = blurredOverlay.value
                val page = com.ikko.aura.ui.components.LocalEctoPalette.current.mesh[2]
                val foot by androidx.compose.runtime.produceState(initialValue = page, cover, page) {
                    if (cover == null) {
                        value = page
                    } else {
                        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                            runCatching {
                                val pixels = cover.asAndroidBitmap()
                                lerp(Color(pixels.getPixel((pixels.width * 0.86f).toInt(), (pixels.height * 0.86f).toInt()) or (0xFF shl 24)), Color.Black, 0.12f)
                            }.getOrDefault(page)
                        }
                    }
                }
                Box(
                    Modifier
                        .padding(bottom = u * 22f)
                        .size(u * 78f)
                        .pressScale()
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onPlay)
                        .pageGlass(CircleShape, lerp(foot, Color.White, 0.34f), null, com.ikko.aura.ui.components.PressLight(38f, .055f, .07f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(CupertinoIcons.Play, t("Lire $displayHeading", "Play $displayHeading"), tint = Color.White, modifier = Modifier.offset(x = u * 2.6f).size(u * 39f))
                }
            }
        }

        }

        // 5. Crisp Liquid Glass specular outer rim
        Box(
            Modifier
                .fillMaxSize()
                .then(if (heroKey != null) Modifier.goneInWindow(heroKey, coverAnchor, hero) else Modifier)
                .border(u * 2f, glassBevel, shape),
        )
    }
}

private fun localizeHomeSection(section: com.ikko.aura.data.home.HomeSection, isEnglish: Boolean): com.ikko.aura.data.home.HomeSection {
    if (section.id == "new") {
        return section.copy(kicker = null, title = if (isEnglish) "New Releases" else "Nouvelles sorties")
    }
    if (!isEnglish) return section
    val localizedKicker = when (section.kicker?.trim()) {
        "Plus de" -> "More from"
        "Similaires à" -> "Similar to"
        "Parce que tu écoutes" -> "Because you listen to"
        "Basé sur" -> "Based on"
        "Dans le style de" -> "Similar to"
        else -> section.kicker
    }
    val localizedTitle = when (section.title.trim()) {
        "Nouvelles sorties", "Nouveautés" -> "New Releases"
        "Stations pour toi" -> "Stations for You"
        "Écoutés récemment" -> "Recently Played"
        "Sélection pour toi" -> "Picks for You"
        "Pour toi" -> "For You"
        "À découvrir", "Découvertes" -> "Discover"
        "Artistes similaires" -> "Similar Artists"
        "Albums similaires" -> "Similar Albums"
        "Tes artistes" -> "Your Artists"
        "Reprendre" -> "Jump Back In"
        else -> section.title
    }
    return if (localizedKicker == section.kicker && localizedTitle == section.title) section
    else section.copy(kicker = localizedKicker, title = localizedTitle)
}

private fun mixLine(card: ForYouCard): String = when (card.id) {
    "fav" -> tr("Ce que tu aimes", "Songs you love")
    "disc" -> tr("Une sélection pour toi", "Picked for you")
    "energy" -> tr("Pour te donner la pêche", "Upbeat energy")
    "chill" -> tr("Ambiance calme", "Laid-back vibes")
    "night" -> tr("Pour finir la journée", "Wind down your night")
    else -> card.kicker
}

private val STATION_PALETTES = listOf(
    18f to 0.86f,  // Warm amber orange
    4f to 0.84f,   // Crimson red
    8f to 0.52f,   // Dusty rose terracotta
    192f to 0.48f, // Slate ocean teal
    205f to 0.64f, // Cerulean blue
    28f to 0.82f,  // Golden copper
    268f to 0.56f, // Deep violet
    158f to 0.54f, // Emerald teal
)

private val STATION_HSV_CACHE = java.util.concurrent.ConcurrentHashMap<String, Pair<Float, Float>>()

@Composable
private fun RadioStationTile(
    item: com.ikko.aura.data.home.SectionAlbum,
    targetSizeDp: Dp,
    shape: androidx.compose.ui.graphics.Shape,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val seedIdx = (item.title.hashCode() and 0x7FFFFFFF) % STATION_PALETTES.size
    val defaultPair = STATION_PALETTES[seedIdx]
    val cachedPair = STATION_HSV_CACHE[item.key] ?: defaultPair
    val hsvState = remember(item.key) { androidx.compose.runtime.mutableStateOf(cachedPair) }
    val hsvPair = hsvState.value

    LaunchedEffect(item.artworkUrl) {
        if (STATION_HSV_CACHE.containsKey(item.key)) return@LaunchedEffect
        val url = item.artworkUrl.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        val bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                com.ikko.aura.ui.components.AlbumArtCache.load(context, android.net.Uri.parse(url), 96, "stpal:${item.key}")
            }.getOrNull()
        } ?: return@LaunchedEffect
        val extracted = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            var bestH = defaultPair.first
            var bestS = defaultPair.second
            var bestScore = -1f
            val hsv = FloatArray(3)
            val stepX = (bmp.width / 12).coerceAtLeast(1)
            val stepY = (bmp.height / 12).coerceAtLeast(1)
            for (y in 0 until bmp.height step stepY) {
                for (x in 0 until bmp.width step stepX) {
                    android.graphics.Color.colorToHSV(bmp.getPixel(x, y), hsv)
                    val s = hsv[1]
                    val v = hsv[2]
                    if (v in 0.18f..0.92f && s >= 0.22f) {
                        val score = s * (1f - kotlin.math.abs(v - 0.55f))
                        if (score > bestScore) {
                            bestScore = score
                            bestH = hsv[0]
                            bestS = s.coerceIn(0.45f, 0.88f)
                        }
                    }
                }
            }
            bestH to bestS
        }
        STATION_HSV_CACHE[item.key] = extracted
        hsvState.value = extracted
    }

    val hue = hsvPair.first
    val sat = hsvPair.second
    val gradient = remember(hue, sat) {
        val topColor = Color.hsv(hue, (sat * 0.85f).coerceIn(0.38f, 0.82f), 0.34f)
        val midColor = Color.hsv(hue, sat.coerceIn(0.42f, 0.88f), 0.56f)
        val bottomColor = Color.hsv(hue, sat.coerceIn(0.46f, 0.92f), 0.78f)
        Brush.verticalGradient(listOf(topColor, midColor, bottomColor))
    }

    val multi = item.title.endsWith("et autres artistes") ||
        item.title.endsWith("& More") ||
        item.title.endsWith("& Similar Artists") ||
        item.title.endsWith("and more")
    val leadArtistName = remember(item.title) {
        item.title
            .removeSuffix(" et autres artistes")
            .removeSuffix(" & More")
            .removeSuffix(" & Similar Artists")
            .removeSuffix(" and more")
            .trim()
    }
    val leadPhoto = com.ikko.aura.data.rememberArtistImage(leadArtistName)
    val c1ArtistName = remember(item.items) { item.items.getOrNull(1)?.artist?.substringBefore(',')?.trim() }
    val c1Photo = c1ArtistName?.let { com.ikko.aura.data.rememberArtistImage(it) }
    val c2ArtistName = remember(item.items) { item.items.getOrNull(2)?.artist?.substringBefore(',')?.trim() }
    val c2Photo = c2ArtistName?.let { com.ikko.aura.data.rememberArtistImage(it) }

    val covers = remember(item.artworkUrl, item.items) {
        (listOf(item.artworkUrl) + item.items.map { it.artworkUrl })
            .filter { it.isNotBlank() }
            .distinct()
            .take(3)
    }

    val w = targetSizeDp
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(gradient, shape)
            .border(1.dp, Color.White.copy(alpha = 0.18f), shape),
    ) {
        if (multi && covers.size >= 2) {
            val c0 = covers[0]
            val c1 = covers.getOrElse(1) { c0 }
            val c2 = covers.getOrElse(2) { c1 }
            AlbumArt(
                uri = leadPhoto ?: android.net.Uri.parse(c0),
                contentDescription = item.title,
                shape = CircleShape,
                modifier = Modifier
                    .padding(start = w * 0.065f, top = w * 0.055f)
                    .size(w * 0.56f),
                targetSizeDp = targetSizeDp * 0.56f,
                cacheKey = leadPhoto?.toString() ?: "stc0:$c0",
            )
            AlbumArt(
                uri = c1Photo ?: android.net.Uri.parse(c1),
                contentDescription = null,
                shape = CircleShape,
                modifier = Modifier
                    .padding(start = w * 0.605f, top = w * 0.395f)
                    .size(w * 0.31f),
                targetSizeDp = targetSizeDp * 0.31f,
                cacheKey = c1Photo?.toString() ?: "stc1:$c1",
            )
            AlbumArt(
                uri = c2Photo ?: android.net.Uri.parse(c2),
                contentDescription = null,
                shape = CircleShape,
                modifier = Modifier
                    .padding(start = w * 0.325f, top = w * 0.655f)
                    .size(w * 0.255f),
                targetSizeDp = targetSizeDp * 0.255f,
                cacheKey = c2Photo?.toString() ?: "stc2:$c2",
            )
        } else {
            val c0 = covers.firstOrNull()
            AlbumArt(
                uri = leadPhoto ?: c0?.let(android.net.Uri::parse),
                contentDescription = item.title,
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(w * 0.72f),
                targetSizeDp = targetSizeDp * 0.72f,
                cacheKey = leadPhoto?.toString() ?: "stc0:${c0 ?: item.key}",
            )
        }
    }
}

@Composable
private fun StationWaveIcon(color: Color, size: Dp) {
    androidx.compose.foundation.Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
            width = w * 0.085f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawCircle(color = color, radius = w * 0.095f, center = androidx.compose.ui.geometry.Offset(cx, cy))
        val r1 = w * 0.25f
        drawArc(
            color = color, startAngle = 140f, sweepAngle = 80f, useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(cx - r1, cy - r1),
            size = androidx.compose.ui.geometry.Size(r1 * 2f, r1 * 2f), style = stroke,
        )
        drawArc(
            color = color, startAngle = -40f, sweepAngle = 80f, useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(cx - r1, cy - r1),
            size = androidx.compose.ui.geometry.Size(r1 * 2f, r1 * 2f), style = stroke,
        )
        val r2 = w * 0.42f
        drawArc(
            color = color, startAngle = 136f, sweepAngle = 88f, useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(cx - r2, cy - r2),
            size = androidx.compose.ui.geometry.Size(r2 * 2f, r2 * 2f), style = stroke,
        )
        drawArc(
            color = color, startAngle = -44f, sweepAngle = 88f, useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(cx - r2, cy - r2),
            size = androidx.compose.ui.geometry.Size(r2 * 2f, r2 * 2f), style = stroke,
        )
    }
}

/** How long after Home is back in front its recents wait before catching up: past the return of a page opened over it. */
private const val RECENTS_SETTLE_MS = 700L
