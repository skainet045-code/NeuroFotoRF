package com.neurofotorf.image

import android.graphics.Bitmap
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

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
                val outputTensor = result.get(outputName).get() as? OnnxTensor
                    ?: error("Model output is not a tensor")
                val outputInfo = outputTensor.info as? TensorInfo
                    ?: error("Model output is missing tensor shape information")
                val shape = outputInfo.shape
                require(shape.size == 4 && shape[0] == 1L && shape[1] == 3L) {
                    "Expected ONNX output tensor with shape [1,3,H,W]"
                }
                require(
                    shape[2] in 1..Int.MAX_VALUE.toLong() &&
                        shape[3] in 1..Int.MAX_VALUE.toLong()
                ) {
                    "Model output has invalid spatial dimensions"
                }

                val outputHeight = shape[2].toInt()
                val outputWidth = shape[3].toInt()
                require(
                    outputWidth == width * scaleFactor &&
                        outputHeight == height * scaleFactor
                ) {
                    "Model output must be [1,3,${height * scaleFactor},${width * scaleFactor}]"
                }

                val outputBuffer = outputTensor.floatBuffer
                    ?: error("Model output cannot be read as float32")
                val output = PlanarRgbConverter.toArgb(outputBuffer, outputWidth, outputHeight)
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
        val pixelMode = when (mode) {
            EnhancementMode.PORTRAIT -> PixelEnhancementMode.NATURAL_SHARP
            EnhancementMode.SUPER_SHARP_X2 -> PixelEnhancementMode.STRONG_SHARP
            EnhancementMode.COLOR -> PixelEnhancementMode.VIBRANT
            EnhancementMode.DENOISE -> PixelEnhancementMode.DENOISE
            EnhancementMode.DETAIL -> PixelEnhancementMode.DETAIL
            EnhancementMode.QUALITY -> PixelEnhancementMode.QUALITY
        }
        val width = source.width
        val height = source.height
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)
        val adjusted = PixelEnhancer.process(pixels, width, height, pixelMode)
        return try {
            Bitmap.createBitmap(adjusted, width, height, Bitmap.Config.ARGB_8888)
        } finally {
            source.recycle()
        }
    }

}
