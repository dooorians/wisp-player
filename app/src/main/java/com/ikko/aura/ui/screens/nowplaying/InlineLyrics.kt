package com.ikko.aura.ui.screens.nowplaying

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ikko.aura.data.lyrics.LyricLine
import com.ikko.aura.data.model.Track
import com.ikko.aura.i18n.LocalIsEnglish
import com.ikko.aura.i18n.t
import android.view.HapticFeedbackConstants
import androidx.compose.ui.platform.LocalView
import com.ikko.aura.ui.components.SungLyricLine
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.indexAt
import com.ikko.aura.ui.components.rememberLiveLyricClock
import com.ikko.aura.ui.components.rememberPlayerInk
import com.ikko.aura.ui.components.playerGlassButton
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.vibrantSubtitle
import com.ikko.aura.ui.theme.vibrantTitle
import com.ikko.aura.viewmodel.LyricsUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The lyrics inside the big player, the way BitChord opens them (github.com/kushagrasinghx/BitChord, PlayerLyrics.kt and NowPlayingScreen.kt):
 *  - the panel is not composed while the page is moving: it is built ahead, out of sight, and shown (a short fade) once the travel has arrived;
 *  - the page follows the singing with one duration and one curve for everything that moves (the scroll, the dimming, the scale), and
 *    starts a beat before the line is sung (the run-up), so the words are under the eye when they land;
 *  - the row being scrolled to and those after it set off a little later than the ones above, so the spacing opens as the page leaves
 *    and closes as it arrives;
 *  - three brightnesses: the words sung, those still to come on the same line, and every other line. Nothing is blurred.
 */

/** How long after the player is up the lyrics' panel is built ahead, and how far off the screen it waits. */
private const val LYRICS_PREWARM_MS = 1_800L

/**
 * How long the panels built ahead (the lyrics, the queue) stay built after the player is closed. Taken down on the first frame of the closing they cost one
 * frame of tens of milliseconds in the middle of the animation, and put up again by the next opening they cost the same a moment after it: the player is
 * opened again and again, so they wait a while for the next time.
 */
internal const val PANELS_KEPT_MS = 12_000L
private const val LYRICS_AWAY_PX = 100_000

/** What the panel's margin leaves between it and the screen's edge (the page's margin less the rows' own inset): the ground behind it runs over it. */
internal val PANEL_SIDE_BLEED = 4.dp

/** What a line that is not being sung reads at, sung already or still to come. */
private const val RESTING_ALPHA = 0.40f

/** What the words still to come of the line being sung read at: a step up from the other lines. */
private const val UNSUNG_ALPHA = 0.52f

/** What a row reads at while the page is scrolled by hand: no row is pointed at, no blur. */
private const val BROWSING_ALPHA = 0.84f

/**
 * A line the source only stamped as a whole, given words so the sweep can cross it: its length of singing is its own end when the source
 * says one, else what a line this long takes to sing, held within the room before the next line. An estimate - the sweep may end a little
 * early or late - but better than a whole line lit at once.
 */
/** A word of a line: made once, not again for every line a scroll of the lyrics brings in. */
private val WORD = Regex("\\S+")

private fun LyricLine.withEstimatedWords(slotMs: Long): LyricLine {
    if (isWordSynced || isGap) return this
    val parts = WORD.findAll(text).toList()
    if (parts.isEmpty()) return this
    val span = (sungUntilMs?.minus(timeMs) ?: minOf((slotMs * 0.9f).toLong(), maxOf(1500L, text.length * 80L))).coerceAtLeast(600L)
    val weight = parts.sumOf { it.value.length + 1 }.toFloat()
    var seen = 0
    val timed = parts.map { part ->
        val start = timeMs + (span * seen / weight).toLong()
        seen += part.value.length + 1
        com.ikko.aura.data.lyrics.LyricWord(start, timeMs + (span * (seen - 1) / weight).toLong(), part.value)
    }
    return copy(words = timed)
}

/** The sung line rests at full size; the rest step back slightly for clear focus. */
private const val INACTIVE_SCALE = 0.975f

/** Where the sung line rests, as a fraction of the page's height from the top. */
private const val ANCHOR = 0.38f

/** How long the page stays where the finger left it before it goes back to following the singing. */
private const val RESUME_AFTER_MS = 2_500L

/**
 * The curve every handover runs on, the scroll as well as the dimming and the scale: a spring that does not bounce, as measured on Apple Music (half of the way
 * in a tenth of a second, nine tenths in a quarter, at rest after four).
 */
private const val LYRIC_MOVE_MS = 500
private val LYRIC_EASING = Easing { through -> springAt(through * LYRIC_MOVE_MS / 1000f) / springAt(LYRIC_MOVE_MS / 1000f) }

private fun springAt(seconds: Float): Float {
    val damped = SPRING_PULSE * sqrt(1f - SPRING_DAMPING * SPRING_DAMPING)
    val decay = SPRING_DAMPING * SPRING_PULSE
    return 1f - exp(-decay * seconds) * (cos(damped * seconds) + decay / damped * sin(damped * seconds))
}

private const val SPRING_PULSE = 13f
private const val SPRING_DAMPING = 0.9f

/** The line the page is going to sets off this long after the ones above it, and the ones under it as long again: the spacing opens, then closes. */
private const val STAGGER_MS = 50f
private const val STAGGER_STEPS = 2

/** How long before a line lands the page starts moving to it, bounded either side: it is all but there as the first word is sung. */
private const val SCROLL_LEAD_MIN_MS = 220L
private const val SCROLL_LEAD_MAX_MS = 300L

