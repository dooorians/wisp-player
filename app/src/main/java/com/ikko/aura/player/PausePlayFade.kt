package com.ikko.aura.player

import android.os.SystemClock
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.exp
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Exact Cider-matched hardware-mixer (`ExoPlayer.volume`) curves for Play/Pause, measured
 * directly from Cider (`Cider_QM74OoE5bt.mp4`):
 *
 * - **Pause**: pure exponential dB decay (`k = 4.8` over 220 ms: -5.7 dB at 30 ms, -11.4 dB at
 *   60 ms, -17.2 dB at 90 ms, -23.2 dB at 120 ms, smooth tail to 0 at 220 ms — zero filter
 *   coloration, immediate stop feel).
 * - **Play**: pure 120 ms linear gain ramp (`from -> 1f`: -15.6 dB at 20 ms, -9.5 dB at 40 ms,
 *   -6.0 dB at 60 ms, -3.5 dB at 80 ms, -1.6 dB at 100 ms, 0 dB at 120 ms — crystal clear,
 *   zero filter coloration).
 */
internal object PausePlayFadeCurve {
    const val PAUSE_FADE_MS = 220L
    const val PLAY_FADE_MS = 120L
    const val FADE_MS = PAUSE_FADE_MS
    const val SETTLE_AFTER_PAUSE_MS = 30L
    const val FRAME_MS = 8L
    const val WAIT_PLAYING_TIMEOUT_MS = 2_000L

    fun fadeOutMs(currentVolume: Float): Long =
        (PAUSE_FADE_MS * sqrt(currentVolume.coerceIn(0f, 1f))).toLong()

    fun fadeInMs(currentVolume: Float): Long =
        (PLAY_FADE_MS * (1f - currentVolume.coerceIn(0f, 1f))).toLong()

    /** Smooth perceptual interpolation between [from] and [to] using quadratic loudness scaling. */
    fun perceptual(from: Float, to: Float, fraction: Float): Float {
        val t = fraction.coerceIn(0f, 1f)
        val a = sqrt(from.coerceIn(0f, 1f))
        val b = sqrt(to.coerceIn(0f, 1f))
        val v = a + (b - a) * t
        return (v * v).coerceIn(0f, 1f)
    }

    /**
     * Cider-matched exponential dB pause decay (`k = 4.8`): drops ~11 dB in the first 60 ms
     * (instant stop feel) then glides smoothly to silence over the remaining tail.
     */
    fun exponentialPause(from: Float, fraction: Float): Float {
        val t = fraction.coerceIn(0f, 1f)
        if (t >= 1f) return 0f
        val k = 4.8
        val expNegK = exp(-k)
        val raw = (exp(-k * t) - expNegK) / (1.0 - expNegK)
        return (from * raw.toFloat()).coerceIn(0f, 1f)
    }

    /**
     * Cider-matched Play rise: clean linear gain ramp from [from] to `1f` over 120 ms
     * (matches Cider's measured R1/R4 dB profile within 0.4 dB).
     */
    fun playRise(from: Float, fraction: Float): Float {
        val t = fraction.coerceIn(0f, 1f)
        if (t >= 1f) return 1f
        val start = from.coerceIn(0f, 1f)
        return (start + (1f - start) * t).coerceIn(0f, 1f)
    }

    /**
     * Fast exponential dB decay for outgoing skip tails.
     */
    fun exponentialTail(from: Float, fraction: Float): Float {
        val t = fraction.coerceIn(0f, 1f)
        if (t >= 1f) return 0f
        val k = 5.2
        val raw = (exp(-k * t) - exp(-k)) / (1.0 - exp(-k))
        return (from * raw.toFloat()).coerceIn(0f, 1f)
    }
}

/**
 * Zero-latency Play/Pause micro-fade directly on `ExoPlayer.volume` (hardware AudioTrack mixer,
 * downstream of the ~200 ms PCM ring buffer).
 *
 * - **Pause**: ramps hardware gain smoothly to `0f` starting at `t = 0 ms`, calls `p.pause()`,
 *   waits briefly for AudioTrack to halt, then restores `1f` only if still paused.
 * - **Play**: sets `p.volume = 0f` *before* `p.play()` (so zero buffered audio can leak at 100%),
 *   waits until ExoPlayer reports `isPlaying == true` (playback actually sounding), and *then*
 *   ramps `0f -> 1f` smoothly over 220 ms.
 * - **Spam Play/Pause**: cancels the running coroutine immediately and reverses from the exact
 *   current gain without ever halting playback mid-fade-out.
 * - **Automix & involuntary pauses**: steps aside when [crossfadeBusy] is true; headphones
 *   unplugged / phone calls happen inside ExoPlayer and stop audio in 0 ms.
 */
