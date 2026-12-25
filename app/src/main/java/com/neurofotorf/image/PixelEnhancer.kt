package com.neurofotorf.image

enum class PixelEnhancementMode {
    DETAIL,
    DENOISE,
    QUALITY,
    NATURAL_SHARP,
    STRONG_SHARP,
    VIBRANT
}

/**
 * Dependency-free CPU fallback. Pixels are packed ARGB ints.
 * The caller owns threading and should invoke this off the main thread.
 */
object PixelEnhancer {
    fun process(
        pixels: IntArray,
        width: Int,
        height: Int,
        mode: PixelEnhancementMode,
        onProgress: (completedRows: Int, totalRows: Int) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false }
    ): IntArray {
        require(width > 0 && height > 0)
        require(width.toLong() * height.toLong() == pixels.size.toLong())

        // The source buffer is read-only throughout processing; reuse it instead
        // of allocating another full-size array for every tile and filter pass.
        val source = pixels
        val output = IntArray(source.size)
        for (y in 0 until height) {
            if (isCancelled()) throw ProcessingCancelledException()
            for (x in 0 until width) {
                val index = y * width + x
                output[index] = when (mode) {
                    PixelEnhancementMode.DETAIL -> sharpen(source, width, height, x, y, 0.65f)
                    PixelEnhancementMode.NATURAL_SHARP -> sharpen(source, width, height, x, y, 0.45f)
                    PixelEnhancementMode.STRONG_SHARP -> sharpen(source, width, height, x, y, 1.25f)
                    PixelEnhancementMode.VIBRANT -> improveVibrance(source[index])
                    PixelEnhancementMode.DENOISE -> denoise(source, width, height, x, y)
                    PixelEnhancementMode.QUALITY -> improveQuality(source[index])
                }
            }
            onProgress(y + 1, height)
        }
        return output
    }

    private fun sharpen(src: IntArray, w: Int, h: Int, x: Int, y: Int, amount: Float): Int {
        val center = src[y * w + x]
        val blur = neighborhoodAverage(src, w, h, x, y)
        return combine(center, blur, amount)
    }

    private fun improveVibrance(pixel: Int): Int {
        val a = pixel ushr 24
        val r = (pixel ushr 16) and 255
        val g = (pixel ushr 8) and 255
        val b = pixel and 255
        val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
        // Increase saturation more in muted colors, while avoiding excessive clipping.
        val saturationBoost = 1.22f + (1f - (maxOf(r, g, b) - minOf(r, g, b)) / 255f) * 0.12f
        fun channel(value: Int): Int = (luma + (value - luma) * saturationBoost).toInt().coerceIn(0, 255)
        return argb(a, channel(r), channel(g), channel(b))
    }

    private fun denoise(src: IntArray, w: Int, h: Int, x: Int, y: Int): Int {
        val center = src[y * w + x]
        var a = 0; var r = 0; var g = 0; var b = 0; var count = 0
        for (dy in -1..1) for (dx in -1..1) {
            val nx = x + dx; val ny = y + dy
            if (nx in 0 until w && ny in 0 until h) {
                val p = src[ny * w + nx]
                // Edge-aware weighting preserves strong boundaries.
                val distance = colorDistance(center, p)
                val weight = if (distance < 48) 3 else 1
                a += ((p ushr 24) and 255) * weight
                r += ((p ushr 16) and 255) * weight
                g += ((p ushr 8) and 255) * weight
                b += (p and 255) * weight
                count += weight
            }
        }
        return argb(a / count, r / count, g / count, b / count)
    }

    private fun improveQuality(pixel: Int): Int {
        val a = pixel ushr 24
        val r = (pixel ushr 16) and 255
        val g = (pixel ushr 8) and 255
        val b = pixel and 255
        val luminance = 0.2126f * r + 0.7152f * g + 0.0722f * b
        fun adjust(c: Int): Int {
            val contrasted = ((c - 128) * 1.12f + 128f)
            val saturated = luminance + (contrasted - luminance) * 1.08f
            return saturated.toInt().coerceIn(0, 255)
        }
        return argb(a, adjust(r), adjust(g), adjust(b))
    }

    private fun neighborhoodAverage(src: IntArray, w: Int, h: Int, x: Int, y: Int): Int {
        var a = 0; var r = 0; var g = 0; var b = 0; var count = 0
        for (dy in -1..1) for (dx in -1..1) {
            val nx = x + dx; val ny = y + dy
            if (nx in 0 until w && ny in 0 until h) {
                val p = src[ny * w + nx]
                a += p ushr 24
                r += (p ushr 16) and 255
                g += (p ushr 8) and 255
                b += p and 255
                count++
            }
        }
        return argb(a / count, r / count, g / count, b / count)
    }

    private fun combine(original: Int, blurred: Int, amount: Float): Int {
        fun channel(shift: Int): Int {
            val o = (original ushr shift) and 255
            val v = (blurred ushr shift) and 255
            return (o + (o - v) * amount).toInt().coerceIn(0, 255)
        }
        // Sharpen color channels only. Changing alpha can create transparent
        // halos around edges when the processed bitmap is composited.
        val alpha = (original ushr 24) and 255
        return argb(alpha, channel(16), channel(8), channel(0))
    }

    private fun colorDistance(a: Int, b: Int): Int {
        return kotlin.math.abs(((a ushr 16) and 255) - ((b ushr 16) and 255)) +
            kotlin.math.abs(((a ushr 8) and 255) - ((b ushr 8) and 255)) +
            kotlin.math.abs((a and 255) - (b and 255))
    }

    private fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        (a.coerceIn(0, 255) shl 24) or (r.coerceIn(0, 255) shl 16) or
            (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
}

class ProcessingCancelledException : RuntimeException("Image processing was cancelled")
