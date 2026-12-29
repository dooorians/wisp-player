package com.ikko.aura.ui.screens.settings

import com.ikko.aura.ui.components.PILL_HEIGHT
import com.ikko.aura.ui.theme.LibraryTypography
import org.junit.Assert.assertTrue
import org.junit.Test

/** Nothing in a row of the settings is larger than the same thing in the mini player. */
class SettingsSizesTest {

    // The iKKO's screen is 432 dp wide and 1080 u wide.
    private val uPerDp = 1080f / 432f

    @Test
    fun `a row is never as tall as the mini player`() {
        assertTrue(SETTINGS_ROW_HEIGHT_U < PILL_HEIGHT.value * uPerDp)
    }

    @Test
    fun `a row's words are never larger than the mini player's`() {
        assertTrue(SETTINGS_TITLE_SIZE_U <= LibraryTypography.PlayerTitle.fontSize.value * uPerDp)
        assertTrue(SETTINGS_VALUE_SIZE_U <= LibraryTypography.PlayerArtist.fontSize.value * uPerDp)
    }
}
