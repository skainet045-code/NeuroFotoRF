package com.neurofotorf.model

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.os.Build
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/** A validated DDColor session. Callers must close it before opening another ONNX model. */
class OpenedDdColorSession internal constructor(
    val session: OrtSession,
    val inputName: String,
    val outputName: String
) : AutoCloseable {
    override fun close() = session.close()
}

/**
 * DDColor remains unavailable while the APK-pinned manifest marks its weights
 * as a candidate. This gate is intentional: model metadata alone is not approval.
 */
object DdColorModel {
    const val MODEL_ID = "ddcolor-paper-tiny-int8"
    const val INPUT_SIZE = 512

    fun isInstalled(context: Context): Boolean {
        val definition = runCatching {
            ModelManifestRepository.findDownloadable(context, MODEL_ID)
        }.getOrNull() ?: return false
        return runCatching {
            val file = ModelCatalog.file(context, definition)
            file.isFile && file.length() in 1L..definition.maxBytes &&
                file.sha256().equals(definition.sha256, ignoreCase = true)
        }.getOrDefault(false)
    }

    fun open(context: Context): OpenedDdColorSession {
        val definition = requireNotNull(
            ModelManifestRepository.findDownloadable(context, MODEL_ID)
        ) { "DDColor is still a candidate and is not approved for download or inference" }
        val file = ModelCatalog.file(context, definition)
        check(file.isFile && file.length() in 1L..definition.maxBytes) {
            "DDColor model is not installed or has an invalid size"
        }
        check(file.sha256().equals(definition.sha256, ignoreCase = true)) {
            "DDColor SHA-256 mismatch; download the model again"
        }

        val inputSpec = definition.inputTensors.single()
        val outputSpec = definition.outputTensors.single()
        require(inputSpec.shape == listOf(1L, 3L, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())) {
            "Unsupported DDColor input tensor contract"
        }
        require(outputSpec.shape == listOf(1L, 2L, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())) {
            "Unsupported DDColor output tensor contract"
        }

        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) add(OrtExecutionProvider.NNAPI)
            add(OrtExecutionProvider.XNNPACK)
            add(OrtExecutionProvider.CPU)
        }
        val session = OrtSessionProviderFallback.open(
            providers = providers,
            openSession = { provider -> createSession(file, provider) },
            validateSession = { candidate ->
                validate(candidate, inputSpec.name, outputSpec.name)
                runSmokeTest(candidate, inputSpec.name, outputSpec.name)
            }
        )
        return OpenedDdColorSession(session, inputSpec.name, outputSpec.name)
    }

    private fun createSession(file: File, provider: OrtExecutionProvider): OrtSession {
        val options = OrtSession.SessionOptions()
        return try {
            options.setIntraOpNumThreads(2)
            when (provider) {
                OrtExecutionProvider.NNAPI -> options.addNnapi()
                OrtExecutionProvider.XNNPACK -> options.addXnnpack(emptyMap())
                OrtExecutionProvider.CPU -> Unit
            }
            OrtEnvironment.getEnvironment().createSession(file.absolutePath, options)
        } finally {
            options.close()
        }
    }

    private fun validate(session: OrtSession, inputName: String, outputName: String) {
        require(session.inputNames == setOf(inputName) && session.outputNames == setOf(outputName)) {
            "DDColor graph input/output names do not match the pinned manifest"
        }
        val input = session.inputInfo[inputName]?.info as? TensorInfo
            ?: error("DDColor input is not a tensor")
        val output = session.outputInfo[outputName]?.info as? TensorInfo
            ?: error("DDColor output is not a tensor")
        require(input.type == OnnxJavaType.FLOAT && output.type == OnnxJavaType.FLOAT) {
            "DDColor I/O tensors must be float32"
        }
        require(input.shape.contentEquals(longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong()))) {
            "DDColor input must be float32 [1,3,512,512]"
        }
        require(output.shape.contentEquals(longArrayOf(1, 2, INPUT_SIZE.toLong(), INPUT_SIZE.toLong()))) {
            "DDColor output must be float32 [1,2,512,512]"
        }
    }

    private fun runSmokeTest(session: OrtSession, inputName: String, outputName: String) {
        val count = INPUT_SIZE * INPUT_SIZE
        val values = ByteBuffer.allocateDirect(count * 3 * Float.SIZE_BYTES)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
        repeat(count * 3) { values.put(0.5f) }
        values.rewind()
        OnnxTensor.createTensor(
            OrtEnvironment.getEnvironment(), values,
            longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())
        ).use { input ->
            session.run(mapOf(inputName to input)).use { result ->
                val tensor = result.get(outputName).orElseThrow {
                    IllegalStateException("DDColor smoke test returned no output")
                } as? OnnxTensor ?: error("DDColor smoke output is not a tensor")
                val info = tensor.info as? TensorInfo ?: error("DDColor output has no tensor metadata")
                require(info.type == OnnxJavaType.FLOAT &&
                    info.shape.contentEquals(longArrayOf(1, 2, INPUT_SIZE.toLong(), INPUT_SIZE.toLong()))) {
                    "DDColor smoke test returned an invalid tensor"
                }
            }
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
