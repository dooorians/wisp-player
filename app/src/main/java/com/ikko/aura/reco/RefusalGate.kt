package com.ikko.aura.reco

import com.ikko.aura.data.model.Track

/**
 * What the listener refused, checked on every song any source proposes to the automatic playback: an artist blocked (as the song's artist or
 * credited with "feat."), a song refused, an album refused. The ranker only knows a song's main artist; this knows its credits.
 *
 * [blocked]: artist keys ([ArtistNames.key]); [refusedSongs]: song ids; [refusedAlbums]: album keys ([AlbumKeys.of]).
 */
internal class RefusalGate(val blocked: Set<String>, val refusedSongs: Set<String>, val refusedAlbums: Set<String>) {
    fun allows(t: Track): Boolean =
        t.id !in refusedSongs &&
            !ArtistNames.involves(ArtistNames.creditsOf(t.artist, t.title), t.artist, blocked) &&
            (refusedAlbums.isEmpty() || AlbumKeys.of(t.remoteAlbumId, t.album, t.artist).none { it in refusedAlbums })
}
