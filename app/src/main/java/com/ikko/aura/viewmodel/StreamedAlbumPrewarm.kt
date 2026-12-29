package com.ikko.aura.viewmodel

import android.content.Context
import android.os.SystemClock
import com.ikko.aura.data.AlbumAsk
import com.ikko.aura.data.AlbumCovers
import com.ikko.aura.data.PageFacts
import com.ikko.aura.data.model.Track
import com.ikko.aura.source.ytm.AlbumOnDevice
import com.ikko.aura.source.ytm.YtmClient
import com.ikko.aura.source.ytm.YtmLibrary
import com.ikko.aura.ui.components.AlbumTheme
import com.ikko.aura.ui.components.buildAlbumTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** What was read of an album of a source while the finger was still on its card. */
internal class AlbumAhead(
    val view: AlbumOnDevice,
    private val at: Long,
    /** The title and the artist it was looked for by: the page reads it again by them, or it would lose what is here from another source. */
    val name: Pair<String, String>? = null,
) {
    /** The colours, by the cover they are read off; they come after [view], and may not be in yet. */
    @Volatile private var themes: Map<Pair<Long, String?>, AlbumTheme> = emptyMap()

    /** Its style and its year as the app knows them, when it knows both. */
    @Volatile var tags: FileTags? = null
        private set

    fun themeOf(track: Track?): AlbumTheme? = track?.let { themes[keyOf(it)] }

    fun fresh(now: Long): Boolean = now - at in 0..KEPT_MS

    suspend fun learnTags(albumRef: String) {
        val songs = view.known.ifEmpty { return }
        // JioSaavn's years are those of a reissue as often as not.
        val year = if (albumRef.startsWith("jiosaavn:")) 0 else songs.maxOf { it.year }
        tags = PageFacts.shared?.known(AlbumAsk(albumRef, songs.first().album, songs.first().artist), year)?.takeIf { it.settled }
    }

    suspend fun learnThemes(context: Context) {
        val covers = AlbumCovers.chosen.value
        for (track in listOfNotNull(view.known.firstOrNull(), view.downloaded.firstOrNull())) {
            val shown = AlbumCovers.on(listOf(track), covers).first()
            if (keyOf(shown) !in themes) themes = themes + (keyOf(shown) to buildAlbumTheme(context, shown))
        }
    }

    private fun keyOf(track: Track) = track.albumId to track.artworkUri?.toString()

    companion object {
        /** A finger held down longer than that opens a menu, or nothing: what the device has is read again. */
        const val KEPT_MS = 2_000L
    }
}

/**
 * The page of an album of a source, read from the moment a finger goes down on its card, as a local album's is (see [AlbumPagePrewarm]).
 *
 * What the device has of the album was only read once the page was there: it was made empty, then a second time with its songs, 30 ms in one
 * frame, right where the window was about to set off. Read ahead, the page is made once, whole.
 */
internal object StreamedAlbumPrewarm {
    @dagger.hilt.EntryPoint
    @dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
    interface Needs {
        fun library(): YtmLibrary
        fun client(): YtmClient
    }

    /** One at a time: there is one finger that opens a page. */
    @Volatile private var ref: String? = null
    @Volatile private var ahead: AlbumAhead? = null
    private var job: Job? = null
    private var coverJob: Job? = null

    @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
    fun warm(context: Context, albumRef: String?, title: String, artist: String, cover: android.net.Uri? = null, coverKey: String? = null) {
        val app = context.applicationContext
        coverJob?.cancel()
        if (cover != null) {
            coverJob = kotlinx.coroutines.GlobalScope.launch(Dispatchers.Default) {
                com.ikko.aura.util.runCatchingCancellable { com.ikko.aura.ui.components.AlbumCoverThemes.of(app, cover, coverKey) }
            }
        }
        if (albumRef.isNullOrEmpty()) return
        job?.cancel()
        ahead = null
        ref = albumRef
        job = kotlinx.coroutines.GlobalScope.launch(Dispatchers.Default) {
            try {
                val needs = dagger.hilt.EntryPoints.get(app, Needs::class.java)
                val name = needs.client().albumNameOf(albumRef) ?: (title to artist).takeIf { title.isNotBlank() }
                val read = AlbumAhead(needs.library().albumOnDevice(albumRef, name), SystemClock.uptimeMillis(), name)
                if (ref == albumRef) ahead = read
                read.learnTags(albumRef)
                read.learnThemes(app)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The page reads it itself, as it does when it is opened from elsewhere.
            }
        }
    }

    /** What was read of [albumRef], if it was, and only just: for the page that opens on it. */
    fun of(albumRef: String): AlbumAhead? = ahead?.takeIf { ref == albumRef && it.fresh(SystemClock.uptimeMillis()) }
}
