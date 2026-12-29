package com.ikko.aura.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ikko.aura.R
import com.ikko.aura.data.model.Track
import com.ikko.aura.data.playlist.PlaylistSummary
import com.ikko.aura.i18n.LocalIsEnglish
import com.ikko.aura.i18n.formatTrackCount
import com.ikko.aura.i18n.localizedPlaylistName
import com.ikko.aura.i18n.t
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.AuraShapes
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.viewmodel.PlaylistsViewModel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** iOS 27's partial sheet floats: this far from the edges of the screen, all its corners round. */
private const val SheetInsetU = 18f
private val SheetGlassFill = Color.White.copy(alpha = 0.10f)
private val SheetIosEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * Inline iOS-style "Ajouter à une playlist" submenu rows rendered directly inside an open [DesignMenu]
 * (no separate fullscreen sheet): back row on top, "Nouvelle playlist…", then recent and remaining playlists.
 */
@Composable
fun AddToPlaylistMenuRows(
    playlists: List<PlaylistSummary>,
    recentIds: List<Long>,
    onBack: () -> Unit,
    onSelectPlaylist: (PlaylistSummary) -> Unit,
    onCreateNew: () -> Unit,
) {
    val isEnglish = LocalIsEnglish.current
    DesignMenuRow(
        label = t("Ajouter à une playlist", "Add to Playlist"),
        onClick = onBack,
        icon = CupertinoIcons.ChevronLeft,
        keepOpen = true,
    )
    DesignMenuDivider()
    DesignMenuRow(
        label = t("Nouvelle playlist…", "New Playlist…"),
        onClick = onCreateNew,
        icon = CupertinoIcons.Add,
    )
    // The mixes and the smart playlists fill themselves: nothing is put in them by hand.
    val playlists = remember(playlists) { playlists.filter { it.acceptsSongs } }
    val recent = remember(playlists, recentIds) {
        recentIds.mapNotNull { id -> playlists.firstOrNull { it.id == id } }.take(3)
    }
    val recentSet = remember(recent) { recent.mapTo(HashSet()) { it.id } }
    val others = remember(playlists, recentSet) {
        playlists.filter { it.id !in recentSet }
    }
    if (recent.isNotEmpty()) {
        DesignMenuDivider()
        recent.forEach { playlist ->
            DesignMenuRow(
                label = localizedPlaylistName(playlist.id, playlist.name, isEnglish = isEnglish),
                subtitle = formatTrackCount(playlist.trackCount, isEnglish),
                icon = if (playlist.isFavorites) CupertinoIcons.HeartFilled else CupertinoIcons.PlaylistMusic,
                onClick = { onSelectPlaylist(playlist) },
            )
        }
    }
    if (others.isNotEmpty()) {
        DesignMenuDivider()
        others.forEach { playlist ->
            DesignMenuRow(
                label = localizedPlaylistName(playlist.id, playlist.name, isEnglish = isEnglish),
                subtitle = formatTrackCount(playlist.trackCount, isEnglish),
                icon = if (playlist.isFavorites) CupertinoIcons.HeartFilled else CupertinoIcons.PlaylistMusic,
                onClick = { onSelectPlaylist(playlist) },
            )
        }
    }
}

/**
 * Wisp / Apple Music styled "Ajouter à une playlist" sheet:
 * - Translucent dark obsidian glass surface with subtle Aurora top wash, hairline rim, and interactive swipe-down grabber.
 * - Circular glass close & new-playlist buttons in the header.
 * - 16 dp rounded glass search bar with Wisp's chunky magnifier icon.
 * - Real playlist artwork covers ([PlaylistSquareCover] clipped to [AuraShapes.AlbumCover]) and Wisp [pressScale] rows.
 * - Uses [CreatePlaylistDialog] (with custom cover picker) instead of Material3 AlertDialog.
 */
