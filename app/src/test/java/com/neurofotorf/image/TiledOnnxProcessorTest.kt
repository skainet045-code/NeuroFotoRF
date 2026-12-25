package com.neurofotorf.image
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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


    @Test fun onePixelBudgetStillProducesValidDimensions() {
        val size = TiledOutputSize.calculate(
            4096, 3072, modelScale = 4, maxOutputPixels = 1
        )
        assertEquals(1, size.width)
        assertEquals(1, size.height)
        assertTrue(size.scale > 0f)
    }

    @Test fun extremeAspectRatioNeverExceedsOutputBudget() {
        val size = TiledOutputSize.calculate(
            12000, 300, modelScale = 4, maxOutputPixels = 2_000_000
        )
        assertTrue(size.width > 0 && size.height > 0)
        assertTrue(size.width.toLong() * size.height.toLong() <= 2_000_000L)
    }

    @Test fun outputDimensionsStayWithinIntegerBounds() {
        val size = TiledOutputSize.calculate(
            Int.MAX_VALUE, 1, modelScale = 4, maxOutputPixels = 24_000_000
        )
        assertTrue(size.width > 0 && size.height > 0)
        assertTrue(size.width.toLong() * size.height.toLong() <= 24_000_000L)
    }

    @Test fun cappedOutputShrinksInferenceInputBeforeTiling() {
        val output = TiledOutputSize.calculate(
            4000, 3000, modelScale = 4, maxOutputPixels = 6_400_000
        )
        val input = TiledOutputSize.inferenceInputDimensions(
            output.width, output.height, modelScale = 4
        )
        assertTrue(input.width < 4000)
        assertTrue(input.height < 3000)
        assertTrue(input.width.toLong() * input.height.toLong() * 16L >=
            output.width.toLong() * output.height.toLong())
        assertTrue(input.width.toLong() * input.height.toLong() * 16L <
            output.width.toLong() * output.height.toLong() + 16L * (input.width + input.height))
    }

    @Test fun nativeScaleKeepsOriginalInferenceDimensions() {
        val input = TiledOutputSize.inferenceInputDimensions(2048, 1536, modelScale = 4)
        assertEquals(512, input.width)
        assertEquals(384, input.height)
    }

    @Test fun ceilDivisionCoversOddOutputDimensions() {
        val input = TiledOutputSize.inferenceInputDimensions(1001, 777, modelScale = 4)
        assertEquals(251, input.width)
        assertEquals(195, input.height)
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
