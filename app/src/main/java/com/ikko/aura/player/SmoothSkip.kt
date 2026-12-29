package com.ikko.aura.player

import android.os.SystemClock
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.ikko.aura.player.smart.AutomixSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The descent of the volume before a change of song. Used for unit tests and proportional scaling.
 */
internal object SkipFade {
    const val DOWN_MS = 60L

    fun descentMs(volume: Float): Long = (DOWN_MS * volume.coerceIn(0f, 1f)).toLong()
}

/**
 * Hardware-mixer (`ExoPlayer.volume`) smooth transition on manual track skips (used for streamed
 * tracks, large queues, spam, or whenever 2-deck quick-skip isn't used).
 *
 * Driving `ExoPlayer.volume` (downstream of Android's ~200 ms AudioTrack ring buffer) guarantees
 * the fade-out is genuinely heard at the speaker before ExoPlayer flushes the old track, and the
 * fade-in begins only once `isPlaying` is true on the incoming track.
 */
class SmoothSkip(
    private val scope: CoroutineScope,
    private val player: () -> ExoPlayer,
    /** True while [CrossfadeController] owns the volume: this class steps aside cleanly. */
    private val crossfadeBusy: () -> Boolean,
) {
    private var job: Job? = null
    private var goingDown = false
    private var risingNewQueue = false
    private var lastSkipAtMs = 0L

    /** True while [SmoothSkip] is actively ramping volume. */
    val isActive: Boolean get() = job?.isActive == true

    /** True while [onNewQueue] is waiting for playback to start and ramping up cleanly. */
    val isRisingNewQueue: Boolean get() = risingNewQueue && job?.isActive == true

    private fun riseMs(): Long = RISE_MS

    /** Carries out [action] (the change of track itself), faded on the hardware mixer when enabled. */
    fun run(action: () -> Unit) {
        val p = player()
        val enabled = AutomixSettings.smoothSkipEnabled.value && !crossfadeBusy() && (p.isPlaying || goingDown)
        if (!enabled) {
            cancel(restoreVolume = true)
            action()
            return
        }

        val now = SystemClock.elapsedRealtime()
        val isSpam = goingDown || (now - lastSkipAtMs < SPAM_WINDOW_MS)
        lastSkipAtMs = now

        if (isSpam) {
            // Instant track switch on spam with a crisp anti-click rise so zapping stays 0 ms responsive.
            job?.cancel()
            job = null
            goingDown = false
            p.volume = 0f
            action()
            fadeInAfterReady(p, ANTI_CLICK_MS)
            return
        }

        job?.cancel()
        goingDown = true
        job = scope.launch {
            val from = p.volume.coerceIn(0f, 1f)
            val descent = (HARDWARE_DESCENT_MS * from).toLong().coerceAtLeast(30L)
            if (!ramp(p, from, 0f, descent)) {
                goingDown = false
                job = null
                return@launch
            }
            p.volume = 0f
            goingDown = false
            action()
            waitPlayingAndRise(p, riseMs())
            job = null
        }
    }

    /** Smooths the start of a newly loaded queue (`setMediaItems`) with 0 ms pre-delay. */
    fun onNewQueue() {
        val p = player()
        job?.cancel()
        job = null
        goingDown = false
        if (AutomixSettings.smoothSkipEnabled.value && !crossfadeBusy()) {
            p.volume = 0f
            risingNewQueue = true
            fadeInAfterReady(p, NEW_QUEUE_RISE_MS)
        } else if (!crossfadeBusy()) {
            risingNewQueue = false
            p.volume = 1f
        }
    }

    fun cancel(restoreVolume: Boolean = false) {
        job?.cancel()
        job = null
        goingDown = false
        risingNewQueue = false
        if (restoreVolume && !crossfadeBusy()) {
            player().volume = 1f
        }
    }

    private fun fadeInAfterReady(p: ExoPlayer, ms: Long) {
        job?.cancel()
        job = scope.launch {
            waitPlayingAndRise(p, ms)
            risingNewQueue = false
            job = null
        }
    }

    private suspend fun waitPlayingAndRise(p: ExoPlayer, ms: Long) {
        val waitStart = SystemClock.elapsedRealtime()
        while (!p.isPlaying && p.playWhenReady && p.playbackState != Player.STATE_IDLE && p.playbackState != Player.STATE_ENDED) {
            if (crossfadeBusy() || player() !== p) return
            if (SystemClock.elapsedRealtime() - waitStart > WAIT_PLAYING_TIMEOUT_MS) break
            delay(FRAME_MS)
        }
        if (crossfadeBusy() || player() !== p) return
        if (!p.playWhenReady) {
            p.volume = 1f
            return
        }
        ramp(p, 0f, 1f, ms)
        if (!crossfadeBusy() && player() === p) p.volume = 1f
    }

    private suspend fun ramp(p: ExoPlayer, from: Float, to: Float, ms: Long): Boolean {
        if (ms <= 0L) {
            p.volume = to
            return true
        }
        val start = SystemClock.elapsedRealtime()
        while (true) {
            if (crossfadeBusy() || player() !== p) return false
            val t = ((SystemClock.elapsedRealtime() - start).toFloat() / ms).coerceIn(0f, 1f)
            p.volume = PausePlayFadeCurve.perceptual(from, to, t)
            if (t >= 1f) return true
            delay(FRAME_MS)
        }
    }

    private companion object {
        const val FRAME_MS = 8L
        const val HARDWARE_DESCENT_MS = 90L
        const val RISE_MS = 85L
        const val SPAM_WINDOW_MS = 260L
        const val ANTI_CLICK_MS = 35L
        const val NEW_QUEUE_RISE_MS = 55L
        const val WAIT_PLAYING_TIMEOUT_MS = 2_000L
    }
}
