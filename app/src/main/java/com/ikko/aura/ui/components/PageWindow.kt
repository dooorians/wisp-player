package com.ikko.aura.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.animation.core.VectorConverter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.ikko.aura.data.AlbumCovers as ChosenCovers
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** How far into its way an opening is on its first picture: that of one picture. Begun at its very start, that picture did not move at all. */
private const val HEAD_START_NS = 11_000_000L

/** The most one of the first pictures of an opening adds to its way: a picture and a half. */
internal const val STEP_NS = 17_000_000L

/**
 * How long the screen shows one picture, as the last ones tell. The start of an opening goes on by that much on every picture (see
 * [WindowMath.goesSooner]): the screen shows them at an even pace even when one was long to make, and one that made up for its time was a leap between
 * two that were not, a jolt or two at the start of every opening.
 */
internal class Pace {
    private val last = LongArray(8) { Long.MAX_VALUE }
    private var at = 0

    fun seen(ns: Long) {
        if (ns < 5_000_000L) return
        last[at] = ns
        at = (at + 1) % last.size
    }

    val picture: Long get() = last.min().coerceAtMost(STEP_NS)
}

private val pace = Pace()

/**
 * [animate], but for its first picture: it moves already. The [calm] ones that come after it add no more than [STEP_NS] each: the first picture of a
 * whole page is a long one, and what sets off with it made up for that in one leap. [even]: just as much on each (see [Pace]).
 */
internal suspend fun animateAtOnce(from: Float, to: Float, speed: Float, way: androidx.compose.animation.core.AnimationSpec<Float>, calm: Int = 0, even: Boolean = false, each: (Float, Float) -> Unit) {
    val slowed = kotlin.coroutines.coroutineContext[androidx.compose.ui.MotionDurationScale]?.scaleFactor ?: 1f
    val run = androidx.compose.animation.core.TargetBasedAnimation(way, Float.VectorConverter, from, to, androidx.compose.animation.core.AnimationVector1D(speed))
    var t0 = Long.MIN_VALUE
    var last = 0L
    var pictures = 0
    var there = false
    while (!there) withFrameNanos { now ->
        if (t0 == Long.MIN_VALUE) t0 = now else {
            pace.seen(now - last)
            if (pictures++ < calm) t0 += (now - last - if (even) pace.picture else STEP_NS).coerceAtLeast(0L)
        }
        last = now
        val at = if (slowed == 0f) run.durationNanos else ((now - t0) / slowed).toLong() + HEAD_START_NS
        there = at >= run.durationNanos
        each(if (there) to else run.getValueFromNanos(at), if (there) 0f else run.getVelocityVectorFromNanos(at).value)
    }
}

/**
 * The numbers of the window: what was touched becomes the page, and the page becomes it again. [p] goes from 0 (the thing touched) to 1 (the page),
 * and back. Lengths are in units of a 1080 px wide screen.
 */
internal object WindowMath {
    // Tuned snappier to match the 2026-12-29 Apple Music screen recording (open ~199ms 95%, close ~170ms 95%).
    const val OPEN_DAMPING = 1f
    const val OPEN_STIFFNESS = 560f
    const val BACK_DAMPING = 0.95f
    const val BACK_STIFFNESS = 660f
    const val SIZE_DAMPING = 0.84f
    const val SIZE_STIFFNESS = 580f
    const val THRESHOLD = 0.001f

    /**
     * Where an opening is after [ns] while its page is still being made, and how fast it goes: from its first picture on, a little quicker on each,
     * and never still. It went to a twentieth of its way at once and stood there until the page came, five to seven pictures the same, then left at
     * full speed: a jolt at the start of every opening. The spring takes over from this very speed, and arrives when it did.
     */
    fun waits(ns: Long, kind: WindowKind = WindowKind.Cover): FloatArray {
        val t = ns / 1e9f
        // Keep the faster pre-spring ramp for Folders only: on Artist (Round), matching Album's
        // WAIT_GAIN keeps p well below PAGE_AT_ONCE (0.15) so the spring launches in one continuous
        // motion without ever falling back to the 110ms linear reveal fade.
        val gain = if (kind == WindowKind.Folder) SOONER_GAIN else WAIT_GAIN
        return floatArrayOf((t * (WAIT_SPEED + gain * t / 2f)).coerceAtMost(1f), WAIT_SPEED + gain * t)
    }

    /**
     * A folder and an artist: each of the pictures before the spring goes on by as much time as the one before (see [Pace]). A folder gathers speed
     * towards it as well: at the pace of an album it was a start in two times. An artist keeps that pace: any quicker, its page came too late to be shown at once.
     */
    fun goesSooner(kind: WindowKind) = kind == WindowKind.Folder || kind == WindowKind.Round

    private const val WAIT_SPEED = 1.1f
    private const val WAIT_GAIN = 12f
    private const val SOONER_GAIN = 24f

    /** Up to there a page that has just been made is shown as far as it is due: no more of it comes at once than from one picture to the next. Further on, it fades in. */
    const val PAGE_AT_ONCE = 0.15f

    const val PRESSED = 0.965f
    const val PRESSED_FOLDER = 0.956f
    /** The corners of a folder are drawn a little squarer than a circle's: what a round one of the same look measures. */
    const val ROUND_AS_FOLDER = 0.86f
    private const val FAN = 1.45f
    const val CORNER_U = 58f
    /** Above the mini player, this high: no shadow, no fade, no gradient. */
    const val CLEAR_ABOVE_PLAYER_U = 110f
    const val DIM = 0.24f
    const val GONE_MS = 200
    const val GONE_SCALE = 0.96f
    /** How far [SIZE_DAMPING] and [SIZE_STIFFNESS] go past their end. */
    private const val OVERSHOOT = 0.00773f
    /** From here on the page is all but where it will rest: it takes touches, while the window ends its way. */
    const val USABLE = 0.85f
    /** From here on the page is where it will rest, but for a few pixels. */
    const val ARRIVED = 0.99f
    /** From here on a finger scrolls the page that opens. */
    const val SCROLLED = 0.3f
    /** How much smaller the page is, and how far on its way back, once a finger has pulled it across the whole screen. */
    private const val PULL_SHRINK = 0.34f
    private const val PULL_P = 0.20f

