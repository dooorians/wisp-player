package com.ikko.aura.source.ytm

import com.ikko.aura.catalog.YtmDownloadEntity
import java.io.IOException
import java.net.SocketTimeoutException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadRetryTest {
    private val now = 100 * DownloadRetry.REST_MS
    private fun row(key: String, state: String = "FAILED", ago: Long = DownloadRetry.REST_MS) = YtmDownloadEntity(key, state, "", "", 0, 0, now - ago)
    private fun due(vararg rows: YtmDownloadEntity, refuses: Boolean = false, tries: (String) -> Int = { 0 }) =
        DownloadRetry.due(rows.toList(), now, refuses, tries)

    @Test
    fun `no network or a refusal of YouTube is not a failure of the song`() {
        assertEquals(DownloadRetry.Outcome.LATER, DownloadRetry.outcomeOf(SocketTimeoutException(), online = false))
        assertEquals(DownloadRetry.Outcome.LATER, DownloadRetry.outcomeOf(RuntimeException(YtmBlockedException(1)), online = true))
        assertEquals(DownloadRetry.Outcome.FAILED, DownloadRetry.outcomeOf(SocketTimeoutException(), online = true))
    }

    @Test
    fun `only a cut connection is asked twice at once`() {
        assertTrue(DownloadRetry.isCut(SocketTimeoutException()))
        assertTrue(DownloadRetry.isCut(IOException("HTTP 503")))
        assertFalse(DownloadRetry.isCut(IOException("HTTP 404")))
        assertFalse(DownloadRetry.isCut(IOException("no audio stream for x")))
        assertFalse(DownloadRetry.isCut(YtmBlockedException(1)))
    }

    @Test
    fun `a refused song is taken from its twin only when it is the very recording`() {
        fun twin(title: String, artist: String, ms: Long) =
            FlacTwins.canStandFor("Saturn", "SZA", 187_000, title, artist, ms)
        assertTrue(twin("Saturn", "SZA", 186_000))
        assertFalse(twin("Saturn", "SZA", 201_000))
        assertFalse(twin("Saturn (Live)", "SZA", 187_000))
        assertFalse(twin("Saturn", "Stevie Wonder", 187_000))
        assertTrue(DownloadRetry.isUnavailable(RuntimeException(org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException("gone"))))
        assertFalse(DownloadRetry.isUnavailable(YtmBlockedException(1)))
    }

    @Test
    fun `failed songs come back after a rest, the oldest first, and not for ever`() {
        val rested = DownloadRetry.REST_MS
        assertEquals(
            listOf("ytm:old", "jiosaavn:1"),
            due(row("jiosaavn:1"), row("ytm:old", ago = rested * 2), row("ytm:fresh", ago = rested - 1), row("ytm:done", "DONE"), row("ytm:gone")) {
                if (it == "ytm:gone") DownloadRetry.MAX_TRIES else 0
            },
        )
    }

    @Test
    fun `while YouTube refuses, the other sources alone are asked again`() {
        assertEquals(listOf("jiosaavn:1"), due(row("ytm:1"), row("jiosaavn:1"), refuses = true))
    }

    @Test
    fun `a restored backup's hundreds of missing files come back a few at a time`() {
        assertEquals(DownloadRetry.PER_RESUME, due(*Array(300) { row("ytm:$it") }).size)
    }

    @Test
    fun `un fichier refusé se cherche ailleurs, pas une coupure ni un blocage de YouTube`() {
        assertTrue(DownloadRetry.isRefused(IOException("${DownloadRetry.REFUSED}: ytm:zXPQYk35ltw")))
        assertTrue(DownloadRetry.isRefused(IOException("No extension stream for addon:x/1")))
        assertTrue(DownloadRetry.isRefused(RuntimeException(org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException("gone"))))
        assertFalse(DownloadRetry.isRefused(SocketTimeoutException()))
        assertFalse(DownloadRetry.isRefused(IOException("cannot rename")))
        assertFalse(DownloadRetry.isRefused(YtmBlockedException(1)))
        assertFalse(DownloadRetry.isCut(IOException("${DownloadRetry.REFUSED}: x")))
    }

    @Test
    fun `seul le même enregistrement remplace un titre refusé`() {
        fun ok(title: String, artist: String, ms: Long) = FlacTwins.canStandFor("Walk of Fame (Edit)", "MILEY", 218_000, title, artist, ms)
        assertTrue(ok("Walk of Fame (Edit)", "Miley Cyrus", 218_000))
        assertTrue(ok("Walk of Fame (feat. Brittany Howard) [Single Version]", "Miley Cyrus", 219_000))
        assertFalse(ok("Walk of Fame", "Miley Cyrus", 361_000))
        assertFalse(ok("Walk of Fame (Live)", "Miley Cyrus", 218_000))
        assertFalse(ok("Walk of Fame", "Milena", 218_000))
        assertFalse(ok("Walk of Fame", "Miley Cyrus", 0))
        assertTrue(FlacTwins.canStandFor("Material Lover", "SIENNA SPIRO", 179_000, "Material Lover", "Sienna Spiro", 178_000))
    }

    @Test
    fun `un titre garde le numéro de l'album quand d'autres manquent`() {
        assertEquals(listOf(1, 2, 3, 5, 13), AlbumTitles.numbersOf(listOf(1, 2, 3, 5, 13)))
        assertEquals(listOf(1, 2, 3, 4), AlbumTitles.numbersOf(listOf(1, 2, 1, 2)))
        assertEquals(listOf(1, 2), AlbumTitles.numbersOf(listOf(4, 0)))
    }
}
