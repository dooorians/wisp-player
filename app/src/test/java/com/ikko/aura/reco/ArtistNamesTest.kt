package com.ikko.aura.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistNamesTest {

    @Test fun `case accents and topic suffix are one artist`() {
        assertEquals(ArtistNames.key("Beyoncé"), ArtistNames.key("BEYONCE - Topic"))
        assertEquals("rina sawayama", ArtistNames.key("Rina Sawayama - Topic"))
    }

    @Test fun `stylized dollar signs in names match standard spelling`() {
        assertEquals("kesha", ArtistNames.key("Ke\$ha"))
        assertEquals(ArtistNames.key("Kesha"), ArtistNames.key("Ke\$ha"))
        assertEquals(listOf("kesha"), ArtistNames.split("Ke\$ha"))
        assertTrue(ArtistNames.anyCompatible(ArtistNames.split("Kesha"), ArtistNames.split("Ke\$ha")))
        assertEquals("asap rocky", ArtistNames.key("A\$AP Rocky"))
    }

    @Test fun `a credit line is split into its artists`() {
        assertEquals(listOf("grimes", "poppy", "kid cudi"), ArtistNames.split("Grimes, Poppy & Kid Cudi"))
        assertEquals(listOf("ac/dc"), ArtistNames.split("AC/DC"))
        assertEquals(listOf("a", "b"), ArtistNames.split("A x B"))
    }

    @Test fun `artists ending with X are not stripped by collaboration separator`() {
        assertEquals(listOf("allie x"), ArtistNames.split("Allie X"))
        assertEquals(listOf("allie x"), ArtistNames.split("allie x"))
        assertEquals(listOf("allie x"), ArtistNames.split("Allie X - Topic"))
        assertEquals(listOf("allie x", "troye sivan"), ArtistNames.split("Allie X, Troye Sivan"))
        assertEquals(listOf("allie x", "mitski"), ArtistNames.split("Allie X & Mitski"))
        assertEquals(listOf("lil nas x"), ArtistNames.split("Lil Nas X"))
        assertEquals(listOf("lil nas x", "billy ray cyrus"), ArtistNames.split("Lil Nas X feat. Billy Ray Cyrus"))
        assertEquals(listOf("drake", "future"), ArtistNames.split("Drake x Future"))
    }

    @Test fun `featured artists in a title are credits`() {
        assertEquals(listOf("pinkpantheress"), ArtistNames.featuredIn("Wild And Alone (feat. PinkPantheress)"))
        assertEquals(listOf("a", "b"), ArtistNames.featuredIn("Song [ft. A & B]"))
        assertEquals(setOf("a", "b", "c"), ArtistNames.creditsOf("A", "Song (with B)", listOf("C")).toSet())
        assertEquals("a", ArtistNames.creditsOf("A", "Song (with B)", listOf("C")).first())
    }

    @Test fun `blocking an artist covers collaborations`() {
        val blocked = setOf("kid cudi")
        assertTrue(ArtistNames.involves(ArtistNames.creditsOf("Kid Cudi", "Day 'n' Nite"), "Kid Cudi", blocked))
        // As a featured artist in the title.
        assertTrue(ArtistNames.involves(ArtistNames.creditsOf("Grimes", "Song (feat. Kid Cudi)"), "Grimes", blocked))
        // As one of several artists of the field.
        assertTrue(ArtistNames.involves(ArtistNames.creditsOf("Grimes & Kid Cudi", "Song"), "Grimes & Kid Cudi", blocked))
        // As a featured artist a source lists apart.
        assertTrue(ArtistNames.involves(ArtistNames.creditsOf("Grimes", "Song", listOf("Kid Cudi")), "Grimes", blocked))
        assertFalse(ArtistNames.involves(ArtistNames.creditsOf("Grimes", "Song"), "Grimes", blocked))
    }

    @Test fun `a blocked name that is itself a group matches inside a longer credit`() {
        val blocked = setOf(ArtistNames.key("Tyler, The Creator"))
        assertTrue(ArtistNames.involves(ArtistNames.split("Tyler, The Creator & Kali Uchis"), "Tyler, The Creator & Kali Uchis", blocked))
        // But a single-word name is not matched inside another artist's name.
        assertFalse(ArtistNames.involves(ArtistNames.split("Steve Lacy"), "Steve Lacy", setOf("eve")))
    }

    @Test fun `the primary artist is the first one of the line`() {
        assertEquals("Grimes", ArtistNames.primary("Grimes, Poppy"))
        assertEquals("A", ArtistNames.primary("A feat. B"))
        assertEquals("A", ArtistNames.primary("A Ft B"))
        assertEquals("A", ArtistNames.primary("A Featuring B"))
        // A name that merely starts with those letters is not a credit.
        assertEquals("Mr Featherstone", ArtistNames.primary("Mr Featherstone"))
        assertEquals("Simon & Garfunkel", ArtistNames.primary("Simon & Garfunkel"))
        assertEquals("Simon", ArtistNames.primary("Simon & Garfunkel", beforeAmpersand = true))
        assertEquals(ArtistNames.key("Beyoncé"), ArtistNames.primaryKey("Beyoncé - Topic feat. Jay-Z"))
    }

    @Test fun `a name in its own script with a Latin alias is asked about by the alias`() {
        assertEquals("Reol", ArtistNames.askName("れをる (Reol)"))
        assertEquals("Reol", ArtistNames.askName("れをる（Reol）"))
        assertEquals("Radiohead", ArtistNames.askName("Radiohead"))
        // A Latin name with a note in brackets is the artist's own name, not an alias of another script.
        assertEquals("Beyoncé (Live)", ArtistNames.askName("Beyoncé (Live)"))
        assertEquals("Mone (もね)", ArtistNames.askName("Mone (もね)"))
    }

    @Test fun `a name that starts like another is someone else`() {
        listOf("Ariana" to "Ariana Grande", "Prince" to "Prince Royce", "Queen" to "Queen Naija", "James" to "James Blake").forEach { (a, b) ->
            assertFalse("$a / $b", ArtistNames.compatible(ArtistNames.key(a), ArtistNames.key(b)))
            assertFalse("$a / $b", ArtistNames.isCredited(a, b))
            assertFalse("$b / $a", ArtistNames.isCredited(b, a))
        }
        assertTrue(ArtistNames.compatible(ArtistNames.key("Jay-Z"), ArtistNames.key("JAY Z")))
        assertTrue(ArtistNames.mayBeShortFor("rebecca", "rebecca black"))
    }

    @Test fun `an artist whose name has a separator is one artist`() {
        assertTrue(ArtistNames.isCredited("Royal & the Serpent", "Royal & the Serpent"))
        assertTrue(ArtistNames.isCredited("Christine and the Queens", "Christine & The Queens"))
        assertTrue(ArtistNames.isCredited("Tyler, The Creator", "Tyler, The Creator, Kali Uchis"))
        assertTrue(ArtistNames.isCredited("Aly & AJ", "Song guest, Aly & AJ"))
        assertFalse(ArtistNames.isCredited("Royal & the Serpent", "Royal"))
        assertFalse(ArtistNames.isCredited("Tyler, The Creator", "Tyler Childers"))
        assertTrue(ArtistNames.isCredited("Selena Gomez", "Benny Blanco, Selena Gomez"))
        assertFalse(ArtistNames.isCredited("Selena Gomez", "Benny Blanco, Selena Gomez", first = 1))
        assertEquals(listOf("Benny Blanco, Selena Gomez", "Benny Blanco"), ArtistNames.leading("Benny Blanco, Selena Gomez"))
        assertEquals(listOf("Allie X"), ArtistNames.leading("Allie X"))
    }

    @Test fun `two artists told apart by their accents are not mixed`() {
        val both = listOf("Jäde", "JADE", "Jäde, Someone")
        assertEquals(listOf("Jäde", "Jäde, Someone"), ArtistNames.closestSpelling("Jäde", both) { it })
        assertEquals(listOf("JADE"), ArtistNames.closestSpelling("Jade", both) { it })
        // Typed without its accents: nothing is lost.
        assertEquals(listOf("Angèle"), ArtistNames.closestSpelling("Angele", listOf("Angèle")) { it })
    }
}
