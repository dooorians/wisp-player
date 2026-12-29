package com.ikko.aura.data.home

import androidx.compose.runtime.Immutable
import com.ikko.aura.data.RecentShortcutKey
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.playlist.PlaylistSummary
import org.json.JSONArray
import org.json.JSONObject

/**
 * One of the four shortcuts at the top of Home: an album, a playlist ("Favoris" is one) or an artist, as [key] says (see [RecentShortcutKey]).
 * It holds all its tile shows, so that the tile is there on the first frame of a launch, before the library is read.
 */
@Immutable
data class HomeShortcut(
    val key: String,
    val title: String,
    val album: Album? = null,
    /** With its covers in [PlaylistSummary.coverUris], and not its songs. */
    val playlist: PlaylistSummary? = null,
    /** The picture the listener gave the playlist. */
    val customCover: String? = null,
)

object HomeShortcuts {
    const val PLACES = 4

    /**
     * The four: [pinned] first, in the order they were pinned, then [recents], the last listened to first, then [fallback] when there are not
     * enough. A key [cardOf] has nothing for (a deleted playlist, a blocked artist) leaves its place to the next.
     */
    fun arrange(pinned: List<String>, recents: List<String>, fallback: List<Album>, cardOf: (String) -> HomeShortcut?): List<HomeShortcut> {
        val out = ArrayList<HomeShortcut>(PLACES)
        val seen = HashSet<String>()
        fun add(card: HomeShortcut) {
            // The same record can be there under two numbers (its files and its stream): it is one shortcut.
            val same = card.album?.let { "album|" + it.title.trim().lowercase() + "|" + it.artist.trim().lowercase() } ?: card.key
            if (card.key !in seen && same !in seen) { out += card; seen += card.key; seen += same }
        }
        for (key in pinned + recents) {
            if (out.size == PLACES) return out
            if (key !in seen) cardOf(key)?.let(::add)
        }
        for (album in fallback) {
            if (out.size == PLACES) break
            add(of(album))
        }
        return out
    }

    /**
     * What Home goes on showing while it is on screen: the places do not move under the finger, but each card is the present one.
     * Null when they cannot stay (one of them is gone, or there were not enough).
     */
    fun hold(shown: List<HomeShortcut>, cardOf: (String) -> HomeShortcut?): List<HomeShortcut>? {
        if (shown.size < PLACES) return null
        return shown.map { cardOf(it.key) ?: return null }
    }

    fun of(album: Album) = HomeShortcut(RecentShortcutKey.album(album.id), album.title, album = album)

    fun encode(cards: List<HomeShortcut>): String {
        val out = JSONArray()
        for (card in cards) {
            val o = JSONObject().put("k", card.key).put("t", card.title)
            card.album?.let { a ->
                o.put("a", a.artist).put("aid", a.artistId).put("u", a.artworkUri?.toString().orEmpty()).put("n", a.trackCount).put("y", a.year)
                    .put("r", a.remoteId.orEmpty())
            }
            card.playlist?.let { p -> o.put("n", p.trackCount).put("c", JSONArray(p.coverUris)).put("p", card.customCover.orEmpty()) }
            out.put(o)
        }
        return out.toString()
    }

    /** What [encode] wrote; what cannot be read is left out. */
    fun decode(text: String?, uriOf: (String) -> android.net.Uri? = { android.net.Uri.parse(it) }): List<HomeShortcut> {
        val arr = text?.takeIf { it.isNotBlank() }?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val key = o.optString("k")
            val title = o.optString("t").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val albumId = RecentShortcutKey.albumIdOf(key)
            val playlistId = RecentShortcutKey.playlistIdOf(key)
            when {
                albumId != null -> HomeShortcut(
                    key, title,
                    album = Album(
                        id = albumId, title = title, artist = o.optString("a"), artistId = o.optLong("aid"),
                        artworkUri = o.optString("u").takeIf { it.isNotBlank() }?.let(uriOf), trackCount = o.optInt("n"), year = o.optInt("y"),
                        remoteId = o.optString("r").takeIf { it.isNotBlank() },
                    ),
                )
                playlistId != null -> HomeShortcut(
                    key, title,
                    playlist = PlaylistSummary(
                        id = playlistId, name = title, trackCount = o.optInt("n"),
                        coverUris = o.optJSONArray("c")?.let { c -> (0 until c.length()).map { c.optString(it) } }.orEmpty(),
                    ),
                    customCover = o.optString("p").takeIf { it.isNotBlank() },
                )
                RecentShortcutKey.artistNameOf(key) != null -> HomeShortcut(key, title)
                else -> null
            }
        }
    }
}
