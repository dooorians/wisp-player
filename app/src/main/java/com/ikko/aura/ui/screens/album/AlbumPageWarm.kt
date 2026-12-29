package com.ikko.aura.ui.screens.album

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import com.ikko.aura.data.model.Album
import com.ikko.aura.viewmodel.AlbumPagePrewarm

/** The same for an album of a source: what the device has of it, and its colours, are read as the finger goes down (see StreamedAlbumPrewarm). */
@Composable
internal fun Modifier.warmsStreamedAlbum(
    ref: String?, title: String, artist: String,
    /** The cover its page opens on, and the key it is kept in memory by: the page's colours are read off it (see AlbumCoverThemes). */
    cover: android.net.Uri? = null, coverKey: String? = null,
): Modifier {
    if (ref.isNullOrEmpty() && cover == null) return this
    val context = LocalContext.current.applicationContext
    return this.pointerInput(ref, title, artist, cover) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            com.ikko.aura.viewmodel.StreamedAlbumPrewarm.warm(context, ref, title, artist, cover, coverKey)
        }
    }
}

/**
 * The card of an album of the library: as soon as a finger goes down on it, the album's page starts being worked out (see AlbumPagePrewarm),
 * so that it is ready when the tap opens it. Only watches the touch (it takes nothing from the card's own click or long press, nor from a scroll).
 */
@Composable
fun Modifier.warmsAlbumPage(album: Album): Modifier {
    // A streamed album has a page of its own source, worked out elsewhere; its style and year are learnt as the card comes on screen.
    if (album.remoteId != null) {
        com.ikko.aura.ui.components.LearnsPageFacts(album.remoteId, album.title, album.artist)
        return this.warmsStreamedAlbum(album.remoteId, album.title, album.artist, album.artworkUri, album.id.toString())
    }
    val context = LocalContext.current.applicationContext
    val albumId = album.id
    return this.pointerInput(albumId) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            AlbumPagePrewarm.warm(context, albumId)
        }
    }
}