private val GAP_DOT_SIZE = 12.dp
private val GAP_DOT_GAP = 8.dp
private const val GAP_DOTS = 3
private const val GAP_DOT_REST = 0.28f

/** One handover: how far the page is going, and the line it is going to. */
private class ScrollRun(val delta: Float, val to: Int) {
    /** How far behind the page the row at [index] still is, [elapsed] ms after it set off. */
    fun lag(index: Int, elapsed: Float): Float {
        val behind = if (delta >= 0f) index - to + 1 else to - index + 1
        if (behind <= 0 || elapsed >= SPAN_MS) return 0f
        val late = behind.coerceAtMost(STAGGER_STEPS) * STAGGER_MS
        return delta * (LYRIC_EASING.transform((elapsed / LYRIC_MOVE_MS).coerceIn(0f, 1f)) - LYRIC_EASING.transform(((elapsed - late) / LYRIC_MOVE_MS).coerceIn(0f, 1f)))
    }

    companion object {
        /** The last row to arrive does so this long after the page sets off. */
        const val SPAN_MS = LYRIC_MOVE_MS + STAGGER_MS * STAGGER_STEPS
    }
}

/** The silence between the last word of the line being sung and the first of the next, bounded: how long the page takes to go to the next line. */
internal fun scrollLead(lines: List<LyricLine>, positionMs: Long): Long {
    val current = lines.indexAt(positionMs)
    if (current < 0) return SCROLL_LEAD_MIN_MS
    val next = lines.getOrNull(current + 1) ?: return SCROLL_LEAD_MIN_MS
    return (next.timeMs - lines[current].endMs).coerceIn(SCROLL_LEAD_MIN_MS, SCROLL_LEAD_MAX_MS)
}

/**
 * How long until something changes: the next line starts being sung ([sung] is the one now), or the page sets off for the one after [ahead], the line
 * it is heading for. Both are looked at: once the page was on its way only the line after was waited for, and the one arriving was found out up to
 * 150 ms late, its first letters already lit. Capped, to catch a seek.
 */
internal fun nextLyricCheck(lines: List<LyricLine>, positionMs: Long, sung: Int, ahead: Int): Long {
    val starts = lines.getOrNull(sung + 1)?.let { it.timeMs - positionMs } ?: LYRIC_CHECK_MAX_MS
    val leaves = lines.getOrNull(ahead + 1)?.let { it.timeMs - scrollLead(lines, positionMs) - positionMs } ?: LYRIC_CHECK_MAX_MS
    val next = listOf(starts, leaves).filter { it > 0L }.minOrNull() ?: LYRIC_CHECK_MAX_MS
    return next.coerceIn(LYRIC_CHECK_MIN_MS, LYRIC_CHECK_MAX_MS)
}

private const val LYRIC_CHECK_MIN_MS = 4L
private const val LYRIC_CHECK_MAX_MS = 150L

/**
 * The lyrics' own part of the player: the page of words, with a way out on top of it (the words run behind its button). Opened in the room the names leave, the
 * progress bar and the buttons staying under it.
 *
 * Built once the names have arrived (or ahead of time, off the screen) and faded up over 200 ms, for the reason the queue's panel is: the list is the heaviest
 * thing this page composes, and composed on the frame the travel starts it landed on the one animation the eye is following.
 */