@Composable
fun AddToPlaylistDialog(
    trackIds: List<String>,
    onDismiss: () -> Unit,
    playlistsViewModel: PlaylistsViewModel = hiltViewModel(),
) {
    val allPlaylists by playlistsViewModel.playlists.collectAsStateWithLifecycle()
    // The mixes and the smart playlists fill themselves: nothing is put in them by hand.
    val playlists = remember(allPlaylists) { allPlaylists.filter { it.acceptsSongs } }
    val recentIds by playlistsViewModel.recentIds.collectAsStateWithLifecycle()
    val customArtworks by playlistsViewModel.customArtworks.collectAsStateWithLifecycle()
    val tracksById by playlistsViewModel.tracksById.collectAsStateWithLifecycle()

    var query by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    val isEnglish = LocalIsEnglish.current

    val shown = remember(playlists, query, isEnglish) {
        com.ikko.aura.catalog.LocalSearch.answering(query, playlists) { listOf(localizedPlaylistName(it.id, it.name, isEnglish = isEnglish)) }
    }
    val recent = remember(playlists, recentIds, query) {
        if (query.isNotBlank()) emptyList()
        else recentIds.mapNotNull { id -> playlists.firstOrNull { it.id == id } }.take(3)
    }

    val haptics = rememberHaptics()
    val listState = rememberLazyListState()
    val sheet = remember { GlassListSheetState() }

    fun add(playlist: PlaylistSummary) {
        haptics.perform(Haptic.Confirm)
        playlistsViewModel.addTracks(playlist.id, trackIds)
        sheet.close()
    }

    GlassListSheet(
        state = sheet,
        title = t("Ajouter à une playlist", "Add to Playlist"),
        subtitle = if (trackIds.size > 1) formatTrackCount(trackIds.size, isEnglish) else null,
        onDismiss = onDismiss,
        action = {
            SheetRound(CupertinoIcons.Add, t("Nouvelle playlist", "New Playlist"), { creating = true })
        },
    ) {
        // Wisp 16 dp rounded glass search bar with chunky magnifier icon.
        PlaylistSheetSearchBar(
            query = query,
            onChange = { query = it },
        )

        Spacer(Modifier.height(6.dp))

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = listSheetPadding(),
            flingBehavior = rememberGlideFling(),
        ) {
            // Quick "Nouvelle playlist" row at the top when not filtering
            if (query.isBlank()) {
                item(key = "new-playlist", contentType = "new_playlist") {
                    NewPlaylistRow(
                        onClick = {
                            haptics.perform(Haptic.Tap)
                            creating = true
                        },
                    )
                }
            }

            if (recent.isNotEmpty()) {
                item(key = "h-recent", contentType = "section_title") {
                    SheetSectionTitle(t("Récentes", "Recent"))
                }
                items(recent, key = { "r${it.id}" }, contentType = { "playlist_row" }) { playlist ->
                    PlaylistPickerRow(
                        playlist = playlist,
                        tracksById = tracksById,
                        customArtworkUri = customArtworks[playlist.id],
                        playing = !listState.isScrollInProgress,
                        onClick = { add(playlist) },
                    )
                }
            }

            item(key = "h-all", contentType = "section_title") {
                SheetSectionTitle(t("Toutes les playlists", "All Playlists"))
            }

            if (shown.isEmpty()) {
                item(key = "none", contentType = "empty") {
                    Text(
                        text = if (playlists.isEmpty()) t("Aucune playlist pour le moment", "No playlists yet") else t("Aucun résultat", "No results"),
                        style = TextStyle(
                            fontFamily = AuraFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                        ),
                        color = Color.White.copy(alpha = 0.50f),
                        modifier = Modifier.padding(vertical = 18.dp),
                    )
                }
            } else {
                items(shown, key = { "a${it.id}" }, contentType = { "playlist_row" }) { playlist ->
                    PlaylistPickerRow(
                        playlist = playlist,
                        tracksById = tracksById,
                        customArtworkUri = customArtworks[playlist.id],
                        playing = !listState.isScrollInProgress,
                        onClick = { add(playlist) },
                    )
                }
            }
        }
    }

    if (creating) {
        CreatePlaylistDialog(
            onDismiss = { creating = false },
            onCreate = { name, artworkUri ->
                haptics.perform(Haptic.Confirm)
                playlistsViewModel.createPlaylistAndAddTracks(name, trackIds, artworkUri)
                creating = false
                sheet.close()
            },
        )
    }
}

/** Closes a [GlassListSheet] from its content, with its motion. */
internal class GlassListSheetState {
    internal var closing by mutableStateOf(false)
    fun close() { closing = true }
}

