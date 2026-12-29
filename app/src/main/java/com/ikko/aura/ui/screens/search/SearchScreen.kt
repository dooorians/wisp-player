package com.ikko.aura.ui.screens.search

import com.ikko.aura.ui.components.WindowKind
import com.ikko.aura.ui.components.WindowStart
import com.ikko.aura.ui.components.windowElement
import com.ikko.aura.ui.components.windowCaption
import com.ikko.aura.ui.components.windowCard
import com.ikko.aura.ui.components.pressBeforeWindow
import com.ikko.aura.ui.screens.album.warmsAlbumPage
import com.ikko.aura.ui.screens.album.warmsStreamedAlbum
import com.ikko.aura.ui.components.underPicture
import com.ikko.aura.ui.components.groundUnderPicture
import com.ikko.aura.ui.screens.artist.warmsArtistPage
import android.net.Uri
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.data.RecentSearchItem
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Artist
import com.ikko.aura.data.model.Track
import com.ikko.aura.data.rememberArtistImage
import com.ikko.aura.i18n.AppLocale
import com.ikko.aura.i18n.LocalIsEnglish
import com.ikko.aura.i18n.t
import com.ikko.aura.i18n.tr
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.navigation.streamedAlbumRoute
import com.ikko.aura.source.ytm.YtmAlbumRef
import com.ikko.aura.source.ytm.YtmLibrary
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.EctoMesh
import com.ikko.aura.ui.components.GlassSegmentedSwitch
import com.ikko.aura.ui.components.HeroAnchor
import com.ikko.aura.ui.components.HeroState
import com.ikko.aura.ui.components.HeroText
import com.ikko.aura.ui.components.LIST_ROW_PRESS_ALPHA
import com.ikko.aura.ui.components.LIST_ROW_PRESS_RADIUS
import com.ikko.aura.ui.components.LibraryContextTarget
import com.ikko.aura.ui.components.LocalAuraBackdrop
import com.ikko.aura.ui.components.LocalEctoPalette
import com.ikko.aura.ui.components.LocalHero
import com.ikko.aura.ui.components.LocalMeshBackdrop
import com.ikko.aura.ui.components.LocalWispBackdrop
import com.ikko.aura.ui.components.MediaContextHost
import com.ikko.aura.ui.components.PageHeader
import com.ikko.aura.ui.components.PlayingCoverVeil
import com.ikko.aura.ui.components.WispJelly
import com.ikko.aura.ui.components.backdrop.Backdrop
import com.ikko.aura.ui.components.backdrop.backdrops.layerBackdrop
import com.ikko.aura.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.heroAnchor
import com.ikko.aura.ui.components.listTopBlur
import com.ikko.aura.ui.components.pressScale
import com.ikko.aura.ui.components.rowHairline
import com.ikko.aura.ui.components.rememberPlayerAccent
import com.ikko.aura.ui.components.rememberPlayerAccentState
import com.ikko.aura.ui.components.wispGlass
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.AuraShapes
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.viewmodel.SearchFilter
import com.ikko.aura.viewmodel.SearchScope
import com.ikko.aura.viewmodel.SearchSource
import com.ikko.aura.viewmodel.SearchViewModel
import com.ikko.aura.viewmodel.rememberAlbumTracks
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
private val EaseIn = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

/**
 * The one clock of the search's own movement, in milliseconds since it opened (or since it started to close): every
 * element reads its place on it, with the delay and duration the board gives it, so that nothing is tuned by eye.
 */
private class SearchTimeline(
    private val clock: Animatable<Float, *>,
    val closing: Boolean,
    val returning: Boolean = false,
) {
    /** 0..1 over [dur] ms from [delay] ms, eased by [ease]. */
    fun t(delay: Float, dur: Float, ease: androidx.compose.animation.core.Easing = LinearEasing): Float =
        ease.transform(((clock.value - delay) / dur).coerceIn(0f, 1f))
}

@Immutable
private sealed interface SearchArtistCardItem {
    val key: String
    val name: String
    val subtitle: String

    @Immutable
    data class Local(val artist: Artist) : SearchArtistCardItem {
        override val key: String get() = "artist_${artist.id}"
        override val name: String get() = artist.name
        override val subtitle: String get() = tr("Bibliothèque", "Library")
    }

    @Immutable
    data class Remote(val sourceId: String, override val name: String, /** Close to the artist searched, not named by the search. */ val close: Boolean = false) : SearchArtistCardItem {
        override val key: String get() = "rs_artist_${sourceId}_$name"
        override val subtitle: String get() = if (close) tr("Similaire", "Similar") else tr("En ligne", "Online")
    }
}

@Immutable
private sealed interface SearchReleaseCardItem {
    val key: String
    val title: String
    val artist: String
    val coverUri: Uri?
    val cacheKey: String

    @Immutable
    data class Local(val album: Album) : SearchReleaseCardItem {
        override val key: String get() = "album_${album.id}"
        override val title: String get() = album.title
        override val artist: String get() = album.artist
        override val coverUri: Uri? get() = album.artworkUri
        override val cacheKey: String get() = album.id.toString()
    }

    @Immutable
    data class Remote(val album: YtmAlbumRef) : SearchReleaseCardItem {
        override val key: String get() = "rs_album_${album.id}"
        override val title: String get() = album.title
        override val artist: String get() = album.artist
        override val coverUri: Uri? get() = album.thumbnailUrl?.let(Uri::parse)
        override val cacheKey: String get() = "ytmalbum:${album.id}"
    }
}

