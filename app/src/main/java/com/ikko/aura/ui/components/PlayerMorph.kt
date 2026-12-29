package com.ikko.aura.ui.components

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.spring
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The mini player morphing into the full-screen player and landing back into it.
 *
 * Designed from the motion mockup (`wisp-lecteur-ouverture-fermeture.mp4`) and adapted cleanly to
 * the Mind One Pro (96 Hz, 1080x1240, 10 dp bottom gap under the floating pill):
 *
 *  - Opening: the pill's glass dissolves cleanly into the album's rich color (30 ms, zero alpha dip),
 *    then expands seamlessly in one continuous frame loop. The cover grows anchored to the card's top edge so artwork is never sliced in half.
 *  - Closing: one spring from the top to the mini player and past it: the little it goes past is the landing, a soft
 *    elastic squash that stays strictly inside the screen bounds (never clipping the pill
 *    or artist text below the bottom edge), and dissolves back into the live glass pill as it settles.
 *
 * The two ways are those of Apple Music, read off a film of it frame by frame (four openings, four closes), and what Apple says of this very player
 * (WWDC 2018, "Designing Fluid Interfaces"): a tap has no momentum, so nothing is overshot; a swipe down has some, so it lands at 80 % damping.
 */
object PlayerMorph {
    /** A rounded rectangle, in px of the window. */
    data class Frame(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val radius: Float,
        /** The two lower corners' radius: the screen's own once the card stands on the screen's foot. */
        val bottomRadius: Float = radius,
    ) {
        val width: Float get() = (right - left).coerceAtLeast(1f)
        val height: Float get() = (bottom - top).coerceAtLeast(1f)
    }

    /** How far the card is from the pill (0) to the full screen (1), from its top edge [edge] and the pill's [restEdge]. */
    fun progress(edge: Float, restEdge: Float): Float =
        if (restEdge <= 0f) 1f else (1f - edge / restEdge).coerceIn(0f, 1f)

    private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

    /**
     * Maximum safe vertical drop (in px) during the closing landing bounce so the pill and its text
     * never clip below the bottom edge of the screen.
     */
    fun safeLandingDropPx(pillBottom: Float, screenHeight: Float): Float {
        val desired = LANDING_DROP_FRACTION * screenHeight
        val room = (screenHeight - pillBottom).coerceAtLeast(0f)
        return if (room > 1f) min(desired, room * 0.85f) else min(desired, screenHeight * 0.008f)
    }

    /** Shared horizontal squash factor during the closing landing bounce (applied identically to card, travellers, and glass pill). */
    fun landingScaleX(landing: Float): Float = 1f - (landing * LANDING_SCALE_X).coerceIn(-0.06f, 0.06f)

    /** Shared vertical squash factor during the closing landing bounce (applied identically to card, travellers, and glass pill). */
    fun landingScaleY(landing: Float): Float = 1f - (landing * LANDING_SCALE_Y).coerceIn(-0.05f, 0.05f)

    /**
     * The card's rounded frame at [p] (0 = pill, 1 = full screen), with generous rounded corners in flight
     * and a bounded elastic landing squash/drop when [landing] != 0.
     */
    fun frame(p: Float, pill: Frame, screenWidth: Float, screenHeight: Float, screenRadius: Float, landing: Float = 0f): Frame {
        val clampedP = p.coerceIn(0f, 1f)
        val baseLeft = mix(pill.left, 0f, clampedP)
        val baseTop = mix(pill.top, 0f, clampedP)
        val baseRight = mix(pill.right, screenWidth, clampedP)
        // The foot joins the screen's foot early (by FOOT_JOIN_P) and slows into it: on the straight line it closed the last pixels of a
        // ~25 px strip at the very end of the long arrival, and the strip of the page under it was seen to shut at once.
        val footP = footProgress(clampedP)
        val baseBottom = mix(pill.bottom, screenHeight, footP)
        // Generous rounded corners mid-flight (like the mockup), easing cleanly from pill.radius to screenRadius.
        val baseRadius = mix(pill.radius, screenRadius, clampedP)
        val flightRadius = max(pill.radius * 1.55f, screenRadius)
        val midArc = sin(clampedP * PI).toFloat().coerceIn(0f, 1f)
        val radius = baseRadius + midArc * (flightRadius - baseRadius).coerceAtLeast(0f)
        // Keep all 4 corners at a single uniform radius so Android HWUI uses its zero-cost hardware
        // RenderNode.setOutline(RoundRect) clip path instead of falling back to a full-screen Path stencil
        // mask twice per frame (NowPlayingScreen + MorphTravellers, ~8-10 ms on Mali GPU).
        val bottomRadius = radius
        if (landing == 0f) {
            return Frame(baseLeft, baseTop, baseRight, baseBottom, radius, bottomRadius)
        }
        val drop = landing * safeLandingDropPx(pill.bottom, screenHeight)
        val sx = landingScaleX(landing)
        val sy = landingScaleY(landing)
        val cx = (baseLeft + baseRight) * 0.5f
        val cy = (baseTop + baseBottom) * 0.5f + drop
        val hw = (baseRight - baseLeft) * 0.5f * sx
        val hh = (baseBottom - baseTop) * 0.5f * sy
        val bottom = (cy + hh).coerceAtMost(screenHeight)
        val top = bottom - hh * 2f
        return Frame(
            left = cx - hw,
            top = top,
            right = cx + hw,
            bottom = bottom,
            radius = radius,
            bottomRadius = bottomRadius,
        )
    }

