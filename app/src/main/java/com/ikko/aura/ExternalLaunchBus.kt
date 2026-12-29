package com.ikko.aura

import android.net.Uri
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

sealed interface ExternalAction {
    data class PlayUri(val uri: Uri) : ExternalAction
    data class Shortcut(val target: String) : ExternalAction
    /** Une notification de sortie : la page du disque ([ref]), ou celle de l'artiste quand la source ne l'a pas. */
    data class Release(val ref: String?, val artist: String, val title: String, val cover: String) : ExternalAction
}

/**
 * Lightweight in-process bridge delivering `ACTION_VIEW` (audio files) and static app shortcuts
 * from [MainActivity] (`onCreate` / `onNewIntent`) to [MainLayout].
 */
object ExternalLaunchBus {
    private val _events = MutableSharedFlow<ExternalAction>(replay = 1, extraBufferCapacity = 4)
    val events = _events.asSharedFlow()

    fun emit(action: ExternalAction) {
        _events.tryEmit(action)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun consumeReplay() {
        _events.resetReplayCache()
    }
}
