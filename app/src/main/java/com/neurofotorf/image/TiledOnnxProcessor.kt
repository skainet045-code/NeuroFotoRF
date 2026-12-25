package com.neurofotorf.image

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

enum class EnhancementMode {
    PORTRAIT, SUPER_SHARP_X2, COLOR, DENOISE, DETAIL, QUALITY;

    val usesLocalPixelFilter: Boolean
        get() = this == DENOISE || this == DETAIL || this == QUALITY
}

fun interface TileInference {
    /** Spatial output scale relative to the fixed-size model input. */
    val scaleFactor: Int
        get() = 1

    fun run(tile: Bitmap, mode: EnhancementMode): Bitmap

    /** Releases native model resources when the inference adapter is no longer needed. */
    fun close() {}
}

/**
 * Processes fixed-size model inputs off the UI thread. Edge tiles are padded by
 * extending their last row/column. Models may return a larger tile (for example
 * 4x super-resolution); the final bitmap is bounded by maxOutputPixels.
 */
class TiledOnnxProcessor(
    private val inference: TileInference? = null,
    private val tileSize: Int = 256,
    private val overlap: Int = 16,
    private val maxOutputPixels: Long = 24_000_000L
) {
    private val modelScale = inference?.scaleFactor ?: 1

    init {
        require(tileSize > 0 && overlap >= 0 && overlap.toLong() * 2L < tileSize.toLong())
        require(modelScale > 0)
        require(tileSize <= Int.MAX_VALUE / modelScale) { "Model scale is too large" }
        require(maxOutputPixels > 0)
    }

    fun process(source: Bitmap, mode: EnhancementMode): Flow<Float> = flow {
        val tiles = ImageTiler.createTiles(source.width, source.height, tileSize, overlap)
        val outputScale = modelScale
        emit(0f)
        tiles.forEachIndexed { index, tile ->
            currentCoroutineContext().ensureActive()
            val input = createPaddedTile(source, tile, tileSize)
            val enhanced = try {
                inference?.run(input, mode) ?: KotlinFallback.enhance(input, mode)
            } finally {
                input.recycle()
            }
            try {
                currentCoroutineContext().ensureActive()
                requireExpectedSize(enhanced, outputScale)
            } finally {
                enhanced.recycle()
            }
            emit((index + 1f) / tiles.size)
        }
    }.flowOn(Dispatchers.Default)

    suspend fun processToBitmap(
        source: Bitmap,
        mode: EnhancementMode,
        onTileStarted: suspend (tileNumber: Int, totalTiles: Int, startedAtEpochMillis: Long) -> Unit = { _, _, _ -> },
        onProgress: suspend (completedTiles: Int, totalTiles: Int, lastTileMillis: Long, averageTileMillis: Long) -> Unit = { _, _, _, _ -> }
    ): Bitmap = withContext(Dispatchers.Default) {
        val dimensions = TiledOutputSize.calculate(
            source.width,
            source.height,
            modelScale,
            maxOutputPixels
        )
        // If the output budget forces a smaller result, resize BEFORE inference.
        // Previously every full-resolution source tile still went through the
        // expensive 4x model and was then discarded while compositing a smaller image.
        val inputDimensions = TiledOutputSize.inferenceInputDimensions(
            dimensions.width,
            dimensions.height,
            modelScale
        )
        val inferenceSource = if (
            inputDimensions.width == source.width &&
            inputDimensions.height == source.height
        ) {
            source
        } else {
            Bitmap.createScaledBitmap(
                source,
                inputDimensions.width,
                inputDimensions.height,
                true
            )
        }
        val ownsInferenceSource = inferenceSource !== source
        val outputScale = modelScale
        val tiles = ImageTiler.createTiles(
            inferenceSource.width,
            inferenceSource.height,
            tileSize,
            overlap
        )
        val targetScaleX = dimensions.width.toFloat() /
            (inferenceSource.width.toFloat() * modelScale)
        val targetScaleY = dimensions.height.toFloat() /
            (inferenceSource.height.toFloat() * modelScale)
        onProgress(0, tiles.size, 0L, 0L)

        val output = Bitmap.createBitmap(
            dimensions.width,
            dimensions.height,
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(output)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)

        var accumulatedTileMillis = 0L
        try {
            tiles.forEachIndexed { index, tile ->
                currentCoroutineContext().ensureActive()
                onTileStarted(index + 1, tiles.size, System.currentTimeMillis())
                val tileStartedAt = android.os.SystemClock.elapsedRealtime()
                val input = createPaddedTile(inferenceSource, tile, tileSize)
                val enhanced = try {
                    inference?.run(input, mode) ?: KotlinFallback.enhance(input, mode)
                } finally {
                    input.recycle()
                }

                try {
                    currentCoroutineContext().ensureActive()
                    requireExpectedSize(enhanced, outputScale)
                    val validWidth = tile.width * outputScale
                    val validHeight = tile.height * outputScale
                    val clipped = if (
                        validWidth == enhanced.width && validHeight == enhanced.height
                    ) {
                        enhanced
                    } else {
                        Bitmap.createBitmap(enhanced, 0, 0, validWidth, validHeight)
                    }

                    try {
                        val blended = FeatherBlend.apply(
                            clipped,
                            overlap * outputScale,
                            tile.left == 0,
                            tile.top == 0
                        )
                        try {
                            val destination = RectF(
                                tile.left * outputScale * targetScaleX,
                                tile.top * outputScale * targetScaleY,
                                tile.right * outputScale * targetScaleX,
                                tile.bottom * outputScale * targetScaleY
                            )
                            canvas.drawBitmap(blended, null, destination, paint)
                        } finally {
                            if (blended !== clipped) blended.recycle()
                        }
                    } finally {
                        if (clipped !== enhanced) clipped.recycle()
                    }
                } finally {
                    enhanced.recycle()
                }
                val tileDuration = (android.os.SystemClock.elapsedRealtime() - tileStartedAt).coerceAtLeast(0L)
                accumulatedTileMillis = if (Long.MAX_VALUE - accumulatedTileMillis < tileDuration) {
                    Long.MAX_VALUE
                } else {
                    accumulatedTileMillis + tileDuration
                }
                onProgress(index + 1, tiles.size, tileDuration, accumulatedTileMillis / (index + 1L))
            }
            currentCoroutineContext().ensureActive()
            output
        } catch (error: Throwable) {
            output.recycle()
            throw error
        } finally {
            if (ownsInferenceSource) inferenceSource.recycle()
        }
    }

    private fun requireExpectedSize(bitmap: Bitmap, scale: Int) {
        val expected = tileSize * scale
        require(bitmap.width == expected && bitmap.height == expected) {
            "Tile inference must return a ${expected}x${expected} bitmap"
        }
    }

    private fun createPaddedTile(source: Bitmap, tile: Tile, size: Int): Bitmap {
        val compact = IntArray(Math.multiplyExact(tile.width, tile.height))
        source.getPixels(
            compact,
            0,
            tile.width,
            tile.left,
            tile.top,
            tile.width,
            tile.height
        )
        val padded = ImageTiler.padTilePixels(
            compact, tile.width, tile.height, size
        )
        return Bitmap.createBitmap(padded, size, size, Bitmap.Config.ARGB_8888)
    }
}

