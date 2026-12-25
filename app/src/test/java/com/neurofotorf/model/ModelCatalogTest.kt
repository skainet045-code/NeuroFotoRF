package com.neurofotorf.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelCatalogTest {
    @Test
    fun activeRealEsrganHasPinnedHttpsArtifactAndSha256() {
        val model = ModelCatalog.find("realesrgan-x4plus")

        requireNotNull(model)
        assertEquals(ModelCatalog.FILE_NAME, model.fileName)
        assertEquals("107475e49b7d46412cc966481efccc3500955801", model.revision)
        assertEquals(ModelCatalog.SHA256, model.sha256)
        assertEquals(64, model.sha256.length)
        assertEquals(2, model.downloadUrls.size)
        assertTrue(model.downloadUrls.all { it.startsWith("https://") })
        assertTrue(model.downloadUrls.any { it.startsWith("https://models.skillsafe.ai/") })
        assertEquals("BSD-3-Clause", model.licenseSpdx)
    }

    @Test
    fun realEsrganContractUsesRgbFloat32NchwAndScaleFour() {
        val model = ModelCatalog.REAL_ESRGAN_X4PLUS
        val input = model.inputTensors.single()
        val output = model.outputTensors.single()

        assertEquals("input", input.name)
        assertEquals("FLOAT32", input.elementType)
        assertEquals(listOf(1L, 3L, -1L, -1L), input.shape)
        assertEquals("NCHW", input.layout)
        assertEquals("RGB", input.colorOrder)
        assertEquals(0f, input.minimumValue)
        assertEquals(1f, input.maximumValue)

        assertEquals("output", output.name)
        assertEquals("FLOAT32", output.elementType)
        assertEquals(listOf(1L, 3L, -1L, -1L), output.shape)
        assertEquals("NCHW", output.layout)
        assertEquals(4, ModelCatalog.SCALE_FACTOR)
    }

    @Test
    fun ddColorTinyHasPinnedArtifactAndLabTensorContract() {
        val model = ModelCatalog.DDCOLOR_TINY
        assertEquals("ddcolor-tiny", model.id)
        assertEquals("c4c98361d19eda29908cc960be39e8eeb44fc530", model.revision)
        assertEquals("2653da00dc15e54a45e5200b61dbf82ee9ceaf56b02bb9b9657569ac775e82e6", model.sha256)
        assertEquals(ModelTask.COLORIZATION, model.task)
        assertEquals("Apache-2.0", model.licenseSpdx)
        assertTrue(model.downloadUrls.single().startsWith("https://"))
        assertEquals(listOf(1L, 3L, 512L, 512L), model.inputTensors.single().shape)
        assertEquals(listOf(1L, 2L, 512L, 512L), model.outputTensors.single().shape)
        assertEquals("LAB_AB", model.outputTensors.single().colorOrder)
        assertTrue(model.maxBytes < 200L * 1024L * 1024L)
    }

    @Test
    fun catalogContainsOnlyReviewedModelDefinitions() {
        assertEquals(listOf(ModelCatalog.REAL_ESRGAN_X4PLUS, ModelCatalog.LAMA_INPAINTING, ModelCatalog.DDCOLOR_TINY), ModelCatalog.models)
    }

    @Test
    fun lamaHasPinnedApacheArtifactAndFixedTensorContract() {
        val model = ModelCatalog.LAMA_INPAINTING
        assertEquals("lama-inpainting", model.id)
        assertEquals("d979e5c755d09d8b146fc977c78ec3ea9cdc72ed", model.revision)
        assertEquals("1faef5301d78db7dda502fe59966957ec4b79dd64e16f03ed96913c7a4eb68d6", model.sha256)
        assertEquals(208_044_816L, model.expectedSizeBytes)
        assertEquals(ModelTask.INPAINTING, model.task)
        assertEquals("Apache-2.0", model.licenseSpdx)
        assertEquals(listOf("image", "mask"), model.inputTensors.map { it.name })
        assertEquals(listOf(1L, 3L, 512L, 512L), model.inputTensors[0].shape)
        assertEquals(listOf(1L, 1L, 512L, 512L), model.inputTensors[1].shape)
        assertEquals(listOf(1L, 3L, 512L, 512L), model.outputTensors.single().shape)
        assertEquals(0f, model.outputTensors.single().minimumValue)
        assertEquals(255f, model.outputTensors.single().maximumValue)
    }
}
