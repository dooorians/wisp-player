package com.ikko.aura.ui.components

import androidx.compose.runtime.remember
import com.ikko.aura.Edition
import com.ikko.aura.ui.components.backdrop.GlassRest
import com.ikko.aura.ui.components.backdrop.LocalGlassHidden
import com.ikko.aura.ui.components.backdrop.LocalGlassRest
import androidx.compose.ui.draw.drawWithContent
import com.ikko.aura.ui.components.backdrop.glassRestAround
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons

/**
 * The measures Home and Library share, in design px (1080 wide): the common header (search + avatar) is laid out once,
 * above the pager, so it stays still when the page changes; each page then starts its own row of tabs at [TABS_TOP].
 */
object PageHeader {
    const val SEARCH_TOP = 114f
    const val SEARCH_HEIGHT = 112f
    const val TABS_TOP = 262f
    const val TAB_GAP = 40f
    const val MARGIN = 40f
    /** The search bar: where its top is, how high it is, and how far in from its left edge its content (the magnifier) starts. */
    const val BAR_TOP = 112f
    const val BAR_HEIGHT = 96f
    const val BAR_CONTENT_START = 26f
    /** The bar's corners, the mini player's. */
    val BAR_CORNER = Dp(16f)
    /** The profile picture in the bar: its side, the glass left around it, and the gap before it. */
    const val PROFILE_SIZE = 78f
    const val PROFILE_INSET = 9f
    const val PROFILE_GAP = 16f
}

/**
 * The one header of Home and Library: one glass search bar (a bold magnifier, the invitation [phrase], and the profile picture in it at its right),
 * still while the pages slide under it. A touch on the bar opens the search; a touch on the picture, the settings.
 */
@Composable
fun CommonHeader(
    phrase: String,
    /** The profile picture, inside the bar at its right (a grey avatar stands in while there is none). */
    profileUri: String?,
    onSearch: () -> Unit,
    onProfile: () -> Unit,
    modifier: Modifier = Modifier,
    /** How much of the whole header shows (it goes with a pushed page). */
    groupAlpha: () -> Float = { 1f },
    /** How far it is carried to the side (with the menu a page is pushed on). */
    shiftX: () -> Float = { 0f },
    /** False while it is hidden under a page of the library: it stays built (so it is there at once on the way back) but takes no touch. */
    enabled: Boolean = true,
    /** Where the picture is, for the trip that opens the settings from it (null: it opens them without one). */
    profileAnchor: HeroAnchor? = null,
    profileTripKey: String? = null,
    /** Shared jelly physics for the search bar so its press rebound carries seamlessly into SearchScreen. */
    jelly: WispJelly = rememberWispJelly(),
    /** Search overlay open progress (0..1): above 0 the search field stands in for the bar. */
    searchProgress: () -> Float = { 0f },
) {
    val u = designUnit()
    val hero = LocalHero.current
    val rest = remember(hero) { GlassRest { hero.phase != HeroPhase.Idle } }
    val latestAlpha = androidx.compose.runtime.rememberUpdatedState(groupAlpha)
    val hiddenState = remember { androidx.compose.runtime.derivedStateOf { latestAlpha.value() <= 0f } }
    val hidden = remember(hiddenState) { { hiddenState.value } }
    androidx.compose.runtime.CompositionLocalProvider(LocalGlassRest provides rest, LocalGlassHidden provides hidden) {
    Box(modifier.fillMaxWidth().height(u * 236f).drawWithContent { if (!hiddenState.value) drawContent() }) {
        // One bar of glass, the whole width of the page: the magnifier, the phrase, and the profile picture inside it at its right.
        // Hidden while SearchOverlay's SearchField is taking over (p > 0) so there is only ever ONE search bar drawn during open/close:
        // the field stands exactly where the bar does and draws the phrase and the picture itself, clearing.
        Row(
            Modifier
                .offset(x = u * PageHeader.MARGIN, y = u * PageHeader.BAR_TOP)
                .fillMaxWidth()
                .padding(end = u * 80f)
                .glassRestAround(rest, Modifier.heroRipple(baseAlpha = groupAlpha, shiftX = shiftX, withFirst = false, offscreen = true))
                .height(u * PageHeader.BAR_HEIGHT)
                .graphicsLayer {
                    alpha = if (searchProgress() > 0f) 0f else 1f
                }
                .wispGlass(
                    androidx.compose.foundation.shape.RoundedCornerShape(PageHeader.BAR_CORNER),
                    jelly,
                    backdrop = LocalAuraBackdrop.current,
                    resolutionScale = 0.65f,
                    cacheEffect = true,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val searchDesc = com.ikko.aura.i18n.t("Rechercher", "Search")
            val profileDesc = com.ikko.aura.i18n.t("Profil et réglages", "Profile & Settings")
            // The part that opens the search; the picture has a touch of its own.
            Row(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .semantics(mergeDescendants = true) {
                        contentDescription = searchDesc
                        role = Role.Button
                        onClick { if (enabled) { onSearch(); true } else false }
                    }
                    .wispGlassTouch(jelly, enabled, onSearch)
                    .padding(start = u * PageHeader.BAR_CONTENT_START),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(u * 52f), contentAlignment = Alignment.Center) {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(com.ikko.aura.R.drawable.ic_search_bar),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.58f),
                        modifier = Modifier.size(u * 44f),
                    )
                }
                androidx.compose.foundation.layout.Spacer(Modifier.width(u * 20f))
                androidx.compose.material3.Text(
                    text = phrase,
                    color = Color.White.copy(alpha = 0.88f),
                    style = androidx.compose.ui.text.TextStyle(
                        fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        fontSize = designSp(40f),
                        lineHeight = designSp(48f),
                        letterSpacing = designSp(40f * -0.02f),
                    ),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            val profileJelly = rememberWispJelly()
            // The touch takes the bar's whole height and its end, wider than the picture.
            Box(
                Modifier
                    .width(u * (PageHeader.PROFILE_GAP + PageHeader.PROFILE_SIZE + PageHeader.PROFILE_INSET))
                    .fillMaxHeight()
                    .semantics { contentDescription = profileDesc; role = Role.Button }
                    .wispGlassTouch(profileJelly, enabled, onProfile)
                    .padding(end = u * PageHeader.PROFILE_INSET),
                contentAlignment = Alignment.CenterEnd,
            ) {
                BarProfilePicture(
                    profileUri = profileUri,
                    modifier = Modifier
                        .then(if (profileAnchor != null && profileTripKey != null) Modifier.heroAnchor(profileTripKey, profileAnchor) else Modifier)
                        .graphicsLayer {
                            val s = 1f + 0.07f * profileJelly.press.value
                            scaleX = s
                            scaleY = s
                        },
                )
            }
        }
    }
    }
}

