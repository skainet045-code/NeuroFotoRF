package com.neurofotorf.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InpaintingGeometryTest {
    @Test fun findsOnlyNonZeroMaskBounds() {
        val mask = ByteArray(8 * 6)
        mask[2 * 8 + 3] = 1
        mask[4 * 8 + 6] = 1
        assertEquals(IntRect(3, 2, 7, 5), InpaintingGeometry.maskBounds(mask, 8, 6))
    }

    @Test fun emptyMaskHasNoBounds() {
        assertNull(InpaintingGeometry.maskBounds(ByteArray(16), 4, 4))
    }

    @Test fun cropContainsDamageAndAddsContext() {
        val crop = InpaintingGeometry.contextCrop(IntRect(40, 30, 60, 50), 100, 100, 1.5f)
        assertEquals(IntRect(35, 25, 65, 55), crop)
    }

    @Test fun contextCropShiftsInsideImageAtEdges() {
        val crop = InpaintingGeometry.contextCrop(IntRect(0, 0, 20, 20), 100, 80, 2f)
        assertEquals(IntRect(0, 0, 40, 40), crop)
        val right = InpaintingGeometry.contextCrop(IntRect(90, 70, 100, 80), 100, 80, 2f)
        assertEquals(IntRect(80, 60, 100, 80), right)
    }

    @Test fun cropRemainsSquareWhenPhotoCanContainSquareContext() {
        val crop = InpaintingGeometry.contextCrop(
            IntRect(1000, 250, 3000, 2750), 4000, 3000, 1.5f
        )
        assertEquals(3000, crop.width)
        assertEquals(3000, crop.height)
        assertEquals(IntRect(500, 0, 3500, 3000), crop)
    }

    @Test fun overlappingTilesCoverLargeRegionAndOverlapAtBoundaries() {
        val region = IntRect(100, 200, 1300, 900)
        val tiles = InpaintingGeometry.overlappingTiles(region, 1600, 1000, 512, 64)
        assertEquals(3, tiles.distinctBy { it.left }.size)
        assertEquals(2, tiles.distinctBy { it.top }.size)
        assertEquals(6, tiles.size)
        assertEquals(100, tiles.minOf { it.left })
        assertEquals(1300, tiles.maxOf { it.right })
        assertEquals(200, tiles.minOf { it.top })
        assertEquals(900, tiles.maxOf { it.bottom })
        for (tile in tiles) {
            assertEquals(512, tile.width)
            assertEquals(512, tile.height)
        }
        // Verify every source pixel in the requested region is covered, not
        // merely that the outermost tile edges match the region bounds.
        for (y in region.top until region.bottom) {
            for (x in region.left until region.right) {
                assertTrue(
                    "Uncovered source pixel ($x, $y)",
                    tiles.any { x >= it.left && x < it.right && y >= it.top && y < it.bottom }
                )
            }
        }
    }

    @Test fun smallRegionUsesOneTileAndShortImageDimensionIsRespected() {
        assertEquals(
            listOf(IntRect(0, 0, 300, 240)),
            InpaintingGeometry.overlappingTiles(IntRect(0, 0, 300, 240), 300, 240)
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOverlapEqualToTileSize() {
        InpaintingGeometry.overlappingTiles(IntRect(0, 0, 800, 800), 800, 800, 512, 512)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMaskWithWrongPixelCount() {
        InpaintingGeometry.maskBounds(ByteArray(3), 2, 2)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidContextScale() {
        InpaintingGeometry.contextCrop(IntRect(1, 1, 2, 2), 10, 10, 0.5f)
    }
}
