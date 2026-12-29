package com.ikko.aura.ui.components

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** The background's colours are those of the page on show, whatever pages are still kept a moment. */
class PageColoursTest {
    private fun theme(c: Color) = AlbumTheme(accent = c, accentSoft = c, onAccent = Color.White, solid = c, glows = listOf(c))
    private val red = theme(Color.Red)
    private val green = theme(Color.Green)
    private val under = Any()
    private val colours = PageColours().apply { take(under, red) }

    @Test fun `the same artist opened again before its first page has gone`() {
        val first = Any(); val second = Any()
        colours.take(first, green); colours.closed(first, red)
        assertSame(red, colours.value)
        colours.take(second, green)
        colours.letGo(first, green)
        assertSame(green, colours.value)
        colours.closed(second, red); colours.letGo(second, green)
        assertSame(red, colours.value)
    }

    @Test fun `colours that come once the page has closed are not taken`() {
        val page = Any()
        colours.closed(page, red); colours.take(page, green)
        assertSame(red, colours.value)
    }

    @Test fun `a page that went before its window closed gives them back too`() {
        val page = Any()
        colours.take(page, green); colours.letGo(page, green); colours.closed(page, red)
        assertSame(red, colours.value)
    }

    @Test fun `the page under takes its own again as it comes back`() {
        val page = Any(); val again = Any()
        colours.take(page, green); colours.letGo(under, red); colours.take(again, red)
        colours.closed(page, red); colours.letGo(page, green)
        assertSame(red, colours.value)
        colours.closed(again, null)
        assertNull(colours.value)
    }

    @Test fun `a page that never went takes them with it when it leaves without a window`() {
        val page = Any()
        colours.take(page, green); colours.closed(page, red); colours.letGo(page, green)
        colours.letGo(under, red)
        assertNull(colours.value)
    }
}
