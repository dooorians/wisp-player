package com.ikko.aura.ui.screens.artist

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.ikko.aura.ui.components.AlbumArtCache
import com.ikko.aura.ui.components.ArtistThemes
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@dagger.hilt.EntryPoint
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
internal interface ArtistWarmEntryPoint {
    fun ytmLibrary(): com.ikko.aura.source.ytm.YtmLibrary
    fun artistOtherSources(): com.ikko.aura.viewmodel.ArtistOtherSources
}

/**
 * The picture an artist had where they were touched, when none is kept on the device yet: their page opens on that very one, with its colours. It
 * looked for its own first, and came in pieces: the picture alone, the page over it, no picture any more, then another.
 */
internal object TouchedArtistPhotos {
    private val map = object : LinkedHashMap<String, Uri>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Uri>?) = size > 64
    }

    fun tell(name: String, photo: Uri?) {
        if (photo != null) synchronized(map) { map[com.ikko.aura.reco.ArtistNames.primaryKey(name)] = photo }
    }

    fun of(name: String): Uri? = synchronized(map) { map[com.ikko.aura.reco.ArtistNames.primaryKey(name)] }
}

/** The picture of an artist of a list that comes with its own: the one kept on the device if there is one, as their page has it. */
@Composable
internal fun rememberListedArtistPhoto(name: String, listed: String?): Uri? {
    val app = LocalContext.current.applicationContext
    return androidx.compose.runtime.remember(name, listed) {
        val kept = dagger.hilt.EntryPoints.get(app, com.ikko.aura.data.ArtistImagesEntryPoint::class.java).artistImages().peek(name)
        (kept ?: listed)?.let(Uri::parse)
    }
}

/** The width the artist's page asks its photo at. */
internal val ARTIST_PHOTO_DP = 360.dp

/**
 * What an artist's page is made of beside its lists: the large photo and the colours taken from it. Read as the page opened, they came three frames
 * into its trip, and the whole page (its ground, its type, every glass on it) was worked out a second time while it moved.
 */
internal object ArtistPagePrewarm {
    private val running = ConcurrentHashMap.newKeySet<String>()

    /** Only a photo already on the device: a finger going down never asks anything of the network. */
    @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
    fun warm(context: Context, density: Density, name: String, listed: Uri? = null) {
        if (name.isBlank()) return
        val app = context.applicationContext
        // What of theirs is on the device: the page opens on the right side, with its songs, from its first frame.
        kotlinx.coroutines.GlobalScope.launch(Dispatchers.Default) {
            runCatching {
                val library = dagger.hilt.EntryPoints.get(app, ArtistWarmEntryPoint::class.java).ytmLibrary()
                val songs = kotlinx.coroutines.withTimeoutOrNull(5_000) { library.downloadedSongs.first { it.isNotEmpty() } } ?: return@runCatching
                library.downloadedOf(name, songs)
            }
        }
        kotlinx.coroutines.GlobalScope.launch(Dispatchers.IO) {
            runCatching {
                val others = dagger.hilt.EntryPoints.get(app, ArtistWarmEntryPoint::class.java).artistOtherSources()
                com.ikko.aura.viewmodel.ArtistPageCache.makeReady(name) { runCatching { others.onDevice(it) }.getOrDefault(it) }
            }
        }
        kotlinx.coroutines.GlobalScope.launch(Dispatchers.IO) {
            runCatching {
                com.ikko.aura.data.ArtistWordmarkCache.load(app, name)
            }
        }
        val px = with(density) { ARTIST_PHOTO_DP.toPx().toInt() }.coerceAtLeast(1)
        val photo = runCatching {
            dagger.hilt.EntryPoints.get(app, com.ikko.aura.data.ArtistImagesEntryPoint::class.java).artistImages().peek(name)
        }.getOrNull()?.let(Uri::parse) ?: run {
            // The picture it is touched on is in memory: prewarm both its hero size and colours.
            if (listed != null) {
                val listedKey = listed.toString()
                if ((ArtistThemes.peek(listed) == null || AlbumArtCache.peek(listedKey, px, true) == null) && running.add(listedKey)) {
                    kotlinx.coroutines.GlobalScope.launch(Dispatchers.Default) {
                        try {
                            runCatching { AlbumArtCache.load(app, listed, px, listedKey, shrink = true)?.prepareToDraw() }
                            runCatching { ArtistThemes.of(app, listed) }
                        } finally {
                            running.remove(listedKey)
                        }
                    }
                }
            }
            return
        }
        val key = photo.toString()
        val needsFull = AlbumArtCache.peek(key, px, true) == null
        if (ArtistThemes.peek(photo) != null && !needsFull) return
        if (!running.add(key)) return
        kotlinx.coroutines.GlobalScope.launch(Dispatchers.Default) {
            try {
                // The large photo while the finger is still down: it is there before anything moves. Read once the page had landed, the page opened on
                // the small one of the list, three times too large, and turned sharp all at once at the end. The colours do not wait for it. At once, and
                // not once the finger is known to stay: 24 ms later, it came in the middle of the trip and cost it a picture one time in two.
                val full = if (needsFull) launch { runCatching { AlbumArtCache.load(app, photo, px, key, shrink = true) } } else null
                runCatching { ArtistThemes.of(app, photo) }
                full?.join()
            } finally {
                running.remove(key)
            }
        }
    }
}

/**
 * What opens an artist's page: as soon as a finger goes down on it, the page's photo and colours are made ready. Only watches the touch (it takes
 * nothing from the click, the long press or a scroll).
 */
@Composable
internal fun Modifier.warmsArtistPage(name: String?, listed: Uri? = null): Modifier {
    if (name.isNullOrBlank()) return this
    val context = LocalContext.current.applicationContext
    return this.pointerInput(name, listed) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            ArtistPagePrewarm.warm(context, this, name, listed)
        }
    }
}

/** The rows of a menu that open artists' pages: made ready as the menu shows them. */
@Composable
internal fun WarmsArtistPages(names: List<String>) {
    val context = LocalContext.current.applicationContext
    val density = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.LaunchedEffect(names) {
        // After the menu's own arrival.
        kotlinx.coroutines.delay(350)
        names.take(3).forEach { ArtistPagePrewarm.warm(context, density, it) }
    }
}