@Composable
internal fun LyricsPanel(
    slide: QueueSlide,
    lyricsState: LyricsUiState,
    track: Track?,
    livePosition: () -> Long,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    /** How much taller than its room the page is laid out: the lyric line's place, which is empty while the lyrics are up. */
    extraBelowPx: () -> Int = { 0 },
    /** The player is up (or about to be): the page is built ahead then, out of sight, so that opening it builds nothing. */
    prewarm: Boolean = false,
    /** The bar and the buttons are put away (a real full screen): the button that does it, and how far they are gone, 0 to 1, read as it is drawn. */
    fullscreen: Boolean = false,
    onToggleFullscreen: () -> Unit = {},
    immersive: () -> Float = { 0f },
    albumTheme: com.ikko.aura.ui.components.AlbumTheme = com.ikko.aura.ui.components.AlbumTheme.Neutral,
    offsetMs: Long = 0L,
    onNudgeOffset: (Long) -> Unit = {},
    onResetOffset: () -> Unit = {},
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val lyricsPrefs = remember(context) {
        context.getSharedPreferences("wisp_lyrics_prefs", android.content.Context.MODE_PRIVATE)
    }
    var showOffsetBar by remember { mutableStateOf(false) }
    var selectingForShare by remember { mutableStateOf(false) }
    var showTranslation by remember { mutableStateOf(lyricsPrefs.getBoolean("show_translation", false)) }
    var showRomanization by remember { mutableStateOf(false) }
    var translating by remember { mutableStateOf(false) }
    var fetchedTranslations by remember(track?.id) { mutableStateOf<List<String?>?>(null) }
    val selectedLines = remember(track?.id) { androidx.compose.runtime.mutableStateListOf<Int>() }
    val hasRomanization = remember(lyricsState) {
        (lyricsState as? LyricsUiState.Available)?.lines?.any { !it.romanization.isNullOrBlank() } == true
    }
    val hasNativeTranslation = remember(lyricsState) {
        (lyricsState as? LyricsUiState.Available)?.lines?.any { !it.translation.isNullOrBlank() } == true
    }
    // Automatically fetch translation whenever translation mode is already ON (across tracks, panel reopens, or app sessions).
    LaunchedEffect(showTranslation, track?.id, lyricsState, hasNativeTranslation) {
        if (!showTranslation) {
            translating = false
            return@LaunchedEffect
        }
        val avail = lyricsState as? LyricsUiState.Available ?: return@LaunchedEffect
        val currentTrack = track ?: return@LaunchedEffect
        if (hasNativeTranslation || fetchedTranslations != null) {
            translating = false
            return@LaunchedEffect
        }
        translating = true
        try {
            val res = com.ikko.aura.data.lyrics.LyricTranslator.translate(currentTrack.id, avail.lines)
            if (res != null && res.any { !it.isNullOrBlank() }) {
                fetchedTranslations = res
            }
        } finally {
            translating = false
        }
    }
    val effectivePosition: () -> Long = remember(livePosition, offsetMs) { { (livePosition() + offsetMs).coerceAtLeast(0L) } }
    val effectiveSeek: (Long) -> Unit = remember(onSeek, offsetMs) { { ms -> onSeek((ms - offsetMs).coerceAtLeast(0L)) } }
    val fade = remember { Animatable(0f) }
    var prewarmed by remember { mutableStateOf(false) }
    LaunchedEffect(prewarm) {
        if (prewarm) {
            delay(LYRICS_PREWARM_MS)
            while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 650L) {
                delay(150L)
            }
            prewarmed = true
        } else {
            delay(PANELS_KEPT_MS)
            while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 650L) {
                delay(150L)
            }
            prewarmed = false
        }
    }
    val shown by remember(slide) { derivedStateOf { slide.dragging || slide.progress > 0.01f } }
    LaunchedEffect(slide) {
        snapshotFlow { ((slide.progress - 0.26f) / 0.59f).coerceIn(0f, 1f) }.collect { fade.snapTo(it) }
    }
    if (!shown && !prewarmed) return

    val isEnglish = LocalIsEnglish.current
    val lyricsPaneTitle = t("Paroles", "Lyrics")
    Box(
        modifier
            // Far off the screen while it is only built ahead, and skipped in draw during player open/close.
            .offset { if (shown) IntOffset.Zero else IntOffset(LYRICS_AWAY_PX, 0) }
            .drawWithContent { if (shown) drawContent() }
            .layout { measurable, constraints ->
                // Taller than its room at both ends: up to the top of the screen (behind the status bar) and down to the foot (behind the buttons).
                val above = slide.abovePx
                val height = constraints.maxHeight + above + extraBelowPx()
                val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(placeable.width, constraints.maxHeight) { placeable.place(0, -above) }
            }
            .fillMaxSize()
            .semantics { paneTitle = lyricsPaneTitle },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = slide.progress
                    val s = 0.968f + 0.032f * p
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(0.5f, 0.35f)
                    translationY = (1f - p) * 18.dp.toPx()
                },
        ) {
            when (lyricsState) {
                is LyricsUiState.Loading -> Box(
                    Modifier.fillMaxSize().graphicsLayer { alpha = if (shown) fade.value else 0f },
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator(color = Color.White) }

                is LyricsUiState.Unavailable -> Box(
                    Modifier.fillMaxSize().graphicsLayer { alpha = if (shown) fade.value else 0f },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = t("Paroles indisponibles pour ce titre", "Lyrics aren’t available for this song"),
                        style = MaterialTheme.typography.bodyLarge,
                        color = AuraColors.TextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 32.dp),
                    )
                }

                is LyricsUiState.Available -> LyricsList(
                    lines = lyricsState.lines,
                    livePosition = effectivePosition,
                    isPlaying = isPlaying,
                    // Moving only once it is seen: built ahead, it has nothing to follow.
                    active = shown,
                    arrived = shown,
                    // All but unseen before its fade begins, and not wholly: its rows are made ready meanwhile (see [LyricsList]).
                    fadeAlpha = { if (shown) maxOf(fade.value, UNSEEN_ALPHA) else 0f },
                    onSeek = effectiveSeek,
                    abovePx = slide.abovePx,
                    belowPx = extraBelowPx(),
                    immersive = immersive,
                    selectingForShare = selectingForShare,
                    selectedIndices = selectedLines.toSet(),
                    onToggleSelect = { idx ->
                        if (!selectingForShare) selectingForShare = true
                        if (selectedLines.contains(idx)) selectedLines.remove(idx)
                        else if (selectedLines.size < 4) selectedLines.add(idx)
                    },
                    showTranslation = showTranslation,
                    translatedLines = fetchedTranslations,
                    showRomanization = showRomanization,
                )
            }
        }
        // Pinned TopGround & BottomGround: fade smoothly in place without translating vertically like a moving dark bar.
        TopGround(Modifier.align(Alignment.TopCenter), { slide.abovePx + 96.dp.roundToPx() }, strength = 0.44f) { if (shown) fade.value else 0f }
        BottomGround(Modifier.align(Alignment.BottomCenter), extraBelowPx) { if (shown) fade.value * (1f - immersive() * 0.85f) else 0f }
        // Optional lyric sync offset bar (-0.1s / reset / +0.1s)
        if (showOffsetBar && shown) {
            val uOff = designUnit()
            val accent = rememberPlayerInk()
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset { IntOffset(0, slide.abovePx) }
                    .padding(start = QUEUE_ROW_INSET, top = 6.dp)
                    .graphicsLayer { alpha = fade.value }
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.58f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(uOff * 10f),
            ) {
                Text(
                    t("−0,1s", "−0.1s"),
                    color = accent,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clip(CircleShape).clickable { onNudgeOffset(-100L) }.padding(horizontal = 8.dp, vertical = 4.dp),
                )
                Text(
                    text = if (offsetMs == 0L) t("±0,0s", "±0.0s") else String.format(if (isEnglish) java.util.Locale.US else java.util.Locale.FRANCE, "%+.1fs", offsetMs / 1000.0),
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clip(CircleShape).clickable { onResetOffset() }.padding(horizontal = 6.dp, vertical = 4.dp),
                )
                Text(
                    t("+0,1s", "+0.1s"),
                    color = accent,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clip(CircleShape).clickable { onNudgeOffset(100L) }.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        // Optional Romanization pill on top-left when the song provides TTML x-roman
        if (!showOffsetBar && shown && lyricsState is LyricsUiState.Available && hasRomanization) {
            val accent = rememberPlayerInk()
            Text(
                text = "Rom.",
                color = if (showRomanization) Color.Black else accent,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset { IntOffset(0, slide.abovePx) }
                    .padding(start = QUEUE_ROW_INSET, top = 10.dp)
                    .graphicsLayer { alpha = fade.value }
                    .clip(CircleShape)
                    .background(if (showRomanization) accent else Color.Black.copy(alpha = 0.54f))
                    .clickable { showRomanization = !showRomanization }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }
        // Floating share action bar when selecting lyric lines for PNG card export
        if (selectingForShare && shown && lyricsState is LyricsUiState.Available && track != null) {
            val accent = rememberPlayerInk()
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 128.dp)
                    .graphicsLayer { alpha = fade.value }
                    .clip(CircleShape)
                    .background(Color(0xD91A1A22))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = t("Annuler", "Cancel"),
                    color = Color.White.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clip(CircleShape).clickable {
                        selectingForShare = false
                        selectedLines.clear()
                    }.padding(horizontal = 8.dp, vertical = 4.dp),
                )
                Text(
                    text = if (selectedLines.isEmpty()) t("Choisir 1–4 lignes", "Select 1–4 lines") else t("Partager (${selectedLines.size}/4)", "Share (${selectedLines.size}/4)"),
                    color = if (selectedLines.isNotEmpty()) accent else Color.White.copy(alpha = 0.5f),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.clip(CircleShape).clickable(enabled = selectedLines.isNotEmpty()) {
                        val picked = selectedLines.sorted().mapNotNull { lyricsState.lines.getOrNull(it)?.text }
                        selectingForShare = false
                        selectedLines.clear()
                        scope.launch { renderAndShareLyricCard(context, track, picked, albumTheme) }
                    }.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        // The one thing left of the heading: the way out. The words run behind it, up to the top of the room.
        Box(
            // In the room's own corner, where the heading's buttons were: the box is taller than the room, up to the top of the screen.
            Modifier.align(Alignment.TopEnd).offset { IntOffset(0, slide.abovePx) }.graphicsLayer {
                val p = slide.progress
                val s = 0.968f + 0.032f * p
                scaleX = s
                scaleY = s
                transformOrigin = TransformOrigin(1f, 0f)
                translationY = (1f - p) * 14.dp.toPx()
                compositingStrategy = CompositingStrategy.ModulateAlpha
                alpha = if (shown) fade.value else 0f
            },
        ) {
            LyricsClose(
                fullscreen = fullscreen,
                onToggleFullscreen = onToggleFullscreen,
                onClose = slide::close,
                showOffset = showOffsetBar || offsetMs != 0L,
                onToggleOffset = { showOffsetBar = !showOffsetBar },
                showTranslation = showTranslation,
                translating = translating,
                onToggleTranslation = {
                    val next = !showTranslation
                    showTranslation = next
                    lyricsPrefs.edit().putBoolean("show_translation", next).apply()
                },
            )
        }
    }
}

/**
 * The ground the lyrics and the queue run over at their foot, behind the bar and the buttons that stay: clear where those begin, darker towards the foot, so
 * what scrolls under them melts into it instead of being cut. As wide as the screen, whatever margin the panel has.
 */
@Composable
internal fun BottomGround(modifier: Modifier, extraBelowPx: () -> Int, alpha: () -> Float) {
    Box(
        modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val h = (extraBelowPx() * 1.8f).toInt().coerceAtMost(constraints.maxHeight + extraBelowPx())
                val bleed = PANEL_SIDE_BLEED.roundToPx()
                val w = constraints.maxWidth + 2 * bleed
                val p = measurable.measure(constraints.copy(minWidth = w, maxWidth = w, minHeight = h, maxHeight = h))
                layout(constraints.maxWidth, p.height) { p.place(-bleed, 0) }
            }
            .graphicsLayer { this.alpha = alpha() }
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.3f to Color.Black.copy(alpha = 0.16f),
                    0.6f to Color.Black.copy(alpha = 0.34f),
                    1f to Color.Black.copy(alpha = 0.5f),
                ),
            ),
    )
}

