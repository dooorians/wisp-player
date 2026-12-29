package com.ikko.aura.ui.components

import androidx.compose.animation.core.spring
import androidx.compose.runtime.BroadcastFrameClock
import com.ikko.aura.viewmodel.PlaylistPagePrewarm
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The start of a page's opening: it answers on its first picture, waits for its page where nothing of it is seen, and goes on without a jolt. */
class AnimateAtOnceTest {
    private val way = spring(WindowMath.OPEN_DAMPING, WindowMath.OPEN_STIFFNESS, WindowMath.THRESHOLD)
    private val picture = 11_000_000L

    /** An opening whose page is made after [pictures] of them: where it is on each picture. */
    private fun opening(pictures: Int, kind: WindowKind = WindowKind.Cover): List<Float> = runBlocking {
        val seen = (1..pictures).map { WindowMath.waits(picture * it, kind)[0] }.toMutableList()
        val clock = BroadcastFrameClock()
        val (p, speed) = WindowMath.waits(picture * pictures, kind)
        val run = launch(Dispatchers.Unconfined + clock, CoroutineStart.UNDISPATCHED) { animateAtOnce(p, 1f, speed, way) { v, _ -> seen += v } }
        (0L..900L step 11L).forEach { clock.sendFrame(it * 1_000_000L) }
        run.cancel()
        seen
    }

    @Test fun `it moves on its first picture`() = assertTrue(WindowMath.waits(picture)[0] > 0.01f)

    @Test fun `it never stands still, nor leaves with a jolt, however long its page takes`() {
        for (pictures in 1..11) {
            val steps = (listOf(0f) + opening(pictures)).zipWithNext { a, b -> b - a }
            // Until it is half way there: past that, it slows down to its place.
            val out = steps.take(pictures + 5)
            assertTrue("$pictures: $out", out.all { it > 0.01f })
            assertTrue("$pictures: $out", out.zipWithNext().all { (a, b) -> b - a < 0.04f })
        }
    }

    @Test fun `a folder gathers speed, instead of dragging and then leaving`() {
        val kind = WindowKind.Folder
        for (pictures in 4..8) {
            val steps = (listOf(0f) + opening(pictures, kind)).zipWithNext { a, b -> b - a }
            // Each picture until the page is there goes further than the one before, by more than it did.
            val before = (listOf(0f) + opening(pictures)).zipWithNext { a, b -> b - a }
            assertTrue("$kind $pictures: $steps", steps.take(pictures).drop(1).zipWithNext().all { (a, b) -> b - a > 0.002f })
            // And the spring takes them over with less of a kick.
            assertTrue("$kind $pictures", steps[pictures] / steps[pictures - 1] < before[pictures] / before[pictures - 1] - 0.2f)
        }
    }

    @Test fun `an artist sets off as an album does, its page in time to be shown at once`() {
        for (pictures in 4..8) assertEquals(opening(pictures, WindowKind.Cover), opening(pictures, WindowKind.Round))
        assertTrue(opening(8, WindowKind.Round)[7] <= WindowMath.PAGE_AT_ONCE)
    }

    @Test fun `it arrives when it did, waiting six pictures for its page`() {
        // Where it was on its twelfth picture with OPEN_STIFFNESS = 560f.
        assertEquals(0.542f, opening(6)[11], 0.03f)
        assertEquals(1f, opening(6).last(), 0f)
    }

    @Test fun `a page that comes at once shows no more than it does from one picture to the next`() {
        for (kind in listOf(WindowKind.Cover, WindowKind.Banner, WindowKind.Card, WindowKind.Round, WindowKind.Folder)) {
            val most = opening(6).zipWithNext { a, b -> WindowMath.pageAlpha(kind, b, returning = false) - WindowMath.pageAlpha(kind, a, returning = false) }.max()
            assertTrue("$kind", WindowMath.pageAlpha(kind, WindowMath.PAGE_AT_ONCE, returning = false) <= most + 0.02f)
        }
    }

    @Test fun `a long first picture does not make a sliding page leap`() = runBlocking {
        val clock = BroadcastFrameClock()
        val seen = mutableListOf(0f)
        val slide = spring<Float>(1f, WindowMath.SLIDE_STIFFNESS, WindowMath.SLIDE_THRESHOLD)
        val run = launch(Dispatchers.Unconfined + clock, CoroutineStart.UNDISPATCHED) { animateAtOnce(0f, 1f, 0f, slide, calm = 4) { v, _ -> seen += v } }
        // As it was on the phone: the second picture 24 ms after the first, the third 19 ms on.
        listOf(0L, 24L, 43L, 54L, 65L, 76L, 87L).forEach { clock.sendFrame(it * 1_000_000L) }
        run.cancel()
        assertTrue("$seen", seen.zipWithNext().all { (a, b) -> b - a < 0.13f })
    }

    @Test fun `a long picture is not made up for where every picture goes as far`() = runBlocking {
        val clock = BroadcastFrameClock()
        val seen = mutableListOf<Float>()
        val (p, speed) = WindowMath.waits(picture * 5, WindowKind.Round)
        val run = launch(Dispatchers.Unconfined + clock, CoroutineStart.UNDISPATCHED) { animateAtOnce(p, 1f, speed, way, calm = 6, even = true) { v, _ -> seen += v } }
        listOf(0L, 11L, 33L, 44L, 66L, 77L).forEach { clock.sendFrame(it * 1_000_000L) }
        run.cancel()
        // As if each had come 11 ms after the one before.
        assertTrue("$seen", seen.zip(opening(5, WindowKind.Round).drop(5)).all { (a, b) -> kotlin.math.abs(a - b) < 0.002f })
    }

    @Test fun `the pace is that of the screen, whatever pictures were missed`() {
        val pace = Pace()
        assertEquals(STEP_NS, pace.picture)
        listOf(11L, 22L, 33L, 11L, 1L).forEach { pace.seen(it * 1_000_000L) }
        assertEquals(11_000_000L, pace.picture)
        // A screen that goes over to 60 pictures a second.
        repeat(8) { pace.seen(16_600_000L) }
        assertEquals(16_600_000L, pace.picture)
    }

    @Test fun `only the key of a playlist stands for one`() {
        assertEquals(12L, PlaylistPagePrewarm.idOf("playlist:12"))
        assertEquals(-5L, PlaylistPagePrewarm.idOf("playlist:-5"))
        assertNull(PlaylistPagePrewarm.idOf("album:12"))
        assertNull(PlaylistPagePrewarm.idOf("playlist:"))
    }
}
