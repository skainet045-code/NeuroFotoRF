package com.neurofotorf.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TileGeometryTest {
    @Test fun smallImageProducesSingleTile() {
        assertEquals(listOf(Tile(0, 0, 128, 96)), TileGeometry.create(128, 96))
    }

    @Test fun imageLargerThanTileHasOverlap() {
        val tiles = TileGeometry.create(500, 300)
        assertTrue(tiles.size > 1)
        assertEquals(256, tiles.first().right - tiles.first().left)
        assertEquals(256, tiles.first().bottom - tiles.first().top)
        assertTrue(tiles.any { it.left > 0 })
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidOverlap() { TileGeometry.create(100, 100, overlap = 128) }
}
