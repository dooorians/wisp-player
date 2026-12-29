package com.ikko.aura.ui.screens.library

import kotlinx.coroutines.flow.collectLatest
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Artist
import com.ikko.aura.data.model.Track
import com.ikko.aura.data.playlist.PlaylistSummary
import com.ikko.aura.i18n.LocalIsEnglish
import com.ikko.aura.i18n.t
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.HeroAnchor
import com.ikko.aura.ui.components.HeroPhase
import com.ikko.aura.ui.components.HeroState
import com.ikko.aura.ui.components.HeroText
import com.ikko.aura.ui.components.LocalHero
import com.ikko.aura.ui.components.PageHeader
import com.ikko.aura.ui.components.PlaylistSquareCover
import com.ikko.aura.ui.components.folder
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.heroAnchor
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.viewmodel.GenreEntry
import com.ikko.aura.viewmodel.LibraryFilter

// The grid, in design px: three rows of two folders that end above the mini player without a scroll on the 1080 x 1240 screen.
private const val GRID_TOP = PageHeader.BAR_TOP + PageHeader.BAR_HEIGHT + 22f
private const val FOLDER_HEIGHT = 256f
private const val FOLDER_GAP = 17f

// The cards in a folder: their side, how far down the middle one and the two at its sides start, and how far apart their centres are.
private const val CARD = 168f
private const val CARD_TOP = 30f
private const val CARD_SIDE_TOP = 46f
private const val CARD_APART = 112f
private const val CARD_TILT = 7f

/** One cover in a folder: which one ([card], 0 the first), where it stands (design px from the folder's middle and top), and how it moves out. */
private class Spot(
    val card: Int,
    val x: Float,
    val top: Float,
    val side: Float,
    val tilt: Float = 0f,
    val rise: Float = 22f,
    val slide: Float = 0f,
    val turn: Float = 0f,
    /** Drawn as a record, with the cover as its label. */
    val disc: Boolean = false,
)

/** The ways the covers can stand in a folder. */
private enum class FolderLook(val spots: List<Spot>) {
    /** A: the middle one higher and over the two at its sides, which lean out. */
    FAN(
        listOf(
            Spot(1, -CARD_APART, CARD_SIDE_TOP, CARD, -CARD_TILT, rise = 18f, slide = -24f, turn = -6.3f),
            Spot(2, CARD_APART, CARD_SIDE_TOP, CARD, CARD_TILT, rise = 18f, slide = 24f, turn = 6.3f),
            Spot(0, 0f, CARD_TOP, CARD, rise = 28f),
        ),
    ),

    /** B: a deck seen from the front: each one behind smaller and higher, all straight. */
    DECK(
        listOf(
            Spot(2, 0f, 8f, 130f, rise = 7f),
            Spot(1, 0f, 25f, 156f, rise = 13f),
            Spot(0, 0f, 45f, 184f, rise = 20f),
        ),
    ),

    /** C: side by side, straight, as on a shelf. */
    SHELF(
        listOf(
            Spot(1, -146f, 46f, 138f, rise = 22f, slide = -6f),
            Spot(2, 146f, 46f, 138f, rise = 22f, slide = 6f),
            Spot(0, 0f, 46f, 138f, rise = 28f),
        ),
    ),

    /** D: climbing from left to right, all leaning the same way, as records flicked through. */
    STAIRS(
        listOf(
            Spot(2, 112f, 30f, 166f, 10f, rise = 28f, slide = 12f, turn = 4f),
            Spot(1, 0f, 48f, 166f, 4f, rise = 22f, turn = 2f),
            Spot(0, -112f, 66f, 166f, -2f, rise = 16f, slide = -12f, turn = -2f),
        ),
    ),

    /** E: one large cover, and a record coming out of it with the second one for its label. */
    VINYL(
        listOf(
            Spot(1, 86f, 36f, 188f, rise = 16f, slide = 28f, turn = 70f, disc = true),
            Spot(0, -52f, 32f, 204f, -3f, rise = 26f, slide = -6f, turn = -3f),
        ),
    ),
}

/** The one in use. The others are kept, to go from one to another by this alone (their motion under the finger has not been tried on a phone). */
private val FOLDER_LOOK = FolderLook.FAN

/** A record: grooves round it, [label] at its middle and the spindle's hole. */
@Composable
private fun BoxScope.Record(side: Dp, label: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier.fillMaxSize().drawBehind {
            val r = size.minDimension / 2f
            for (k in listOf(0.92f, 0.82f, 0.72f, 0.62f, 0.52f)) {
                drawCircle(Color.White.copy(alpha = 0.09f), radius = r * k, style = Stroke(width = 1.dp.toPx()))
            }
        },
    )
    Box(Modifier.align(Alignment.Center).size(side * 0.42f).clip(CircleShape)) { label() }
    Box(Modifier.align(Alignment.Center).size(side * 0.05f).clip(CircleShape).background(Color(0xFF0E0E10)))
}

/**
 * The folder's front is the glass of the rest of the app, and not a dark veil (a charcoal at 58 %, once, the one grey thing on the page): the page's own
 * colour comes through it, lifted as the mini player's glass lifts it, and the covers behind it are seen blurred, held back so that the name reads.
 * Neither the page nor what lifts it is in the picture of the folder, which is kept: they show through it, and a change of colours goes by without one
 * of the six being made again.
 */
private const val FRONT_LIFT = 0.25f

/** The back leaf of a folder: one plain veil, no edge, no shine. The cards of the settings and of the statistics are made of it too. */
internal val FolderBack = Color.White.copy(alpha = 0.09f)
/** How much of the covers the front shows, the rest being the page behind the folder. */
private const val FRONT_COVERS = 0.40f
/** How much of their light it lets through. */
private const val FRONT_LIGHT = 0.85f
/** Exact output colour of [FolderBack] when drawn through the frosted layer's [FRONT_LIGHT] matrix and [FRONT_COVERS] alpha. */
private val FROSTED_BACK = Color(FRONT_LIGHT, FRONT_LIGHT, FRONT_LIGHT, FolderBack.alpha * FRONT_COVERS)

/** What lifts the front: the colour of the page's words ([ink]), more vivid. White made a grey of the page's colour; without colours of its own it is a grey. */
internal fun frontLift(ink: Color): Color {
    val l = ink.red * .2126f + ink.green * .7152f + ink.blue * .0722f
    fun one(c: Float) = (l + (c - l) * 2.4f).coerceIn(0f, 1f)
    return Color(one(ink.red), one(ink.green), one(ink.blue), FRONT_LIFT)
}

/**
 * One of a folder's two silhouettes: a rounded card whose top steps from a high part to a low one in an S, as a file folder's tab does. [tabLeft]
 * puts the high part on the left (the front), else on the right (the back). All measures are shares of the width or design px given in pixels.
 */