    fun s(a: Float, b: Float, p: Float): Float {
        val t = ((p - a) / (b - a)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

    /** The window: its centre goes by [p], its size by [size], which alone goes past its end on the way back, and its height by [tall], a little later. */
    fun frame(from: Rect, width: Float, height: Float, p: Float, size: Float = p, tall: Float = size): Rect {
        val cx = mix(from.center.x, width / 2f, p)
        val cy = mix(from.center.y, height / 2f, p)
        val w = mix(from.width, width, size) / 2f
        val h = mix(from.height, height, tall) / 2f
        return Rect(cx - w, cy - h, cx + w, cy + h)
    }

    fun corner(from: Float, unit: Float, p: Float): Float {
        val mid = CORNER_U * unit
        return if (p < 0.45f) mix(from, mid, s(0f, 0.45f, p)) else mid * (1f - s(0.78f, 1f, p))
    }

    private const val MELT_FROM = 0.55f
    private const val MELT_TO = 0.03f

    /** What is left of a page going back to its card. By the time it takes and not by the way: what is left of that halves over and over, so that a
     *  part of it goes by in four frames at first, and in twenty as it lands. */
    private fun melts(p: Float): Float =
        if (p <= MELT_TO) 0f else s(0f, 1f, kotlin.math.ln(p / MELT_TO) / kotlin.math.ln(MELT_FROM / MELT_TO))

    fun pageAlpha(kind: WindowKind, p: Float, returning: Boolean): Float = when (kind) {
        WindowKind.Cover -> if (returning) s(0.07f, 0.46f, p) else s(0.05f, 0.36f, p)
        WindowKind.Banner -> if (returning) s(0.12f, 0.48f, p) else s(0.10f, 0.40f, p)
        // Back, it is the page that gets smaller and lower, whole, and it only melts into the card where the window is slow and nearly there.
        // Gone while the window was large and quick, four frames took it all away, and a bare plate went on alone: a flash.
        WindowKind.Card -> if (returning) melts(p) else s(0.18f, 0.56f, p)
        WindowKind.Round -> if (returning) s(0.10f, 0.56f, p) else s(0.08f, 0.50f, p)
        WindowKind.Folder -> if (returning) s(0.13f, 0.48f, p) else s(0.12f, 0.44f, p)
        WindowKind.Slide -> 1f
    }

    /** How long a window that opens has been on its way, as the way it has left tells: that halves over and over, where the way itself is half gone in two pictures. */
    private fun since(p: Float): Float = if (p >= 0.999f) 7f else -kotlin.math.ln(1f - p.coerceAtLeast(0f))

    /** A cover the size of its window losing its lines, and being no more than its colours. */
    fun softened(p: Float): Float = s(0f, 0.8f, since(p))

    /** And these going down to the page's own, by the time it takes: by the way it goes, a bright cover was a dark page two pictures later, and was a flash. */
    fun darkened(p: Float): Float {
        // From the first picture on, and less and less: the window grows as it goes down, and gives no more light on the whole than the cover did.
        val left = 1f - (since(p) / DARK_AT).coerceIn(0f, 1f)
        return 1f - left * left
    }

    private const val DARK_AT = 3.2f

    /** The way back: the page's colours turning into the cover's while the window is still large, */
    fun darkBack(p: Float): Float = s(0.05f, 0.90f, p)

    /** and the cover's lines coming out of them as it lands. */
    fun softBack(p: Float): Float = s(0.06f, 0.42f, p)

    fun captionAlpha(kind: WindowKind, p: Float, returning: Boolean): Float = when {
        kind == WindowKind.Folder && returning -> 1f - s(0.04f, 0.25f, p)
        kind != WindowKind.Card -> 1f - s(0f, 0.15f, p)
        returning -> 1f - melts(p)
        else -> 1f - s(0f, 0.24f, p)
    }

    /** A card's colour becoming its page's. */
    fun cardToPage(p: Float): Float = s(0.02f, 0.60f, p)

    /** And back: with what is written on it. */
    fun pageToCard(p: Float): Float = pageAlpha(WindowKind.Card, p, returning = true)

    /** What is written on a card is there again a little before the page's own has gone: they lie on each other, and there is always one to read. */
    fun cardWords(said: Float, shown: Float): Float = min((said * 1.6f).coerceAtMost(1f), ((1f - shown) * 1.6f).coerceAtMost(1f))

    /** How much is left of what the page has written beside its cover: the card's title takes its place at once, over it, and as large. */
    fun titleLeft(p: Float): Float = s(0.78f, 1f, p)

    /** How much is left of what the page has under its title, which it goes with: gone in two frames, it left a hole and was a flash. */
    fun underTitleLeft(p: Float): Float = s(0.34f, 0.88f, p)

    /** How far a card's title has gone from where the page has its own to its place beside the cover: not before the page's has cleared. */
    fun titleHome(p: Float): Float = 1f - s(0.10f, 0.74f, p)

    /** How much a page going back to its card looks like the glass it becomes: lighter, its edge lit. As dark as a page, it was a mat plate over cards of glass. */
    fun glassy(p: Float): Float = 1f - s(0.25f, 0.88f, p)

    /** A title's first line: its left, the middle of its height, and the size of its letters. */
    class TitleAt(val x: Float, val y: Float, val font: Float)

    fun titleBetween(page: TitleAt, card: TitleAt, home: Float): TitleAt =
        TitleAt(mix(page.x, card.x, home), mix(page.y, card.y, home), mix(page.font, card.font, home))

    /**
     * How far a window going back to a card has closed on it, beyond what its way does: with it, from its first step to its last. Closed at once, all
     * that is on the page was cut off in a few frames; closed at the end, it was an empty panel four times as tall as the card.
     */
    fun closes(p: Float): Float = 1f - p.coerceIn(0f, 1f)

    /** [frame] with its foot taken up, by [closed], to where a card as wide as it has its own. */
    fun closedOn(frame: Rect, card: Rect, closed: Float): Rect {
        val foot = frame.top + card.height * frame.width / card.width
        return Rect(frame.left, frame.top, frame.right, frame.bottom + (foot - frame.bottom) * closed)
    }

    /** The foot of a card whose cover is at [cover], as far from it as it is at rest. */
    fun cardFoot(from: Rect, coverFrom: Rect, cover: Rect): Float =
        cover.bottom + (from.bottom - coverFrom.bottom) * cover.width / coverFrom.width

    /** A card goes up and down along a slight curve. */
    fun curved(p: Float): Float = 1f - (1f - p.coerceIn(0f, 1f)).pow(1.22f)

    fun foot(kind: WindowKind, p: Float, returning: Boolean): Float = p.coerceIn(0f, 1f).let {
        when (kind) {
            WindowKind.Folder -> if (returning) it.pow(1.4f) else it
            // As on the iPhone: a cover widens first, and its height follows.
            WindowKind.Cover, WindowKind.Banner -> it.pow(if (returning) 1.12f else 1.35f)
            else -> it.pow(if (returning) 1.6f else 1.3f)
        }
    }

    /** How far out a folder's covers are: from where the finger had them ([touched]) and on, out of the folder. */
    fun fanOut(p: Float, touched: Float): Float = touched + (FAN - touched) * s(0f, 0.42f, p)

    /**
     * On the way back they are in it from the start: going in as it landed, they were one movement too many. Only a page called back while it was
     * still opening has them out ([then], at [p0]): they are in by the middle of the way.
     */
    fun fanBack(then: Float, p: Float, p0: Float): Float = if (p0 <= 0f || p0 >= 1f) 0f else then * s(0.5f * p0, p0, p)

    /** A folder becomes a page: how much of its step is left. */
    fun step(p: Float): Float = 1f - s(0.06f, 0.30f, p)

    fun folderFrame(from: Rect, width: Float, height: Float, p: Float, foot: Float): Rect =
        Rect(mix(from.left, 0f, p), mix(from.top, 0f, p), mix(from.right, width, p), mix(from.bottom, height, foot))

    /** The search bar over something that was under it: it clears above the window, and is there again as it comes back. */
    fun header(p: Float): Float = 1f - s(0.05f, 0.30f, p)

    /** The window of a card: its sides go by [p], its top by [curved], its foot by [foot], given apart as the way back may take it up. */
    fun cardFrame(from: Rect, width: Float, height: Float, p: Float, foot: Float): Rect =
        Rect(mix(from.left, 0f, p), mix(from.top, 0f, curved(p)), mix(from.right, width, p), mix(from.bottom, height, foot))

    /** [part], somewhere in [whole], once [whole] is as wide as [frame], from its top left. */
    fun within(frame: Rect, whole: Rect, part: Rect): Rect {
        val k = frame.width / whole.width
        val x = frame.left + (part.left - whole.left) * k
        val y = frame.top + (part.top - whole.top) * k
        return Rect(x, y, x + part.width * k, y + part.height * k)
    }

    /** Where a card's cover is, on its way to the page's. */
    fun cardCover(from: Rect, to: Rect, p: Float): Rect {
        val x = mix(from.left, to.left, p)
        val y = mix(from.top, to.top, curved(p))
        return Rect(x, y, x + mix(from.width, to.width, p), y + mix(from.height, to.height, p))
    }

    fun between(a: Rect, b: Rect, p: Float): Rect =
        Rect(mix(a.left, b.left, p), mix(a.top, b.top, p), mix(a.right, b.right, p), mix(a.bottom, b.bottom, p))

    /** Where the whole of a picture is when it fills [room], cut in its middle. */
    fun wholePicture(room: Rect, pw: Int, ph: Int): Rect {
        if (pw <= 0 || ph <= 0) return room
        val k = max(room.width / pw, room.height / ph)
        val w = pw * k / 2f
        val h = ph * k / 2f
        val c = room.center
        return Rect(c.x - w, c.y - h, c.x + w, c.y + h)
    }

    /**
     * Where the picture of a page goes, read as its window moves: null, it stays where it went. An artist's photo is most of the page's height, and the
     * page is made a part of that at a time (see [PageParts]): read before it is [whole], the photo was cut at its foot, its middle a quarter of the
     * screen too high, and the picture went up and came down again on the first pictures of every opening.
     */
    fun landsAt(kind: WindowKind, seen: Rect?, known: Rect?, whole: Boolean): Rect? =
        if (kind == WindowKind.Round && !whole && known != null) null else seen

    /** What the rebound does to a card as a whole, out of [size] being ahead of [p]: nothing in it is stretched. */
    fun rebound(kind: WindowKind, from: Float, width: Float, p: Float, size: Float): Float {
        val at = mix(from, width, p)
        if (at <= 0f) return 1f
        val now = mix(from, width, size)
        // Past its end it goes as far as an album's cover does, whatever its width: a row as wide as the screen would hardly move.
        val goal = when (kind) {
            WindowKind.Card -> 0.018f
            WindowKind.Banner, WindowKind.Folder -> 0.014f
            else -> 0f
        }
        val more = (goal - OVERSHOOT * (width - from) / from).coerceAtLeast(0f) * from * s(0f, OVERSHOOT, -size)
        return ((now - more) / at).coerceIn(0.5f, 1.5f)
    }

    /** The page behind. On the way back it goes on coming forward while the window lands. */
    fun behindScale(p: Float, returning: Boolean): Float {
        val q = p.coerceIn(0f, 1f)
        return if (returning) 1f - 0.03f * q.pow(0.72f) else 1f - 0.025f * q
    }

    /** How far a finger has pulled the page: 0 where it took hold of it, 1 a whole screen's width away, whichever way it went. */
    fun pulled(width: Float, dx: Float, dy: Float): Float = if (width <= 0f) 0f else (kotlin.math.hypot(dx, dy) / width).coerceIn(0f, 1f)

    fun pulledP(d: Float): Float = 1f - PULL_P * d

    // A page that comes in from the right (WindowKind.Slide). q: 0 the page it opens from, 1 the page.
    const val SLIDE_STIFFNESS = 462f
    const val SLIDE_THRESHOLD = 0.0005f
    const val SLIDE_LIT = 0.10f
    /** How much quicker the way out is for each width a second the finger went at. */
    private const val SLIDE_HASTE = 0.35f
    /** Past that many widths a second it goes no quicker: it was gone before it was seen to go. */
    const val SLIDE_FASTEST = 4f

    fun slideX(width: Float, q: Float): Float = width * (1f - q)
    fun slideUnderX(width: Float, q: Float): Float = -0.30f * width * q
    fun slideDim(q: Float): Float = 0.10f * q
    fun slideCorner(unit: Float, q: Float): Float = CORNER_U * unit * (1f - s(0.93f, 1f, q))
    /** It is never there on the first frame, nor on the last. */
    fun slideShadow(q: Float): Float = s(0.03f, 0.34f, q) * (1f - s(0.72f, 1f, q))
    /**
     * What drives the way out of a page left by a finger that went at [speed] widths a second: a slow one leaves it as the button does, a quick one
     * sends it off in proportion. The page does not follow the finger: held to it, it had to be carried out.
     */
    fun slideOutStiffness(speed: Float): Float = SLIDE_STIFFNESS * (1f + SLIDE_HASTE * speed.coerceIn(0f, SLIDE_FASTEST))

    /**
     * [dt] seconds more of the way out of a page that glides off, at [p] and going at [v]: where it is, and its speed. [stiffness] may change on the
     * way, as the finger hurries it: neither the place nor the speed ever jumps.
     */
    fun glided(p: Float, v: Float, stiffness: Float, dt: Float): FloatArray {
        val w = kotlin.math.sqrt(stiffness)
        val e = kotlin.math.exp(-w * dt)
        val c = v + w * p
        return floatArrayOf(((p + c * dt) * e).coerceIn(0f, 1f), (v - w * c * dt) * e)
    }

    /** The page under the finger: what it took hold of at ([gx], [gy]) stays under it, at ([x], [y]), and the page gets smaller round it. */
    fun held(width: Float, height: Float, gx: Float, gy: Float, x: Float, y: Float): Rect {
        val s = 1f - PULL_SHRINK * pulled(width, x - gx, y - gy)
        val left = x - gx * s
        val top = y - gy * s
        return Rect(left, top, left + width * s, top + height * s)
    }

    /**
     * Let go of, the window is on its way home at once, as on the iPhone: read off a film of five of them, it leaves the finger at 6.6 to 10 times what is
     * left of its way a second, and has a tenth left after 150 ms. Set off from a stand it took twice that.
     */
    const val LET_GO_STIFFNESS = 300f
    private const val LAUNCH = 8.5f
    private const val LAUNCH_MOST = 10f
    /** From a finger that was still, the page must not jump out from under it. */
    private const val LAUNCH_STILL = 4f

    /** What part of its way a second the window leaves a finger at that goes at [vx], [vy]. */
    fun launch(width: Float, vx: Float, vy: Float): Float =
        if (width <= 0f) LAUNCH_STILL else mix(LAUNCH_STILL, LAUNCH, (kotlin.math.hypot(vx, vy) / width).coerceIn(0f, 1f))

    private const val LET_GO_FASTEST = 4f

    /** How fast the window [held] is going, its centre and its two sides, under a finger that goes at [vx], [vy]. */
    fun heldSpeed(width: Float, height: Float, gx: Float, gy: Float, x: Float, y: Float, vx: Float, vy: Float): FloatArray {
        val dx = x - gx
        val dy = y - gy
        val far = kotlin.math.hypot(dx, dy)
        val ds = if (far <= 0f || far >= width) 0f else -PULL_SHRINK * (dx * vx + dy * vy) / (far * width)
        return floatArrayOf(vx + ds * (width / 2f - gx), vy + ds * (height / 2f - gy), width * ds, height * ds)
    }

    /** [speed] as the way from [from] to [home], begun at [launch], can take it up: a finger that goes there already makes it no quicker than the iPhone. */
    fun takenBy(speed: FloatArray, from: Rect, home: Rect, launch: Float = 0f): FloatArray {
        val most = LET_GO_FASTEST * 1080f
        fun one(v: Float, apart: Float) = noFurther(v.coerceIn(-most, most), apart, LAUNCH_MOST - launch)
        return floatArrayOf(
            one(speed[0], from.center.x - home.center.x), one(speed[1], from.center.y - home.center.y),
            one(speed[2], from.width - home.width), one(speed[3], from.height - home.height),
        )
    }

    /**
     * The one way of a window let go of at [from], going at [speed], to [home]. [apart] goes from 1 to 0 and starts at [launch], [sized] is the same for its
     * sides, and [drift] is what a speed of 1 adds. The window's own way and what the finger had put apart were added up: it went up, then down, and
     * its size stopped on the way.
     */
    fun letGo(home: Rect, from: Rect, speed: FloatArray, apart: Float, sized: Float, drift: Float): Rect {
        val cx = home.center.x + (from.center.x - home.center.x) * apart + speed[0] * drift
        val cy = home.center.y + (from.center.y - home.center.y) * apart + speed[1] * drift
        val w = (home.width + (from.width - home.width) * sized + speed[2] * drift).coerceAtLeast(1f) / 2f
        val h = (home.height + (from.height - home.height) * sized + speed[3] * drift).coerceAtLeast(1f) / 2f
        return Rect(cx - w, cy - h, cx + w, cy + h)
    }

    /** The speed [v], at most [pace] times what is [apart] from its place a second: by itself, as far as it does not carry it past it. */
    fun noFurther(v: Float, apart: Float, pace: Float = kotlin.math.sqrt(BACK_STIFFNESS)): Float {
        val most = pace * kotlin.math.abs(apart)
        return if (apart >= 0f) v.coerceAtLeast(-most) else v.coerceAtMost(most)
    }

    fun heldCorner(unit: Float, d: Float): Float = CORNER_U * unit * s(0f, 0.10f, d)

    fun dim(p: Float): Float = DIM * p.coerceIn(0f, 1f)

    /** On the black background, how much is left of the glass as it was before the window moved. */
    fun oldGlass(p: Float, returning: Boolean): Float = if (returning) s(0.70f, 1f, p) else 1f - s(0f, 0.30f, p)

    fun shadow(p: Float): Float = s(0f, 0.24f, p) * (1f - s(0.80f, 1f, p))

    /** The bounds of a square picture's part that fills [w] x [h], cut in its middle: left, top, width, height in the picture. */
    fun crop(pw: Int, ph: Int, w: Float, h: Float): IntArray {
        if (w <= 0f || h <= 0f) return intArrayOf(0, 0, pw, ph)
        val k = min(pw / w, ph / h)
        val cw = (w * k).toInt().coerceIn(1, pw)
        val ch = (h * k).toInt().coerceIn(1, ph)
        return intArrayOf((pw - cw) / 2, (ph - ch) / 2, cw, ch)
    }

    /**
     * [value] of the way back, taken up from what it was on the way out ([then], at [p0]) when Back is pressed in the middle of the opening:
     * the two ways do not have the same curves, and going from one to the other in one frame showed.
     */
    fun takenUp(value: (Float) -> Float, then: Float, p: Float, p0: Float): Float =
        if (p0 <= 0f || p0 >= 1f) value(p) else value(p) + (then - value(p0)) * (p / p0).coerceIn(0f, 1f)
}

/** What a window grows out of. */
enum class WindowKind {
    /** A cover: it fills the window, and the page, whole, comes in over it. */
    Cover,
    /** A featured card: as a cover, its words apart. */
    Banner,
    /** A cover with words beside it: the page hangs on the cover, which goes to its place in it. */
    Card,
    /** An artist's photo, which becomes the page's. */
    Round,
    /** A folder of the library, which opens into the page, with its own shape (see [WindowFolder]). */
    Folder,
    /** Nothing that becomes the page (a row, a title, a name): the page comes in from the right, over the one it opens from. */
    Slide,
}

/** How a page is to open: out of what, with which picture. */
class WindowStart(
    val kind: WindowKind = WindowKind.Cover,
    /** The size the picture is shown at, in px: the one already in memory is what the window starts with. Null: what is shown is kept as it is. */
    val picturePx: Int? = null,
    val uri: android.net.Uri? = null,
    val cacheKey: String? = null,
    /** The card itself ([WindowKind.Card]), the cover being the anchor of the trip. */
    val card: HeroAnchor? = null,
    val cardCornerPx: Float = 0f,
    /** The card's title, the size of its letters and the height of its lines, in px. */
    val title: HeroAnchor? = null,
    val titleFontPx: Float = 0f,
    val titleLinePx: Float = 0f,
    /** The page is part of the screen the folder is on: it has no route of its own, and its bar is drawn apart from it. */
    val sameScreen: Boolean = false,
    /** The page has colours of its own ([WindowKind.Slide]). */
    val coloured: Boolean = true,
    /** It opens from the full-screen player, which stands over the pages ([WindowKind.Slide]). */
    val overPlayer: Boolean = false,
    /** The covers it is made of, when it is not one picture (a mosaic, a featured card): their colours alone are wanted of them. */
    val coversOf: (() -> android.graphics.Bitmap?)? = null,
)

/** Where each cover of a picture made of several is, in parts of it: one whole, two by two, or a large one with two beside it (a featured card). */
internal object CoverTiles {
    val whole = listOf(Rect(0f, 0f, 1f, 1f))
    val four = listOf(Rect(0f, 0f, 0.5f, 0.5f), Rect(0.5f, 0f, 1f, 0.5f), Rect(0f, 0.5f, 0.5f, 1f), Rect(0.5f, 0.5f, 1f, 1f))
    private const val LARGE = 1.45f / 2.45f
    val featured = listOf(Rect(0f, 0f, LARGE, 1f), Rect(LARGE, 0f, 1f, 0.5f), Rect(LARGE, 0.5f, 1f, 1f))

    const val POINTS = 24

    /** [tile] in points of the small picture: none is left out between two of them, and none is empty. */
    fun points(tile: Rect): IntArray {
        val l = (tile.left * POINTS).toInt().coerceIn(0, POINTS - 1); val t = (tile.top * POINTS).toInt().coerceIn(0, POINTS - 1)
        return intArrayOf(l, t, ((tile.right * POINTS).toInt() - l).coerceAtLeast(1), ((tile.bottom * POINTS).toInt() - t).coerceAtLeast(1))
    }

    /** [covers], each in its tile, as one very small picture; null when one of them is not in memory. */
    fun picture(covers: List<android.graphics.Bitmap?>, tiles: List<Rect>): android.graphics.Bitmap? {
        if (covers.size < tiles.size || covers.any { it == null }) return null
        val out = IntArray(POINTS * POINTS)
        tiles.forEachIndexed { i, tile ->
            val (x, y, w, h) = points(tile)
            val small = android.graphics.Bitmap.createScaledBitmap(covers[i]!!, w, h, true)
            small.getPixels(out, y * POINTS + x, POINTS, 0, 0, w, h)
        }
        return android.graphics.Bitmap.createBitmap(out, POINTS, POINTS, android.graphics.Bitmap.Config.ARGB_8888)
    }
}

/** The most light a cover's colours give, on the whole, once they fill the window. */
private const val GLOW_LIGHT = 0.34f

/** A cover as no more than its colours: so few points, each run into its neighbours, that no line of it is left. */
private fun glowOf(cover: android.graphics.Bitmap): ImageBitmap {
    val n = 24
    val small = android.graphics.Bitmap.createScaledBitmap(cover, n, n, true)
    val from = IntArray(n * n)
    small.getPixels(from, 0, n, 0, 0, n, n)
    val to = IntArray(n * n)
    val reach = 3
    var a = from
    var b = to
    repeat(4) { pass ->
        val step = if (pass % 2 == 0) 1 else n
        for (y in 0 until n) for (x in 0 until n) {
            val along = if (step == 1) x else y
            val row = y * n + x - along * step
            var red = 0; var green = 0; var blue = 0
            for (d in -reach..reach) {
                val c = a[row + (along + d).coerceIn(0, n - 1) * step]
                red += c shr 16 and 255; green += c shr 8 and 255; blue += c and 255
            }
            val m = reach * 2 + 1
            b[y * n + x] = (255 shl 24) or (red / m shl 16) or (green / m shl 8) or (blue / m)
        }
        val t = a; a = b; b = t
    }
    // A white cover as large as the screen would be a flash of its own: it is let down to a middling light.
    var light = 0L
    for (c in a) light += (c shr 16 and 255) * 3 + (c shr 8 and 255) * 6 + (c and 255)
    val most = GLOW_LIGHT * 255f / (light / (n * n * 10f)).coerceAtLeast(1f)
    if (most < 1f) for (i in a.indices) {
        val c = a[i]
        a[i] = (255 shl 24) or (((c shr 16 and 255) * most).toInt() shl 16) or (((c shr 8 and 255) * most).toInt() shl 8) or ((c and 255) * most).toInt()
    }
    return android.graphics.Bitmap.createBitmap(a, n, n, android.graphics.Bitmap.Config.ARGB_8888).also { it.prepareToDraw() }.asImageBitmap()
}

/** One window, from what was touched to the page and back: put aside while another opens from that page. */
internal class WindowTrip(
    val id: Int,
    val key: String,
    val start: WindowStart,
    /** What the window grows out of; for a card, the card. */
    var anchor: HeroAnchor,
    var cover: HeroAnchor,
    var from: Rect,
    var coverFrom: Rect,
    val corner: Float,
    /** The colours of what is under the window; null: the track's. */
    val under: AlbumTheme?,
    /** It opens over the search, which is over the pages. */
    val overSearch: Boolean,
) {
    val kind: WindowKind get() = start.kind
    var picture: ImageBitmap? by mutableStateOf(null)
    /** Its colours alone: a few points of it, which the graphics chip draws out over the window. */
    val glow: ImageBitmap? by lazy(LazyThreadSafetyMode.NONE) {
        runCatching { (picture?.asAndroidBitmap() ?: start.coversOf?.invoke())?.let(::glowOf) }.getOrNull()
    }
    /** Where the page has the picture, in the page. */
    var landing: Rect? = null
    /** The page hangs on the picture, which has its place in both. Not when there is none, or when the page has been scrolled. */
    var hangs = false
    /** The page is still where it opened: its picture is on the screen. A finger may have taken it out of its place since. */
    var inSight = false
    /** Where the page has its title, in the page, and the size of its letters and of its lines. */
    var titleLanding: Rect? = null
    var titleFont = 0f
    var titleLine = 0f
    /** Where the card has its own, on the screen, the card at rest. */
    var titleFrom: Rect? = null
    /** What its element's layers were last drawn for: those of another trip are not its own. */
    var captioned = false
    var carded = false
    var shown = false
    /** The element was, as it was touched, partly under the search bar. */
    var underHeader by mutableStateOf(false)
    /** It was touched on Home or in the library, which stay there under every page. */
    var fromTabs = false
    /** The page it was touched on, as it was under the window: that one is let go of by the navigation, and is not there to be seen when this one is pulled. */
    var shot: ImageBitmap? by mutableStateOf(null)
    /** The trip of the page it opens from, -1 when it has none. */
    var parent = -1
    val slides: Boolean get() = start.kind == WindowKind.Slide
    /** The page's bar is not in it, but drawn over the pages with the library's: it goes with its page all the same. */
    val ownBar: Boolean = start.sameScreen || (start.kind == WindowKind.Slide && key == PLAYLISTS_KEY)
}

private val PLAYLISTS_KEY = com.ikko.aura.navigation.settingsTripKey(com.ikko.aura.navigation.AuraDestination.Playlists.route)

/** A page that may open in a window, as the window knows it: its colours, and where it has its picture. */
@Stable
class WindowPageEnd {
    var theme: AlbumTheme? by mutableStateOf(null)
    /** It will never have any (an artist nobody has a picture of). */
    var plain by mutableStateOf(false)
    /** Something of its head is still being looked for (what the device has of an album): made meanwhile, it is not shown before. */
    internal var waits by mutableStateOf(false)
    internal var page: LayoutCoordinates? = null
    /** What is over its list, from where a finger that goes down takes the page; null: it is not taken that way. */
    internal var head: PageHead? = null
    internal var picture: LayoutCoordinates? = null
    /** Its title, the size of its letters and the height of its lines, in px. */
    internal var title: LayoutCoordinates? = null
    internal var titleFont = 0f
    internal var titleLine = 0f

    internal fun pictureRect(): Rect? = rectOf(picture)

    internal fun titleRect(): Rect? = if (titleFont > 0f) rectOf(title) else null

    private fun rectOf(what: LayoutCoordinates?): Rect? {
        val page = page?.takeIf { it.isAttached } ?: return null
        val picture = what?.takeIf { it.isAttached } ?: return null
        if (picture.size.width <= 0 || picture.size.height <= 0) return null
        return runCatching { page.localBoundingBoxOf(picture, clipBounds = false) }.getOrNull()
    }
}

val LocalWindowPageEnd = androidx.compose.runtime.staticCompositionLocalOf<WindowPageEnd?> { null }

/** The back of a page the navigation shows, laid under any of its own; none for a page of the library. */
internal val LocalPageBack = androidx.compose.runtime.staticCompositionLocalOf<(@Composable () -> Unit)?> { null }

/** The page's own picture (an album's cover, an artist's photo): where what was touched goes. */
@Composable
fun Modifier.windowPicture(): Modifier {
    val end = LocalWindowPageEnd.current ?: return this
    return onGloballyPositioned { end.picture = it }
}

/** The page's title, beside its picture: what is written on a card leaves from there on its way back. */
@Composable
fun Modifier.windowTitle(style: androidx.compose.ui.text.TextStyle): Modifier {
    val end = LocalWindowPageEnd.current ?: return this
    val density = androidx.compose.ui.platform.LocalDensity.current
    return onGloballyPositioned {
        end.title = it
        with(density) { end.titleFont = style.fontSize.toPx(); end.titleLine = style.lineHeight.toPx() }
    }
}

/** Tells the window the page opens in what its colours are; [plain]: it has none, and will have none. */
@Composable
fun TellsWindow(theme: AlbumTheme?, plain: Boolean = false) {
    val end = LocalWindowPageEnd.current ?: return
    SideEffect {
        if (theme != null && end.theme !== theme) end.theme = theme
        if (end.plain != plain) end.plain = plain
    }
}

/**
 * For a page whose head waits for a read of the device: false for its first frame, which is long enough without it, then true. It is made while the read
 * goes on, and its window waits for that read to show it ([known]). True at once on a page that does not open in a window.
 */
@Composable
internal fun madeAhead(known: Boolean): Boolean {
    val end = LocalWindowPageEnd.current
    val hero = LocalHero.current
    val ahead = remember { end != null && hero.phase == HeroPhase.Opening && hero.window.opens && !hero.window.slides }
    if (!ahead || end == null) return known
    val begun = remember { mutableStateOf(known) }
    if (!begun.value) androidx.compose.runtime.LaunchedEffect(Unit) { withFrameNanos { begun.value = true } }
    SideEffect { if (end.waits == known) end.waits = !known }
    return begun.value
}

/** How far what opens a window goes down under the finger. */
const val PRESSED_BEFORE_WINDOW = WindowMath.PRESSED

/** Where this is on the screen, with the scale it is drawn at (a card under the finger is smaller than it is laid out). */
internal fun LayoutCoordinates.drawnRectInRoot(): Rect? {
    if (!isAttached || size.width <= 0 || size.height <= 0) return null
    val a = localToRoot(Offset.Zero)
    val b = localToRoot(Offset(size.width.toFloat(), size.height.toFloat()))
    if (!a.x.isFinite() || !a.y.isFinite() || !b.x.isFinite() || !b.y.isFinite()) return null
    return Rect(a, b)
}

/**
 * The glass of the mini player during a window. It is not held then, as every other glass is: it looks through to what goes by behind it, the
 * window and the list ([live]). [picture] is only for the black background, whose glass is made otherwise over a list than over a page: the one it
 * had, laid over the other while it clears.
 */
@Stable
class GlassHandover {
    var picture: ImageBitmap? by mutableStateOf(null)
        internal set
    internal var alpha: () -> Float = { 0f }
    internal var live: () -> Boolean = { false }
    /** What the glass draws itself with, kept here by the glass. */
    internal var source: GraphicsLayer? = null
}

val LocalGlassHandover = androidx.compose.runtime.staticCompositionLocalOf<GlassHandover?> { null }

/** The glass of the bars over the pages: taken again on each frame while something goes by under them. That of a [page] in its window keeps its picture. */
internal fun barGlass(window: PageWindow, page: Boolean): GlassHandover =
    GlassHandover().apply { live = { window.wantsHeaders && !(page && window.takesBar) && window.barSeen() } }

/** Whether a glass is, for now, over the list a window opens from, and not over the page whose colours are already set. */
val LocalGlassOverList = androidx.compose.runtime.staticCompositionLocalOf<() -> Boolean> { { false } }

/** The one transition of the pages that open from something on a list (see [WindowMath]). Its clocks are only ever read while drawing. */
@Stable
class PageWindow {
    var p by mutableFloatStateOf(0f)
        private set
    private var size by mutableFloatStateOf(0f)
    private var speed = 0f
    private var sizeSpeed = 0f

    /** A window is on its way, out or back: the page and the list are drawn through it. */
    var moving by mutableStateOf(false)
        private set
    private var returning by mutableStateOf(false)
    /** The background is still, or again, the list's; it becomes the page's under the window, once it covers everything. */
    var holdsBackground by mutableStateOf(false)
        private set
    /** The background goes from one's colours to the other's at once: it is under the window then. */
    var snapsBackground by mutableStateOf(false)
        private set
    /** What is under the window is the list, to the end of the page's stay: it is kept a moment after it has closed, and its colours with it. */
    fun overList(onTabs: Boolean): Boolean = trip?.under == null && (holdsBackground || (snapsBackground && onTabs))

    /** The page slides in and out. */
    val slides: Boolean get() = trip?.slides == true
    /**
     * The first frame of a window that shows its element itself (a card, or what has no single picture): it is still drawn in its place, and by the
     * window too, unseen. What went from one to the other in a single frame was in neither for that one, or for good: the card lost its ground, or
     * its covers.
     */
    internal var taking by mutableStateOf(false)
        private set
    /** What was touched keeps a light on it while its page is there ([WindowKind.Slide]), which goes out once it is back. */
    private var litKey: String? by mutableStateOf(null)
    private var litLeft by mutableFloatStateOf(0f)
    internal fun lit(k: String): Float = if (trip?.let { it.slides && it.key == k } == true) 1f else if (litKey == k) litLeft else 0f

    internal var tabsNow: () -> Boolean = { false }
    /** The player is over the pages: what opens from there keeps its own way. */
    internal var playerNow: () -> Boolean = { false }
    /** For a picture of the page under, as it is laid out (see [shoot]). */
    internal var shotLayer: GraphicsLayer? = null

    /** One more for each window that starts from rest, out or back: what it is made of is taken once for each. */
    internal var round by androidx.compose.runtime.mutableIntStateOf(0)
        private set

    /** The page has its colours: the mini player's glass is the one it has over a page. */
    var glassOnPage by mutableStateOf(false)
        private set
    /** The list is drawn once for the glass on the way back. */
    var listForGlass by mutableStateOf(false)
        private set

    /** The window there is, or the one the page in front was opened with. */
    internal var trip: WindowTrip? by mutableStateOf(null)
    private var press by mutableFloatStateOf(1f)
    /** The pages that may be in a window, by their trip. */
    internal val ends = androidx.compose.runtime.mutableStateMapOf<Int, WindowPageEnd>()
    internal val end: WindowPageEnd? get() = trip?.let { ends[it.id] }

    /** The element is no longer there: the window clears where it is. */
    private var gone by mutableFloatStateOf(0f)
    private var goes by mutableStateOf(false)
    private var goneFrom = 1f

    /** The finger that goes back has the page, or has just let it go. */
    private enum class Pull { None, Held, ToPlace, Leaves }
    private var pull by mutableStateOf(Pull.None)
    /** The page is under the finger, or on its way to its place after it: nothing has been left yet. */
    val pulled: Boolean get() = moving && (pull == Pull.Held || pull == Pull.ToPlace)
    private var grabX = 0f
    private var grabY = 0f
    private var fingerX by mutableFloatStateOf(0f)
    private var fingerY by mutableFloatStateOf(0f)
    private var flingX = 0f
    private var flingY = 0f
    /** How far from its own way the window was when it was let go, and what is left of it. */
    private var apartX by mutableFloatStateOf(0f)
    private var apartY by mutableFloatStateOf(0f)
    private var apart by mutableFloatStateOf(0f)
    private var apartWide = 0f
    private var apartTall = 0f
    private var apartCorner = 0f
    private var heldX = 0f
    private var heldY = 0f
    /** Where the window was let go of, how fast it went, and what is left of its way home (see [WindowMath.letGo]). */
    private var leftAt: Rect? = null
    private var leftFast = FloatArray(4)
    /** See [WindowMath.launch]. */
    private var leftLaunch = 0f
    private var drift by mutableFloatStateOf(0f)
    private var lastPulled: Rect? = null
    /** The page there was under this one is only its picture for now. */
    private var onShot by mutableStateOf(false)

    private var p0 = 1f
    private var alpha0 = 1f
    private var dark0 = 1f
    private var soft0 = 1f
    private var caption0 = 0f
    private var foot0 = 1f
    private var behind0 = 1f
    private var fan0 = 0f

    /** The page has drawn itself with its colours. */
    internal var pageDrawn by mutableStateOf(false)
    private var ready by mutableStateOf(false)
    private var reveal by mutableFloatStateOf(1f)

    internal var host: LayoutCoordinates? by mutableStateOf(null)
    /** Home and the library, which are laid out under every page. */
    internal var tabs: LayoutCoordinates? = null

    private fun inTabs(a: HeroAnchor): Boolean {
        val tabs = tabs ?: return false
        var at = a.coords?.takeIf { it.isAttached }
        while (at != null) {
            if (at === tabs) return true
            at = at.parentLayoutCoordinates
        }
        return false
    }
    internal var pageLayer: GraphicsLayer? = null
    internal var captionLayer: GraphicsLayer? = null
    /** A card without what is written on it. */
    internal var cardLayer: GraphicsLayer? = null
    /** The element itself, when there is no picture to show for it. */
    internal var elementLayer: GraphicsLayer? = null
    /** The folders on the screen, by the key of their trip. */
    internal val folders = HashMap<String, WindowFolder>()
    /** The bar of a page that is on the same screen as its folder. */
    internal var barLayer: GraphicsLayer? = null
    /** The bars over the pages: what is touched may be under them. */
    internal val headers = arrayOfNulls<GraphicsLayer>(2)
    internal var headerFoot = 0f
    /** The page that opens, or is open, is on the same screen as what it opened from. */
    val sameScreen: Boolean get() = trip?.start?.sameScreen == true
    /** The bar is the page's: it goes with it in the window. */
    val takesBar: Boolean get() = moving && ownBar
    val ownBar: Boolean get() = trip?.ownBar == true
    /** The bars are wanted over the window too. */
    val wantsHeaders: Boolean get() = moving && trip?.underHeader == true
    internal var listGround: () -> Color = { Color.Black }
    /** The background under the window, as it is on the screen; null on the black one. */
    internal var listMesh: () -> GraphicsLayer? = { null }
    /** The colours of what is on the screen now, for the background to keep while a window opens over it. */
    internal var coloursNow: () -> AlbumTheme? = { null }
    /** A page is about to slide in: nothing of it was under the finger to have it worked out ahead. */
    internal var slideBegins: (key: String) -> Unit = {}
    /** Whether the search is what is on the screen now. */
    internal var searchNow: () -> Boolean = { false }
    val overSearch: Boolean get() = trip?.overSearch == true
    /** What it opened from is the player: that one is what goes to the left under it, and is seen while it moves and no longer. */
    val overPlayer: Boolean get() = trip?.start?.overPlayer == true
    /** How much of the mini player there is while a window opens over the search, which has none. */
    fun playerShare(): Float = WindowMath.s(0.10f, 0.80f, p)
    /** The page has no colours of its own: it is taken as it is. */
    internal var takesAny by mutableStateOf(false)
    internal var group: GraphicsLayer? = null
    internal var ground: MeshPicture? = null
    /** Whether windows open at all: not when the phone asks for no animation. */
    var enabled = true
    /** Where the mini player's top is, in px. */
    internal var playerTop: Float = Float.MAX_VALUE
    internal var scope: CoroutineScope? = null
    internal var shadow: WindowShadow? = null

    val glass = GlassHandover().also {
        it.alpha = { WindowMath.oldGlass(p, returning) }
        it.live = { moving && behind?.isReleased == false }
    }
    /** The list as it is on the screen (stepped back), one picture. */
    internal var behind: GraphicsLayer? = null
    internal var amoled = false

    /** Whether [k] is what the window is, for now: it is out of sight in its list, its name stays. */
    fun stands(k: String): Boolean = moving && !goes && trip?.let { it.key == k && !it.slides } == true

    fun stands(k: String, a: HeroAnchor): Boolean = stands(k) && isFrom(a)

    fun isFrom(a: HeroAnchor): Boolean {
        val t = trip ?: return false
        return t.cover === a || t.anchor === a || (t.cover.coords?.isAttached != true && inTabs(a) == t.fromTabs)
    }

    /** What is drawn of it is all taken by the window, the cover with the rest. */
    internal val takesCard: Boolean get() = trip?.kind == WindowKind.Card
    internal val cardGoesHome: Boolean get() = returning && takesCard
    internal val showsElement: Boolean get() = trip?.let { it.picture == null } == true

    /** What a window was opened from is there again, made anew (its page had been let go of under the one that opened). */
    internal fun offer(k: String, a: HeroAnchor, card: Boolean) {
        val t = trip ?: return
        if (t.key != k) return
        if (t.anchor.coords?.isAttached == true && t.cover.coords?.isAttached == true) return
        // The same playlist is on Home, under the page it was opened from: the window goes back to where it came from.
        if (inTabs(a) != t.fromTabs) return
        if (t.kind == WindowKind.Card) {
            if (card) { if (t.anchor.coords?.isAttached != true) t.anchor = a } else if (t.cover.coords?.isAttached != true) t.cover = a
        } else if (!card && t.anchor.coords?.isAttached != true) {
            t.anchor = a
            t.cover = a
        }
    }

    /** The colours the background keeps while a window moves over it. */
    val under: AlbumTheme? get() = trip?.under
    /** The page in front slid in and has no colours of its own (the ranking of an artist, their releases): it stays on those of the page it came from. */
    val underPlain: AlbumTheme? get() = trip?.takeIf { it.slides && !it.start.coloured }?.under

    /** The page in front was opened in a window, and has no colours, or not yet. */
    val colourless: Boolean get() = trip?.let { !it.slides || it.start.coloured } == true && end?.theme == null

    /** Its colours are still being looked for: until then it is on those of what it opened from, and goes to its own in one change. */
    val waitsForColours: Boolean get() = colourless && end?.plain == false

    val usable: Boolean get() = !moving || (!returning && p >= WindowMath.USABLE) || returning

    /** The page is seen well enough to be scrolled, though it is still on its way. */
    internal val takesFinger: Boolean get() = !moving || returning || (ready && p >= WindowMath.SCROLLED)

    /** A page is on its way out, not back. */
    internal val opens: Boolean get() = moving && !returning

    /** The same, but for the very end of its way, where it no longer seems to move: what comes late may be put on the page from there on. */
    internal val arriving: Boolean get() = opens && p < WindowMath.ARRIVED

    internal fun begin(id: Int, key: String, cover: HeroAnchor, corner: Float, start: WindowStart, parent: Int = -1): Boolean {
        if (start.kind == WindowKind.Slide) return beginSlide(id, key, cover, start, parent)
        val anchor = if (start.kind == WindowKind.Card) start.card ?: return false else cover
        val rect = anchor.coords?.drawnRectInRoot() ?: return false
        val coverRect = cover.coords?.drawnRectInRoot() ?: return false
        val folder = if (start.kind == WindowKind.Folder) folders[key] ?: return false else null
        // Asked for from elsewhere, the folder may not be on the screen yet.
        if (folder != null && !onScreen(rect)) return false
        val under = coloursNow()
        val laid = anchor.coords?.size?.width?.toFloat() ?: rect.width
        val scale = (rect.width / laid).coerceIn(0.9f, 1f)
        // As they are at rest: the press is counted apart.
        val trip = WindowTrip(
            id, key, start, anchor, cover,
            from = rect.scaledFromCentre(1f / scale), coverFrom = coverRect.scaledAbout(rect.center, 1f / scale),
            corner = if (start.kind == WindowKind.Card) start.cardCornerPx else corner,
            under = under, overSearch = searchNow(),
        )
        trip.fromTabs = inTabs(anchor)
        trip.picture = start.picturePx?.let { size ->
            val kept = pictureKey(start)
            (AlbumArtCache.peek(kept, size, derive = true) ?: AlbumArtCache.peekSmaller(kept, size))?.asImageBitmap()
        }
        // Where the last page like it had its picture: this one's will be there, before it is there to say so.
        trip.landing = landed[start.kind] ?: firstLanding(start.kind)
        trip.hangs = trip.landing != null && canHang(trip)
        trip.underHeader = (if (folder != null) rect.top + folder.top else rect.top) < headerFoot
        trip.parent = parent
        headers.fill(null)
        this.trip = trip
        taking = start.kind == WindowKind.Card || start.kind == WindowKind.Banner || (folder == null && trip.picture == null)
        press = folder?.depth() ?: scale
        p = 0f; size = 0f; speed = 0f; sizeSpeed = 0f
        // Nothing of it to take first: it is on its way on the very next picture, where [open] finds it a picture later.
        if (!taking) at(HEAD_START_NS)
        gone = 0f; goes = false
        returning = false
        notPulled()
        pageDrawn = false; ready = false; reveal = 0f; takesAny = false
        p0 = 1f
        keepGlass()
        glassOnPage = false
        listForGlass = false
        holdsBackground = true
        snapsBackground = true
        round++
        moving = true
        return true
    }

    private fun beginSlide(id: Int, key: String, cover: HeroAnchor, start: WindowStart, parent: Int): Boolean {
        val screen = host?.takeIf { it.isAttached }?.size ?: return false
        if (screen.width <= 0 || (playerNow() && !start.overPlayer)) return false
        val all = Rect(0f, 0f, screen.width.toFloat(), screen.height.toFloat())
        slideBegins(key)
        val trip = WindowTrip(id, key, start, cover, cover, from = all, coverFrom = all, corner = 0f, under = coloursNow(), overSearch = searchNow())
        trip.fromTabs = tabsNow() && !trip.overSearch && !start.overPlayer
        trip.parent = parent
        headers.fill(null)
        this.trip = trip
        taking = false
        press = 1f
        p = 0f; size = 0f; speed = 0f; sizeSpeed = 0f
        gone = 0f; goes = false
        returning = false
        notPulled()
        pageDrawn = false; ready = false; reveal = 0f; takesAny = false
        p0 = 1f
        keepGlass()
        glassOnPage = false
        listForGlass = false
        holdsBackground = true
        snapsBackground = true
        round++
        moving = true
        return true
    }

    /** Takes the mini player's glass as it is, to be laid over the one it is about to be. */
    private fun keepGlass() {
        glass.picture = null
        if (!amoled) return
        val source = glass.source ?: return
        if (source.isReleased || source.size.width <= 1) return
        scope?.launch {
            glass.picture = runCatching { source.toImageBitmap() }.getOrNull()
        }
    }

    internal fun beginReturn() {
        val fromRest = !moving
        if (fromRest) {
            p = 1f; size = 1f; speed = 0f; sizeSpeed = 0f
            reveal = 1f
            press = 1f
        }
        p0 = if (fromRest) 1f else p
        alpha0 = pageAlphaOut()
        dark0 = if (p0 >= 1f) 1f else WindowMath.darkened(p) * reveal
        soft0 = if (p0 >= 1f) 1f else WindowMath.softened(p) * reveal
        val t = trip
        if (t != null) {
            caption0 = WindowMath.captionAlpha(t.kind, p, returning = false)
            foot0 = WindowMath.foot(t.kind, p, returning = false)
            fan0 = WindowMath.fanOut(p, folders[t.key]?.fan() ?: 0f)
            if (fromRest) { headers.fill(null); t.captioned = false; t.carded = false; t.shown = false }
            // The page is left as it is: it hangs on its picture only if the picture is where it was.
            if (fromRest) {
                val end = end
                val now = end?.pictureRect()
                val then = t.landing
                val still = now != null && (then == null || kotlin.math.abs(now.top - then.top) < now.width * 0.06f)
                if (still) t.landing = now
                t.hangs = still && canHang(t)
                t.inSight = still
                t.titleLanding = if (still) end?.titleRect() else null
                t.titleFont = end?.titleFont ?: 0f
                t.titleLine = end?.titleLine ?: 0f
            }
        }
        behind0 = WindowMath.behindScale(p, returning = false)
        if (fromRest) {
            size = 1f
            pageDrawn = false
            keepGlass()
            glassOnPage = false
            listForGlass = true
            round++
        } else {
            size = p
            sizeSpeed = speed
        }
        // Nothing to come back to yet, when the page it was opened from is being made again: see [close].
        goes = false
        goneFrom = p
        gone = 0f
        returning = true
        snapsBackground = true
        holdsBackground = true
        taking = false
        moving = true
    }

    private fun notPulled() {
        pull = Pull.None
        apartX = 0f; apartY = 0f; apart = 0f
        leftAt = null; lastPulled = null; drift = 0f
        onShot = false
    }

    /** What the page was opened from can be shown while the page is only pulled. */
    internal val holdable: Boolean get() = trip?.let { it.fromTabs || it.overSearch || it.shot != null || underIsThere(it) } == true

    /** While the window moves there are two pages, its own and the one it opened from: [page] is neither, only kept a moment longer by the navigation. */
    internal fun isFurtherBack(page: WindowPageEnd?): Boolean {
        val t = trip ?: return false
        return moving && page != null && furtherBack(page, own = ends[t.id], under = ends[t.parent])
    }

    /** The page this one opened from is composed: it draws itself under this one. */
    private fun underIsThere(t: WindowTrip): Boolean = t.fromTabs || t.overSearch || t.start.overPlayer || (t.parent in ends && making == null)

    /** The page under this one, while it is made again part by part (see [WindowPage]): it draws nothing yet. */
    internal var making: WindowPageEnd? by mutableStateOf(null)

    /** The finger takes hold of the page there ([beginReturn] has just been called). */
    internal fun hold(x: Float, y: Float) {
        if (!moving || !returning) return
        grabX = x; grabY = y
        fingerX = x; fingerY = y
        // Let go before it was drawn once, it has not moved: what the finger before had put apart is not its own.
        heldX = 0f; heldY = 0f
        apartWide = 0f; apartTall = 0f; apartCorner = 0f
        onShot = trip?.let { !it.fromTabs && !it.overSearch } == true
        trail.start(System.nanoTime(), x, y)
        if (pull == Pull.Held) return
        trip?.let {
            if (it.shot == null && !it.fromTabs && !it.overSearch && !it.start.overPlayer) scope?.launch {
                // Put away as the page came to rest, it is drawn again on the frame that follows.
                if ((behind?.takeIf { l -> !l.isReleased }?.size?.width ?: 0) <= 1) repeat(2) { withFrameNanos { } }
                shoot(it)
            }
        }
        pull = Pull.Held
        if (slides) {
            gliding = scope?.launch { glideOff() }
            return
        }
        scope?.launch {
            while (pull == Pull.Held) withFrameNanos { now -> if (pull == Pull.Held) { follow(now); followedAt = now } }
        }
    }

    /**
     * The page that slides sets off as soon as the finger pulls it, and glides out in one go: where the finger is, and whether it stops, is nothing to
     * it. The finger only hurries it (see [hurry]), or calls it back (see [toPlace]).
     */
    private suspend fun glideOff() {
        val mine = trip
        haste = 0f
        var last = System.nanoTime()
        while (trip === mine && returning && (pull == Pull.Held || pull == Pull.Leaves) && p > 0f) {
            withFrameNanos { now ->
                if (trip !== mine || !returning || (pull != Pull.Held && pull != Pull.Leaves)) return@withFrameNanos
                val dt = ((now - last) / 1e9f).coerceIn(0f, 0.032f)
                last = now
                val next = WindowMath.glided(p, speed, WindowMath.slideOutStiffness(haste), dt)
                p = if (next[0] < WindowMath.SLIDE_THRESHOLD) 0f else next[0]
                size = p
                speed = if (p == 0f) 0f else next[1]
            }
        }
    }

    private var gliding: kotlinx.coroutines.Job? = null
    /** The fastest the finger has gone towards the way out, in widths a second. */
    private var haste = 0f

    internal fun hurry(vx: Float) {
        val width = host?.takeIf { it.isAttached }?.size?.width?.toFloat() ?: return
        haste = maxOf(haste, vx / width)
    }

    private val trail = FingerTrail()
    /** The last frame the page was with the finger on. */
    private var followedAt = 0L

    private fun follow(now: Long) {
        trail.follow(now)
        // Never past where it was taken hold of, on the other side.
        val x = if (downwards) trail.x else if (toRight) trail.x.coerceAtLeast(grabX) else trail.x.coerceAtMost(grabX)
        val y = if (downwards) trail.y.coerceAtLeast(grabY) else trail.y
        if (x == fingerX && y == fingerY) return
        fingerX = x; fingerY = y
        val width = host?.takeIf { it.isAttached }?.size?.width?.toFloat() ?: return
        p = WindowMath.pulledP(WindowMath.pulled(width, fingerX - grabX, fingerY - grabY))
        size = p
    }

    private var toRight = true
    /** The finger took the page by its head, to pull it down: it goes to either side with it, and not back up. */
    internal var downwards = false
    /** A finger has the page. */
    internal val inHand: Boolean get() = pull == Pull.Held

    internal fun pullTo(x: Float, y: Float) {
        if (pull != Pull.Held) return
        if (x != grabX) toRight = x > grabX
        trail.add(System.nanoTime(), x, y)
    }

    /** The page that slides is left by a finger that went at [vx] px a second towards the way out: it goes as it was sent (see [slideOut]). */
    internal fun sent(vx: Float) {
        val width = host?.takeIf { it.isAttached }?.size?.width?.toFloat() ?: return
        sentAt = vx.coerceAtLeast(0f) / width
    }

    private var sentAt: Float? = null

    /** The finger lets go: the page [leaves], or goes back to its place. */
    internal fun letGo(leaves: Boolean, vx: Float, vy: Float) {
        val held = pull == Pull.Held
        if (held) {
            apartX = heldX; apartY = heldY; apart = 1f
            flingX = vx; flingY = vy
        }
        if (leaves && !slides) {
            val full = host?.takeIf { it.isAttached }?.size
            // On its way back to its place, it leaves from where it is.
            leftAt = if (held && full != null) WindowMath.held(full.width.toFloat(), full.height.toFloat(), grabX, grabY, fingerX, fingerY) else lastPulled
            leftFast = if (held && full != null) WindowMath.heldSpeed(full.width.toFloat(), full.height.toFloat(), grabX, grabY, fingerX, fingerY, vx, vy)
            else FloatArray(4)
            leftLaunch = WindowMath.launch(full?.width?.toFloat() ?: 0f, if (held) vx else 0f, if (held) vy else 0f)
            leftAt?.let { at -> trip?.let { leftFast = WindowMath.takenBy(leftFast, at, homeOf(it), leftLaunch) } }
            if (!held) apartCorner *= apart
            apart = 1f
            drift = 0f
            behind0 = behindScale()
            foot0 = foot(p)
            alpha0 = 1f; caption0 = 0f; fan0 = 0f; dark0 = 1f; soft0 = 1f
            p0 = p
            // It has been taken out of its place: it goes back whole, not hung on its picture.
            trip?.hangs = false
        }
        pull = if (leaves) Pull.Leaves else Pull.ToPlace
        if (leaves && !slides) leaving = scope?.launch { leave(if (held) followedAt else 0L) }
    }

    private var leaving: kotlinx.coroutines.Job? = null

    /**
     * The way home of a window a finger has let go of. It is on it from the very next frame, as if it had left on the last one it was in hand ([since]):
     * begun by [close], it stood still for as long as the navigation took to call it.
     */
    private suspend fun leave(since: Long) {
        val mine = trip
        val soft = WindowMath.LET_GO_STIFFNESS
        fun way(from: Float, speed: Float, damping: Float, least: Float) =
            androidx.compose.animation.core.TargetBasedAnimation(spring(damping, soft, least), Float.VectorConverter, from, 0f, speed)
        val apartWay = way(1f, -leftLaunch, 1f, WindowMath.THRESHOLD)
        val driftWay = way(0f, 1f, 1f, 0.0001f)
        val pWay = way(p, -leftLaunch * p, 1f, WindowMath.THRESHOLD)
        val sizeWay = way(size, -leftLaunch * size, WindowMath.SIZE_DAMPING, WindowMath.THRESHOLD)
        val whole = maxOf(maxOf(apartWay.durationNanos, driftWay.durationNanos), maxOf(pWay.durationNanos, sizeWay.durationNanos))
        var from = 0L
        var done = false
        while (!done && trip === mine && returning && pull == Pull.Leaves) withFrameNanos { now ->
            if (trip !== mine || !returning || pull != Pull.Leaves) return@withFrameNanos
            // Late by more than that, it does not make up for it: it would jump.
            if (from == 0L) from = if (now - since in 1..LATE_NANOS) since else now - ONE_NANOS
            val t = now - from
            apart = apartWay.getValueFromNanos(t)
            drift = driftWay.getValueFromNanos(t)
            p = pWay.getValueFromNanos(t).coerceAtLeast(0f)
            speed = pWay.getVelocityVectorFromNanos(t).value
            size = sizeWay.getValueFromNanos(t)
            sizeSpeed = sizeWay.getVelocityVectorFromNanos(t).value
            done = t >= whole
        }
    }

    /** Where a window goes back to: the element, a folder without what stands out above it. */
    private fun homeOf(t: WindowTrip): Rect =
        if (t.kind == WindowKind.Folder) t.from.let { Rect(it.left, it.top + (folders[t.key]?.top ?: 0f), it.right, it.bottom) } else t.from

    /**
     * [base]: where the window would be by itself. Under the finger it is where the finger has it. Let go, it goes straight home from there; or, called
     * back, it joins its own way.
     */
    private fun asPulled(base: Rect, corner: Float, full: Size, unit: Float): Rect {
        val from = leftAt
        val t = trip
        if (pull == Pull.Leaves && from != null && t != null) {
            // What gives a little past its end is the size alone, and only where nothing else does it (see WindowMath.rebound).
            val own = t.kind == WindowKind.Cover || t.kind == WindowKind.Round
            val sized = if (own && p0 > 0f) size / p0 else apart
            return WindowMath.letGo(homeOf(t), from, leftFast, apart, sized, drift)
        }
        return byHand(base, corner, full, unit).also { if (pull != Pull.None) lastPulled = it }
    }

    private fun byHand(base: Rect, corner: Float, full: Size, unit: Float): Rect {
        if (pull == Pull.Held) {
            val held = WindowMath.held(full.width, full.height, grabX, grabY, fingerX, fingerY)
            heldX = held.center.x - base.center.x
            heldY = held.center.y - base.center.y
            apartWide = held.width - base.width
            apartTall = held.height - base.height
            apartCorner = WindowMath.heldCorner(unit, WindowMath.pulled(full.width, fingerX - grabX, fingerY - grabY)) - corner
            return held
        }
        if (apart == 0f && apartX == 0f && apartY == 0f) return base
        val c = base.center + Offset(apartX, apartY)
        val w = (base.width + apartWide * apart) / 2f
        val h = (base.height + apartTall * apart) / 2f
        return Rect(c.x - w, c.y - h, c.x + w, c.y + h)
    }

    private fun cornerAsPulled(corner: Float): Float =
        (corner + apartCorner * if (pull == Pull.Held) 1f else apart).coerceAtLeast(0f)

    /** What the finger had put apart joins the window's own way, with the speed it was let go at. */
    private fun CoroutineScope.joins() {
        val mine = trip
        val still = spring(1f, WindowMath.BACK_STIFFNESS, 0.5f)
        if (pull == Pull.ToPlace) {
            // A whole page stops at its place: past it, what is under would show on the other side.
            flingX = WindowMath.noFurther(flingX, apartX)
            flingY = WindowMath.noFurther(flingY, apartY)
        }
        launch { animate(apartX, 0f, flingX, still) { v, _ -> if (trip === mine && pull != Pull.Leaves) apartX = v } }
        launch { animate(apartY, 0f, flingY, still) { v, _ -> if (trip === mine && pull != Pull.Leaves) apartY = v } }
        launch { animate(apart, 0f, 0f, spring(1f, WindowMath.BACK_STIFFNESS, WindowMath.THRESHOLD)) { v, _ -> if (trip === mine && pull != Pull.Leaves) apart = v } }
    }

    /** The finger came back: the page goes to its place. False when it is left after all, on the way. */
    private suspend fun toPlace(): Boolean {
        coroutineScope {
            val way = launch {
                if (slides) {
                    // Called back on its way out, it turns round without a jolt.
                    animate(p, 1f, speed, SlideSpring) { v, s -> p = v.coerceIn(0f, 1f); size = p; speed = s }
                    return@launch
                }
                joins()
                launch { animate(p, 1f, 0f, spring(1f, WindowMath.BACK_STIFFNESS, WindowMath.THRESHOLD)) { v, _ -> if (pull != Pull.Leaves) { p = v; size = v } } }
            }
            val watch = launch {
                snapshotFlow { pull }.first { it != Pull.ToPlace }
                way.cancel()
            }
            way.join()
            watch.cancel()
        }
        if (pull != Pull.ToPlace) return false
        notPulled()
        returning = false
        rest()
        return true
    }

    /** The first page since the start is the slowest to come: where its picture will be, until it says so itself. */
    private fun firstLanding(kind: WindowKind): Rect? {
        val hostW = host?.takeIf { it.isAttached }?.size?.width?.toFloat() ?: return null
        return when (kind) {
            WindowKind.Card -> {
                val unit = hostW / 1080f
                Rect(Offset(PAGE_COVER_X_U * unit, PAGE_COVER_Y_U * unit), Size(PAGE_COVER_U * unit, PAGE_COVER_U * unit))
            }
            WindowKind.Round -> Rect(Offset.Zero, Size(hostW, hostW * PhotoFoot.SHOWN))
            else -> null
        }
    }

    /** Where the pages of each kind last had their picture. */
    private val landed = HashMap<WindowKind, Rect>()

    private fun canHang(t: WindowTrip): Boolean = t.kind == WindowKind.Card || (t.kind == WindowKind.Round && t.picture != null)

    /** What the picture is kept in memory under: the cover chosen for the album before its own, as it is shown. */
    internal fun pictureKey(start: WindowStart): String? = chosenFor(start) ?: start.cacheKey ?: start.uri?.toString()

    internal fun chosenFor(start: WindowStart): String? =
        if (ChosenCovers.isChosen(start.uri)) start.uri.toString() else ChosenCovers.chosenFor(start.cacheKey, ChosenCovers.shown)

    /** Where the element is now; false when it is not on the screen any more, or hardly. */
    private fun readPlace(): Boolean {
        val t = trip ?: return false
        if (making != null) return false
        val rect = t.anchor.coords?.takeIf { it.isAttached }?.drawnRectInRoot() ?: return false
        if (!onScreen(rect) || (t.kind == WindowKind.Folder && folders[t.key] == null)) return false
        t.from = rect
        t.underHeader = rect.top + (folders[t.key]?.top ?: 0f) < headerFoot
        t.cover.coords?.drawnRectInRoot()?.let { t.coverFrom = it }
        return true
    }

    /** Cut by an edge of the screen, or under the mini player's glass, it is still there: what is left of it was enough to touch. */
    private fun onScreen(rect: Rect): Boolean {
        val screen = host?.takeIf { it.isAttached }?.size ?: return false
        val high = min(rect.bottom, screen.height.toFloat()) - max(rect.top, 0f)
        val wide = min(rect.right, screen.width.toFloat()) - max(rect.left, 0f)
        return high >= rect.height * STILL_SEEN && wide >= rect.width * STILL_SEEN
    }

    internal val kind: WindowKind get() = trip?.kind ?: WindowKind.Cover

    private fun pageAlphaOut() = WindowMath.pageAlpha(kind, p, returning = false) * reveal

    private fun pageAlpha(): Float =
        if (!returning) pageAlphaOut()
        else if (pulled) 1f
        else WindowMath.takenUp({ WindowMath.pageAlpha(kind, it, returning = true) }, alpha0, p, p0).coerceIn(0f, 1f)

    private fun captionAlpha(at: Float): Float =
        if (pulled) 0f
        else if (!returning || goes) WindowMath.captionAlpha(kind, at, returning = false)
        else WindowMath.takenUp({ WindowMath.captionAlpha(kind, it, returning = true) }, caption0, p, p0).coerceIn(0f, 1f)

    private fun foot(at: Float): Float =
        if (!returning || goes) WindowMath.foot(kind, at, returning = false)
        else WindowMath.takenUp({ WindowMath.foot(kind, it, returning = true) }, foot0, p, p0).coerceIn(0f, 1f)

    /** Covers stay seated during folder open/close (fan animation is reserved for dragging/reordering). */
    private fun fan(folder: WindowFolder): Float = 0f

    /** Read while drawing the list and its header. */
    internal fun behindScale(): Float = when {
        !moving -> 1f
        goes -> 1f - (1f - WindowMath.behindScale(goneFrom, returning = false)) * (1f - gone)
        returning -> WindowMath.takenUp({ WindowMath.behindScale(it, returning = true) }, behind0, p, p0).coerceAtMost(1f)
        else -> WindowMath.behindScale(p, returning = false)
    }

    /**
     * The page this one opens over will be let go of: what is seen of it is kept, for this one to be pulled off it. As it is laid out, without the
     * way it has gone: its layer is drawn with it.
     */
    private suspend fun shoot(t: WindowTrip) {
        val list = behind?.takeIf { !it.isReleased && it.size.width > 1 } ?: return
        val copy = shotLayer?.takeIf { !it.isReleased } ?: return
        copy.record(Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr, list.size) {
            withTransform({
                if (list.scaleX > 0f && list.scaleY > 0f) scale(1f / list.scaleX, 1f / list.scaleY, Offset(size.width / 2f, size.height / 2f))
                translate(-list.translationX, 0f)
            }) { drawLayer(list) }
        }
        val shot = runCatching { copy.toImageBitmap() }.getOrNull()
        if (trip === t && shot != null) t.shot = shot
    }

    private suspend fun slideIn(): Boolean {
        val mine = trip ?: return false
        val coloured = mine.start.coloured
        val known = { end?.let { it.theme != null || it.plain } == true }
        // The page's first screen is made before anything moves; its colours are not waited for as long.
        withTimeoutOrNull(SLIDE_WAIT_MS) { snapshotFlow { pageDrawn }.first { it } }
        if (coloured && !known()) withTimeoutOrNull(SLIDE_COLOURS_MS) { snapshotFlow(known).first { it } }
        // An album is first in no colours at all, for the few frames its cover is being read: it came in black and changed as it arrived.
        if (coloured && end?.theme === AlbumTheme.Neutral) withTimeoutOrNull(SLIDE_COVER_MS) { snapshotFlow { end?.theme }.first { it !== AlbumTheme.Neutral } }
        // Its first two pictures send its images to the screen's chip, 20 ms each: with colours known at once, they held up the start of its way.
        if (coloured && known()) repeat(2) { withFrameNanos { } }
        if (trip !== mine || returning) return false
        reveal = if (known()) 1f else 0f
        pageIsThere()
        coroutineScope {
            val late = if (!coloured || reveal > 0f) null else launch {
                snapshotFlow(known).first { it }
                animate(0f, 1f, animationSpec = tween(180, easing = LinearEasing)) { v, _ -> reveal = v }
            }
            val picture = if (mine.fromTabs || mine.overSearch || mine.start.overPlayer) null else launch {
                // Once it is all but still: the picture takes most of a frame.
                snapshotFlow { p >= 0.985f }.first { it }
                if (!returning) shoot(mine)
            }
            animateAtOnce(p, 1f, speed, SlideSpring, calm = 6) { v, s -> if (trip === mine && !returning) { p = v.coerceIn(0f, 1f); size = p; speed = s } }
            late?.cancel()
            picture?.join()
        }
        if (trip !== mine || returning) return false
        rest()
        return true
    }

    private suspend fun slideOut() {
        val mine = trip ?: return
        // The page under is made again as this one is left; its picture, if there is one, stands for it meanwhile.
        suspend fun under() {
            var tries = 0
            while (!underIsThere(mine) && tries++ < PLACE_FRAMES) withFrameNanos { }
        }
        // Sent off by the finger, it goes at once: waiting there, it stopped for a moment on every return.
        val sent = sentAt
        sentAt = null
        val off = gliding
        gliding = null
        if (pull == Pull.Leaves && off?.isActive == true || p == 0f) {
            // Already on its way since the finger pulled it: it ends as it began.
            off?.join()
            if (trip === mine) under()
            return
        }
        val goesOn = sent != null && (mine.shot != null || underIsThere(mine))
        if (sent != null) speed = min(speed, -min(sent, WindowMath.SLIDE_FASTEST))
        val way = if (sent == null) SlideSpring else spring(1f, WindowMath.slideOutStiffness(sent), WindowMath.SLIDE_THRESHOLD)
        if (!goesOn) {
            under()
            withFrameNanos { }
        }
        animate(p, 0f, speed, way) { v, s -> if (trip === mine && returning) { p = v.coerceIn(0f, 1f); size = p; speed = s } }
        if (goesOn && trip === mine) under()
    }

    /** False when it is no longer opening as it ends: called back, or another has begun, on that very frame. */
    internal suspend fun open(): Boolean {
        if (slides) return slideIn()
        val mine = trip
        // A folder's page is on the background there is: it has no colours to wait for.
        val folder = kind == WindowKind.Folder
        val there = { pageDrawn && (folder || end?.let { !it.waits && (it.theme != null || it.plain) } == true) }
        coroutineScope {
            if (mine != null && !mine.fromTabs && !mine.overSearch) launch {
                // Once it is all but still: taken as it set off, the picture held up the third frame of its way. Not before the light of the
                // touch is out either: it stayed in the picture, a pale square where what was touched had been.
                snapshotFlow { p >= 0.998f }.first { it }
                if (trip === mine && !returning) shoot(mine)
            }
            // It sets off at once, and goes on its way in one go as soon as its page is made. The page is made in one long frame: with the window
            // well on its way already, the way stopped there, and the picture grew alone until the page came over it.
            if (!setOff(mine, there)) return@coroutineScope
            if (!ready) launch {
                // An artist nobody has a picture of has no colours either: the page is taken as it is.
                if (withTimeoutOrNull(COLOURS_WAIT_MS) { snapshotFlow(there).first { it } } == null) {
                    takesAny = true
                    withTimeoutOrNull(PAGE_LOST_MS) { snapshotFlow { pageDrawn }.first { it } }
                }
                pageIsThere()
                animate(0f, 1f, animationSpec = tween(110, easing = LinearEasing)) { v, _ -> reveal = v }
            }
            animateAtOnce(p, 1f, speed, spring(WindowMath.OPEN_DAMPING, WindowMath.OPEN_STIFFNESS, WindowMath.THRESHOLD), calm = 6, even = WindowMath.goesSooner(kind)) { v, s ->
                if (trip === mine && !returning) { p = v; size = v; speed = s }
            }
        }
        if (trip !== mine || returning) return false
        rest()
        return true
    }

    /** The first pictures of an opening, until its page is [there]: false when it was called off meanwhile. */
    private suspend fun setOff(mine: WindowTrip?, there: () -> Boolean): Boolean {
        var gone = if (taking) 0L else HEAD_START_NS
        var first = Long.MIN_VALUE
        var last = 0L
        var goes = false
        while (!goes) withFrameNanos { now ->
            goes = trip !== mine || returning
            if (goes) return@withFrameNanos
            // What was touched has been taken on the picture before.
            taking = false
            if (first == Long.MIN_VALUE) { first = now; last = now - HEAD_START_NS }
            // After a long picture it goes on from where it was: made up for at once, that was a leap in the slowest part of the way.
            pace.seen(now - last)
            gone += (now - last).coerceAtMost(if (WindowMath.goesSooner(kind)) pace.picture else STEP_NS)
            last = now
            at(gone)
            val made = there()
            if (made && p <= WindowMath.PAGE_AT_ONCE) { pageIsThere(); reveal = 1f }
            goes = made || now - first >= PAGE_WAIT_NS
        }
        return trip === mine && !returning
    }

    private fun at(gone: Long) = WindowMath.waits(gone, kind).let { p = it[0]; size = it[0]; speed = it[1] }

    private fun pageIsThere() {
        ready = true
        glassOnPage = !sameScreen
    }

    /** The page is in its place: it is drawn there, and the background takes its colours, on this same frame. */
    internal fun rest() {
        p = 1f; size = 1f; speed = 0f
        moving = false
        glassOnPage = false
        holdsBackground = false
        listForGlass = true
    }

    internal suspend fun settled() {
        // The glass has taken the page again by itself.
        repeat(3) { withFrameNanos { } }
        glassHasList()
        glass.picture = null
        kotlinx.coroutines.delay(300)
        if (!moving) letBackgroundFade()
    }

    /** False when the page, only pulled, is back in its place. */
    internal suspend fun close(): Boolean {
        // The list is put back under the window, and drawn for the glass, before the window starts.
        withFrameNanos { }
        if (listForGlass) {
            withFrameNanos { }
            listForGlass = false
        }
        while (pulled) {
            if (pull == Pull.Held) snapshotFlow { pull }.first { it != Pull.Held }
            if (pull == Pull.ToPlace && toPlace()) return false
        }
        if (slides) {
            slideOut()
            return true
        }
        // Let go by the finger, it does not wait: it goes to where the element was, and to where it is as soon as that is known.
        val thrown = pull == Pull.Leaves
        // Cut short by the return of the page under it, this one is only called off a frame later: what it still writes is not for the other,
        // which began where this one was ending, on a page not there yet.
        val mine = trip
        if (!thrown) findPlace()
        if (trip !== mine) return true
        if (thrown && !goes) {
            // It is already on its way (see [leave]).
            if (findPlace()) repeat(2) { withFrameNanos { } } else leaving?.cancel()
            if (trip === mine) onShot = false
            leaving?.join()
        } else if (!goes) {
            coroutineScope {
                launch {
                    animateAtOnce(p, 0f, speed, spring(WindowMath.BACK_DAMPING, WindowMath.BACK_STIFFNESS, WindowMath.THRESHOLD), calm = 2) { v, s ->
                        // The place never goes past its end: the size alone does.
                        if (returning && trip === mine) { p = v.coerceAtLeast(0f); speed = s }
                    }
                }
                launch {
                    animateAtOnce(size, 0f, sizeSpeed, spring(WindowMath.SIZE_DAMPING, WindowMath.SIZE_STIFFNESS, WindowMath.THRESHOLD), calm = 2) { v, s ->
                        if (returning && trip === mine) { size = v; sizeSpeed = s }
                    }
                }
            }
        }
        if (goes && trip === mine) {
            animate(0f, 1f, animationSpec = tween(WindowMath.GONE_MS, easing = LinearEasing)) { v, _ ->
                if (trip === mine) {
                    gone = v
                    p = goneFrom * (1f - v)
                }
            }
        }
        return true
    }

    /** The page it was opened from may be on its way: made again, it says where the element is. False when there is none: the window clears. */
    private suspend fun findPlace(): Boolean {
        val mine = trip
        var tries = 0
        while (trip === mine && !readPlace() && tries++ < PLACE_FRAMES) withFrameNanos { }
        if (trip !== mine) return false
        if (readPlace()) return true
        goneFrom = p
        goes = true
        return false
    }

    internal fun letBackgroundFade() { snapsBackground = false }

    /** What is in place of the window has been drawn for the glass on the frame that ended it, and is again as ever from now on. */
    internal fun glassHasList() { if (!moving) listForGlass = false }

    /** The element is back in its place. */
    internal fun end() {
        trip?.takeIf { it.slides }?.let { left ->
            litKey = left.key
            litLeft = 1f
            scope?.launch {
                animate(1f, 0f, animationSpec = tween(LIT_OUT_MS, easing = LinearEasing)) { v, _ -> if (litKey == left.key) litLeft = v }
                if (litKey == left.key) litKey = null
            }
        }
        taking = false
        moving = false
        p = 0f; size = 0f; speed = 0f; sizeSpeed = 0f
        notPulled()
        trip = null
        // On this very frame, for the glass that no longer looks at the window (see [glassHasList]).
        listForGlass = true
        glassOnPage = false
        holdsBackground = false
    }

    private val clip = Path()
    private val coverClip = Path()
    private var footColour = Color.Unspecified
    private var footBrush: androidx.compose.ui.graphics.Brush? = null

    /** [full]: the screen, which the drawing may be only a part of (the mini player's glass, that this goes by behind). */
    internal fun DrawScope.drawWindow(shadow: WindowShadow, full: Size) {
        val trip = trip
        if (!moving || trip == null) return
        if (trip.slides) {
            slide(trip, full)
            return
        }
        if (taking) {
            // See [taking]: made ready, and all but unseen.
            // Pointed at even if what they hold is drawn after this is, on this frame.
            fun ready(layer: GraphicsLayer?) { layer?.takeIf { !it.isReleased }?.let { it.alpha = 0.004f; drawLayer(it) } }
            if (takesCard) ready(cardLayer) else {
                if (showsElement) ready(elementLayer)
                ready(captionLayer)
            }
            return
        }
        val p = p
        val unit = full.width / 1080f
        val stay = 1f - gone
        // Read again as it goes: a list that is scrolled under the window takes the place it comes back to with it.
        if (returning && !goes) {
            trip.anchor.coords?.takeIf { it.isAttached }?.drawnRectInRoot()?.let { trip.from = it }
            trip.cover.coords?.takeIf { it.isAttached }?.drawnRectInRoot()?.let { trip.coverFrom = it }
            trip.titleFrom = trip.start.title?.coords?.takeIf { it.isAttached }?.drawnRectInRoot()
        }
        // The page may still be putting its header in its place.
        if (!returning && (trip.kind == WindowKind.Card || trip.kind == WindowKind.Round)) {
            WindowMath.landsAt(trip.kind, end?.pictureRect(), trip.landing, whole = pageDrawn)?.let { trip.landing = it; landed[trip.kind] = it }
            trip.hangs = trip.landing != null && canHang(trip)
        }
        val at = if (goes) goneFrom else p
        if (onShot) trip.shot?.let { shot ->
            val back = behindScale()
            withTransform({ scale(back, back, Offset(full.width / 2f, full.height / 2f)) }) { drawImage(shot) }
        }
        val dim = if (goes) WindowMath.dim(goneFrom) * stay else WindowMath.dim(p)
        if (dim > 0.002f) drawRect(Color.Black, Offset.Zero, full, alpha = dim)

        val pressedNow = when {
            !returning -> press
            p0 >= 1f -> 1f
            // Called back before it had moved at all: nothing over nothing, and none of the window was drawn.
            p0 <= 0f -> press
            else -> 1f - (1f - press) * (p / p0).coerceIn(0f, 1f)
        }
        val shown = if (!ready) 0f else if (goes) WindowMath.pageAlpha(trip.kind, goneFrom, returning = false) * reveal else pageAlpha()
        val gone = if (goes) 1f - (1f - WindowMath.GONE_SCALE) * gone else 1f
        if (trip.kind == WindowKind.Folder) {
            folder(trip, full, shown, at, stay, unit, gone * (pressedNow + (1f - pressedNow) * at))
            return
        }
        if (trip.kind == WindowKind.Cover) {
            val base = trip.from.scaledFromCentre(pressedNow)
            val wide = if (goes) at else this@PageWindow.size
            val corner = WindowMath.corner(trip.corner * pressedNow, unit, at)
            val frame = asPulled(WindowMath.frame(base, full.width, full.height, at, wide, foot(at) + (wide - at)), corner, full, unit).scaledFromCentre(gone)
            window(shadow, frame, cornerAsPulled(corner), at, stay, unit) { whole(trip, frame, shown, at, stay) }
            barsOver(trip, full, at, 1f, frame.center)
            return
        }
        // The rest is drawn as it is laid, then the press and the rebound take it all together: nothing in it is stretched.
        val corner = WindowMath.corner(trip.corner, unit, at)
        val own = if (trip.kind == WindowKind.Card) WindowMath.cardFrame(trip.from, full.width, full.height, at, foot(at))
        else WindowMath.frame(trip.from, full.width, full.height, at, tall = if (trip.kind == WindowKind.Banner) foot(at) else at)
        val frame = asPulled(own, corner, full, unit).let { if (trip.kind == WindowKind.Card) closedOn(trip, it, at) else it }
        val all = gone * (pressedNow + (1f - pressedNow) * at) *
            if (goes) 1f else WindowMath.rebound(trip.kind, trip.from.width, full.width, at, this@PageWindow.size)
        withTransform({ scale(all, all, frame.center) }) {
            // As it closes on a card it takes its corners too: rounder than a row's, they cut its cover.
            val round = cornerAsPulled(corner).let { if (trip.kind == WindowKind.Card) it + (trip.corner * frame.width / trip.from.width - it) * closing() else it }
            window(shadow, frame, round, at, stay, unit) {
                when {
                    trip.kind == WindowKind.Card && goesHome(trip, full) -> homeward(trip, frame, full, shown, at, stay)
                    trip.kind == WindowKind.Card && (!trip.hangs || pulled) -> carried(trip, frame, full, shown, at, stay)
                    !trip.hangs || pulled -> whole(trip, frame, shown, at, stay)
                    trip.kind == WindowKind.Card -> card(trip, frame, full, shown, at, stay)
                    else -> round(trip, full, shown, at, stay)
                }
            }
            barsOver(trip, full, at, all, frame.center)
        }
    }

    /** The colours a page that slides in brings: they come in where they are, over the whole screen, and do not slide with it. */
    internal fun DrawScope.slideGround() {
        if (!moving || !slideTinted) return
        val g = ground ?: return
        g.alpha = p.coerceIn(0f, 1f) * reveal
        if (g.alpha > 0f) g.run { drawFull() }
    }

    /** The page that slides has other colours than what it opens from. */
    internal val slideTinted: Boolean get() = trip?.let { it.slides && it.start.coloured } == true && end?.theme != null

    /** How far what is under a page that slides has gone. */
    internal fun slidUnder(): Float {
        val width = host?.takeIf { it.isAttached }?.size?.width?.toFloat() ?: return 0f
        return WindowMath.slideUnderX(width, p.coerceIn(0f, 1f))
    }

    /** Where what is under a page that slides stops being seen, from its own left side: it is not drawn, nor touched, past that. */
    internal fun slidUnderSeen(width: Float): Float {
        val q = p.coerceIn(0f, 1f)
        return WindowMath.slideX(width, q) + WindowMath.slideCorner(width / 1080f, q) - WindowMath.slideUnderX(width, q)
    }

    private val slideShade = arrayOf(
        0f to Color.Transparent, 0.45f to Color.Black.copy(alpha = 0.055f), 0.75f to Color.Black.copy(alpha = 0.15f), 1f to Color.Black.copy(alpha = 0.30f),
    )
    private var slideBrush: androidx.compose.ui.graphics.Brush? = null
    private var slideBrushWidth = 0f

    /**
     * The page over the one it opens from, which has drawn itself on its way to the left (see [behindWindow]). What both lie on stays where it is:
     * under the page it is drawn again, still, and covers what is left of the other one.
     */
    private fun DrawScope.slide(trip: WindowTrip, full: Size) {
        val q = p.coerceIn(0f, 1f)
        val unit = full.width / 1080f
        val x = WindowMath.slideX(full.width, q)
        val shot = trip.shot
        if (shot != null && returning && !underIsThere(trip)) translate(WindowMath.slideUnderX(full.width, q), 0f) { drawImage(shot) }
        if (x >= full.width) return
        val corner = WindowMath.slideCorner(unit, q)
        val dim = WindowMath.slideDim(q)
        val left = min(full.width, x + corner)
        if (dim > 0.002f && left > 0f) drawRect(Color.Black, Offset.Zero, Size(left, full.height), alpha = dim)
        val shade = WindowMath.slideShadow(q)
        if (shade > 0.004f) {
            val wide = SLIDE_SHADE_U * unit
            if (slideBrush == null || slideBrushWidth != wide) {
                slideBrushWidth = wide
                slideBrush = androidx.compose.ui.graphics.Brush.horizontalGradient(*slideShade, startX = 0f, endX = wide)
            }
            translate(x - wide, 0f) { drawRect(slideBrush!!, Offset.Zero, Size(wide, full.height), alpha = shade) }
            if (corner > 0f) drawRect(Color.Black, Offset(x, 0f), Size(corner, full.height), alpha = 0.30f * shade)
        }
        clip.rewind()
        // Its right side is out of the screen: the same corner all round is cut out by the graphics chip itself.
        clip.addRoundRect(RoundRect(Rect(x, 0f, full.width + corner * 2f + 1f, full.height), CornerRadius(corner)))
        clipPath(clip) {
            underList(1f)
            slideGround()
            val page = pageLayer
            // Going back, it may be drawn after this is, on the first frame: it is there all the same, being only pointed at.
            if (page != null && (returning || (pageDrawn && page.size.width > 1))) {
                page.alpha = 1f
                translate(x, 0f) {
                    drawLayer(page)
                    if (trip.ownBar && !onGlass) barLayer?.takeIf { !it.isReleased }?.let { drawLayer(it) }
                }
            }
        }
    }

    /** How far the window has closed on its card, taken up from none of it when Back is pressed during the opening. */
    private fun closing(): Float =
        if (!returning || goes || pulled) 0f else WindowMath.takenUp({ WindowMath.closes(it) }, 0f, p, p0).coerceIn(0f, 1f)

    private fun closedOn(trip: WindowTrip, frame: Rect, at: Float): Rect {
        val closed = closing()
        if (closed <= 0f) return frame
        val landing = trip.landing
        // Let go of by a finger too: it was left out, and an empty panel four times as tall as the card shrank under it to its end.
        if (!trip.hangs || landing == null) return WindowMath.closedOn(frame, trip.from, closed)
        val foot = WindowMath.cardFoot(trip.from, trip.coverFrom, WindowMath.cardCover(trip.coverFrom, landing, at))
        return Rect(frame.left, frame.top, frame.right, frame.bottom + (foot - frame.bottom) * closed)
    }

    private val folderClip = Path()
    private val folderShadow = FolderShadow()

    /** The folder itself opens: its shape is the window's, and only its page comes in over it. Its covers may stand out above. */
    private fun DrawScope.folder(trip: WindowTrip, full: Size, shown: Float, at: Float, stay: Float, unit: Float, pressed: Float) {
        val folder = folders[trip.key]
        val from = trip.from.let { Rect(it.left, it.top + (folder?.top ?: 0f), it.right, it.bottom) }
        val own = WindowMath.corner(folder?.corner ?: 0f, unit, at)
        val frame = asPulled(WindowMath.folderFrame(from, full.width, full.height, at, foot(at)), own, full, unit)
        val k = frame.width / from.width
        val step = (folder?.step ?: 0f) * k * WindowMath.step(at)
        val all = pressed * if (goes) 1f else WindowMath.rebound(trip.kind, trip.from.width, full.width, at, this@PageWindow.size)
        withTransform({ scale(all, all, frame.center) }) {
            val foot = playerTop - WindowMath.CLEAR_ABOVE_PLAYER_U * unit
            val strength = WindowMath.shadow(at) * stay
            val corner = cornerAsPulled(own)
            val left = if (folder == null) 0f else WindowMath.step(at)
            if (left < 1f) shadow?.run { draw(frame, corner, strength * (1f - left), unit, foot) }
            if (folder != null && left > 0f) folderShadow.run { draw(folder, from.width, frame, strength * left, foot) }
            // Without its step it is a plain card, which the graphics chip cuts out by itself. The silhouette is worked out by the processor and sent
            // over at every frame: it is cut out once, and all that is in it is drawn there.
            folderClip.rewind()
            if (step <= 1.5f) folderClip.addRoundRect(RoundRect(frame, CornerRadius(corner * WindowMath.ROUND_AS_FOLDER)))
            else folderClip.folder(frame, frame.top, step, tabLeft = false, corner = corner)
            val place: androidx.compose.ui.graphics.drawscope.DrawTransform.() -> Unit = {
                translate(frame.left, frame.top - (folder?.top ?: 0f) * k)
                scale(k, k, Offset.Zero)
            }
            val shut = folder?.takeIf { shown < 1f && !goes }
            val fan = if (shut != null) fan(shut) else 0f
            // The covers stand out of it: they are under it whole, and in it again, so that nothing shows along its edge.
            if (shut != null) {
                withAlpha(1f - shown, Rect(frame.left - 40f * k, frame.top - 80f * k, frame.right + 40f * k, frame.top + shut.height * k)) {
                    withTransform(place) { shut.run { covers(fan) } }
                }
            }
            clipPath(folderClip) {
                // As one picture, cut out once: only needs an offscreen saveLayer when both shut and whole blend together.
                val canvas = drawContext.canvas
                val whole = group
                val drawsWhole = shown > 0f && whole != null && whole.size.width > 0
                val needsSave = shut != null && drawsWhole
                if (needsSave) {
                    veil.alpha = 1f
                    canvas.saveLayer(frame, veil)
                }
                if (shut != null) {
                    underList(1f)
                    withTransform(place) { shut.run { inside(fan, frame.height / k + shut.top, captionAlpha(at)) } }
                }
                if (drawsWhole) {
                    pageLayer?.alpha = 1f
                    whole!!.alpha = shown * stay
                    val s = frame.width / whole.size.width
                    withTransform({
                        translate(frame.left, frame.top)
                        scale(s, s, Offset.Zero)
                    }) { drawLayer(whole) }
                }
                if (needsSave) canvas.restore()
            }
            // Where its covers stand out of it too.
            if (shut != null && trip.underHeader) {
                folderClip.addRect(Rect(frame.left - 40f * k, frame.top - 80f * k, frame.right + 40f * k, frame.top + shut.step * k + corner), Path.Direction.Clockwise)
            }
            barsOver(trip, full, at, all, frame.center, folderClip)
        }
    }

    /** What is drawn at [alpha], as one picture; [room] is where it is. */
    private inline fun DrawScope.withAlpha(alpha: Float, room: Rect, what: DrawScope.() -> Unit) {
        if (alpha <= 0f) return
        if (alpha >= 1f) { what(); return }
        val canvas = drawContext.canvas
        veil.alpha = alpha
        canvas.saveLayer(room, veil)
        what()
        canvas.restore()
    }

    private val veil = androidx.compose.ui.graphics.Paint()

    /**
     * What was touched was partly under the search bar: it leaves from under it, and comes back under it. The bar, drawn again over the window
     * alone, clears while the window goes by. [all] is what the drawing is scaled by already, about [centre].
     */
    private fun DrawScope.barsOver(trip: WindowTrip, full: Size, at: Float, all: Float, centre: Offset, room: Path = clip) {
        if (!trip.underHeader || goes || onGlass) return
        val left = WindowMath.header(at)
        if (left <= 0.004f) return
        val back = behindScale()
        clipPath(room) {
            withTransform({
                scale(1f / all, 1f / all, centre)
                scale(back, back, Offset(full.width / 2f, full.height / 2f))
            }) {
                withAlpha(left, Rect(0f, 0f, full.width, headerFoot * 1.4f)) {
                    for (bar in headers) if (bar != null && !bar.isReleased && bar.size.width > 0) drawLayer(bar)
                }
            }
        }
    }

    internal fun barSeen(): Boolean = !goes && WindowMath.header(p) > 0.004f

    /** The window is being drawn for the mini player's glass, or a bar's, which nothing of the bars is under. */
    internal var onGlass = false

    private inline fun DrawScope.window(
        shadow: WindowShadow, frame: Rect, corner: Float, at: Float, stay: Float, unit: Float, inside: DrawScope.() -> Unit,
    ) {
        shadow.run {
            draw(frame, corner, WindowMath.shadow(at) * stay, unit, playerTop - WindowMath.CLEAR_ABOVE_PLAYER_U * unit)
        }
        clip.rewind()
        clip.addRoundRect(RoundRect(frame, CornerRadius(corner)))
        clipPath(clip) { inside() }
    }

    /** Whether the cover in the window goes down to the page's colours by itself, what is written on the page over it. */
    private fun glows(trip: WindowTrip): Boolean =
        (trip.kind == WindowKind.Cover || trip.kind == WindowKind.Banner) && ready && ground != null && (group?.size?.width ?: 0) > 0 && !pulled && trip.glow != null

    /** How much the window has of the page's colours, over the cover's. */
    private fun dark(at: Float): Float =
        if (!returning || goes) WindowMath.darkened(at) * reveal
        else WindowMath.takenUp({ WindowMath.darkBack(it) }, dark0, p, p0).coerceIn(0f, 1f)

    /** And of the cover's colours, over the cover. */
    private fun soft(at: Float): Float =
        if (!returning || goes) WindowMath.softened(at) * reveal
        else WindowMath.takenUp({ WindowMath.softBack(it) }, soft0, p, p0).coerceIn(0f, 1f)

    private fun DrawScope.glowing(trip: WindowTrip, frame: Rect, shown: Float, at: Float, stay: Float) {
        val ground = ground ?: return
        val glow = trip.glow ?: return
        val dark = dark(at)
        // The page's own size, and not what is drawn on: the mini player's glass has this drawn too, and is but a strip of the screen.
        val page = group?.size?.takeIf { it.width > 0 } ?: return
        val k = frame.width / page.width
        if (dark < 1f) {
            val soft = soft(at)
            if (soft > 0f) drawImage(
                glow,
                dstOffset = IntOffset(kotlin.math.floor(frame.left).toInt(), kotlin.math.floor(frame.top).toInt()),
                dstSize = IntSize(kotlin.math.ceil(frame.width).toInt() + 1, kotlin.math.ceil(frame.height).toInt() + 1),
                alpha = soft * stay, filterQuality = FilterQuality.Low,
            )
        }
        withTransform({
            translate(frame.left, frame.top)
            scale(k, k, Offset.Zero)
        }) {
            if (dark * stay >= 1f) drawRect(ground.colour, Offset.Zero, Size(page.width.toFloat(), page.height.toFloat()))
            ground.alpha = dark * stay
            ground.run { drawFull() }
            pageLayer?.takeIf { shown > 0f && it.size.width > 0 }?.let { it.alpha = shown * stay; drawLayer(it) }
        }
    }

    /** The element fills the window, and the page, whole and as wide as the window, comes in over it. */
    private fun DrawScope.whole(trip: WindowTrip, frame: Rect, shown: Float, at: Float, stay: Float) {
        if (shown < 1f || (glows(trip) && soft(at) < 1f)) {
            val image = trip.picture
            if (image != null) {
                val part = WindowMath.crop(image.width, image.height, frame.width, frame.height)
                drawImage(
                    image,
                    srcOffset = IntOffset(part[0], part[1]), srcSize = IntSize(part[2], part[3]),
                    dstOffset = IntOffset(kotlin.math.floor(frame.left).toInt(), kotlin.math.floor(frame.top).toInt()),
                    dstSize = IntSize(kotlin.math.ceil(frame.width).toInt() + 1, kotlin.math.ceil(frame.height).toInt() + 1),
                    alpha = stay,
                    filterQuality = FilterQuality.Low,
                )
            } else {
                // No cover: what its place shows, which lets the list's colour through once it is there again.
                drawRect(listGround(), frame.topLeft, frame.size, alpha = stay * WindowMath.s(0f, 0.12f, at))
                if (trip.shown) filling(elementLayer, frame, stay)
            }
        }
        val whole = group
        if (glows(trip)) glowing(trip, frame, shown, at, stay)
        else if (shown > 0f && whole != null && whole.size.width > 0) {
            ground?.solid()
            pageLayer?.alpha = 1f
            whole.alpha = shown * stay
            val k = frame.width / whole.size.width
            withTransform({
                translate(frame.left, frame.top)
                scale(k, k, Offset.Zero)
            }) { drawLayer(whole) }
        }
        val mark = captionLayer.takeIf { trip.captioned }
        val marked = captionAlpha(at) * stay
        if (trip.kind == WindowKind.Banner && marked > 0.01f) {
            // The card's lit edge, round the window as it is.
            drawPath(
                clip,
                androidx.compose.ui.graphics.Brush.linearGradient(
                    0f to Color.White.copy(alpha = 0.46f), 0.32f to Color.White.copy(alpha = 0.14f),
                    0.60f to Color.White.copy(alpha = 0.05f), 1f to Color.White.copy(alpha = 0.24f),
                    start = frame.topLeft, end = frame.bottomRight,
                ),
                alpha = marked,
                style = androidx.compose.ui.graphics.drawscope.Stroke(4f * frame.width / trip.from.width),
            )
        }
        if (mark != null && marked > 0f && mark.size.width > 0) {
            mark.alpha = marked
            val k = frame.width / mark.size.width
            withTransform({
                translate(frame.left, frame.bottom - mark.size.height * k)
                scale(k, k, Offset.Zero)
            }) { drawLayer(mark) }
        }
    }

    /** What a card is made of, but for its cover and its words, over the background of the list. */
    private fun DrawScope.cardGround(trip: WindowTrip, frame: Rect, full: Size, at: Float, turned: Float, stay: Float) {
        underList(stay)
        val card = cardLayer.takeIf { trip.carded } ?: return
        if (card.size.width <= 0) return
        // The card's glass, which a window that grows cannot keep: it goes soon, its light a little later.
        val glass = 1f - if (returning) WindowMath.s(0.10f, 0.42f, at) else WindowMath.s(0f, 0.16f, at)
        // A row is touched with a light on it, which the window takes with it.
        val touched = if (!returning && trip.isRow(full)) LIST_ROW_PRESS_ALPHA else 0f
        val light = (touched + (CARD_LIGHT - touched) * (1f - glass)) * (1f - turned)
        if (light > 0.002f) drawRect(Color.White, frame.topLeft, frame.size, alpha = light * stay)
        if (glass > 0f) {
            card.alpha = glass * stay
            withTransform({
                translate(frame.left, frame.top)
                scale(frame.width / card.size.width, frame.height / card.size.height, Offset.Zero)
            }) { drawLayer(card) }
        }
    }

    /**
     * A card whose page has been taken out of its place by the finger, or was scrolled. The page clears as one picture, its ground with it, while
     * its cover goes from where it is in it to where it is in the card, whole all the way: page and card each half there, the cover all but went
     * out in the middle of the way and came back.
     */
    private fun DrawScope.carried(trip: WindowTrip, frame: Rect, full: Size, shown: Float, at: Float, stay: Float) {
        val landing = trip.landing?.takeIf { trip.inSight }
        val whole = group?.takeIf { it.size.width > 0 }
        val k = frame.width / full.width
        val inCard = WindowMath.within(frame, trip.from, trip.coverFrom)
        val closed = closing()
        val cover = if (landing == null) inCard
        else WindowMath.between(WindowMath.within(frame, Rect(Offset.Zero, full), landing), inCard, closed)
        val picture: DrawScope.() -> Unit = {
            coverClip.rewind()
            val round = COVER_CORNER_U * full.width / 1080f
            coverClip.addRoundRect(RoundRect(cover, CornerRadius(round * (k + (1f - k) * if (landing == null) 1f else closed))))
            clipPath(coverClip) {
                val image = trip.picture
                if (image != null) picture(image, WindowMath.wholePicture(cover, image.width, image.height), stay)
                else if (trip.shown) filling(elementLayer, cover, stay)
            }
        }
        if (shown < 1f) {
            cardGround(trip, frame, full, at, shown, stay)
            // Its page scrolled, the cover is not in it: it is under it, and there as it clears.
            if (landing == null) picture()
        }
        if (shown > 0f && whole != null) withAlpha(shown * stay, frame) {
            ground?.solid()
            pageLayer?.alpha = 1f
            whole.alpha = 1f
            // It goes with its cover, which stays over the one drawn here.
            val on = if (landing == null) k else cover.width / landing.width
            val x = if (landing == null) frame.left else cover.left - landing.left * on
            val y = if (landing == null) frame.top else cover.top - landing.top * on
            // What the page has from [from] on, [wide] of it, drawn out from [left] to [right], turned over if [right] is before [left].
            val drawnOut = { from: Float, wide: Float, left: Float, right: Float ->
                val out = (right - left) / wide
                withTransform({
                    clipRect(min(left, right), frame.top, max(left, right), frame.bottom)
                    translate(left - from * out, y)
                    scale(out, on, Offset.Zero)
                }) { drawLayer(whole) }
            }
            val margin = PAGE_MARGIN_U * full.width / 1080f
            // At its cover's scale it is narrower than a row, and stopped short of its edge: its empty margin, turned over and drawn out, goes on to it.
            val edge = x + full.width * on
            if (edge < frame.right) drawnOut(full.width - margin, margin, frame.right, edge)
            val room = titleRoom(trip, cover)
            // The page as it is where its title was: what it has on its left and on its right, one becoming the other. By one alone, the other side showed.
            if (room != null && landing != null) clipRect(room.left, room.top, room.right, room.bottom) {
                val gap = (trip.titleLanding?.left ?: landing.right) - landing.right
                drawnOut(landing.right + gap * 0.2f, gap * 0.5f, room.left, edge)
                val seen = Rect(room.left, frame.top, edge, room.bottom)
                veil.alpha = 1f
                drawContext.canvas.saveLayer(seen, veil)
                drawnOut(full.width - margin, margin, room.left, edge)
                drawRect(
                    androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), room.left, edge),
                    seen.topLeft, seen.size, blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                )
                drawContext.canvas.restore()
            }
            titleOff(room) {
                withTransform({
                    translate(x, y)
                    scale(on, on, Offset.Zero)
                }) { drawLayer(whole) }
            }
        }
        if (shown < 1f && landing != null) picture()
        said(trip, full, cover, shown, at, stay)
    }

