package com.neurofotorf.model

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo

/**
 * Bridges real ONNX Runtime metadata into the pure Kotlin face-model contract.
 * Call immediately after creating a candidate session and before inference.
 */
object FaceRestorationOrtSessionValidator {
    fun validate(session: OrtSession) {
        val inputs = session.inputInfo.map { (name, nodeInfo) ->
            val tensor = nodeInfo.info as? TensorInfo
                ?: throw IllegalArgumentException("Face-model input '$name' is not a tensor")
            FaceRestorationTensorMetadata(
                name = name,
                elementType = tensor.type.toContractType(),
                dimensions = tensor.shape.toList()
            )
        }
        val outputs = session.outputInfo.map { (name, nodeInfo) ->
            val tensor = nodeInfo.info as? TensorInfo
                ?: throw IllegalArgumentException("Face-model output '$name' is not a tensor")
            FaceRestorationTensorMetadata(
                name = name,
                elementType = tensor.type.toContractType(),
                dimensions = tensor.shape.toList()
            )
        }
        FaceRestorationModelContract.validate(
            FaceRestorationModelMetadata(inputs = inputs, outputs = outputs)
        )
    }

    private fun OnnxJavaType.toContractType(): FaceRestorationTensorMetadata.ElementType =
        when (this) {
            OnnxJavaType.FLOAT -> FaceRestorationTensorMetadata.ElementType.FLOAT32
            else -> FaceRestorationTensorMetadata.ElementType.OTHER
        }
}