private class FolderShape(
    val highTop: Float,
    val lowTop: Float,
    private val tabLeft: Boolean,
    val corner: Float,
) : Shape {
    private var cachedSize: Size = Size.Unspecified
    private var cachedOutline: Outline.Generic? = null

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        if (size == cachedSize && cachedOutline != null) {
            return cachedOutline!!
        }
        val w = size.width
        val h = size.height
        val r = corner
        // The step runs between these two, as shares of the width.
        val from = if (tabLeft) 0.38f * w else 0.46f * w
        val to = from + 0.17f * w
        val left = if (tabLeft) highTop else lowTop
        val right = if (tabLeft) lowTop else highTop
        val mid = (from + to) / 2f
        val path = (cachedOutline?.path ?: Path()).apply {
            reset()
            moveTo(0f, left + r)
            quadraticTo(0f, left, r, left)
            lineTo(from, left)
            cubicTo(mid, left, mid, right, to, right)
            lineTo(w - r, right)
            quadraticTo(w, right, w, right + r)
            lineTo(w, h - r)
            quadraticTo(w, h, w - r, h)
            lineTo(r, h)
            quadraticTo(0f, h, 0f, h - r)
            close()
        }
        val outline = Outline.Generic(path)
        cachedSize = size
        cachedOutline = outline
        return outline
    }
}

/**
 * Dirty-version key for gating [Folder] offscreen `inside` and `frost` [GraphicsLayer] recordings.
 * Re-recording is only triggered when the layer size, cover set/identity, async cover dirty counter,
 * or `out` fan animation progress actually changes.
 */
internal data class LibraryFolderLayerKey(
    val width: Int,
    val height: Int,
    val outProgress: Float,
    val coverSignature: Int,
    val dirtyVersion: Int = 0,
) {
    companion object {
        fun coverSignatureOf(vararg refs: Any?): Int {
            var h = 1
            for (ref in refs) {
                h = 31 * h + (ref?.hashCode() ?: 0)
            }
            return h
        }

        fun coverSignatureOf(refs: List<Any?>): Int {
            var h = 1
            for (i in refs.indices) {
                h = 31 * h + (refs[i]?.hashCode() ?: 0)
            }
            return h
        }
    }
}

/** Stable holder for mutable menu anchor/bounds maps so [LibraryFoldersRoot] stays skippable. */
@androidx.compose.runtime.Stable
internal class LibraryMenuAnchors(
    val bounds: MutableMap<LibraryFilter, Rect>,
    val anchors: MutableMap<LibraryFilter, HeroAnchor>,
)

/**
 * The library's menu as folders, two by two (see [LibraryStyle.FOLDERS]): Statistiques, Playlists, Artistes, Albums, Morceaux and Genres. Each is a back
 * leaf, three cards standing in it, and a front of frosted glass that blurs them, with its name and its count. Under the finger the cards
 * rise out of the folder and fan; they stay out as the page opens, and are in it again on the way back.
 */
private val DEFAULT_LIBRARY_FOLDER_ORDER = listOf("stats", "playlists", "artists", "albums", "tracks", "genres")

