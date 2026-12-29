package com.ikko.aura.ui.components

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.navigation.NavController
import androidx.navigation.NavOptionsBuilder
import com.ikko.aura.navigation.isSettingsPageRoute
import com.ikko.aura.navigation.settingsTripKey

/*
 * The pages that open from something that does not become them (a row, a title, a name, a menu): they come in from the right over the page they open
 * from, which goes a third of the way to the left, and leave the same way once the finger lets go (see WindowKind.Slide).
 *
 * A new page has it by itself when it is opened with [slideTo], or with HeroState.begin without a window, and its destination is a PlainPage
 * (MainLayout.kt).
 */

/** The key of the trip to [route], and whether it is known by its kind alone (a source's album or artist has no id beforehand); null when it has none. */
internal fun tripKeyOfRoute(route: String): Pair<String, Boolean>? {
    val path = route.substringBefore('?')
    val arg = Uri.decode(path.substringAfter('/', ""))
    return when {
        path.startsWith("album/") -> "album:$arg" to false
        path.startsWith("artist/") -> "artist:$arg" to false
        path.startsWith("playlist/") -> "playlist:$arg" to false
        path.startsWith("ytm_album/") || path.startsWith("remote_album/") -> "album:page" to true
        path.startsWith("ytm_artist/") || path.startsWith("remote_artist/") -> "artist:page" to true
        isSettingsPageRoute(path) -> settingsTripKey(if ('/' in path) path.substringBefore('/') + "/" + arg else path) to false
        else -> null
    }
}

/** Opens [route] from the right. Nothing happens while another page is opening: the same one is never opened twice. */
internal fun NavController.slideTo(
    hero: HeroState,
    route: String,
    pageTitle: String? = null,
    pageArtist: String? = null,
    options: NavOptionsBuilder.() -> Unit = {},
) {
    val key = tripKeyOfRoute(route)
    if (key == null) {
        navigate(route, options)
        return
    }
    if (hero.begin(
            key = key.first, uri = null, cacheKey = null, cover = HeroAnchor(), radiusPx = 0f, title = null, sub = null, drawCover = false,
            anyOfKind = key.second, pageArtist = pageArtist, pageTitle = pageTitle,
        )
    ) navigate(route, options)
}

/** For pressScale: the light that stays on a row while the page it opened is there. */
@Composable
internal fun rememberLit(tripKey: String?): (() -> Float)? {
    val hero = LocalHero.current
    return remember(tripKey, hero) { tripKey?.let { key -> { hero.window.lit(key) } } }
}
