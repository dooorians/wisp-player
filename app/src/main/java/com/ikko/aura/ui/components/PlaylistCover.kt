package com.ikko.aura.ui.components

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ikko.aura.data.model.Track
import com.ikko.aura.data.playlist.PlaylistSummary
import com.ikko.aura.ui.theme.CupertinoIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val playlistCustomArtCache = LruCache<String, Bitmap>(8).also { cache ->
    com.ikko.aura.util.MemoryTrim.register(onPressure = { cache.evictAll() })
}

/** In-memory cache of downsampled mix cover bitmaps to avoid decoding 1600x1600 images synchronously on UI thread. */
object MixCoverCache {
    private val images = java.util.concurrent.ConcurrentHashMap<Int, androidx.compose.ui.graphics.ImageBitmap>()

    fun peek(resId: Int): androidx.compose.ui.graphics.ImageBitmap? = images[resId]

    fun get(context: android.content.Context, resId: Int): androidx.compose.ui.graphics.ImageBitmap? {
        val cached = images[resId]
        if (cached != null) return cached
        return runCatching {
            val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = 3 }
            android.graphics.BitmapFactory.decodeResource(context.resources, resId, options)
                ?.also { it.prepareToDraw() }
                ?.asImageBitmap()
        }.getOrNull()?.also { images[resId] = it }
    }
}

/**
 * The mixes' covers as their own page draws them (a bitmap at half the file's size, which its palette is read from): decoded once, after the
 * first frame (see MainActivity), instead of in the frame that opens the page, where the decode took about 60 ms of the main thread.
 * A page opened before that has its cover decoded on the spot, as it always was.
 */
object MixPageArtCache {
    private val bitmaps = java.util.concurrent.ConcurrentHashMap<Int, Bitmap>()
    private val fullBitmaps = java.util.concurrent.ConcurrentHashMap<Int, Bitmap>()
    private val fadedHeroBitmaps = java.util.concurrent.ConcurrentHashMap<Int, Bitmap>()

    fun peek(resId: Int): Bitmap? = bitmaps[resId]

    fun peekFadedHero(resId: Int): Bitmap? = fadedHeroBitmaps[resId]

    /**
     * The large picture of a mix's page, already melting into that page's colours ([theme], the one of its cover): made once, off the main thread,
     * so the page draws one image and needs no layer to fade it.
     */
    fun getFadedHero(context: android.content.Context, resId: Int, theme: AlbumTheme): Bitmap? {
        fadedHeroBitmaps[resId]?.let { return it }
        val out = getFull(context, resId)?.let { PhotoFoot.bake(it, theme) } ?: return null
        out.prepareToDraw()
        return fadedHeroBitmaps.putIfAbsent(resId, out) ?: out
    }

    fun get(context: android.content.Context, resId: Int): Bitmap? {
        bitmaps[resId]?.let { return it }
        val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }
        val decoded = android.graphics.BitmapFactory.decodeResource(context.resources, resId, options) ?: return null
        return bitmaps.putIfAbsent(resId, decoded) ?: decoded
    }

    /** Decodes and caches a full-resolution ARGB_8888 resource (for full-bleed mix editorial headers). */
    fun getFull(context: android.content.Context, resId: Int): Bitmap? {
        fullBitmaps[resId]?.let { return it }
        val options = android.graphics.BitmapFactory.Options().apply {
            inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val decoded = android.graphics.BitmapFactory.decodeResource(context.resources, resId, options) ?: return null
        return fullBitmaps.putIfAbsent(resId, decoded) ?: decoded
    }
}

/** The card of a mix: its page's large picture is made from the finger going down, for the page to have it as it opens. */
@Composable
fun Modifier.warmsMixPage(playlistId: Long, name: String): Modifier {
    val bg = remember(playlistId, name) { mixBgForPlaylist(playlistId, name) } ?: return this
    val cover = remember(playlistId, name) { mixCoverForPlaylist(playlistId, name) } ?: return this
    val context = LocalContext.current.applicationContext
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    return this.pointerInput(bg) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            if (MixPageArtCache.peekFadedHero(bg) == null) scope.launch(Dispatchers.Default) {
                // Its cover's colours are worked out as the app starts; without them yet, the page makes it itself.
                val theme = PictureThemes.peek(MixPageArtCache.peek(cover)) ?: return@launch
                MixPageArtCache.getFadedHero(context, bg, theme)
            }
        }
    }
}

/**
 * Loads and displays a custom image chosen by the user for a personal playlist.
 */