@Composable
internal fun LibraryFoldersRoot(
    counts: List<Pair<LibraryFilter, Int>>,
    favorites: PlaylistSummary?,
    statsWeek: com.ikko.aura.viewmodel.PeriodStatsSnapshot,
    playlists: List<PlaylistSummary>,
    customArtworks: Map<Long, String>,
    tracksById: Map<String, Track>,
    tracks: List<Track>,
    artists: List<Artist>,
    albums: List<Album>,
    favoriteAlbums: List<Album>,
    favoritePlaylists: List<PlaylistSummary>,
    genres: List<GenreEntry>,
    onOpen: (LibraryFilter, Rect) -> Unit,
    onOpenStats: () -> Unit,
    folderOrder: List<String> = emptyList(),
    onReorderFolders: (List<String>) -> Unit = {},
    menuAnchors: LibraryMenuAnchors,
    scrollState: androidx.compose.foundation.ScrollState,
    /** For "Favoris" under the folders: an album or playlist opens by its trip, a long press on an album shows its sheet. */
    navController: androidx.navigation.NavHostController,
    onAlbumLongPress: (Album) -> Unit,
) {
    val u = designUnit()
    val isEnglish = LocalIsEnglish.current
    fun count(filter: LibraryFilter) = counts.firstOrNull { it.first == filter }?.second ?: 0
    val scrolls = rememberMenuScrolls(scrollState)
    val intFormat = remember(isEnglish) {
        java.text.NumberFormat.getIntegerInstance(if (isEnglish) java.util.Locale.US else java.util.Locale.FRANCE)
    }

    // Three of each, the first in the middle and on top.
    val statsTracks = remember(statsWeek.topTracks, favorites, tracksById, tracks) {
        val fromStats = statsWeek.topTracks.asSequence().map { it.track }.distinctBy { it.albumId }.take(3).toList()
        if (fromStats.size >= 3) fromStats
        else (fromStats + favorites?.trackIds.orEmpty().asSequence().mapNotNull { tracksById[it] } + tracks.asSequence())
            .distinctBy { it.albumId }
            .take(3)
            .toList()
    }
    val otherPlaylists = remember(playlists) { playlists.filter { !it.isFavorites && it.trackCount > 0 }.take(3) }
    val recentTracksSorted = remember(tracks) { tracks.sortedByDescending { it.addedAtSec } }
    val topArtists = remember(artists, albums, recentTracksSorted, statsWeek.topArtists) {
        val byKey = HashMap<String, Artist>(artists.size)
        for (a in artists) {
            val k = com.ikko.aura.reco.ArtistNames.primaryKey(a.name)
            if (k.isNotEmpty() && k !in byKey) byKey[k] = a
        }
        val picked = ArrayList<Artist>(3)
        val seen = HashSet<String>(4)
        fun tryAdd(rawName: String) {
            if (picked.size >= 3) return
            val k = com.ikko.aura.reco.ArtistNames.primaryKey(rawName)
            if (k.isEmpty() || !seen.add(k)) return
            byKey[k]?.let { picked.add(it) }
        }
        // Most recently added albums & tracks first (matching Albums and Morceaux folders),
        // then recent week's top artists, then library track count fallback.
        for (al in albums) {
            tryAdd(al.artist)
            if (picked.size >= 3) break
        }
        if (picked.size < 3) {
            for (t in recentTracksSorted) {
                tryAdd(t.artist)
                if (picked.size >= 3) break
            }
        }
        if (picked.size < 3) {
            for (a in statsWeek.topArtists) {
                tryAdd(a.name)
                if (picked.size >= 3) break
            }
        }
        if (picked.size < 3) {
            for (a in artists.sortedByDescending { it.trackCount }) {
                tryAdd(a.name)
                if (picked.size >= 3) break
            }
        }
        picked
    }
    val firstAlbums = remember(albums) { albums.take(3) }
    // The songs added last, of other records than the three the Albums folder shows.
    val songCovers = remember(recentTracksSorted, firstAlbums, statsTracks) {
        val shown = firstAlbums.mapTo(HashSet()) { it.id }
        statsTracks.forEach { shown.add(it.albumId) }
        recentTracksSorted.asSequence().filter { it.albumId !in shown }.distinctBy { it.albumId }.take(3).toList()
    }
    val genreCovers = remember(genres) {
        val seen = HashSet<Long>()
        genres.mapNotNull { genre -> genre.tracks.firstOrNull { seen.add(it.albumId) } }.take(3)
    }

    fun buildTrackCards(list: List<Track>, unit: Dp): List<@Composable BoxScope.(Dp) -> Unit> = list.map { track ->
        { side: Dp ->
            AlbumArt(
                uri = track.artworkUri, contentDescription = null, shape = RoundedCornerShape(unit * 24f), modifier = Modifier.fillMaxSize(),
                targetSizeDp = side, cacheKey = track.albumId.toString(),
            )
        }
    }

    val statsCards = remember(statsTracks, u) { buildTrackCards(statsTracks, u) }
    val statsCoverSig = remember(statsTracks) { LibraryFolderLayerKey.coverSignatureOf(statsTracks) }

    val playlistCards = remember(otherPlaylists, tracksById, customArtworks) {
        otherPlaylists.map<PlaylistSummary, @Composable BoxScope.(Dp) -> Unit> { playlist ->
            { _: Dp ->
                // Not playing: a mix's artwork that moves would be an animation behind a blur, at every frame.
                PlaylistSquareCover(playlist, tracksById, customArtworks[playlist.id], Modifier.fillMaxSize(), playing = false)
            }
        }
    }
    val playlistCoverSig = remember(otherPlaylists, tracksById, customArtworks) {
        var h = LibraryFolderLayerKey.coverSignatureOf(otherPlaylists)
        for (p in otherPlaylists) {
            h = 31 * h + (customArtworks[p.id]?.hashCode() ?: 0)
            val firstTrackId = p.trackIds.firstOrNull()
            h = 31 * h + (firstTrackId?.let { tracksById[it]?.artworkUri?.hashCode() } ?: 0)
        }
        h
    }

    val artistCards = remember(topArtists) {
        topArtists.map<Artist, @Composable BoxScope.(Dp) -> Unit> { artist ->
            { side: Dp -> ArtistCard(artist, side) }
        }
    }
    val artistCoverSig = remember(topArtists) { LibraryFolderLayerKey.coverSignatureOf(topArtists) }

    val albumCards = remember(firstAlbums, u) {
        firstAlbums.map<Album, @Composable BoxScope.(Dp) -> Unit> { album ->
            { side: Dp ->
                AlbumArt(
                    uri = album.artworkUri, contentDescription = null, shape = RoundedCornerShape(u * 24f), modifier = Modifier.fillMaxSize(),
                    targetSizeDp = side, cacheKey = album.id.toString(),
                )
            }
        }
    }
    val albumCoverSig = remember(firstAlbums) { LibraryFolderLayerKey.coverSignatureOf(firstAlbums) }

    val songCards = remember(songCovers, u) { buildTrackCards(songCovers, u) }
    val songCoverSig = remember(songCovers) { LibraryFolderLayerKey.coverSignatureOf(songCovers) }

    val genreCards = remember(genreCovers, u) { buildTrackCards(genreCovers, u) }
    val genreCoverSig = remember(genreCovers) { LibraryFolderLayerKey.coverSignatureOf(genreCovers) }

    fun many(n: Int, frOne: String, frMany: String, enOne: String, enMany: String) =
        "${intFormat.format(n)} ${if (isEnglish) (if (n == 1) enOne else enMany) else (if (n > 1) frMany else frOne)}"

    @Composable
    fun PageFolder(
        filter: LibraryFilter,
        modifier: Modifier,
        subtitle: String,
        icon: ImageVector,
        cards: List<@Composable BoxScope.(Dp) -> Unit>,
        coverSignature: Int,
        round: Boolean = false,
        dragging: Boolean = false,
        folderHeight: Dp = u * FOLDER_HEIGHT,
    ) {
        val bounds = remember { arrayOf(Rect.Zero) }
        val anchor = remember(filter, menuAnchors) { menuAnchors.anchors.getOrPut(filter) { HeroAnchor() } }
        val tripKey = libraryTripKey(filter)
        Folder(
            name = filterLabel(filter), subtitle = subtitle, icon = icon, cards = cards, coverSignature = coverSignature, round = round,
            dragging = dragging,
            tripKey = tripKey,
            anchor = anchor,
            folderHeight = folderHeight,
            modifier = modifier
                // Each folder steps back and clears from the touched one (the nearer first), and comes back from it.
                .heroRipple()
                .heroAnchor(tripKey, anchor)
                .onGloballyPositioned { bounds[0] = it.boundsInRoot(); menuAnchors.bounds[filter] = bounds[0] },
            onClick = remember(onOpen, filter) { { onOpen(filter, bounds[0]) } },
        )
    }

    // Statistiques opens like every other folder in the library: the whole menu ripples back from it
    // without flying text, and the translucent Statistiques page rises in its place.
    val hero = LocalHero.current
    val statsKey = com.ikko.aura.navigation.settingsTripKey("librarypage/stats")
    val statsAnchor = remember { HeroAnchor() }
    val statsSubtitle = remember(statsWeek.totalMs, isEnglish) {
        if (statsWeek.totalMs > 0L) {
            "${com.ikko.aura.viewmodel.ListeningStatsCalculator.formatListeningTime(statsWeek.totalMs)} · ${if (isEnglish) "7d" else "7 j"}"
        } else {
            if (isEnglish) "Your listening" else "Tes écoutes"
        }
    }
    val openStats = remember(statsKey, hero, onOpenStats) {
        {
            if (hero.begin(
                    key = statsKey, uri = null, cacheKey = null, cover = statsAnchor, radiusPx = 0f,
                    title = null, sub = null, drawCover = false,
                    window = com.ikko.aura.ui.components.WindowStart(com.ikko.aura.ui.components.WindowKind.Folder),
                )
            ) onOpenStats()
        }
    }

    val normalizedOrder = remember(folderOrder) {
        val valid = folderOrder.filter { it in DEFAULT_LIBRARY_FOLDER_ORDER }.distinct()
        valid + DEFAULT_LIBRARY_FOLDER_ORDER.filter { it !in valid }
    }
    var liveOrder by remember { mutableStateOf(normalizedOrder) }
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOriginPos by remember { mutableStateOf(Offset.Zero) }
    var dragTranslation by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(normalizedOrder) {
        if (draggingId == null) liveOrder = normalizedOrder
    }

    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val latestOnReorder by rememberUpdatedState(onReorderFolders)
    var gridWidthPx by remember { mutableFloatStateOf(0f) }
    val colGapPx = with(density) { (u * 22f).toPx() }
    val rowGapPx = with(density) { (u * FOLDER_GAP).toPx() }
    val gridRows = (liveOrder.size + 1) / 2
    val bottomPadDp = com.ikko.aura.ui.theme.LocalMiniPlayerTop.current + u * 22f
    val navBarBottomPx = androidx.compose.foundation.layout.WindowInsets.navigationBars.getBottom(density)
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    val cellHeightDp = if (com.ikko.aura.Edition.PUBLIC && navBarBottomPx > 0 && gridRows > 0) {
        val available = maxHeight - u * GRID_TOP - bottomPadDp - u * FOLDER_GAP * (gridRows - 1).coerceAtLeast(0)
        (available / gridRows).coerceIn(u * 204f, u * FOLDER_HEIGHT)
    } else {
        u * FOLDER_HEIGHT
    }
    val cellHeightPx = with(density) { cellHeightDp.toPx() }
    val cellWidthPx = ((gridWidthPx - colGapPx) * 0.5f).coerceAtLeast(0f)
    val cellWidthDp = with(density) { cellWidthPx.toDp() }
    val strideX = cellWidthPx + colGapPx
    val strideY = cellHeightPx + rowGapPx
    val gridHeightDp = cellHeightDp * gridRows + u * FOLDER_GAP * (gridRows - 1).coerceAtLeast(0)

    fun slotOffset(index: Int): Offset = Offset((index % 2) * strideX, (index / 2) * strideY)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scrollState, enabled = scrolls && draggingId == null, flingBehavior = com.ikko.aura.ui.components.rememberGlideFling())
            .padding(top = u * GRID_TOP, bottom = bottomPadDp)
            .padding(horizontal = u * PageHeader.MARGIN),
        verticalArrangement = Arrangement.spacedBy(u * FOLDER_GAP),
    ) {
        val latestStrideX by rememberUpdatedState(strideX)
        val latestStrideY by rememberUpdatedState(strideY)
        val latestCellW by rememberUpdatedState(cellWidthPx)
        val latestCellH by rememberUpdatedState(cellHeightPx)

        Box(
            Modifier
                .fillMaxWidth()
                .height(gridHeightDp)
                .onSizeChanged { gridWidthPx = it.width.toFloat() }
                .pointerInput(Unit) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { startPos ->
                            val sx = latestStrideX
                            val sy = latestStrideY
                            if (sx <= 0f || sy <= 0f) return@detectDragGesturesAfterLongPress
                            val col = (startPos.x / sx).toInt().coerceIn(0, 1)
                            val row = (startPos.y / sy).toInt().coerceIn(0, (liveOrder.size - 1) / 2)
                            val startIdx = (row * 2 + col).coerceIn(0, liveOrder.lastIndex)
                            val id = liveOrder.getOrNull(startIdx) ?: return@detectDragGesturesAfterLongPress
                            draggingId = id
                            dragOriginPos = Offset(col * sx, row * sy)
                            dragTranslation = Offset.Zero
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onDrag = { change, dragAmount ->
                            val activeId = draggingId ?: return@detectDragGesturesAfterLongPress
                            change.consume()
                            dragTranslation += dragAmount
                            val sx = latestStrideX.coerceAtLeast(1f)
                            val sy = latestStrideY.coerceAtLeast(1f)
                            val curPos = dragOriginPos + dragTranslation
                            val centerX = curPos.x + latestCellW * 0.5f
                            val centerY = curPos.y + latestCellH * 0.5f
                            val targetCol = (centerX / sx).toInt().coerceIn(0, 1)
                            val targetRow = (centerY / sy).toInt().coerceIn(0, (liveOrder.size - 1) / 2)
                            val targetIdx = (targetRow * 2 + targetCol).coerceIn(0, liveOrder.lastIndex)
                            val fromIdx = liveOrder.indexOf(activeId)
                            if (fromIdx >= 0 && targetIdx != fromIdx) {
                                val updated = liveOrder.toMutableList()
                                val moved = updated.removeAt(fromIdx)
                                updated.add(targetIdx, moved)
                                liveOrder = updated
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        },
                        onDragEnd = {
                            if (draggingId != null) {
                                draggingId = null
                                dragTranslation = Offset.Zero
                                latestOnReorder(liveOrder)
                            }
                        },
                        onDragCancel = {
                            if (draggingId != null) {
                                draggingId = null
                                dragTranslation = Offset.Zero
                                latestOnReorder(liveOrder)
                            }
                        },
                    )
                },
        ) {
            if (cellWidthPx > 0f) {
                for (id in DEFAULT_LIBRARY_FOLDER_ORDER) {
                    key(id) {
                        val slotIndex = liveOrder.indexOf(id).coerceAtLeast(0)
                        val isDragging = draggingId == id
                        val posAnim = remember { Animatable(slotOffset(slotIndex), Offset.VectorConverter) }
                        var initialized by remember { mutableStateOf(false) }

                        LaunchedEffect(slotIndex, isDragging, strideX, strideY) {
                            val target = slotOffset(slotIndex)
                            if (!initialized) {
                                posAnim.snapTo(target)
                                initialized = true
                            } else if (!isDragging) {
                                posAnim.animateTo(
                                    targetValue = target,
                                    animationSpec = spring(dampingRatio = 0.80f, stiffness = 500f),
                                )
                            }
                        }
                        LaunchedEffect(isDragging, dragOriginPos, dragTranslation) {
                            if (isDragging) {
                                posAnim.snapTo(dragOriginPos + dragTranslation)
                            }
                        }

                        val itemModifier = Modifier
                            .width(cellWidthDp)
                            .zIndex(if (isDragging) 10f else 0f)
                            .offset {
                                val p = posAnim.value
                                IntOffset(p.x.roundToInt(), p.y.roundToInt())
                            }

                        when (id) {
                            "stats" -> Folder(
                                name = t("Statistiques", "Stats"), subtitle = statsSubtitle, icon = CupertinoIcons.ChartBar,
                                cards = statsCards, coverSignature = statsCoverSig,
                                dragging = isDragging,
                                tripKey = statsKey,
                                anchor = statsAnchor,
                                folderHeight = cellHeightDp,
                                modifier = itemModifier.heroRipple().heroAnchor(statsKey, statsAnchor),
                                onClick = openStats,
                            )
                            "playlists" -> PageFolder(
                                LibraryFilter.PLAYLISTS, itemModifier, many(count(LibraryFilter.PLAYLISTS), "playlist", "playlists", "playlist", "playlists"), CupertinoIcons.PlaylistMusic,
                                playlistCards, playlistCoverSig, dragging = isDragging, folderHeight = cellHeightDp,
                            )
                            "artists" -> PageFolder(
                                LibraryFilter.ARTISTS, itemModifier, many(count(LibraryFilter.ARTISTS), "artiste", "artistes", "artist", "artists"), CupertinoIcons.PersonFilled,
                                artistCards, artistCoverSig, round = true, dragging = isDragging, folderHeight = cellHeightDp,
                            )
                            "albums" -> PageFolder(
                                LibraryFilter.ALBUMS, itemModifier, many(count(LibraryFilter.ALBUMS), "album", "albums", "album", "albums"), CupertinoIcons.AlbumFilled,
                                albumCards, albumCoverSig, dragging = isDragging, folderHeight = cellHeightDp,
                            )
                            "tracks" -> PageFolder(
                                LibraryFilter.TRACKS, itemModifier, many(count(LibraryFilter.TRACKS), "titre", "titres", "song", "songs"), CupertinoIcons.MusicNote,
                                songCards, songCoverSig, dragging = isDragging, folderHeight = cellHeightDp,
                            )
                            "genres" -> PageFolder(
                                LibraryFilter.GENRES, itemModifier, many(count(LibraryFilter.GENRES), "genre", "genres", "genre", "genres"), CupertinoIcons.Headphones,
                                genreCards, genreCoverSig, dragging = isDragging, folderHeight = cellHeightDp,
                            )
                        }
                    }
                }
            }
        }
        // Favourite albums and favourite playlists, under the folders (the column already has the page's margins and the folders' gap above).
        if (favoriteAlbums.isNotEmpty() || favoritePlaylists.isNotEmpty()) {
            LibraryFavoritesSection(
                favoriteAlbums = favoriteAlbums,
                favoritePlaylists = favoritePlaylists,
                customArtworks = customArtworks,
                tracksById = tracksById,
                navController = navController,
                onAlbumLongPress = onAlbumLongPress,
                topGap = u * (54f - FOLDER_GAP),
                inset = 0.dp,
            )
        }
    }
    }
}

