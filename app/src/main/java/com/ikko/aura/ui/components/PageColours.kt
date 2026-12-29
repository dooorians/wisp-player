package com.ikko.aura.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.ikko.aura.ui.theme.LocalPageTheme

/**
 * The colours of the page on show, and which page they are of. A page goes a second after its window has closed: opened again meanwhile, the same
 * artist has the very same colours, and the first page, going, took those of the second away. The page under them then stayed on the background of
 * the one that had left.
 */
class PageColours(private val shown: MutableState<AlbumTheme?> = mutableStateOf(null)) : MutableState<AlbumTheme?> by shown {
    private var of: Any? = null
    /** The pages that have closed, while they are kept. */
    private val left = java.util.Collections.newSetFromMap(java.util.WeakHashMap<Any, Boolean>())

    fun take(page: Any, theme: AlbumTheme) {
        // Already left, and only kept a moment: its colours may come then (its picture was still being read).
        if (page in left) return
        of = page
        shown.value = theme
    }

    /** [page] is gone, or has colours other than [theme] now. */
    fun letGo(page: Any, theme: AlbumTheme?) {
        // Given back to a page that had never gone, they are nobody's: its own still go with it.
        if (of !== page && (of != null || page in left || theme == null || shown.value !== theme)) return
        of = null
        shown.value = null
    }

    /** [page] has closed over a page whose colours are [under]. */
    fun closed(page: Any?, under: AlbumTheme?) {
        if (page != null) left += page
        if (of != null && of !== page) return
        of = null
        shown.value = under
    }
}

/** This page's colours are the background's while it is there. */
@Composable
internal fun HoldsPageColours(theme: AlbumTheme?) {
    val colours = LocalPageTheme.current as? PageColours ?: return
    val end = LocalWindowPageEnd.current
    val page = remember(end) { end ?: Any() }
    DisposableEffect(colours, page, theme) {
        if (theme != null) colours.take(page, theme)
        onDispose { colours.letGo(page, theme) }
    }
}
