package com.ikko.aura.player

import com.ikko.aura.player.smart.AutomixSettings
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.ikko.aura.data.model.Track
import com.ikko.aura.startup.FirstFrame
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The app's single connection to the [Player] living inside [PlaybackService]. Every command and
 * every bit of state observation anywhere in Aura (the position ticker, the notification, the
 * lock screen) goes through the same [MediaController] here — there is no second, separate
 * `ExoPlayer` reference anywhere else in the process to drift out of sync with it, which is the
 * standard shape for a Media3 player (confirmed against BitChord's and Gramophone's own
 * MediaController-based UI layers, plus Google's own session samples).
 */
@Singleton
class PlayerController @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val audioSessionIdProvider: AudioSessionIdProvider,
) {
    val audioSessionId: Int get() = audioSessionIdProvider.id

    private var controller: MediaController? = null
    private val controllerReady = CompletableDeferred<MediaController>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val fadeScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)
    private var pendingQueueFillJob: kotlinx.coroutines.Job? = null
    private data class LazyQueueState(
        val tracks: List<Track>,
        val context: String?,
        val anchorIndex: Int = 0,
        /** Offset in [tracks] corresponding to ExoPlayer mediaItem index 0 while chunk-loading. */
        val windowStart: Int = 0,
    )
    private var lazyQueue: LazyQueueState? = null

    private val _connectionFailed = MutableStateFlow(false)

    /** True when the service could not be reached after every retry: no player to observe or command. */
    val connectionFailed: StateFlow<Boolean> = _connectionFailed.asStateFlow()

    init {
        // Created during the first composition, so inside the first frame: starting the service, resolving its token
        // and binding to it are three calls to the system server plus two ExoPlayer instances (~60 ms on Main).
        // Wait 220 ms after frame 1 so Home's initial snapshot layout + first GPU upload finish cleanly before
        // PlaybackService.onCreate() runs, eliminating the ~150 ms startup freeze.
        fadeScope.launch {
            FirstFrame.await()
            delay(220L)
            connect(context, attempt = 0)
        }
    }

    /**
     * Connects to the service, and tries again — a second, two seconds, four, eight — when it does not answer, instead
     * of letting the failure of `get()` take the app down. After the last try [awaitPlayer] fails and
     * [connectionFailed] is set.
     */
    private fun connect(context: Context, attempt: Int) {
        runCatching { context.startService(Intent(context, PlaybackService::class.java)) }
        val sessionToken = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val controllerFuture = MediaController.Builder(context, sessionToken).buildAsync()
        controllerFuture.addListener(
            {
                val connected = try {
                    controllerFuture.get()
                } catch (e: Exception) {
                    null
                }
                when {
                    connected != null -> {
                        controller = connected
                        controllerReady.complete(connected)
                    }
                    attempt < MAX_CONNECT_RETRIES ->
                        mainHandler.postDelayed({ connect(context, attempt + 1) }, 1_000L shl attempt)
                    else -> {
                        _connectionFailed.value = true
                        controllerReady.completeExceptionally(IllegalStateException("The playback service did not answer"))
                    }
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    /**
     * Resolves once the [MediaController] finishes its async connection (typically well under a
     * second after process start). For state observation, which must not miss anything the
     * controller publishes once attached.
     */
    suspend fun awaitPlayer(): Player = controllerReady.await()

    /**
     * Best-effort synchronous command target: `null` only in the brief window before
     * [controllerReady] resolves. A command tapped that early (before the app has even finished
     * launching its own UI) silently no-ops rather than falling back to some other player
     * reference — there is only ever one real [Player] in this process, the one behind
     * [controller].
     */
    private val player: Player? get() = controller

    // ---- the fade of a change of track ----------------------------------------------------------------------------
    //
    // The app's screens follow this controller's own idea of the state, and Media3 gives it the new track the moment a change is asked for, then corrects
    // it with the service's real state until the service has made the change: a change the service delayed (to fade the old track out) swung the cover
    // of the next track, the old one, the next one... So the descent is done here, and the change is asked for at silence: the service makes it at once
    // and only has the way up left (see SmoothSkip). Nothing is done while paused, with the setting off, or while a crossfade of the Automix runs.

    private var fadingOut = false
    private var hurry = false
    private val pendingChanges = ArrayList<() -> Unit>()
    private val pendingTailItems = ArrayList<MediaItem>()
    private var fadeJob: Job? = null
    private var lastTrackSwitchAtMs: Long = 0L
    private var spamCoalesceJob: Job? = null
    private var playbackSpeed: Float = 1f
    private var playbackPitch: Float = 1f

    /**
     * Runs the first tap (and any normal tap >= 180 ms apart) immediately with 0 ms delay.
     * When the user rapidly spams tracks (< 180 ms apart), coalesces intermediate ExoPlayer / MediaCodec
     * teardowns into a single switch 110 ms after the last tap while the UI stays 0 ms responsive.
     */
    private fun dispatchTrackSwitch(action: () -> Unit) {
        spamCoalesceJob?.cancel()
        spamCoalesceJob = null
        val now = android.os.SystemClock.uptimeMillis()
        val rapid = now - lastTrackSwitchAtMs < SPAM_WINDOW_MS
        lastTrackSwitchAtMs = now
        if (!rapid) {
            action()
        } else {
            spamCoalesceJob = fadeScope.launch {
                delay(SPAM_COALESCE_MS)
                spamCoalesceJob = null
                action()
            }
        }
    }

    fun setPlaybackParameters(speed: Float, pitch: Float) {
        playbackSpeed = speed.coerceIn(0.5f, 2.0f)
        playbackPitch = pitch.coerceIn(0.75f, 1.25f)
        AutomixSettings.playbackSpeed.value = playbackSpeed
        player?.playbackParameters = androidx.media3.common.PlaybackParameters(playbackSpeed, playbackPitch)
    }

    private fun cancelFade(restoreVolume: Boolean = true) {
        fadeJob?.cancel()
        fadeJob = null
        fadingOut = false
        hurry = false
        pendingChanges.clear()
        if (restoreVolume) {
            player?.let { if (!AutomixSettings.transitionRunning()) it.volume = 1f }
        }
    }

    /**
     * Sends track changes straight to [PlaybackService], where [SkipAwarePlayer],
     * [CrossfadeController], and [SmoothSkip] handle all audio transitions with zero Binder IPC
     * volume-polling loops on the UI thread.
     */
    private fun changeTrack(changes: Boolean = true, replacePending: Boolean = false, change: (Player) -> Unit) {
        val p = player ?: return
        if (fadingOut) cancelFade(restoreVolume = false)
        change(p)
    }

    fun playQueue(tracks: List<Track>, startIndex: Int, startPositionMs: Long = 0L, context: String? = null) {
        if (tracks.isEmpty()) return
        player ?: return
        pendingQueueFillJob?.cancel()
        spamCoalesceJob?.cancel()
        spamCoalesceJob = null
        pendingTailItems.clear()
        lazyQueue = if (tracks.size > 64) LazyQueueState(tracks, context, anchorIndex = startIndex.coerceIn(0, tracks.lastIndex)) else null
        dispatchTrackSwitch {
            changeTrack(replacePending = true) { startQueue(it, tracks, startIndex, startPositionMs, context) }
        }
    }

    private fun startQueue(
        player: Player,
        tracks: List<Track>,
        startIndex: Int,
        startPositionMs: Long,
        context: String? = null,
        preservePendingTail: Boolean = false,
    ) {
        pendingQueueFillJob?.cancel()
        if (!preservePendingTail) pendingTailItems.clear()
        player.shuffleModeEnabled = false
        val safeStart = startIndex.coerceIn(0, tracks.lastIndex)
        fun itemAt(i: Int) = toMediaItem(
            tracks[i],
            origin = if (i == safeStart) com.ikko.aura.reco.PlayOrigin.MANUAL else com.ikko.aura.reco.PlayOrigin.QUEUE,
            context = context,
        )
        if (tracks.size > 64) {
            // Push a compact 9-item surrounding window (1 prev + current + 7 next) synchronously in one atomic
            // setMediaItems call: halves Main-thread MediaSource creation while guaranteeing zero index-0 mutation
            // (no 0.5s restart) and instant Prev/Next spamming.
            val winStart = (safeStart - 1).coerceAtLeast(0)
            val winEnd = (safeStart + 8).coerceAtMost(tracks.size)
            val windowItems = (winStart until winEnd).map(::itemAt)
            lazyQueue = LazyQueueState(tracks, context, anchorIndex = safeStart, windowStart = winStart)
            player.setMediaItems(windowItems, safeStart - winStart, startPositionMs)
            player.prepare()
            if (playbackSpeed != 1f || playbackPitch != 1f) {
                player.playbackParameters = androidx.media3.common.PlaybackParameters(playbackSpeed, playbackPitch)
            }
            player.play()
            // Load the remaining queue in background chunks off Main once touches settle.
            pendingQueueFillJob = fadeScope.launch {
                while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 700L ||
                    AutomixSettings.transitionRunning()
                ) {
                    kotlinx.coroutines.delay(150)
                }
                val beforeEnd = winStart
                val afterStart = winEnd
                val before = if (beforeEnd > 0) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        (0 until beforeEnd).map(::itemAt)
                    }
                } else {
                    emptyList()
                }
                val after = if (afterStart < tracks.size) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        (afterStart until tracks.size).map(::itemAt)
                    }
                } else {
                    emptyList()
                }
                if (before.isNotEmpty()) {
                    var offset = 0
                    for (chunk in before.chunked(60)) {
                        while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 500L ||
                            AutomixSettings.transitionRunning()
                        ) {
                            kotlinx.coroutines.delay(150)
                        }
                        player.addMediaItems(offset, chunk)
                        offset += chunk.size
                        lazyQueue = lazyQueue?.let { it.copy(windowStart = (it.windowStart - chunk.size).coerceAtLeast(0)) }
                        kotlinx.coroutines.delay(32)
                    }
                }
                if (after.isNotEmpty()) {
                    for (chunk in after.chunked(60)) {
                        while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 500L ||
                            AutomixSettings.transitionRunning()
                        ) {
                            kotlinx.coroutines.delay(150)
                        }
                        player.addMediaItems(chunk)
                        kotlinx.coroutines.delay(32)
                    }
                }
                if (pendingTailItems.isNotEmpty()) {
                    val tail = pendingTailItems.toList()
                    pendingTailItems.clear()
                    for (chunk in tail.chunked(60)) {
                        player.addMediaItems(chunk)
                    }
                }
                lazyQueue = null
            }
        } else {
            lazyQueue = null
            player.setMediaItems(tracks.indices.map(::itemAt), safeStart, startPositionMs)
            player.prepare()
            if (playbackSpeed != 1f || playbackPitch != 1f) {
                player.playbackParameters = androidx.media3.common.PlaybackParameters(playbackSpeed, playbackPitch)
            }
            player.play()
        }
    }

    /**
     * Puts a saved queue back without playing it: loaded, and paused where it was left. [playQueue] always plays.
     */
    fun restoreQueue(
        tracks: List<Track>,
        startIndex: Int,
        startPositionMs: Long,
        shuffle: Boolean,
        repeatMode: Int,
        /** Whether the entry at an index was added by the automatic playback of similar music: its origin is kept. */
        autoplay: (Int) -> Boolean = { false },
    ) {
        if (tracks.isEmpty()) return
        val player = player ?: return
        pendingQueueFillJob?.cancel()
        spamCoalesceJob?.cancel()
        spamCoalesceJob = null
        pendingTailItems.clear()
        lazyQueue = null
        player.shuffleModeEnabled = false
        player.repeatMode = repeatMode
        player.setMediaItems(
            tracks.mapIndexed { i, track ->
                toMediaItem(track, if (autoplay(i)) com.ikko.aura.reco.PlayOrigin.AUTOPLAY else com.ikko.aura.reco.PlayOrigin.QUEUE)
            },
            startIndex,
            startPositionMs,
        )
        player.prepare()
    }

    fun togglePlayPause() {
        val player = player ?: return
        spamCoalesceJob?.cancel()
        spamCoalesceJob = null
        if (fadingOut) {
            cancelFade(restoreVolume = true)
            player.pause()
            return
        }
        if (player.playbackState == Player.STATE_ENDED) {
            player.seekToDefaultPosition()
        }
        if (player.isPlaying && !AutomixSettings.pauseFadePending()) player.pause() else player.play()
    }

    /** Used by the sleep timer; everything else toggles. */
    fun pause() {
        val player = player ?: return
        spamCoalesceJob?.cancel()
        spamCoalesceJob = null
        if (fadingOut) {
            cancelFade(restoreVolume = true)
        }
        player.pause()
    }

    fun seekTo(positionMs: Long) {
        player?.seekTo(positionMs)
    }

    fun skipNext() {
        val player = player ?: return
        spamCoalesceJob?.cancel()
        spamCoalesceJob = null
        val lq = lazyQueue
        if (lq != null && !player.hasNextMediaItem()) {
            val nextIdx = lq.anchorIndex + 1
            if (nextIdx in lq.tracks.indices) {
                seekToQueueIndex(nextIdx)
                return
            }
        }
        changeTrack(changes = player.hasNextMediaItem()) {
            if (lq != null) {
                lazyQueue = lazyQueue?.copy(anchorIndex = (lq.anchorIndex + 1).coerceAtMost(lq.tracks.lastIndex))
            }
            it.seekToNextMediaItem()
        }
    }

    /** Whether "previous" now only starts the song again (it is past its first seconds) rather than going to the song before. */
    fun previousRestartsSong(): Boolean = (player?.currentPosition ?: 0L) > SKIP_PREVIOUS_RESTART_THRESHOLD_MS

    fun skipPrevious() {
        val player = player ?: return
        spamCoalesceJob?.cancel()
        spamCoalesceJob = null
        if (previousRestartsSong()) {
            player.seekTo(0)
        } else {
            val lq = lazyQueue
            if (lq != null && !player.hasPreviousMediaItem()) {
                val prevIdx = lq.anchorIndex - 1
                if (prevIdx in lq.tracks.indices) {
                    seekToQueueIndex(prevIdx)
                    return
                }
            }
            changeTrack(changes = player.hasPreviousMediaItem()) {
                if (lq != null) {
                    lazyQueue = lazyQueue?.copy(anchorIndex = (lq.anchorIndex - 1).coerceAtLeast(0))
                }
                it.seekToPreviousMediaItem()
            }
        }
    }

    /**
     * Reorders upcoming media items in ExoPlayer's timeline to match [upcoming], starting from
     * [startIndex] (typically `currentMediaItemIndex + 1`).
     *
     * The items before [startIndex] (including the currently playing item) are never moved or interrupted.
     * Large shuffles (> 32 items) push the first 32 items immediately and stream the rest in 60-item chunks
     * so Binder IPC never hits Android's 1 MB TransactionTooLargeException and rapid Next spamming never blocks.
     */
    fun replaceUpcoming(
        startIndex: Int,
        upcoming: List<Track>,
        autoplay: (Int) -> Boolean = { false },
    ) {
        val player = player ?: return
        val lq = lazyQueue
        if (lq != null && startIndex in 0..lq.tracks.size) {
            val newTracks = lq.tracks.take(startIndex) + upcoming
            val safeStart = (startIndex - 1).coerceAtLeast(0)
            pendingQueueFillJob?.cancel()
            val curLocal = player.currentMediaItemIndex.coerceIn(0, (player.mediaItemCount - 1).coerceAtLeast(0))
            val afterLocal = (curLocal + 1).coerceAtMost(player.mediaItemCount)
            // Push first 24 shuffled upcoming tracks synchronously so immediate Next spamming works with 0 delay.
            val immediateCount = minOf(24, upcoming.size)
            val immediateItems = (0 until immediateCount).map { i ->
                toMediaItem(
                    upcoming[i],
                    if (autoplay(i)) com.ikko.aura.reco.PlayOrigin.AUTOPLAY else com.ikko.aura.reco.PlayOrigin.QUEUE,
                    lq.context,
                )
            }
            player.replaceMediaItems(afterLocal, player.mediaItemCount, immediateItems)
            lazyQueue = LazyQueueState(newTracks, lq.context, anchorIndex = safeStart, windowStart = (safeStart - curLocal).coerceAtLeast(0))
            pendingQueueFillJob = fadeScope.launch {
                val restUpcoming = if (immediateCount < upcoming.size) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        (immediateCount until upcoming.size).map { i ->
                            toMediaItem(
                                upcoming[i],
                                if (autoplay(i)) com.ikko.aura.reco.PlayOrigin.AUTOPLAY else com.ikko.aura.reco.PlayOrigin.QUEUE,
                                lq.context,
                            )
                        }
                    }
                } else {
                    emptyList()
                }
                for (chunk in restUpcoming.chunked(60)) {
                    while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 500L) {
                        kotlinx.coroutines.delay(180)
                    }
                    player.addMediaItems(chunk)
                    kotlinx.coroutines.delay(32)
                }
                val currentWinStart = lazyQueue?.windowStart ?: 0
                if (currentWinStart > 0) {
                    val beforeItems = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        (0 until currentWinStart).map { i -> toMediaItem(newTracks[i], com.ikko.aura.reco.PlayOrigin.QUEUE, lq.context) }
                    }
                    var offset = 0
                    for (chunk in beforeItems.chunked(60)) {
                        while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 500L ||
                            AutomixSettings.transitionRunning()
                        ) {
                            kotlinx.coroutines.delay(150)
                        }
                        player.addMediaItems(offset, chunk)
                        offset += chunk.size
                        lazyQueue = lazyQueue?.let { it.copy(windowStart = (it.windowStart - chunk.size).coerceAtLeast(0)) }
                        kotlinx.coroutines.delay(32)
                    }
                }
                if (pendingTailItems.isNotEmpty()) {
                    val tail = pendingTailItems.toList()
                    pendingTailItems.clear()
                    for (chunk in tail.chunked(60)) {
                        player.addMediaItems(chunk)
                    }
                }
                lazyQueue = null
            }
            return
        }
        if (startIndex !in 0..player.mediaItemCount) return
        if (upcoming.size > 64) {
            pendingQueueFillJob?.cancel()
            val immediateCount = 24
            val immediateItems = (0 until immediateCount).map { i ->
                toMediaItem(upcoming[i], if (autoplay(i)) com.ikko.aura.reco.PlayOrigin.AUTOPLAY else com.ikko.aura.reco.PlayOrigin.QUEUE)
            }
            player.replaceMediaItems(startIndex, player.mediaItemCount, immediateItems)
            // Keep upcoming in lazyQueue so seekToQueueIndex / canSeekQueueIndex work immediately past item 24.
            val existingPrefix = (0 until startIndex).mapNotNull { i ->
                val item = player.getMediaItemAt(i)
                Track(
                    id = item.mediaId,
                    title = item.mediaMetadata.title?.toString().orEmpty(),
                    artist = item.mediaMetadata.artist?.toString().orEmpty(),
                    album = item.mediaMetadata.albumTitle?.toString().orEmpty(),
                    durationMs = 0L,
                    contentUri = item.localConfiguration?.uri ?: android.net.Uri.EMPTY,
                    artworkUri = null,
                    albumId = 0L,
                    artistId = 0L,
                )
            }
            lazyQueue = LazyQueueState(existingPrefix + upcoming, context = null, anchorIndex = (startIndex - 1).coerceAtLeast(0), windowStart = 0)
            pendingQueueFillJob = fadeScope.launch {
                val rest = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    (immediateCount until upcoming.size).map { i ->
                        toMediaItem(upcoming[i], if (autoplay(i)) com.ikko.aura.reco.PlayOrigin.AUTOPLAY else com.ikko.aura.reco.PlayOrigin.QUEUE)
                    }
                }
                for (chunk in rest.chunked(60)) {
                    while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 500L) {
                        kotlinx.coroutines.delay(180)
                    }
                    player.addMediaItems(chunk)
                    kotlinx.coroutines.delay(32)
                }
                if (pendingTailItems.isNotEmpty()) {
                    val tail = pendingTailItems.toList()
                    pendingTailItems.clear()
                    for (chunk in tail.chunked(60)) {
                        player.addMediaItems(chunk)
                    }
                }
                lazyQueue = null
            }
            return
        }
        player.replaceMediaItems(
            startIndex,
            player.mediaItemCount,
            upcoming.mapIndexed { i, track ->
                toMediaItem(track, if (autoplay(i)) com.ikko.aura.reco.PlayOrigin.AUTOPLAY else com.ikko.aura.reco.PlayOrigin.QUEUE)
            },
        )
    }

    fun setRepeatMode(@Player.RepeatMode mode: Int) {
        player?.repeatMode = mode
    }

    fun hasQueueSize(expectedSize: Int): Boolean =
        (player?.mediaItemCount ?: 0) == expectedSize || lazyQueue?.tracks?.size == expectedSize

    fun canSeekQueueIndex(index: Int): Boolean {
        val count = player?.mediaItemCount ?: 0
        val lq = lazyQueue
        return index in 0 until count || (lq != null && index in lq.tracks.indices)
    }

    fun seekToQueueIndex(index: Int) {
        val player = player ?: return
        dispatchTrackSwitch {
            val lq = lazyQueue
            if (lq != null && (pendingQueueFillJob?.isActive == true || player.mediaItemCount != lq.tracks.size)) {
                if (index !in lq.tracks.indices) return@dispatchTrackSwitch
                val localIdx = index - lq.windowStart
                // Fast-path: if target is already inside ExoPlayer's loaded window, seek directly in place (zero teardown!).
                if (localIdx in 0 until player.mediaItemCount && player.getMediaItemAt(localIdx).mediaId == lq.tracks[index].id) {
                    lazyQueue = lq.copy(anchorIndex = index)
                    changeTrack(changes = localIdx != player.currentMediaItemIndex, replacePending = true) { it.seekTo(localIdx, 0L) }
                    return@dispatchTrackSwitch
                }
                // Past the loaded window: re-center a fresh 9-item window around [index] immediately.
                changeTrack(changes = true, replacePending = true) { p ->
                    startQueue(p, lq.tracks, index, 0L, lq.context, preservePendingTail = true)
                }
                return@dispatchTrackSwitch
            }
            if (index in 0 until player.mediaItemCount) {
                changeTrack(changes = index != player.currentMediaItemIndex, replacePending = true) { it.seekTo(index, 0L) }
            }
        }
    }

    /**
     * Drops [tracks] in right after whatever is playing, so "lire ensuite" means the next thing
     * heard rather than the end of an hour-long queue.
     */
    fun playNext(tracks: List<Track>, context: String? = null) {
        if (tracks.isEmpty()) return
        val player = player ?: return
        if (player.mediaItemCount == 0) {
            playQueue(tracks, 0, context = context)
            return
        }
        player.addMediaItems(player.currentMediaItemIndex + 1, tracks.map { toMediaItem(it, com.ikko.aura.reco.PlayOrigin.QUEUE, context) })
    }

    fun addToQueue(
        tracks: List<Track>,
        origin: com.ikko.aura.reco.PlayOrigin = com.ikko.aura.reco.PlayOrigin.QUEUE,
        context: String? = null,
    ) {
        if (tracks.isEmpty()) return
        val player = player ?: return
        val items = tracks.map { toMediaItem(it, origin, context) }
        if (fadingOut) {
            // A playQueue() fade-out is still pending: run after startQueue() replaces the timeline
            // so Autoplay/queued tracks are never wiped out by setMediaItems().
            pendingChanges += {
                if (pendingQueueFillJob?.isActive == true) {
                    pendingTailItems += items
                } else if (player.mediaItemCount == 0) {
                    playQueue(tracks, 0, context = context)
                } else {
                    player.addMediaItems(items)
                }
            }
            return
        }
        if (pendingQueueFillJob?.isActive == true) {
            // Keep Autoplay/appended tracks in both pendingTailItems and lazyQueue so canSeekQueueIndex stays accurate.
            pendingTailItems += items
            lazyQueue = lazyQueue?.let { it.copy(tracks = it.tracks + tracks) }
            return
        }
        if (player.mediaItemCount == 0) {
            playQueue(tracks, 0, context = context)
            return
        }
        val wasEnded = player.playbackState == Player.STATE_ENDED
        val previousLastIndex = player.mediaItemCount - 1
        player.addMediaItems(items)
        if (wasEnded && origin == com.ikko.aura.reco.PlayOrigin.AUTOPLAY && previousLastIndex >= 0) {
            // If Autoplay arrived right after the last track finished, seamlessly continue into the first new track.
            player.seekTo(previousLastIndex + 1, 0L)
            player.prepare()
            if (playbackSpeed != 1f || playbackPitch != 1f) {
                player.playbackParameters = androidx.media3.common.PlaybackParameters(playbackSpeed, playbackPitch)
            }
            player.play()
        }
    }

    fun moveInQueue(from: Int, to: Int) {
        val player = player ?: return
        if (from == to) return
        if (from !in 0 until player.mediaItemCount) return
        player.moveMediaItem(from, to.coerceIn(0, player.mediaItemCount - 1))
    }

    fun removeFromQueue(index: Int) {
        val player = player ?: return
        if (index in 0 until player.mediaItemCount) player.removeMediaItem(index)
    }

    /**
     * Attaches real artwork bytes to the current [MediaItem] so the lock-screen/notification can
     * show it. [Track.artworkUri] is the audio file's own content URI (there's no reliable image
     * URI for MediaStore audio on modern Android), so it can't be handed to
     * [MediaMetadata.Builder.setArtworkUri] directly — Media3's notification builder does a plain
     * bitmap decode on whatever URI it's given, and decoding an audio stream as an image fails
     * silently (confirmed via logcat: "Could not decode image data"). [bitmap] is expected to
     * already be decoded via the same [android.content.ContentResolver.loadThumbnail] path
     * [com.ikko.aura.ui.components.AlbumArtCache] uses elsewhere in the app, which does know how
     * to pull a thumbnail out of an audio file.
     *
     * [mediaId] is checked against the current item before applying: the bitmap load this
     * follows is async, so a fast skip could otherwise land this track's artwork on whatever the
     * user has since skipped to.
     */
    /** A cover lives in the queue only while its song plays: left on every song played, a long session kept one JPEG each. */
    private fun stripOtherArtwork(player: Player, keep: Int) {
        val carries = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaMetadata.artworkData != null }
        for (i in artworkIndicesToStrip(carries, keep)) {
            val item = player.getMediaItemAt(i)
            val bare = item.mediaMetadata.buildUpon().setArtworkData(null, null).build()
            player.replaceMediaItem(i, item.buildUpon().setMediaMetadata(bare).build())
        }
    }

    suspend fun updateItemArtwork(mediaId: String, bitmap: Bitmap) {
        // Once per item. Replacing the playing item is not free: the player announces a playlist change, the view model
        // reads a "new" current track, reads its palette, and lands back here. With repeat-one on, the two items the loop
        // bounced between (after the queue was restored on a launch) kept replacing each other's artwork for ever — the
        // position bar, the lyrics and the names flickered twice a second. An item that already carries its cover has
        // nothing to be replaced with.
        player?.let { p ->
            val i = p.currentMediaItemIndex
            stripOtherArtwork(p, i)
            if (i in 0 until p.mediaItemCount) {
                val item = p.getMediaItemAt(i)
                if (item.mediaId == mediaId && item.mediaMetadata.artworkData != null) return
            }
        }
        // JPEG encoding a cover is tens of milliseconds and used to run on the caller's thread —
        // which was the main one, so every track change spent that budget inside a frame. Only
        // the Media3 call afterwards has to be on the main thread.
        val bytes = withContext(Dispatchers.Default) {
            ByteArrayOutputStream().use { stream ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 95, stream)
                stream.toByteArray()
            }
        }
        val player = player ?: return
        val index = player.currentMediaItemIndex
        if (index !in 0 until player.mediaItemCount) return
        val current = player.getMediaItemAt(index)
        if (current.mediaId != mediaId) return
        val updatedMetadata = current.mediaMetadata.buildUpon()
            .setArtworkData(bytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
            .build()
        player.replaceMediaItem(index, current.buildUpon().setMediaMetadata(updatedMetadata).build())
    }

    private fun toMediaItem(
        track: Track,
        origin: com.ikko.aura.reco.PlayOrigin = com.ikko.aura.reco.PlayOrigin.QUEUE,
        context: String? = null,
    ): MediaItem {
        val extras = android.os.Bundle().apply {
            putString(ListenExtras.ORIGIN, origin.name)
            if (context != null) putString(ListenExtras.CONTEXT, context)
        }
        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(track.contentUri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.album)
                    .setExtras(extras)
                    .build(),
            )
            .build()
    }

    companion object {
        private const val SKIP_PREVIOUS_RESTART_THRESHOLD_MS = 3_000L
        private const val MAX_CONNECT_RETRIES = 4
        private const val HURRY_MS = 100L
        private const val FADE_FRAME_MS = 16L
        private const val SPAM_WINDOW_MS = 180L
        private const val SPAM_COALESCE_MS = 110L
    }
}
