package com.neurofotorf.model

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo

/** Resolves the single input and RGB image output from the actual ONNX graph metadata. */
object FaceRestorationOrtSessionValidator {
    fun validate(session: OrtSession, preferredOutputName: String? = null): FaceRestorationIoNames {
        val inputs = session.inputInfo.map { (name, nodeInfo) ->
            val tensor = nodeInfo.info as? TensorInfo
                ?: throw IllegalArgumentException("Face-model input '$name' is not a tensor")
            FaceRestorationTensorMetadata(name, tensor.type.toContractType(), tensor.shape.toList())
        }
        val outputs = session.outputInfo.map { (name, nodeInfo) ->
            val tensor = nodeInfo.info as? TensorInfo
                ?: throw IllegalArgumentException("Face-model output '$name' is not a tensor")
            FaceRestorationTensorMetadata(name, tensor.type.toContractType(), tensor.shape.toList())
        }
        return FaceRestorationModelContract.validate(
            FaceRestorationModelMetadata(inputs, outputs), preferredOutputName
        )
    }

    private fun OnnxJavaType.toContractType() =
        if (this == OnnxJavaType.FLOAT) FaceRestorationTensorMetadata.ElementType.FLOAT32
        else FaceRestorationTensorMetadata.ElementType.OTHER
}
