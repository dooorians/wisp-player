package com.ikko.aura.ui.screens.library

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What lifts the front of the library's folders: the page's colour, never a grey over a coloured page. */
class FrontLiftTest {
    @Test fun `it is the page's colour, more vivid than its words`() {
        val words = Color(0.49f, 0.58f, 0.67f)
        val lift = frontLift(words)
        assertTrue("$lift", lift.blue - lift.red > 2f * (words.blue - words.red))
        assertTrue("$lift", lift.blue > lift.green && lift.green > lift.red)
    }

    @Test fun `without colours it stays a grey`() {
        val lift = frontLift(Color(0.5f, 0.5f, 0.5f))
        assertEquals(lift.red, lift.green, 0.01f)
        assertEquals(lift.green, lift.blue, 0.01f)
    }
}
