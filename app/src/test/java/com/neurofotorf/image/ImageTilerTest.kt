package com.neurofotorf.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageTilerTest {
    @Test
    fun createsOverlappingTilesThatCoverTheWholeImage() {
        val tiles = ImageTiler.createTiles(width = 513, height = 389)

        assertEquals(listOf(0, 240, 480), tiles.filter { it.top == 0 }.map { it.left })
        assertEquals(listOf(0, 240), tiles.filter { it.left == 0 }.map { it.top })
        assertEquals(513, tiles.maxOf { it.right })
        assertEquals(389, tiles.maxOf { it.bottom })
        assertTrue(tiles.all { it.width in 1..256 && it.height in 1..256 })
    }

    @Test
    fun usesConfiguredOverlapToCalculateStride() {
        val tiles = ImageTiler.createTiles(
            width = 600, height = 100, tileSize = 256, overlap = 24
        )

        assertEquals(listOf(0, 232, 464), tiles.map { it.left })
    }

    @Test
    fun padsShortEdgeTilesByReplicatingLastPixelAndRow() {
        val padded = ImageTiler.padTilePixels(
            pixels = intArrayOf(1, 2, 3, 4), width = 2, height = 2, tileSize = 4
        )

        assertEquals(
            listOf(
                1, 2, 2, 2,
                3, 4, 4, 4,
                3, 4, 4, 4,
                3, 4, 4, 4
            ),
            padded.toList()
        )
    }

    @Test
    fun featherAlphaFadesOnlyIncomingLeftAndTopEdges() {
        val pixels = IntArray(9) { 0xFF112233.toInt() }

        ImageTiler.applyFeatherAlpha(
            pixels, width = 3, height = 3, overlap = 2,
            hasLeftNeighbor = true, hasTopNeighbor = true
        )

        fun alpha(x: Int, y: Int) = pixels[y * 3 + x] ushr 24 and 0xFF
        assertEquals(127, alpha(0, 0))
        assertEquals(127, alpha(1, 0))
        assertEquals(127, alpha(0, 1))
        assertEquals(255, alpha(1, 1))
        assertEquals(255, alpha(2, 2))
    }

    @Test
    fun firstTileRemainsFullyOpaque() {
        val pixels = IntArray(4) { 0xFF445566.toInt() }

        ImageTiler.applyFeatherAlpha(
            pixels, width = 2, height = 2, overlap = 1,
            hasLeftNeighbor = false, hasTopNeighbor = false
        )

        assertTrue(pixels.all { it ushr 24 == 0xFF })
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsIncorrectTilePixelCount() {
        ImageTiler.padTilePixels(intArrayOf(1, 2), width = 2, height = 2, tileSize = 4)
    }
}