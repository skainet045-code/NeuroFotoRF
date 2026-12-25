package com.neurofotorf.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LaMaTileBlendingTest {
    @Test
    fun overlappingTilesFadeInOppositeDirections() {
        val regionStart = 0
        val regionEnd = 960

        val leftTileAtOverlapStart = LaMaInpainting.axisWeight(
            coordinate = 448,
            tileStart = 0,
            tileEnd = 512,
            regionStart = regionStart,
            regionEnd = regionEnd
        )
        val rightTileAtOverlapStart = LaMaInpainting.axisWeight(
            coordinate = 448,
            tileStart = 448,
            tileEnd = 960,
            regionStart = regionStart,
            regionEnd = regionEnd
        )
        val leftTileAtOverlapEnd = LaMaInpainting.axisWeight(
            coordinate = 511,
            tileStart = 0,
            tileEnd = 512,
            regionStart = regionStart,
            regionEnd = regionEnd
        )
        val rightTileAtOverlapEnd = LaMaInpainting.axisWeight(
            coordinate = 511,
            tileStart = 448,
            tileEnd = 960,
            regionStart = regionStart,
            regionEnd = regionEnd
        )

        assertEquals(63, leftTileAtOverlapStart)
        assertEquals(1, rightTileAtOverlapStart)
        assertEquals(1, leftTileAtOverlapEnd)
        assertEquals(63, rightTileAtOverlapEnd)
    }

    @Test
    fun edgeTilesKeepFullWeightAtOuterImageBoundary() {
        assertEquals(
            63,
            LaMaInpainting.axisWeight(0, 0, 512, 0, 960)
        )
        assertEquals(
            63,
            LaMaInpainting.axisWeight(959, 448, 960, 0, 960)
        )
    }

    @Test
    fun allWeightsStayPositiveAndWithinExpectedRangeForAnchoredOverlap() {
        val regionStart = 0
        val regionEnd = 900
        val tiles = InpaintingGeometry.overlappingTiles(
            IntRect(0, 0, regionEnd, 512),
            900,
            512,
            tileSize = 512,
            overlap = 64
        )

        for (tile in tiles) {
            for (x in tile.left until tile.right) {
                val weight = LaMaInpainting.axisWeight(
                    x, tile.left, tile.right, regionStart, regionEnd
                )
                assertTrue("weight=$weight at x=$x", weight in 1..63)
            }
        }
    }
}