    /** Whether a page can go back to its card with its cover, which it has beside its title and in sight. */
    private fun goesHome(trip: WindowTrip, full: Size): Boolean {
        if (!returning || goes || pulled || !ready || reveal < 1f || ground == null) return false
        val landing = trip.landing?.takeIf { trip.inSight } ?: return false
        return landing.width < full.width / 2f && (pageLayer?.size?.width ?: 0) > 0
    }

    /**
     * A page on its way back to its card, which it becomes: its cover and its title go to their places in it, and what is under them, as wide as the
     * window all the way, goes under its foot and melts into it there. Cut by the window's sides and foot, its buttons went in halves.
     */
    private fun DrawScope.homeward(trip: WindowTrip, frame: Rect, full: Size, shown: Float, at: Float, stay: Float) {
        val landing = trip.landing ?: return
        val page = pageLayer ?: return
        val ground = ground ?: return
        val unit = full.width / 1080f
        val k = frame.width / full.width
        val closed = closing()
        val cover = if (trip.hangs) WindowMath.cardCover(trip.coverFrom, landing, at)
        else WindowMath.between(WindowMath.within(frame, Rect(Offset.Zero, full), landing), WindowMath.within(frame, trip.from, trip.coverFrom), closed)
        val on = cover.width / landing.width
        val hung: DrawScope.() -> Unit = {
            withTransform({
                translate(cover.left - landing.left * on, cover.top - landing.top * on)
                scale(on, on, Offset.Zero)
            }) { drawLayer(page) }
        }
        page.alpha = 1f
        val plate = turned(at)
        val glassy = if (trip.isRow(full)) 0f else WindowMath.takenUp({ WindowMath.glassy(it) }, 0f, p, p0).coerceIn(0f, 1f)
        if (plate < 1f) cardGround(trip, frame, full, at, plate, stay)
        withAlpha(plate * stay, frame) {
            ground.solid()
            drawRect(ground.colour, frame.topLeft, frame.size)
            withTransform({
                translate(frame.left, frame.top)
                scale(k, k, Offset.Zero)
            }) { ground.run { drawFull() } }
            if (glassy > 0f) drawRect(lightOf(ground.colour), frame.topLeft, frame.size, alpha = PLATE_LIGHT * glassy)
            val canvas = drawContext.canvas
            val veilAlpha = (shown / plate).coerceIn(0f, 1f)
            val melt = MELT_U * unit * WindowMath.s(0f, 0.35f, closed)
            val needsLayer = veilAlpha < 1f || melt > 1f
            if (needsLayer) {
                veil.alpha = veilAlpha
                canvas.saveLayer(frame, veil)
            }
            val under = landing.bottom + TITLE_FOOT_U * unit
            val foot = cover.bottom + TITLE_FOOT_U * unit * on
            val left = if (oneTitle(trip)) titleLeft() else 1f
            val title = trip.titleLanding.takeIf { left < 1f }
            // Under the title, unless the card has something there too: more lines than the page, or a second one of its own, as a row of a list has.
            val along = title != null && oneTitle(trip) && !trip.isRow(full) &&
                kotlin.math.round((trip.titleFrom?.height ?: 0f) / trip.start.titleLinePx) <= kotlin.math.round(title.height / trip.titleLine)
            val split = if (along) cover.top + (title!!.bottom - landing.top) * on else foot
            // pageLayer is already CompositingStrategy.Offscreen on Card close, so modulating page.alpha directly
            // is pixel-identical to wrapping drawLayer(page) in a nested canvas.saveLayer without extra FBO switches.
            if (left > 0f) clipRect(cover.right, frame.top, frame.right, split) {
                page.alpha = left
                hung()
                page.alpha = 1f
            }
            if (along) {
                val under1 = (1f - caption0) * WindowMath.underTitleLeft(if (p0 > 0f) (p / p0).coerceIn(0f, 1f) else 0f)
                val now = titleNow(trip, full, cover)
                val t = now.font / trip.titleFont
                if (under1 > 0f) {
                    page.alpha = under1
                    withTransform({
                        translate(now.x - title!!.left * t, now.y - (title.top + trip.titleLine / 2f) * t)
                        scale(t, t, Offset.Zero)
                        clipRect((landing.right + title.left) / 2f, title.bottom, full.width, landing.bottom + TITLE_FOOT_U * unit)
                    }) { drawLayer(page) }
                    page.alpha = 1f
                }
            }
            // As large as its cover at first, wherever it is called back, then as wide as the window.
            val s = on + (k - on) * closed
            val x = cover.left - landing.left * on
            clipRect(frame.left, foot, frame.right, frame.bottom) {
                withTransform({
                    translate(x + (frame.left - x) * closed, foot - under * s)
                    scale(s, s, Offset.Zero)
                }) { drawLayer(page) }
            }
            if (melt > 1f) drawRect(
                androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Black, Color.Transparent), frame.bottom - melt, frame.bottom - melt * 0.15f),
                frame.topLeft, frame.size, blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
            )
            if (needsLayer) canvas.restore()
        }
        coverClip.rewind()
        val round = COVER_CORNER_U * unit
        coverClip.addRoundRect(RoundRect(cover, CornerRadius(round * (on + (1f - on) * closed))))
        clipPath(coverClip) {
            // The page's own is whole under the card's until that one is: each half there, it all but went out on the way.
            if (shown > 0f) hung()
            if (shown < 1f) {
                val image = trip.picture
                if (image != null) picture(image, WindowMath.wholePicture(cover, image.width, image.height), (1f - shown) * stay)
                else if (trip.shown) filling(elementLayer, cover, (1f - shown) * stay)
            }
        }
        said(trip, full, cover, shown, at, stay)
        val lit = glassy * plate * stay
        if (lit > 0.01f) drawPath(
            clip,
            androidx.compose.ui.graphics.Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.30f), 0.35f to Color.White.copy(alpha = 0.12f),
                0.65f to Color.White.copy(alpha = 0.08f), 1f to Color.White.copy(alpha = 0.24f),
                start = frame.topLeft, end = frame.bottomRight,
            ),
            alpha = lit,
            style = androidx.compose.ui.graphics.drawscope.Stroke(4f * unit),
        )
    }

    private fun titleLeft(): Float =
        // From where it was let go, not from the whole screen: caught up along the way, a long title was still there as a ghost near the card.
        (1f - caption0) * WindowMath.titleLeft(if (p0 > 0f) (p / p0).coerceIn(0f, 1f) else 0f)

    /** The light a plate of [colour] has as glass, of its own hue: white, it was grey. */
    private fun lightOf(colour: Color): Color {
        val most = maxOf(colour.red, colour.green, colour.blue)
        if (most < 0.04f) return Color.White
        return androidx.compose.ui.graphics.lerp(Color(colour.red / most, colour.green / most, colour.blue / most), Color.White, 0.35f)
    }

    /** Where the one title is now, on its way from the page's to the card's. */
    private fun titleNow(trip: WindowTrip, full: Size, cover: Rect): WindowMath.TitleAt {
        val title = trip.titleFrom ?: Rect.Zero
        val onPage = trip.titleLanding ?: Rect.Zero
        val landing = trip.landing ?: Rect.Zero
        val (x, y, k) = wordsAt(trip, full, cover)
        // Called back before it had left the card, it is in its place there; let go by a finger, it is the page's.
        val home = WindowMath.takenUp({ WindowMath.titleHome(it) }, caption0, p, p0).coerceIn(0f, 1f)
        val on = cover.width / landing.width
        return WindowMath.titleBetween(
            WindowMath.TitleAt(
                cover.left + (onPage.left - landing.left) * on, cover.top + (onPage.top + trip.titleLine / 2f - landing.top) * on, trip.titleFont * on,
            ),
            WindowMath.TitleAt(
                x + (title.left - trip.from.left) * k, y + (title.top - trip.from.top + trip.start.titleLinePx / 2f) * k, trip.start.titleFontPx * k,
            ),
            home,
        )
    }

    /** Whether the card's title is the page's all the way back: both beside the same cover. */
    private fun oneTitle(trip: WindowTrip): Boolean {
        if (!returning || goes || pulled || !trip.captioned || trip.titleFrom == null || trip.start.titleFontPx <= 0f) return false
        val title = trip.titleLanding ?: return false
        val cover = trip.landing?.takeIf { trip.inSight } ?: return false
        return title.left >= cover.right && title.top >= cover.top - trip.titleLine && title.top < cover.bottom
    }

    /** Where the page has its title and what goes with it, beside its cover, on the screen; null: it keeps them. */
    private fun titleRoom(trip: WindowTrip, cover: Rect): Rect? {
        if (!oneTitle(trip)) return null
        val landing = trip.landing ?: return null
        val on = cover.width / landing.width
        val title = trip.titleLanding ?: return null
        return Rect(cover.right + (title.left - landing.right) * on / 2f, -FAR, FAR, cover.bottom + TITLE_FOOT_U / PAGE_COVER_U * cover.width)
    }

    /** [page], but for what is written in [room], which clears first. */
    private inline fun DrawScope.titleOff(room: Rect?, crossinline page: DrawScope.() -> Unit) {
        val left = if (room == null) 1f else titleLeft()
        if (room == null || left >= 1f) { page(); return }
        clipRect(room.left, room.top, room.right, room.bottom, androidx.compose.ui.graphics.ClipOp.Difference) { page() }
        if (left > 0f) clipRect(room.left, room.top, room.right, room.bottom) {
            withAlpha(left, Rect(room.left, 0f, size.width, room.bottom)) { page() }
        }
    }

    /** What a card has written on it, on its way back to it. */
    private fun DrawScope.said(trip: WindowTrip, full: Size, cover: Rect, shown: Float, at: Float, stay: Float) {
        if (oneTitle(trip)) title(trip, full, cover, ((1f - titleLeft()) * 1.6f).coerceAtMost(1f), 1f - shown)
        else if (shown < 1f) words(trip, full, cover, WindowMath.cardWords(captionAlpha(at), shown) * stay)
    }

    /** Where what is written on a card goes, beside its cover at [cover]: its left, its top and its scale. */
    private fun wordsAt(trip: WindowTrip, full: Size, cover: Rect): Triple<Float, Float, Float> =
        // As long as the screen is wide: at the cover's scale its end would be out of the window at once. They go beside it, as they are.
        if (trip.isRow(full)) Triple(trip.from.left + cover.right - trip.coverFrom.right, trip.from.top + cover.center.y - trip.coverFrom.center.y, 1f)
        else {
            val k = cover.width / trip.coverFrom.width
            Triple(cover.left - (trip.coverFrom.left - trip.from.left) * k, cover.top - (trip.coverFrom.top - trip.from.top) * k, k)
        }

    /** What is written on a card, beside its cover. */
    private fun DrawScope.words(trip: WindowTrip, full: Size, cover: Rect, said: Float) {
        // They hold the cover too, with the fine line round it, which clears with them.
        val words = captionLayer.takeIf { trip.captioned }
        if (words == null || said <= 0f || words.size.width <= 0) return
        words.alpha = said
        val (x, y, k) = wordsAt(trip, full, cover)
        withTransform({
            translate(x, y)
            scale(k, k, Offset.Zero)
        }) { drawLayer(words) }
    }

    /**
     * One title all the way back: at [said] over the page's, as large, then to its place in the card. Its cover is the window's, but for the fine line
     * round it, at [lined].
     */
    private fun DrawScope.title(trip: WindowTrip, full: Size, cover: Rect, said: Float, lined: Float) {
        val words = captionLayer ?: return
        val title = trip.titleFrom ?: return
        if (words.size.width <= 0) return
        val (x, y, k) = wordsAt(trip, full, cover)
        val inX = title.left - trip.from.left
        val inY = title.top - trip.from.top + trip.start.titleLinePx / 2f
        val now = titleNow(trip, full, cover)
        val s = now.font / trip.start.titleFontPx
        val side = (trip.coverFrom.right + title.left) / 2f - trip.from.left
        if (said > 0f) {
            words.alpha = said
            withTransform({
                translate(now.x - inX * s, now.y - inY * s)
                scale(s, s, Offset.Zero)
                clipRect(side, -words.size.height.toFloat(), words.size.width.toFloat(), words.size.height * 2f)
            }) { drawLayer(words) }
        }
        if (lined > 0f) {
            words.alpha = lined
            withTransform({
                clipRect(cover.left, cover.top, cover.right, cover.bottom)
                translate(x, y)
                scale(k, k, Offset.Zero)
            }) { drawLayer(words) }
        }
        words.alpha = 1f
    }

    /** How much of the page's colour there is in the window of a card. */
    private fun turned(at: Float): Float =
        if (!returning || goes) WindowMath.cardToPage(at)
        else WindowMath.takenUp({ WindowMath.pageToCard(it) }, WindowMath.cardToPage(p0), p, p0).coerceIn(0f, 1f)

    /** A card whose cover goes to its place in the page; the page hangs on it. */
    private fun DrawScope.card(trip: WindowTrip, frame: Rect, full: Size, shown: Float, at: Float, stay: Float) {
        val landing = trip.landing ?: return
        val cover = WindowMath.cardCover(trip.coverFrom, landing, at)
        val turned = turned(at)
        val known = if (ready) reveal else 0f
        if (turned * known < 1f) cardGround(trip, frame, full, at, turned, stay)
        ground?.let { g ->
            g.alpha = turned * known * stay
            if (g.alpha > 0f) g.run { drawFull() }
        }
        val unit = full.width / 1080f
        coverClip.rewind()
        coverClip.addRoundRect(RoundRect(cover, CornerRadius(COVER_CORNER_U * unit)))
        // A page with a picture of its own across its head (Favoris, the mixes) lets its colours through at the picture's foot: the cover, which is
        // not that picture, is gone from under it as the page comes, or a lighter square was seen there until the end.
        val left = if (landing.width > full.width / 2f) stay * (1f - WindowMath.s(0f, 0.85f, shown)) else stay
        if (left > 0f) clipPath(coverClip) {
            val image = trip.picture
            if (image != null) picture(image, WindowMath.wholePicture(cover, image.width, image.height), left)
            else if (trip.shown) filling(elementLayer, cover, left)
        }
        if (!returning || goes) words(trip, full, cover, captionAlpha(at) * stay)
        titleOff(titleRoom(trip, cover)) { page(cover, landing, shown * stay) }
        if (returning && !goes) said(trip, full, cover, shown, at, stay)
    }

    private fun WindowTrip.isRow(full: Size): Boolean = from.width > full.width * 0.7f

    /** An artist's photo, the same all the way, from its circle to the head of the page. */
    private fun DrawScope.round(trip: WindowTrip, full: Size, shown: Float, at: Float, stay: Float) {
        val image = trip.picture ?: return
        val landing = trip.landing?.let { WindowMath.wholePicture(it, image.width, image.height) } ?: return
        val photo = WindowMath.between(WindowMath.wholePicture(trip.from, image.width, image.height), landing, at)
        val known = if (ready) reveal else 0f
        if (known < 1f) underList(stay)
        val g = ground
        if (g != null && known > 0f) {
            g.alpha = known * stay
            g.run { drawFull() }
        }
        // Under the page's own, which lets the page's colours through at its foot: gone by the time the page is all there.
        val left = 1f - WindowMath.s(0.85f, 1f, shown)
        if (left > 0f) {
            picture(image, photo, left * stay)
            val melted = WindowMath.s(0f, 0.22f, at) * known * left * stay
            if (g != null && melted > 0f) {
                val room = trip.landing?.let { WindowMath.between(trip.from, it, at) } ?: photo
                val high = room.height * PHOTO_FOOT
                if (footColour != g.colour || footBrush == null) {
                    footColour = g.colour
                    footBrush = androidx.compose.ui.graphics.Brush.verticalGradient(
                        0f to g.colour.copy(alpha = 0f), 0.5f to g.colour.copy(alpha = 0.42f), 1f to g.colour, startY = 0f, endY = 1f,
                    )
                }
                withTransform({
                    translate(0f, room.bottom - high)
                    scale(1f, high, Offset.Zero)
                }) { drawRect(footBrush!!, Offset.Zero, Size(full.width, 1f), alpha = melted) }
                if (photo.bottom > room.bottom) drawRect(g.colour, Offset(0f, room.bottom - 0.5f), Size(full.width, photo.bottom - room.bottom + 1f), alpha = melted)
            }
        }
        val pageA = shown * stay
        if (pageA > 0f) {
            page(photo, landing, pageA)
        } else if (pageDrawn) {
            // Trigger HWUI offscreen rasterization of pageLayer/photoLayer/WispGlass while still at p < 0.08
            // (0.004f = ~1/255, matching taking's ready(), imperceptible and never culled by HWUI) so F08 never stalls 20 ms mid-expansion.
            pageLayer?.takeIf { !it.isReleased && it.size.width > 0 }?.let {
                it.alpha = 0.004f
                drawLayer(it)
            }
        }
    }

    internal fun DrawScope.underPage() = underList(1f)

    /** The background of the list, where it is. */
    private fun DrawScope.underList(alpha: Float) {
        val mesh = listMesh()
        if (alpha < 1f) return
        if (mesh == null || mesh.size.width <= 0) drawRect(listGround())
        else withTransform({ scale(MESH_DOWN.toFloat(), MESH_DOWN.toFloat(), Offset.Zero) }) { drawLayer(mesh) }
    }

    private fun DrawScope.filling(layer: GraphicsLayer?, frame: Rect, alpha: Float) {
        if (layer == null || layer.size.width <= 0 || layer.size.height <= 0) return
        layer.alpha = alpha
        val k = max(frame.width / layer.size.width, frame.height / layer.size.height)
        withTransform({
            translate(frame.center.x - layer.size.width * k / 2f, frame.center.y - layer.size.height * k / 2f)
            scale(k, k, Offset.Zero)
        }) { drawLayer(layer) }
    }

    private fun DrawScope.picture(image: ImageBitmap, at: Rect, alpha: Float) {
        withTransform({
            translate(at.left, at.top)
            scale(at.width / image.width, at.height / image.height, Offset.Zero)
        }) { drawImage(image, alpha = alpha) }
    }

    /** The page without its background, its picture ([own], in the page) lying on [on]. */
    private fun DrawScope.page(on: Rect, own: Rect, alpha: Float) {
        val layer = pageLayer ?: return
        if (alpha <= 0f || layer.size.width <= 0) return
        layer.alpha = alpha
        val k = on.width / own.width
        withTransform({
            translate(on.left - own.left * k, on.top - own.top * k)
            scale(k, k, Offset.Zero)
        }) { drawLayer(layer) }
    }

    private companion object {
        const val PAGE_WAIT_NS = 120_000_000L
        const val COLOURS_WAIT_MS = 500L
        const val PAGE_LOST_MS = 1500L
        const val SLIDE_WAIT_MS = 400L
        const val SLIDE_COLOURS_MS = 60L
        const val SLIDE_COVER_MS = 120L
        const val LIT_OUT_MS = 280
        const val SLIDE_SHADE_U = 72f
        val SlideSpring = spring(1f, WindowMath.SLIDE_STIFFNESS, WindowMath.SLIDE_THRESHOLD)
        /** How long the page under is waited for, in frames, when it is made again. */
        const val PLACE_FRAMES = 8
        const val STILL_SEEN = 0.04f
        const val CARD_LIGHT = 0.15f
        const val COVER_CORNER_U = 24f
        const val PAGE_COVER_X_U = 40f
        const val PAGE_COVER_Y_U = 135f
        const val PAGE_COVER_U = 240f
        /** Nothing of a page is drawn this near its right edge. */
        const val PAGE_MARGIN_U = 30f
        const val PHOTO_FOOT = 0.38f
        /** What is beside a page's cover goes this far under it. */
        const val TITLE_FOOT_U = 14f
        const val ONE_NANOS = 10_416_667L
        const val LATE_NANOS = 40_000_000L
        const val FAR = 10_000f
        /** How high, above the foot of a window that closes on its card, what is on its page melts. */
        const val MELT_U = 120f
        const val PLATE_LIGHT = 0.10f
    }
}

