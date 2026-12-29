package com.ikko.aura.player

import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import java.lang.reflect.Proxy

/** Just enough of a [Player] for the two listeners that follow the session across a handoff. */
class FakePlayer(mediaId: String) {
    var item: MediaItem = MediaItem.Builder().setMediaId(mediaId).build()
    var playing = true
    var error: PlaybackException? = null
    var skips = 0

    val player: Player = Proxy.newProxyInstance(
        Player::class.java.classLoader,
        arrayOf(Player::class.java),
    ) { _, method, _ ->
        when (method.name) {
            "getCurrentMediaItem" -> item
            "isPlaying" -> playing
            "getPlayerError" -> error
            "hasNextMediaItem" -> true
            "seekToNextMediaItem" -> { skips++; null }
            "getDuration", "getCurrentPosition" -> 0L
            "getCurrentMediaItemIndex", "getRepeatMode" -> 0
            else -> null
        }
    } as Player
}