/** One folder: the back leaf and the covers standing in it (what the front blurs), then the front with its name, its count and its glyph. */
@Composable
private fun Folder(
    name: String,
    subtitle: String,
    icon: ImageVector,
    cards: List<@Composable BoxScope.(Dp) -> Unit>,
    coverSignature: Int,
    modifier: Modifier,
    onClick: () -> Unit,
    round: Boolean = false,
    dragging: Boolean = false,
    /** Hero trip key of the page this folder opens, so its covers stay out until the page starts closing. */
    tripKey: String? = null,
    /** Where it is, for the window its page opens in. */
    anchor: HeroAnchor? = null,
    /** For the words that travel to the page of what the folder opens. */
    titleModifier: Modifier = Modifier,
    subModifier: Modifier = Modifier,
    folderHeight: Dp = designUnit() * FOLDER_HEIGHT,
) {
    val u = designUnit()
    val density = LocalDensity.current
    val ink = com.ikko.aura.ui.theme.rememberListInk()
    val hScale = (folderHeight / (u * FOLDER_HEIGHT)).coerceIn(0.75f, 1f)
    val back = remember(u, density, hScale) {
        with(density) { FolderShape(highTop = (u * 20f * hScale).toPx(), lowTop = (u * 48f * hScale).toPx(), tabLeft = false, corner = (u * 36f).toPx()) }
    }
    val front = remember(u, density, hScale) {
        with(density) { FolderShape(highTop = (u * 108f * hScale).toPx(), lowTop = (u * 134f * hScale).toPx(), tabLeft = true, corner = (u * 36f).toPx()) }
    }
    val hero = LocalHero.current
    // Its page is open, or one opened from it: until everything is back. The covers went in as a page opened over the folder's own, unseen, and
    // the folder, kept on the GPU while it is out of sight, was made again at every frame of that opening.
    val busy by remember(hero, tripKey) {
        val was = booleanArrayOf(false)
        derivedStateOf {
            was[0] = tripKey != null && hero.phase != HeroPhase.Idle && (was[0] || hero.key == tripKey)
            was[0]
        }
    }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    // Covers only fan out while dragging/reordering a folder — not when tapping to open it.
    val out = animateFloatAsState(
        targetValue = if (dragging) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 320f),
        label = "folder-cards",
    )
    // What the front blurs: the back leaf and the covers, kept as a layer of their own, and the same layer drawn again, small and blurred, in the
    // front. The background is not in it (it moves thirty times a second): it shows through the front, lifted (see [frontLift]). Neither layer cares
    // where the folder is on the screen: the glass's own backdrop works it out from that, and was made again for the six of them at every frame of a
    // swipe between the pages (43 % of the frames late).
    val inside = rememberGraphicsLayer()
    val frost = rememberGraphicsLayer()
    val cardLayer = rememberGraphicsLayer()
    remember(cardLayer) {
        // Offscreen materializes the recorded DisplayList into a persistent GPU texture (HardwareLayer),
        // so swiping Home <-> Library blits 6 cached textures (<0.3ms) instead of re-running 18 rotated
        // Offscreen card layers + 6 BlurEffects + 6 Bézier clipPaths on every swipe frame.
        cardLayer.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
        true
    }
    com.ikko.aura.ui.components.KeepWhileOutOfSight(cardLayer, busy)
    val layerTracker = remember { com.ikko.aura.ui.components.FolderLayerTracker() }
    val lastInsideKey = remember(inside, u, density) { arrayOfNulls<LibraryFolderLayerKey>(1) }
    val frostSize = remember(frost, u, density) { arrayOfNulls<IntSize>(1) }
    val lastCardKey = remember(cardLayer, u, density) { arrayOfNulls<LibraryFolderLayerKey>(1) }
    val takenFor = remember(cardLayer, u, density) { intArrayOf(-1) }
    val cardMetaSig = remember(name, subtitle, ink.title, ink.secondary) {
        var h = name.hashCode()
        h = 31 * h + subtitle.hashCode()
        h = 31 * h + ink.title.hashCode()
        h = 31 * h + ink.secondary.hashCode()
        h
    }
    // Goes over with the background, in the same time: read where it is drawn, under the folder's picture.
    val lift = overWithBackground(frontLift(ink.secondary), hero)
    val headroomPx = with(density) { (u * FOLDER_HEADROOM).roundToPx() }.toFloat()
    val liftMask = remember(front) { arrayOfNulls<FolderLiftMask>(1) }
    val liftSize = remember(front) { arrayOf(Size.Unspecified) }
    val blurPx = with(density) { 16.dp.toPx() } * FRONT_SCALE
    remember(frost, blurPx) {
        frost.renderEffect = BlurEffect(blurPx, blurPx, TileMode.Clamp)
        frost.colorFilter = ColorFilter.colorMatrix(
            ColorMatrix().apply {
                setToSaturation(1.5f)
                for (row in 0..2) for (column in 0..2) this[row, column] *= FRONT_LIGHT
            },
        )
        frost.alpha = FRONT_COVERS
        true
    }
    val pressDepth = animateFloatAsState(
        targetValue = when {
            dragging -> 1.045f
            pressed -> 0.955f
            else -> 1f
        },
        animationSpec = if (pressed && !dragging) spring(dampingRatio = 1f, stiffness = 1200f) else spring(dampingRatio = 0.58f, stiffness = 440f),
        label = "folder-press-depth",
    )
    // What the window its page opens in draws it with (see WindowFolder): the same pictures, put together there.
    val parts = remember(u, density, back, front) { FolderParts(with(density) { u.toPx() }, back, front, density, FOLDER_LOOK) }
    parts.pictures = FOLDER_LOOK.spots.map { rememberGraphicsLayer() }
    parts.words = rememberGraphicsLayer()
    parts.frost = rememberGraphicsLayer()
    parts.shown = cards.size
    parts.out = out
    parts.down = pressDepth
    parts.lift = lift
    remember(parts.frost, blurPx) { parts.frost?.frosted(blurPx); true }
    if (tripKey != null) androidx.compose.runtime.DisposableEffect(hero, tripKey, parts) {
        hero.window.folders[tripKey] = parts
        onDispose { if (hero.window.folders[tripKey] === parts) hero.window.folders.remove(tripKey) }
    }
    Box(
        modifier
            .height(folderHeight)
            .graphicsLayer {
                val s = pressDepth.value
                scaleX = s
                scaleY = s
            }
            .clickable(interactionSource = source, indication = null, enabled = !dragging) { onClick() }
            // Kept as one cached GraphicsLayer picture, re-recorded only when something inside actually changes.
            // Eliminates 6 per-frame saveLayer FBO switches + Bézier clipPaths + text/icon redraws during swipes.
            // Taller than the folder by FOLDER_HEADROOM so rising covers at the top of their spring are never clipped.
            .headroom(u * FOLDER_HEADROOM)
            .drawWithContent {
                val w = size.width.toInt()
                val h = size.height.toInt()
                if (w > 0 && h > 0 && tripKey != null && anchor != null && hero.window.stands(tripKey, anchor)) {
                    // The window is the folder for now: its pictures are kept up for it, and nothing of it is drawn here.
                    // Once: drawn again at each step of its covers, it had the whole library behind the window drawn again with it.
                    if (takenFor[0] != hero.window.round) {
                        takenFor[0] = hero.window.round
                        parts.hold(true)
                        // On folder CLOSE (returning), parts.words & parts.frost are already recorded and cardLayer
                        // is not drawn while stands==true: skip redundant full cardLayer + frost BlurEffect re-record.
                        val partsReady = parts.words?.let { !it.isReleased && it.size.width > 0 } == true &&
                            parts.frost?.let { !it.isReleased && it.size.width > 0 } == true
                        if (!partsReady || hero.window.opens) {
                            lastInsideKey[0] = null
                            cardLayer.record { this@drawWithContent.drawContent() }
                            lastCardKey[0] = null
                        }
                    }
                } else if (w > 0 && h > 0) {
                    parts.hold(false)
                    val key = LibraryFolderLayerKey(
                        width = w,
                        height = h,
                        outProgress = out.value,
                        coverSignature = 31 * coverSignature + cardMetaSig,
                        dirtyVersion = layerTracker.version,
                    )
                    if (lastCardKey[0] != key) {
                        // Force inside & frost to re-record fresh inside this pass so evicted GPU textures are never baked into cardLayer.
                        lastInsideKey[0] = null
                        cardLayer.record { this@drawWithContent.drawContent() }
                        lastCardKey[0] = key
                    }
                    val folder = Size(size.width, size.height - headroomPx)
                    if (liftSize[0] != folder) {
                        liftMask[0] = FolderLiftMaskCache.get(front, folder, layoutDirection, this)
                        liftSize[0] = folder
                    }
                    withTransform({ translate(0f, headroomPx); scale(1f, 1f - 0.035f * out.value, pivot = Offset(0f, folder.height)) }) {
                        liftMask[0]?.let { mask ->
                            drawImage(
                                image = mask.bitmap,
                                dstOffset = IntOffset(0, mask.topPx),
                                dstSize = IntSize(mask.widthPx, mask.heightPx),
                                colorFilter = ColorFilter.tint(lift.value, androidx.compose.ui.graphics.BlendMode.Modulate),
                            )
                        }
                    }
                    drawLayer(cardLayer)
                }
            }
            .padding(top = u * FOLDER_HEADROOM),
    ) {
        Box(
            Modifier.fillMaxSize().drawWithContent {
                val w = size.width.toInt()
                val h = size.height.toInt()
                if (w > 0 && h > 0) {
                    val key = LibraryFolderLayerKey(
                        width = w,
                        height = h,
                        outProgress = out.value,
                        coverSignature = coverSignature,
                        dirtyVersion = layerTracker.version,
                    )
                    if (lastInsideKey[0] != key) {
                        inside.record { this@drawWithContent.drawContent() }
                        // The front's picture of the same covers, small, drawn from them directly: drawn through the layer above (a layer
                        // drawn into another), the blurred one came out empty and the covers were seen sharp through the front.
                        val small = IntSize((w * FRONT_SCALE).toInt().coerceAtLeast(1), (h * FRONT_SCALE).toInt().coerceAtLeast(1))
                        frost.record(small) { scale(FRONT_SCALE, FRONT_SCALE, pivot = Offset.Zero) { this@drawWithContent.drawContent() } }
                        frostSize[0] = small
                        lastInsideKey[0] = key
                    }
                    // Not under the front: there only the blurred picture of the covers is seen. Drawn under it too, the sharp covers came
                    // through wherever the blur thins out (their edges, their borders) and the folder looked blurred in a strip only.
                    val frontPath = (front.createOutline(size, layoutDirection, this) as Outline.Generic).path
                    val give = 1f - 0.035f * out.value
                    withTransform({ scale(1f, give, pivot = Offset(0f, size.height)) }) {
                        clipPath(frontPath, ClipOp.Difference) {
                            withTransform({ scale(1f, 1f / give, pivot = Offset(0f, size.height)) }) { drawLayer(inside) }
                        }
                    }
                }
            },
        ) {
            androidx.compose.runtime.CompositionLocalProvider(
                com.ikko.aura.ui.components.LocalFolderLayerTracker provides layerTracker,
            ) {
            Box(Modifier.fillMaxSize().drawBehind { drawOutline(back.createOutline(size, layoutDirection, this), FolderBack) })
            // Where each cover stands, from the one at the back to the one on top (see FolderLook).
            val look = FOLDER_LOOK
            for ((index, spot) in look.spots.withIndex()) {
                val card = cards.getOrNull(spot.card) ?: continue
                val picture = parts.pictures[index]
                val shape = if (round || spot.disc) CircleShape else RoundedCornerShape(u * 24f)
                val pad = 4f
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .offset(x = u * spot.x, y = u * (spot.top - pad))
                        .requiredSize(u * (spot.side + pad * 2f))
                        .graphicsLayer {
                            // Out of the folder: up, and as its look has it, further apart and more tilted.
                            // Offscreen with transparent padding lets the GPU rotate a filtered texture so
                            // tilted side cards keep smooth anti-aliased edges instead of jagged clip borders.
                            val p = out.value
                            val rot = spot.tilt + spot.turn * p
                            compositingStrategy = CompositingStrategy.Auto
                            translationY = -(u * spot.rise).toPx() * p
                            translationX = (u * spot.slide).toPx() * p
                            rotationZ = rot
                            val grow = 1f + 0.04f * p
                            scaleX = grow
                            scaleY = grow
                        }
                        .drawWithContent {
                            picture.record { this@drawWithContent.drawContent() }
                            drawLayer(picture)
                        }
                        .padding(u * pad)
                        .clip(shape)
                        .background(if (spot.disc) Color(0xFF0E0E10) else com.ikko.aura.ui.components.liftedPageColour())
                        .border(u * 1.0f, Color.White.copy(alpha = if (spot.disc) 0.12f else 0.18f), shape),
                ) {
                    if (spot.disc) Record(u * spot.side) { card(u * spot.side) } else card(u * spot.side)
                }
            }
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // The front gives a little under the finger, as a cover being opened.
                    scaleY = 1f - 0.035f * out.value
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                }
                .drawWithCache {
                    val path = (front.createOutline(size, layoutDirection, this) as Outline.Generic).path
                    val small = IntSize(
                        (size.width * FRONT_SCALE).toInt().coerceAtLeast(1), (size.height * FRONT_SCALE).toInt().coerceAtLeast(1),
                    )
                    onDrawBehind {
                        // Read so the front is drawn again whenever the covers are (see the frost's recording, with the covers').
                        out.value; layerTracker.version
                        val recorded = frostSize[0] ?: small
                        clipPath(path) {
                            scale(size.width / recorded.width, size.height / recorded.height, pivot = Offset.Zero) { drawLayer(frost) }
                        }
                    }
                }
                // The lit edge of the app's glass, measured over the front's own height: along its top (the tab and its step) and, fainter, its foot. (The
                // pills' own, measured over the whole folder, had faded out by the front's top.)
                .drawWithCache {
                    val outline = front.createOutline(size, layoutDirection, this)
                    val from = (u * 108f).toPx()
                    val light = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.20f),
                        0.22f to Color.White.copy(alpha = 0.06f),
                        0.55f to Color.White.copy(alpha = 0.02f),
                        1f to Color.White.copy(alpha = 0.10f),
                        startY = from, endY = size.height,
                    )
                    val line = Stroke(width = 0.75.dp.toPx())
                    onDrawBehind { drawOutline(outline, light, style = line) }
                },
        ) {
            val words = parts.words
            Box(
                Modifier.fillMaxSize().drawWithContent {
                    if (words == null) drawContent()
                    else {
                        words.record { this@drawWithContent.drawContent() }
                        drawLayer(words)
                    }
                },
            ) {
            com.ikko.aura.ui.components.WordsOnFoot(
                com.ikko.aura.ui.components.CardWordsSize.FOLDER_NAME, com.ikko.aura.ui.components.CardWordsSize.FOLDER_SUB,
                Modifier.align(Alignment.BottomStart).padding(start = u * 30f, end = u * 112f),
            ) {
                Text(name, color = ink.title, style = folderTitleStyle(), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = titleModifier)
                Text(subtitle, color = ink.secondary, style = folderSubStyle(), maxLines = 1, modifier = subModifier)
            }
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = u * 30f, bottom = u * 24f)
                    .size(u * 70f)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = Color.White.copy(alpha = 0.92f), modifier = Modifier.size(u * 36f)) }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.layer.GraphicsLayer.frosted(blurPx: Float) {
    renderEffect = BlurEffect(blurPx, blurPx, TileMode.Clamp)
    colorFilter = ColorFilter.colorMatrix(
        ColorMatrix().apply {
            setToSaturation(1.5f)
            for (row in 0..2) for (column in 0..2) this[row, column] *= FRONT_LIGHT
        },
    )
    alpha = FRONT_COVERS
}

