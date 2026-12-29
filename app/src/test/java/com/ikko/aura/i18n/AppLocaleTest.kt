package com.ikko.aura.i18n

import com.ikko.aura.data.playlist.FAVORITES_PLAYLIST_ID
import com.ikko.aura.ui.components.barPhrase
import com.ikko.aura.util.durationWords
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLocaleTest {

    @After
    fun tearDown() {
        AppLocale.overrideForTest(null)
    }

    @Test
    fun languageCodeRoundTrips() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromCode(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromCode("system"))
        assertEquals(AppLanguage.FRENCH, AppLanguage.fromCode("fr"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromCode("en"))
        assertEquals("System", AppLanguage.SYSTEM.label(isEnglish = true))
        assertEquals("Système", AppLanguage.SYSTEM.label(isEnglish = false))
        assertEquals("Français", AppLanguage.FRENCH.label(isEnglish = true))
        assertEquals("English", AppLanguage.ENGLISH.label(isEnglish = false))
    }

    @Test
    fun barPhrasesAreConciseAndIdiomaticInBothLanguages() {
        val frenchAccent = Regex("[éèêëàâäîïôöùûüçÉÈÊËÀÂÄÎÏÔÖÙÛÜÇœŒ]")
        for (hour in listOf(7, 14, 20, 2)) {
            for (seed in 0 until 40) {
                val en = barPhrase(hour = hour, lastTitle = "Sunset", random = Random(seed), firstName = "Alex", isEnglish = true)
                assertTrue("English phrase too long ($en)", en.length <= 36)
                assertFalse("English phrase contains French accent: $en", frenchAccent.containsMatchIn(en))
                assertFalse("English phrase has space before ?: $en", en.contains(" ?"))

                val fr = barPhrase(hour = hour, lastTitle = "Sunset", random = Random(seed), firstName = "Alex", isEnglish = false)
                assertTrue("French phrase too long ($fr)", fr.length <= 38)
            }
        }
    }

    @Test
    fun formatHelpersSwitchCleanlyBetweenFrenchAndEnglish() {
        AppLocale.overrideForTest(AppLanguage.ENGLISH)
        assertEquals("1 song", formatTrackCount(1))
        assertEquals("12 songs", formatTrackCount(12))
        assertEquals("1 album", formatAlbumCount(1))
        assertEquals("5 albums", formatAlbumCount(5))
        assertEquals("509 MB", formatStorageSize(509L * 1024L * 1024L))
        assertEquals("2.0 GB", formatStorageSize(2L * 1024L * 1024L * 1024L))
        assertEquals("Favorites", localizedPlaylistName(FAVORITES_PLAYLIST_ID, "Favoris"))
        assertEquals("Discovery Mix", localizedPlaylistName(99L, "Découverte", autoKey = "disc"))
        assertEquals("3h 05m", durationWords((3 * 60 + 5) * 60_000L))

        AppLocale.overrideForTest(AppLanguage.FRENCH)
        assertEquals("1 titre", formatTrackCount(1))
        assertEquals("12 titres", formatTrackCount(12))
        assertEquals("509 Mo", formatStorageSize(509L * 1024L * 1024L))
        assertEquals("Favoris", localizedPlaylistName(FAVORITES_PLAYLIST_ID, "Favoris"))
        assertEquals("3 h 05", durationWords((3 * 60 + 5) * 60_000L))
    }
}
