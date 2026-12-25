package com.neurofotorf.model

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import java.io.File
import java.security.MessageDigest

/**
 * Opens the exact LaMa artifact described by the APK-pinned manifest.
 *
 * The current manifest deliberately keeps this artifact as CANDIDATE. This
 * adapter can validate an already-installed file, but the download worker must
 * not offer it until Android runtime and memory tests approve the model.
 */
object LaMaModel {
    const val MODEL_ID = "lama-fp32"

    fun isInstalled(context: Context): Boolean = runCatching {
        val entry = requireNotNull(ModelManifestRepository.findEntry(context, MODEL_ID))
        val digest = requireNotNull(entry.sha256)
        val file = modelFile(context, entry.fileName)
        file.isFile && file.length() in 1L..entry.maxBytes &&
            file.sha256().equals(digest, ignoreCase = true)
    }.getOrDefault(false)

    fun open(context: Context): OrtSession {
        val entry = requireNotNull(ModelManifestRepository.findEntry(context, MODEL_ID)) {
            "LaMa model is not present in the APK manifest"
        }
        check(entry.task == ManifestModelTask.INPAINTING) {
            "Manifest entry is not an inpainting model"
        }
        val file = modelFile(context, entry.fileName)
        check(file.isFile && file.length() in 1L..entry.maxBytes) {
            "LaMa model is missing or exceeds the manifest size limit"
        }
        val expectedDigest = requireNotNull(entry.sha256) {
            "LaMa model has no pinned SHA-256"
        }
        check(file.sha256().equals(expectedDigest, ignoreCase = true)) {
            "LaMa model checksum mismatch; download it again"
        }

        val options = OrtSession.SessionOptions()
        return try {
            options.setIntraOpNumThreads(2)
            val session = OrtEnvironment.getEnvironment()
                .createSession(file.absolutePath, options)
            try {
                validate(session, entry)
                session
            } catch (error: Throwable) {
                runCatching { session.close() }
                throw error
            }
        } finally {
            options.close()
        }
    }

    private fun validate(session: OrtSession, entry: ModelManifestEntry) {
        val contract = requireNotNull(entry.tensors) {
            "LaMa manifest entry has no tensor contract"
        }
        val expectedInputs = contract.inputs.map { it.name }.toSet()
        require(session.inputNames == expectedInputs) {
            "LaMa graph inputs do not match the manifest contract"
        }
        val expectedOutputs = contract.outputs.map { it.name }.toSet()
        require(expectedOutputs.all { it in session.outputNames }) {
            "LaMa graph outputs do not match the manifest contract"
        }
        contract.inputs.forEach { spec ->
            val info = session.inputInfo[spec.name]?.info as? TensorInfo
                ?: error("LaMa input '${spec.name}' is not a tensor")
            require(info.type == OnnxJavaType.FLOAT) {
                "LaMa input '${spec.name}' must be float32"
            }
            require(info.shape.contentEquals(spec.shape.toLongArray())) {
                "LaMa input '${spec.name}' has an unexpected shape"
            }
        }
        contract.outputs.forEach { spec ->
            val info = session.outputInfo[spec.name]?.info as? TensorInfo
                ?: error("LaMa output '${spec.name}' is not a tensor")
            require(info.type == OnnxJavaType.FLOAT) {
                "LaMa output '${spec.name}' must be float32"
            }
            require(info.shape.contentEquals(spec.shape.toLongArray())) {
                "LaMa output '${spec.name}' has an unexpected shape"
            }
        }
    }

    private fun modelFile(context: Context, fileName: String): File =
        File(File(context.applicationContext.filesDir, "models"), fileName)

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
