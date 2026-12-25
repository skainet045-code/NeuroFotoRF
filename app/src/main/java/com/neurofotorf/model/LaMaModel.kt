package com.neurofotorf.model

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import java.io.File
import java.security.MessageDigest

/** Opens the pinned LaMa graph on CPU; Fourier-heavy operators are not delegated to NNAPI. */
object LaMaModel {
    fun isInstalled(context: Context): Boolean {
        val definition = ModelCatalog.LAMA_INPAINTING
        val file = ModelCatalog.file(context, definition)
        return file.isFile && file.length() == definition.expectedSizeBytes &&
            file.sha256().equals(definition.sha256, ignoreCase = true)
    }

    fun open(context: Context): OrtSession {
        val definition = ModelCatalog.LAMA_INPAINTING
        val file = ModelCatalog.file(context, definition)
        check(file.isFile && file.length() == definition.expectedSizeBytes) {
            "LaMa model is missing or has an unexpected file size"
        }
        check(file.sha256().equals(definition.sha256, ignoreCase = true)) {
            "LaMa model checksum mismatch; download it again"
        }
        val options = OrtSession.SessionOptions()
        return try {
            options.setIntraOpNumThreads(2)
            val session = OrtEnvironment.getEnvironment()
                .createSession(file.absolutePath, options)
            try {
                validate(session)
                session
            } catch (error: Throwable) {
                runCatching { session.close() }
                throw error
            }
        } finally {
            options.close()
        }
    }

    private fun validate(session: OrtSession) {
        require(session.inputNames == setOf("image", "mask")) {
            "LaMa graph must expose image and mask inputs"
        }
        require("output" in session.outputNames) {
            "LaMa graph must expose output tensor"
        }
        val image = session.inputInfo["image"]?.info as? TensorInfo
            ?: error("LaMa image input is not a tensor")
        val mask = session.inputInfo["mask"]?.info as? TensorInfo
            ?: error("LaMa mask input is not a tensor")
        val output = session.outputInfo["output"]?.info as? TensorInfo
            ?: error("LaMa output is not a tensor")
        require(image.type == OnnxJavaType.FLOAT && mask.type == OnnxJavaType.FLOAT &&
            output.type == OnnxJavaType.FLOAT) { "LaMa tensors must be float32" }
        require(LaMaTensorShape.matches(image.shape, longArrayOf(1, 3, 512, 512))) {
            "Unexpected LaMa image tensor shape"
        }
        require(LaMaTensorShape.matches(mask.shape, longArrayOf(1, 1, 512, 512))) {
            "Unexpected LaMa mask tensor shape"
        }
        require(LaMaTensorShape.matches(output.shape, longArrayOf(1, 3, 512, 512))) {
            "Unexpected LaMa output tensor shape"
        }
    }

    private fun File.sha256(): String {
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
}