private fun Rect.scaledFromCentre(s: Float): Rect = scaledAbout(center, s)

private fun Rect.scaledAbout(c: Offset, s: Float): Rect =
    if (s == 1f) this else Rect(c.x + (left - c.x) * s, c.y + (top - c.y) * s, c.x + (right - c.x) * s, c.y + (bottom - c.y) * s)

/** The soft shadow round the window: blurred once, on a small picture, and laid in nine pieces. */
/**
 * Pre-warms Skia/Mali GLSL shader pipelines and the lazy [WindowShadow] bitmap during the idle post-launch
 * [HeroState.warm] window using an invisible 16x16 draw (alpha = 0.001f < 1/255). Eliminates ~45ms of cold
 * `shader_compile` stalls on the first shortcut/album/folder open and close.
 */
private fun DrawScope.warmPageWindowShaders(
    shadow: WindowShadow,
    group: GraphicsLayer,
    page: GraphicsLayer,
) {
    val rect = Rect(0f, 0f, 16f, 16f)
    val sz = IntSize(16, 16)
    val clip = Path().apply { addRoundRect(RoundRect(rect, CornerRadius(4f))) }
    val tiny = android.graphics.Bitmap.createBitmap(4, 4, android.graphics.Bitmap.Config.ARGB_8888).apply {
        eraseColor(android.graphics.Color.DKGRAY)
        prepareToDraw()
    }.asImageBitmap()
    val warmPaint = androidx.compose.ui.graphics.Paint().apply { alpha = 0.001f }

    shadow.run { draw(rect, 4f, 0.001f, 1f, 16f) }

    if (!page.isReleased && !group.isReleased) {
        page.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
        page.record(sz) { drawRect(Color.Black, size = rect.size) }
        group.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
        group.record(sz) {
            drawRect(Color.Black, size = rect.size)
            drawLayer(page)
        }
        clipPath(clip) {
            val canvas = drawContext.canvas
            canvas.saveLayer(rect, warmPaint)
            page.alpha = 0.5f
            drawLayer(page)
            page.alpha = 1f
            group.alpha = 0.5f
            drawLayer(group)
            group.alpha = 1f
            drawImage(
                image = tiny,
                dstOffset = IntOffset.Zero,
                dstSize = sz,
                alpha = 0.5f,
                filterQuality = FilterQuality.Medium,
            )
            drawRect(
                androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Black, Color.Transparent), 4f, 15f),
                rect.topLeft, rect.size,
                blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
            )
            canvas.restore()
        }
    }
    drawPath(
        clip,
        androidx.compose.ui.graphics.Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.30f),
            0.35f to Color.White.copy(alpha = 0.12f),
            0.65f to Color.White.copy(alpha = 0.08f),
            1f to Color.White.copy(alpha = 0.24f),
            start = rect.topLeft,
            end = rect.bottomRight,
        ),
        alpha = 0.001f,
        style = androidx.compose.ui.graphics.drawscope.Stroke(2f),
    )
}

