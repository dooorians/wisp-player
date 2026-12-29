package com.ikko.aura.reco

import com.ikko.aura.data.model.Track
import com.ikko.aura.data.playlist.PlaylistTrackEntity
import com.ikko.aura.i18n.tr

/** Ce que l'utilisateur vient d'écarter : l'app le lui dit, et il peut revenir dessus tant que le message est là. */
@androidx.compose.runtime.Immutable
data class Refusal(val id: Long, val kind: Kind, val name: String, /** L'artiste qu'il peut bloquer en plus ; null s'il n'y en a pas. */ val artist: String?) {
    enum class Kind { SONG, ALBUM, ARTIST }

    val title: String
        get() = when (kind) {
            Kind.SONG -> tr("Titre écarté", "Song Removed")
            Kind.ALBUM -> tr("Album écarté", "Album Removed")
            Kind.ARTIST -> tr("Artiste bloqué", "Artist Blocked")
        }

    val blockLabel: String? get() = artist?.takeIf { kind != Kind.ARTIST }?.let {
        val shown = TrackCredits.shownArtist(it)
        tr("Ne plus proposer $shown", "Don’t recommend $shown")
    }
}

/** Les réponses qu'écrit un refus, et celles qu'il faut remettre quand il est annulé. */
internal object RefusalRows {
    /** What a source puts in the artist field when an album has none: nobody to block. */
    private val NOT_AN_ARTIST = Regex("^(?:various(?: artists)?|va|v a|divers|artistes? divers|youtube music|jiosaavn|unknown|unknown artist|artiste inconnu)$")

    fun blockable(artist: String): String? =
        ArtistNames.primary(artist, beforeAmpersand = true).trim().takeIf { it.isNotEmpty() && !NOT_AN_ARTIST.matches(ArtistNames.key(it)) }

    /** The album under every key it answers to (its reference and its name): a row of Home knows it by one or the other. */
    fun album(ref: String?, title: String, artist: String, atMs: Long, context: String?): List<FeedbackEntity> =
        AlbumKeys.of(ref, title, artist).map { FeedbackEntity(FeedbackKind.DISLIKE_ALBUM.name, it, artist, title, atMs, context) }

    /**
     * The songs of a refused album: set aside, so that nothing proposes them, but not refused one by one, which counted against the artist
     * once a song. Those of [before] already refused by themselves stay so.
     */
    fun songsOfAlbum(tracks: List<Track>, before: List<FeedbackEntity>, atMs: Long, context: String?): List<FeedbackEntity> {
        val refused = before.filter { it.kind == FeedbackKind.DISLIKE.name }.mapTo(HashSet()) { it.subject }
        return tracks.filter { it.id !in refused }.map { FeedbackEntity(FeedbackKind.HIDE.name, it.id, it.artist, it.title, atMs, context) }
    }

    class Back(val remove: List<FeedbackEntity>, val put: List<FeedbackEntity>)

    /** What brings the answers about [subjects] from [now] to what they were [before]. */
    fun takeBack(before: List<FeedbackEntity>, now: List<FeedbackEntity>, subjects: Set<String>): Back {
        val was = before.mapTo(HashSet()) { it.kind to it.subject }
        val present = now.toHashSet()
        return Back(now.filter { it.subject in subjects && (it.kind to it.subject) !in was }, before.filter { it !in present })
    }
}

/** Tout ce qu'un refus a pu changer, tel que c'était juste avant. */
internal class BeforeRefusal(
    val subjects: Set<String>,
    val feedback: List<FeedbackEntity>,
    val favorites: List<PlaylistTrackEntity>,
    /** Les listes que l'app tient, et ce qu'elles proposaient : remises seulement si elles n'ont pas été refaites depuis. */
    val kept: List<PlaylistTrackEntity>,
    val items: List<RecoItemEntity>,
    val madeAt: Map<String, Long>,
    val scores: SmartTracker.Scores,
) {
    operator fun plus(more: BeforeRefusal) = BeforeRefusal(
        subjects + more.subjects, feedback + more.feedback.filter { it.subject !in subjects }, favorites + more.favorites, kept, items, madeAt, scores + more.scores,
    )
}