/** The ground at the head of the lyrics and of the queue, behind the status bar (and the heading): [strength] at the very top, melting to nothing over [height]. */
@Composable
internal fun TopGround(modifier: Modifier, height: androidx.compose.ui.unit.Density.() -> Int, strength: Float, alpha: () -> Float) {
    Box(
        modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val h = height()
                val bleed = PANEL_SIDE_BLEED.roundToPx()
                val w = constraints.maxWidth + 2 * bleed
                val p = measurable.measure(constraints.copy(minWidth = w, maxWidth = w, minHeight = h, maxHeight = h))
                layout(constraints.maxWidth, p.height) { p.place(-bleed, 0) }
            }
            .graphicsLayer { this.alpha = alpha() }
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = strength),
                    0.55f to Color.Black.copy(alpha = strength * 0.4f),
                    1f to Color.Transparent,
                ),
            ),
    )
}

/** Lets a touch through to nothing behind it, and takes none of it: what is drawn over a list (the bar, the buttons) is not tapped through. */
internal fun Modifier.blockTouchesBehind(enabled: Boolean): Modifier =
    if (!enabled) this else pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }

/**
 * The buttons of the lyrics, where the queue's stand (96 design px glass, 16 apart, in a 112 row raised by 8): the full screen (the bar and the buttons of the
 * player go, or come back) and the one that closes the lyrics.
 */