@Composable
fun SearchPanel(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    onDismiss: () -> Unit,
    onOpenPage: () -> Unit = onDismiss,
    modifier: Modifier = Modifier,
    /** Whether the search is on its way out: the board's close is not the open played backwards. */
    closing: Boolean = false,
    /** True while a page opened from Search (or the full-screen player) sits on top of Search. */
    covered: Boolean = false,
    /** How far the field has travelled, 0..1 (440 ms out, 380 back, on the board's curve). */
    progressProvider: () -> Float = { 1f },
    /** Shared jelly state from CommonHeader so the bar's elastic rebound continues unbroken into SearchField. */
    searchBarJelly: WispJelly? = null,
    /** Home/Library live backdrop (mesh + scrolled content) so SearchField's glass dissolves seamlessly to/from whatever sits behind the bar. */
    homeBackdrop: Backdrop? = null,
    /** The picture in Home's bar (see SearchField). */
    profileUri: String? = null,
    searchViewModel: SearchViewModel = hiltViewModel(),
) {
    val uiState by searchViewModel.uiState.collectAsStateWithLifecycle()
    val unifiedRemote by searchViewModel.unifiedRemoteState.collectAsStateWithLifecycle()
    val unifiedHasMore by searchViewModel.unifiedHasMore.collectAsStateWithLifecycle()
    val unifiedLoadingMore by searchViewModel.unifiedLoadingMore.collectAsStateWithLifecycle()
    val sources by searchViewModel.sources.collectAsStateWithLifecycle()
    val recents by searchViewModel.recents.collectAsStateWithLifecycle()

    val nowPlayingState = remember(playerViewModel) {
        playerViewModel.uiState.map { it.currentTrack?.id to it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = playerViewModel.uiState.value.let { it.currentTrack?.id to it.isPlaying },
    )
    val nowPlayingProvider: () -> Pair<String?, Boolean> = remember(nowPlayingState) { { nowPlayingState.value } }

    var query by rememberSaveable { mutableStateOf("") }
    var scope by rememberSaveable { mutableStateOf(SearchScope.ALL) }
    LaunchedEffect(Unit) { searchViewModel.setFilter(SearchFilter.ALL) }

    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var autoFocused by remember { mutableStateOf(false) }
    LaunchedEffect(closing, covered) {
        if (closing || covered) {
            focusManager.clearFocus()
        } else if (!autoFocused) {
            autoFocused = true
            focusRequester.requestFocus()
        }
    }

    val u = designUnit()
    val density = LocalDensity.current
    val hero = LocalHero.current
    val accent = rememberPlayerAccentState()
    val isEnglish = LocalIsEnglish.current

    val clock = remember { Animatable(0f) }
    var returningFromPage by remember { mutableStateOf(false) }
    var wasCovered by remember { mutableStateOf(false) }
    LaunchedEffect(closing, covered) {
        if (closing) {
            returningFromPage = false
            searchViewModel.clearQuery()
            clock.snapTo(0f)
            clock.animateTo(180f, tween(180, easing = LinearEasing))
        } else if (covered) {
            wasCovered = true
        } else if (wasCovered && hero.windowed) {
            // Back through a window: the search is behind it, as it was left.
            wasCovered = false
        } else if (wasCovered) {
            // Returning to Search from an opened page: replay a Hero-style staggered settle on every item
            // while SearchOverlay's background holds solid underneath (zero flicker).
            wasCovered = false
            returningFromPage = true
            clock.snapTo(0f)
            clock.animateTo(400f, tween(400, easing = LinearEasing))
        } else {
            returningFromPage = false
            clock.snapTo(0f)
            clock.animateTo(430f, tween(430, easing = LinearEasing))
        }
    }
    val timeline = remember(closing, returningFromPage) { SearchTimeline(clock, closing, returningFromPage) }

    val showLocal = scope != SearchScope.ONLINE
    val showOnline = scope != SearchScope.LOCAL

    val recentScope = androidx.compose.runtime.rememberCoroutineScope()
    val openItem: (RecentSearchItem) -> Unit = remember(searchViewModel, onOpenPage, recentScope) {
        { item ->
            onOpenPage()
            // Defer bumping the tapped item to the top until SearchOverlay has faded out (~255ms)
            // so the recents list stays calm during the opening animation and is already reordered on Back.
            recentScope.launch {
                kotlinx.coroutines.delay(if (hero.windowed) 1200L else 280L)
                searchViewModel.rememberRecent(item)
            }
        }
    }

    // A song plays from here as it does from any other list: the page stays, and the row says that it is playing.
    val playSong: (List<com.ikko.aura.data.model.Track>, Int) -> Unit = remember(playerViewModel, focusManager) {
        { tracks, index ->
            focusManager.clearFocus()
            playerViewModel.playQueue(tracks, index, shortcut = com.ikko.aura.data.RecentShortcutKey.ALBUM_OF_START)
        }
    }
    // A recent song touched again goes back to the head of the recents once the search is left: at once, it left from under the finger.
    val toBump = remember { mutableListOf<RecentSearchItem>() }
    val bumpOnLeaving: (RecentSearchItem) -> Unit = remember { { item -> toBump.remove(item); toBump.add(item) } }
    androidx.compose.runtime.DisposableEffect(closing, covered) {
        val left = closing || covered
        if (left && toBump.isNotEmpty()) {
            val items = toBump.toList()
            toBump.clear()
            recentScope.launch {
                kotlinx.coroutines.delay(280L)
                items.forEach(searchViewModel::rememberRecent)
            }
        }
        onDispose { }
    }

    val titleHeroStyle = com.ikko.aura.ui.components.rowNameText()
    val subHeroStyle = com.ikko.aura.ui.components.rowSubText()
    val albumCornerPx = with(density) { (u * 24f).toPx() }
    val rowArtistCornerPx = with(density) { (u * com.ikko.aura.ui.components.ImageRowSize.IMAGE / 2f).toPx() }
    val carouselArtistCornerPx = with(density) { (u * 118f).toPx() }

    val rowCoverPx = with(density) { (u * com.ikko.aura.ui.components.ImageRowSize.IMAGE).toPx().toInt() }
    fun rowWindow(uri: Uri?, cacheKey: String, row: HeroAnchor) = WindowStart(
        WindowKind.Card, rowCoverPx, uri, cacheKey, card = row, cardCornerPx = with(density) { LIST_ROW_PRESS_RADIUS.toPx() },
    )
    fun roundWindow(photo: Uri?, sizePx: Int) = WindowStart(WindowKind.Round, sizePx, photo, photo?.toString())
    val cardCoverPx = with(density) { (u * 356f).toPx().toInt() }
    val avatarPx = with(density) { (u * 236f).toPx().toInt() }

    fun openHeroDestination(
        item: RecentSearchItem,
        heroKey: String,
        coverUri: Uri?,
        cacheKey: String?,
        coverAnchor: HeroAnchor,
        titleAnchor: HeroAnchor = coverAnchor,
        radiusPx: Float,
        title: String,
        subtitle: String?,
        anyOfKind: Boolean,
        route: String,
        window: WindowStart?,
    ) {
        if (!hero.begin(
                key = heroKey,
                uri = coverUri,
                cacheKey = cacheKey,
                cover = coverAnchor,
                radiusPx = radiusPx,
                title = titleAnchor to HeroText(title, Rect.Zero, titleHeroStyle, Color.White),
                sub = subtitle?.takeIf { it.isNotBlank() }?.let {
                    titleAnchor to HeroText(it, Rect.Zero, subHeroStyle, Color(0xFF8B8B95))
                },
                drawCover = false,
                anyOfKind = anyOfKind,
                window = window,
                pageArtist = (item as? RecentSearchItem.LocalAlbum)?.artist ?: (item as? RecentSearchItem.RemoteAlbum)?.artist,
            )
        ) return
        openItem(item)
        navController.navigate(route)
    }

    val tracksOf = rememberAlbumTracks()

    // Smooth content transition when switching Local / En ligne / Tout without interrupting ScopeSwitch's lens.
    var prevScope by remember { mutableStateOf(scope) }
    val scopeReveal = remember { Animatable(1f) }
    LaunchedEffect(scope) {
        if (scope != prevScope) {
            prevScope = scope
            scopeReveal.snapTo(0f)
            scopeReveal.animateTo(1f, spring(dampingRatio = 0.84f, stiffness = 380f))
        }
    }
    val scopeSlideMod = Modifier.graphicsLayer {
        val p = scopeReveal.value
        if (p < 0.999f) {
            alpha = p
            translationY = (1f - p) * 16.dp.toPx()
        }
    }

    MediaContextHost(navController = navController, playerViewModel = playerViewModel) { menu ->
        // Record the fading Search layer (EctoMesh + results, with alpha = progressProvider()) on top of Home/Library's
        // live backdrop (meshSnapshot + scrolled cards): on open the card behind the bar dissolves smoothly into Search,
        // and on close the exact element behind the bar re-emerges inside the glass in real time before CommonHeader takes over.
        val baseBackdrop = homeBackdrop ?: com.ikko.aura.ui.components.LocalMeshBackdrop.current
        val overlayBackdrop = rememberLayerBackdrop()
        val meshBackdrop = com.ikko.aura.ui.components.LocalMeshBackdrop.current
        val fieldBackdrop = if (baseBackdrop != null) {
            com.ikko.aura.ui.components.backdrop.backdrops.rememberCombinedBackdrop(baseBackdrop, overlayBackdrop)
        } else {
            overlayBackdrop
        }
        val listTop = u * (PageHeader.BAR_TOP + PageHeader.BAR_HEIGHT + 24f)
        val scopeSwitch: @Composable () -> Unit = {
            ScopeSwitch(
                scope = scope,
                onScope = { scope = it },
                backdrop = meshBackdrop ?: overlayBackdrop,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = u * 40f)
                    .padding(bottom = u * 24f)
                    .settle(timeline, 0),
            )
        }

        Box(modifier = modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .layerBackdrop(overlayBackdrop)
                    .graphicsLayer {
                        val p = progressProvider().coerceIn(0f, 1f)
                        // Exit-before-enter: clears briskly during the first ~95ms of close (matching Hero's exit)
                        // before Home/Library settles back in, eliminating muddy cross-dissolve overlap.
                        alpha = if (closing) {
                            ((p - 0.35f) / 0.65f).coerceIn(0f, 1f)
                        } else {
                            (p / 0.65f).coerceIn(0f, 1f)
                        }
                    },
            ) {
                val searchPalette = LocalEctoPalette.current
                Box(Modifier.fillMaxSize().background(searchPalette.ground)) {
                    EctoMesh(searchPalette, drifting = false, fadeMs = if (hero.window.snapsBackground) 0 else com.ikko.aura.ui.components.MeshFade.TRACK)
                }

                val localHas = showLocal && uiState.hasResults
                val onlineHas = showOnline && unifiedRemote.hasContent
                val queryIsBlank by remember { derivedStateOf { query.isBlank() } }
                val searchState = when {
                    queryIsBlank -> SearchContent.PROMPT
                    !localHas && !onlineHas -> SearchContent.NO_RESULTS
                    else -> SearchContent.RESULTS
                }

                AnimatedContent(
                    targetState = searchState,
                    transitionSpec = {
                        fadeIn(tween(220, delayMillis = 55, easing = EaseIn)) togetherWith
                            fadeOut(tween(120, easing = EaseIn))
                    },
                    label = "search-state",
                    modifier = Modifier.fillMaxSize().imePadding(),
                ) { state ->
                    when (state) {
                        SearchContent.PROMPT -> if (recents.isEmpty()) {
                            Column(Modifier.fillMaxSize().padding(top = listTop)) {
                                scopeSwitch()
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(horizontal = u * 40f).settle(timeline, 2),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Icon(
                                        CupertinoIcons.Search, null,
                                        modifier = Modifier.size(u * 120f).padding(bottom = u * 32f),
                                        tint = AuraColors.TextSecondary,
                                    )
                                    Text(
                                        text = t("Qu'est-ce qu'on écoute ?", "What do you want to listen to?"),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = AuraColors.TextPrimary,
                                    )
                                }
                            }
                        } else {
                            val recentsListState = rememberLazyListState()
                            LazyColumn(
                                state = recentsListState,
                                modifier = Modifier.fillMaxSize().listTopBlur(recentsListState),
                                contentPadding = PaddingValues(top = listTop, bottom = LocalPlayerPillHeight.current + u * 40f),
                                flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
                            ) {
                                item(key = "recents_scope", contentType = "scope") { scopeSwitch() }
                                item(key = "recents_header", contentType = "recents_header") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = u * 40f)
                                            .padding(top = u * 12f, bottom = u * 18f)
                                            .settle(timeline, 2),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = t("Recherches récentes", "Recent Searches"),
                                            color = Color.White.copy(alpha = 0.90f),
                                            fontFamily = AuraFontFamily,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = designSp(42f),
                                            lineHeight = designSp(50f),
                                        )
                                        ClearRecentsText { searchViewModel.clearRecents() }
                                    }
                                }
                                itemsIndexed(
                                    items = recents,
                                    key = { idx, item -> "recent_${item.dedupKey}_$idx" },
                                    contentType = { _, item -> item::class.simpleName },
                                ) { idx, recent ->
                                    val settleMod = Modifier.settle(timeline, 3 + idx.coerceAtMost(8))
                                    val chevron: @Composable () -> Unit = {
                                        Icon(CupertinoIcons.ChevronRight, null, tint = Color.White.copy(alpha = 0.52f), modifier = Modifier.size(u * 40f))
                                    }
                                    when (recent) {
                                        is RecentSearchItem.LocalArtist -> {
                                            val heroKey = "artist:${recent.artistId}"
                                            val coverAnchor = remember(heroKey) { HeroAnchor() }
                                            val titleAnchor = remember(heroKey) { HeroAnchor() }
                                            val photo = rememberArtistImage(recent.name)
                                            SearchRow(
                                                modifier = settleMod.warmsArtistPage(recent.name),
                                                title = com.ikko.aura.reco.TrackCredits.shownArtist(recent.name),
                                                subtitle = t("Artiste · Dans ta bibliothèque", "Artist · In Your Library"),
                                                query = "",
                                                accent = accent,
                                                windowKey = heroKey,
                                                coverModifier = Modifier.heroAnchor(heroKey, coverAnchor).windowElement(heroKey, coverAnchor, hero),
                                                titleModifier = Modifier.heroAnchor(heroKey, titleAnchor, HeroState.ROLE_TITLE),
                                                cover = { InitialCover(recent.name, sizeDp = u * com.ikko.aura.ui.components.ImageRowSize.IMAGE) },
                                                trailing = chevron,
                                                onClick = {
                                                    openHeroDestination(
                                                        item = recent,
                                                        heroKey = heroKey,
                                                        coverUri = null,
                                                        cacheKey = null,
                                                        coverAnchor = coverAnchor,
                                                        titleAnchor = titleAnchor,
                                                        radiusPx = rowArtistCornerPx,
                                                        title = com.ikko.aura.reco.TrackCredits.shownArtist(recent.name),
                                                        subtitle = null,
                                                        anyOfKind = false,
                                                        route = AuraDestination.ArtistPattern.route(recent.artistId.toString()),
                                                        window = roundWindow(photo, rowCoverPx),
                                                    )
                                                },
                                            )
                                        }
                                        is RecentSearchItem.RemoteArtist -> {
                                            val heroKey = "artist:${recent.name}"
                                            val coverAnchor = remember(heroKey) { HeroAnchor() }
                                            val titleAnchor = remember(heroKey) { HeroAnchor() }
                                            val photo = rememberArtistImage(recent.name)
                                            SearchRow(
                                                modifier = settleMod.warmsArtistPage(recent.name),
                                                title = com.ikko.aura.reco.TrackCredits.shownArtist(recent.name),
                                                subtitle = t("Artiste · En ligne", "Artist · Online"),
                                                query = "",
                                                accent = accent,
                                                windowKey = heroKey,
                                                coverModifier = Modifier.heroAnchor(heroKey, coverAnchor).windowElement(heroKey, coverAnchor, hero),
                                                titleModifier = Modifier.heroAnchor(heroKey, titleAnchor, HeroState.ROLE_TITLE),
                                                cover = { InitialCover(recent.name, sizeDp = u * com.ikko.aura.ui.components.ImageRowSize.IMAGE) },
                                                trailing = chevron,
                                                onClick = {
                                                    openHeroDestination(
                                                        item = recent,
                                                        heroKey = heroKey,
                                                        coverUri = null,
                                                        cacheKey = null,
                                                        coverAnchor = coverAnchor,
                                                        titleAnchor = titleAnchor,
                                                        radiusPx = rowArtistCornerPx,
                                                        title = com.ikko.aura.reco.TrackCredits.shownArtist(recent.name),
                                                        subtitle = null,
                                                        anyOfKind = true,
                                                        route = AuraDestination.RemoteArtistPattern.route(recent.sourceId, recent.name),
                                                        window = roundWindow(photo, rowCoverPx),
                                                    )
                                                },
                                            )
                                        }
                                        is RecentSearchItem.LocalAlbum -> {
                                            val heroKey = "album:${recent.albumId}"
                                            val coverAnchor = remember(heroKey) { HeroAnchor() }
                                            val titleAnchor = remember(heroKey) { HeroAnchor() }
                                            val rowAnchor = remember(heroKey) { HeroAnchor() }
                                            val coverUri = remember(recent.artworkUri) { recent.artworkUri?.let(Uri::parse) }
                                            SearchRow(
                                                modifier = settleMod,
                                                title = com.ikko.aura.reco.TrackCredits.withoutPerformer(recent.title),
                                                subtitle = if (recent.artist.isNotBlank()) "Album · ${com.ikko.aura.reco.TrackCredits.shownArtist(recent.artist)}" else "Album",
                                                query = "",
                                                accent = accent,
                                                windowKey = heroKey,
                                                rowAnchor = rowAnchor,
                                                coverModifier = Modifier.heroAnchor(heroKey, coverAnchor).windowElement(heroKey, coverAnchor, hero),
                                                titleModifier = Modifier.heroAnchor(heroKey, titleAnchor, HeroState.ROLE_TITLE),
                                                cover = { RowCover(coverUri, recent.albumId.toString()) },
                                                trailing = chevron,
                                                onClick = {
                                                    openHeroDestination(
                                                        item = recent,
                                                        heroKey = heroKey,
                                                        coverUri = coverUri,
                                                        cacheKey = recent.albumId.toString(),
                                                        coverAnchor = coverAnchor,
                                                        titleAnchor = titleAnchor,
                                                        radiusPx = albumCornerPx,
                                                        title = com.ikko.aura.reco.TrackCredits.withoutPerformer(recent.title),
                                                        subtitle = com.ikko.aura.reco.TrackCredits.shownArtist(recent.artist),
                                                        anyOfKind = searchViewModel.resolveLocalAlbum(recent.albumId)?.remoteId != null,
                                                        route = searchViewModel.resolveLocalAlbum(recent.albumId)?.remoteId?.let { streamedAlbumRoute(it, online = false) }
                                                            ?: AuraDestination.AlbumPattern.route(recent.albumId.toString()),
                                                        window = rowWindow(coverUri, recent.albumId.toString(), rowAnchor),
                                                    )
                                                },
                                                onLongClick = {
                                                    searchViewModel.resolveLocalAlbum(recent.albumId)?.let { album ->
                                                        menu.show(LibraryContextTarget.AlbumTarget(album, tracksOf(album.id)))
                                                    }
                                                },
                                            )
                                        }
                                        is RecentSearchItem.RemoteAlbum -> {
                                            val heroKey = "album:${recent.remoteId}"
                                            com.ikko.aura.ui.components.LearnsPageFacts(recent.remoteId, recent.title, recent.artist)
                                            val coverAnchor = remember(heroKey) { HeroAnchor() }
                                            val titleAnchor = remember(heroKey) { HeroAnchor() }
                                            val rowAnchor = remember(heroKey) { HeroAnchor() }
                                            val coverUri = remember(recent.thumbnailUrl) { recent.thumbnailUrl?.let(Uri::parse) }
                                            SearchRow(
                                                modifier = settleMod.warmsStreamedAlbum(recent.remoteId, recent.title, recent.artist),
                                                title = com.ikko.aura.reco.TrackCredits.withoutPerformer(recent.title),
                                                subtitle = if (recent.artist.isNotBlank()) "Album · ${com.ikko.aura.reco.TrackCredits.shownArtist(recent.artist)}" else t("Album · En ligne", "Album · Online"),
                                                query = "",
                                                accent = accent,
                                                windowKey = heroKey,
                                                rowAnchor = rowAnchor,
                                                coverModifier = Modifier.heroAnchor(heroKey, coverAnchor).windowElement(heroKey, coverAnchor, hero),
                                                titleModifier = Modifier.heroAnchor(heroKey, titleAnchor, HeroState.ROLE_TITLE),
                                                cover = { RowCover(coverUri, "ytmalbum:${recent.remoteId}") },
                                                trailing = chevron,
                                                onClick = {
                                                    openHeroDestination(
                                                        item = recent,
                                                        heroKey = heroKey,
                                                        coverUri = coverUri,
                                                        cacheKey = "ytmalbum:${recent.remoteId}",
                                                        coverAnchor = coverAnchor,
                                                        titleAnchor = titleAnchor,
                                                        radiusPx = albumCornerPx,
                                                        title = com.ikko.aura.reco.TrackCredits.withoutPerformer(recent.title),
                                                        subtitle = com.ikko.aura.reco.TrackCredits.shownArtist(recent.artist),
                                                        anyOfKind = true,
                                                        route = streamedAlbumRoute(recent.remoteId, online = true),
                                                        window = rowWindow(coverUri, "ytmalbum:${recent.remoteId}", rowAnchor),
                                                    )
                                                },
                                                onLongClick = {
                                                    menu.show(LibraryContextTarget.RemoteAlbumTarget(recent.remoteId, recent.title, recent.artist, recent.thumbnailUrl))
                                                },
                                            )
                                        }
                                        is RecentSearchItem.TrackEntry -> {
                                            val isCurrent by remember(recent.id) {
                                                derivedStateOf { nowPlayingProvider().first == recent.id }
                                            }
                                            val isPlaying by remember(recent.id) {
                                                derivedStateOf {
                                                    val np = nowPlayingProvider()
                                                    np.first == recent.id && np.second
                                                }
                                            }
                                            val subtitle = remember(recent.artist, recent.sourceLabel, isEnglish) {
                                                val localizedSource = when (recent.sourceLabel) {
                                                    "Bibliothèque", "Library" -> ""
                                                    "En ligne", "Online" -> if (isEnglish) "Online" else "En ligne"
                                                    else -> recent.sourceLabel
                                                }
                                                buildString {
                                                    append(if (isEnglish) "Song" else "Titre")
                                                    if (recent.artist.isNotBlank()) append(" · ").append(com.ikko.aura.reco.TrackCredits.shownArtist(recent.artist))
                                                    if (localizedSource.isNotBlank()) {
                                                        append(" · ").append(localizedSource)
                                                    }
                                                }
                                            }
                                            val coverUri = remember(recent.artworkUri) { recent.artworkUri?.let(Uri::parse) }
                                            SearchRow(
                                                modifier = settleMod,
                                                title = com.ikko.aura.reco.TrackCredits.withoutPerformer(recent.title),
                                                subtitle = subtitle,
                                                query = "",
                                                accent = accent,
                                                isCurrent = isCurrent,
                                                cover = {
                                                    RowCover(
                                                        uri = coverUri,
                                                        cacheKey = recent.albumId.toString(),
                                                        isCurrent = isCurrent,
                                                        isPlaying = isPlaying,
                                                        accent = accent.value,
                                                    )
                                                },
                                                trailing = chevron,
                                                onClick = {
                                                    val track = searchViewModel.resolveTrack(recent)
                                                    bumpOnLeaving(recent)
                                                    playSong(listOf(track), 0)
                                                },
                                                onLongClick = { menu.show(searchViewModel.resolveTrack(recent)) },
                                            )
                                        }
                                        is RecentSearchItem.Query -> Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = u * 40f)
                                                .then(settleMod),
                                        ) {
                                            com.ikko.aura.ui.components.ImageRow(
                                                lined = true,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .rowHairline(u, alpha = 0.14f)
                                                    .pressScale(
                                                        pressedScale = 0.965f,
                                                        highlightAlpha = LIST_ROW_PRESS_ALPHA,
                                                        highlightRadius = LIST_ROW_PRESS_RADIUS,
                                                        highlightOutset = 8.dp,
                                                        highlightInsetY = 2.dp,
                                                    )
                                                    .clickable(
                                                        interactionSource = remember { MutableInteractionSource() },
                                                        indication = null,
                                                    ) { query = recent.query; searchViewModel.setQuery(recent.query) },
                                                image = {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .clip(AuraShapes.AlbumCover)
                                                            .background(Color.White.copy(alpha = 0.08f)),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        Icon(CupertinoIcons.ClockFilled, null, tint = Color.White.copy(alpha = 0.72f), modifier = Modifier.size(u * 48f))
                                                    }
                                                },
                                                name = {
                                                    Text(
                                                        text = recent.query,
                                                        color = Color.White,
                                                        style = com.ikko.aura.ui.components.rowNameText(),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                },
                                                end = chevron,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        SearchContent.NO_RESULTS -> Column(Modifier.fillMaxSize().padding(top = listTop)) {
                            scopeSwitch()
                            Column(
                                modifier = Modifier.fillMaxSize().padding(horizontal = u * 40f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    CupertinoIcons.Search, null,
                                    modifier = Modifier.size(u * 120f).padding(bottom = u * 32f),
                                    tint = AuraColors.TextSecondary.copy(alpha = 0.5f),
                                )
                                Text(
                                    text = t("Aucun résultat", "No Results"),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = AuraColors.TextPrimary,
                                )
                                Text(
                                    text = t("pour « $query »", "for “$query”"),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AuraColors.TextSecondary,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }

                        SearchContent.RESULTS -> {
                            val localArtists = if (showLocal) uiState.artists else emptyList()
                            val localAlbums = if (showLocal) uiState.albums else emptyList()
                            val localSingles = if (showLocal) uiState.singles else emptyList()
                            val localTracks = if (showLocal) uiState.tracks else emptyList()
                            val online = unifiedRemote
                            val onlineArtists = if (showOnline) online.artists else emptyList()
                            val closeArtists = if (showOnline) online.closeArtists else emptyList()
                            val onlineAlbums = if (showOnline) online.albums else emptyList()
                            val onlineSingles = if (showOnline) online.singles else emptyList()
                            val onlineSongs = if (showOnline) online.songs else emptyList()
                            val songMarks = remember(localTracks, onlineSongs) { com.ikko.aura.ui.components.hasSongMarks(onlineSongs) || com.ikko.aura.ui.components.hasSongMarks(localTracks) }
                            val onlineLoading = showOnline && online.loading
                            val onlineError = showOnline && online.error

                            val artistCards = remember(localArtists, onlineArtists, closeArtists, online.sourceId) {
                                buildList(localArtists.size + onlineArtists.size + closeArtists.size) {
                                    val seen = HashSet<String>(localArtists.size)
                                    localArtists.forEach { a ->
                                        seen.add(a.name.lowercase().trim())
                                        add(SearchArtistCardItem.Local(a))
                                    }
                                    onlineArtists.forEach { name ->
                                        if (seen.add(name.lowercase().trim())) {
                                            add(SearchArtistCardItem.Remote(online.sourceId, name))
                                        }
                                    }
                                    closeArtists.forEach { name ->
                                        if (seen.add(name.lowercase().trim())) {
                                            add(SearchArtistCardItem.Remote(online.sourceId, name, close = true))
                                        }
                                    }
                                }
                            }
                            val albumCards = remember(localAlbums, onlineAlbums) {
                                buildList(localAlbums.size + onlineAlbums.size) {
                                    localAlbums.forEach { add(SearchReleaseCardItem.Local(it)) }
                                    onlineAlbums.forEach { add(SearchReleaseCardItem.Remote(it)) }
                                }
                            }
                            val singleCards = remember(localSingles, onlineSingles) {
                                buildList(localSingles.size + onlineSingles.size) {
                                    localSingles.forEach { add(SearchReleaseCardItem.Local(it)) }
                                    onlineSingles.forEach { add(SearchReleaseCardItem.Remote(it)) }
                                }
                            }

                            val resultsState = rememberLazyListState()
                            LazyColumn(
                                state = resultsState,
                                modifier = Modifier.fillMaxSize().listTopBlur(resultsState),
                                contentPadding = PaddingValues(top = listTop, bottom = LocalPlayerPillHeight.current + u * 40f),
                                flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
                            ) {
                                item(key = "scope", contentType = "scope") { scopeSwitch() }
                                var staggerSlot = 3

                                // Artistes: slightly larger horizontal carousel to save vertical space.
                                if (artistCards.isNotEmpty()) {
                                    val artistLabelSlot = staggerSlot++
                                    val artistCarouselSlot = staggerSlot++
                                    item(key = "section_artists", contentType = "group_label") {
                                        GroupLabel(t("Artistes", "Artists"), scopeSlideMod.settle(timeline, artistLabelSlot.coerceAtMost(11)))
                                    }
                                    item(key = "carousel_artists", contentType = "artist_carousel") {
                                        Box(scopeSlideMod.settle(timeline, artistCarouselSlot.coerceAtMost(11))) {
                                        SearchArtistsCarousel(
                                            items = artistCards,
                                            query = query,
                                            accent = accent,
                                            onOpenLocal = { artist, photo, coverAnchor, titleAnchor ->
                                                val isDownloadedOnly = artist.id < 0L
                                                openHeroDestination(
                                                    item = if (isDownloadedOnly) RecentSearchItem.fromRemoteArtist("ytm", artist.name) else RecentSearchItem.fromLocalArtist(artist),
                                                    heroKey = if (isDownloadedOnly) "artist:${artist.name}" else "artist:${artist.id}",
                                                    coverUri = null,
                                                    cacheKey = null,
                                                    coverAnchor = coverAnchor,
                                                    titleAnchor = titleAnchor,
                                                    radiusPx = carouselArtistCornerPx,
                                                    title = com.ikko.aura.reco.TrackCredits.shownArtist(artist.name),
                                                    subtitle = null,
                                                    anyOfKind = isDownloadedOnly,
                                                    route = if (isDownloadedOnly) AuraDestination.RemoteArtistPattern.route("ytm", artist.name) else AuraDestination.ArtistPattern.route(artist.id.toString()),
                                                    window = roundWindow(photo, avatarPx),
                                                )
                                            },
                                            onOpenRemote = { sourceId, name, photo, coverAnchor, titleAnchor ->
                                                openHeroDestination(
                                                    item = RecentSearchItem.fromRemoteArtist(sourceId, name),
                                                    heroKey = "artist:$name",
                                                    coverUri = null,
                                                    cacheKey = null,
                                                    coverAnchor = coverAnchor,
                                                    titleAnchor = titleAnchor,
                                                    radiusPx = carouselArtistCornerPx,
                                                    title = name,
                                                    subtitle = null,
                                                    anyOfKind = true,
                                                    route = AuraDestination.RemoteArtistPattern.route(sourceId, name),
                                                    window = roundWindow(photo, avatarPx),
                                                )
                                            },
                                        )
                                        }
                                    }
                                }

                                // Albums: slightly larger horizontal carousel.
                                if (albumCards.isNotEmpty()) {
                                    val albumLabelSlot = staggerSlot++
                                    val albumCarouselSlot = staggerSlot++
                                    item(key = "section_albums", contentType = "group_label") {
                                        GroupLabel("Albums", scopeSlideMod.settle(timeline, albumLabelSlot.coerceAtMost(11)))
                                    }
                                    item(key = "carousel_albums", contentType = "release_carousel") {
                                        Box(scopeSlideMod.settle(timeline, albumCarouselSlot.coerceAtMost(11))) {
                                        SearchReleasesCarousel(
                                            items = albumCards,
                                            query = query,
                                            accent = accent,
                                            onOpenLocal = { album, coverAnchor, titleAnchor ->
                                                val remoteId = album.remoteId
                                                openHeroDestination(
                                                    item = RecentSearchItem.fromLocalAlbum(album),
                                                    heroKey = if (remoteId != null) "album:$remoteId" else "album:${album.id}",
                                                    coverUri = album.artworkUri,
                                                    cacheKey = if (remoteId != null) "ytmalbum:$remoteId" else album.id.toString(),
                                                    coverAnchor = coverAnchor,
                                                    titleAnchor = titleAnchor,
                                                    radiusPx = albumCornerPx,
                                                    title = com.ikko.aura.reco.TrackCredits.withoutPerformer(album.title),
                                                    subtitle = com.ikko.aura.reco.TrackCredits.shownArtist(album.artist),
                                                    anyOfKind = remoteId != null,
                                                    route = if (remoteId != null) streamedAlbumRoute(remoteId, online = false) else AuraDestination.AlbumPattern.route(album.id.toString()),
                                                    window = WindowStart(WindowKind.Cover, cardCoverPx, album.artworkUri, if (remoteId != null) "ytmalbum:$remoteId" else album.id.toString()),
                                                )
                                            },
                                            onLongClickLocal = { album ->
                                                menu.show(LibraryContextTarget.AlbumTarget(album, tracksOf(album.id)))
                                            },
                                            onOpenRemote = { album, coverUri, coverAnchor, titleAnchor ->
                                                openHeroDestination(
                                                    item = RecentSearchItem.fromRemoteAlbum(album),
                                                    heroKey = "album:${album.id}",
                                                    coverUri = coverUri,
                                                    cacheKey = "ytmalbum:${album.id}",
                                                    coverAnchor = coverAnchor,
                                                    titleAnchor = titleAnchor,
                                                    radiusPx = albumCornerPx,
                                                    title = com.ikko.aura.reco.TrackCredits.withoutPerformer(album.title),
                                                    subtitle = com.ikko.aura.reco.TrackCredits.shownArtist(album.artist),
                                                    anyOfKind = true,
                                                    route = streamedAlbumRoute(album.id, online = true),
                                                    window = WindowStart(WindowKind.Cover, cardCoverPx, coverUri, "ytmalbum:${album.id}"),
                                                )
                                            },
                                            onLongClickRemote = { album ->
                                                menu.show(LibraryContextTarget.RemoteAlbumTarget(album.id, album.title, album.artist, album.thumbnailUrl))
                                            },
                                        )
                                        }
                                    }
                                }

                                // Singles & EP: dedicated slightly larger horizontal carousel matching ArtistScreen.
                                if (singleCards.isNotEmpty()) {
                                    val singleLabelSlot = staggerSlot++
                                    val singleCarouselSlot = staggerSlot++
                                    item(key = "section_singles", contentType = "group_label") {
                                        GroupLabel(t("Singles & EP", "Singles & EPs"), scopeSlideMod.settle(timeline, singleLabelSlot.coerceAtMost(11)))
                                    }
                                    item(key = "carousel_singles", contentType = "release_carousel") {
                                        Box(scopeSlideMod.settle(timeline, singleCarouselSlot.coerceAtMost(11))) {
                                        SearchReleasesCarousel(
                                            items = singleCards,
                                            query = query,
                                            accent = accent,
                                            onOpenLocal = { album, coverAnchor, titleAnchor ->
                                                val remoteId = album.remoteId
                                                openHeroDestination(
                                                    item = RecentSearchItem.fromLocalAlbum(album),
                                                    heroKey = if (remoteId != null) "album:$remoteId" else "album:${album.id}",
                                                    coverUri = album.artworkUri,
                                                    cacheKey = if (remoteId != null) "ytmalbum:$remoteId" else album.id.toString(),
                                                    coverAnchor = coverAnchor,
                                                    titleAnchor = titleAnchor,
                                                    radiusPx = albumCornerPx,
                                                    title = com.ikko.aura.reco.TrackCredits.withoutPerformer(album.title),
                                                    subtitle = com.ikko.aura.reco.TrackCredits.shownArtist(album.artist),
                                                    anyOfKind = remoteId != null,
                                                    route = if (remoteId != null) streamedAlbumRoute(remoteId, online = false) else AuraDestination.AlbumPattern.route(album.id.toString()),
                                                    window = WindowStart(WindowKind.Cover, cardCoverPx, album.artworkUri, if (remoteId != null) "ytmalbum:$remoteId" else album.id.toString()),
                                                )
                                            },
                                            onLongClickLocal = { album ->
                                                menu.show(LibraryContextTarget.AlbumTarget(album, tracksOf(album.id)))
                                            },
                                            onOpenRemote = { album, coverUri, coverAnchor, titleAnchor ->
                                                openHeroDestination(
                                                    item = RecentSearchItem.fromRemoteAlbum(album),
                                                    heroKey = "album:${album.id}",
                                                    coverUri = coverUri,
                                                    cacheKey = "ytmalbum:${album.id}",
                                                    coverAnchor = coverAnchor,
                                                    titleAnchor = titleAnchor,
                                                    radiusPx = albumCornerPx,
                                                    title = com.ikko.aura.reco.TrackCredits.withoutPerformer(album.title),
                                                    subtitle = com.ikko.aura.reco.TrackCredits.shownArtist(album.artist),
                                                    anyOfKind = true,
                                                    route = streamedAlbumRoute(album.id, online = true),
                                                    window = WindowStart(WindowKind.Cover, cardCoverPx, coverUri, "ytmalbum:${album.id}"),
                                                )
                                            },
                                            onLongClickRemote = { album ->
                                                menu.show(LibraryContextTarget.RemoteAlbumTarget(album.id, album.title, album.artist, album.thumbnailUrl))
                                            },
                                        )
                                        }
                                    }
                                }

                                if (localTracks.isNotEmpty() || onlineSongs.isNotEmpty() || onlineLoading || onlineError) {
                                    val tracksLabelSlot = staggerSlot++
                                    val tracksBaseSlot = staggerSlot
                                    item(key = "section_tracks", contentType = "group_label") {
                                        GroupLabel(t("Titres", "Songs"), scopeSlideMod.settle(timeline, tracksLabelSlot.coerceAtMost(11)))
                                    }
                                    itemsIndexed(
                                        items = localTracks,
                                        key = { _, t -> "track_${t.id}" },
                                        contentType = { _, _ -> "track" },
                                    ) { index, track ->
                                        val isCurrent by remember(track.id) {
                                            derivedStateOf { nowPlayingProvider().first == track.id }
                                        }
                                        val isPlaying by remember(track.id) {
                                            derivedStateOf {
                                                val np = nowPlayingProvider()
                                                np.first == track.id && np.second
                                            }
                                        }
                                        com.ikko.aura.ui.components.SwipeToQueueRow(onQueueNext = { playerViewModel.playNext(listOf(track)) }) {
                                            SearchRow(
                                            modifier = scopeSlideMod.settle(timeline, (tracksBaseSlot + index).coerceAtMost(11)),
                                            title = com.ikko.aura.reco.TrackCredits.withoutPerformer(track.title),
                                            track = track,
                                            markSpace = songMarks,
                                            subtitle = com.ikko.aura.reco.TrackCredits.shownArtist(track.artist),
                                            query = query,
                                            accent = accent,
                                            isCurrent = isCurrent,
                                            cover = {
                                                RowCover(
                                                    uri = track.artworkUri,
                                                    cacheKey = track.albumId.toString(),
                                                    isCurrent = isCurrent,
                                                    isPlaying = isPlaying,
                                                    accent = accent.value,
                                                )
                                            },
                                            onClick = {
                                                openItem(RecentSearchItem.fromTrack(track, "Bibliothèque"))
                                                playSong(localTracks, index)
                                            },
                                            onLongClick = { menu.show(track) },
                                        )
                                        }
                                    }
                                    if (onlineLoading) {
                                        item(key = "rs_loading_${online.sourceId}", contentType = "note") {
                                            YtmNote(t("Recherche en ligne…", "Searching online…"))
                                        }
                                    }
                                    if (onlineError) {
                                        item(key = "rs_error_${online.sourceId}", contentType = "note") {
                                            val refusal = com.ikko.aura.source.ytm.YtmClient.door.blockedForMs()
                                            val ytmAsked = online.sourceId == "unified" || online.sourceId == com.ikko.aura.source.ytm.YTM.value
                                            YtmNote(when {
                                                ytmAsked && refusal > 0 -> t(
                                                    "YouTube limite les demandes pour l'instant. Réessaie dans ${refusal / 60_000 + 1} min",
                                                    "YouTube is rate-limiting requests right now. Try again in ${refusal / 60_000 + 1} min",
                                                )
                                                online.sourceId == "unified" -> t(
                                                    "Aucune source ne répond. Es-tu hors ligne ?",
                                                    "No sources are responding. Are you offline?",
                                                )
                                                else -> t(
                                                    "${online.name} ne répond pas",
                                                    "${online.name} isn’t responding",
                                                )
                                            })
                                        }
                                    }
                                    itemsIndexed(
                                        items = onlineSongs,
                                        key = { _, track -> "rs_song_${track.id}" },
                                        contentType = { _, _ -> "remote_song" },
                                    ) { index, track ->
                                        val sourceLabel = remember(track.id, sources, isEnglish) { sourceLabelOf(track, sources, isEnglish) }
                                        val isCurrent by remember(track.id) {
                                            derivedStateOf { nowPlayingProvider().first == track.id }
                                        }
                                        val isPlaying by remember(track.id) {
                                            derivedStateOf {
                                                val np = nowPlayingProvider()
                                                np.first == track.id && np.second
                                            }
                                        }
                                        com.ikko.aura.ui.components.SwipeToQueueRow(onQueueNext = { playerViewModel.playNext(listOf(track)) }) {
                                            SearchRow(
                                            modifier = scopeSlideMod.settle(timeline, (tracksBaseSlot + localTracks.size + index).coerceAtMost(11)),
                                            title = com.ikko.aura.reco.TrackCredits.withoutPerformer(track.title),
                                            track = track,
                                            markSpace = songMarks,
                                            subtitle = "${com.ikko.aura.reco.TrackCredits.shownArtist(track.artist)} · $sourceLabel",
                                            query = query,
                                            accent = accent,
                                            isCurrent = isCurrent,
                                            cover = {
                                                RowCover(
                                                    uri = track.artworkUri,
                                                    cacheKey = track.albumId.toString(),
                                                    isCurrent = isCurrent,
                                                    isPlaying = isPlaying,
                                                    accent = accent.value,
                                                )
                                            },
                                            onClick = {
                                                openItem(RecentSearchItem.fromTrack(track, sourceLabel))
                                                playSong(onlineSongs, index)
                                            },
                                            // No button beside the song: "Télécharger" is in its menu (a long press).
                                            onLongClick = { menu.show(track) },
                                        )
                                        }
                                    }
                                }
                                if (showOnline && unifiedHasMore) {
                                    item(key = "more", contentType = "more") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = u * 40f, vertical = u * 20f),
                                            contentAlignment = Alignment.CenterStart,
                                        ) {
                                            Text(
                                                text = if (unifiedLoadingMore) t("Chargement…", "Loading…") else t("Afficher plus de résultats", "Show More Results"),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = AuraColors.TextPrimary,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(100))
                                                    .background(AuraColors.TextPrimary.copy(alpha = 0.15f))
                                                    .clickable(enabled = !unifiedLoadingMore, onClick = searchViewModel::loadMoreYtm)
                                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val placeholder = remember(scope, sources, isEnglish) {
                val onlineNames = sources.filter { it.enabled }.joinToString(", ") { it.name }
                when (scope) {
                    SearchScope.LOCAL -> if (isEnglish) "Search your library" else "Rechercher dans ta bibliothèque"
                    SearchScope.ONLINE -> if (onlineNames.isEmpty()) {
                        if (isEnglish) "Search online" else "Rechercher en ligne"
                    } else {
                        if (isEnglish) "Search $onlineNames" else "Rechercher sur $onlineNames"
                    }
                    SearchScope.ALL -> if (isEnglish) "Songs, artists, albums…" else "Titres, artistes, albums…"
                }
            }
            Box(
                Modifier.padding(start = u * 40f, end = u * 40f, top = u * PageHeader.BAR_TOP),
            ) {
                SearchField(
                    query = query,
                    onQuery = { query = it; searchViewModel.setQuery(it) },
                    onClose = onDismiss,
                    progressProvider = progressProvider,
                    timeline = timeline,
                    placeholder = placeholder,
                    focusRequester = focusRequester,
                    accent = accent,
                    backdrop = fieldBackdrop,
                    jelly = searchBarJelly,
                    profileUri = profileUri,
                )
            }
        }
    }
}

private enum class SearchContent { PROMPT, NO_RESULTS, RESULTS }

/** Slightly larger horizontal carousel of Artist portraits with Hero open/close support. */
@Composable
private fun SearchArtistsCarousel(
    items: List<SearchArtistCardItem>,
    query: String,
    accent: State<Color>,
    onOpenLocal: (Artist, Uri?, HeroAnchor, HeroAnchor) -> Unit,
    onOpenRemote: (String, String, Uri?, HeroAnchor, HeroAnchor) -> Unit,
) {
    val u = designUnit()
    val hero = LocalHero.current
    val avatarSize = u * 236f
    LazyRow(
        contentPadding = PaddingValues(horizontal = u * 40f),
        horizontalArrangement = Arrangement.spacedBy(u * 28f),
        modifier = Modifier.fillMaxWidth().padding(bottom = u * 20f),
        flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
    ) {
        itemsIndexed(items, key = { _, it -> it.key }, contentType = { _, _ -> "search_artist_card" }) { _, item ->
            val heroKey = when (item) {
                is SearchArtistCardItem.Local -> if (item.artist.id < 0L) "artist:${item.artist.name}" else "artist:${item.artist.id}"
                is SearchArtistCardItem.Remote -> "artist:${item.name}"
            }
            val coverAnchor = remember(heroKey) { HeroAnchor() }
            val titleAnchor = remember(heroKey) { HeroAnchor() }
            val photo = rememberArtistImage(item.name)
            Column(
                modifier = Modifier
                    .width(avatarSize)
                    .pressBeforeWindow(heroKey, hero)
                    .warmsArtistPage(item.name)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        when (item) {
                            is SearchArtistCardItem.Local -> onOpenLocal(item.artist, photo, coverAnchor, titleAnchor)
                            is SearchArtistCardItem.Remote -> onOpenRemote(item.sourceId, item.name, photo, coverAnchor, titleAnchor)
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(avatarSize)
                        .heroAnchor(heroKey, coverAnchor)
                        .windowElement(heroKey, coverAnchor, hero),
                ) {
                    InitialCover(name = item.name, sizeDp = avatarSize, initialSize = designSp(68f))
                }
                Spacer(Modifier.height(u * 16f))
                SearchCardTitle(
                    title = com.ikko.aura.reco.TrackCredits.shownArtist(item.name),
                    query = query,
                    accent = accent,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.heroAnchor(heroKey, titleAnchor, HeroState.ROLE_TITLE),
                )
                val artistSubtitle = when (item) {
                    is SearchArtistCardItem.Local -> t("Bibliothèque", "Library")
                    is SearchArtistCardItem.Remote -> if (item.close) t("Similaire", "Similar") else t("En ligne", "Online")
                }
                Text(
                    text = artistSubtitle,
                    color = Color(0xFF9A9AA6),
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = designSp(28f),
                    lineHeight = designSp(36f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Slightly larger horizontal carousel of Albums or Singles & EPs with Hero open/close and long-press menu. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SearchReleasesCarousel(
    items: List<SearchReleaseCardItem>,
    query: String,
    accent: State<Color>,
    onOpenLocal: (Album, HeroAnchor, HeroAnchor) -> Unit,
    onLongClickLocal: (Album) -> Unit,
    onOpenRemote: (YtmAlbumRef, Uri?, HeroAnchor, HeroAnchor) -> Unit,
    onLongClickRemote: (YtmAlbumRef) -> Unit,
) {
    val u = designUnit()
    val hero = LocalHero.current
    val cardWidth = u * 356f
    val coverShape = remember(u) { RoundedCornerShape(u * 24f) }
    LazyRow(
        contentPadding = PaddingValues(horizontal = u * 40f),
        horizontalArrangement = Arrangement.spacedBy(u * 26f),
        modifier = Modifier.fillMaxWidth().padding(bottom = u * 20f),
        flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
    ) {
        itemsIndexed(items, key = { _, it -> it.key }, contentType = { _, _ -> "search_release_card" }) { _, item ->
            when (item) {
                is SearchReleaseCardItem.Local -> item.album.remoteId?.let { com.ikko.aura.ui.components.LearnsPageFacts(it, item.album.title, item.album.artist) }
                is SearchReleaseCardItem.Remote -> com.ikko.aura.ui.components.LearnsPageFacts(item.album.id, item.album.title, item.album.artist)
            }
            val heroKey = when (item) {
                is SearchReleaseCardItem.Local -> "album:${item.album.remoteId ?: item.album.id}"
                is SearchReleaseCardItem.Remote -> "album:${item.album.id}"
            }
            val coverAnchor = remember(heroKey) { HeroAnchor() }
            val titleAnchor = remember(heroKey) { HeroAnchor() }
            Column(
                modifier = Modifier
                    .width(cardWidth)
                    .then(
                        when (item) {
                            is SearchReleaseCardItem.Local -> Modifier.warmsAlbumPage(item.album)
                            is SearchReleaseCardItem.Remote -> Modifier.warmsStreamedAlbum(item.album.id, item.album.title, item.album.artist)
                        },
                    )
                    .pressBeforeWindow(heroKey, hero)
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            when (item) {
                                is SearchReleaseCardItem.Local -> onOpenLocal(item.album, coverAnchor, titleAnchor)
                                is SearchReleaseCardItem.Remote -> onOpenRemote(item.album, item.coverUri, coverAnchor, titleAnchor)
                            }
                        },
                        onLongClick = {
                            when (item) {
                                is SearchReleaseCardItem.Local -> onLongClickLocal(item.album)
                                is SearchReleaseCardItem.Remote -> onLongClickRemote(item.album)
                            }
                        },
                    ),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .heroAnchor(heroKey, coverAnchor)
                        .windowElement(heroKey, coverAnchor, hero)
                        .clip(coverShape)
                        .background(Color.White.copy(alpha = 0.08f)),
                ) {
                    AlbumArt(
                        uri = item.coverUri,
                        contentDescription = item.title,
                        shape = coverShape,
                        modifier = Modifier.fillMaxSize(),
                        targetSizeDp = cardWidth,
                        cacheKey = item.cacheKey,
                    )
                }
                Spacer(Modifier.height(u * 14f))
                SearchCardTitle(
                    title = item.title,
                    query = query,
                    accent = accent,
                    modifier = Modifier.heroAnchor(heroKey, titleAnchor, HeroState.ROLE_TITLE),
                )
                val sub = if (item is SearchReleaseCardItem.Remote && item.artist.isNotBlank()) {
                    item.artist
                } else if (item is SearchReleaseCardItem.Remote) {
                    t("En ligne", "Online")
                } else {
                    item.artist
                }
                if (sub.isNotBlank()) {
                    Text(
                        text = sub,
                        color = Color(0xFF9A9AA6),
                        fontFamily = AuraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = designSp(30f),
                        lineHeight = designSp(38f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchCardTitle(
    title: String,
    query: String,
    accent: State<Color>,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Start,
) {
    val q = query.trim()
    val hasMatch = q.isNotEmpty() && title.contains(q, ignoreCase = true)
    val matchColor = if (hasMatch) accent.value else Color.Unspecified
    val highlighted = remember(title, q, matchColor) { highlight(title, q, matchColor) }
    Text(
        text = highlighted,
        color = Color.White,
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = designSp(36f),
        lineHeight = designSp(44f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = textAlign,
        modifier = modifier,
    )
}

/** Which source a streamed result came from, read from the id (`jiosaavn:…`, `ytm:…`, an added source's own prefix). */
private fun sourceLabelOf(track: Track, sources: List<SearchSource>, isEnglish: Boolean = AppLocale.isEnglish): String {
    val prefix = track.id.substringBefore(':', "")
    return when {
        prefix.isEmpty() -> if (isEnglish) "Library" else "Bibliothèque"
        prefix == "jiosaavn" -> "JioSaavn"
        prefix == "ytm" -> "YouTube Music"
        else -> sources.firstOrNull { it.id == prefix }?.name ?: if (YtmLibrary.isStreamed(track)) {
            if (isEnglish) "Online" else "En ligne"
        } else {
            if (isEnglish) "Library" else "Bibliothèque"
        }
    }
}

@Composable
private fun ClearRecentsText(onClick: () -> Unit) {
    Text(
        text = t("Effacer", "Clear"),
        color = rememberPlayerAccent(),
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = designSp(38f),
        lineHeight = designSp(46f),
        modifier = Modifier
            .pressScale()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 4.dp, horizontal = 4.dp),
    )
}

/**
 * One search or recent list row: the shared row of every list with a picture ([com.ikko.aura.ui.components.ImageRow]).
 */
@Composable
private fun SearchRow(
    title: String,
    subtitle: String,
    query: String,
    accent: State<Color>,
    cover: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    coverModifier: Modifier = Modifier,
    titleModifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    /** The song of the row: its length and its download are then at the row's end. */
    track: Track? = null,
    markSpace: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    /** The row opens a page by this trip; with [rowAnchor], in a window that grows out of the whole row. */
    windowKey: String? = null,
    rowAnchor: HeroAnchor? = null,
    onClick: () -> Unit,
) {
    val u = designUnit()
    val hero = LocalHero.current
    val interaction = remember { MutableInteractionSource() }
    com.ikko.aura.ui.components.ImageRow(
        lined = true,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = u * 40f)
            .rowHairline(u, alpha = 0.14f)
            .then(
                if (windowKey != null) Modifier.pressBeforeWindow(windowKey, hero, row = true)
                else Modifier.pressScale(
                    pressedScale = 0.965f,
                    highlightAlpha = LIST_ROW_PRESS_ALPHA,
                    highlightRadius = LIST_ROW_PRESS_RADIUS,
                    highlightOutset = 8.dp,
                    highlightInsetY = 2.dp,
                ),
            )
            .then(
                if (windowKey != null && rowAnchor != null) Modifier.windowCard(windowKey, rowAnchor, hero).windowCaption(windowKey, rowAnchor, hero)
                else Modifier,
            )
            .then(
                if (onLongClick == null) Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick)
                else Modifier.combinedClickableCompat(interaction, onClick, onLongClick),
            ),
        image = { Box(coverModifier.fillMaxSize()) { cover() } },
        name = { SearchRowTitle(title = title, query = query, accent = accent, isCurrent = isCurrent, modifier = titleModifier) },
        sub = {
            Text(
                text = subtitle,
                color = Color(0xFF9A9AA6),
                style = com.ikko.aura.ui.components.rowSubText(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        end = {
            if (track != null) com.ikko.aura.ui.components.SongRowEnd(
                track.id, remember(track.durationMs) { com.ikko.aura.ui.components.songLength(track.durationMs) }, markSpace, { accent.value }, spot = true,
            )
            trailing?.invoke()
        },
    )
}

@Composable
private fun SearchRowTitle(
    title: String,
    query: String,
    accent: State<Color>,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
) {
    val q = query.trim()
    val hasMatch = q.isNotEmpty() && title.contains(q, ignoreCase = true)
    val matchColor = if (hasMatch) accent.value else Color.Unspecified
    val highlighted = remember(title, q, matchColor) { highlight(title, q, matchColor) }
    Text(
        text = highlighted,
        color = if (isCurrent) lerp(accent.value, Color.White, 0.25f) else Color.White,
        style = com.ikko.aura.ui.components.rowNameText(),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableCompat(
    interactionSource: MutableInteractionSource,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
): Modifier = this.combinedClickable(
    interactionSource = interactionSource,
    indication = null,
    onClick = onClick,
    onLongClick = onLongClick,
)

private fun highlight(text: String, query: String, accent: Color) = buildAnnotatedString {
    val q = query.trim()
    val i = if (q.isEmpty()) -1 else text.indexOf(q, ignoreCase = true)
    if (i < 0) {
        append(text)
    } else {
        append(text.substring(0, i))
        withStyle(SpanStyle(color = accent)) { append(text.substring(i, i + q.length)) }
        append(text.substring(i + q.length))
    }
}

/** A result's cover, in the exact size and shape of LibraryListRow. */
@Composable
private fun RowCover(
    uri: Uri?,
    cacheKey: String,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    accent: Color = Color.White,
) {
    val u = designUnit()
    val shape = AuraShapes.AlbumCover
    Box(Modifier.fillMaxSize().clip(shape)) {
        AlbumArt(
            uri = uri,
            contentDescription = null,
            shape = shape,
            modifier = Modifier.fillMaxSize(),
            targetSizeDp = u * com.ikko.aura.ui.components.ImageRowSize.IMAGE,
            cacheKey = cacheKey,
        )
        if (isCurrent) {
            PlayingCoverVeil(
                color = accent,
                isPlaying = isPlaying,
                width = 24.dp,
                height = 19.dp,
                barWidth = 2.6.dp,
            )
        }
    }
}

@Composable
private fun InitialCover(
    name: String,
    sizeDp: Dp,
    initialSize: androidx.compose.ui.unit.TextUnit = designSp(44f),
) {
    val under = com.ikko.aura.ui.components.rememberUnderPicture()
    Box(Modifier.fillMaxSize().clip(CircleShape).groundUnderPicture(under, com.ikko.aura.ui.components.NoPicture), contentAlignment = Alignment.Center) {
        Text(
            text = name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#",
            color = Color(0xFFC4C4CD),
            fontFamily = AuraFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = initialSize,
            modifier = Modifier.underPicture(under),
        )
        rememberArtistImage(name)?.let { photo ->
            AlbumArt(
                uri = photo,
                contentDescription = name,
                shape = CircleShape,
                modifier = Modifier.fillMaxSize(),
                targetSizeDp = sizeDp,
                cacheKey = photo.toString(),
                under = under,
            )
        }
    }
}

/**
 * The search field: Home's bar carried over, the same glass (the buttons' lens, rim and light), its 16 dp corners, its height and its
 * place. A magnifier where Home has the mascot; "Rechercher" gives way to what the bar says once open, and a cross empties it.
 */
@Composable
private fun SearchField(
    query: String,
    onQuery: (String) -> Unit,
    onClose: () -> Unit,
    progressProvider: () -> Float,
    timeline: SearchTimeline,
    placeholder: String,
    focusRequester: FocusRequester,
    accent: State<Color>,
    /** What the glass reads: the search's own ground and results, recorded under the bar. */
    backdrop: Backdrop,
    /** Shared jelly state from CommonHeader so the tap rebound never snaps when SearchField takes over. */
    jelly: WispJelly? = null,
    /** The picture in Home's bar, which clears from this one as the search opens. */
    profileUri: String? = null,
) {
    val u = designUnit()
    val closing = timeline.closing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(u * PageHeader.BAR_HEIGHT)
            .wispGlass(RoundedCornerShape(PageHeader.BAR_CORNER), jelly = jelly, backdrop = backdrop, resolutionScale = 0.65f)
            .padding(start = u * PageHeader.BAR_CONTENT_START, end = u * 8f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(u * 52f), contentAlignment = Alignment.Center) {
            Icon(
                painter = androidx.compose.ui.res.painterResource(com.ikko.aura.R.drawable.ic_search_bar),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .size(u * 44f)
                    .graphicsLayer { alpha = 0.58f + 0.42f * progressProvider().coerceIn(0f, 1f) },
            )
        }
        Spacer(Modifier.width(u * 20f))
        Box(
            Modifier.weight(1f).fillMaxHeight(),
            contentAlignment = Alignment.CenterStart,
        ) {
            val style = TextStyle(
                fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold,
                fontSize = designSp(40f), lineHeight = designSp(48f), letterSpacing = designSp(40f * -0.02f), color = Color.White,
            )
            // Smoothly crossfade Home's greeting phrase out on open and back in on close so the text never snaps at p == 0.
            // It stops where CommonHeader's does, before the picture (the Row's own 8u end counted), so long phrases never truncate differently.
            val homePhrase = com.ikko.aura.ui.components.BarPhrase.text
            // What the bar shows and the open search does not (the phrase, the picture) clears and comes back together.
            val homeAlpha = {
                val p = progressProvider().coerceIn(0f, 1f)
                if (closing) ((0.55f - p) / 0.55f).coerceIn(0f, 1f) else (1f - p * 3.5f).coerceIn(0f, 1f)
            }
            if (!homePhrase.isNullOrEmpty()) {
                Text(
                    text = homePhrase,
                    color = Color.White.copy(alpha = 0.88f),
                    style = style,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = u * (PageHeader.PROFILE_GAP + PageHeader.PROFILE_SIZE + PageHeader.PROFILE_INSET - 8f))
                        .graphicsLayer { alpha = homeAlpha() },
                )
            }
            com.ikko.aura.ui.components.BarProfilePicture(
                profileUri = profileUri,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = u * (PageHeader.PROFILE_INSET - 8f))
                    .graphicsLayer { alpha = homeAlpha() },
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(end = if (query.isNotEmpty()) u * 72f else u * 16f)
                    .graphicsLayer {
                        alpha = if (closing) 1f - timeline.t(0f, 110f) else 1f
                    },
                contentAlignment = Alignment.CenterStart,
            ) {
                val hint = style.copy(color = Color.White.copy(alpha = 0.5f))
                if (query.isEmpty()) {
                    AnimatedContent(
                        targetState = placeholder,
                        transitionSpec = { fadeIn(tween(180, delayMillis = 100)) togetherWith fadeOut(tween(90)) },
                        label = "search-placeholder",
                        modifier = Modifier.graphicsLayer {
                            alpha = if (closing) 1f else timeline.t(110f, 180f)
                        },
                    ) { text -> Text(text, style = hint, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                SearchCursorTextField(
                    query = query,
                    onQuery = onQuery,
                    focusRequester = focusRequester,
                    style = style,
                    accent = accent,
                )
            }
            val clearAlpha = remember { Animatable(0f) }
            LaunchedEffect(query.isNotEmpty()) {
                if (query.isNotEmpty()) {
                    delay(60)
                    clearAlpha.animateTo(1f, tween(200))
                } else {
                    clearAlpha.animateTo(0f, tween(120))
                }
            }
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .size(u * 80f)
                    .graphicsLayer { alpha = clearAlpha.value * (if (closing) 1f - timeline.t(0f, 110f) else 1f) }
                    .clip(CircleShape)
                    .clickable(enabled = query.isNotEmpty()) { onQuery("") },
                contentAlignment = Alignment.Center,
            ) {
                Icon(CupertinoIcons.Close, t("Effacer", "Clear"), tint = Color.White, modifier = Modifier.size(u * 46f))
            }
        }
    }
}

/** Local / En ligne / Tout: the app's segmented switch (see [GlassSegmentedSwitch]), at the search bar's height. */
@Composable
private fun ScopeSwitch(
    scope: SearchScope,
    onScope: (SearchScope) -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
) {
    val u = designUnit()
    val isEnglish = LocalIsEnglish.current
    val options = if (isEnglish) SCOPE_OPTIONS_EN else SCOPE_OPTIONS_FR
    GlassSegmentedSwitch(
        labels = remember(options) { options.map { it.second } },
        selected = options.indexOfFirst { it.first == scope }.coerceAtLeast(0),
        onSelect = { onScope(options[it].first) },
        height = u * PageHeader.BAR_HEIGHT,
        modifier = modifier,
        backdrop = backdrop,
    )
}

@Composable
private fun SearchCursorTextField(
    query: String,
    onQuery: (String) -> Unit,
    focusRequester: FocusRequester,
    style: TextStyle,
    accent: State<Color>,
) {
    BasicTextField(
        value = query,
        onValueChange = onQuery,
        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
        textStyle = style,
        singleLine = true,
        cursorBrush = SolidColor(accent.value),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    )
}

/**
 * An item that comes in once the search is open: it rises 20 px and appears in 360 ms (decelerating), [index] steps of
 * 40 ms after 160 ms; going out it leaves in 120 ms, 10 px down, all together.
 */
private fun Modifier.settle(timeline: SearchTimeline, index: Int): Modifier = this.graphicsLayer {
    val unit = density * 0.4f
    if (timeline.closing) {
        val t = timeline.t(0f, 100f, EaseIn)
        alpha = 1f - t
        translationY = 10f * unit * t
    } else if (timeline.returning) {
        val t = timeline.t(20f + 16f * index.coerceAtMost(8), 220f, EaseOut)
        alpha = t
        val s = 0.97f + 0.03f * t
        scaleX = s
        scaleY = s
        translationY = 12f * unit * (1f - t)
    } else {
        val t = timeline.t(35f + 18f * index.coerceAtMost(8), 230f, EaseOut)
        alpha = t
        translationY = 14f * unit * (1f - t)
    }
}

@Composable
private fun GroupLabel(text: String, modifier: Modifier = Modifier) {
    val u = designUnit()
    Text(
        text = text,
        color = Color.White,
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = designSp(44f),
        lineHeight = designSp(52f),
        letterSpacing = designSp(44f * -0.02f),
        modifier = modifier.padding(horizontal = u * 40f).padding(top = u * 24f, bottom = u * 18f),
    )
}

@Composable
private fun YtmNote(text: String) {
    val u = designUnit()
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = AuraColors.TextSecondary,
        modifier = Modifier.padding(horizontal = u * 40f, vertical = u * 16f),
    )
}

/** The three scopes of the selector, made once rather than on every recomposition of it. */
private val SCOPE_OPTIONS_FR = listOf(SearchScope.LOCAL to "Local", SearchScope.ONLINE to "En ligne", SearchScope.ALL to "Tout")
private val SCOPE_OPTIONS_EN = listOf(SearchScope.LOCAL to "Local", SearchScope.ONLINE to "Online", SearchScope.ALL to "All")