@Composable
fun CustomPlaylistArt(uriString: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = playlistCustomArtCache.get(uriString), key1 = uriString) {
        val cached = playlistCustomArtCache.get(uriString)
        if (cached != null) {
            value = cached
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(uriString)
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val longest = maxOf(info.size.width, info.size.height)
                    if (longest > 512) {
                        val scale = 512f / longest
                        decoder.setTargetSize(
                            (info.size.width * scale).toInt().coerceAtLeast(1),
                            (info.size.height * scale).toInt().coerceAtLeast(1),
                        )
                    }
                }.also { playlistCustomArtCache.put(uriString, it) }
            }.getOrNull()
        }
    }

    val folderTracker = LocalFolderLayerTracker.current
    if (folderTracker != null) {
        remember(bitmap) {
            folderTracker.markDirty()
            true
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = remember(bitmap) { bitmap!!.asImageBitmap() },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.fillMaxSize(),
        )
    } else {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(NoPicture),
            contentAlignment = Alignment.Center,
        ) {
            val u = designUnit()
            Icon(CupertinoIcons.PlaylistMusic, null, tint = Color.White.copy(alpha = 0.45f), modifier = Modifier.size(u * 96f))
        }
    }
}

/**
 * Resolves (artworkUri, AlbumArtCache key) slots for a playlist cover so 2x2 mosaics reuse
 * the same albumId RAM entries as Albums/Tracks instead of decoding duplicate bitmaps by track URI.
 */
private fun playlistCoverSlots(
    playlist: PlaylistSummary,
    tracksById: Map<String, Track>,
): List<Pair<String, String>> {
    if (playlist.coverUris.isNotEmpty()) {
        val albumKeyByUri = if (tracksById.isNotEmpty()) {
            buildMap<String, String> {
                for (id in playlist.trackIds) {
                    val t = tracksById[id] ?: continue
                    val uri = t.artworkUri?.toString() ?: continue
                    if (t.albumId != 0L && uri !in this) {
                        put(uri, t.albumId.toString())
                        if (size >= playlist.coverUris.size) break
                    }
                }
            }
        } else null
        return playlist.coverUris.take(4).map { uri -> uri to (albumKeyByUri?.get(uri) ?: uri) }
    }
    val seen = HashSet<String>(4)
    val out = ArrayList<Pair<String, String>>(4)
    for (id in playlist.trackIds) {
        val t = tracksById[id] ?: continue
        val uri = t.artworkUri?.toString() ?: continue
        if (seen.add(uri)) {
            out.add(uri to if (t.albumId != 0L) t.albumId.toString() else uri)
            if (out.size >= 4) break
        }
    }
    return out
}

/** The picture [PlaylistSquareCover] shows for [playlist], very small, from what is in memory of it: null when it is not all there. */
internal fun playlistCoverColours(playlist: PlaylistSummary, tracksById: Map<String, Track>, customArtworkUri: String?): Bitmap? {
    if (!customArtworkUri.isNullOrBlank()) return playlistCustomArtCache.get(customArtworkUri)
    mixCoverForPlaylist(playlist.id, playlist.name)?.let { return MixCoverCache.peek(it)?.asAndroidBitmap() }
    val slots = playlistCoverSlots(playlist, tracksById)
    val covers = slots.take(if (slots.size >= 4) 4 else 1).map { (uri, key) ->
        AlbumArtCache.peekAny(key) ?: AlbumArtCache.peekAny(uri)
    }
    return if (covers.isEmpty()) null else CoverTiles.picture(covers, if (covers.size == 4) CoverTiles.four else CoverTiles.whole)
}

/**
 * Renders the square cover of a playlist:
 * 1. User custom photo if set.
 * 2. Modern mix artwork (WebP cover) if it's a recognized mix category.
 * 3. 2x2 album art mosaic if the playlist has 4+ distinct albums, or 1x1 full cover if 1-3.
 * 4. Sober gray placeholder if empty or no artwork available.
 */
