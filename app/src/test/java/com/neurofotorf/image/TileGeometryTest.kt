package com.neurofotorf.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TileGeometryTest {
    @Test fun smallImageProducesSingleTile() {
        assertEquals(listOf(Tile(0, 0, 128, 96)), TileGeometry.create(128, 96))
    }

    @Test fun largeImageUsesConfiguredStrideAndClipsEdges() {
        val tiles = TileGeometry.create(500, 300)
        assertEquals(listOf(0, 240, 480), tiles.filter { it.top == 0 }.map { it.left })
        assertEquals(listOf(0, 240), tiles.filter { it.left == 0 }.map { it.top })
        assertEquals(Tile(480, 240, 500, 300), tiles.last())
        assertTrue(tiles.all { it.right > it.left && it.bottom > it.top })
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidOverlap() { TileGeometry.create(100, 100, overlap = 128) }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOverlapThatWouldOverflowIntegerMultiplication() {
        TileGeometry.create(100, 100, tileSize = 256, overlap = Int.MAX_VALUE)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonPositiveTileSize() {
        TileGeometry.create(100, 100, tileSize = 0)
    }
}
