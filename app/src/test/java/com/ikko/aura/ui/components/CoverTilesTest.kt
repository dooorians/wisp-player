package com.ikko.aura.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class CoverTilesTest {
    @Test fun `the covers leave no point out and none twice`() {
        for (tiles in listOf(CoverTiles.whole, CoverTiles.four, CoverTiles.featured)) {
            val seen = IntArray(CoverTiles.POINTS * CoverTiles.POINTS)
            for (tile in tiles) {
                val (x, y, w, h) = CoverTiles.points(tile)
                for (j in y until y + h) for (i in x until x + w) seen[j * CoverTiles.POINTS + i]++
            }
            assertEquals(seen.size, seen.count { it == 1 })
        }
    }
}
