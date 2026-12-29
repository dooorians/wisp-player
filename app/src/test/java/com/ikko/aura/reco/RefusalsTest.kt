package com.ikko.aura.reco

import com.ikko.aura.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RefusalsTest {
    private fun track(id: String, artist: String = "MARINA") =
        Track(id = id, title = "T$id", artist = artist, album = "Froot", artistId = 0, albumId = 0, artworkUri = null, contentUri = android.net.TestUri.INSTANCE, durationMs = 200_000)

    private fun row(kind: FeedbackKind, subject: String, atMs: Long = 1L) = FeedbackEntity(kind.name, subject, "MARINA", "x", atMs, null)

    private fun affinity(rows: List<FeedbackEntity>) = TasteProfileBuilder.build(
        ProfileInputs(
            listens = listOf(listen("Hit", "MARINA")),
            feedback = rows.map { FeedbackRecord(FeedbackKind.valueOf(it.kind), it.subject, it.artist, it.title, NOW, it.context) },
            nowMs = NOW,
        ),
    ).affinity("marina")

    @Test fun `refusing an album never blocks its artist`() {
        val rows = RefusalRows.album("PL1", "Froot", "MARINA", NOW, null) + RefusalRows.songsOfAlbum(listOf(track("1"), track("2")), emptyList(), NOW, null)
        assertTrue(rows.none { it.kind == FeedbackKind.BLOCK_ARTIST.name })
    }

    @Test fun `its songs are set aside, and the artist goes down once whatever their number`() {
        val album = RefusalRows.album("PL1", "Froot", "MARINA", NOW, null)
        val songs = RefusalRows.songsOfAlbum((1..14).map { track("$it") }, emptyList(), NOW, null)
        assertEquals(14, songs.size)
        assertEquals(affinity(album), affinity(album + songs), 1e-9)
        assertTrue(affinity(album) < affinity(emptyList()))
        assertTrue(affinity(album) > 0.0)
    }

    @Test fun `a song refused by itself before stays refused by itself`() {
        val songs = RefusalRows.songsOfAlbum(listOf(track("1"), track("2")), listOf(row(FeedbackKind.DISLIKE, "1")), NOW, null)
        assertEquals(listOf("2"), songs.map { it.subject })
    }

    @Test fun `taking it back leaves the answers exactly as they were`() {
        val before = listOf(row(FeedbackKind.LIKE, "1", 5L), row(FeedbackKind.KNOWN, "2"), row(FeedbackKind.DISLIKE, "other"))
        val now = listOf(row(FeedbackKind.HIDE, "1", 9L), row(FeedbackKind.KNOWN, "2"), row(FeedbackKind.HIDE, "2", 9L), row(FeedbackKind.DISLIKE, "other"), row(FeedbackKind.LIKE, "elsewhere"))
        val back = RefusalRows.takeBack(before.filter { it.subject in setOf("1", "2") }, now, setOf("1", "2"))
        val after = (now.filterNot { n -> back.remove.any { it.kind == n.kind && it.subject == n.subject } }.associateBy { it.kind to it.subject } +
            back.put.associateBy { it.kind to it.subject }).values.toSet()
        assertEquals((before + row(FeedbackKind.LIKE, "elsewhere")).toSet(), after)
    }

    @Test fun `the message names what went, and offers to block only a real artist`() {
        val album = Refusal(1, Refusal.Kind.ALBUM, "Froot", RefusalRows.blockable("MARINA"))
        assertEquals("Album écarté", album.title)
        assertEquals("Ne plus proposer MARINA", album.blockLabel)
        assertEquals("Titre écarté", Refusal(2, Refusal.Kind.SONG, "Ruin", "MARINA").title)
        assertNull(Refusal(3, Refusal.Kind.ALBUM, "Best of", RefusalRows.blockable("Various Artists")).blockLabel)
        assertNull(Refusal(4, Refusal.Kind.ARTIST, "MARINA", "MARINA").blockLabel)
        assertEquals("Rihanna", RefusalRows.blockable("Rihanna feat. Drake"))
        assertNull(RefusalRows.blockable(" "))
    }
}
