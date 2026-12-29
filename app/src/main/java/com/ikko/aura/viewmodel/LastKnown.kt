package com.ikko.aura.viewmodel

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn

/**
 * What a page of the settings last showed, for the whole time the app runs. Each page has its own view model, which began on made-up values until the
 * real ones were read, a frame or two later: its switches were seen going to their place, and its rows coming in, as the page opened.
 */
internal object LastKnown {
    private val values = ConcurrentHashMap<String, Any>()

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> of(key: String, orElse: T): T = values[key] as T? ?: orElse

    fun keep(key: String, value: Any) { values[key] = value }

    fun clear() = values.clear()
}

/** As stateIn, begun on the last value seen under [key] rather than on [initial]. */
internal fun <T : Any> Flow<T>.stateInFromLast(scope: CoroutineScope, key: String, initial: T): StateFlow<T> =
    onEach { LastKnown.keep(key, it) }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), LastKnown.of(key, initial))
