package com.ikko.aura.data.playlist

import android.net.TestUri
import com.ikko.aura.data.model.Track
import com.ikko.aura.reco.ListenHistory
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmartRuleTest {
    private val zone = ZoneId.of("Europe/Paris")
    private fun at(month: Int, day: Int, hour: Int = 12, year: Int = 2027) =
        LocalDateTime.of(year, month, day, hour, 0).atZone(zone).toInstant().toEpochMilli()

    /** Un mercredi. */
    private val now = at(6, 16)
    private val minute = 60_000L

    private fun track(id: String, title: String = "Titre $id", addedMs: Long = 0L) = Track(
        id = id, title = title, artist = "Artiste", album = "Album", artistId = 1, albumId = 1,
        artworkUri = null, contentUri = TestUri.INSTANCE, durationMs = 200_000, addedAtSec = addedMs / 1000,
    )

    private fun play(track: Track, endedAt: Long, playedMs: Long = 3 * minute) = SongPlay(track.id, track.title, track.artist, endedAt, playedMs)

    private fun input(
        library: List<Track> = emptyList(), others: List<Track> = emptyList(), likes: Map<String, Long> = emptyMap(),
        plays: List<SongPlay> = emptyList(), finished: List<SongFinished> = emptyList(), refused: Set<String> = emptySet(),
    ) = SmartInput(library, (others + library).associateBy { it.id }, likes, plays.sortedBy { it.endedAtMs }, finished, refused)

    private fun ids(rule: SmartRule, input: SmartInput) = smartSongs(rule, input, now, zone).map { it.track.id }

    @Test
    fun `liked and never replayed - the listen the heart was given in does not count, a later one does`() {
        val (a, b, c) = listOf("a", "b", "c").map { track(it) }
        val liked = at(6, 1)
        val i = input(
            listOf(a, b, c), likes = mapOf("a" to liked, "b" to liked, "c" to liked + minute),
            // a : aimé au milieu de l'écoute. b : relancé le lendemain. c : jamais entendu.
            plays = listOf(play(a, liked + minute), play(b, liked + minute), play(b, at(6, 2))),
        )
        assertEquals(listOf("c", "a"), ids(SmartRule(SmartKind.LIKED_NEVER_REPLAYED), i))
    }

    @Test
    fun `without its listens, a song's counter says whether it was replayed`() {
        val (a, b) = listOf("a", "b").map { track(it) }
        val liked = at(1, 5)
        val i = input(
            listOf(a, b), likes = mapOf("a" to liked, "b" to liked),
            finished = listOf(SongFinished("a", liked + 2 * minute), SongFinished("b", liked + 24 * 60 * minute)),
        )
        assertEquals(listOf("a"), ids(SmartRule(SmartKind.LIKED_NEVER_REPLAYED), i))
    }

    @Test
    fun `forgotten likes - the longest unheard first, neither the ones heard since nor the new likes`() {
        val (a, b, c, d) = listOf("a", "b", "c", "d").map { track(it) }
        val i = input(
            listOf(a, b, c, d),
            likes = mapOf("a" to at(1, 1), "b" to at(1, 1), "c" to at(1, 1), "d" to at(6, 10)),
            plays = listOf(play(a, at(4, 1)), play(b, at(2, 1)), play(c, at(6, 1))),
        )
        assertEquals(listOf("b", "a"), ids(SmartRule(SmartKind.LIKED_FORGOTTEN, SmartPeriod.ONE_MONTH), i))
        assertEquals(listOf("b"), ids(SmartRule(SmartKind.LIKED_FORGOTTEN, SmartPeriod.THREE_MONTHS), i))
    }

    @Test
    fun `added - by the calendar's week, month and year, the last first`() {
        val i = input(
            listOf(
                track("lundi", addedMs = at(6, 14, 0)), track("dimanche", addedMs = at(6, 13, 23)),
                track("mai", addedMs = at(5, 31, 23)), track("avant", addedMs = at(12, 31, 23, 2026)), track("sans date"),
            ),
        )
        assertEquals(listOf("lundi"), ids(SmartRule(SmartKind.ADDED, SmartPeriod.WEEK), i))
        assertEquals(listOf("lundi", "dimanche"), ids(SmartRule(SmartKind.ADDED, SmartPeriod.MONTH), i))
        assertEquals(listOf("lundi", "dimanche", "mai"), ids(SmartRule(SmartKind.ADDED, SmartPeriod.YEAR), i))
    }

    @Test
    fun `most played - by count then the last heard, a file and its stream together, and a song that is not kept`() {
        val file = track("12", "Chanson")
        val stream = track("ytm:x", "Chanson")
        val online = track("ytm:o", "Autre")
        val once = track("3", "Une fois")
        val i = input(
            listOf(file, once), others = listOf(stream, online),
            plays = listOf(
                play(file, at(6, 2)), play(stream, at(6, 3)),
                play(online, at(6, 4)), play(online, at(6, 5)),
                play(once, at(6, 6)), play(once, at(5, 6)),
            ),
        )
        assertEquals(listOf("ytm:o", "12", "3"), ids(SmartRule(SmartKind.MOST_PLAYED, SmartPeriod.MONTH), i))
        assertEquals(listOf("3", "ytm:o", "12"), ids(SmartRule(SmartKind.MOST_PLAYED, SmartPeriod.YEAR), i))
        assertEquals(listOf("3"), ids(SmartRule(SmartKind.MOST_PLAYED, SmartPeriod.YEAR, 1), i))
    }

    @Test
    fun `the listens put aside after the tests stay out of the ranking, but the song was heard`() {
        val a = track("a")
        val i = input(listOf(a), plays = listOf(play(a, ListenHistory.SET_ASIDE_BEFORE_MS - minute)))
        assertEquals(emptyList<String>(), ids(SmartRule(SmartKind.MOST_PLAYED, SmartPeriod.ALL), i))
        assertEquals(emptyList<String>(), ids(SmartRule(SmartKind.NEVER_PLAYED), i))
    }

    @Test
    fun `never played - nor under another id, nor by its counter, nor refused`() {
        val file = track("1", "Entendue en ligne")
        val i = input(
            listOf(file, track("2"), track("3"), track("4"), track("5", addedMs = at(6, 1))),
            others = listOf(track("ytm:e", "Entendue en ligne")),
            plays = listOf(play(track("ytm:e", "Entendue en ligne"), at(6, 2))),
            finished = listOf(SongFinished("2", at(1, 1))), refused = setOf("3"),
        )
        assertEquals(listOf("5", "4"), ids(SmartRule(SmartKind.NEVER_PLAYED), i))
    }

    @Test
    fun `a rule is read back as written, and what is not one is none`() {
        SmartKind.entries.forEach { kind ->
            (kind.periods.ifEmpty { listOf(kind.defaultPeriod) }).forEach { p ->
                SmartRule.LIMITS.forEach { l -> SmartRule(kind, p, l).let { assertEquals(it, SmartRule.read(it.written())) } }
            }
        }
        assertNull(SmartRule.read(null))
        assertNull(SmartRule.read("AUTRE|YEAR|50"))
        assertEquals(SmartRule(SmartKind.MOST_PLAYED), SmartRule.read("MOST_PLAYED|SIECLE"))
    }

    @Test
    fun `no name a rule gives is taken for a mix's`() {
        // Une playlist qui porte le nom d'un mix en prend la pochette, et l'accueil ne la montre pas.
        for (kind in SmartKind.entries) for (p in kind.periods.ifEmpty { listOf(kind.defaultPeriod) }) {
            val title = SmartRule(kind, p).title
            assertNull(title, com.ikko.aura.ui.components.mixCoverForPlaylist(5L, title))
            assert(title != "Les plus écoutés")
        }
    }

    @Test
    fun `a smart playlist is listed with what its rule gathers, the others as they are`() {
        val rule = SmartRule(SmartKind.NEVER_PLAYED)
        val own = PlaylistSummary(1, "À moi", 1, listOf("z"))
        val listed = listOf(own, PlaylistSummary(2, "Jamais écoutés", 0))
            .withSmart(mapOf(2L to rule), mapOf(2L to SmartContent(listOf("a", "b"), listOf(3L, 4L), listOf("c"), null)))
        assertEquals(own, listed[0])
        assertEquals(PlaylistSummary(2, "Jamais écoutés", 2, listOf("a", "b"), listOf("c"), 0L, listOf(3L, 4L), rule), listed[1])
    }

    @Test
    fun `the kept list is read back without its songs`() {
        val content = mapOf(7L to SmartContent(listOf("1", "ytm:é"), listOf(5L, 6L), listOf("https://x/y"), listOf(track("1"))))
        assertEquals(content.mapValues { it.value.copy(tracks = null) }, SmartNotes.read(SmartNotes.write(content)))
    }
}