internal class WindowShadow {
    private val picture: ImageBitmap by lazy {
        val side = SIDE
        val bitmap = android.graphics.Bitmap.createBitmap(side, side, android.graphics.Bitmap.Config.ARGB_8888)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.BLACK
            maskFilter = android.graphics.BlurMaskFilter(EDGE * 0.5f, android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
        android.graphics.Canvas(bitmap).drawRoundRect(EDGE, EDGE, side - EDGE, side - EDGE, CORNER, CORNER, paint)
        bitmap.asImageBitmap()
    }

    private val xs = FloatArray(4)
    private val ys = FloatArray(4)
    private val from = IntArray(4)

    fun DrawScope.draw(frame: Rect, corner: Float, strength: Float, unit: Float, foot: Float) {
        if (strength <= 0.01f) return
        // It draws in as it goes.
        val reach = REACH_U * unit * (0.4f + 0.6f * strength)
        val bottom = min(frame.bottom + reach, foot)
        val left = frame.left - reach
        val top = frame.top - reach * 0.7f
        val right = frame.right + reach
        val piece = min(reach + max(corner, 1f), min((right - left) / 2f, (bottom - top) / 2f))
        if (piece <= 1f) return
        val s = (EDGE + CORNER).toInt()
        xs[0] = left; xs[1] = left + piece; xs[2] = right - piece; xs[3] = right
        ys[0] = top; ys[1] = top + piece; ys[2] = bottom - piece; ys[3] = bottom
        from[0] = 0; from[1] = s; from[2] = SIDE - s; from[3] = SIDE
        for (j in 0..2) for (i in 0..2) {
            if (i == 1 && j == 1) continue
            val x = xs[i].toInt()
            val y = ys[j].toInt()
            val w = xs[i + 1].toInt() - x
            val h = ys[j + 1].toInt() - y
            if (w <= 0 || h <= 0) continue
            drawImage(
                picture,
                IntOffset(from[i], from[j]), IntSize(from[i + 1] - from[i], from[j + 1] - from[j]),
                IntOffset(x, y), IntSize(w, h),
                alpha = STRENGTH * strength,
            )
        }
    }

    private companion object {
        const val SIDE = 160
        const val EDGE = 40f
        const val CORNER = 30f
        const val REACH_U = 64f
        const val STRENGTH = 0.5f
    }
}

/**
 * Draws the window over the pages and their header, under the player and the mini player, and runs it.
 */
@Composable
internal fun PageWindowOverlay(
    hero: HeroState,
    /** The colours of what is on the screen now, null when they are the track's; and what the background is made of now. */
    coloursNow: () -> AlbumTheme?,
    background: () -> AlbumTheme,
    searchNow: () -> Boolean,
    enabled: Boolean,
    playerTop: () -> Float,
    listGround: () -> Color,
    mesh: MeshSnapshot,
    amoled: Boolean,
    /** The page that had these colours has closed: they are no longer those of what is on the screen. */
    leaves: (WindowPageEnd?, AlbumTheme?) -> Unit,
    /** Home or the library is what is on the screen; the player is over the pages. */
    tabsNow: () -> Boolean,
    playerNow: () -> Boolean,
) {
    val window = hero.window
    val context = LocalContext.current
    val density = LocalDensity.current
    val page = rememberGraphicsLayer()
    val caption = rememberGraphicsLayer()
    val element = rememberGraphicsLayer()
    val group = rememberGraphicsLayer()
    val ground = rememberMeshPicture()
    val shadow = remember { WindowShadow() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val card = rememberGraphicsLayer()
    val bar = rememberGraphicsLayer()
    val shot = rememberGraphicsLayer()
    val headerFoot = with(density) { (designUnit() * (PageHeader.BAR_TOP + PageHeader.BAR_HEIGHT)).toPx() }
    val backgroundNow by rememberUpdatedState(background)
    val warmContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    SideEffect {
        window.pageLayer = page
        window.captionLayer = caption
        window.elementLayer = element
        window.cardLayer = card
        window.barLayer = bar
        window.shotLayer = shot
        window.tabsNow = tabsNow
        window.playerNow = playerNow
        window.headerFoot = headerFoot
        window.listGround = { if (amoled && window.under == null && !window.overSearch) Color.Black else listGround() }
        window.searchNow = searchNow
        window.coloursNow = coloursNow
        window.slideBegins = { key ->
            key.removePrefix("album:").toLongOrNull()?.let { com.ikko.aura.viewmodel.AlbumPagePrewarm.warm(warmContext, it) }
        }
        window.listMesh = { if (amoled && window.under == null) null else mesh.graphicsLayer }
        window.group = group
        window.ground = ground
        window.enabled = enabled
        window.playerTop = playerTop()
        window.scope = scope
        window.shadow = shadow
        window.amoled = amoled
    }
    val windowed = hero.windowed
    val phase = hero.phase
    LaunchedEffect(windowed, phase, hero.tripId) {
        if (!windowed) {
            // A tap may come after the frame that said there is no window, and before this runs: the window there is now is that of the page it
            // opened. Put out here, that page stood with no ground over the list, then on an empty screen.
            if (hero.windowed) return@LaunchedEffect
            // The trip was called off from elsewhere (the library shown again, another trip): nothing of its window stays.
            if (window.moving) {
                window.end()
                window.letBackgroundFade()
            } else {
                // Ended by who called it off: what this does at the end of a way was not done, and the background no longer faded from a song to the next.
                kotlinx.coroutines.delay(600)
                if (!window.moving) {
                    window.letBackgroundFade()
                    window.glassHasList()
                }
            }
            return@LaunchedEffect
        }
        // A tap may come on the very frame the way before ends: this effect is called off only after that frame, and what it does at its end was done
        // to the trip that had just begun. That one was put out with the old one, and its page opened on an empty screen.
        val mine = hero.tripId
        when (phase) {
            HeroPhase.Opening -> {
                launch {
                    val trip = window.trip ?: return@launch
                    val chosen = window.chosenFor(trip.start)
                    val uri = chosen?.let(android.net.Uri::parse) ?: trip.start.uri ?: return@launch
                    // Begun without its picture, a card or an artist goes on without: it would change on the way.
                    if (trip.picture == null && trip.kind != WindowKind.Cover) return@launch
                    // Not on this thread: made from a larger one in memory, it was worked out right here, as the window set off.
                    val key = window.pictureKey(trip.start) ?: uri.toString()
                    val isRound = trip.kind == WindowKind.Round
                    val targetPx = if (isRound) with(density) { com.ikko.aura.ui.screens.artist.ARTIST_PHOTO_DP.toPx().toInt() }.coerceAtLeast(1) else AlbumArtCache.DEFAULT_SIZE_PX
                    if (trip.picture != null) {
                        // If the full-res bitmap is already in RAM, upgrade immediately (0 ms).
                        // If it is cold on disk, keep the already-cached thumbnail during the ~200ms opening flight
                        // so a 15-80ms decode + GPU upload never starves the Helio G99 big cores mid-animation.
                        val cached = AlbumArtCache.peek(key, targetPx, derive = true)
                        val now = trip.picture
                        if (cached != null && (now == null || cached.width > now.width)) {
                            trip.picture = cached.asImageBitmap()
                        }
                        return@launch
                    }
                    val better = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        AlbumArtCache.load(context, uri, targetPx, key, shrink = isRound)?.also { it.prepareToDraw() }
                    }
                    val now = trip.picture
                    if (better != null && (now == null || better.width > now.width)) {
                        trip.picture = better.asImageBitmap()
                    }
                }
                if (window.open() && hero.tripId == mine) hero.settle()
            }
            HeroPhase.Settled -> window.settled()
            HeroPhase.Closing -> {
                if (!window.close()) {
                    hero.stay()
                    return@LaunchedEffect
                }
                if (hero.tripId != mine || hero.phase != HeroPhase.Closing) return@LaunchedEffect
                leaves(window.end, window.under)
                window.end()
                hero.reset()
                // The effect of this trip ends with it: what is left is done apart.
                scope.launch {
                    repeat(3) { withFrameNanos { } }
                    window.glassHasList()
                    if (!window.moving) window.glass.picture = null
                    // The page is kept a moment by the navigation: its colours are not let out before it is gone.
                    kotlinx.coroutines.delay(600)
                    if (!window.moving && !hero.windowed) window.letBackgroundFade()
                }
            }
            HeroPhase.Idle -> Unit
        }
    }
    val drawn = remember { arrayOfNulls<Any>(2) }
    val filled = remember { BooleanArray(1) }
    val warmedShaders = remember { BooleanArray(1) }
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { window.host = it }
            .then(if (windowed && phase == HeroPhase.Opening) Modifier.letsFingerThrough(window) else Modifier)
            .graphicsLayer { }
            .drawBehind {
                if (!window.moving) {
                    if (filled[0]) {
                        filled[0] = false
                        // See letGoOf: the page is in its place again, or the list, and must not be thrown away with the window.
                        for (it in listOf(page, caption, element, card, bar)) if (!it.isReleased) it.record(IntSize(1, 1)) { }
                        group.record(IntSize(1, 1)) { for (it in listOf(page, caption, element, card, bar)) if (!it.isReleased) drawLayer(it) }
                        drawLayer(group)
                        // Emptied, it is to be drawn again even for the same page: opened a second time, its colours were the ones already drawn, and
                        // nothing but the shadow of the window was there.
                        drawn[0] = null
                    } else if (hero.warm && !warmedShaders[0]) {
                        // Pre-compile PageWindow's Skia/Mali GLSL pipelines & lazy WindowShadow bitmap once during the idle
                        // post-launch HeroState.warm window (invisible 16x16 draw at alpha=0.001 < 1/255) so the very first
                        // shortcut/album/folder open and close incur zero shader_compile stalls.
                        warmedShaders[0] = true
                        warmPageWindowShaders(shadow, group, page)
                        filled[0] = true
                    }
                    return@drawBehind
                }
                val again = !filled[0]
                filled[0] = true
                if (window.trip?.kind == WindowKind.Folder) {
                    // Its page is on the background of the list, as it is: a change of song is seen in both at once.
                    val full = IntSize(size.width.toInt(), size.height.toInt())
                    if (again || drawn[0] !== window.trip || drawn[1] != full) {
                        drawn[0] = window.trip
                        drawn[1] = full
                        if (page.compositingStrategy != androidx.compose.ui.graphics.layer.CompositingStrategy.Auto) {
                            page.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Auto
                        }
                        group.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
                        val onScreen = window.sameScreen
                        group.record(full) {
                            window.run { underPage() }
                            drawLayer(page)
                            if (onScreen) drawLayer(bar)
                        }
                    }
                    window.run { drawWindow(shadow, size) }
                    return@drawBehind
                }
                if (window.slides) {
                    // Two pictures that are only put elsewhere.
                    if (page.compositingStrategy != androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen) {
                        page.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
                    }
                    val own = window.end?.theme?.takeIf { window.slideTinted }
                    if (own != null && ground.of !== own) ground.take(own, IntSize(size.width.toInt(), size.height.toInt()), this)
                    drawn[0] = null
                    if (!window.overSearch && !window.overPlayer) window.run { drawWindow(shadow, size) }
                    return@drawBehind
                }
                val t = window.end?.theme ?: when {
                    window.end?.plain == true -> backgroundNow()
                    window.takesAny -> window.under ?: backgroundNow()
                    else -> null
                }
                val full = IntSize(size.width.toInt(), size.height.toInt())
                // Alone on the window, the page is one picture too: it is only put elsewhere, and at another size.
                // When an Artist (Round) is gesture-pulled (window.pulled == true) or released (hangs == false),
                // drawWindow() routes to whole(), which draws `group` instead of `round()`.
                val usesRound = !window.pulled && window.trip?.let { it.kind == WindowKind.Round && it.hangs } == true
                val alone = (if (window.trip?.kind == WindowKind.Round) usesRound else window.trip?.hangs == true) || window.cardGoesHome
                val kept = if (alone) androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen else androidx.compose.ui.graphics.layer.CompositingStrategy.Auto
                if (page.compositingStrategy != kept) page.compositingStrategy = kept
                val skipGroup = usesRound
                if (t != null && (again || drawn[0] !== t || drawn[1] != full || ground.of !== t || (!skipGroup && group.size != full))) {
                    val sameGround = ground.of === t && drawn[1] == full
                    drawn[0] = t
                    drawn[1] = full
                    ground.alpha = 1f
                    if (!sameGround) ground.take(t, full, this)
                    if (!skipGroup) {
                        // The page and what it is on, as one picture: what changes in it is all that is drawn again.
                        group.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
                        group.record(full) {
                            // Never seen through, whatever becomes of the picture on it.
                            drawRect(ground.colour)
                            ground.run { drawFull() }
                            drawLayer(page)
                        }
                    }
                }
                if (!window.overSearch) window.run { drawWindow(shadow, size) }
            },
    )
}

