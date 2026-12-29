package com.ikko.aura.ui.screens.album

import android.net.TestUri
import com.ikko.aura.data.model.Track
import com.ikko.aura.viewmodel.FileTags
import org.junit.Assert.assertEquals
import org.junit.Test

/** L'année sous le titre d'un album, et la même dans la fenêtre qui la change. */
class AlbumYearTest {
    private fun song(year: Int) = Track(
        id = "ytm:$year", title = "T", artist = "A", album = "B", artistId = 0, albumId = 0,
        artworkUri = null, contentUri = TestUri.INSTANCE, durationMs = 200_000, year = year,
    )

    @Test fun `songs without a year take the one known of their album`() =
        assertEquals(2018, albumYear(listOf(song(0), song(0)), FileTags("Electropop", 2018)))

    @Test fun `with nothing known of the album, its songs tell`() =
        assertEquals(2021, albumYear(listOf(song(0), song(2021)), FileTags()))

    @Test fun `nobody knows`() {
        assertEquals(0, albumYear(listOf(song(0)), FileTags()))
        assertEquals(0, albumYear(emptyList(), FileTags()))
    }
}
