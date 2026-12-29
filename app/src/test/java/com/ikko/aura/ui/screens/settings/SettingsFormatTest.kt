package com.ikko.aura.ui.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsFormatTest {

    @Test
    fun `formatStorageSize shows Mo under 1000 Mo and Go with French comma at or above 1000 Mo`() {
        assertEquals("0 Mo", formatStorageSize(0L))
        assertEquals("509 Mo", formatStorageSize(509L * 1024L * 1024L))
        assertEquals("999 Mo", formatStorageSize(999L * 1024L * 1024L))
        assertEquals("1,0 Go", formatStorageSize(1_000L * 1024L * 1024L))
        assertEquals("8,6 Go", formatStorageSize((8.6 * 1024 * 1024 * 1024).toLong()))
    }

    @Test
    fun `formatFrenchCount formats thousands with space`() {
        assertEquals("4", formatFrenchCount(4))
        assertEquals("1 708", formatFrenchCount(1708))
    }

    @Test
    fun `shortLayoutLabel compacts column labels for pill selectors`() {
        assertEquals("Grille 3", shortLayoutLabel("Grille 3 colonnes"))
        assertEquals("Grille 2", shortLayoutLabel("Grille 2 colonnes"))
        assertEquals("Liste", shortLayoutLabel("Liste"))
    }
}
