package com.neurofotorf.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FaceRestorationModelContractTest {
    private fun tensor(name: String, shape: List<Long> = listOf(1,3,512,512),
        type: FaceRestorationTensorMetadata.ElementType = FaceRestorationTensorMetadata.ElementType.FLOAT32) =
        FaceRestorationTensorMetadata(name, type, shape)

    @Test fun acceptsConventionalInputOutputNames() {
        val io = FaceRestorationModelContract.validate(
            FaceRestorationModelMetadata(listOf(tensor("input")), listOf(tensor("output")))
        )
        assertEquals("input", io.input)
        assertEquals("output", io.output)
    }

    @Test fun acceptsArbitraryNamesAndAuxiliaryOutputs() {
        val io = FaceRestorationModelContract.validate(
            FaceRestorationModelMetadata(
                listOf(tensor("images")),
                listOf(tensor("features", listOf(1,64,64,64)), tensor("restored_face"))
            )
        )
        assertEquals("images", io.input)
        assertEquals("restored_face", io.output)
    }

    @Test fun explicitOutputSelectionResolvesAmbiguousGraph() {
        val metadata = FaceRestorationModelMetadata(
            listOf(tensor("x")), listOf(tensor("restored"), tensor("coarse"))
        )
        assertEquals("coarse", FaceRestorationModelContract.validate(metadata, "coarse").output)
    }

    @Test fun explicitOutputMustMatchActualImageTensor() {
        val metadata = FaceRestorationModelMetadata(
            listOf(tensor("x")),
            listOf(tensor("restored"), tensor("features", listOf(1,64,64,64)))
        )
        assertThrows(IllegalArgumentException::class.java) {
            FaceRestorationModelContract.validate(metadata, "features")
        }
        assertThrows(IllegalArgumentException::class.java) {
            FaceRestorationModelContract.validate(metadata, "missing")
        }
    }

    @Test fun acceptsDynamicBatch() {
        FaceRestorationModelContract.validate(
            FaceRestorationModelMetadata(
                listOf(tensor("x", listOf(-1,3,512,512))),
                listOf(tensor("y", listOf(-1,3,512,512)))
            )
        )
    }

    @Test fun rejectsMultipleInputs() {
        assertThrows(IllegalArgumentException::class.java) {
            FaceRestorationModelContract.validate(
                FaceRestorationModelMetadata(listOf(tensor("a"), tensor("b")), listOf(tensor("y")))
            )
        }
    }

    @Test fun rejectsNoCompatibleImageOutput() {
        assertThrows(IllegalArgumentException::class.java) {
            FaceRestorationModelContract.validate(
                FaceRestorationModelMetadata(listOf(tensor("x")), listOf(tensor("features", listOf(1,64,64,64))))
            )
        }
    }

    @Test fun rejectsAmbiguousImageOutputsWithoutConfiguration() {
        assertThrows(IllegalArgumentException::class.java) {
            FaceRestorationModelContract.validate(
                FaceRestorationModelMetadata(listOf(tensor("x")), listOf(tensor("y1"), tensor("y2")))
            )
        }
    }

    @Test fun rejectsNonFloatImageOutputAndWrongInputShape() {
        assertThrows(IllegalArgumentException::class.java) {
            FaceRestorationModelContract.validate(
                FaceRestorationModelMetadata(listOf(tensor("x")), listOf(tensor("y", type = FaceRestorationTensorMetadata.ElementType.FLOAT16)))
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            FaceRestorationModelContract.validate(
                FaceRestorationModelMetadata(listOf(tensor("x", listOf(1,3,256,256))), listOf(tensor("y")))
            )
        }
    }
}