@Composable
fun PlaylistSquareCover(
    playlist: PlaylistSummary,
    tracksById: Map<String, Track>,
    customArtworkUri: String?,
    modifier: Modifier = Modifier,
    playing: Boolean = true,
    isScrolling: (() -> Boolean)? = null,
) {
    val u = designUnit()

    if (!customArtworkUri.isNullOrBlank()) {
        CustomPlaylistArt(uriString = customArtworkUri, modifier = modifier)
        return
    }

    val mixCoverResId = remember(playlist.id, playlist.name) {
        mixCoverForPlaylist(playlist.id, playlist.name)
    }
    if (mixCoverResId != null) {
        val context = LocalContext.current
        val imageBitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(
            initialValue = MixCoverCache.peek(mixCoverResId),
            key1 = mixCoverResId,
        ) {
            if (value == null) {
                value = withContext(Dispatchers.Default) { MixCoverCache.get(context.applicationContext, mixCoverResId) }
            }
        }
        val folderTracker = LocalFolderLayerTracker.current
        if (folderTracker != null) {
            remember(imageBitmap) {
                folderTracker.markDirty()
                true
            }
        }
        val bmp = imageBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = playlist.name,
                contentScale = ContentScale.Crop,
                modifier = modifier.fillMaxSize(),
            )
        } else {
            Box(modifier.fillMaxSize().background(NoPicture))
        }
        return
    }

    val mixArtwork = remember(playlist.id, playlist.name) {
        mixArtworkForPlaylist(playlist.id, playlist.name)
    }
    if (mixArtwork != null) {
        MixArtworkView(artwork = mixArtwork, modifier = modifier.fillMaxSize(), playing = playing, isScrolling = isScrolling)
        return
    }

    if (playlist.trackCount > 0) {
        val effectiveSlots = remember(playlist.coverUris, playlist.trackIds, tracksById) {
            playlistCoverSlots(playlist, tracksById)
        }

        when {
            effectiveSlots.size >= 4 -> {
                // 2x2 mosaic
                val zeroShape = RoundedCornerShape(0.dp)
                val u0 = remember(effectiveSlots[0].first) { Uri.parse(effectiveSlots[0].first) }
                val u1 = remember(effectiveSlots[1].first) { Uri.parse(effectiveSlots[1].first) }
                val u2 = remember(effectiveSlots[2].first) { Uri.parse(effectiveSlots[2].first) }
                val u3 = remember(effectiveSlots[3].first) { Uri.parse(effectiveSlots[3].first) }
                Column(modifier = modifier.fillMaxSize()) {
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            AlbumArt(
                                uri = u0,
                                contentDescription = null,
                                shape = zeroShape,
                                modifier = Modifier.fillMaxSize(),
                                targetSizeDp = 48.dp,
                                cacheKey = effectiveSlots[0].second,
                            )
                        }
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            AlbumArt(
                                uri = u1,
                                contentDescription = null,
                                shape = zeroShape,
                                modifier = Modifier.fillMaxSize(),
                                targetSizeDp = 48.dp,
                                cacheKey = effectiveSlots[1].second,
                            )
                        }
                    }
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            AlbumArt(
                                uri = u2,
                                contentDescription = null,
                                shape = zeroShape,
                                modifier = Modifier.fillMaxSize(),
                                targetSizeDp = 48.dp,
                                cacheKey = effectiveSlots[2].second,
                            )
                        }
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            AlbumArt(
                                uri = u3,
                                contentDescription = null,
                                shape = zeroShape,
                                modifier = Modifier.fillMaxSize(),
                                targetSizeDp = 48.dp,
                                cacheKey = effectiveSlots[3].second,
                            )
                        }
                    }
                }
                return
            }
            effectiveSlots.isNotEmpty() -> {
                // Single full cover
                val u0 = remember(effectiveSlots[0].first) { Uri.parse(effectiveSlots[0].first) }
                AlbumArt(
                    uri = u0,
                    contentDescription = null,
                    shape = RoundedCornerShape(0.dp),
                    modifier = modifier.fillMaxSize(),
                    targetSizeDp = 120.dp,
                    cacheKey = effectiveSlots[0].second,
                )
                return
            }
        }
    }

    // A playlist the app makes (the recommended ones) with no song cover to show (a profile that was reset, songs of a source that are not in
    // the library): its own colours, as the others of its kind have, not the grey tile.
    val lower = playlist.name.trim().lowercase()
    val ambience = when {
        lower.contains("nouveaut") || lower.contains("style") || lower.contains("du jour") -> com.ikko.aura.data.home.CardAmbience.NOUVEAUTES
        else -> null
    }
    if (ambience != null) {
        val art = com.ikko.aura.ui.screens.home.rememberMixArt(ambience, emptyList())
        val folderTracker = LocalFolderLayerTracker.current
        if (folderTracker != null) {
            remember(art) {
                folderTracker.markDirty()
                true
            }
        }
        if (art != null) {
            Image(bitmap = remember(art) { art.asImageBitmap() }, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier.fillMaxSize())
            return
        }
    }

    // Sober empty state: gray tile with icon
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(NoPicture),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            CupertinoIcons.PlaylistMusic,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.45f),
            modifier = Modifier.size(u * 96f),
        )
    }
}
