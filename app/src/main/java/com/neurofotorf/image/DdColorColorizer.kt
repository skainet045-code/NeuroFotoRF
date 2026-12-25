package com.neurofotorf.image

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.TensorInfo
import android.graphics.Bitmap
import com.neurofotorf.model.DdColorModel
import com.neurofotorf.model.OpenedDdColorSession
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Runs a 512px DDColor inference and applies predicted chroma to source-resolution L*. */
object DdColorColorizer {
    suspend fun process(source: Bitmap, model: OpenedDdColorSession): Bitmap {
        require(source.width > 0 && source.height > 0)
        val modelSize = DdColorModel.INPUT_SIZE
        val scaled = Bitmap.createScaledBitmap(source, modelSize, modelSize, true)
        val chroma = try {
            val pixels = IntArray(modelSize * modelSize)
            scaled.getPixels(pixels, 0, modelSize, 0, 0, modelSize, modelSize)
            val neutralPixels = LabColorization.neutralGrayPixels(pixels, modelSize, modelSize)
            val input = DdColorTensor.encodeInput(neutralPixels)
            OnnxTensor.createTensor(
                OrtEnvironment.getEnvironment(), input,
                longArrayOf(1, 3, modelSize.toLong(), modelSize.toLong())
            ).use { inputTensor ->
                model.session.run(mapOf(model.inputName to inputTensor)).use { result ->
                    val tensor = result.get(model.outputName).orElseThrow {
                        IllegalStateException("DDColor returned no chroma output")
                    } as? OnnxTensor ?: error("DDColor output is not a tensor")
                    val info = tensor.info as? TensorInfo ?: error("DDColor output has no tensor metadata")
                    require(info.type == OnnxJavaType.FLOAT &&
                        info.shape.contentEquals(longArrayOf(1, 2, modelSize.toLong(), modelSize.toLong()))) {
                        "DDColor output must be float32 [1,2,512,512]"
                    }
                    val buffer = tensor.floatBuffer ?: error("DDColor output is not float32")
                    DdColorTensor.decodeOutput(buffer, modelSize, modelSize)
                }
            }
        } finally {
            if (scaled !== source) scaled.recycle()
        }

        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val row = IntArray(source.width)
        try {
            for (y in 0 until source.height) {
                currentCoroutineContext().ensureActive()
                source.getPixels(row, 0, source.width, 0, y, source.width, 1)
                val colored = LabColorization.colorizeRow(
                    row, y, source.width, source.height,
                    chroma.a, chroma.b, chroma.width, chroma.height
                )
                output.setPixels(colored, 0, source.width, 0, y, source.width, 1)
            }
            return output
        } catch (error: Throwable) {
            output.recycle()
            throw error
        }
    }
}
