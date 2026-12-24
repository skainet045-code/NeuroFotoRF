package com.neurofotorf.image

import android.graphics.Bitmap
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.roundToInt

/**
 * Adapter for RGB NCHW float models with a single [1,3,H,W] input and
 * [1,3,H*scaleFactor,W*scaleFactor] output. The caller must pass the model's
 * verified scale factor and tensor names.
 */
class OnnxTileInference(
    private val session: OrtSession,
    private val inputName: String,
    private val outputName: String,
    override val scaleFactor: Int = 1
) : TileInference {
    init {
        require(scaleFactor > 0) { "Model scale factor must be positive" }
    }

    override fun close() = session.close()

    override fun run(tile: Bitmap, mode: EnhancementMode): Bitmap {
        val width = tile.width
        val height = tile.height
        val pixels = IntArray(width * height)
        tile.getPixels(pixels, 0, width, 0, 0, width, height)

        val buffer = ByteBuffer.allocateDirect(3 * width * height * Float.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        for (channel in 0..2) {
            for (pixel in pixels) {
                val value = when (channel) {
                    0 -> (pixel ushr 16) and 255
                    1 -> (pixel ushr 8) and 255
                    else -> pixel and 255
                }
                buffer.put(value / 255f)
            }
        }
        buffer.rewind()

        OnnxTensor.createTensor(
            OrtEnvironment.getEnvironment(),
            buffer,
            longArrayOf(1, 3, height.toLong(), width.toLong())
        ).use { tensor ->
            session.run(mapOf(inputName to tensor)).use { result ->
                @Suppress("UNCHECKED_CAST")
                val data = result.get(outputName).get().value as Array<Array<Array<FloatArray>>>
                require(data.size == 1 && data[0].size == 3) {
                    "Expected ONNX output tensor with shape [1,3,H,W]"
                }

                val outputHeight = data[0][0].size
                val outputWidth = data[0][0].firstOrNull()?.size ?: 0
                require(
                    outputWidth == width * scaleFactor &&
                        outputHeight == height * scaleFactor &&
                        data[0].all { channel -> channel.size == outputHeight &&
                            channel.all { row -> row.size == outputWidth } }
                ) {
                    "Model output must be [1,3,${height * scaleFactor},${width * scaleFactor}]"
                }

                val output = IntArray(outputWidth * outputHeight)
                for (y in 0 until outputHeight) {
                    for (x in 0 until outputWidth) {
                        fun channel(index: Int): Int {
                            val value = data[0][index][y][x]
                            require(value.isFinite()) { "Model output contains a non-finite value" }
                            return (value.coerceIn(0f, 1f) * 255f).roundToInt()
                        }

                        output[y * outputWidth + x] =
                            (255 shl 24) or
                                (channel(0) shl 16) or
                                (channel(1) shl 8) or
                                channel(2)
                    }
                }
                val aiBitmap = Bitmap.createBitmap(
                    output,
                    outputWidth,
                    outputHeight,
                    Bitmap.Config.ARGB_8888
                )
                return applySelectedStyle(aiBitmap, mode)
            }
        }
    }

    /**
     * Apply the selected finishing style to the AI-upscaled tile. The ONNX
     * model performs the actual super-resolution; these are restrained
     * finishing adjustments, not separate neural models.
     */
    private fun applySelectedStyle(source: Bitmap, mode: EnhancementMode): Bitmap {
        // Real-ESRGAN already performs restoration and detail reconstruction.
        // Avoid an expensive second neighbourhood-filter pass for natural/sharp modes.
        if (mode != EnhancementMode.COLOR) return source

        val width = source.width
        val height = source.height
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)
        for (index in pixels.indices) {
            val pixel = pixels[index]
            val red = (pixel ushr 16) and 255
            val green = (pixel ushr 8) and 255
            val blue = pixel and 255
            val luminance = .2126f * red + .7152f * green + .0722f * blue
            val adjustedRed = (luminance + (red - luminance) * 1.16f).toInt().coerceIn(0, 255)
            val adjustedGreen = (luminance + (green - luminance) * 1.16f).toInt().coerceIn(0, 255)
            val adjustedBlue = (luminance + (blue - luminance) * 1.16f).toInt().coerceIn(0, 255)
            pixels[index] = (pixel and 0xFF000000.toInt()) or
                (adjustedRed shl 16) or (adjustedGreen shl 8) or adjustedBlue
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).also {
            source.recycle()
        }

}
}
