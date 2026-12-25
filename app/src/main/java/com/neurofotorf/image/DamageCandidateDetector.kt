package com.neurofotorf.image

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Conservative local scratch/crease proposal detector.
 *
 * This is a classical image heuristic, not an ML classifier. It only proposes
 * thin, locally contrasting lines; a person must review the overlay before LaMa.
 */
object DamageCandidateDetector {
    const val MAX_ANALYSIS_SIDE = 768
    private const val CONTRAST_THRESHOLD = 28
    private const val SIDE_SIMILARITY_THRESHOLD = 24
    private const val MAX_SUGGESTED_COVERAGE = 0.12f

    data class Detection(val width: Int, val height: Int, val mask: ByteArray) {
        val candidatePixels: Int get() = mask.count { it.toInt() != 0 }
        val coverage: Float get() = candidatePixels.toFloat() / mask.size
    }

    fun detect(source: Bitmap): Detection {
        require(!source.isRecycled && source.width > 0 && source.height > 0)
        val scale = min(1f, MAX_ANALYSIS_SIDE.toFloat() / max(source.width, source.height))
        val width = max(1, (source.width * scale).toInt())
        val height = max(1, (source.height * scale).toInt())
        val sampled = Bitmap.createScaledBitmap(source, width, height, true)
        return try {
            val pixels = IntArray(width * height)
            sampled.getPixels(pixels, 0, width, 0, 0, width, height)
            detectPixels(pixels, width, height)
        } finally {
            if (sampled !== source) sampled.recycle()
        }
    }

    internal fun detectPixels(pixels: IntArray, width: Int, height: Int): Detection {
        require(width > 0 && height > 0)
        require(pixels.size == Math.multiplyExact(width, height))
        if (width < 5 || height < 5) return Detection(width, height, ByteArray(pixels.size))
        val gray = IntArray(pixels.size) { index ->
            val color = pixels[index]
            (77 * ((color shr 16) and 0xff) +
                150 * ((color shr 8) and 0xff) +
                29 * (color and 0xff)) shr 8
        }
        val raw = ByteArray(pixels.size)
        val offsets = arrayOf(
            intArrayOf(1, 0), intArrayOf(0, 1),
            intArrayOf(1, 1), intArrayOf(1, -1)
        )
        for (y in 2 until height - 2) {
            for (x in 2 until width - 2) {
                val center = gray[y * width + x]
                var strongest = 0
                for ((dx, dy) in offsets) {
                    val sideA = gray[(y - dy * 2) * width + x - dx * 2]
                    val sideB = gray[(y + dy * 2) * width + x + dx * 2]
                    if (abs(sideA - sideB) > SIDE_SIMILARITY_THRESHOLD) continue
                    val contrast = abs(center - (sideA + sideB) / 2)
                    strongest = max(strongest, contrast)
                }
                if (strongest >= CONTRAST_THRESHOLD) raw[y * width + x] = 1
            }
        }

        // Remove isolated texture/noise responses; retain connected thin marks.
        val cleaned = ByteArray(raw.size)
        for (y in 1 until height - 1) {
            for (x in 1 until width - 1) {
                val index = y * width + x
                if (raw[index].toInt() == 0) continue
                var neighbors = 0
                for (dy in -1..1) for (dx in -1..1) {
                    if (dx != 0 || dy != 0) {
                        neighbors += raw[(y + dy) * width + x + dx].toInt()
                    }
                }
                if (neighbors >= 1) cleaned[index] = 1
            }
        }
        // Give LaMa a repairable-width region rather than a one-pixel centerline.
        // Suggestions remain conservative: expand only already-connected candidates
        // by one analysis pixel in every direction.
        val expanded = ByteArray(cleaned.size)
        for (y in 1 until height - 1) {
            for (x in 1 until width - 1) {
                val index = y * width + x
                if (cleaned[index].toInt() == 0) continue
                for (dy in -1..1) for (dx in -1..1) {
                    expanded[(y + dy) * width + x + dx] = 1
                }
            }
        }
        val coverage = expanded.count { it.toInt() != 0 }.toFloat() / expanded.size
        // Dense texture or a heavily damaged image is not a reliable scratch
        // candidate. Prefer asking for manual selection over proposing a huge mask.
        if (coverage > MAX_SUGGESTED_COVERAGE) {
            return Detection(width, height, ByteArray(expanded.size))
        }
        return Detection(width, height, expanded)
    }
}