@Composable
private fun LyricsClose(
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onClose: () -> Unit,
    showOffset: Boolean = false,
    onToggleOffset: () -> Unit = {},
    showTranslation: Boolean = false,
    translating: Boolean = false,
    onToggleTranslation: () -> Unit = {},
) {
    val u = designUnit()
    val view = LocalView.current
    val tick: () -> Unit = { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    val accent = rememberPlayerInk()
    val buttonSize = u * 100f
    val iconSize = u * 46f
    Row(
        Modifier
            .padding(horizontal = QUEUE_ROW_INSET)
            .padding(top = 6.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 14f),
    ) {
        Box(
            Modifier
                .size(buttonSize)
                .playerGlassButton(
                    CircleShape,
                    onClick = { tick(); onToggleOffset() },
                    on = showOffset,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                CupertinoIcons.ClockFilled,
                contentDescription = t("Décalage des paroles", "Lyrics Timing"),
                tint = if (showOffset) Color.White else accent,
                modifier = Modifier.size(u * 40f),
            )
        }
        Box(
            Modifier
                .size(buttonSize)
                .playerGlassButton(
                    CircleShape,
                    onClick = { tick(); onToggleTranslation() },
                    on = showTranslation,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (translating) "…" else "文A",
                color = if (showTranslation) Color.White else accent,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = designSp(30f),
                ),
            )
        }
        Box(
            Modifier
                .size(buttonSize)
                .playerGlassButton(
                    CircleShape,
                    onClick = {
                        tick()
                        onToggleFullscreen()
                    },
                    on = fullscreen,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (fullscreen) CupertinoIcons.Collapse else CupertinoIcons.Expand,
                contentDescription = if (fullscreen) t("Afficher la barre et les boutons", "Show Controls") else t("Plein écran", "Full Screen"),
                tint = if (fullscreen) Color.White else accent,
                modifier = Modifier.size(iconSize),
            )
        }
        Box(
            Modifier
                .size(buttonSize)
                .playerGlassButton(
                    CircleShape,
                    onClick = {
                        tick()
                        onClose()
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                CupertinoIcons.ChevronDown,
                contentDescription = t("Fermer les paroles", "Close Lyrics"),
                tint = accent,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

/**
 * The page of words. One clock reads the player; one list scroll, started a beat early and run on one curve, brings the sung line to its resting place;
 * each row's opacity, blur and size are worked out, as it is drawn, from one number: the fractional index of the line being sung, which animates over
 * the same time. Nothing recomposes while the page moves.
 */
@Composable
private fun LyricsList(
    lines: List<LyricLine>,
    livePosition: () -> Long,
    isPlaying: Boolean,
    active: Boolean,
    arrived: Boolean,
    fadeAlpha: () -> Float,
    onSeek: (Long) -> Unit,
    /** How far the list runs above its room (to the top of the screen) and below it (behind the buttons), in pixels. */
    abovePx: Int,
    belowPx: Int,
    immersive: () -> Float,
    selectingForShare: Boolean = false,
    selectedIndices: Set<Int> = emptySet(),
    onToggleSelect: (Int) -> Unit = {},
    showTranslation: Boolean = false,
    translatedLines: List<String?>? = null,
    showRomanization: Boolean = false,
) {
    val activeStyle = MaterialTheme.typography.headlineMedium.copy(
        fontSize = 28.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.3).sp,
        fontWeight = FontWeight.ExtraBold,
        textAlign = TextAlign.Start,
        // Drawn at a size and a height that change: the letters are placed between the pixels rather than jumping from one to the next.
        textMotion = TextMotion.Animated,
    )
    // Apple Music-style multi-singer duet detection: first vocalist left-aligned, secondary vocalists right-aligned.
    val duetAgents = remember(lines) { lines.mapNotNull { it.agent }.distinct() }
    val isDuet = duetAgents.size > 1
    val primaryAgent = duetAgents.firstOrNull()
    val density = LocalDensity.current
    val batterySaver = com.ikko.aura.ui.theme.LocalAuraBatterySaver.current
    // Quantized hardware BlurEffect cache for Apple Music-style depth-of-field on distant inactive lines:
    // 0 allocations per frame, 0 blur on the active line, clears smoothly to sharp while user browses.
    val depthBlurs = remember(density) {
        listOf(0.8f, 1.35f, 1.9f, 2.45f, 3.0f).map { rDp ->
            val rPx = with(density) { rDp.dp.toPx() }
            androidx.compose.ui.graphics.BlurEffect(rPx, rPx, androidx.compose.ui.graphics.TileMode.Decal)
        }
    }
    val readPos = rememberUpdatedState(livePosition)
    val accent = rememberPlayerInk()

    // The rows, each with its blur, were all drawn for the first time by the one frame their fade began on, 23 to 30 ms of it. They are now drawn from
    // the line that is up outwards, one more on each side by frame, in the hundred milliseconds before that.
    val drawnAround = remember { mutableIntStateOf(if (arrived) Int.MAX_VALUE else 0) }
    LaunchedEffect(arrived) {
        if (!arrived) { drawnAround.intValue = 0; return@LaunchedEffect }
        while (drawnAround.intValue < ROWS_AROUND) androidx.compose.runtime.withFrameNanos { drawnAround.intValue++ }
        drawnAround.intValue = Int.MAX_VALUE
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewportHeightDp = maxHeight
        // The sung line rests where it did when the list began at its room's top: a fraction of the room, now counted from the top of the screen.
        val roomPx = (constraints.maxHeight - abovePx - belowPx).coerceAtLeast(1)
        val anchor = ((abovePx + ANCHOR * roomPx) / constraints.maxHeight.coerceAtLeast(1)).coerceIn(0.1f, 0.9f)
        val listState = rememberLazyListState()

        // The line being sung, and the one the page is heading for (a beat ahead). Woken at the next line's stamp, capped at 150 ms to catch a seek.
        val sungIndex = remember(lines) { mutableIntStateOf(lines.indexAt(readPos.value() + com.ikko.aura.ui.components.LYRIC_LEAD_MS)) }
        val leadIndex = remember(lines) { mutableIntStateOf(sungIndex.intValue) }
        LaunchedEffect(lines, active, isPlaying) {
            if (!active) return@LaunchedEffect
            var lastPos = Long.MIN_VALUE
            while (true) {
                var pos = readPos.value() + com.ikko.aura.ui.components.LYRIC_LEAD_MS
                // A jitter of the position must not send the line back and forth across a stamp (see the lyric clock).
                if (isPlaying && pos < lastPos && lastPos - pos < com.ikko.aura.ui.components.BACKSTEP_HOLD_MS) pos = lastPos
                lastPos = pos
                val sung = lines.indexAt(pos)
                if (sungIndex.intValue != sung) sungIndex.intValue = sung
                val ahead = lines.indexAt(pos + scrollLead(lines, pos))
                if (leadIndex.intValue != ahead) leadIndex.intValue = ahead
                delay(if (isPlaying) nextLyricCheck(lines, pos, sung, ahead) else LYRIC_CHECK_MAX_MS)
            }
        }
        val needsFrameClock by remember(lines) {
            derivedStateOf {
                fun LyricLine?.moves() = this != null && (isWordSynced || isGap || background == null)
                lines.getOrNull(sungIndex.intValue).moves() || lines.getOrNull(leadIndex.intValue).moves()
            }
        }
        val clock = rememberLiveLyricClock(livePosition, isPlaying, active = active && needsFrameClock)

        // The number every row's look is a function of: which line is up, in rows, moving to each new one with the page and on the one curve.
        val focus = remember(lines) { Animatable(leadIndex.intValue.coerceAtLeast(0).toFloat()) }
        LaunchedEffect(lines) {
            snapshotFlow { leadIndex.intValue }.collectLatest { index ->
                focus.animateTo(index.coerceAtLeast(0).toFloat(), tween(LYRIC_MOVE_MS, easing = LYRIC_EASING))
            }
        }

        // Reading by hand: the page stays where the finger left it, undimmed and unblurred, and goes back to the singing a while after.
        val dragged by listState.interactionSource.collectIsDraggedAsState()
        var browsing by remember(lines) { mutableStateOf(false) }
        LaunchedEffect(dragged) {
            if (dragged) {
                browsing = true
            } else {
                delay(RESUME_AFTER_MS)
                browsing = false
            }
        }
        val browseMix = animateFloatAsState(
            targetValue = if (browsing) 1f else 0f,
            animationSpec = tween(LYRIC_MOVE_MS, easing = LYRIC_EASING),
            label = "lyricBrowse",
        )

        // The page's own journey, read by each row to know how far behind it should be: moved by the same animation as the list, so the two never part.
        var run by remember(lines) { mutableStateOf(ScrollRun(0f, 0)) }
        val since = remember(lines) { mutableFloatStateOf(ScrollRun.SPAN_MS) }

        // Following: set in place at once the first time it is up, then run to each new line (with the run-up as its duration, on the one curve).
        var placed by remember(lines) { mutableStateOf(false) }
        LaunchedEffect(lines, active) { if (!active) placed = false }
        LaunchedEffect(lines, active, browsing) {
            if (!active || browsing) return@LaunchedEffect
            snapshotFlow { leadIndex.intValue }.collectLatest { index ->
                if (index < 0) return@collectLatest
                snapshotFlow { listState.layoutInfo.viewportSize.height }.collectLatest { h ->
                    if (h <= 0) return@collectLatest
                    val visible = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
                    when {
                        !placed -> {
                            listState.centerOn(index, anchor, animate = false)
                            placed = true
                        }
                        visible != null -> {
                            val delta = listState.deltaToCenter(visible, anchor)
                            if (abs(delta) >= 1f) {
                                try {
                                    listState.scroll {
                                        run = ScrollRun(delta, index)
                                        var gone = 0f
                                        animate(0f, ScrollRun.SPAN_MS, animationSpec = tween(ScrollRun.SPAN_MS.toInt(), easing = LinearEasing)) { elapsed, _ ->
                                            val at = delta * LYRIC_EASING.transform((elapsed / LYRIC_MOVE_MS).coerceIn(0f, 1f))
                                            scrollBy(at - gone)
                                            gone = at
                                            since.floatValue = elapsed
                                        }
                                    }
                                } finally {
                                    since.floatValue = ScrollRun.SPAN_MS
                                }
                            }
                        }
                        // Off screen (after a seek, or a long break scrolled past): a jump, then the rest.
                        else -> listState.centerOn(index, anchor, animate = false)
                    }
                }
            }
        }

        LazyColumn(
            state = listState,
            userScrollEnabled = arrived,
            modifier = Modifier
                .fillMaxSize()
                .lyricsBottomFade(bottom = 150.dp, fadeAlpha = fadeAlpha, bottomScale = { 1f - immersive() * 0.75f }),
            contentPadding = PaddingValues(
                top = viewportHeightDp * anchor,
                bottom = viewportHeightDp * (1f - anchor),
                start = QUEUE_ROW_INSET,
                end = QUEUE_ROW_INSET,
            ),
            flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
        ) {
            itemsIndexed(lines, key = { index, _ -> index }, contentType = { _, line -> if (line.isWordSynced) "line_words" else "line" }) { index, line ->
                // Drawn as sung from the moment the page heads for it, still wholly unlit, until the line after has begun and its last word has settled.
                val isSung by remember(index, sungIndex, leadIndex) { derivedStateOf { index >= sungIndex.intValue - 1 && index <= maxOf(sungIndex.intValue, leadIndex.intValue) } }
                val isSecondaryVoice = isDuet && line.agent != null && line.agent != primaryAgent
                val lineAlign = if (isSecondaryVoice) TextAlign.End else TextAlign.Start
                val colAlign = if (isSecondaryVoice) Alignment.End else Alignment.Start
                val lineStyle = remember(activeStyle, lineAlign) { activeStyle.copy(textAlign = lineAlign) }
                val lineOrigin = if (isSecondaryVoice) TransformOrigin(1f, 0.5f) else TransformOrigin(0f, 0.5f)
                val drawn by remember(index) { derivedStateOf { abs(index - leadIndex.intValue) < drawnAround.intValue } }
                // How near the row is to being the line that is up, 0 to 1.
                fun near() = 1f - abs(index - focus.value).coerceIn(0f, 1f)
                fun rowAlpha() = lerpF(lerpF(RESTING_ALPHA, 1f, near()), BROWSING_ALPHA, browseMix.value)
                // The words still to come, against the row they are on: it is brighter than they are. Read by hand, a line not sung yet is as clear as the others.
                fun unsungAlpha(): Float {
                    val toCome = (index - focus.value).coerceIn(0f, 1f)
                    return (lerpF(lerpF(RESTING_ALPHA, UNSUNG_ALPHA, near()), BROWSING_ALPHA, browseMix.value * toCome) / rowAlpha()).coerceAtMost(1f)
                }
                val rowEffects = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = rowAlpha()
                        // Nothing on a row overlaps: its words are drawn fainter rather than the row through a layer of its own.
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                        val s = lerpF(INACTIVE_SCALE, 1f, near())
                        scaleX = s
                        scaleY = s
                        transformOrigin = lineOrigin
                        // Held back against the list's own movement: the list has already taken this row part of the way, so giving back what it has not
                        // earned yet leaves it trailing.
                        translationY = run.lag(index, since.floatValue)
                        // Apple Music-style depth-of-field blur on distant inactive lines; clears to crisp 0px while browsing.
                        if (!batterySaver && !selectingForShare) {
                            val dist = abs(index - focus.value)
                            val blurAmt = ((dist - 0.45f).coerceIn(0f, 2.5f) / 2.5f) * (1f - browseMix.value)
                            val level = (blurAmt * depthBlurs.size).toInt().coerceIn(0, depthBlurs.size)
                            renderEffect = if (level == 0) null else depthBlurs[level - 1]
                        } else {
                            renderEffect = null
                        }
                    }
                    .drawWithContent { if (drawn) drawContent() }
                if (line.isGap) {
                    GapDots(
                        line = line,
                        until = lines.getOrNull(index + 1)?.timeMs ?: line.endMs,
                        clock = { clock.longValue },
                        index = index,
                        focus = focus,
                        color = accent,
                        modifier = rowEffects.clickable(enabled = arrived) { onSeek(line.timeMs) },
                    )
                } else {
                    val isPicked = selectingForShare && index in selectedIndices
                    Column(
                        horizontalAlignment = colAlign,
                        modifier = rowEffects
                            .then(
                                if (isPicked) Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .padding(horizontal = 10.dp)
                                else Modifier,
                            )
                            .padding(vertical = 10.dp)
                            .combinedClickable(
                                enabled = arrived,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    if (selectingForShare) onToggleSelect(index)
                                    else onSeek(line.timeMs)
                                },
                                onLongClick = { onToggleSelect(index) },
                            ),
                    ) {
                        if (isSung && (line.isWordSynced || (!line.isGap && line.background == null))) {
                            val slot = (lines.getOrNull(index + 1)?.timeMs ?: (line.timeMs + 4000L)) - line.timeMs
                            val sweeping = remember(line, slot) { line.withEstimatedWords(slot) }
                            SungLyricLine(
                                line = sweeping,
                                positionProvider = { clock.longValue },
                                style = lineStyle,
                                color = accent,
                                unsungAlpha = ::unsungAlpha,
                                textAlign = lineAlign,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            Text(
                                text = line.text,
                                style = lineStyle,
                                color = accent,
                                textAlign = lineAlign,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (showRomanization && !line.romanization.isNullOrBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = line.romanization,
                                style = lineStyle.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
                                color = accent.copy(alpha = 0.64f),
                                textAlign = lineAlign,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        val translated = if (showTranslation) (line.translation ?: translatedLines?.getOrNull(index)) else null
                        if (!translated.isNullOrBlank()) {
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = translated,
                                style = lineStyle.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
                                color = accent.copy(alpha = 0.72f),
                                textAlign = lineAlign,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        line.background?.let { backing ->
                            Spacer(Modifier.height(4.dp))
                            if (isSung && backing.isWordSynced) {
                                SungLyricLine(
                                    line = backing,
                                    positionProvider = { clock.longValue },
                                    style = lineStyle.copy(fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold),
                                    color = accent.copy(alpha = 0.72f),
                                    unsungAlpha = ::unsungAlpha,
                                    textAlign = lineAlign,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                Text(
                                    text = backing.text,
                                    style = lineStyle.copy(fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold),
                                    color = accent.copy(alpha = 0.72f),
                                    textAlign = lineAlign,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** An instrumental break: three dots that fill as it elapses. */
@Composable
private fun GapDots(
    line: LyricLine,
    until: Long,
    clock: () -> Long,
    index: Int,
    focus: Animatable<Float, *>,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Box(contentAlignment = Alignment.CenterStart, modifier = modifier.height(36.dp)) {
        Box(
            modifier = Modifier
                .size(width = GAP_DOT_SIZE * 3 + GAP_DOT_GAP * 2, height = GAP_DOT_SIZE)
                .graphicsLayer {
                    // Seen only on or beside the sung line, and growing into place as it becomes it.
                    val presence = (1f - abs(index - focus.value)).coerceIn(0f, 1f)
                    alpha = presence
                    val grow = 0.85f + 0.15f * presence
                    scaleX = grow
                    scaleY = grow
                    transformOrigin = TransformOrigin(0f, 0.5f)
                }
                .drawBehind {
                    val span = (until - line.timeMs).coerceAtLeast(1L)
                    val through = ((clock() - line.timeMs).toFloat() / span).coerceIn(0f, 1f)
                    val radius = GAP_DOT_SIZE.toPx() / 2f
                    val stride = (GAP_DOT_SIZE + GAP_DOT_GAP).toPx()
                    repeat(GAP_DOTS) { dot ->
                        val lit = (through * GAP_DOTS - dot).coerceIn(0f, 1f)
                        drawCircle(
                            color = color.copy(alpha = GAP_DOT_REST + (1f - GAP_DOT_REST) * lit),
                            radius = radius,
                            center = Offset(radius + dot * stride, size.height / 2f),
                        )
                    }
                },
        )
    }
}

/** Of an alpha that the eye does not see, and that is drawn. */
private const val UNSEEN_ALPHA = 0.004f
/** How many rows on each side of the line that is up there may be on the screen. */
private const val ROWS_AROUND = 6

private fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/** How far the list has to move for [item] to stand at [anchor] of its window's height. */
private fun LazyListState.deltaToCenter(item: androidx.compose.foundation.lazy.LazyListItemInfo, anchor: Float): Float {
    val viewport = layoutInfo.viewportSize.height
    // Item offsets count from the end of the content padding: the padding is added back to get a place on the screen.
    val onScreen = item.offset + item.size / 2f - layoutInfo.viewportStartOffset
    return onScreen - viewport * anchor
}

/** Puts [index] at [anchor] at once. Far from the line it first jumps near, since a line that is not laid out has no position to aim at. */
private suspend fun LazyListState.centerOn(index: Int, anchor: Float, animate: Boolean) {
    if (layoutInfo.visibleItemsInfo.none { it.index == index }) scrollToItem(index)
    val item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return
    val delta = deltaToCenter(item, anchor)
    if (abs(delta) < 1f) return
    if (animate) animateScrollBy(delta) else scrollBy(delta)
}

/**
 * Bottom fade mask scoped strictly to the bottom [bottom] band instead of wrapping the entire
 * 1080×1240 LazyColumn in a fullscreen CompositingStrategy.Offscreen FBO. Saves ~75% GPU fill-rate
 * on Helio G99 / Mali-G57 with identical fade pixels.
 */
private fun Modifier.lyricsBottomFade(
    bottom: androidx.compose.ui.unit.Dp,
    fadeAlpha: () -> Float,
    bottomScale: () -> Float = { 1f },
): Modifier = this
    .graphicsLayer { alpha = fadeAlpha() }
    .drawWithContent {
        val a = fadeAlpha()
        val fadeH = (bottom.toPx() * bottomScale().coerceIn(0.2f, 1f)).coerceAtMost(size.height)
        if (a <= 0f || fadeH <= 1f) {
            drawContent()
            return@drawWithContent
        }
        val bandTop = (size.height - fadeH).coerceAtLeast(0f)
        // Upper region draws straight to the parent buffer (0 offscreen FBO).
        clipRect(0f, 0f, size.width, bandTop) {
            this@drawWithContent.drawContent()
        }
        // Only the bottom fade band uses a DstIn saveLayer (~150dp instead of full viewport).
        val paint = androidx.compose.ui.graphics.Paint()
        val canvas = drawContext.canvas
        canvas.saveLayer(androidx.compose.ui.geometry.Rect(0f, bandTop, size.width, size.height), paint)
        clipRect(0f, bandTop, size.width, size.height) {
            this@drawWithContent.drawContent()
        }
        drawRect(
            brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                colorStops = arrayOf(
                    0f to Color.Black,
                    1f to Color.Transparent,
                ),
                startY = bandTop,
                endY = size.height,
            ),
            topLeft = androidx.compose.ui.geometry.Offset(0f, bandTop),
            size = androidx.compose.ui.geometry.Size(size.width, fadeH),
            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
        )
        canvas.restore()
    }