/**
 * The profile picture in the search bar (a grey avatar without one). Its corners follow the bar's: the same centre, so the glass left around it is as wide
 * in the corners as on the sides. Drawn by the bar, and by the search field that takes its place while the search opens and closes.
 */
@Composable
internal fun BarProfilePicture(profileUri: String?, modifier: Modifier = Modifier) {
    val u = designUnit()
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(PageHeader.BAR_CORNER - u * PageHeader.PROFILE_INSET)
    Box(modifier.size(u * PageHeader.PROFILE_SIZE), contentAlignment = Alignment.Center) {
        if (profileUri != null) {
            AlbumArt(
                uri = remember(profileUri) { android.net.Uri.parse(profileUri) },
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                shape = shape,
                targetSizeDp = u * 80f,
            )
        } else {
            Box(Modifier.fillMaxSize().clip(shape).background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                Icon(CupertinoIcons.PersonFilled, null, tint = Color(0xFFC4C4CD), modifier = Modifier.size(u * 42f))
            }
        }
    }
}

/**
 * The phrase of the bar: warm, concise, and tailored to the time of day, the track last played, or a discovery mood.
 * Every phrase stays short enough to sit cleanly on a single line inside the search bar without ellipsizing.
 */
fun barPhrase(
    hour: Int,
    lastTitle: String?,
    random: kotlin.random.Random,
    firstName: String? = null,
    isEnglish: Boolean = com.ikko.aura.i18n.AppLocale.isEnglish,
): String {
    val name = firstName?.trim()?.takeIf { it.isNotEmpty() && it.length <= 14 }
        ?: com.ikko.aura.BuildConfig.GREETING_NAME.trim().takeIf { !Edition.PUBLIC && it.isNotEmpty() && it.length <= 14 }
    val shortTitle = lastTitle?.trim()?.takeIf { it.isNotEmpty() && it.length <= 18 }
    val momentPool = if (isEnglish) {
        when (hour) {
            in 5..11 -> listOfNotNull(
                if (name != null) "Morning $name, what’s playing?" else "Something to start the day?",
                "What’s the morning soundtrack?",
                "A track to kick off the day?",
            )
            in 12..17 -> listOf(
                "What are you in the mood for?",
                "Songs, artists, albums…",
                "Something to keep the flow?",
            )
            in 18..22 -> listOfNotNull(
                if (name != null) "Evening $name, what’s the vibe?" else "What’s playing tonight?",
                "An album for the evening?",
                "Unwind with something good?",
            )
            else -> listOf(
                "Still up? Something mellow?",
                "Late-night listening?",
                "A quiet track for the night?",
            )
        }
    } else {
        when (hour) {
            in 5..11 -> listOfNotNull(
                if (name != null) "Bonjour $name, on lance quoi ?" else "Un son pour bien démarrer ?",
                "On démarre en musique ?",
                "Qu’est-ce qu’on écoute ce matin ?",
            )
            in 12..17 -> listOf(
                "Une envie de musique ?",
                "Titres, artistes, albums…",
                "De quoi rythmer l’après-midi ?",
            )
            in 18..22 -> listOfNotNull(
                if (name != null) "Bonsoir $name, on écoute quoi ?" else "Bonsoir, on écoute quoi ?",
                "Un album pour la soirée ?",
                "Quelle ambiance ce soir ?",
            )
            else -> listOf(
                "Encore debout ? Un son calme ?",
                "Une écoute de fin de soirée ?",
                "Un peu de calme pour la nuit ?",
            )
        }
    }
    val moment = momentPool[random.nextInt(momentPool.size)]
    val pool = buildList {
        add(moment)
        add(moment)
        if (shortTitle != null) {
            add(if (isEnglish) "More like $shortTitle?" else "Dans l’esprit de $shortTitle ?")
        }
        if (!Edition.PUBLIC) {
            add(if (isEnglish) "Name a vibe, I’ll queue it" else "Dis-moi une ambiance, je trouve")
        }
        add(if (isEnglish) "A song stuck in your head?" else "Un titre qui te trotte en tête ?")
        add(if (isEnglish) "Search songs, artists, albums…" else "Chercher un titre, un artiste…")
    }
    return pool[random.nextInt(pool.size)]
}

/** The phrase drawn for this run of the app, so it does not change while the pages are used. */
object BarPhrase {
    var text: String? = null
    var name: String? = null
    var langEnglish: Boolean? = null
}

/** Fallback greeting name is injected via BuildConfig.GREETING_NAME from local.properties on private builds only. */

@Suppress("unused")
private fun Dp.keep() = this
