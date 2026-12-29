package com.ikko.aura.ui.components

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The colours of the album pages, by the cover they opened on. A page of a source took them from the cover that was touched, then again from its songs' own
 * picture as they came in: near two colours at once, one gave olive and the other red, and the whole page turned from one to the other. Read off a cover
 * once, they are that cover's from then on, however its page is opened again.
 */
internal object AlbumCoverThemes {
    private const val KEPT = 40
    private const val SIZE_PX = 192

    private val map = object : LinkedHashMap<String, AlbumTheme>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AlbumTheme>?) = size > KEPT
    }

    init {
        com.ikko.aura.util.MemoryTrim.register(
            onPressure = { clear() },
            onHidden = {
                synchronized(map) {
                    val target = KEPT / 4
                    val it = map.entries.iterator()
                    while (map.size > target && it.hasNext()) { it.next(); it.remove() }
                }
            },
        )
    }

    fun clear() = synchronized(map) { map.clear() }

    fun peek(cover: Uri): AlbumTheme? = synchronized(map) { map[cover.toString()] }

    /** The first said of a cover stays. */
    fun keep(cover: Uri, theme: AlbumTheme): AlbumTheme = synchronized(map) { map.getOrPut(cover.toString()) { theme } }

    suspend fun of(context: Context, cover: Uri, cacheKey: String?): AlbumTheme? = peek(cover) ?: withContext(Dispatchers.Default) {
        AlbumArtCache.load(context, cover, SIZE_PX, cacheKey ?: cover.toString(), shrink = true, keep = false, prepareGpu = false)
            ?.let { keep(cover, PictureThemes.of(it, cover.toString().hashCode()).apply { deep; mesh }) }
    }
}

/**
 * The colours of the page of an album of a source: those of the [cover] it opened on, from its first frame to its last. Those of its songs ([fromSongs])
 * only when it opened on no cover, or once the listener has chosen another one. Null while the cover is being read.
 */
@Composable
internal fun rememberStreamedPageTheme(cover: Uri?, cacheKey: String?, fromSongs: AlbumTheme?): AlbumTheme? {
    val chosen = com.ikko.aura.data.AlbumCovers.chosen.value
    val chosenAtFirst = remember { chosen }
    if (cover == null) return fromSongs ?: AlbumTheme.Neutral
    val context = LocalContext.current.applicationContext
    val atFirst = remember(cover) { AlbumCoverThemes.peek(cover) ?: fromSongs?.let { AlbumCoverThemes.keep(cover, it) } }
    val read by produceState(atFirst, cover) {
        if (value == null) value = AlbumCoverThemes.of(context, cover, cacheKey) ?: AlbumTheme.Neutral
    }
    return if (fromSongs != null && chosen !== chosenAtFirst) fromSongs else read
}
