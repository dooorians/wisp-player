package com.ikko.aura.player

import android.os.Looper
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderCounters
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.analytics.AnalyticsCollector
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.source.MediaSource

/**
 * Le collecteur de statistiques d'ExoPlayer, sans les statistiques : rien dans l'appli n'en écoute aucune.
 *
 * Celui par défaut prépare, à chaque événement du lecteur, l'instant où il a eu lieu, et pour cela compare la file entière à
 * elle-même (`Timeline.equals`, morceau par morceau). Avec une file de 1 812 morceaux (« Aléatoire » sur toute la bibliothèque),
 * c'était le quart des ~50 ms que le fil de l'interface passait à chaque changement de morceau (mesuré sur l'iKKO) : des
 * images perdues à chaque « suivant ». Le lecteur et sa session n'en dépendent pas ; seuls des écouteurs ajoutés par
 * `addAnalyticsListener` le liraient, et il n'y en a aucun (les diagnostics de la plateforme sont coupés avec lui).
 */
@UnstableApi
internal class SilentAnalyticsCollector : AnalyticsCollector {
    override fun addListener(listener: AnalyticsListener) = Unit
    override fun removeListener(listener: AnalyticsListener) = Unit
    override fun setPlayer(player: Player, looper: Looper) = Unit
    override fun release() = Unit
    override fun updateMediaPeriodQueueInfo(queue: List<MediaSource.MediaPeriodId>, readingPeriod: MediaSource.MediaPeriodId?) = Unit
    override fun notifySeekStarted() = Unit
    override fun onRendererReadyChanged(rendererIndex: Int, rendererTrackType: Int, isRendererReady: Boolean) = Unit
    override fun onAudioEnabled(counters: DecoderCounters) = Unit
    override fun onAudioDecoderInitialized(decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) = Unit
    override fun onAudioInputFormatChanged(format: Format, decoderReuseEvaluation: DecoderReuseEvaluation?) = Unit
    override fun onAudioPositionAdvancing(playoutStartSystemTimeMs: Long) = Unit
    override fun onAudioUnderrun(bufferSize: Int, bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) = Unit
    override fun onAudioDecoderReleased(decoderName: String) = Unit
    override fun onAudioDisabled(counters: DecoderCounters) = Unit
    override fun onAudioSinkError(audioSinkError: Exception) = Unit
    override fun onAudioCodecError(audioCodecError: Exception) = Unit
    override fun onAudioTrackInitialized(audioTrackConfig: AudioSink.AudioTrackConfig) = Unit
    override fun onAudioTrackReleased(audioTrackConfig: AudioSink.AudioTrackConfig) = Unit
    override fun onVideoEnabled(counters: DecoderCounters) = Unit
    override fun onVideoDecoderInitialized(decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) = Unit
    override fun onVideoInputFormatChanged(format: Format, decoderReuseEvaluation: DecoderReuseEvaluation?) = Unit
    override fun onDroppedFrames(count: Int, elapsedMs: Long) = Unit
    override fun onVideoDecoderReleased(decoderName: String) = Unit
    override fun onVideoDisabled(counters: DecoderCounters) = Unit
    override fun onRenderedFirstFrame(output: Any, renderTimeMs: Long) = Unit
    override fun onVideoFrameProcessingOffset(totalProcessingOffsetUs: Long, frameCount: Int) = Unit
    override fun onVideoCodecError(videoCodecError: Exception) = Unit
    override fun onDroppedSeeksWhileScrubbing(droppedSeekCount: Int) = Unit
    override fun onBandwidthSample(elapsedMs: Int, bytesTransferred: Long, bitrateEstimate: Long) = Unit
}
