package com.neurofotorf.image

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.TensorInfo
import android.graphics.Bitmap
import com.neurofotorf.model.OpenedDdColorSession
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Runs DDColor at 512px and restores its chroma onto the source's full-resolution L*. */
object DdColorColorizer {
    const val MODEL_SIZE = 512

    suspend fun process(source: Bitmap, model: OpenedDdColorSession): Bitmap {
        require(source.width > 0 && source.height > 0)
        val scaled = Bitmap.createScaledBitmap(source, MODEL_SIZE, MODEL_SIZE, true)
        val chroma = try {
            val scaledPixels = IntArray(MODEL_SIZE * MODEL_SIZE)
            scaled.getPixels(scaledPixels, 0, MODEL_SIZE, 0, 0, MODEL_SIZE, MODEL_SIZE)
            val neutralPixels = LabColorization.neutralGrayPixels(scaledPixels, MODEL_SIZE, MODEL_SIZE)
            val inputBuffer = DdColorTensor.encodeInput(neutralPixels)
            OnnxTensor.createTensor(
                OrtEnvironment.getEnvironment(), inputBuffer,
                longArrayOf(1, 3, MODEL_SIZE.toLong(), MODEL_SIZE.toLong())
            ).use { inputTensor ->
                model.session.run(mapOf(model.inputName to inputTensor)).use { result ->
                    val value = result.get(model.outputName).orElseThrow {
                        IllegalStateException("DDColor did not return chroma output")
                    }
                    val tensor = value as? OnnxTensor ?: error("DDColor output is not a tensor")
                    val info = tensor.info as? TensorInfo ?: error("DDColor output has no tensor metadata")
                    require(info.type == OnnxJavaType.FLOAT &&
                        info.shape.contentEquals(longArrayOf(1, 2, MODEL_SIZE.toLong(), MODEL_SIZE.toLong()))) {
                        "DDColor output must be float32 [1,2,512,512]"
                    }
                    val buffer = tensor.floatBuffer ?: error("DDColor output is not float32")
                    DdColorTensor.decodeOutput(buffer, MODEL_SIZE, MODEL_SIZE)
                }
            }
        } finally {
            if (scaled !== source) scaled.recycle()
        }

        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val sourceRow = IntArray(source.width)
        try {
            for (y in 0 until source.height) {
                currentCoroutineContext().ensureActive()
                source.getPixels(sourceRow, 0, source.width, 0, y, source.width, 1)
                val colored = LabColorization.colorizeRow(
                    sourceRow, y, source.width, source.height,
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
