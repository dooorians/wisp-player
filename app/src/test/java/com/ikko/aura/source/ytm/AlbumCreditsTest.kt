package com.ikko.aura.source.ytm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumCreditsTest {
    private fun of(uploader: String, first: String = "Lady Gaga", artist: String = "Lady Gaga") = AlbumCredits.songArtist(uploader, first, artist)

    @Test fun `each song of a film's album is its own singer's`() {
        assertEquals("Lady Gaga", of("Lady Gaga"))
        assertEquals("Dua Lipa", of("Dua Lipa"))
        assertEquals("SZA", of("SZA - Topic"))
    }

    @Test fun `a channel not named as its artist is still the artist's`() {
        assertEquals("Damso", of("le rappeur Damso", first = "le rappeur Damso", artist = "Damso"))
        assertEquals("Lady Gaga", of("LadyGagaVEVO"))
        assertEquals("Lady Gaga", of(""))
    }

    @Test fun `only an album named after a film or a series is asked again`() {
        assertTrue(AlbumCredits.mayGatherArtists("The Devil Wears Prada 2 (Music From The Motion Picture)"))
        assertFalse(AlbumCredits.mayGatherArtists("Imaginal Disk"))
    }
}