/** The pieces of a [Folder], as the window its page opens in draws them. */
private class FolderParts(
    private val u: Float,
    private val back: FolderShape,
    private val front: FolderShape,
    private val density: Density,
    private val look: FolderLook,
) : com.ikko.aura.ui.components.WindowFolder() {
    var pictures: List<androidx.compose.ui.graphics.layer.GraphicsLayer> = emptyList()
    var words: androidx.compose.ui.graphics.layer.GraphicsLayer? = null
    var frost: androidx.compose.ui.graphics.layer.GraphicsLayer? = null
    var shown = 0
    var out: androidx.compose.runtime.State<Float>? = null
    var down: androidx.compose.runtime.State<Float>? = null
    var lift: androidx.compose.runtime.State<Color>? = null

    override val height = u * FOLDER_HEIGHT
    override val top = back.highTop
    override val step = back.lowTop - back.highTop
    override val corner = back.corner
    override fun fan(): Float = out?.value ?: 0f
    override fun depth(): Float = down?.value ?: 1f

    private val frontPath = Path()
    private var frostedAt = Float.NaN
    private var lightHigh = Float.NaN
    private var lightBrush: Brush? = null
    private val line = Stroke(width = with(density) { 0.75.dp.toPx() })

    /** As they stand in the folder (see the covers of [Folder]). */
    private fun androidx.compose.ui.graphics.drawscope.DrawScope.cards(fan: Float) {
        val middle = (folderWidth ?: return) / 2f
        for ((index, spot) in look.spots.withIndex()) {
            if (spot.card >= shown) continue
            val picture = pictures.getOrNull(index) ?: continue
            if (picture.isReleased || picture.size.width <= 0) continue
            val side = picture.size.width.toFloat()
            val grow = 1f + 0.04f * fan
            val centre = Offset(side / 2f, picture.size.height / 2f)
            withTransform({
                translate(middle + u * spot.x - side / 2f + u * spot.slide * fan, u * (spot.top - 4f) - u * spot.rise * fan)
                rotate(spot.tilt + spot.turn * fan, centre)
                scale(grow, grow, centre)
            }) { drawLayer(picture) }
        }
    }

    private val folderWidth: Float? get() = words?.takeIf { !it.isReleased && it.size.width > 0 }?.size?.width?.toFloat()

    private val frontTopPath = Path()
    private var frontPathWidth = Float.NaN
    private var frontPathFan = Float.NaN

    /**
     * Its top comes down a little as the covers go out, as under the finger; kept at two fixed heights
     * ([frontPath] at resting [height] with rounded bottom corners, and [frontTopPath] extending past
     * [height] by [front.corner] so its sides go straight to [seam] when [tall] > [height]) so Skia
     * caches the Bézier masks once instead of re-rasterizing on every frame of folder open/close.
     */
    private fun shapeAtRest(width: Float, fan: Float) {
        if (frontPathWidth == width && frontPathFan == fan) return
        frontPathWidth = width
        frontPathFan = fan
        val give = 0.035f * fan
        val top = front.highTop + (height - front.highTop) * give
        val low = front.lowTop + (height - front.lowTop) * give
        frontPath.rewind()
        frontPath.folder(Rect(0f, 0f, width, height), top, low - top, tabLeft = true, corner = front.corner)
        frontTopPath.rewind()
        frontTopPath.folder(Rect(0f, 0f, width, height + front.corner), top, low - top, tabLeft = true, corner = front.corner)
    }

    override fun androidx.compose.ui.graphics.drawscope.DrawScope.covers(fan: Float) = cards(fan)

    override fun androidx.compose.ui.graphics.drawscope.DrawScope.inside(fan: Float, tall: Float, words: Float) {
        val width = folderWidth ?: return
        val high = kotlin.math.max(tall, height)
        val stretched = high > height + 1f
        shapeAtRest(width, fan)
        val activeTopPath = if (stretched) frontTopPath else frontPath
        // Not under the front, which has them blurred (see [Folder]). Both back and covers live within 0..height.
        clipPath(activeTopPath, ClipOp.Difference) {
            drawRect(FolderBack, Offset(0f, top), Size(width, height - top))
            cards(fan)
        }
        val glass = frost?.takeIf { !it.isReleased }
        val seam = (height - 1f).coerceAtLeast(0f)
        // Top resting section uses the cached constant-size frontPath/frontTopPath (zero per-frame CPU path mask re-rasterization).
        if (!stretched) {
            clipPath(frontPath) {
                lift?.let { drawRect(it.value, Offset(0f, front.highTop), Size(width, height - front.highTop)) }
                if (glass != null) {
                    frosted(glass, width, fan)
                    scale(width / glass.size.width, height / glass.size.height, Offset.Zero) { drawLayer(glass) }
                }
            }
        } else {
            clipRect(0f, 0f, width, seam) {
                clipPath(frontTopPath) {
                    lift?.let { drawRect(it.value, Offset(0f, front.highTop), Size(width, seam - front.highTop)) }
                    if (glass != null) {
                        frosted(glass, width, fan)
                        scale(width / glass.size.width, height / glass.size.height, Offset.Zero) { drawLayer(glass) }
                    }
                }
            }
            // Extended lower body below [seam]: plain hardware rects (outer bottom rounded corners are clipped by folderClip).
            lift?.let { drawRect(it.value, Offset(0f, seam), Size(width, high - seam)) }
            if (glass != null) {
                drawRect(FROSTED_BACK, Offset(0f, seam), Size(width, high - seam))
            }
        }
        val light = lightBrush?.takeIf { lightHigh == high } ?: run {
            val from = u * 108f
            val span = height - from
            fun at(y: Float) = ((y - from) / (high - from)).coerceIn(0f, 1f)
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.20f),
                at(from + span * 0.22f) to Color.White.copy(alpha = 0.06f),
                at(from + span * 0.55f) to Color.White.copy(alpha = 0.02f),
                at(high - span * 0.45f) to Color.White.copy(alpha = 0.02f),
                1f to Color.White.copy(alpha = 0.10f),
                startY = from, endY = high,
            ).also {
                lightHigh = high
                lightBrush = it
            }
        }
        if (!stretched) {
            drawPath(frontPath, light, style = line)
        } else {
            clipRect(0f, 0f, width, seam) { drawPath(frontTopPath, light, style = line) }
            val strokeW = line.width
            drawLine(light, Offset(strokeW * 0.5f, seam), Offset(strokeW * 0.5f, high), strokeWidth = strokeW)
            drawLine(light, Offset(width - strokeW * 0.5f, seam), Offset(width - strokeW * 0.5f, high), strokeWidth = strokeW)
        }
        val said = this@FolderParts.words
        if (words > 0f && said != null && !said.isReleased) {
            said.alpha = words
            drawLayer(said)
        }
    }

    /** The covers behind the front, recorded once at fixed resting folder size; below [height], the back is flat [FROSTED_BACK]. */
    private fun androidx.compose.ui.graphics.drawscope.DrawScope.frosted(glass: androidx.compose.ui.graphics.layer.GraphicsLayer, width: Float, fan: Float) {
        val small = IntSize((width * FRONT_SCALE).toInt().coerceAtLeast(1), (height * FRONT_SCALE).toInt().coerceAtLeast(1))
        if (frostedAt == fan && glass.size == small) return
        frostedAt = fan
        val outline = back.createOutline(Size(width, height), layoutDirection, this)
        val cut = (height - corner).coerceAtLeast(0f)
        glass.record(small) {
            scale(FRONT_SCALE, FRONT_SCALE, pivot = Offset.Zero) {
                clipRect(0f, 0f, width, cut) { drawOutline(outline, FolderBack) }
                drawRect(FolderBack, Offset(0f, cut), Size(width, height - cut))
                cards(fan)
            }
        }
    }

    private var held = false

    /** While the window stands for it, its covers, its frost blur and its words are kept as pictures: turned and made larger as they are, not made again at each size. */
    fun hold(on: Boolean) {
        if (held == on) return
        held = on
        val kept = if (on) androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen else androidx.compose.ui.graphics.layer.CompositingStrategy.Auto
        for (picture in pictures) if (!picture.isReleased) picture.compositingStrategy = kept
        words?.takeIf { !it.isReleased }?.compositingStrategy = kept
        frost?.takeIf { !it.isReleased }?.compositingStrategy = kept
    }
}

