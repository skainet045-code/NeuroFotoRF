package com.neurofotorf.image

import android.graphics.Bitmap
import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo

/**
 * Adapter for RGB NCHW float models with a single [1,3,H,W] input and
 * [1,3,H*scaleFactor,W*scaleFactor] output.
 */
class OnnxTileInference(
    private val session: OrtSession,
    private val inputName: String,
    private val outputName: String,
    override val scaleFactor: Int = 1,
    val executionProviderName: String = "unknown"
) : TileInference {
    init {
        require(scaleFactor > 0) { "Model scale factor must be positive" }
    }

    override fun close() = session.close()

    override fun run(tile: Bitmap, mode: EnhancementMode): Bitmap {
        val width = tile.width
        val height = tile.height
        val pixelCount = Math.multiplyExact(width, height)
        val pixels = IntArray(pixelCount)
        tile.getPixels(pixels, 0, width, 0, 0, width, height)
        val inputBuffer = RgbNchwTensor.toInputBuffer(pixels)
        val inputShape = longArrayOf(1L, 3L, height.toLong(), width.toLong())

        OnnxTensor.createTensor(
            OrtEnvironment.getEnvironment(),
            inputBuffer,
            inputShape
        ).use { inputTensor ->
            session.run(mapOf(inputName to inputTensor)).use { result ->
                val outputValue = result.get(outputName).orElseThrow {
                    IllegalStateException("Model output '$outputName' was not returned")
                }
                val outputTensor = outputValue as? OnnxTensor
                    ?: error("Model output '$outputName' is not a tensor")
                val outputInfo = outputTensor.info as? TensorInfo
                    ?: error("Model output '$outputName' has no tensor metadata")
                require(outputInfo.type == OnnxJavaType.FLOAT) {
                    "Real-ESRGAN output must be float32"
                }

                val outputWidth = Math.multiplyExact(width, scaleFactor)
                val outputHeight = Math.multiplyExact(height, scaleFactor)
                val expectedShape = longArrayOf(
                    1L, 3L, outputHeight.toLong(), outputWidth.toLong()
                )
                require(outputInfo.shape.contentEquals(expectedShape)) {
                    "Model output must be [1,3,$outputHeight,$outputWidth]"
                }

                // getFloatBuffer returns a flat copy. Unlike getValue(), it avoids
                // allocating one Java FloatArray per row and channel.
                val outputBuffer = outputTensor.floatBuffer
                    ?: error("Model output cannot be read as float32")
                val outputPixels = RgbNchwTensor.toArgbPixels(
                    outputBuffer, outputWidth, outputHeight
                )

                // Real-ESRGAN already performs learned detail reconstruction.
                // Running a second 3x3 CPU sharpen over every 4x output tile is
                // redundant and can dominate latency on mid-range phones.
                if (!shouldApplyCpuPostFilter(mode)) {
                    return Bitmap.createBitmap(
                        outputPixels, outputWidth, outputHeight, Bitmap.Config.ARGB_8888
                    )
                }

                val pixelMode = when (mode) {
                    EnhancementMode.PORTRAIT -> PixelEnhancementMode.NATURAL_SHARP
                    EnhancementMode.SUPER_SHARP_X2 -> PixelEnhancementMode.STRONG_SHARP
                    EnhancementMode.COLOR -> PixelEnhancementMode.VIBRANT
                    EnhancementMode.DENOISE -> PixelEnhancementMode.DENOISE
                    EnhancementMode.DETAIL -> PixelEnhancementMode.DETAIL
                    EnhancementMode.QUALITY -> PixelEnhancementMode.QUALITY
                }
                val styledPixels = PixelEnhancer.process(
                    outputPixels, outputWidth, outputHeight, pixelMode
                )
                return Bitmap.createBitmap(
                    styledPixels, outputWidth, outputHeight, Bitmap.Config.ARGB_8888
                )
            }
        }
    }
}
