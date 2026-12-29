package com.ikko.aura.ui.screens.artist

import com.ikko.aura.ui.components.pressScale
import com.ikko.aura.ui.components.WindowKind
import com.ikko.aura.ui.components.WindowStart
import com.ikko.aura.ui.components.windowElement
import com.ikko.aura.ui.components.pressBeforeWindow
import com.ikko.aura.ui.components.windowPicture
import androidx.compose.ui.layout.onGloballyPositioned
import com.ikko.aura.ui.components.backdrop.glassRestAround
import com.ikko.aura.ui.components.backdrop.backdrops.layerBackdrop
import com.ikko.aura.ui.screens.album.warmsAlbumPage
import com.ikko.aura.ui.screens.album.writtenOnce
import com.ikko.aura.ui.components.collectOnceArrived
import com.ikko.aura.ui.components.heroPageOut
import com.ikko.aura.ui.components.heroAnchor
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.components.heroRise
import com.ikko.aura.ui.components.comesIn
import com.ikko.aura.ui.components.heldOnTheWay
import com.ikko.aura.ui.components.arrivesAfterLoading
import com.ikko.aura.ui.components.softArrival
import com.ikko.aura.ui.components.heroTarget
import com.ikko.aura.ui.components.suppressEdgeBackRipple
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import kotlinx.coroutines.sync.withPermit
import com.ikko.aura.data.model.Album
import com.ikko.aura.i18n.LocalIsEnglish
import com.ikko.aura.i18n.formatTrackCount
import com.ikko.aura.i18n.t
import com.ikko.aura.i18n.tr
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.GradientScreenScaffold
import com.ikko.aura.ui.components.SquircleCard
import com.ikko.aura.ui.components.TrackListItem
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.ui.theme.AuraShapes
import com.ikko.aura.ui.components.glassMenuAnchor
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.viewmodel.ArtistUiState
import com.ikko.aura.ui.components.MediaContextHost
import com.ikko.aura.navigation.route
import com.ikko.aura.viewmodel.ArtistViewModel
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.ui.components.AuraButton
import com.ikko.aura.ui.components.ButtonTone
import androidx.compose.ui.unit.sp

@Composable
fun ArtistScreen(
    artistId: String,
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    artistViewModel: ArtistViewModel = hiltViewModel(),
) {
    val uiState by artistViewModel.uiState.collectOnceArrived(showsPlaceholders = true) { it.tracks.isNotEmpty() || it.albums.isNotEmpty() }
    ArtistPageContent(uiState, navController, playerViewModel, heroKey = "artist:$artistId")
}

/**
 * The artist page itself, for any artist: a local one from [ArtistScreen], a YouTube Music one from its own screen.
 * One layout, so the two cannot drift apart.
 */