private class FolderLiftMask(
    val bitmap: androidx.compose.ui.graphics.ImageBitmap,
    val topPx: Int,
    val widthPx: Int,
    val heightPx: Int,
)

/**
 * Shared GPU-uploaded white alpha mask for the folder front lip ([FolderShape]).
 * All 6 folders share the exact same front silhouette size (~490x148px = ~280 KB total), so drawing the
 * mask with [androidx.compose.ui.graphics.BlendMode.Modulate] tint avoids 60 Skia CPU Bézier path mask
 * rasterizations + texture uploads per Home <-> Library swipe while keeping track color fades 100% live.
 */
private object FolderLiftMaskCache {
    private const val MAX_ENTRIES = 4
    private val map = object : LinkedHashMap<Long, FolderLiftMask>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, FolderLiftMask>?) = size > MAX_ENTRIES
    }

    init {
        com.ikko.aura.util.MemoryTrim.register(
            onPressure = { synchronized(map) { map.clear() } },
            onHidden = { },
        )
    }

    fun get(
        front: FolderShape,
        folder: Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: Density,
    ): FolderLiftMask? {
        val w = folder.width.roundToInt().coerceAtLeast(1)
        val h = folder.height.roundToInt().coerceAtLeast(1)
        val top = front.highTop.toInt().coerceIn(0, (h - 1).coerceAtLeast(0))
        val bh = (h - top).coerceAtLeast(1)
        val key = (w.toLong() shl 32) or (h.toLong() shl 16) or (top.toLong() shl 1) or (if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) 1L else 0L)
        synchronized(map) { map[key]?.let { return it } }
        val composePath = (front.createOutline(folder, layoutDirection, density) as? Outline.Generic)?.path ?: return null
        val androidPath = composePath.asAndroidPath()
        val bmp = android.graphics.Bitmap.createBitmap(w, bh, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        c.translate(0f, -top.toFloat())
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            style = android.graphics.Paint.Style.FILL
        }
        c.drawPath(androidPath, paint)
        bmp.prepareToDraw()
        val mask = FolderLiftMask(bmp.asImageBitmap(), top, w, bh)
        synchronized(map) { map[key] = mask }
        return mask
    }
}

