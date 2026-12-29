package com.ikko.aura.ui.components

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The colours made from artists' pictures, by picture. An artist's page is lit with them (its background, its buttons, its pastel type): made ahead
 * while the list of artists is on screen, they are there as the page opens, where made as it opens they came half a second after it.
 */
internal object ArtistThemes {
    /** Each theme holds the 192 px picture it was made from (about 150 KB): up to this many are kept, the least recently used going first. */
    private const val KEPT = 128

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

    fun peek(uri: Uri): AlbumTheme? = synchronized(map) { map[uri.toString()] }

    /** The theme of [uri]'s picture: kept, or made from the picture at 192 px (the size the page makes it from). Null when the picture cannot be read. */
    suspend fun of(context: Context, uri: Uri): AlbumTheme? {
        peek(uri)?.let { return it }
        return withContext(Dispatchers.Default) {
            AlbumArtCache.load(context, uri, 192, uri.toString(), shrink = true)
                ?.let { artistThemeFromPhoto(it, uri.toString().hashCode()).apply { photoFoot; deep; mesh } }
        }?.also { made -> synchronized(map) { map[uri.toString()] = made } }
    }
}