private object FeatherBlend {
    fun apply(
        source: Bitmap,
        overlap: Int,
        firstX: Boolean,
        firstY: Boolean
    ): Bitmap {
        // Tiles are drawn row-major: only incoming left/top edges fade over
        // already opaque pixels. Trailing edges stay opaque to avoid canvas holes.
        if (overlap == 0 || (firstX && firstY)) return source
        val width = source.width
        val height = source.height
        val pixels = IntArray(Math.multiplyExact(width, height))
        source.getPixels(pixels, 0, width, 0, 0, width, height)
        ImageTiler.applyFeatherAlpha(
            pixels = pixels,
            width = width,
            height = height,
            overlap = overlap,
            hasLeftNeighbor = !firstX,
            hasTopNeighbor = !firstY
        )
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }
}

private object KotlinFallback {
    fun enhance(source: Bitmap, mode: EnhancementMode): Bitmap {
        val width = source.width
        val height = source.height
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)
        val pixelMode = when (mode) {
            EnhancementMode.PORTRAIT -> PixelEnhancementMode.NATURAL_SHARP
            EnhancementMode.SUPER_SHARP_X2 -> PixelEnhancementMode.STRONG_SHARP
            EnhancementMode.COLOR -> PixelEnhancementMode.VIBRANT
            EnhancementMode.DENOISE -> PixelEnhancementMode.DENOISE
            EnhancementMode.DETAIL -> PixelEnhancementMode.DETAIL
            EnhancementMode.QUALITY -> PixelEnhancementMode.QUALITY
        }
        val enhanced = PixelEnhancer.process(pixels, width, height, pixelMode)
        return Bitmap.createBitmap(enhanced, width, height, Bitmap.Config.ARGB_8888)
    }
}
