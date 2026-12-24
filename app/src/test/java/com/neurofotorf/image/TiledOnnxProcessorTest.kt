package com.neurofotorf.image
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test
class TiledOnnxProcessorTest {
    @Test fun fullModelScaleIsKeptForSmallImages() {
        val size = TiledOutputSize.calculate(512, 512, modelScale = 4, maxOutputPixels = 24_000_000)
        assertEquals(2048, size.width)
        assertEquals(2048, size.height)
        assertEquals(4f, size.scale, 0.0001f)
    }

    @Test fun outputIsCappedForLargePhotos() {
        val size = TiledOutputSize.calculate(4000, 3000, modelScale = 4, maxOutputPixels = 24_000_000)
        assertTrue(size.width.toLong() * size.height.toLong() <= 24_000_000L)
        assertTrue(size.scale > 1f)
        assertTrue(size.scale < 4f)
    }

    @Test fun scaleOneStillHonorsOutputBudget() {
        val size = TiledOutputSize.calculate(5000, 4000, modelScale = 1, maxOutputPixels = 8_000_000)
        assertTrue(size.width.toLong() * size.height.toLong() <= 8_000_000L)
        assertTrue(size.scale < 1f)
    }

    @Test fun tilesCoverImageWithinBounds() {
        val w=513; val h=389; val tiles=TileGeometry.create(w,h)
        assertEquals(0,tiles.minOf{it.left}); assertEquals(0,tiles.minOf{it.top})
        assertEquals(w,tiles.maxOf{it.right}); assertEquals(h,tiles.maxOf{it.bottom})
        assertTrue(tiles.all{it.width in 1..256&&it.height in 1..256})
    }
    @Test fun smallImageProducesOneTile() { assertEquals(listOf(Tile(0,0,120,90)),TileGeometry.create(120,90)) }
    @Test fun overlapStrideIs240() { assertEquals(listOf(0,240,480),TileGeometry.create(600,100).map{it.left}) }
}
