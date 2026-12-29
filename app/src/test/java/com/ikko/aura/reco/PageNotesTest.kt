package com.ikko.aura.reco

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PageNotesTest {
    @Test
    fun `what a song's page said comes back as it was`() {
        val full = Verification(true, Release.ofDate(LocalDate.of(2026, 12, 4)), listOf("Music", "pop"), "Album", true, listOf("Angèle", "Damso"))
        assertEquals(full, PageNotes.read(PageNotes.write(full)))
        val bare = Verification(false)
        assertEquals(bare, PageNotes.read(PageNotes.write(bare)))
        assertNull(PageNotes.read("not json"))
    }
}