/** While [away], this is only its picture, taken as that begins: what it is made of is put aside, out of reach of a finger. */
@Composable
internal fun Modifier.pictureWhile(away: () -> Boolean): Modifier {
    val picture = rememberGraphicsLayer()
    val taken = remember { mutableStateOf(false) }
    val now by rememberUpdatedState(away)
    return this
        .drawWithContent {
            if (!now()) {
                if (taken.value) taken.value = false
                drawContent()
                return@drawWithContent
            }
            if (!taken.value) {
                picture.record { this@drawWithContent.drawContent() }
                taken.value = true
            }
            drawLayer(picture)
        }
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) { placeable.place(if (now() && taken.value) placeable.width * 4 else 0, 0) }
        }
}

/** A finger put on a page before it is in its place. It may scroll it at once; what it only touches is not yet where it is seen. */
internal class EarlyFinger {
    private var early = false
    private var from = Offset.Zero

    fun down(at: Offset, inPlace: Boolean) {
        early = !inPlace
        from = at
    }

    /** Whether it was only a touch, on what was still on its way. */
    fun missed(at: Offset, slop: Float): Boolean = early && (at - from).getDistance() <= slop
}

/**
 * Over the page while its window opens. Until there is a page to be seen the finger is kept here; from then on it goes through to the page, which
 * scrolls under it while it comes to its place. (What only consumes the touches takes them from all that is under it: the page answered nothing
 * before the very end of the motion, and a finger put down before that moved nothing until it was lifted.)
 */
