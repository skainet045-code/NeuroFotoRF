package com.neurofotorf.model

import android.content.Context
import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import java.security.MessageDigest
import com.neurofotorf.image.OnnxTileInference

/**
 * Opens the pinned model from app-private storage and validates its public
 * tensor contract before exposing it to the tiled processor.
 */
object RealEsrganModel {
    fun open(context: Context): OnnxTileInference {
        val modelFile = ModelCatalog.file(context)
        check(modelFile.isFile && modelFile.length() > 0L) {
            "The Real-ESRGAN model has not been downloaded"
        }
        check(modelFile.sha256().equals(ModelCatalog.SHA256, ignoreCase = true)) {
            "Stored model checksum mismatch; download the model again"
        }

        val options = OrtSession.SessionOptions()
        val session = try {
            OrtEnvironment.getEnvironment().createSession(modelFile.absolutePath, options)
        } finally {
            options.close()
        }

        try {
            require(ModelCatalog.INPUT_NAME in session.inputNames) {
                "Model input '${ModelCatalog.INPUT_NAME}' was not found"
            }
            require(ModelCatalog.OUTPUT_NAME in session.outputNames) {
                "Model output '${ModelCatalog.OUTPUT_NAME}' was not found"
            }

            val input = session.inputInfo[ModelCatalog.INPUT_NAME]?.info as? TensorInfo
                ?: error("Model input is not a tensor")
            val output = session.outputInfo[ModelCatalog.OUTPUT_NAME]?.info as? TensorInfo
                ?: error("Model output is not a tensor")

            require(input.type == OnnxJavaType.FLOAT && output.type == OnnxJavaType.FLOAT) {
                "Real-ESRGAN expects float32 input and output tensors"
            }
            require(input.shape.size == 4 && input.shape[1] == 3L) {
                "Expected RGB NCHW input tensor [1,3,H,W]"
            }
            require(output.shape.size == 4 && output.shape[1] == 3L) {
                "Expected RGB NCHW output tensor [1,3,H,W]"
            }
            require(input.shape[0] == 1L || input.shape[0] < 0L) {
                "Model must accept a single image per inference"
            }
            require(output.shape[0] == 1L || output.shape[0] < 0L) {
                "Model must return a single image per inference"
            }

            return OnnxTileInference(
                session = session,
                inputName = ModelCatalog.INPUT_NAME,
                outputName = ModelCatalog.OUTPUT_NAME,
                scaleFactor = ModelCatalog.SCALE_FACTOR
            )
        } catch (error: Throwable) {
            session.close()
            throw error
        }
    }
}

private fun java.io.File.sha256(): String {
    val digest = MessageDigest.getInstance("SHA-256")
    inputStream().buffered().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