/** The room over a folder in its picture, in design px: more than the covers ever rise past its top (the spring's overshoot included). */
private const val FOLDER_HEADROOM = 28f

/** Makes what is inside [extra] taller than this place, the surplus above it: nothing around moves. */
private fun Modifier.headroom(extra: Dp): Modifier = this.layout { measurable, constraints ->
    val surplus = extra.roundToPx()
    val placeable = measurable.measure(
        constraints.copy(minHeight = constraints.minHeight + surplus, maxHeight = constraints.maxHeight + surplus),
    )
    layout(placeable.width, placeable.height - surplus) { placeable.place(0, -surplus) }
}

@Composable
private fun folderTitleStyle(): TextStyle =
    TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = designSp(com.ikko.aura.ui.components.TextScale.NAME), lineHeight = designSp(50f))

@Composable
private fun folderSubStyle(): TextStyle = TextStyle(
    fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(com.ikko.aura.ui.components.TextScale.SUB), lineHeight = designSp(42f), fontFeatureSettings = "tnum",
)

/**
 * Whether a menu that may fit on the screen has anything to scroll. While it has not, it must not take the vertical drag: what a scroll is given it
 * passes up, and the header above hides on any of it, moved or not.
 */
@Composable
internal fun rememberMenuScrolls(state: androidx.compose.foundation.ScrollState): Boolean {
    val scrolls by remember(state) { derivedStateOf { state.maxValue > 0 && state.maxValue != Int.MAX_VALUE } }
    return scrolls
}