private fun Modifier.letsFingerThrough(window: PageWindow): Modifier = this then LetsFingerThroughElement(window)

private data class LetsFingerThroughElement(val window: PageWindow) : androidx.compose.ui.node.ModifierNodeElement<LetsFingerThroughNode>() {
    override fun create() = LetsFingerThroughNode(window)
    override fun update(node: LetsFingerThroughNode) { node.window = window }
    override fun androidx.compose.ui.platform.InspectorInfo.inspectableProperties() { name = "letsFingerThrough" }
}

private class LetsFingerThroughNode(var window: PageWindow) :
    Modifier.Node(), androidx.compose.ui.node.PointerInputModifierNode, androidx.compose.ui.node.CompositionLocalConsumerModifierNode {
    private val finger = EarlyFinger()

    override fun sharePointerInputWithSiblings(): Boolean = window.takesFinger

    override fun onPointerEvent(
        pointerEvent: androidx.compose.ui.input.pointer.PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize,
    ) {
        if (pass != PointerEventPass.Initial) return
        for (change in pointerEvent.changes) {
            if (!window.takesFinger) change.consume()
            else if (change.changedToDownIgnoreConsumed()) finger.down(change.position, window.usable)
            else if (change.changedToUpIgnoreConsumed() &&
                finger.missed(change.position, currentValueOf(androidx.compose.ui.platform.LocalViewConfiguration).touchSlop)
            ) change.consume()
        }
    }

    override fun onCancelPointerInput() = Unit
}