@Composable
fun ArtistPageContent(
    uiState: ArtistUiState,
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    heroKey: String? = "artist:page",
    /** The page of a source is still being fetched: it is there at once, its parts as grey placeholders. */
    loading: Boolean = false,
    /** Whether this is the artist's page on the sources (true) or in the library (false): the side of the source switch that is on. */
    online: Boolean = false,
    /** Opened from the library: prefer the Local side (in-app downloads / files on device) when available. */
    preferLocal: Boolean = false,
    /** What there is to say when this side of the page has nothing (not found, no answer): under the head, which stays. */
    note: (@Composable () -> Unit)? = null,
) {
    val links: com.ikko.aura.viewmodel.ArtistLinksViewModel = androidx.hilt.navigation.compose.hiltViewModel()
    // The source switch changes the side shown, in place: this page's own side (the route's), or the other one, which [links] holds.
    val routeState = uiState
    val routeLoading = loading
    // Worked out once for the page: as the argument of a call it was at every recomposition.
    val localAtFirst = remember(routeState.name) { links.hasLocalNow(routeState.name) }
    val hasLocal by remember(routeState.name) { links.hasLocal(routeState.name) }
        .collectAsStateWithLifecycle(initialValue = localAtFirst)
    var userToggledSource by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    var showOnline by androidx.compose.runtime.saveable.rememberSaveable {
        androidx.compose.runtime.mutableStateOf(if (preferLocal && localAtFirst) false else online)
    }
    androidx.compose.runtime.LaunchedEffect(preferLocal, hasLocal) {
        if (preferLocal && hasLocal && !userToggledSource) showOnline = false
    }
    val noOnline = remember { kotlinx.coroutines.flow.MutableStateFlow(com.ikko.aura.viewmodel.YtmArtistState()) }
    val noLocal = remember { kotlinx.coroutines.flow.MutableStateFlow<com.ikko.aura.viewmodel.ArtistUiState?>(null) }
    val otherOnline by (if (showOnline && !online) links.online(routeState.name) else noOnline).collectOnceArrived(showsPlaceholders = true)
    val otherLocal by (if (!showOnline && online) links.local(routeState.name) else noLocal).collectOnceArrived(showsPlaceholders = true) { it != null && (it.tracks.isNotEmpty() || it.albums.isNotEmpty()) }
    val mappedOnline = remember(otherOnline, routeState.name) {
        if (showOnline && !online) com.ikko.aura.viewmodel.artistUiStateOf(otherOnline).copy(name = routeState.name) else null
    }
    val sideState = when {
        showOnline == online -> routeState
        showOnline -> mappedOnline ?: com.ikko.aura.viewmodel.ArtistUiState(name = routeState.name)
        // Never the online songs under the library's side: an artist the library does not have is an empty page.
        else -> otherLocal ?: com.ikko.aura.viewmodel.ArtistUiState(name = routeState.name)
    }
    // Only the side that is being fetched is loading: the library's side never is, whatever the page's own side is doing.
    val sideLoading = when {
        showOnline == online -> routeLoading
        showOnline -> otherOnline.loading
        else -> false
    }
    // The other side is still being fetched when the switch moves: the page keeps what it shows (the switch already on its new
    // side) until that side is there, instead of dropping to grey placeholders and bringing its parts back one by one: the page
    // flashed. Only a page that has shown a side of itself has something to keep.
    val lastShown = remember { arrayOfNulls<com.ikko.aura.viewmodel.ArtistUiState>(1) }
    val keepLast = sideLoading && showOnline != online && lastShown[0] != null
    val uiState = if (keepLast) lastShown[0]!! else sideState
    val loading = sideLoading
    // The header keeps its real parts (and the switch, already on its new side) while the sections below show their placeholders.
    val headerLoading = loading && !keepLast
    if (!loading) lastShown[0] = uiState
    val density = androidx.compose.ui.platform.LocalDensity.current
    val statusBarTop = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    com.ikko.aura.ui.components.TrackScrollPace { listState.isScrollInProgress }
    com.ikko.aura.ui.components.TellsWindowHead(listState)
    val hero = com.ikko.aura.ui.components.LocalHero.current
    val similarPlace = rememberSimilarPlace(listState, showOnline)

    // Not while the player is open over this page: its own back closes the player, and this one would leave the page too
    // (and play the page's return) from under it.
    com.ikko.aura.PageBackHandler {
        // Only skip closing when this artist page has no Hero trip of its own (i.e. no saved parent trip underneath).
        val under = navController.previousBackStackEntry?.destination?.route.orEmpty()
        val overHeroPage = listOf("album/", "ytm_album/", "remote_album/", "playlist/").any { under.startsWith(it) }
        navController.currentBackStackEntry.let { hero.leave(it?.id, it?.destination?.route, it?.arguments, unknown = !overHeroPage || hero.hasParentTrip) }
        navController.popBackStack()
    }

    val nowPlayingState = remember(playerViewModel) {
        playerViewModel.uiState.map { playerViewModel.songIdOf(it.currentTrack) to it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = playerViewModel.uiState.value.let { playerViewModel.songIdOf(it.currentTrack) to it.isPlaying },
    )
    val nowPlayingProvider: () -> Pair<String?, Boolean> = remember(nowPlayingState) { { nowPlayingState.value } }
    val likedIdsState = playerViewModel.favoriteTrackIds.collectAsStateWithLifecycle()
    val likedProvider: () -> Set<String> = remember(likedIdsState) { { likedIdsState.value } }

    val context = androidx.compose.ui.platform.LocalContext.current
    val thumbPx = with(density) { 56.dp.roundToPx().coerceAtLeast(1) }
    androidx.compose.runtime.LaunchedEffect(uiState.tracks, thumbPx) {
        androidx.compose.runtime.snapshotFlow { !hero.window.opens }.first { it }
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val sem = kotlinx.coroutines.sync.Semaphore(2)
            kotlinx.coroutines.coroutineScope {
                uiState.tracks.take(12).forEach { track ->
                    launch {
                        sem.withPermit {
                            com.ikko.aura.ui.components.AlbumArtCache.load(
                                context, track.artworkUri, thumbPx, track.albumId.toString(), shrink = true,
                            )
                        }
                    }
                }
            }
        }
    }

    // A page that began as placeholders: what comes in once it has loaded arrives softly, in the places the placeholders held.
    val beganLoading = remember { loading }
    val loadedAt = remember { LongArray(1) }
    if (beganLoading && !loading && loadedAt[0] == 0L) loadedAt[0] = System.nanoTime()
    // As an album page is lit with its cover, this page is lit with the artist's picture: the background and the buttons take its colours.
    val photoState = com.ikko.aura.data.rememberArtistImageState(uiState.name)
    // The one it had where it was touched, when it has none of its own yet; it is not changed for another under the eyes.
    val photoAtFirst = remember(uiState.name) { photoState.uri ?: TouchedArtistPhotos.of(uiState.name) }
    val photo = photoAtFirst ?: photoState.uri
    // The picture was not there when the page opened: it comes in softly when it arrives.
    val photoLate = remember(uiState.name) { photoAtFirst == null }
    // The picture of an artist never seen comes a moment after the page: its place is kept (a grey disc) until the lookup is over,
    // so the name beside it does not move left and then right again. A lookup that never ends lets go of the place after a while.
    var photoWaitOver by remember(uiState.name) { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(uiState.name) {
        kotlinx.coroutines.delay(15_000)
        photoWaitOver = true
    }
    val photoPending = photo == null && !photoState.resolved && !photoWaitOver
    // A picture that cannot be read has no colours to wait for.
    var colourless by remember(photo) { androidx.compose.runtime.mutableStateOf(false) }
    // An artist seen before has its colours at the first frame (kept in memory); the first time, they are made from the picture as it comes.
    val knownTheme = photo?.let { com.ikko.aura.ui.components.ArtistThemes.peek(it) }
    val pageThemeState = remember { androidx.compose.runtime.mutableStateOf(knownTheme) }
    val photoTheme by androidx.compose.runtime.produceState(knownTheme, photo) {
        val made = photo?.let { com.ikko.aura.ui.components.ArtistThemes.of(context, it) }
        // Both at once: the second one, written after the first had made the page again, made it again once more, in the middle of its arrival.
        pageThemeState.value = made
        value = made
        if (photo != null && value == null) colourless = true
    }
    val theme = photoTheme
    androidx.compose.runtime.SideEffect {
        if (pageThemeState.value != theme) pageThemeState.value = theme
    }
    com.ikko.aura.ui.components.TellsWindow(theme, plain = (photo == null && !photoPending) || colourless)
    com.ikko.aura.ui.components.HoldsPageColours(theme)
    // The type is white while the picture or its colours are on their way; an artist with no picture takes the playing track's colours.
    val pageInk = com.ikko.aura.ui.theme.rememberPageVibrantInk(pageThemeState, waiting = theme == null && (photoPending || photo != null))
    androidx.compose.runtime.CompositionLocalProvider(com.ikko.aura.ui.theme.LocalPageTheme provides pageThemeState, com.ikko.aura.ui.theme.LocalVibrantInk provides pageInk) {
    GradientScreenScaffold(
        applyStatusBarInset = false,
        modifier = Modifier.suppressEdgeBackRipple(),
    ) {
      MediaContextHost(navController = navController, playerViewModel = playerViewModel) { menu ->
        Box(Modifier.fillMaxSize()) {
        // The background of an album's page, in the colours of the photo; it does not step back with the page, as an album's does not.
        val groundArrival = com.ikko.aura.ui.components.rememberHeroGround()
        theme?.let { com.ikko.aura.ui.screens.album.AlbumGround(ground = it.deep, listState = listState, arrival = groundArrival) }
        // The whole page steps back when an album opens from it, and returns from the touched card outwards, as a Home card does;
        // not when the trip is this page's own (it rises by itself).
        val rippleKey = heroKey ?: "artist:page"
        val hasAlbumsSection = uiState.albums.isNotEmpty() || loading
        val hasSinglesSection = uiState.singles.isNotEmpty() && !loading
        val hasAppearsSection = uiState.appearsOn.isNotEmpty() && !loading
        // The five songs that lead the artist's page, in the order the page has them (a source's own is its ranking).
        // A local artist's: the songs played most. An artist of a source: the source's own order.
        // Once each: an online ranking can list the same song twice (the same video under two of its entries), and the lists keyed on the
        // song's id crashed on the second (the ranking page, as soon as it was scrolled to it).
        val fullRanking = remember(uiState.tracks, uiState.ranked) { uiState.ranked.ifEmpty { uiState.tracks }.distinctBy { it.id } }
        // What was shown the last time this page was up (see ArtistLinksViewModel.rankingShown): put back as it was, if all its songs are still there.
        val rankingKey = "${uiState.name}|$showOnline"
        val remembered = remember(rankingKey) {
            links.rankingShown[rankingKey]?.let { ids -> ids.mapNotNull { id -> fullRanking.firstOrNull { it.id == id } }.takeIf { it.size == ids.size } }
        }
        val ranking = remember(fullRanking, remembered) { remembered ?: fullRanking.take(5) }
        val rankingMarks = remember(ranking) { com.ikko.aura.ui.components.hasSongMarks(ranking) }
        // The ranking appears whole: while the line under one of its five songs is still being found (a song of a source has no album of
        // its own) it stays as grey shapes, and its rows come in together, each with its line. After a while it is shown as it is.
        var rankingWaitOver by remember(uiState.name) { androidx.compose.runtime.mutableStateOf(false) }
        androidx.compose.runtime.LaunchedEffect(uiState.name) {
            kotlinx.coroutines.delay(450)
            rankingWaitOver = true
        }
        val rankingKnown = ranking.all { t ->
            (t.album.isNotBlank() && t.album != "YouTube Music") || uiState.subtitleOf.containsKey(t.id) || uiState.albumOf.containsKey(t.id)
        }
        // While the artist window is expanding from the touched avatar/tile, only compose the header + light
        // grey skeleton below "Top Songs". Real tracks and carousels mount once the page has landed, keeping
        // the opening frames light on CPU/RenderThread.
        val openingHoldState = remember { androidx.compose.runtime.mutableStateOf(hero.window.opens && !hero.fromPlayer) }
        androidx.compose.runtime.LaunchedEffect(hero) {
            if (!openingHoldState.value) return@LaunchedEffect
            androidx.compose.runtime.snapshotFlow { !hero.window.opens }.first { it }
            openingHoldState.value = false
        }
        val openingHold = openingHoldState.value
        val sectionsAfterOpen = remember { androidx.compose.runtime.mutableIntStateOf(if (openingHold) 0 else 4) }
        val rankingReady = rankingKnown || rankingWaitOver || remembered != null
        val hasRanking = !openingHold && !loading && ranking.isNotEmpty() && rankingReady
        val showRankingSkeleton = openingHold || loading || (ranking.isNotEmpty() && !rankingReady)
        // The ranking came in after the page (its lines were waited for, or held behind the opening skeleton):
        // its rows fade in ONCE on arrival, never replaying when scrolled off-screen and back into view.
        var rankingLate by remember { androidx.compose.runtime.mutableStateOf(!hasRanking && (remembered == null || openingHold)) }
        androidx.compose.runtime.LaunchedEffect(hasRanking, ranking) {
            if (hasRanking) {
                links.rankingShown[rankingKey] = ranking.map { it.id }
                if (rankingLate) {
                    kotlinx.coroutines.delay(com.ikko.aura.ui.components.ARRIVAL_MS.toLong())
                    rankingLate = false
                }
            }
        }
        // The songs that take the place of the grey shapes are made one by frame, inside their fade: the first is all but unseen when the last is
        // there. Made together, with the page around them, they held one frame for 19 to 27 ms, the one the artist was read in.
        val rankingMade = remember { androidx.compose.runtime.mutableIntStateOf(if (hasRanking) Int.MAX_VALUE else 0) }
        androidx.compose.runtime.LaunchedEffect(hasRanking) {
            if (!hasRanking) return@LaunchedEffect
            while (rankingMade.intValue < 5) androidx.compose.runtime.withFrameNanos { rankingMade.intValue++ }
            rankingMade.intValue = Int.MAX_VALUE
        }
        // Stagger carousels right after the top-5 ranking finishes mounting so both waves don't collide on the same frames.
        androidx.compose.runtime.LaunchedEffect(openingHold) {
            if (openingHold) return@LaunchedEffect
            if (hasRanking) {
                androidx.compose.runtime.snapshotFlow { rankingMade.intValue >= 5 }.first { it }
            }
            while (sectionsAfterOpen.intValue < 4) {
                androidx.compose.runtime.withFrameNanos { sectionsAfterOpen.intValue++ }
            }
        }
        val rankAccent = com.ikko.aura.ui.components.rememberPlayerAccent()
        // Artists close to this one come from another source, often after the rest of the page: fade in ONCE only.
        val ownSimilar = uiState.similar
        val noSimilar = remember { kotlinx.coroutines.flow.MutableStateFlow(emptyList<com.ikko.aura.viewmodel.SimilarArtist>()) }
        val foundSimilar by (if (!openingHold && ownSimilar.isEmpty() && !loading && !(showOnline && online)) links.similar(uiState.name) else noSimilar).collectAsStateWithLifecycle()
        val similar = ownSimilar.ifEmpty { foundSimilar }
        var similarLate by remember { androidx.compose.runtime.mutableStateOf(similar.isEmpty()) }
        androidx.compose.runtime.LaunchedEffect(similar.isNotEmpty()) {
            if (similar.isNotEmpty() && similarLate) {
                kotlinx.coroutines.delay(com.ikko.aura.ui.components.ARRIVAL_MS.toLong())
                similarLate = false
            }
        }
        // « Apparaît sur » comes after the page: fade in ONCE only, never on scroll recycle.
        var appearsLate by remember(uiState.name) { androidx.compose.runtime.mutableStateOf(uiState.appearsOn.isEmpty()) }
        androidx.compose.runtime.LaunchedEffect(uiState.name, uiState.appearsOn.isNotEmpty()) {
            if (uiState.appearsOn.isNotEmpty() && appearsLate) {
                kotlinx.coroutines.delay(com.ikko.aura.ui.components.ARRIVAL_MS.toLong())
                appearsLate = false
            }
        }
        // What a side of the page brings in when the switch moves (its sections, not the header the switch is in) arrives softly: it
        // fades in and rises a little, instead of standing there all at once. Only attach GraphicsLayer while animating (0 RenderNodes idle).
        val sideArrival = remember { androidx.compose.animation.core.Animatable(1f) }
        val firstSide = remember { showOnline }
        val switchedOnce = remember { BooleanArray(1) }
        androidx.compose.runtime.LaunchedEffect(showOnline, loading) {
            if (showOnline != firstSide) switchedOnce[0] = true
            if (!switchedOnce[0]) return@LaunchedEffect
            sideArrival.snapTo(0f)
            sideArrival.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 280f, visibilityThreshold = 0.001f))
        }
        val sideRise = with(density) { 12.dp.toPx() }
        val sideAnimating by remember { androidx.compose.runtime.derivedStateOf { sideArrival.value < 0.999f } }
        val sideIn = if (sideAnimating) {
            Modifier.graphicsLayer {
                val p = sideArrival.value
                alpha = p
                translationY = (1f - p) * sideRise
            }
        } else Modifier
        // The title of the albums (or the singles): its arrow opens the page of all of them, as the ranking's opens its page. Not
        // while the page is still loading: there is nothing to open yet.
        @Composable
        fun ReleasesTitle(text: String, kind: String, list: List<Album>, rise: Int, first: Boolean) {
            val tripKey = com.ikko.aura.navigation.settingsTripKey("releases/$kind:${uiState.name}")
            val titleAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
            val open = !loading && list.isNotEmpty()
            com.ikko.aura.ui.components.SectionTitle(
                text = text,
                color = com.ikko.aura.ui.theme.vibrantTitle(AuraColors.TextPrimary),
                arrow = if (open) AuraColors.TextSecondary else null,
                first = first,
                overList = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(sideIn)
                    .then(if (open) Modifier.heroAnchor(tripKey, titleAnchor) else Modifier)
                    .heroRise(rise, rows = true).arrivesAfterLoading(loadedAt, beganLoading)
                    .then(
                        if (open) Modifier.pressScale(pressedScale = 0.965f).clickable(interactionSource = null, indication = null) {
                            com.ikko.aura.ui.screens.settings.ArtistReleases.title = text
                            com.ikko.aura.ui.screens.settings.ArtistReleases.albums = list
                            if (hero.begin(
                                    key = tripKey, uri = null, cacheKey = null, cover = titleAnchor, radiusPx = 0f,
                                    title = null, sub = null, drawCover = false,
                                )
                            ) navController.navigate(AuraDestination.ReleasesPattern.route(kind, uiState.name)) { launchSingleTop = true }
                        } else Modifier,
                    ),
            )
        }
        val singlesByKey = remember(openingHold, uiState.singles) {
            if (openingHold || uiState.singles.isEmpty()) emptyMap()
            else buildMap<String, Album>(uiState.singles.size) {
                for (s in uiState.singles) {
                    putIfAbsent(s.title.lowercase(java.util.Locale.ROOT), s)
                }
            }
        }
        val albumsByKey = remember(openingHold, uiState.albums) {
            if (openingHold || uiState.albums.isEmpty()) emptyMap()
            else buildMap<String, Album>(uiState.albums.size) {
                for (a in uiState.albums) {
                    putIfAbsent(a.title.lowercase(java.util.Locale.ROOT), a)
                }
            }
        }
        fun rankingSubtitle(track: com.ikko.aura.data.model.Track): String {
            // The line the catalogue gave whole, with the page: the album, its kind and its year at once.
            uiState.subtitleOf[track.id]?.let { return it }
            // A streamed song carries no album of its own ("YouTube Music" is the source, not an album): the page looks it up.
            val looked = uiState.albumOf[track.id]
            // Still being looked for: nothing yet. Looked for and not found: the artist, as the library's rows have.
            val albumName = track.album.takeUnless { it.isBlank() || it == "YouTube Music" }
                ?: looked?.ifBlank { null } ?: return if (looked == null && !rankingWaitOver) "" else track.artist
            val key = albumName.lowercase(java.util.Locale.ROOT)
            val small = singlesByKey[key]
            val release = small ?: albumsByKey[key]
            val kind = when {
                small == null -> ""
                small.title.equals(track.title, ignoreCase = true) -> " - Single"
                else -> " - EP"
            }
            val year = release?.year?.takeIf { it > 0 } ?: track.year.takeIf { it > 0 }
            return albumName + kind + (year?.let { " · $it" } ?: "")
        }
        // The header on the first frame, the sections on the next ones, before any of them shows.
        // Held as State<Int> and read strictly inside LazyColumn so staging frames never recompose the outer page body.
        val rowsBuiltState = com.ikko.aura.ui.components.rememberRowsBuilt()
        val parentGlassSettle = com.ikko.aura.ui.components.backdrop.LocalGlassSettle.current
        val headerGlassSettle = remember { com.ikko.aura.ui.components.backdrop.GlassSettle() }
        // On the photo, the glass follows it as the page scrolls; over the page's colours alone there is nothing to follow, and it is held.
        val glassOnPhoto = photo != null
        // Freeze synchronously before draw on Frame 0 of Opening/Closing so ActionBar WispGlass buttons
        // never re-bake on the first close frame while waiting for a coroutine dispatch.
        val freezeNow = hero.window.moving || (parentGlassSettle?.isFrozen == true)
        androidx.compose.runtime.SideEffect {
            if (freezeNow && !headerGlassSettle.heroFrozen) headerGlassSettle.heroFrozen = true
        }
        androidx.compose.runtime.LaunchedEffect(listState, parentGlassSettle, glassOnPhoto, hero) {
            androidx.compose.runtime.snapshotFlow {
                hero.window.moving ||
                    (parentGlassSettle?.isFrozen == true) ||
                    (!glassOnPhoto && listState.firstVisibleItemIndex == 0 && listState.isScrollInProgress)
            }.collect { headerGlassSettle.heroFrozen = it }
        }
        val hasHeroPhoto = photo != null || headerLoading || photoPending
        val uHero = com.ikko.aura.ui.components.designUnit()
        val heroBoxHeight = statusBarTop + uHero * 540f
        val stretchScope = androidx.compose.runtime.rememberCoroutineScope()
        val pullAnim = remember { androidx.compose.animation.core.Animatable(0f) }
        // The photo goes on behind the buttons, and is gone by the first title under them.
        val heroPhotoHeight = heroBoxHeight + uHero * 300f
        val heroPhotoPx = with(density) { heroPhotoHeight.toPx() }
        val photoLayer = com.ikko.aura.ui.components.backdrop.backdrops.rememberLayerBackdrop()
        androidx.compose.runtime.SideEffect {
            // The photo's fade erases what is under it: in a layer of its own, it erases nothing of the glass's ground.
            photoLayer.graphicsLayer.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
        }
        // How far the list has gone, for the photo and for the glass that shows it.
        val headerPx = remember { androidx.compose.runtime.mutableIntStateOf(0) }
        val heroScroll: () -> Float = remember(listState, heroPhotoPx) {
            {
                val index = listState.firstVisibleItemIndex
                com.ikko.aura.ui.components.HeroPhotoBackdrop.goneBy(
                    index, if (index <= 1) listState.firstVisibleItemScrollOffset else 0, headerPx.intValue, heroPhotoPx,
                )
            }
        }
        val photoInView by remember(heroScroll, heroPhotoPx) { androidx.compose.runtime.derivedStateOf { heroScroll() < heroPhotoPx } }
        val heroPull: () -> Float = remember(listState, pullAnim) {
            { if (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) pullAnim.value.coerceAtLeast(0f) else 0f }
        }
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
        val stretchyNestedScroll = remember(listState, hasHeroPhoto, maxPullPx, maxBottomPullPx, maxFlingBumpPx, settleSpring) {
            object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
                override fun onPreScroll(
                    available: androidx.compose.ui.geometry.Offset,
                    source: androidx.compose.ui.input.nestedscroll.NestedScrollSource,
                ): androidx.compose.ui.geometry.Offset {
                    if (!hasHeroPhoto) return androidx.compose.ui.geometry.Offset.Zero
                    val cur = pullAnim.value
                    // Pulling down at the top: drive elastic Apple Music zoom 1:1.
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
                    // Pulling up at the bottom: elastic rubber-band lift.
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
                    // Returning from top stretch toward 0 before scrolling list.
                    if (available.y < 0f && cur > 0f) {
                        val next = (cur + available.y).coerceAtLeast(0f)
                        val consumedY = next - cur
                        stretchScope.launch { pullAnim.snapTo(next) }
                        return androidx.compose.ui.geometry.Offset(0f, consumedY)
                    }
                    // Returning from bottom stretch toward 0 before scrolling list.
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
                    if (!hasHeroPhoto) return androidx.compose.ui.geometry.Offset.Zero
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
                    if (!hasHeroPhoto) return androidx.compose.ui.unit.Velocity.Zero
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

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (hasHeroPhoto) Modifier.nestedScroll(stretchyNestedScroll)
                    else Modifier,
                )
                .heroRipple(pageKey = rippleKey)
                .heroPageOut(),
        ) {
            val barRest = remember(hero) { com.ikko.aura.ui.components.backdrop.GlassRest { hero.phase != com.ikko.aura.ui.components.HeroPhase.Idle } }
            val glassGround = theme?.let { com.ikko.aura.ui.components.rememberThemeBackdrop(it) }
                ?: com.ikko.aura.ui.components.LocalWispBackdrop.current ?: com.ikko.aura.ui.components.LocalAuraBackdrop.current
            // No photo at all: the glass of an even page, as an album's.
            val pageGlass = theme?.let { com.ikko.aura.ui.components.rememberPageGlass(it) } ?: glassGround
            val photoShown = androidx.compose.runtime.rememberUpdatedState(photo != null)
            val photoGlass = remember(glassGround, photoLayer, barRest, heroScroll, heroPull, heroPhotoPx) {
                com.ikko.aura.ui.components.HeroPhotoBackdrop(
                    ground = glassGround,
                    photo = photoLayer,
                    rest = barRest,
                    shown = { photoShown.value },
                    scroll = heroScroll,
                    pull = heroPull,
                )
            }
            // Apple Music Stretchy Header: at TopCenter behind LazyColumn, it goes up with the page 1:1 and never fades.
            // On pull-down, expands & zooms proportionally from TopCenter so the bottom edge
            // tracks the wordmark + content 1:1 without any distortion or top-edge cut.
            if (hasHeroPhoto) {
                var heroFadedIn by remember(uiState.name) { androidx.compose.runtime.mutableStateOf(!photoLate) }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(heroPhotoHeight)
                        .align(Alignment.TopCenter)
                        .onGloballyPositioned { photoGlass.place.update(it) }
                        .windowPicture()
                        // The photo with its fade is one picture already (photoLayer): neither its arrival nor its movement needs another layer its size.
                        .heroRise(0, onePicture = photo != null)
                        .graphicsLayer {
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
                            val pull = heroPull()
                            if (pull > 0f && size.height > 0f) {
                                val scale = com.ikko.aura.ui.components.HeroPhotoBackdrop.zoomOf(pull, size.height)
                                scaleX = scale
                                scaleY = scale
                                translationY = 0f
                                alpha = 1f
                            } else {
                                scaleX = 1f
                                scaleY = 1f
                                translationY = -heroScroll()
                                alpha = if (photoInView) 1f else 0f
                            }
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                        }
                        .drawWithContent {
                            if (photoInView) drawContent()
                        }
                        // What the glass of the buttons reads: the photo as it is here, before the page moves it.
                        .layerBackdrop(photoLayer, enabled = photo != null),
                ) {
                    if (photo == null || !heroFadedIn) {
                        LoadingBar(Modifier.fillMaxSize(), RoundedCornerShape(0.dp))
                    }
                    photo?.let { heroPhoto ->
                        val fade = remember { androidx.compose.animation.core.Animatable(if (photoLate) 0f else 1f) }
                        androidx.compose.runtime.LaunchedEffect(heroPhoto) {
                            if (photoLate) {
                                fade.comesIn(hero, androidx.compose.animation.core.tween(420, easing = androidx.compose.animation.core.FastOutSlowInEasing))
                                heroFadedIn = true
                            } else {
                                heroFadedIn = true
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = fade.value }
                                .drawWithContent {
                                    drawContent()
                                    // The photo melts into the page (see PhotoFoot).
                                    photoTheme?.photoFoot?.draw(this)
                                    com.ikko.aura.ui.components.PhotoFoot.finish(this)
                                },
                        ) {
                            com.ikko.aura.ui.components.AlbumArt(
                                uri = heroPhoto,
                                contentDescription = uiState.name,
                                shape = RoundedCornerShape(0.dp),
                                modifier = Modifier.fillMaxSize(),
                                targetSizeDp = ARTIST_PHOTO_DP,
                                cacheKey = heroPhoto.toString(),
                                deferUpgradeDuringOpen = true,
                            )
                        }
                    }
                }
            }

        // With a full-bleed Hero, this list's own edge gives at its foot only: the top is stretchyNestedScroll's, 1:1 with the photo. Said to
        // the list itself, never through LocalOverscrollFactory: that took the edges of the page's carousels away with it.
        LazyColumn(
            state = listState,
            modifier = Modifier
                // First of the element: elsewhere the list stays marked as moved for good once pulled, and every scroll pays for it.
                .graphicsLayer {
                    translationY = pullAnim.value
                    alpha = if (similarPlace.placed) 1f else 0f
                }
                .fillMaxSize(),
            contentPadding = PaddingValues(
                top = if (hasHeroPhoto) 0.dp else statusBarTop,
                bottom = LocalPlayerPillHeight.current + 12.dp,
            ),
            flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
            overscrollEffect = if (hasHeroPhoto) com.ikko.aura.ui.components.rememberGlideEdgeBelow(listState) else androidx.compose.foundation.rememberOverscrollEffect(),
        ) {
            val rowsBuilt = rowsBuiltState.value
            val sectionsReady = sectionsAfterOpen.intValue
            // Stagger each heavy LazyRow section by 1 staging frame (and only after the opening window has landed)
            // so Albums, Singles, Appears On, and Similar never compose during the photo expansion or all at once.
            val rankingCount = if (hasRanking) ranking.size else if (showRankingSkeleton) 5 else 0
            val showAlbums = !openingHold && sectionsReady >= 1 && rowsBuilt > rankingCount
            val showSingles = !openingHold && sectionsReady >= 2 && rowsBuilt > rankingCount + 1
            val showAppears = !openingHold && sectionsReady >= 3 && rowsBuilt > rankingCount + 2
            val showSimilar = !openingHold && sectionsReady >= 4 && rowsBuilt > rankingCount + 3
            item(key = "artist_header", contentType = "artist_header") {
                androidx.compose.runtime.CompositionLocalProvider(
                    com.ikko.aura.ui.components.backdrop.LocalGlassSettle provides headerGlassSettle,
                    com.ikko.aura.ui.components.LocalWispBackdrop provides (if (hasHeroPhoto) photoGlass else pageGlass),
                    com.ikko.aura.ui.components.backdrop.LocalGlassRest provides barRest,
                ) {
                val u = com.ikko.aura.ui.components.designUnit()
                val riseTitle = remember { hero.srcTitle == null }
                val wordmark = com.ikko.aura.data.rememberArtistWordmark(uiState.name, defer = openingHold)
                val titleInk = com.ikko.aura.ui.theme.vibrantTitle(AuraColors.TextPrimary).let { it.copy(alpha = it.alpha * 0.84f) }
                val sampleAlbum = uiState.albums.firstOrNull()?.title ?: uiState.singles.firstOrNull()?.title
                val artistGenre by remember(uiState.name, sampleAlbum) {
                    links.genre(uiState.name, sampleAlbum)
                }.collectOnceArrived(showsPlaceholders = true) { it != null }
                androidx.compose.runtime.LaunchedEffect(openingHold, uiState.albums, uiState.singles) {
                    if (!openingHold) links.noteYears(uiState.name, uiState.albums + uiState.singles)
                }
                // The line is written once, with the style: known, it is there as the page opens; asked for, the line waits for it only while
                // the page is opening, then does without it for this visit rather than come after the rest.
                val openedAt = remember(uiState.name) { System.nanoTime() }
                val lineOpen = remember(uiState.name) { androidx.compose.runtime.mutableStateOf(artistGenre != null) }
                val withoutGenre = remember(uiState.name) { androidx.compose.runtime.mutableStateOf(false) }
                androidx.compose.runtime.LaunchedEffect(uiState.name, headerLoading, artistGenre != null) {
                    if (lineOpen.value) return@LaunchedEffect
                    if (headerLoading) { if (artistGenre != null) lineOpen.value = true; return@LaunchedEffect }
                    if (artistGenre == null) {
                        val left = com.ikko.aura.data.PageFacts.PAGE_OPENING_MS - (System.nanoTime() - openedAt) / 1_000_000L
                        if (com.ikko.aura.net.NetGuard.isOnline() && left > 0L) kotlinx.coroutines.delay(left)
                        withoutGenre.value = true
                    }
                    lineOpen.value = true
                }
                // Under the name, the style alone.
                val metaLine = artistGenre?.takeIf { it.isNotBlank() && !withoutGenre.value }.orEmpty()

                Column(modifier = Modifier.fillMaxWidth().onSizeChanged { headerPx.intValue = it.height }) {
                    if (hasHeroPhoto) {
                        // Transparent Hero overlay slot matching the pinned background photo behind LazyColumn:
                        // holds the translucent wordmark + single-line meta anchored at the bottom.
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(heroBoxHeight)
                                // The name and the line under it, apart from each other, rise by themselves too: a layer of the whole head was
                                // composed again at every frame for them.
                                .heroRise(0, onePicture = true),
                        ) {

                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = u * 16f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(u * 10f),
                            ) {
                                val titleModifier = Modifier
                                    .then(if (riseTitle) Modifier.heroRise(0) else Modifier)
                                    .heroTarget(
                                        heroKey ?: "",
                                        text = com.ikko.aura.ui.components.HeroText(
                                            com.ikko.aura.reco.TrackCredits.shownArtist(uiState.name), androidx.compose.ui.geometry.Rect.Zero,
                                            androidx.compose.ui.text.TextStyle(
                                                fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = com.ikko.aura.ui.components.designSp(64f),
                                                lineHeight = com.ikko.aura.ui.components.designSp(72f),
                                                letterSpacing = com.ikko.aura.ui.components.designSp(64f * -0.02f),
                                            ),
                                            titleInk,
                                            maxLines = 2,
                                        ),
                                    )
                                if (wordmark != null) {
                                    val aspect = (wordmark.width.toFloat() / wordmark.height.coerceAtLeast(1).toFloat()).coerceIn(1.2f, 6.5f)
                                    val maxH = u * 116f
                                    val maxW = u * 700f
                                    val targetH = minOf(maxH, maxW / aspect).coerceAtLeast(u * 64f)
                                    val targetW = (targetH * aspect).coerceAtMost(maxW)
                                    androidx.compose.foundation.Image(
                                        bitmap = remember(wordmark) { wordmark.asImageBitmap() },
                                        contentDescription = uiState.name,
                                        contentScale = ContentScale.Fit,
                                        alignment = Alignment.Center,
                                        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
                                            titleInk,
                                            BlendMode.SrcIn,
                                        ),
                                        modifier = titleModifier.size(width = targetW, height = targetH),
                                    )
                                } else {
                                    Text(
                                        text = com.ikko.aura.reco.TrackCredits.shownArtist(uiState.name),
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = com.ikko.aura.ui.components.designSp(64f),
                                        lineHeight = com.ikko.aura.ui.components.designSp(72f),
                                        letterSpacing = com.ikko.aura.ui.components.designSp(64f * -0.02f),
                                        color = titleInk,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = titleModifier,
                                    )
                                }
                                if (headerLoading && !(lineOpen.value && metaLine.isNotEmpty())) {
                                    Box(Modifier.heroRise(0), contentAlignment = Alignment.Center) {
                                        Text("\u00A0", style = MaterialTheme.typography.bodyLarge, color = Color.Transparent, maxLines = 1)
                                        LoadingBar(Modifier.width(150.dp).height(14.dp))
                                    }
                                } else if (metaLine.isNotEmpty()) {
                                    Text(
                                        text = metaLine,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = com.ikko.aura.ui.components.designSp(31f),
                                        lineHeight = com.ikko.aura.ui.components.designSp(38f),
                                        color = com.ikko.aura.ui.theme.vibrantMeta(AuraColors.TextSecondary),
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.heroRise(0).arrivesAfterLoading(loadedAt, beganLoading).writtenOnce(lineOpen.value),
                                    )
                                }
                            }
                        }
                    } else {
                        // Fallback when an artist has no photo (e.g. local-only): still show cached wordmark if available
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 14.dp)
                                .heroRise(0),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(u * 10f),
                        ) {
                            if (wordmark != null) {
                                val aspect = (wordmark.width.toFloat() / wordmark.height.coerceAtLeast(1).toFloat()).coerceIn(1.2f, 6.5f)
                                val maxH = u * 116f
                                val maxW = u * 700f
                                val targetH = minOf(maxH, maxW / aspect).coerceAtLeast(u * 64f)
                                val targetW = (targetH * aspect).coerceAtMost(maxW)
                                androidx.compose.foundation.Image(
                                    bitmap = remember(wordmark) { wordmark.asImageBitmap() },
                                    contentDescription = uiState.name,
                                    contentScale = ContentScale.Fit,
                                    alignment = Alignment.Center,
                                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
                                        titleInk,
                                        BlendMode.SrcIn,
                                    ),
                                    modifier = Modifier.size(width = targetW, height = targetH),
                                )
                            } else {
                                Text(
                                    text = com.ikko.aura.reco.TrackCredits.shownArtist(uiState.name),
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = com.ikko.aura.ui.components.designSp(62f),
                                    lineHeight = com.ikko.aura.ui.components.designSp(70f),
                                    letterSpacing = com.ikko.aura.ui.components.designSp(62f * -0.02f),
                                    color = titleInk,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (metaLine.isNotEmpty()) {
                                Text(
                                    text = metaLine,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = com.ikko.aura.ui.components.designSp(31f),
                                    lineHeight = com.ikko.aura.ui.components.designSp(38f),
                                    color = com.ikko.aura.ui.theme.vibrantMeta(AuraColors.TextSecondary),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.writtenOnce(lineOpen.value),
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = u * 10f, bottom = 14.dp)) {

                    // The real row of actions stands there while the page loads (the switch, the buttons): they are the same on every
                    // artist, so grey shapes in their place only had to be swapped for them a moment later.
                    run {
                        val toast = androidx.compose.ui.platform.LocalContext.current
                        com.ikko.aura.ui.components.ActionBar(
                            online = showOnline,
                            // The same artist, on the other side, in place: the page stays, its songs and its albums change.
                            onSource = { toOnline ->
                                if (!toOnline && !hasLocal) {
                                    com.ikko.aura.ui.components.Notice.say(tr("Absent de ta bibliothèque", "Not in your library"))
                                } else {
                                    userToggledSource = true
                                    showOnline = toOnline
                                }
                            },
                            localAvailable = hasLocal || !online,
                            onShuffle = { if (uiState.tracks.isNotEmpty()) playerViewModel.playShuffled(uiState.tracks, shortcut = com.ikko.aura.data.RecentShortcutKey.artist(uiState.name)) },
                            onPlay = { if (uiState.tracks.isNotEmpty()) playerViewModel.playQueue(uiState.tracks, 0, shortcut = com.ikko.aura.data.RecentShortcutKey.artist(uiState.name)) },
                            modifier = Modifier.glassRestAround(barRest, Modifier.heroRise(1)),
                            // Favorite star button + three dots (like / block artist).
                            add = {
                                val liked by links.likedKeys.collectAsStateWithLifecycle()
                                val key = remember(routeState.name) { com.ikko.aura.reco.ArtistNames.primaryKey(routeState.name) }
                                val isLiked = key in liked
                                val menuState = com.ikko.aura.ui.components.rememberGlassMenuState()
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(u * 18f),
                                ) {
                                    com.ikko.aura.ui.components.GlassCircle(
                                        onClick = { links.toggleLike(routeState.name) },
                                    ) {
                                        Icon(
                                            imageVector = if (isLiked) CupertinoIcons.StarFilled else CupertinoIcons.Star,
                                            contentDescription = if (isLiked) t("Retirer des favoris", "Remove from Favorites") else t("Ajouter aux favoris", "Add to Favorites"),
                                            tint = if (isLiked) rankAccent else com.ikko.aura.ui.theme.vibrantTitle(AuraColors.TextPrimary),
                                            modifier = Modifier.size(u * 48f),
                                        )
                                    }
                                    Box(Modifier.glassMenuAnchor(menuState)) {
                                        com.ikko.aura.ui.components.MoreButton(onClick = { menuState.open() })
                                        if (menuState.isOpen || menuState.visible) {
                                            val blocked by links.blockedKeys.collectAsStateWithLifecycle()
                                            com.ikko.aura.ui.components.DesignMenu(state = menuState, shade = 0.30f) {
                                                val go: (() -> Unit) -> () -> Unit = { action -> { menuState.close(); action() } }
                                                com.ikko.aura.ui.components.DesignMenuRow(
                                                    if (isLiked) t("Retirer des favoris", "Remove from Favorites") else t("Ajouter aux favoris", "Add to Favorites"),
                                                    go { links.toggleLike(routeState.name) },
                                                    icon = if (isLiked) CupertinoIcons.StarFilled else CupertinoIcons.Star,
                                                )
                                                val toDownload = ranking.filter { com.ikko.aura.source.ytm.YtmLibrary.isStreamed(it) && playerViewModel.downloadStates.value[it.id]?.onDevice != true }
                                                if (toDownload.isNotEmpty()) com.ikko.aura.ui.components.DesignMenuRow(
                                                    label = t("Télécharger ces titres", "Download These Songs"),
                                                    subtitle = formatTrackCount(toDownload.size, LocalIsEnglish.current),
                                                    onClick = { menuState.close(); playerViewModel.downloadBest(toDownload) },
                                                    icon = CupertinoIcons.ArrowDownCircle,
                                                )
                                                com.ikko.aura.ui.components.DesignMenuDivider()
                                                com.ikko.aura.ui.components.DesignMenuRow(
                                                    if (key in blocked) t("Débloquer cet artiste", "Unblock Artist") else t("Bloquer cet artiste", "Block Artist"),
                                                    go { links.toggleBlock(routeState.name) },
                                                    icon = CupertinoIcons.Close, danger = key !in blocked,
                                                )
                                            }
                                        }
                                    }
                                }
                            },
                        )
                    }
                    }
                }
                }
            }

            // While the page loads: the same section as grey shapes, in the places the real one will take.
            if (showRankingSkeleton && rowsBuilt > 0) {
                item(key = "artist_ranking_title_loading", contentType = "section_title") {
                    com.ikko.aura.ui.components.SectionTitle(
                        text = t("Classement des titres", "Top Songs"),
                        color = com.ikko.aura.ui.theme.vibrantTitle(AuraColors.TextPrimary),
                        arrow = AuraColors.TextSecondary,
                        first = true,
                        overList = true,
                        modifier = Modifier.fillMaxWidth().heroRise(2, rows = true),
                    )
                }
                val skeletonRows = if (openingHold) 2 else 5
                items(minOf(skeletonRows, rowsBuilt), key = { "ranking_skeleton_$it" }, contentType = { "track_skeleton" }) { index ->
                    // The row of the library's songs, as shapes: its cover and its two lines.
                    com.ikko.aura.ui.components.ImageRow(
                        lined = true,
                        modifier = Modifier.fillMaxWidth().then(sideIn).padding(horizontal = 16.dp).heroRise(index, rows = true),
                        image = { LoadingBar(Modifier.fillMaxSize(), com.ikko.aura.ui.theme.AuraShapes.AlbumCover) },
                        name = { LoadingBar(Modifier.width(170.dp).height(13.dp)) },
                        sub = { LoadingBar(Modifier.width(110.dp).height(11.dp)) },
                    )
                }
                item(key = "artist_ranking_gap_loading", contentType = "gap") { Spacer(Modifier.height(16.dp)) }
            }

            if (note != null && showOnline == online && !loading) {
                item(key = "artist_note", contentType = "note") {
                    Box(Modifier.fillMaxWidth().height(com.ikko.aura.ui.components.designUnit() * 260f)) { note() }
                }
            }

            if (hasRanking && rowsBuilt > 0) {
                item(key = "artist_ranking_title", contentType = "section_title") {
                    val tripKey = com.ikko.aura.navigation.settingsTripKey("ranking/${uiState.name}")
                    val titleAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                    com.ikko.aura.ui.components.SectionTitle(
                        text = t("Classement des titres", "Top Songs"),
                        color = com.ikko.aura.ui.theme.vibrantTitle(AuraColors.TextPrimary),
                        arrow = AuraColors.TextSecondary,
                        first = true,
                        overList = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heroAnchor(tripKey, titleAnchor)
                            .heroRise(2, rows = true).arrivesAfterLoading(loadedAt, beganLoading)
                            // The arrow opens the page of the whole ranking, as a row of the settings opens its page: a trip from the title.
                            .pressScale(pressedScale = 0.965f)
                            .clickable(interactionSource = null, indication = null) {
                                com.ikko.aura.ui.screens.settings.ArtistRanking.tracks = fullRanking
                                com.ikko.aura.ui.screens.settings.ArtistRanking.artist = uiState.name
                                com.ikko.aura.ui.screens.settings.ArtistRanking.subtitles = fullRanking.associate { it.id to rankingSubtitle(it) }
                                if (hero.begin(
                                        key = tripKey, uri = null, cacheKey = null, cover = titleAnchor, radiusPx = 0f,
                                        title = null, sub = null, drawCover = false,
                                    )
                                ) navController.navigate(AuraDestination.RankingPattern.route(uiState.name)) { launchSingleTop = true }
                            },
                    )
                }
                itemsIndexed(if (rowsBuilt < ranking.size) ranking.subList(0, rowsBuilt) else ranking, key = { _, it -> "ranking_${it.id}" }, contentType = { _, _ -> "track" }) { index, track ->
                    Box(
                        Modifier
                            .then(sideIn)
                            .heroRise(index, rows = true)
                            .then(if (beganLoading) Modifier.arrivesAfterLoading(loadedAt, beganLoading) else Modifier)
                            .then(if (rankingLate) Modifier.softArrival() else Modifier)
                            .padding(horizontal = 16.dp),
                    ) {
                    val made by remember(index) { androidx.compose.runtime.derivedStateOf { index < rankingMade.intValue } }
                    if (!made) {
                        com.ikko.aura.ui.components.ImageRow(
                            lined = true,
                            modifier = Modifier.fillMaxWidth(),
                            image = { LoadingBar(Modifier.fillMaxSize(), com.ikko.aura.ui.theme.AuraShapes.AlbumCover) },
                            name = { LoadingBar(Modifier.width(170.dp).height(13.dp)) },
                            sub = { LoadingBar(Modifier.width(110.dp).height(11.dp)) },
                        )
                        return@Box
                    }
                    val isPlayingTrack by remember(track.id) { androidx.compose.runtime.derivedStateOf { nowPlayingProvider().first == track.id } }
                    val isPlayingAudio by remember(track.id) {
                        androidx.compose.runtime.derivedStateOf {
                            val np = nowPlayingProvider()
                            np.first == track.id && np.second
                        }
                    }
                    // The very row of the library's songs; under the title, the album as the sources name it (a single says so) and its year.
                    // Before it, who else is on the song: its guests on the artist's own, its main artist on someone else's.
                    val credits = com.ikko.aura.ui.components.rememberCredits(track)
                    val base = remember(track.id, uiState.subtitleOf[track.id], uiState.albumOf[track.id]) { rankingSubtitle(track) }
                    val subtitle = remember(base, credits, uiState.name) { com.ikko.aura.ui.screens.settings.rankingLine(track, base, credits, uiState.name) }
                    val isFav by remember(track.id) { androidx.compose.runtime.derivedStateOf { track.id in likedProvider() } }
                    com.ikko.aura.ui.components.SwipeToQueueRow(onQueueNext = { playerViewModel.playNext(listOf(track)) }) {
                        com.ikko.aura.ui.screens.library.LibraryListRow(
                        coverUri = track.artworkUri, coverKey = track.albumId.toString(), coverDescription = track.album,
                        title = remember(track.title) { com.ikko.aura.reco.TrackCredits.cleanTitle(track.title) }, subtitle = subtitle,
                        trailingText = remember(track.durationMs) { com.ikko.aura.ui.components.songLength(track.durationMs) }, trackId = track.id, markSpace = rankingMarks,
                        playing = isPlayingTrack, isPlayingAudio = isPlayingAudio, accent = rankAccent, compact = false,
                        favorite = isFav, scaled = true,
                        onClick = { playerViewModel.playQueue(ranking, index, shortcut = com.ikko.aura.data.RecentShortcutKey.artist(uiState.name)) },
                        onLongClick = { menu.show(track) },
                    )
                    }
                    }
                }
                item(key = "artist_ranking_gap", contentType = "gap") { Spacer(Modifier.height(16.dp)) }
            }

            if (showAlbums && (uiState.albums.isNotEmpty() || loading)) {
                item(key = "artist_albums_title", contentType = "section_title") {
                    ReleasesTitle("Albums", "albums", uiState.albums, 3, !(hasRanking || showRankingSkeleton))
                }
                item(key = "artist_albums_row", contentType = "album_row") {
                    // From the player, the playing song's album is already there, with its own cover, for the copy to
                    // land on; the others are grey until the page has them.
                    val landingId = if (hero.fromPlayer) hero.coverAlbumId else null
                    LazyRow(
                        modifier = Modifier.then(sideIn).arrivesAfterLoading(loadedAt, beganLoading),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
                    ) {
                        if (loading) {
                            items(4, key = { "loading$it" }, contentType = { "album_card_loading" }) { index ->
                                if (index == 0 && landingId != null) {
                                    ArtistAlbumCard(
                                        album = Album(
                                            id = landingId, title = hero.coverAlbumTitle.orEmpty(), artist = uiState.name,
                                            artistId = 0L, artworkUri = hero.uri, trackCount = 0, year = 0,
                                        ),
                                        index = index,
                                        artistHeroKey = heroKey,
                                        navController = navController,
                                        onLongClick = {},
                                        interactive = false,
                                    )
                                } else {
                                    Column(Modifier.width(140.dp).heroRise(1 + index, rows = true)) {
                                        LoadingBar(Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(8.dp))
                                        Box(Modifier.padding(top = 8.dp), contentAlignment = Alignment.CenterStart) {
                                            Text("\u00A0", style = com.ikko.aura.ui.components.rowNameText(), color = androidx.compose.ui.graphics.Color.Transparent, maxLines = 1)
                                            LoadingBar(Modifier.width(96.dp).height(13.dp))
                                        }
                                    }
                                }
                            }
                        }
                        if (!loading) itemsIndexed(uiState.albums, key = { _, it -> it.id }, contentType = { _, _ -> "album_card" }) { index, album ->
                            ArtistAlbumCard(
                                album = album,
                                index = index,
                                artistHeroKey = heroKey,
                                navController = navController,
                                onLongClick = {
                                    val ref = album.remoteId
                                    menu.show(
                                        if (ref != null) com.ikko.aura.ui.components.LibraryContextTarget.RemoteAlbumTarget(ref, album.title, album.artist, album.artworkUri?.toString())
                                        else com.ikko.aura.ui.components.LibraryContextTarget.AlbumTarget(album, links.tracksOfAlbum(album.id)),
                                    )
                                },
                                arrival = Modifier.arrivesAfterLoading(loadedAt, beganLoading),
                            )
                        }
                    }
                }
                item(key = "artist_albums_gap", contentType = "gap") { Spacer(Modifier.height(16.dp)) }
            }

            if (showSingles && uiState.singles.isNotEmpty() && !loading) {
                item(key = "artist_singles_title", contentType = "section_title") {
                    ReleasesTitle(t("Singles & EP", "Singles & EPs"), "singles", uiState.singles, 5, !(hasRanking || showRankingSkeleton) && !hasAlbumsSection)
                }
                item(key = "artist_singles_row", contentType = "album_row") {
                    LazyRow(
                        modifier = Modifier.then(sideIn).arrivesAfterLoading(loadedAt, beganLoading),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
                    ) {
                        itemsIndexed(uiState.singles, key = { _, it -> "single${it.id}" }, contentType = { _, _ -> "album_card" }) { index, album ->
                            ArtistAlbumCard(
                                album = album,
                                index = index,
                                artistHeroKey = heroKey,
                                navController = navController,
                                onLongClick = {
                                    val ref = album.remoteId
                                    menu.show(
                                        if (ref != null) com.ikko.aura.ui.components.LibraryContextTarget.RemoteAlbumTarget(ref, album.title, album.artist, album.artworkUri?.toString())
                                        else com.ikko.aura.ui.components.LibraryContextTarget.AlbumTarget(album, links.tracksOfAlbum(album.id)),
                                    )
                                },
                            )
                        }
                    }
                }
                item(key = "artist_singles_gap", contentType = "gap") { Spacer(Modifier.height(16.dp)) }
            }

            // « Apparaît sur »: other artists' albums the artist is credited on, and soundtracks; under each, its own artist.
            if (showAppears && hasAppearsSection) {
                item(key = "artist_appears_title", contentType = "section_title") {
                    Box(if (appearsLate) Modifier.softArrival() else Modifier) {
                        ReleasesTitle(t("Apparaît sur", "Appears On"), "appears", uiState.appearsOn, 5, !(hasRanking || showRankingSkeleton) && !hasAlbumsSection && !hasSinglesSection)
                    }
                }
                item(key = "artist_appears_row", contentType = "album_row") {
                    LazyRow(
                        modifier = Modifier.then(sideIn).then(if (appearsLate) Modifier.softArrival() else Modifier.arrivesAfterLoading(loadedAt, beganLoading)),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
                    ) {
                        itemsIndexed(uiState.appearsOn, key = { _, it -> "appears${it.id}" }, contentType = { _, _ -> "album_card" }) { index, album ->
                            ArtistAlbumCard(
                                album = album,
                                index = index,
                                artistHeroKey = heroKey,
                                navController = navController,
                                onLongClick = {
                                    val ref = album.remoteId
                                    menu.show(
                                        if (ref != null) com.ikko.aura.ui.components.LibraryContextTarget.RemoteAlbumTarget(ref, album.title, album.artist, album.artworkUri?.toString())
                                        else com.ikko.aura.ui.components.LibraryContextTarget.AlbumTarget(album, links.tracksOfAlbum(album.id)),
                                    )
                                },
                                subtitle = com.ikko.aura.reco.TrackCredits.shownArtist(album.artist),
                            )
                        }
                    }
                }
                item(key = "artist_appears_gap", contentType = "gap") { Spacer(Modifier.height(16.dp)) }
            }

            // Artists close to this one (an artist of a source only: a page of the library has nothing here).
            similarPlace.there = showSimilar && !loading && similar.isNotEmpty()
            if (showSimilar && !loading && similar.isNotEmpty()) {
                item(key = "artist_similar_title", contentType = "section_title") {
                    val tripKey = com.ikko.aura.navigation.settingsTripKey("similar/${uiState.name}")
                    val titleAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                    com.ikko.aura.ui.components.SectionTitle(
                        text = t("Artistes similaires", "Similar Artists"),
                        color = com.ikko.aura.ui.theme.vibrantTitle(AuraColors.TextPrimary),
                        arrow = AuraColors.TextSecondary,
                        first = !(hasRanking || showRankingSkeleton) && !hasAlbumsSection && !hasSinglesSection && !hasAppearsSection,
                        overList = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(sideIn)
                            .then(if (similarLate) Modifier.softArrival() else Modifier)
                            .heroAnchor(tripKey, titleAnchor)
                            .heroRise(6, rows = true)
                            .pressScale(pressedScale = 0.965f)
                            .clickable(interactionSource = null, indication = null) {
                                com.ikko.aura.ui.screens.settings.SimilarArtists.list = similar
                                if (hero.begin(
                                        key = tripKey, uri = null, cacheKey = null, cover = titleAnchor, radiusPx = 0f,
                                        title = null, sub = null, drawCover = false,
                                    )
                                ) navController.navigate(AuraDestination.SimilarPattern.route(uiState.name)) { launchSingleTop = true }
                            },
                    )
                }
                // The last of the page: see [SimilarPlace].
                item(key = SIMILAR_ROW, contentType = "similar_row") {
                    Row(
                        Modifier.fillMaxWidth().then(sideIn).then(if (similarLate) Modifier.softArrival() else Modifier).padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        similar.take(3).forEachIndexed { index, artist ->
                            val listed = rememberListedArtistPhoto(artist.name, artist.pictureUrl)
                            com.ikko.aura.ui.components.LearnsPageFacts(null, "", artist.name)
                            val tripKey = "artist:${artist.name}"
                            val coverAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                            val titleAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                            val tripDensity = androidx.compose.ui.platform.LocalDensity.current
                            val nameStyle = com.ikko.aura.ui.components.rowText(com.ikko.aura.ui.components.GridCellSize.name(3), com.ikko.aura.ui.components.GridCellSize.nameLine(3))
                            val nameInk = com.ikko.aura.ui.theme.vibrantTitle(AuraColors.TextPrimary)
                            Column(
                                Modifier
                                    .weight(1f)
                                    .pressBeforeWindow(tripKey, hero)
                                    .heroRipple(tripKey, pageKey = rippleKey)
                                    .warmsArtistPage(artist.name, listed)
                                    .heroRise(7 + index, rows = true)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(interactionSource = null, indication = null) {
                                        // An artist opens as every page does: the touched one goes, this page steps back, and it comes back by the standard.
                                        TouchedArtistPhotos.tell(artist.name, listed)
                                        similarPlace.keep()
                                        if (hero.begin(
                                                key = tripKey, uri = null, cacheKey = null, cover = coverAnchor,
                                                radiusPx = with(tripDensity) { 70.dp.toPx() },
                                                title = titleAnchor to com.ikko.aura.ui.components.HeroText(com.ikko.aura.reco.TrackCredits.shownArtist(artist.name), androidx.compose.ui.geometry.Rect.Zero, nameStyle, nameInk),
                                                sub = null, drawCover = false,
                                                window = WindowStart(
                                                    WindowKind.Round, with(tripDensity) { 140.dp.toPx().toInt() }, listed,
                                                    listed?.toString() ?: artist.name,
                                                ),
                                            )
                                        ) navController.navigate(AuraDestination.YtmArtistPattern.route(artist.name))
                                    },
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                AlbumArt(
                                    uri = listed, contentDescription = artist.name,
                                    shape = CircleShape, modifier = Modifier.fillMaxWidth().aspectRatio(1f).heroAnchor(tripKey, coverAnchor).windowElement(tripKey, coverAnchor, hero),
                                    targetSizeDp = 140.dp, cacheKey = listed?.toString() ?: artist.name,
                                )
                                Text(
                                    text = com.ikko.aura.reco.TrackCredits.shownArtist(artist.name),
                                    style = nameStyle,
                                    color = com.ikko.aura.ui.theme.vibrantTitle(AuraColors.TextPrimary).let { it.copy(alpha = it.alpha * 0.84f) },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 8.dp).heroAnchor(tripKey, titleAnchor, com.ikko.aura.ui.components.HeroState.ROLE_TITLE),
                                )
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
    }
}

/** A part of a page that is still being fetched: a soft grey shape that breathes without recomposing per frame. */
@Composable
private fun LoadingBar(modifier: Modifier, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(6.dp)) {
    val pulseState = androidx.compose.animation.core.rememberInfiniteTransition(label = "loading").animateFloat(
        initialValue = 0.07f,
        targetValue = 0.15f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "loading-pulse",
    )
    val shown = pulseState.heldOnTheWay()
    Box(
        modifier
            .clip(shape)
            .drawBehind { drawRect(androidx.compose.ui.graphics.Color.White.copy(alpha = shown())) },
    )
}

@Composable
internal fun ArtistAlbumCard(
    album: Album,
    index: Int,
    artistHeroKey: String?,
    navController: NavHostController,
    onLongClick: () -> Unit,
    /** False for the stand-in of an album the page has not received yet: it only receives the cover. */
    interactive: Boolean = true,
    arrival: Modifier = Modifier,
    /** The line under the title in place of the year (« Apparaît sur »: the album's own artist). */
    subtitle: String? = null,
) {
    val hero = com.ikko.aura.ui.components.LocalHero.current
    val heroKey = "album:${album.id}"
    val coverAnchor = androidx.compose.runtime.remember { com.ikko.aura.ui.components.HeroAnchor() }
    val titleAnchor = androidx.compose.runtime.remember { com.ikko.aura.ui.components.HeroAnchor() }
    val density = androidx.compose.ui.platform.LocalDensity.current
    // The sizes of Home's tiles (34 for the name, 30 under it): a card of 140 dp is narrower than a row, its name was nearly as large as its line.
    val titleStyle = com.ikko.aura.ui.components.rowText(com.ikko.aura.ui.components.GridCellSize.name(3), com.ikko.aura.ui.components.GridCellSize.nameLine(3))
    // The card the player's cover lands on when the artist was opened from the player.
    val landing = artistHeroKey != null && hero.fromPlayer && hero.landsOn(album.id, album.title)
    // And the cards beside it, then the rest, come in one after the other once it is there.
    val rise = if (!landing && artistHeroKey != null) {
        Modifier.heroRise(1 + index)
    } else Modifier
    val cardInk = com.ikko.aura.ui.theme.vibrantTitle(AuraColors.TextPrimary)
    Column(modifier = Modifier.width(140.dp).heroRipple(heroKey, pageKey = artistHeroKey).then(rise).then(arrival).warmsAlbumPage(album)) {
        SquircleCard(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .then(
                    if (landing) Modifier.heroTarget(artistHeroKey!!, radiusPx = with(density) { 8.dp.toPx() }) else Modifier,
                ),
            windowKey = heroKey,
            windowAnchor = coverAnchor,
            onClick = {
                if (interactive && hero.begin(
                    key = heroKey,
                    uri = album.artworkUri,
                    cacheKey = album.id.toString(),
                    cover = coverAnchor,
                    radiusPx = with(density) { 8.dp.toPx() },
                    title = titleAnchor to com.ikko.aura.ui.components.HeroText(com.ikko.aura.reco.TrackCredits.withoutPerformer(album.title), androidx.compose.ui.geometry.Rect.Zero, titleStyle, cardInk),
                    sub = null,
                    sizeDp = 140.dp,
                    anyOfKind = album.remoteId != null,
                    pageArtist = album.artist,
                    window = WindowStart(WindowKind.Cover, with(density) { 140.dp.toPx().toInt() }, album.artworkUri, album.id.toString()),
                )) navController.navigate(album.route())
            },
            onLongClick = onLongClick,
        ) {
            AlbumArt(uri = album.artworkUri, contentDescription = album.title, modifier = Modifier.fillMaxWidth().aspectRatio(1f), targetSizeDp = 140.dp, cacheKey = album.id.toString())
        }
        Text(
            text = com.ikko.aura.reco.TrackCredits.withoutPerformer(album.title),
            style = titleStyle,
            color = com.ikko.aura.ui.theme.vibrantTitle(AuraColors.TextPrimary),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(top = 8.dp)
                .heroAnchor(heroKey, titleAnchor, com.ikko.aura.ui.components.HeroState.ROLE_TITLE)
                // From the player, the song's title lands here as this card's caption.
                .then(
                    if (landing) {
                        Modifier.heroTarget(
                            artistHeroKey!!,
                            isSub = true,
                            text = com.ikko.aura.ui.components.HeroText(
                                com.ikko.aura.reco.TrackCredits.withoutPerformer(album.title), androidx.compose.ui.geometry.Rect.Zero, titleStyle, AuraColors.TextPrimary,
                            ),
                        )
                    } else Modifier,
                ),
        )
        // The year it came out (the albums are listed from the most recent to the oldest), or what the row says instead.
        val line = subtitle ?: album.year.takeIf { it > 0 }?.toString()
        if (line != null) {
            Text(
                text = line,
                style = com.ikko.aura.ui.components.rowText(com.ikko.aura.ui.components.GridCellSize.sub(3), com.ikko.aura.ui.components.GridCellSize.subLine(3)),
                color = com.ikko.aura.ui.theme.vibrantMeta(AuraColors.TextSecondary),
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

private const val SIMILAR_ROW = "artist_similar_row"

/**
 * Where the row of similar artists stood as one of them was touched. The albums and singles of the page go on coming in while the other artist is in
 * front, all above that row; the list, made again on the way back, only knows which number its first item had, and the picture landed where another
 * section now was. The row is put back where it was left, until the list is moved by hand or the page shows its other side.
 */
@androidx.compose.runtime.Stable
private class SimilarPlace(private val list: androidx.compose.foundation.lazy.LazyListState, private val kept: androidx.compose.runtime.MutableIntState) {
    /** The row is in the list, as its last item. */
    var there = false

    /** False for the first frames of a list made again, while it is not where it was left: not drawn, or another section showed for a frame or two. */
    var placed by androidx.compose.runtime.mutableStateOf(kept.intValue == NOWHERE)
        private set

    fun keep() { now()?.let { kept.intValue = it } }

    fun letGo() { kept.intValue = NOWHERE }

    private fun now(): Int? = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == SIMILAR_ROW }?.offset

    suspend fun hold() = kotlinx.coroutines.coroutineScope {
        launch {
            list.interactionSource.interactions.collect { if (it is androidx.compose.foundation.interaction.DragInteraction.Start) letGo() }
        }
        launch {
            repeat(PLACED_WITHIN) { androidx.compose.runtime.withFrameNanos { } }
            placed = true
        }
        var asked = false
        androidx.compose.runtime.snapshotFlow { list.layoutInfo.totalItemsCount to now() }.collect { (count, now) ->
            val at = kept.intValue
            if (at != NOWHERE && there && count > 0) {
                // Asked for once and still not there: the page is too short for it now, and it is as near as it gets.
                if (now == at || asked) placed = true
                if (now != at) {
                    asked = true
                    list.requestScrollToItem(count - 1, -at)
                }
            }
        }
    }

    companion object {
        const val NOWHERE = Int.MIN_VALUE
        const val PLACED_WITHIN = 8
    }
}

@Composable
private fun rememberSimilarPlace(list: androidx.compose.foundation.lazy.LazyListState, side: Boolean): SimilarPlace {
    // One for each side of the page (online, library): each has its own rows.
    val kept = androidx.compose.runtime.saveable.rememberSaveable(side) { androidx.compose.runtime.mutableIntStateOf(SimilarPlace.NOWHERE) }
    val place = remember(list, kept) { SimilarPlace(list, kept) }
    androidx.compose.runtime.LaunchedEffect(place) { place.hold() }
    return place
}
