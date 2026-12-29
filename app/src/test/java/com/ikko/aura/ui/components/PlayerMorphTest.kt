package com.ikko.aura.ui.components

import androidx.compose.animation.core.VectorConverter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerMorphTest {
    private val pill = PlayerMorph.Frame(left = 30f, top = 1045f, right = 1050f, bottom = 1205f, radius = 40f)
    private val w = 1080f
    private val h = 1240f
    private val screenRadius = 48f

    private fun f(p: Float, landing: Float = 0f) = PlayerMorph.frame(p, pill, w, h, screenRadius, landing)

    @Test fun frameAtZeroIsThePill() = assertEquals(pill, f(0f))

    @Test fun frameAtOneIsTheScreen() = assertEquals(PlayerMorph.Frame(0f, 0f, w, h, screenRadius), f(1f))

    @Test fun frameMidwayMixesEverySideWithGenerousCorners() {
        val m = f(0.5f)
        assertEquals(15f, m.left, 0.01f)
        assertEquals(522.5f, m.top, 0.01f)
        assertEquals(1065f, m.right, 0.01f)
        // The foot is on the screen's foot by then (FOOT_JOIN_P): no strip of the page left under the card.
        assertEquals(h, m.bottom, 0.01f)
        // Mid-flight corners stay generously rounded (larger than both endpoints' average).
        assertTrue("mid radius ${m.radius}", m.radius >= pill.radius * 1.4f)
    }

    @Test fun landingDropsSquashesAndNeverClipsOffScreen() {
        val l = f(0f, landing = 1f)
        assertTrue("top drops", l.top > pill.top)
        assertTrue("bottom drops", l.bottom > pill.bottom)
        assertTrue("bottom stays strictly inside screen: ${l.bottom} <= $h", l.bottom <= h)
        assertTrue("subtle vertical squash", l.height < pill.height)
        assertTrue("subtle horizontal narrowing", l.left > pill.left && l.right < pill.right)
    }

    /** The top of Apple Music's card on the film, as what is left of its way, every 1/60 s from the first picture it had moved on. */
    private val filmed = listOf(0.988f, 0.920f, 0.833f, 0.713f, 0.608f, 0.507f, 0.416f, 0.338f, 0.270f, 0.216f, 0.172f, 0.133f, 0.105f)

    @Test fun theOpeningIsThatOfTheFilm() {
        val first = (0..30).minByOrNull { ms -> kotlin.math.abs(1f - PlayerMorph.openAt(ms * 1_000_000L) - filmed[0]) }!! * 1_000_000L
        filmed.forEachIndexed { i, left -> assertEquals("picture $i", left, 1f - PlayerMorph.openAt(first + i * 16_666_667L), 0.03f) }
    }

    @Test fun theLandingStartsAtTheSpeedOfTheFallAndStaysOnTheScreen() {
        val room = PlayerMorph.safeLandingDropPx(1215f, 1240f)
        assertEquals(1f, PlayerMorph.landingOf(1f, 1215f, 1240f) * room, 0.03f)
        assertEquals(0f, PlayerMorph.landingOf(0f, 1215f, 1240f), 0f)
        assertEquals(0f, PlayerMorph.landingOf(-5f, 1215f, 1240f), 0f)
        for (speed in listOf(0f, 2f, PlayerMorph.CLOSE_FASTEST)) for (from in listOf(0f, 0.3f, 0.6f)) {
            val deepest = (0L..500L).maxOf { PlayerMorph.closeAt(from, 0.85f, speed, it * 1_000_000L) - 0.85f } * 1240f
            assertTrue("$from at $speed: $deepest", PlayerMorph.landingOf(deepest, 1215f, 1240f) * room < 25f)
        }
    }

    @Test fun revealAndCoverAlphaAreSmoothAndOrdered() {
        assertEquals(0f, PlayerMorph.reveal(0.70f, closing = false), 0.0001f)
        assertEquals(1f, PlayerMorph.reveal(1f, closing = false), 0.0001f)
        assertEquals(0f, PlayerMorph.coverAlpha(0.06f), 0.0001f)
        assertEquals(1f, PlayerMorph.coverAlpha(0.45f), 0.0001f)
        assertEquals(1f, PlayerMorph.artAlpha(0f), 0.0001f)
        assertEquals(0f, PlayerMorph.artAlpha(0.36f), 0.0001f)
        // Continuous artwork overlap: never a dark empty card mid-flight.
        for (i in 0..100) {
            val p = i / 100f
            assertTrue("artwork dip at p=$p", PlayerMorph.artAlpha(p) + PlayerMorph.coverAlpha(p) >= 0.80f)
        }
        assertEquals(1f, PlayerMorph.travellerAlpha(0.50f, closing = false), 0.0001f)
        assertEquals(0f, PlayerMorph.travellerAlpha(1.0f, closing = false), 0.0001f)
        // On the cover's own curve, 1:1.
        assertEquals(0.50f, PlayerMorph.travelProgress(0.50f), 0.0001f)
        assertEquals(0.92f, PlayerMorph.iconTravelProgress(0.92f), 0.0001f)
        // Swapped in one frame, never two copies seen together.
        for (p in listOf(0.5f, 0.99f, 0.997f, 0.998f, 1f)) for (closing in listOf(false, true)) {
            assertEquals(1f, PlayerMorph.handoverAlpha(p, closing) + PlayerMorph.travellerAlpha(p, closing), 0.0001f)
        }
        assertEquals(1f, PlayerMorph.travellerAlpha(0.997f, closing = false), 0.0001f)
        assertEquals(1f, PlayerMorph.handoverAlpha(0.998f, closing = false), 0.0001f)
    }

    @Test fun progressFromTheEdge() {
        assertEquals(0f, PlayerMorph.progress(0.86f, 0.86f), 0.0001f)
        assertEquals(1f, PlayerMorph.progress(0f, 0.86f), 0.0001f)
        assertEquals(0.5f, PlayerMorph.progress(0.43f, 0.86f), 0.0001f)
    }

    @Test
    fun theOpeningGathersSpeedThenSlowsAndNeverGoesPast() {
        fun at(ms: Long) = PlayerMorph.openAt(ms * 1_000_000L)
        val steps = (0 until 60).map { at((it + 1) * 10L) - at(it * 10L) }
        val fastest = steps.indices.maxByOrNull { steps[it] }!!
        assertTrue("first ${steps[0]}", steps[0] < 0.035f)
        assertTrue("fastest at $fastest", fastest in 2..7)
        for (i in 0 until fastest) assertTrue(steps[i + 1] >= steps[i])
        for (i in fastest until steps.lastIndex) assertTrue(steps[i + 1] <= steps[i] + 1e-6f)
        for (ms in 0L..900L step 10L) assertTrue(at(ms) <= 1f)
        // Nothing of it is left to jump when it is called done: under a pixel of the way.
        assertTrue((1f - PlayerMorph.openAt(PlayerMorph.OPEN_NS)) * 1054f < 1f)
    }

    /** Once let go, the film's card is half down at 67 ms, nine tenths at 150 and there (98 %) at 183. */
    @Test
    fun theCloseIsAsQuickAsTheFilmOnceLetGo() {
        for (v in listOf(PlayerMorph.CLOSE_SLOWEST, PlayerMorph.CLOSE_FASTEST)) {
            fun reach(part: Float) = (0L..500L).first { PlayerMorph.closeAt(0f, 0.85f, v, it * 1_000_000L) >= 0.85f * part }
            assertEquals(67f, reach(0.5f).toFloat(), 8f)
            assertEquals(150f, reach(0.9f).toFloat(), 8f)
            assertEquals(183f, reach(0.98f).toFloat(), 8f)
        }
    }

    @Test
    fun theCloseIsOneMovementALittlePastTheMiniPlayer() {
        val to = 0.85f
        fun at(ms: Long, v: Float = 0f) = PlayerMorph.closeAt(0f, to, v, ms * 1_000_000L)
        assertEquals(0f, at(0L), 1e-6f)
        val there = (0L..500L).first { at(it) >= to }
        assertTrue("there at $there ms", there in 210L..250L)
        // Thrown, it is there sooner, never later.
        assertTrue((0L..500L).first { at(it, PlayerMorph.CLOSE_FASTEST) >= to } < there)
        // One movement: its speed never changes at once, neither at the mini player nor past it.
        val steps = (0L..500L step 10L).map { at(it + 10L) - at(it) }
        for (i in 1 until steps.size) assertTrue("step $i", kotlin.math.abs(steps[i] - steps[i - 1]) < 0.03f)
        assertTrue(kotlin.math.abs(at(PlayerMorph.CLOSE_NS / 1_000_000L) - to) * 1240f < 1f)
        // From there already: it stays.
        assertEquals(to, PlayerMorph.closeAt(to, to, 0f, 100_000_000L), 1e-6f)
    }

    @Test
    fun theCardSwellsExactlyAsTheMiniPlayerDoes() {
        // The iKKO's mini player: 1000 × 150 px at 2.75: its swell is capped across its width (11 dp), not 4 dp on its height.
        val density = 2.75f
        val pill = PlayerMorph.jellyScale(press = 1f, pillWidth = 1000f, pillHeight = 150f, density = density, p = 0f)
        assertEquals(1f + jellySwellDelta(1000f, 150f, density), pill, 1e-5f)
        assertEquals(1f + 11f * density / 1000f, pill, 1e-5f)
    }

    @Test
    fun theOtherControlsRideTheCoversCurveToTheEnd() {
        assertEquals(0f, PlayerMorph.chromeReveal(0.20f, closing = false), 1e-6f)
        assertEquals(0f, PlayerMorph.chromeReveal(0.20f, closing = true), 1e-6f)
        assertEquals(1f, PlayerMorph.chromeReveal(0.80f, closing = false), 1e-6f)
        assertEquals(1f, PlayerMorph.chromeReveal(0.80f, closing = true), 1e-6f)
        var prev = 0f
        for (i in 0..100) {
            val p = i / 100f
            assertEquals(p, PlayerMorph.chromeMotion(p), 1e-6f)
            val a = PlayerMorph.chromeReveal(p, closing = false)
            assertTrue("monotonic at $p", a >= prev - 1e-6f)
            prev = a
        }
    }

    @Test
    fun chromePlaceAnchoredLocksControlsToTheirSiblingRows() {
        val pillTopY = 1135f
        val playerTopY = 880f
        val pillBotY = 1135f
        val playerBotY = 1135f
        for (p in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
            val frame = f(p)
            // ☆ and ⋯ share the Title+Artist row (y = playerTopY): 0.0 px drift from travelling Title+Artist!
            val star = PlayerMorph.chromePlaceAnchored(960f, playerTopY, frame, w, h, p, playerTopY, pillTopY, playerBotY, pillBotY)
            val expectedTitleY = pillTopY + (playerTopY - pillTopY) * p
            assertEquals("star aligned with title at p=$p", expectedTitleY, playerTopY + star.dy, 0.01f)
            // Previous/Shuffle/Repeat share the Play/Next row (y = playerBotY): 0.0 px drift from travelling Play!
            val prevBtn = PlayerMorph.chromePlaceAnchored(320f, playerBotY, frame, w, h, p, playerTopY, pillTopY, playerBotY, pillBotY)
            val expectedPlayY = pillBotY + (playerBotY - pillBotY) * p
            assertEquals("prev aligned with play at p=$p", expectedPlayY, playerBotY + prevBtn.dy, 0.01f)
            // Seek bar sits strictly halfway between Title/Artist and Play/Next on every frame.
            val seekHomeY = (playerTopY + playerBotY) * 0.5f
            val seek = PlayerMorph.chromePlaceAnchored(540f, seekHomeY, frame, w, h, p, playerTopY, pillTopY, playerBotY, pillBotY)
            assertEquals("seek centered between title and play at p=$p", (expectedTitleY + expectedPlayY) * 0.5f, seekHomeY + seek.dy, 0.01f)
        }
        // Cover parallax never creates a gap at card.top and stays centered above the title.
        assertEquals(0f, PlayerMorph.coverTranslationY(0f), 1e-6f)
        assertTrue(PlayerMorph.coverTranslationY(527f) in 250f..400f)
    }

    @Test
    fun theControlsAreLaidIntoTheGrowingCard() {
        val w = 1080f; val h = 1240f
        // Full screen: where they are.
        assertEquals(PlayerMorph.ChromePlace(0f, 0f, 1f), PlayerMorph.chromePlace(540f, 1180f, PlayerMorph.Frame(0f, 0f, w, h, 0f), w, h, 1f))
        // Half way up a card from 620 to the foot: their place in proportion between its top and foot, not moved sideways, and grown
        // as the title grows.
        val half = PlayerMorph.chromePlace(980f, 1180f, PlayerMorph.Frame(0f, 620f, w, h, 0f), w, h, 0.5f)
        assertEquals(620f + 1180f * 0.5f, 1180f + half.dy, 1e-3f)
        assertEquals(0f, half.dx, 1e-3f)
        assertEquals(PlayerMorph.CHROME_START_SCALE + (1f - PlayerMorph.CHROME_START_SCALE) * 0.5f, half.scale, 1e-5f)
        // Their order is kept: a control above another stays above it.
        val star = PlayerMorph.chromePlace(980f, 850f, PlayerMorph.Frame(0f, 620f, w, h, 0f), w, h, 0.5f)
        assertTrue(850f + star.dy < 1180f + half.dy)
    }

    @Test
    fun theCardsFootJoinsTheScreensFootEarlyAndSoftly() {
        val pill = PlayerMorph.Frame(30f, 1055f, 1050f, 1215f, 40f)
        val w = 1080f; val h = 1240f; val screenR = 60f
        fun at(p: Float) = PlayerMorph.frame(p, pill, w, h, screenR)
        assertEquals(1215f, at(0f).bottom, 1e-3f)
        // On the screen's foot by 40 % of the way: no strip left to fill at the end. Its four corners stay alike all along, which is what
        // lets the system clip the card without a mask (~8-10 ms a frame), and within a few pixels of the screen's from there on.
        assertEquals(h, at(PlayerMorph.FOOT_JOIN_P).bottom, 1e-3f)
        for (i in 0..100) assertEquals(at(i / 100f).radius, at(i / 100f).bottomRadius, 1e-3f)
        for (i in 40..100) assertEquals(screenR, at(i / 100f).bottomRadius, 4f)
        assertEquals(h, at(0.7f).bottom, 1e-3f)
        // Softly: it slows into the foot, never jumps, and is always ahead of the old straight line.
        var last = at(0f).bottom
        for (i in 1..40) {
            val p = i / 100f
            val b = at(p).bottom
            assertTrue(b >= last)
            assertTrue(b >= 1215f + (h - 1215f) * p - 1e-3f)
            assertTrue("step at $p", b - last < 4f)
            last = b
        }
        assertEquals(PlayerMorph.Frame(0f, 0f, w, h, screenR, screenR), at(1f))
    }
}