/** The window again, over the search, when it is from there that a page opens (see [PageWindowOverlay], which has made it ready). */
@Composable
internal fun WindowOverSearch(hero: HeroState) {
    val window = hero.window
    if (!hero.windowed || !window.overSearch || !window.moving) return
    Box(
        Modifier
            .fillMaxSize()
            .then(if (hero.phase == HeroPhase.Opening) Modifier.letsFingerThrough(window) else Modifier)
            .graphicsLayer { }
            .drawBehind { window.shadow?.let { shadow -> window.run { drawWindow(shadow, size) } } },
    )
}

/** The window again, over the player, when it is from there that a page opens (see [PageWindowOverlay], which has made it ready). */
@Composable
internal fun WindowOverPlayer(hero: HeroState) {
    val window = hero.window
    if (!hero.windowed || !window.overPlayer || !window.moving) return
    Box(
        Modifier
            .fillMaxSize()
            .then(if (hero.phase == HeroPhase.Opening) Modifier.letsFingerThrough(window) else Modifier)
            .graphicsLayer { }
            .drawBehind { window.shadow?.let { shadow -> window.run { drawWindow(shadow, size) } } },
    )
}

/** What the mini player's glass looks through: while a window moves, all that is behind it as it goes by ([mesh], the list, the window); [under] otherwise. */
internal class WindowBackdrop(
    private val window: PageWindow,
    private val mesh: com.ikko.aura.ui.components.backdrop.Backdrop,
    private val under: com.ikko.aura.ui.components.backdrop.Backdrop,
) : com.ikko.aura.ui.components.backdrop.Backdrop {
    override val isCoordinatesDependent: Boolean = true
    override val version: Int get() = under.version

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit)?,
    ) {
        val host = window.host?.takeIf { it.isAttached }
        val here = coordinates?.takeIf { it.isAttached }
        val list = window.behind?.takeIf { !it.isReleased }
        val at = if (window.glass.live() && host != null && here != null) runCatching { host.localPositionOf(here) }.getOrNull() else null
        if (at == null || list == null || host == null) {
            with(under) { drawBackdrop(density, coordinates, layerBlock) }
            return
        }
        with(mesh) { drawBackdrop(density, coordinates, layerBlock) }
        val hostH = host.size.height.toFloat()
        val trip = window.trip
        val reachesPill = trip == null || trip.slides || window.pulled || run {
            val bottom = trip.from.bottom + (hostH - trip.from.bottom) * window.p.coerceIn(0f, 1f)
            bottom + 48f >= at.y
        }
        withTransform({ translate(-at.x, -at.y) }) {
            window.run { slideGround() }
            drawLayer(list)
            if (reachesPill) {
                window.onGlass = true
                window.shadow?.let { shadow -> window.run { drawWindow(shadow, Size(host.size.width.toFloat(), hostH)) } }
                window.onGlass = false
            }
        }
    }
}

/** What the glass of a bar looks through: what was touched leaves the list for the window, and it was under the bar, so the window is seen there. */
internal class WindowUnderBar(
    private val window: PageWindow,
    private val page: Boolean,
    private val under: com.ikko.aura.ui.components.backdrop.Backdrop,
) : com.ikko.aura.ui.components.backdrop.Backdrop {
    override val isCoordinatesDependent: Boolean get() = true
    override val version: Int get() = under.version

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit)?,
    ) {
        // The page's own bar is in the window, with the page: it is the page that is under it, not the list, which showed through it as the
        // return began.
        if (page && window.takesBar) {
            val own = window.pageLayer?.takeIf { window.pageDrawn && !it.isReleased && it.size.width > 1 }
            val host = window.host?.takeIf { it.isAttached }
            val here = coordinates?.takeIf { it.isAttached }
            val at = if (host != null && here != null) runCatching { host.localPositionOf(here) }.getOrNull() else null
            if (at != null) {
                withTransform({ translate(-at.x, -at.y) }) {
                    window.run { underPage() }
                    // Not there on the very first frame: [PageWindow.pageDrawn] is read above, and has this drawn again once it is.
                    if (own != null) drawLayer(own)
                }
                return
            }
        }
        with(under) { drawBackdrop(density, coordinates, layerBlock) }
        if (!window.wantsHeaders || (page && window.takesBar) || !window.barSeen()) return
        val host = window.host?.takeIf { it.isAttached } ?: return
        val here = coordinates?.takeIf { it.isAttached } ?: return
        val at = runCatching { host.localPositionOf(here) }.getOrNull() ?: return
        withTransform({ translate(-at.x, -at.y) }) {
            window.onGlass = true
            window.shadow?.let { shadow -> window.run { drawWindow(shadow, Size(host.size.width.toFloat(), host.size.height.toFloat())) } }
            window.onGlass = false
        }
    }
}

/** No place at all: what is clipped to it is not under the finger anywhere (see [WindowPage]). */
private val OutOfReach = object : androidx.compose.ui.graphics.Shape {
    override fun createOutline(size: Size, layoutDirection: androidx.compose.ui.unit.LayoutDirection, density: Density) =
        androidx.compose.ui.graphics.Outline.Rectangle(Rect(0f, 0f, 0f, 0f))
}

/**
 * Whether a page that was left is over and done with: its window has closed ([left], and nothing [moving]), the trip on is not its own ([mine]:
 * called back, it is there at once), and the navigation has it no more ([popped]: it only lets it end its way out).
 */
internal fun pageIsOver(left: Boolean, mine: Boolean, moving: Boolean, popped: Boolean): Boolean = left && popped && !mine && !moving

/**
 * The frames a page is made in before its window shows it (see [WindowPage]): how much of its [height] is there in each, and how much of its [bar] of
 * buttons (see [ActionBar]): nothing, its switch, its small buttons, all of it with their menus. No more of them than it has work for: what was touched
 * goes slowly until the page is there, and frames with next to nothing in them were seen, as a start that dragged and then left.
 */
internal class PageParts(val height: FloatArray, val bar: IntArray) {
    val size get() = height.size

    companion object {
        /** An album: its whole head is on the first third. */
        val Album = PageParts(floatArrayOf(0f, 0.36f, 0.36f, 0.68f, 0.84f), intArrayOf(0, 0, 1, 2, BAR_WHOLE))
        /**
         * An artist: matches Album's 5-frame cadence (photo+title alone, then SourceSwitch+Favorite
         * without growing height, then MoreButton + section head, then Shuffle+Play + visible rows)
         * so preparation finishes around ~52ms (p ~0.08 <= PAGE_AT_ONCE) and launches in one smooth spring.
         */
        val Artist = PageParts(
            floatArrayOf(0f, 0.36f, 0.36f, 0.68f, 0.92f),
            intArrayOf(0, 0, 1, 2, BAR_WHOLE),
        )
        /**
         * A folder: stage header alone first (0.16f < 236u top padding -> 0 grid cells), then ~1 grid row
         * per hidden frame (0.48f, 0.78f, 0.94f) so opening never composes/measures 6+ cells on one frame.
         */
        val Folder = PageParts(
            floatArrayOf(0f, 0.16f, 0.48f, 0.78f, 0.94f),
            intArrayOf(0, 1, 1, 2, BAR_WHOLE),
        )

        fun of(kind: WindowKind) = when (kind) {
            WindowKind.Folder -> Folder
            WindowKind.Round -> Artist
            else -> Album
        }
    }
}
internal const val BAR_WHOLE = 3
internal val LocalBarPart = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.State<Int>?> { null }

/** How long a page may stay empty before it is made as it is. */
private const val EMPTY_PAGE_MS = 120L

/**
 * Around a page that may open in a window: while the window moves, the page is drawn into it and not in its place; once it has closed, not at all
 * (the navigation keeps it a moment longer).
 *
 * Closed, it is let go of there and then. The navigation keeps what it has left until no page has come or gone for a second: from one album to the
 * next without a rest, every page opened since stayed, unseen, and each of them was made again as the next one opened, one more each time.
 */
@Composable
internal fun WindowPage(hero: HeroState = LocalHero.current, content: @Composable () -> Unit) {
    val trip = remember {
        when (hero.phase) {
            HeroPhase.Opening, HeroPhase.Settled -> hero.tripId
            HeroPhase.Closing -> hero.parentTripId()
            HeroPhase.Idle -> -1
        }
    }
    val left = remember { BooleanArray(1) }
    val away = remember { mutableStateOf(false) }
    val end = remember { WindowPageEnd() }
    // Made all at once, the page its window waits for held the screen for three or four frames, just after what was touched had begun to move. It is
    // made in as many frames, a part of its height in each, and drawn once, whole: nothing of it is seen before.
    val parts = remember { PageParts.of(hero.window.kind) }
    val part = rememberAsItCame {
        val opens = hero.phase == HeroPhase.Opening && hero.window.opens && !hero.window.slides
        // Made again under the one that is left: that one stays over it until it is there.
        val comesBack = hero.phase == HeroPhase.Closing && hero.window.moving
        androidx.compose.runtime.mutableIntStateOf(if (trip > 0 && hero.windowed && (opens || comesBack)) 0 else parts.size)
    }
    val bar = remember { androidx.compose.runtime.derivedStateOf { parts.bar.getOrElse(part.intValue) { BAR_WHOLE } } }
    val glassMade = remember { androidx.compose.runtime.derivedStateOf { part.intValue >= parts.size } }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        // A page from the network is empty until its colours are known: its parts were counted on nothing, and its whole head then came in one frame of
        // 25 to 40 ms, just as the window set off. (Come back to, it has them already, or never will.)
        if (part.intValue == 0 && hero.phase == HeroPhase.Opening && hero.window.kind != WindowKind.Folder) withTimeoutOrNull(EMPTY_PAGE_MS) { snapshotFlow { end.theme != null || end.plain }.first { it } }
        while (part.intValue < parts.size) withFrameNanos {
            part.intValue++
            if (part.intValue == parts.size && hero.window.making === end) hero.window.making = null
        }
    }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val over = remember { mutableStateOf(false) }
    if (away.value && !over.value) androidx.compose.runtime.LaunchedEffect(hero, lifecycle) {
        val closed = snapshotFlow {
            val mine = hero.tripId == trip && hero.phase != HeroPhase.Idle
            Triple(away.value, mine, hero.window.moving)
        }
        closed.combine(lifecycle.currentStateFlow) { (left, mine, moving), state ->
            pageIsOver(left, mine, moving, popped = !state.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED))
        }.first { it }
        // Two frames on: taken apart on the very frame its window lands, while the list is put back in its place, it held up the end of the return.
        repeat(2) { withFrameNanos { } }
        over.value = true
    }
    androidx.compose.runtime.DisposableEffect(trip) {
        if (part.intValue < parts.size && hero.phase == HeroPhase.Closing) hero.window.making = end
        if (trip > 0) hero.window.ends[trip] = end
        onDispose { if (hero.window.making === end) hero.window.making = null; if (hero.window.ends[trip] === end) hero.window.ends.remove(trip) }
    }
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { end.page = it }
            // Leaving, it is only looked at, in its window: laid out over the whole screen still, it took the touches meant for the list, and a tap
            // on an album at that moment played a song of the page that was going. Only once the window has it, and it draws nothing here any more: put
            // away as the return began, it was missing for one frame. Called back, it is there at once.
            .graphicsLayer {
                val calledBack = trip > 0 && hero.windowed && hero.tripId == trip && hero.phase != HeroPhase.Closing
                val out = away.value && !calledBack
                clip = out
                shape = if (out) OutOfReach else androidx.compose.ui.graphics.RectangleShape
            }
            .takenOffByFinger(hero, end)
            .drawWithContent {
                val mine = trip > 0 && hero.windowed && hero.tripId == trip
                val phase = hero.phase
                if (mine) left[0] = phase == HeroPhase.Closing
                if (androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { away.value } != left[0]) away.value = left[0]
                if (part.intValue < parts.size) return@drawWithContent
                val window = hero.window
                val layer = window.pageLayer
                when {
                    mine && window.moving && layer != null -> {
                        layer.record { this@drawWithContent.drawContent() }
                        if (!androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { window.pageDrawn }) window.pageDrawn = true
                    }
                    left[0] -> Unit
                    else -> {
                        // It has just come to rest. What is behind it is put away, and the background takes its colours, only once they are worked
                        // out again, which a change of song at that moment makes late: the list showed through the page. It keeps its own ground
                        // until then.
                        val own = end.theme
                        val ground = window.ground
                        if (mine && phase == HeroPhase.Settled && window.snapsBackground && own != null && ground != null) {
                            if (ground.of !== own) ground.take(own, IntSize(size.width.toInt(), size.height.toInt()), this)
                            ground.solid()
                            drawRect(ground.colour)
                            ground.run { drawFull() }
                        }
                        drawContent()
                    }
                }
            }
            .layout { page, c ->
                val share = if (part.intValue < parts.size) parts.height[part.intValue] else 1f
                val made = if (share == 0f) null else page.measure(if (share == 1f) c else androidx.compose.ui.unit.Constraints.fixed(c.maxWidth, (c.maxHeight * share).toInt()))
                layout(c.maxWidth, c.maxHeight) { made?.place(0, 0) }
            },
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalWindowPageEnd provides end, LocalBarPart provides bar, com.ikko.aura.ui.components.backdrop.LocalGlassMade provides glassMade) {
            if (!over.value) {
                LocalPageBack.current?.invoke()
                content()
            }
        }
    }
}

/**
 * Around a card whose page hangs on its cover ([WindowKind.Card]), outside its glass: where it is, and its glass, are the window's while it stands
 * for it. What is written on it is under a [windowCaption] of its own, inside.
 */
internal fun Modifier.windowCard(key: String, anchor: HeroAnchor, hero: HeroState): Modifier = this
    .onGloballyPositioned {
        anchor.coords = it
        if (hero.windowed && (hero.phase == HeroPhase.Settled || hero.phase == HeroPhase.Closing)) hero.window.offer(key, anchor, card = true)
    }
    .drawWithContent {
        val window = hero.window
        val layer = window.cardLayer
        if (window.takesCard && window.stands(key, anchor) && layer != null) {
            layer.record { this@drawWithContent.drawContent() }
            window.trip?.carded = true
            if (window.taking) drawContent()
        } else drawContent()
    }

/** What lies on the element's picture (its mark, its words): it goes with the window's foot, at its size, and clears first. */
internal fun Modifier.windowCaption(key: String, anchor: HeroAnchor, hero: HeroState): Modifier = drawWithContent {
    val layer = hero.window.captionLayer
    if (hero.window.stands(key, anchor) && layer != null) {
        layer.record { this@drawWithContent.drawContent() }
        hero.window.trip?.captioned = true
        if (hero.window.taking) drawContent()
    } else drawContent()
}

/** The element's picture itself, inside its [heroAnchor]: kept for the window when there is no cover to show. */
internal fun Modifier.windowElement(key: String, anchor: HeroAnchor, hero: HeroState): Modifier = drawWithContent {
    val window = hero.window
    val layer = window.elementLayer
    if (window.showsElement && window.stands(key, anchor) && layer != null) {
        layer.record { this@drawWithContent.drawContent() }
        window.trip?.shown = true
        if (window.taking) drawContent()
    } else drawContent()
}

/** What a window draws itself (the edge of a card), or has no place for: out of sight while the window stands for the element. */
internal fun Modifier.goneInWindow(key: String, anchor: HeroAnchor, hero: HeroState): Modifier = drawWithContent {
    if (hero.window.taking || !hero.window.stands(key, anchor)) drawContent()
}

/** What is pressed goes down as far as the window starts from, and is let be once the window stands for it. */
@Composable
internal fun Modifier.pressBeforeWindow(key: String, hero: HeroState, row: Boolean = false): Modifier {
    val still = remember(key, hero) { { hero.window.stands(key) && !hero.window.taking } }
    val playlist = remember(key) { com.ikko.aura.viewmodel.PlaylistPagePrewarm.idOf(key) }
    return (if (playlist == null) this else warmsPlaylistPage(playlist)).pressed(row, still)
}

/** Only watches the touch: the click, the long press and the scroll are as they were. */
@Composable
private fun Modifier.warmsPlaylistPage(id: Long): Modifier {
    val context = LocalContext.current.applicationContext
    return pointerInput(id) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            com.ikko.aura.viewmodel.PlaylistPagePrewarm.warm(context, id)
        }
    }
}

@Composable
private fun Modifier.pressed(row: Boolean, still: () -> Boolean): Modifier {
    return if (row) pressScale(
        PRESSED_BEFORE_WINDOW, highlightAlpha = LIST_ROW_PRESS_ALPHA, highlightRadius = LIST_ROW_PRESS_RADIUS,
        highlightOutset = 8.dp, highlightInsetY = 2.dp, still = still,
    ) else pressScale(PRESSED_BEFORE_WINDOW, still = still)
}

/** Under the pages, and over the background they lie on: the colours of a page that slides in (see [PageWindow.slideGround]). */
@Composable
internal fun SlideGround(hero: HeroState) {
    val window = hero.window
    if (!hero.windowed || !window.slides || !window.moving || !window.slideTinted) return
    Box(Modifier.fillMaxSize().graphicsLayer { }.drawBehind { window.run { slideGround() } })
}

/** The page a window opens over, or its header: it steps back, as one picture. */
internal fun Modifier.behindWindow(window: PageWindow, onePicture: Boolean, search: Boolean = false): Modifier =
    this then BehindWindowElement(window, onePicture, search)

private data class BehindWindowElement(val window: PageWindow, val onePicture: Boolean, val search: Boolean) : androidx.compose.ui.node.ModifierNodeElement<BehindWindowNode>() {
    override fun create() = BehindWindowNode(window, onePicture, search)
    override fun update(node: BehindWindowNode) {
        node.window = window
        node.onePicture = onePicture
        node.search = search
    }
    override fun androidx.compose.ui.platform.InspectorInfo.inspectableProperties() { name = "behindWindow" }
}

private class BehindWindowNode(var window: PageWindow, var onePicture: Boolean, var search: Boolean) : MotionNode() {
    override fun moving(): Boolean = window.moving && window.overSearch == search

    override fun GraphicsLayer.motion() {
        if (onePicture) window.behind = this
        val slides = window.slides
        scale(if (slides) 1f else window.behindScale())
        translationX = if (slides) window.slidUnder() else 0f
        // Its header too: made smaller by its parent, a glass is worked out again at every size.
        composited(CompositingStrategy.Offscreen)
    }
}

/** Whether [page] is neither the window's own nor the one [under] it. As long as that one is not known, nothing is put out of sight. */
internal fun furtherBack(page: Any, own: Any?, under: Any?): Boolean = under != null && page !== own && page !== under