/** The front's blur is run on a third of the side: it hides it. */
private const val FRONT_SCALE = 0.33f

/** An artist's photo, or their first letter while there is none. */
@Composable
private fun BoxScope.ArtistCard(artist: Artist, side: Dp) {
    Text(
        artist.name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#",
        color = Color(0xFFC4C4CD), fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = designSp(64f),
        modifier = Modifier.align(Alignment.Center),
    )
    val photo = com.ikko.aura.data.rememberArtistImage(artist.name)
    val folderTracker = com.ikko.aura.ui.components.LocalFolderLayerTracker.current
    if (folderTracker != null) {
        remember(photo) {
            folderTracker.markDirty()
            true
        }
    }
    photo?.let { resolved ->
        AlbumArt(
            uri = resolved, contentDescription = artist.name, shape = CircleShape, modifier = Modifier.fillMaxSize(),
            targetSizeDp = side, cacheKey = resolved.toString(),
        )
    }
}

/**
 * [target], gone over to as the background is: in the same time, and at once under a window, where the background changes at once too. Fading
 * there, out of sight, the six folders had the whole list under the window drawn again at every frame of the way back from a song just started.
 */
@Composable
private fun overWithBackground(target: Color, hero: com.ikko.aura.ui.components.HeroState): androidx.compose.runtime.State<Color> {
    val shown = remember { androidx.compose.animation.Animatable(target) }
    val wanted = androidx.compose.runtime.rememberUpdatedState(target)
    LaunchedEffect(hero) {
        androidx.compose.runtime.snapshotFlow { wanted.value to (hero.window.snapsBackground && hero.window.moving) }.collectLatest { (colour, atOnce) ->
            if (shown.value == colour) return@collectLatest
            if (atOnce) shown.snapTo(colour)
            else shown.animateTo(colour, androidx.compose.animation.core.tween(com.ikko.aura.ui.components.MeshFade.TRACK))
        }
    }
    return shown.asState()
}