/** The dark glass sheet a list is chosen from: its grabber and header ([title], [subtitle], [action] at the right), then [content]. */
@Composable
internal fun GlassListSheet(
    state: GlassListSheetState,
    title: String,
    subtitle: String?,
    onDismiss: () -> Unit,
    action: @Composable () -> Unit,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val u = designUnit()
    val shape = remember(u) { RoundedCornerShape(u * Sheet.CORNER_U) }
    val still = rememberPageStill()
    var screen by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    var card by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val scrimP = remember { Animatable(0f) }
    val sheetP = remember { Animatable(0f) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var sheetHeightPx by remember { mutableFloatStateOf(1f) }
    var dismissing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        still.await()
        coroutineScope {
            launch { scrimP.animateTo(1f, tween(220, easing = FastOutSlowInEasing)) }
            launch { sheetP.animateTo(1f, tween(340, easing = SheetIosEasing)) }
        }
    }

    fun dismissWithMotion() {
        if (dismissing) return
        dismissing = true
        scope.launch {
            val currentFrac = (1f - dragOffsetPx / sheetHeightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
            if (dragOffsetPx > 0f) {
                sheetP.snapTo(currentFrac)
                dragOffsetPx = 0f
            }
            coroutineScope {
                launch { sheetP.animateTo(0f, tween(240, easing = SheetIosEasing)) }
                launch { scrimP.animateTo(0f, tween(200, easing = FastOutSlowInEasing)) }
            }
            onDismiss()
        }
    }
    LaunchedEffect(state.closing) { if (state.closing) dismissWithMotion() }

    Dialog(
        onDismissRequest = ::dismissWithMotion,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .onSizeChanged { screen = it }
                .graphicsLayer {
                    val dragDim = (1f - dragOffsetPx / sheetHeightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    alpha = scrimP.value * dragDim
                }
                .background(Color.Black.copy(alpha = 0.40f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = ::dismissWithMotion,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                Modifier
                    .padding(horizontal = u * SheetInsetU)
                    .padding(bottom = u * SheetInsetU)
                    .fillMaxWidth()
                    .fillMaxHeight(0.88f)
                    .onSizeChanged { card = it; if (it.height > 0) sheetHeightPx = it.height.toFloat() }
                    .graphicsLayer {
                        translationY = (size.height + (u * SheetInsetU).toPx()) * (1f - sheetP.value) + dragOffsetPx.coerceAtLeast(0f)
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .windowEdge(shape)
                    .clip(shape),
            ) {
                val inset = with(androidx.compose.ui.platform.LocalDensity.current) { (u * SheetInsetU).toPx() }
                AlertFace(still, androidx.compose.ui.geometry.Offset(inset, (screen.height - card.height - inset).coerceAtLeast(0f)))
                Box(
                    Modifier
                        .fillMaxSize()
                        .imePadding(),
                ) {
                Column(Modifier.fillMaxSize()) {
                    // Draggable top grabber + header area (1:1 finger tracking to swipe down & close).
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(Unit) {
                                detectVerticalDragGestures(
                                    onVerticalDrag = { _, dragAmount ->
                                        dragOffsetPx = (dragOffsetPx + dragAmount).coerceAtLeast(0f)
                                    },
                                    onDragEnd = {
                                        if (dragOffsetPx > sheetHeightPx * 0.20f) {
                                            dismissWithMotion()
                                        } else {
                                            val start = dragOffsetPx
                                            scope.launch {
                                                val anim = Animatable(start)
                                                anim.animateTo(
                                                    0f,
                                                    spring(dampingRatio = 0.82f, stiffness = 460f),
                                                ) { dragOffsetPx = value }
                                            }
                                        }
                                    },
                                    onDragCancel = { dragOffsetPx = 0f },
                                )
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // iOS grabber pill
                        Box(
                            Modifier
                                .padding(top = 10.dp, bottom = 6.dp)
                                .size(width = 38.dp, height = 4.5.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.26f)),
                        )

                        // Header: Glass Close | Title (+ track count if > 1) | Glass New Playlist
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SheetRound(CupertinoIcons.Close, t("Fermer", "Close"), { dismissWithMotion() })

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = title,
                                    style = TextStyle(
                                        fontFamily = AuraFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 17.sp,
                                        lineHeight = 22.sp,
                                    ),
                                    color = Color.White,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (subtitle != null) {
                                    Text(
                                        text = subtitle,
                                        style = TextStyle(
                                            fontFamily = AuraFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            lineHeight = 16.sp,
                                        ),
                                        color = Color.White.copy(alpha = 0.54f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            action()
                        }
                    }

                    content()
                }
                }
            }
        }
    }
}


@Composable
internal fun PlaylistSheetSearchBar(
    query: String,
    onChange: (String) -> Unit,
    hint: String = t("Rechercher dans tes playlists", "Find in Playlists"),
) {
    Row(
        modifier = Modifier
            .padding(horizontal = 18.dp)
            .fillMaxWidth()
            .height(44.dp)
            .windowButton(Sheet.Card)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_search_bar),
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.56f),
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = hint,
                    style = TextStyle(
                        fontFamily = AuraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                    ),
                    color = Color.White.copy(alpha = 0.44f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = Color.White,
                ),
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .pressScale(pressedScale = 0.85f, immediate = true)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onChange("") },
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
}

@Composable
internal fun SheetSectionTitle(text: String) {
    Text(
        text = text,
        style = TextStyle(
            fontFamily = AuraFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            letterSpacing = 0.3.sp,
        ),
        color = Color.White.copy(alpha = 0.52f),
        modifier = Modifier.padding(top = 18.dp, bottom = 6.dp),
    )
}

@Composable
private fun NewPlaylistRow(onClick: () -> Unit) {
    val u = designUnit()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(u * 138f)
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
                onClick = onClick,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 28f),
    ) {
        Box(
            modifier = Modifier
                .size(u * 116f)
                .clip(AuraShapes.AlbumCover)
                .background(SheetGlassFill),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                CupertinoIcons.Add,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.92f),
                modifier = Modifier.size(24.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = t("Nouvelle playlist", "New Playlist"),
                style = TextStyle(
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = designSp(40f),
                    lineHeight = designSp(48f),
                ),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            CupertinoIcons.ChevronRight,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.34f),
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
internal fun PlaylistPickerRow(
    playlist: PlaylistSummary,
    tracksById: Map<String, Track>,
    customArtworkUri: String?,
    playing: Boolean,
    onClick: () -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = CupertinoIcons.Add,
) {
    val isEnglish = LocalIsEnglish.current
    SheetPickerRow(
        title = localizedPlaylistName(playlist.id, playlist.name, isEnglish = isEnglish),
        subtitle = formatTrackCount(playlist.trackCount, isEnglish),
        icon = icon,
        onClick = onClick,
    ) {
        if (playlist.isFavorites && customArtworkUri.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFFFF4D6D), Color(0xFFB5175B)),
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    CupertinoIcons.HeartFilled,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp),
                )
            }
        } else {
            PlaylistSquareCover(
                playlist = playlist,
                tracksById = tracksById,
                customArtworkUri = customArtworkUri,
                playing = playing,
            )
        }
    }
}

/** A line of the sheet: its [cover], what it is, and at its end [icon] (a plus, a check, or nothing). */
@Composable
internal fun SheetPickerRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    onClick: () -> Unit,
    cover: @Composable () -> Unit,
) {
    val u = designUnit()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(u * 138f)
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
                onClick = onClick,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 28f),
    ) {
        Box(
            modifier = Modifier
                .size(u * 116f)
                .clip(AuraShapes.AlbumCover),
            contentAlignment = Alignment.Center,
        ) {
            cover()
        }

        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = TextStyle(
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = designSp(40f),
                    lineHeight = designSp(48f),
                ),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = TextStyle(
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = designSp(32f),
                    lineHeight = designSp(40f),
                ),
                color = Color.White.copy(alpha = 0.56f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.44f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** Round the list of a [GlassListSheet]: it runs under the gesture bar to the sheet's own foot, and its last row can be brought above both. */
@Composable
internal fun listSheetPadding(): PaddingValues {
    val bar = androidx.compose.foundation.layout.WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    return PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 28.dp + bar)
}