class PausePlayFade(
    private val scope: CoroutineScope,
    private val player: () -> ExoPlayer,
    private val crossfadeBusy: () -> Boolean,
    private val skipHandlingStart: () -> Boolean = { false },
    private val onStartFade: () -> Unit = {},
) {
    private var job: Job? = null
    private var fadingToPause = false
    private var generation = 0L

    val isActive: Boolean get() = job?.isActive == true
    val isFadingToPause: Boolean get() = fadingToPause && job?.isActive == true

    fun pause() {
        val p = player()
        if (crossfadeBusy()) {
            cancel(restoreVolume = false)
            p.pause()
            return
        }
        if (!p.isPlaying && !fadingToPause && job?.isActive != true) {
            p.pause()
            return
        }
        if (fadingToPause && job?.isActive == true) return
        onStartFade()
        job?.cancel()
        val gen = ++generation
        fadingToPause = true
        job = scope.launch {
            val from = p.volume.coerceIn(0f, 1f)
            val ms = PausePlayFadeCurve.fadeOutMs(from)
            if (ms > 0L && !rampPause(p, from, ms)) {
                if (generation == gen) {
                    fadingToPause = false
                    job = null
                }
                return@launch
            }
            p.volume = 0f
            p.pause()
            fadingToPause = false
            delay(PausePlayFadeCurve.SETTLE_AFTER_PAUSE_MS)
            if (generation == gen && !p.playWhenReady && !p.isPlaying && !crossfadeBusy() && player() === p) {
                p.volume = 1f
            }
            if (generation == gen) job = null
        }
    }

    fun play() {
        val p = player()
        if (crossfadeBusy() || skipHandlingStart()) {
            cancel(restoreVolume = false)
            p.play()
            return
        }
        val wasFadingOut = fadingToPause
        onStartFade()
        job?.cancel()
        job = null
        fadingToPause = false
        val gen = ++generation

        if (wasFadingOut && p.playWhenReady) {
            // Reversing mid-fade-out: playback never stopped, climb smoothly back from current gain.
            val from = p.volume.coerceIn(0f, 1f)
            val ms = PausePlayFadeCurve.fadeInMs(from)
            job = scope.launch {
                try {
                    if (ms > 0L) rampPlay(p, from, ms)
                } finally {
                    if (generation == gen) {
                        if (!fadingToPause && !crossfadeBusy() && player() === p) {
                            p.volume = 1f
                        }
                        job = null
                    }
                }
            }
            return
        }

        if (p.isPlaying && p.volume >= 0.99f) {
            p.play()
            return
        }

        val startVol = if (!p.isPlaying) 0f else p.volume.coerceIn(0f, 1f)
        p.volume = startVol
        p.play()
        job = scope.launch {
            try {
                // Wait until ExoPlayer actually starts outputting audio before running the fade-in
                // timer, so wakeup/buffering never eats the fade and leftover audio never leaks at 100%.
                val waitStart = SystemClock.elapsedRealtime()
                while (!p.isPlaying && p.playWhenReady && p.playbackState != Player.STATE_IDLE && p.playbackState != Player.STATE_ENDED) {
                    if (crossfadeBusy() || player() !== p) return@launch
                    if (SystemClock.elapsedRealtime() - waitStart > PausePlayFadeCurve.WAIT_PLAYING_TIMEOUT_MS) break
                    delay(PausePlayFadeCurve.FRAME_MS)
                }
                if (!p.playWhenReady || crossfadeBusy() || player() !== p) return@launch
                val ms = PausePlayFadeCurve.fadeInMs(startVol)
                if (ms > 0L) rampPlay(p, startVol, ms)
            } finally {
                if (generation == gen) {
                    // Unbreakable invariant: once this Play fade finishes (or exits early), volume
                    // is never left stuck at 0f unless another fade/crossfade explicitly owns it.
                    if (!fadingToPause && !crossfadeBusy() && player() === p) {
                        p.volume = 1f
                    }
                    job = null
                }
            }
        }
    }

    fun cancel(restoreVolume: Boolean = true) {
        ++generation
        job?.cancel()
        job = null
        fadingToPause = false
        if (restoreVolume && !crossfadeBusy()) {
            player().volume = 1f
        }
    }

    private suspend fun rampPause(p: ExoPlayer, from: Float, ms: Long): Boolean {
        val start = SystemClock.elapsedRealtime()
        while (true) {
            if (crossfadeBusy() || player() !== p) return false
            val t = ((SystemClock.elapsedRealtime() - start).toFloat() / ms).coerceIn(0f, 1f)
            p.volume = PausePlayFadeCurve.exponentialPause(from, t)
            if (t >= 1f) return true
            delay(PausePlayFadeCurve.FRAME_MS)
        }
    }

    private suspend fun rampPlay(p: ExoPlayer, from: Float, ms: Long): Boolean {
        val start = SystemClock.elapsedRealtime()
        while (true) {
            if (crossfadeBusy() || player() !== p) return false
            val t = ((SystemClock.elapsedRealtime() - start).toFloat() / ms).coerceIn(0f, 1f)
            p.volume = PausePlayFadeCurve.playRise(from, t)
            if (t >= 1f) return true
            delay(PausePlayFadeCurve.FRAME_MS)
        }
    }
}
