package com.ikko.aura.player

import androidx.media3.common.PlaybackException
import com.ikko.aura.playback.PlaybackRecoveryPolicy
import com.ikko.aura.source.TrackBindings
import com.ikko.aura.playback.TrackResolver
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** The player adopted at a handoff may have failed before anyone was listening to it. */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackRecoveryAttachTest {

    private val scheduler = TestCoroutineScheduler()

    /** The service's scope runs at once (Main.immediate); only what asks for Main waits its turn. */
    private val recovery by lazy {
        val bindings = Proxy.newProxyInstance(
            TrackBindings::class.java.classLoader,
            arrayOf(TrackBindings::class.java),
        ) { _, _, _ -> emptyList<Any>() } as TrackBindings
        PlaybackRecovery(
            TrackResolver(bindings, { null }, resolveContext = Dispatchers.Unconfined),
            PlaybackRecoveryPolicy(),
            CoroutineScope(Dispatchers.Unconfined),
        )
    }

    private val missing = PlaybackException("gone", null, PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND)

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher(scheduler))

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `an error already there is dealt with, but not while attaching`() {
        val failed = FakePlayer("a").apply { error = missing }
        recovery.attach(failed.player)
        assertEquals(0, failed.skips)
        scheduler.advanceUntilIdle()
        assertEquals(1, failed.skips)
    }

    @Test
    fun `an error also reported to the listener is dealt with once`() {
        val failed = FakePlayer("a").apply { error = missing }
        recovery.attach(failed.player)
        recovery.onPlayerError(missing)
        scheduler.advanceUntilIdle()
        assertEquals(1, failed.skips)
    }

    @Test
    fun `nothing is done once the session has moved on`() {
        val failed = FakePlayer("a").apply { error = missing }
        val next = FakePlayer("b")
        recovery.attach(failed.player)
        recovery.attach(next.player)
        scheduler.advanceUntilIdle()
        assertEquals(0, failed.skips + next.skips)
    }

    @Test
    fun `nothing is done if the player no longer carries that error`() {
        val failed = FakePlayer("a").apply { error = missing }
        recovery.attach(failed.player)
        failed.error = null
        scheduler.advanceUntilIdle()
        assertEquals(0, failed.skips)
    }

    @Test
    fun `a healthy player is left alone`() {
        val healthy = FakePlayer("a")
        recovery.attach(healthy.player)
        scheduler.advanceUntilIdle()
        assertEquals(0, healthy.skips)
    }
}
