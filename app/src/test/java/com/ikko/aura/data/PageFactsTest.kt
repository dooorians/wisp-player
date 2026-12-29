package com.ikko.aura.data

import com.ikko.aura.data.deezer.DeezerAlbumMeta
import com.ikko.aura.data.musicbrainz.SubGenres
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageFactsTest {
    private class Disk(val kept: MutableMap<String, String> = java.util.concurrent.ConcurrentHashMap()) : FactsDisk {
        override fun all() = kept.toMap()
        override fun put(key: String, value: String) { kept[key] = value }
    }

    private class Library(
        val genres: Map<String, String> = emptyMap(),
        val years: Map<String, Int> = emptyMap(),
        val tags: Map<String, List<String>> = emptyMap(),
    ) : FactsLibrary {
        val saved = ArrayList<Triple<String, Int, String?>>()
        override suspend fun genreOfAlbum(ref: String) = genres[ref]
        override suspend fun yearOfAlbum(ref: String) = years[ref] ?: 0
        override suspend fun tagsOfArtist(key: String) = tags[key].orEmpty()
        override suspend fun tagsOfArtists() = tags
        override suspend fun saveAlbum(ref: String, year: Int, genre: String?) { saved += Triple(ref, year, genre) }
    }

    private val asked = AtomicInteger()
    private var clock = 1_000_000L
    private var online = true

    private fun facts(
        disk: Disk = Disk(),
        library: Library = Library(),
        style: suspend (String) -> String? = { null },
        meta: suspend (String, String) -> DeezerAlbumMeta? = { _, _ -> null },
    ) = PageFacts(
        disk, library,
        albumMeta = { a, t -> asked.incrementAndGet(); meta(a, t) },
        artistStyle = { asked.incrementAndGet(); style(it) },
        online = { online }, now = { clock },
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )

    private val album = AlbumAsk("REF", "Imaginal Disk", "Magdalena Bay")

    @Test
    fun `a style and a year already on the device are whole with nothing asked`() = runBlocking {
        val f = facts(library = Library(years = mapOf("REF" to 2024), tags = mapOf("magdalena bay" to listOf("american", "pop", "synthpop"))))
        val line = f.known(album)
        assertEquals("Synthpop", line.genre)
        assertEquals(2024, line.year)
        assertTrue(line.settled)
        assertEquals(0, asked.get())
    }

    @Test
    fun `what is missing holds the line, is asked once, and is there at the next launch`() = runBlocking {
        val disk = Disk()
        val f = facts(disk, style = { "Synth-Pop" }, meta = { _, _ -> DeezerAlbumMeta(2024, "Pop") })
        val first = f.known(album)
        assertFalse(first.settled)
        val done = f.completeForPage(album, 0, null, sinceMs = 0)
        assertEquals("Synth-Pop", done.genre)
        assertEquals(2024, done.year)
        val requests = asked.get()

        val next = facts(disk)
        next.load()
        val line = next.known(album)
        assertTrue(line.settled)
        assertEquals("Synth-Pop" to 2024, line.genre to line.year)
        assertEquals("Synth-Pop", next.artistStyleNow("Magdalena Bay"))
        assertEquals(requests, asked.get())
    }

    @Test
    fun `an album learnt by its name is known on the page that found its reference`() = runBlocking {
        val f = facts(library = Library(tags = mapOf("djo" to listOf("indie pop"))), meta = { _, _ -> DeezerAlbumMeta(2022, null) })
        val named = AlbumAsk("", "DECIDE", "Djo")
        f.complete(named)
        val line = f.known(AlbumAsk("OLAK", "DECIDE (Deluxe)", "Djo"), alsoNamed = named)
        assertTrue(line.settled)
        assertEquals(2022, line.year)
    }

    @Test
    fun `a page does not wait for ever, and what comes later is kept for the next time`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val f = facts(style = { gate.await(); "Shoegaze" }, meta = { _, _ -> DeezerAlbumMeta(1991, null) })
        val shown = withTimeout(4_000) { f.completeForPage(album, 0, null, sinceMs = 0) }
        assertTrue(shown.settled)
        assertNull(shown.genre)
        gate.complete(Unit)
        withTimeout(4_000) { while (!f.known(album).settled) delay(10) }
        assertEquals("Shoegaze" to 1991, f.known(album).let { it.genre to it.year })
    }

    @Test
    fun `an album that came on screen has its whole line in the first frame of its page`() = runBlocking {
        val library = Library()
        val f = facts(library = library, style = { "Dub" }, meta = { _, t -> DeezerAlbumMeta(2020, if (t == "Sans genre") null else "Dance") })
        val tile = AlbumAsk("", "On Your Mind", "Shaun Frank")
        assertNull(f.knownNow(tile))
        repeat(3) { f.seen(tile) }
        f.seen(AlbumAsk("", "Sans genre", "Personne"))
        withTimeout(4_000) { while (f.knownNow(tile) == null || f.knownNow(AlbumAsk("", "Sans genre", "Personne")) == null) delay(10) }
        // The page asks by reference: the name is what joins the two.
        assertEquals("Dance" to 2020, f.knownNow(AlbumAsk("OLAK", "On Your Mind", "Shaun Frank"))!!.let { it.genre to it.year })
        assertEquals("Dub", f.knownNow(AlbumAsk("", "Sans genre", "Personne"))!!.genre)
        assertEquals(3, asked.get())
        assertTrue(library.saved.isEmpty())
    }

    @Test
    fun `an artist that came on screen has their style, and nothing is asked again`() = runBlocking {
        val f = facts(style = { "Shoegaze" })
        f.seen(AlbumAsk("", "", "Slowdive"))
        withTimeout(4_000) { while (f.artistStyleNow("Slowdive") == null) delay(10) }
        f.seen(AlbumAsk("", "", "Slowdive"))
        delay(100)
        assertEquals("Shoegaze", f.artistStyleNow("Slowdive"))
        assertEquals(1, asked.get())
    }

    @Test
    fun `an album seen while the catalogues are silent is not taken for one without a year`() = runBlocking {
        val f = facts()
        f.seen(album)
        withTimeout(4_000) { while (asked.get() < 2) delay(10) }
        delay(100)
        assertFalse(f.known(album).settled)
    }

    @Test
    fun `an empty note under its reference does not hide what is known under its name`() = runBlocking {
        val f = facts(Disk(mutableMapOf("r:REF" to "\u00010\u00011\u00011000000", "n:magdalena bay|imaginal disk" to "Synthpop\u00012024\u00010\u00011000000")))
        f.load()
        assertEquals("Synthpop" to 2024, f.knownNow(album)?.let { it.genre to it.year })
    }

    @Test
    fun `a page already open does not wait at all`() = runBlocking {
        val f = facts(meta = { _, _ -> delay(300); DeezerAlbumMeta(1991, "Rock") })
        assertEquals(0, f.completeForPage(album, 0, null, sinceMs = 5_000).year)
        withTimeout(4_000) { while (f.knownNow(album) == null) delay(10) }
        assertEquals(1991, f.knownNow(album)!!.year)
    }

    @Test
    fun `two askings of one album are one`() = runBlocking {
        val f = facts(style = { "Soul" }, meta = { _, _ -> delay(100); DeezerAlbumMeta(1971, null) })
        listOf(async { f.complete(album) }, async { f.complete(album) }).awaitAll().forEach { assertEquals(1971, it.year) }
        assertEquals(2, asked.get())
    }

    @Test
    fun `what no catalogue has is not asked again before a few days, nor taken for an answer offline`() = runBlocking {
        val f = facts()
        f.complete(album)
        assertTrue(f.known(album).settled)
        clock += PageFacts.ASK_AGAIN_MS + 1
        assertFalse(f.known(album).settled)

        val lost = facts(meta = { _, _ -> online = false; null })
        lost.complete(album)
        online = true
        assertFalse(lost.known(album).settled)
    }

    @Test
    fun `offline, the page does not wait`() = runBlocking {
        online = false
        assertTrue(facts().known(album).settled)
    }

    @Test
    fun `the years of an artist's page serve its albums`() = runBlocking {
        val f = facts(library = Library(tags = mapOf("djo" to listOf("indie pop"))))
        f.load()
        f.noteYears("Djo", listOf("Twenty Twenty" to 2019, "Sans année" to 0))
        assertEquals(2019, f.known(AlbumAsk("X", "Twenty Twenty", "Djo")).year)
        assertTrue(f.known(AlbumAsk("X", "Twenty Twenty", "Djo")).settled)
        assertFalse(f.known(AlbumAsk("Y", "Sans année", "Djo")).settled)
    }

    @Test
    fun `learning ahead asks each album once, never MusicBrainz, and leaves the style to the page`() = runBlocking {
        val styles = AtomicInteger()
        val library = Library()
        val f = facts(library = library, style = { styles.incrementAndGet(); "Dub" }, meta = { _, t -> DeezerAlbumMeta(if (t == "A") 2001 else 0, null) })
        f.learnAhead(listOf(AlbumAsk("", "A", "X"), AlbumAsk("", "A", "X"), AlbumAsk("", "B", "X"))) {}
        withTimeout(5_000) { while (f.known(AlbumAsk("", "A", "X")).year == 0 || asked.get() < 2) delay(20) }
        delay(600)
        assertEquals(2, asked.get())
        assertEquals(0, styles.get())
        assertTrue(library.saved.isEmpty())
        assertFalse(f.known(AlbumAsk("", "A", "X")).settled)
    }

    @Test
    fun `a JioSaavn year found on its songs is not taken for the album's`() = runBlocking {
        val f = facts(library = Library(years = mapOf("jiosaavn:1" to 2020), tags = mapOf("djo" to listOf("indie pop"))))
        assertFalse(f.known(AlbumAsk("jiosaavn:1", "DECIDE", "Djo")).settled)
    }

    @Test
    fun `the style is the most specific one, not a country nor a decade`() {
        assertEquals("K-Pop", SubGenres.pick(listOf("girl group", "k-pop", "korean")))
        assertEquals("Pop", SubGenres.pick(listOf("french", "pop", "70s")))
        assertEquals("Contemporary R&B", SubGenres.pick(listOf("r&b", "contemporary r&b").drop(1)))
        assertNull(SubGenres.pick(listOf("japanese", "2010s")))
    }

    @Test
    fun `what listeners write that is no style never gets on a page`() {
        for (junk in listOf("Queer", "female vocals", "my top songs", "Pennsylvania", "rapist", "bogus artist", "likedis auto", "female fronted metal", "pop and chart", "pianist"))
            assertFalse(junk, SubGenres.isStyle(junk))
        for (style in listOf("Glitch Pop", "Rap/Hip Hop", "Chanson française", "R&B", "UK Garage", "Shoegaze", "trip-hop", "drum and bass", "new age", "K-Pop", "Electro", "Metalcore", "neo-soul", "Bollywood", "visual kei", "J-Rock"))
            assertTrue(style, SubGenres.isStyle(style))
        assertEquals("Synth-Pop", SubGenres.pick(listOf("queer", "my top songs", "synth-pop")))
        assertEquals("Rap français", SubGenres.pick(listOf("rap", "rap francais")))
    }

    @Test
    fun `a label kept before that is no style is not shown again`() = runBlocking {
        val disk = Disk(java.util.concurrent.ConcurrentHashMap(mapOf("a:djo" to "Queer", "n:djo|decide" to "Queer\u00012022\u00010\u00011")))
        val f = facts(disk, Library(genres = mapOf("R" to "Queer"), tags = mapOf("djo" to listOf("indie pop"))))
        f.load()
        assertEquals("Indie pop".lowercase(), f.artistStyleNow("Djo")?.lowercase())
        val line = f.known(AlbumAsk("R", "DECIDE", "Djo"))
        assertEquals("Indie Pop" to 2022, line.genre to line.year)
    }
}
