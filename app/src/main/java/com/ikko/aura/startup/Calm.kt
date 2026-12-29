package com.ikko.aura.startup

import com.ikko.aura.ui.components.AuroraPace
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow

/**
 * Work nobody waits for gives way to the finger: it stops at its next step once the screen is touched, and goes on when the screen has been left alone.
 * Measured on the iKKO: the first artist's page opened after a launch dropped a third of its frames (34 %), and 8 % with nothing running behind it. What
 * ran was not the page's: Home arranging rows already settled at each batch of albums received, and the list of artists decoding its pictures ahead,
 * whose memory then had to be collected while the page moved.
 */
internal object Calm {
    /** Longer than a page takes to open and settle after the touch that opened it. */
    const val QUIET_MS = 1_500L
    private const val LOOK_EVERY_MS = 150L

    fun isCalm(sinceTouchMs: Long, quietMs: Long = QUIET_MS): Boolean = sinceTouchMs >= quietMs

    /** Whether work begun at [startedAt] must give way: only to a touch made since, not to the one it was begun by. */
    fun mustPause(now: Long, startedAt: Long, lastTouchAt: Long, quietMs: Long = QUIET_MS): Boolean =
        lastTouchAt > startedAt && !isCalm(now - lastTouchAt, quietMs)

    suspend fun await(quietMs: Long = QUIET_MS) = awaitSince(startedAt = -1L, quietMs)

    /** As [await], for work the touch that opened its page has just begun: that one does not hold it back. */
    suspend fun awaitSince(startedAt: Long, quietMs: Long = QUIET_MS) {
        while (mustPause(android.os.SystemClock.uptimeMillis(), startedAt, AuroraPace.lastTouchAt, quietMs)) delay(LOOK_EVERY_MS)
    }
}

/**
 * The values of this state, each at once until what is made from them is [settled]; from then on the latest only, [gapMs] after a change and once
 * [calm] returns: what comes in ten batches is then worked out once, while nothing moves.
 */
internal fun <T> StateFlow<T>.whenCalm(gapMs: Long, settled: () -> Boolean, calm: suspend () -> Unit = { Calm.await() }): Flow<T> = flow {
    var first = true
    var last: T? = null
    this@whenCalm.collect {
        if (!first && settled()) {
            delay(gapMs)
            calm()
        }
        val latest = value
        if (first || latest !== last) {
            first = false
            last = latest
            emit(latest)
        }
    }
}