    /** Where in the opening the card's foot is on the screen's foot. */
    const val FOOT_JOIN_P = 0.4f

    /** How far the foot has gone to the screen's foot at [p]: an ease-out to [FOOT_JOIN_P], then there. */
    fun footProgress(p: Float): Float {
        val t = (p / FOOT_JOIN_P).coerceIn(0f, 1f)
        val r = 1f - t
        return 1f - r * r * r
    }

    /** Smooth glass-to-album-color takeover at the pill before the card expands. */
    const val COLOR_MS = 30

    /** Smooth album-color-to-glass return starting immediately at landing impact so glass blooms during the bounce. */
    const val UNCOLOR_MS = 110

    /** Subtle landing drop as a fraction of screen height (~24 px on 1240 px, clamped to available bottom gap). */
    private const val LANDING_DROP_FRACTION = 0.022f
    private const val LANDING_SCALE_X = 0.030f
    private const val LANDING_SCALE_Y = 0.025f

    /** Over the four openings of the film: 330, 340, 340, 330. The four closes: 322 in the middle. */
    private const val STIFFNESS = 335f
    private const val CLOSE_DAMPING = 0.8f

    /**
     * The speed the close leaves at, in screen heights a second: the finger's own, between the film's usual one and its fastest. Left at
     * the finger's speed alone, which is hardly known when the swipe begins, the close set off slowly.
     */
    const val CLOSE_SLOWEST = 3.85f
    const val CLOSE_FASTEST = 5f

    /** The close is taken as begun two frames before: those it waited for the glass under the card to be drawn at rest. */
    const val CLOSE_HEAD_START_NS = 22_000_000L

    /** Both ways are taken as begun one frame before they are first drawn: the first picture already moves. */
    const val HEAD_START_NS = 11_000_000L

