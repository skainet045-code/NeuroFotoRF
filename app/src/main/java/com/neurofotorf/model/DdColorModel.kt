package com.neurofotorf.model

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.os.Build
import java.io.File
import java.security.MessageDigest

/** Owns one validated DDColor session. Close it before opening another ONNX model. */
class OpenedDdColorSession internal constructor(
    val session: OrtSession,
    val inputName: String,
    val outputName: String
) : AutoCloseable {
    override fun close() = session.close()
}

object DdColorModel {
    private const val INPUT_SIZE = 512

    fun isInstalled(context: Context): Boolean {
        val definition = ModelCatalog.DDCOLOR_TINY
        val file = ModelCatalog.file(context, definition)
        return file.isFile && file.length() in 1..definition.maxBytes &&
            file.sha256().equals(definition.sha256, ignoreCase = true)
    }

    fun open(context: Context): OpenedDdColorSession {
        val definition = ModelCatalog.DDCOLOR_TINY
        val file = ModelCatalog.file(context, definition)
        check(file.isFile && file.length() in 1..definition.maxBytes) {
            "DDColor-Tiny has not been downloaded or has an invalid size"
        }
        check(file.sha256().equals(definition.sha256, ignoreCase = true)) {
            "DDColor-Tiny SHA-256 mismatch; download the model again"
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
                validate(candidate)
                runSmokeTest(candidate, candidate.inputNames.single(), candidate.outputNames.single())
            }
        )
        return OpenedDdColorSession(session, session.inputNames.single(), session.outputNames.single())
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


    private fun runSmokeTest(session: OrtSession, inputName: String, outputName: String) {
        val count = INPUT_SIZE * INPUT_SIZE
        val values = java.nio.ByteBuffer.allocateDirect(count * 3 * Float.SIZE_BYTES)
            .order(java.nio.ByteOrder.nativeOrder())
            .asFloatBuffer()
        repeat(count * 3) { values.put(0.5f) }
        values.rewind()
        OnnxTensor.createTensor(
            OrtEnvironment.getEnvironment(),
            values,
            longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())
        ).use { input ->
            session.run(mapOf(inputName to input)).use { result ->
                val output = result.get(outputName).orElseThrow {
                    IllegalStateException("DDColor smoke test did not return output")
                } as? ai.onnxruntime.OnnxTensor ?: error("DDColor smoke output is not a tensor")
                val info = output.info as? TensorInfo ?: error("DDColor smoke output has no metadata")
                require(info.type == OnnxJavaType.FLOAT &&
                    info.shape.contentEquals(longArrayOf(1, 2, INPUT_SIZE.toLong(), INPUT_SIZE.toLong()))) {
                    "DDColor smoke test returned an invalid tensor"
                }
            }
        }
    }

    private fun validate(session: OrtSession) {
        require(session.inputNames.size == 1 && session.outputNames.size == 1) {
            "DDColor graph must expose one input and one output"
        }
        val input = session.inputInfo[session.inputNames.single()]?.info as? TensorInfo
            ?: error("DDColor input is not a tensor")
        val output = session.outputInfo[session.outputNames.single()]?.info as? TensorInfo
            ?: error("DDColor output is not a tensor")
        require(input.type == OnnxJavaType.FLOAT && output.type == OnnxJavaType.FLOAT) {
            "DDColor I/O tensors must be float32"
        }
        require(input.shape.contentEquals(longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong()))) {
            "DDColor input must be [1,3,512,512]"
        }
        require(output.shape.contentEquals(longArrayOf(1, 2, INPUT_SIZE.toLong(), INPUT_SIZE.toLong()))) {
            "DDColor output must be [1,2,512,512]"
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
