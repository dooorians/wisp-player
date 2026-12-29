package com.ikko.aura.viewmodel

import android.content.Context
import com.ikko.aura.data.playlist.PlaylistRepository
import com.ikko.aura.ui.components.buildAlbumTheme
import com.ikko.aura.ui.components.peekAlbumTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * The colours of a playlist's page, when they are those of its first title: read as the finger goes down on it. The page read them once it was made,
 * each time it opened, and nothing could move until they were there.
 */
internal object PlaylistPagePrewarm {
    @dagger.hilt.EntryPoint
    @dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
    internal interface Reads { fun playlists(): PlaylistRepository }

    /** The playlist a trip's key stands for, null for anything else. */
    fun idOf(key: String): Long? = if (key.startsWith(KEY)) key.substring(KEY.length).toLongOrNull() else null

    @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
    fun warm(context: Context, id: Long) {
        val app = context.applicationContext
        kotlinx.coroutines.GlobalScope.launch(Dispatchers.Default) {
            runCatching {
                val first = dagger.hilt.EntryPoints.get(app, Reads::class.java).playlists().peekPlaylistDetail(id)?.tracks?.firstOrNull() ?: return@runCatching
                if (peekAlbumTheme(first) == null) buildAlbumTheme(app, first)
            }
        }
    }

    private const val KEY = "playlist:"
}