    /** The opening let go by a finger, which hands on its speed. */
    fun openSpringSpec(): AnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = STIFFNESS, visibilityThreshold = 0.0015f)

    /**
     * How far the opening is, [ns] after it began from rest. Worked out here, and not by the library's spring: that one counts in whole
     * milliseconds, and at a picture every 11.04 ms its steps were uneven.
     */
    fun openAt(ns: Long): Float {
        val wt = kotlin.math.sqrt(STIFFNESS.toDouble()) * ns.coerceAtLeast(0L) / 1e9
        return (1.0 - (1.0 + wt) * kotlin.math.exp(-wt)).toFloat()
    }

    /** The opening is there: less than a pixel is left. */
    const val OPEN_NS = 520_000_000L

    /** Where the closing card is, [ns] after it left [from] for [to] at [velocity], all in screen heights. It goes a little past [to]. */
    fun closeAt(from: Float, to: Float, velocity: Float, ns: Long): Float {
        val w = kotlin.math.sqrt(STIFFNESS.toDouble())
        val t = ns.coerceAtLeast(0L) / 1e9
        val wd = w * kotlin.math.sqrt(1.0 - CLOSE_DAMPING * CLOSE_DAMPING)
        val x0 = (from - to).toDouble()
        val b = (velocity + CLOSE_DAMPING * w * x0) / wd
        return (to + kotlin.math.exp(-CLOSE_DAMPING * w * t) * (x0 * kotlin.math.cos(wd * t) + b * kotlin.math.sin(wd * t))).toFloat()
    }

    /** The close is at rest: less than a pixel is left. */
    const val CLOSE_NS = 500_000_000L

    /** The landing (see [frame]) of a card gone [past] px beyond the mini player: at the same speed at first, then held back, so that it stays on the screen. */
    fun landingOf(past: Float, pillBottom: Float, screenHeight: Float): Float {
        val room = safeLandingDropPx(pillBottom, screenHeight)
        if (past <= 0f || room <= 0f) return 0f
        val x = past / room
        return x / (1f + 0.4f * x)
    }

    /**
     * Exact press swell of WispJelly (CONTROL_LIFT_DP = 4 dp), faded smoothly to 1.0 over the first 30%
     * of the card's rise so the emerging album card and MorphTravellers align 0.0 px with the jellied pill.
     */
    fun jellyScale(press: Float, pillWidth: Float, pillHeight: Float, density: Float, p: Float): Float {
        if (press <= 0.001f || p >= 0.30f) return 1f
        val weight = 1f - (p / 0.30f).coerceIn(0f, 1f)
        // The mini player's own swell (capped across a wide control since c25c4d69): a copy of the old 4 dp on its height grew the card
        // twice as much as the pill, and its cover was seen off its place at the start of the opening.
        return 1f + press * weight * jellySwellDelta(pillWidth, pillHeight, density)
    }

    /** Scales [frame] around its own center by [s] (used to mirror WispJelly's press swell cleanly). */
    fun scaleFrame(frame: Frame, s: Float): Frame {
        if (kotlin.math.abs(s - 1f) < 0.0005f) return frame
        val cx = (frame.left + frame.right) * 0.5f
        val cy = (frame.top + frame.bottom) * 0.5f
        val hw = frame.width * 0.5f * s
        val hh = frame.height * 0.5f * s
        return Frame(cx - hw, cy - hh, cx + hw, cy + hh, frame.radius * s, frame.bottomRadius * s)
    }

    /** Hardware-accelerated round-rect clip shape (Outline.Rounded uses RenderNode.setOutline directly, avoiding slow Path clip). */
    class RoundedFrameShape(private val frame: Frame) : androidx.compose.ui.graphics.Shape {
        override fun createOutline(
            size: androidx.compose.ui.geometry.Size,
            layoutDirection: androidx.compose.ui.unit.LayoutDirection,
            density: androidx.compose.ui.unit.Density,
        ): androidx.compose.ui.graphics.Outline =
            androidx.compose.ui.graphics.Outline.Rounded(
                androidx.compose.ui.geometry.RoundRect(
                    frame.left,
                    frame.top,
                    frame.right,
                    frame.bottom,
                    topLeftCornerRadius = androidx.compose.ui.geometry.CornerRadius(frame.radius, frame.radius),
                    topRightCornerRadius = androidx.compose.ui.geometry.CornerRadius(frame.radius, frame.radius),
                    bottomRightCornerRadius = androidx.compose.ui.geometry.CornerRadius(frame.bottomRadius, frame.bottomRadius),
                    bottomLeftCornerRadius = androidx.compose.ui.geometry.CornerRadius(frame.bottomRadius, frame.bottomRadius),
                ),
            )
    }

    fun travelProgress(p: Float): Float = p.coerceIn(0f, 1f)

    /**
     * Play & Next icons also follow [p] 1:1 with the cover and text so the whole mini-player content
     * moves as one cohesive physical unit on open and close.
     */
    fun iconTravelProgress(p: Float): Float = p.coerceIn(0f, 1f)

    /**
     * Where the copies give way to the player's own title, artist, play and next: in one frame, not a cross-fade. Two half-seen copies
     * a few pixels apart were the words seen merging; at 0.998 a copy riding 1:1 is under a pixel from its place, and swapping the two
     * there shows nothing.
     */
    const val HANDOVER_P = 0.998f

    private fun smoothstep(from: Float, to: Float, x: Float): Float {
        val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** Visibility of the player's own controls/content (used for handover timing and tests). */
    fun reveal(p: Float, closing: Boolean): Float =
        if (closing) smoothstep(0.88f, 0.96f, p) else smoothstep(0.92f, 0.96f, p)

    /**
     * Visibility of the player's own controls that do not travel (progress bar, timestamps, ☆ / ⋯, shuffle / previous / repeat):
     * stays clear inside the compact mini-player pill so extra buttons never ghost over the pill's own content, then blooms in
     * smoothly once the card has room, already locked on the exact rows of Title/Artist and Play/Next.
     */
    fun chromeReveal(p: Float, @Suppress("UNUSED_PARAMETER") closing: Boolean): Float =
        smoothstep(0.24f, 0.76f, p)

    /**
     * Their rise and growth into place (0 below and smaller, 1 settled): on the cover's own curve, to the end, so they slide in and
     * slow down into place as play and the title do, rather than being settled at a third of the way and stopping short.
     */
    fun chromeMotion(p: Float): Float = p.coerceIn(0f, 1f)

    /** The artist's size in the full-screen player, in design px (the title is 60): read by the player and by the travelling artist. */
    const val PLAYER_ARTIST_SIZE = 46f

    /** How much higher the artist is drawn under the title in the full-screen player, design px (Apple Music's close setting). */
    const val NAMES_CLOSER = 14f

    /** The extra lift of an artist written in another script than Latin, Greek or Cyrillic ([artistNeedsLift]), design px. */
    const val ARTIST_SCRIPT_LIFT = 5f

    /**
     * Whether the artist's line is lifted a little more: written (in part) in another script than Latin, Greek or Cyrillic. Measured,
     * 多田葵 reaches the height of the Latin capitals but its weight sits low, and it read further from the title than the others.
     */
    fun artistNeedsLift(artist: String): Boolean = !closeSet(artist)

    private fun closeSet(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            when (Character.UnicodeScript.of(cp)) {
                Character.UnicodeScript.LATIN, Character.UnicodeScript.GREEK, Character.UnicodeScript.CYRILLIC,
                Character.UnicodeScript.COMMON, Character.UnicodeScript.INHERITED -> Unit
                else -> return false
            }
            i += Character.charCount(cp)
        }
        return true
    }

    /** Where a control of the player is moved and how much it is scaled while the card grows: see [chromePlace]. */
    data class ChromePlace(val dx: Float, val dy: Float, val scale: Float)

    /**
     * How small a control that does not travel starts, against its size in the player: the title's own start (the mini player's 17 sp
     * against the player's ~22), so the controls grow as the title does and are never a miniature beside it.
     */
    const val CHROME_START_SCALE = 0.78f

    /**
     * A control that does not travel (its centre at [x], [y] in the full-screen player of [width] × [height]) carried by the card [card]
     * at progress [p]: kept in its place between the card's top and foot (so the controls rise with it, in their order), on its own side
     * (the card's edges, not its centre: the star and ⋯ do not slide sideways against the title), and grown as the title grows.
     */
    fun chromePlace(x: Float, y: Float, card: Frame, width: Float, height: Float, p: Float): ChromePlace {
        if (width <= 0f || height <= 0f) return ChromePlace(0f, 0f, 1f)
        val sy = ((card.bottom - card.top) / height).coerceIn(0f, 1f)
        val sx = ((card.right - card.left) / width).coerceIn(0f, 1f)
        val scale = CHROME_START_SCALE + (1f - CHROME_START_SCALE) * p.coerceIn(0f, 1f)
        return ChromePlace(card.left + x * sx - x, card.top + y * sy - y, scale)
    }

    /**
     * Anchored placement for non-travelling player controls (`☆`, `⋯`, seek bar, `Shuffle`, `Previous`, `Repeat`):
     * locks each control's vertical travel strictly to the travelling [TITLE]/[ARTIST] row (`u = 0`) and [PLAY] row (`u = 1`)
     * so siblings on the same horizontal line stay 0.0 px aligned throughout the entire open and close morph.
     */
    fun chromePlaceAnchored(
        x: Float,
        y: Float,
        card: Frame,
        width: Float,
        height: Float,
        p: Float,
        playerTopY: Float,
        pillTopY: Float,
        playerBotY: Float,
        pillBotY: Float,
    ): ChromePlace {
        if (width <= 0f || height <= 0f) return ChromePlace(0f, 0f, 1f)
        val clampedP = p.coerceIn(0f, 1f)
        val sx = ((card.right - card.left) / width).coerceIn(0f, 1f)
        val dx = card.left + x * sx - x
        val scale = CHROME_START_SCALE + (1f - CHROME_START_SCALE) * clampedP
        val span = playerBotY - playerTopY
        val startY = if (span > 1f) {
            val u = ((y - playerTopY) / span).coerceIn(-0.5f, 1.5f)
            pillTopY + (pillBotY - pillTopY) * u
        } else {
            card.top + y * ((card.bottom - card.top) / height).coerceIn(0f, 1f)
        }
        val curY = startY + (y - startY) * clampedP
        return ChromePlace(dx, curY - y, scale)
    }

    /** Parallax factor keeping the full-bleed cover centered above the title with zero top gap and zero overlap over controls. */
    const val COVER_PARALLAX = 0.62f

    /** Vertical shift of [PlayerCoverGround] inside the morphing card at card top [cardTop]. */
    fun coverTranslationY(cardTop: Float): Float = cardTop * COVER_PARALLAX

    /**
     * Visibility of the 4 travelling destination anchors (TITLE, ARTIST, PLAY, NEXT): swapped with the copies in one frame at
     * [HANDOVER_P], so the words are never seen twice.
     */
    fun handoverAlpha(p: Float, closing: Boolean): Float =
        if (p >= HANDOVER_P) 1f else 0f

    /** Visibility of the travelling copies: stays at 1.0 until HeroPanel is opaque underneath, then dissolves cleanly. */
    fun travellerAlpha(p: Float, closing: Boolean): Float =
        if (p >= HANDOVER_P) 0f else 1f

    /** Visibility of the mini player's small album thumbnail inside the morphing card (overlaps [coverAlpha] so artwork never goes blank). */
    fun artAlpha(p: Float): Float = 1f - smoothstep(0.06f, 0.36f, p)

    /** Visibility of the full-bleed cover ground inside the morphing card (enters smoothly while the pill thumbnail fades out). */
    fun coverAlpha(p: Float): Float = smoothstep(0.06f, 0.42f, p)
}
