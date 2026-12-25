package com.neurofotorf.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelManifestParserTest {
    @Test
    fun parsesActiveModelAndPreservesMirrorPriority() {
        val manifest = ModelManifestParser.parse(manifestJson(validModelRecord))
        val active = manifest.models.single()

        assertEquals(1, manifest.schemaVersion)
        assertEquals("2026.12.25", manifest.catalogVersion)
        assertTrue(active.downloadable)
        assertEquals("Yandex Object Storage", active.mirrors.primary?.provider)
        assertEquals(null, active.mirrors.primary?.url)
        assertTrue(active.mirrors.primary?.requiresConfiguration == true)
        assertEquals(
            listOf("https://cdn.example.test/model.onnx", "https://mirror.example.test/model.onnx"),
            active.usableDownloadUrls()
        )
        assertEquals(active.usableDownloadUrls(), active.toDownloadDefinition().downloadUrls)
    }

    @Test
    fun parsesCandidateButDoesNotMakeItDownloadable() {
        val candidate = validModelRecord
            .replace("\"downloadable\": true", "\"downloadable\": false")
            .replace("\"status\": \"ACTIVE\"", "\"status\": \"CANDIDATE\"")
            .replace("\"activationBlocker\": null", "\"activationBlocker\": \"Awaiting approval\"")
        val entry = ModelManifestParser.parse(manifestJson(candidate)).models.single()

        assertFalse(entry.downloadable)
        assertThrows(IllegalArgumentException::class.java) {
            entry.toDownloadDefinition()
        }
    }

    @Test
    fun rejectsUnsupportedSchemaVersion() {
        assertThrows(IllegalArgumentException::class.java) {
            ModelManifestParser.parse(manifestJson(validModelRecord, schemaVersion = 99))
        }
    }

    @Test
    fun rejectsDuplicateModelIds() {
        assertThrows(IllegalArgumentException::class.java) {
            ModelManifestParser.parse(manifestJson(validModelRecord, validModelRecord))
        }
    }

    @Test
    fun rejectsInvalidSha256ForDownloadableModel() {
        val invalid = validModelRecord.replace(
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            "not-a-checksum"
        )

        assertThrows(IllegalArgumentException::class.java) {
            ModelManifestParser.parse(manifestJson(invalid))
        }
    }

    @Test
    fun rejectsHttpMirror() {
        val invalid = validModelRecord.replace(
            "https://cdn.example.test/model.onnx",
            "http://cdn.example.test/model.onnx"
        )

        assertThrows(IllegalArgumentException::class.java) {
            ModelManifestParser.parse(manifestJson(invalid))
        }
    }

    @Test
    fun rejectsInvalidTensorShape() {
        val invalid = validModelRecord.replace(
            "\"shape\": [1,3,-1,-1]",
            "\"shape\": [1,3,0,-1]"
        )

        assertThrows(IllegalArgumentException::class.java) {
            ModelManifestParser.parse(manifestJson(invalid))
        }
    }

    @Test
    fun rejectsLenientNonJsonSyntax() {
        val invalid = manifestJson(validModelRecord).replace("\"schemaVersion\"", "'schemaVersion'")

        assertThrows(Exception::class.java) {
            ModelManifestParser.parse(invalid)
        }
    }

    private fun manifestJson(vararg records: String, schemaVersion: Int = 1): String =
        """{"schemaVersion":$schemaVersion,"catalogVersion":"2026.12.25","models":[${records.joinToString(",") }]}"""

    private val validModelRecord = """
        {
          "id": "demo-model",
          "displayName": "Demo model",
          "modelVersion": "1.0.0",
          "revision": "r1",
          "fileName": "demo-model.onnx",
          "task": "SUPER_RESOLUTION",
          "status": "ACTIVE",
          "downloadable": true,
          "sizeLabel": "1 MB",
          "expectedSizeBytes": null,
          "maxBytes": 10485760,
          "sha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
          "mirrors": {
            "primary": {
              "provider": "Yandex Object Storage",
              "url": null,
              "requiresConfiguration": true
            },
            "fallbacks": [
              {"provider": "CDN", "url": "https://cdn.example.test/model.onnx", "requiresConfiguration": false},
              {"provider": "Mirror", "url": "https://mirror.example.test/model.onnx", "requiresConfiguration": false}
            ]
          },
          "license": {"spdx": "BSD-3-Clause", "url": "https://example.test/license"},
          "provenanceUrl": "https://example.test/model",
          "tensors": {
            "inputs": [
              {"name": "input", "elementType": "FLOAT32", "shape": [1,3,-1,-1], "layout": "NCHW", "colorOrder": "RGB", "minimumValue": 0.0, "maximumValue": 1.0}
            ],
            "outputs": [
              {"name": "output", "elementType": "FLOAT32", "shape": [1,3,-1,-1], "layout": "NCHW", "colorOrder": "RGB", "minimumValue": 0.0, "maximumValue": 1.0}
            ]
          },
          "activationBlocker": null
        }
    """.trimIndent()
}
