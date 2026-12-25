package com.neurofotorf.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelManifestParserTest {
    @Test
    fun parsesActiveModelAndPreservesMirrorPriority() {
        val manifest = ModelManifestParser.parse(validManifest())

        assertEquals(1, manifest.schemaVersion)
        assertEquals("2026.12.25", manifest.catalogVersion)
        val active = manifest.models.single()
        assertTrue(active.downloadable)
        assertEquals("Yandex Object Storage", active.mirrors.primary?.provider)
        assertEquals(null, active.mirrors.primary?.url)
        assertTrue(active.mirrors.primary?.requiresConfiguration == true)
        assertEquals(
            listOf("https://cdn.example.test/model.onnx", "https://mirror.example.test/model.onnx"),
            active.usableDownloadUrls()
        )
        val definition = active.toDownloadDefinition()
        assertEquals(listOf(
            "https://cdn.example.test/model.onnx",
            "https://mirror.example.test/model.onnx"
        ), definition.downloadUrls)
    }

    @Test
    fun parsesCandidateButDoesNotMakeItDownloadable() {
        val json = validManifest().replace(
            "\"downloadable\":true",
            "\"downloadable\":false"
        ).replace(
            "\"status\":\"ACTIVE\"",
            "\"status\":\"CANDIDATE\""
        )
        val entry = ModelManifestParser.parse(json).models.single()

        assertFalse(entry.downloadable)
        assertThrows(IllegalArgumentException::class.java) {
            entry.toDownloadDefinition()
        }
    }

    @Test
    fun rejectsUnsupportedSchemaVersion() {
        val json = validManifest().replace("\"schemaVersion\":1", "\"schemaVersion\":99")

        assertThrows(IllegalArgumentException::class.java) {
            ModelManifestParser.parse(json)
        }
    }

    @Test
    fun rejectsDuplicateModelIds() {
        val json = validManifest().replace(
            "\"models\":[{",
            "\"models\":[{"
        ).replace(
            "\"models\":[{",
            "\"models\":[{"
        )
        val duplicate = json.replace(
            "\"models\":[",
            "\"models\":["
        ).replace(
            "\"revision\":\"r1\"",
            "\"revision\":\"r1\",\"_duplicateMarker\":true"
        )
        val withSecondRecord = duplicate.replace(
            "\"models\":[{",
            "\"models\":[{"
        ).replace(
            "}]}", "},{\"id\":\"demo-model\",\"displayName\":\"duplicate\",\"modelVersion\":\"1\",\"revision\":\"r2\",\"fileName\":\"duplicate.onnx\",\"task\":\"SUPER_RESOLUTION\",\"status\":\"CANDIDATE\",\"downloadable\":false,\"sizeLabel\":\"unknown\",\"expectedSizeBytes\":null,\"maxBytes\":1000,\"sha256\":null,\"mirrors\":{\"primary\":null,\"fallbacks\":[]},\"license\":{\"spdx\":\"unknown\",\"url\":\"https://example.test/license\"},\"provenanceUrl\":\"https://example.test/model\",\"tensors\":null,\"activationBlocker\":\"not reviewed\"}]}"
        )

        assertThrows(IllegalArgumentException::class.java) {
            ModelManifestParser.parse(withSecondRecord)
        }
    }

    @Test
    fun rejectsInvalidSha256ForDownloadableModel() {
        val json = validManifest().replace(
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            "not-a-checksum"
        )

        assertThrows(IllegalArgumentException::class.java) {
            ModelManifestParser.parse(json)
        }
    }

    @Test
    fun rejectsHttpMirror() {
        val json = validManifest().replace(
            "https://cdn.example.test/model.onnx",
            "http://cdn.example.test/model.onnx"
        )

        assertThrows(IllegalArgumentException::class.java) {
            ModelManifestParser.parse(json)
        }
    }

    @Test
    fun rejectsInvalidTensorShape() {
        val json = validManifest().replace(
            "\"shape\":[1,3,-1,-1]",
            "\"shape\":[1,3,0,-1]"
        )

        assertThrows(IllegalArgumentException::class.java) {
            ModelManifestParser.parse(json)
        }
    }

    @Test
    fun rejectsLenientNonJsonSyntax() {
        val json = validManifest().replace("\"schemaVersion\"", "'schemaVersion'")

        assertThrows(Exception::class.java) {
            ModelManifestParser.parse(json)
        }
    }

    private fun validManifest(): String = """
        {
          "schemaVersion": 1,
          "catalogVersion": "2026.12.25",
          "models": [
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
          ]
        }
    """.trimIndent()
}
