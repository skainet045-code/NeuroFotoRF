package com.neurofotorf.image

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.roundToInt

/** Runs one fixed-size LaMa crop and composites generated pixels only through the brush mask. */
object LaMaInpainting {
    const val INPUT_SIZE = 512

    fun process(
        source: Bitmap,
        mask: Bitmap,
        session: OrtSession,
        copySource: Boolean = true
    ): Bitmap {
        require(source.width == mask.width && source.height == mask.height) {
            "Damage mask dimensions must match the source photo"
        }
        val width = source.width
        val height = source.height
        val bounds = findMaskBounds(mask)
            ?: throw IllegalArgumentException("Нарисуйте кистью область для восстановления")
        val crop = InpaintingGeometry.contextCrop(bounds, width, height)
        val sourceRect = Rect(crop.left, crop.top, crop.right, crop.bottom)
        val targetRect = RectF(0f, 0f, INPUT_SIZE.toFloat(), INPUT_SIZE.toFloat())
        val inputImage = Bitmap.createBitmap(INPUT_SIZE, INPUT_SIZE, Bitmap.Config.ARGB_8888)
        val inputMask = Bitmap.createBitmap(INPUT_SIZE, INPUT_SIZE, Bitmap.Config.ARGB_8888)
        try {
            Canvas(inputImage).drawBitmap(
                source, sourceRect, targetRect,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            )
            Canvas(inputMask).drawBitmap(
                mask, sourceRect, targetRect,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            )
            val imagePixels = IntArray(INPUT_SIZE * INPUT_SIZE)
            val maskPixels = IntArray(INPUT_SIZE * INPUT_SIZE)
            inputImage.getPixels(imagePixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
            inputMask.getPixels(maskPixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)

            val imageBuffer = LaMaTensorEncoder.imageNchw(imagePixels, INPUT_SIZE, INPUT_SIZE)
            val maskAlpha = IntArray(maskPixels.size) { Color.alpha(maskPixels[it]) }
            val maskBuffer = LaMaTensorEncoder.maskNchw(maskAlpha, INPUT_SIZE, INPUT_SIZE)

            val generatedPixels = OnnxTensor.createTensor(
                OrtEnvironment.getEnvironment(), imageBuffer,
                longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())
            ).use { imageTensor ->
                OnnxTensor.createTensor(
                    OrtEnvironment.getEnvironment(), maskBuffer,
                    longArrayOf(1, 1, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())
                ).use { maskTensor ->
                    session.run(mapOf("image" to imageTensor, "mask" to maskTensor)).use { result ->
                        val tensor = result.get("output").orElseThrow {
                            IllegalStateException("LaMa did not return output")
                        } as? OnnxTensor ?: error("LaMa output is not a tensor")
                        val values = tensor.floatBuffer ?: error("LaMa output is not float32")
                        val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
                        val plane = INPUT_SIZE * INPUT_SIZE
                        for (index in pixels.indices) {
                            val red = safeChannel(values.get(index))
                            val green = safeChannel(values.get(plane + index))
                            val blue = safeChannel(values.get(2 * plane + index))
                            pixels[index] = Color.rgb(red, green, blue)
                        }
                        pixels
                    }
                }
            }

            // Keep memory bounded: composite one source row at a time instead of
            // allocating crop-sized copies and three full-frame IntArrays.
            // The worker can safely mutate its decoded working copy: the original
            // file is archived separately. This avoids another full-frame 4-byte/pixel allocation.
            val output = if (copySource) source.copy(Bitmap.Config.ARGB_8888, true) else source
            return try {
                val sourceRow = IntArray(crop.width)
                val maskRow = IntArray(crop.width)
                val outputRow = IntArray(crop.width)
                for (row in 0 until crop.height) {
                    val y = crop.top + row
                    source.getPixels(sourceRow, 0, crop.width, crop.left, y, crop.width, 1)
                    mask.getPixels(maskRow, 0, crop.width, crop.left, y, crop.width, 1)
                    for (x in 0 until crop.width) {
                        val alpha = Color.alpha(maskRow[x]) / 255f
                        if (alpha <= 0f) {
                            outputRow[x] = sourceRow[x]
                            continue
                        }
                        val modelX = ((x + 0.5f) * INPUT_SIZE / crop.width - 0.5f)
                            .coerceIn(0f, (INPUT_SIZE - 1).toFloat())
                        val modelYf = ((row + 0.5f) * INPUT_SIZE / crop.height - 0.5f)
                            .coerceIn(0f, (INPUT_SIZE - 1).toFloat())
                        val fill = sampleBilinear(generatedPixels, modelX, modelYf)
                        val original = sourceRow[x]
                        outputRow[x] = Color.rgb(
                            mix(Color.red(original), Color.red(fill), alpha),
                            mix(Color.green(original), Color.green(fill), alpha),
                            mix(Color.blue(original), Color.blue(fill), alpha)
                        )
                    }
                    output.setPixels(outputRow, 0, crop.width, crop.left, y, crop.width, 1)
                }
                output
            } catch (error: Throwable) {
                if (output !== source) output.recycle()
                throw error
            }
        } finally {
            inputImage.recycle()
            inputMask.recycle()
        }
    }

    private fun findMaskBounds(mask: Bitmap): IntRect? {
        val row = IntArray(mask.width)
        var minX = mask.width
        var minY = mask.height
        var maxX = -1
        var maxY = -1
        for (y in 0 until mask.height) {
            mask.getPixels(row, 0, mask.width, 0, y, mask.width, 1)
            for (x in row.indices) {
                if (Color.alpha(row[x]) > 0) {
                    minX = minOf(minX, x)
                    minY = minOf(minY, y)
                    maxX = maxOf(maxX, x)
                    maxY = maxOf(maxY, y)
                }
            }
        }
        return if (maxX < 0) null else IntRect(minX, minY, maxX + 1, maxY + 1)
    }

    private fun sampleBilinear(pixels: IntArray, x: Float, y: Float): Int {
        val x0 = x.toInt()
        val y0 = y.toInt()
        val x1 = minOf(x0 + 1, INPUT_SIZE - 1)
        val y1 = minOf(y0 + 1, INPUT_SIZE - 1)
        val dx = x - x0
        val dy = y - y0
        fun channel(shift: Int): Int {
            val topLeft = (pixels[y0 * INPUT_SIZE + x0] ushr shift) and 0xFF
            val topRight = (pixels[y0 * INPUT_SIZE + x1] ushr shift) and 0xFF
            val bottomLeft = (pixels[y1 * INPUT_SIZE + x0] ushr shift) and 0xFF
            val bottomRight = (pixels[y1 * INPUT_SIZE + x1] ushr shift) and 0xFF
            val top = topLeft * (1f - dx) + topRight * dx
            val bottom = bottomLeft * (1f - dx) + bottomRight * dx
            return (top * (1f - dy) + bottom * dy).roundToInt().coerceIn(0, 255)
        }
        return Color.rgb(channel(16), channel(8), channel(0))
    }

    private fun safeChannel(value: Float): Int =
        if (value.isFinite()) value.roundToInt().coerceIn(0, 255) else 0

    private fun mix(original: Int, generated: Int, alpha: Float): Int =
        (original * (1f - alpha) + generated * alpha).roundToInt().coerceIn(0, 255)
}
