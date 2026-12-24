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
        val tiles = TileGeometry.create(source.width, source.height, tileSize, overlap)
        val outputScale = if (mode.usesLocalPixelFilter) 1 else modelScale
        emit(0f)
        tiles.forEachIndexed { index, tile ->
            currentCoroutineContext().ensureActive()
            val input = createPaddedTile(source, tile, tileSize)
            val enhanced = try {
                if (mode.usesLocalPixelFilter) KotlinFallback.enhance(input, mode)
                    else inference?.run(input, mode) ?: KotlinFallback.enhance(input, mode)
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
        onProgress: suspend (Float) -> Unit = {}
    ): Bitmap = withContext(Dispatchers.Default) {
        val tiles = TileGeometry.create(source.width, source.height, tileSize, overlap)
        val outputScale = if (mode.usesLocalPixelFilter) 1 else modelScale
        val dimensions = TiledOutputSize.calculate(
            source.width,
            source.height,
            outputScale,
            maxOutputPixels
        )
        val targetScaleX = dimensions.width.toFloat() / source.width
        val targetScaleY = dimensions.height.toFloat() / source.height
        onProgress(0f)

        val output = Bitmap.createBitmap(
            dimensions.width,
            dimensions.height,
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(output)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)

        try {
            tiles.forEachIndexed { index, tile ->
                currentCoroutineContext().ensureActive()
                val input = createPaddedTile(source, tile, tileSize)
                val enhanced = try {
                    if (mode.usesLocalPixelFilter) KotlinFallback.enhance(input, mode)
                    else inference?.run(input, mode) ?: KotlinFallback.enhance(input, mode)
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
                                tile.left * targetScaleX,
                                tile.top * targetScaleY,
                                tile.right * targetScaleX,
                                tile.bottom * targetScaleY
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
                onProgress((index + 1f) / tiles.size)
            }
            currentCoroutineContext().ensureActive()
            output
        } catch (error: Throwable) {
            output.recycle()
            throw error
        }
    }

    private fun requireExpectedSize(bitmap: Bitmap, scale: Int) {
        val expected = tileSize * scale
        require(bitmap.width == expected && bitmap.height == expected) {
            "Tile inference must return a ${expected}x${expected} bitmap"
        }
    }

    private fun createPaddedTile(source: Bitmap, tile: Tile, size: Int): Bitmap {
        // Read the source region directly into the padded buffer using its full
        // row stride. This avoids a second tile-sized IntArray allocation.
        val padded = IntArray(size * size)
        source.getPixels(
            padded,
            0,
            size,
            tile.left,
            tile.top,
            tile.width,
            tile.height
        )

        // Extend the last valid pixel across each short row, then replicate the
        // final valid row downwards. This preserves the previous edge padding.
        for (y in 0 until tile.height) {
            val rowStart = y * size
            val edgePixel = padded[rowStart + tile.width - 1]
            for (x in tile.width until size) {
                padded[rowStart + x] = edgePixel
            }
        }
        val lastRowStart = (tile.height - 1) * size
        for (y in tile.height until size) {
            System.arraycopy(padded, lastRowStart, padded, y * size, size)
        }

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
        // Tiles are drawn in row-major order. Fade only incoming left/top edges
        // over already-opaque tiles; fading trailing edges leaves alpha holes.
        if (overlap == 0 || (firstX && firstY)) return source
        val width = source.width
        val height = source.height
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)

        for (y in 0 until height) {
            for (x in 0 until width) {
                var alpha = 255
                if (!firstX && x < overlap) alpha = minOf(alpha, 255 * (x + 1) / overlap)
                if (!firstY && y < overlap) alpha = minOf(alpha, 255 * (y + 1) / overlap)
                pixels[y * width + x] =
                    (pixels[y * width + x] and 0x00FFFFFF) or (alpha shl 24)
            }
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }
}

private object KotlinFallback {
    fun enhance(source: Bitmap, mode: EnhancementMode): Bitmap {
        val width = source.width
        val height = source.height
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)
        if (mode in setOf(EnhancementMode.DENOISE, EnhancementMode.DETAIL, EnhancementMode.QUALITY)) {
            val pixelMode = when (mode) {
                EnhancementMode.DENOISE -> PixelEnhancementMode.DENOISE
                EnhancementMode.DETAIL -> PixelEnhancementMode.DETAIL
                EnhancementMode.QUALITY -> PixelEnhancementMode.QUALITY
                else -> error("Unexpected pixel filter mode")
            }
            val denoised = PixelEnhancer.process(
                pixels, width, height, pixelMode
            )
            return Bitmap.createBitmap(denoised, width, height, Bitmap.Config.ARGB_8888)
        }
        val output = IntArray(pixels.size)

        for (y in 0 until height) {
            for (x in 0 until width) {
                val index = y * width + x
                val pixel = pixels[index]
                val alpha = pixel ushr 24
                val red = (pixel ushr 16) and 255
                val green = (pixel ushr 8) and 255
                val blue = pixel and 255
                var sumRed = 0
                var sumGreen = 0
                var sumBlue = 0
                var count = 0

                for (dy in -1..1) for (dx in -1..1) {
                    val xx = x + dx
                    val yy = y + dy
                    if (xx in 0 until width && yy in 0 until height) {
                        val neighbor = pixels[yy * width + xx]
                        sumRed += (neighbor ushr 16) and 255
                        sumGreen += (neighbor ushr 8) and 255
                        sumBlue += neighbor and 255
                        count++
                    }
                }

                val averageRed = sumRed / count
                val averageGreen = sumGreen / count
                val averageBlue = sumBlue / count
                fun clamp(value: Float) = value.toInt().coerceIn(0, 255)

                // Keep channel calculations in scalar locals: allocating an
                // IntArray for every pixel creates millions of short-lived objects.
                val adjustedRed: Int
                val adjustedGreen: Int
                val adjustedBlue: Int
                when (mode) {
                    EnhancementMode.PORTRAIT -> {
                        adjustedRed = clamp(red * .75f + averageRed * .25f)
                        adjustedGreen = clamp(green * .75f + averageGreen * .25f)
                        adjustedBlue = clamp(blue * .75f + averageBlue * .25f)
                    }
                    EnhancementMode.SUPER_SHARP_X2 -> {
                        adjustedRed = clamp(red + (red - averageRed) * .8f)
                        adjustedGreen = clamp(green + (green - averageGreen) * .8f)
                        adjustedBlue = clamp(blue + (blue - averageBlue) * .8f)
                    }
                    EnhancementMode.COLOR -> {
                        val luminance = .2126f * red + .7152f * green + .0722f * blue
                        adjustedRed = clamp(luminance + (red - luminance) * 1.12f)
                        adjustedGreen = clamp(luminance + (green - luminance) * 1.12f)
                        adjustedBlue = clamp(luminance + (blue - luminance) * 1.12f)
                    }
                    EnhancementMode.DENOISE, EnhancementMode.DETAIL, EnhancementMode.QUALITY -> {
                        adjustedRed = red
                        adjustedGreen = green
                        adjustedBlue = blue
                    }
                }
                output[index] = (alpha shl 24) or
                    (adjustedRed shl 16) or (adjustedGreen shl 8) or adjustedBlue
            }
        }
        return Bitmap.createBitmap(output, width, height, Bitmap.Config.ARGB_8888)
    }
}
