package com.neurofotorf.model

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Properties
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ModelDownloadManagerIntegrationTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun downloadsFullHttpsResponseVerifiesShaAndInstallsModel() = runBlocking {
        val directory = temporaryFolder.newFolder("full-download")
        val bytes = "valid-onnx-payload".toByteArray()
        val model = model(bytes)
        val connection = FakeHttpsConnection(
            url = URL(MIRROR),
            status = HttpURLConnection.HTTP_OK,
            body = bytes,
            headers = mapOf(
                "Content-Length" to bytes.size.toString(),
                "ETag" to "\"revision-1\""
            )
        )

        val progress = ModelDownloadManager.forTesting(directory, connectionFactory = { connection })
            .download(model)
            .toList()
        val installed = File(directory, model.fileName)

        assertTrue(installed.isFile)
        assertArrayEquals(bytes, installed.readBytes())
        assertEquals(bytes.size.toLong(), progress.last().downloadedBytes)
        assertEquals(1f, progress.last().fraction)
    }

    @Test
    fun failsOverToPinnedSecondaryMirrorAfterTemporaryPrimaryFailure() = runBlocking {
        val directory = temporaryFolder.newFolder("mirror-failover")
        val bytes = "same-model-bytes-from-secondary-mirror".toByteArray()
        val model = model(bytes).copy(downloadUrls = listOf(MIRROR, SECONDARY_MIRROR))
        val primary = FakeHttpsConnection(
            url = URL(MIRROR),
            status = 503,
            body = byteArrayOf(),
            headers = emptyMap()
        )
        val secondary = FakeHttpsConnection(
            url = URL(SECONDARY_MIRROR),
            status = HttpURLConnection.HTTP_OK,
            body = bytes,
            headers = mapOf("Content-Length" to bytes.size.toString())
        )
        val attemptedHosts = mutableListOf<String>()

        ModelDownloadManager.forTesting(directory, connectionFactory = { url ->
            attemptedHosts += url.host
            when (url.host) {
                URL(MIRROR).host -> primary
                URL(SECONDARY_MIRROR).host -> secondary
                else -> error("Unexpected mirror host: ${url.host}")
            }
        }).download(model).toList()

        assertEquals(listOf(URL(MIRROR).host, URL(SECONDARY_MIRROR).host), attemptedHosts)
        assertArrayEquals(bytes, File(directory, model.fileName).readBytes())
    }

    @Test
    fun keepsRetryableNetworkErrorWhenAnotherMirrorIsUnavailable() = runBlocking {
        val directory = temporaryFolder.newFolder("mirror-retry")
        val bytes = "trusted-model".toByteArray()
        val model = model(bytes).copy(downloadUrls = listOf(MIRROR, SECONDARY_MIRROR))
        val primary = FakeHttpsConnection(
            url = URL(MIRROR),
            status = 503,
            body = byteArrayOf(),
            headers = emptyMap()
        )
        val unavailableSecondary = FakeHttpsConnection(
            url = URL(SECONDARY_MIRROR),
            status = HttpURLConnection.HTTP_NOT_FOUND,
            body = byteArrayOf(),
            headers = emptyMap()
        )

        val error = runCatching {
            ModelDownloadManager.forTesting(directory, connectionFactory = { url ->
                if (url.host == URL(MIRROR).host) primary else unavailableSecondary
            }).download(model).toList()
        }.exceptionOrNull()

        assertTrue(error is IOException)
        assertFalse(File(directory, model.fileName).exists())
    }

    @Test
    fun resumesOnlyFromMatchingContentRangeAndSameValidator() = runBlocking {
        val directory = temporaryFolder.newFolder("resume")
        val bytes = "0123456789".toByteArray()
        val model = model(bytes)
        val prefix = bytes.copyOfRange(0, 5)
        createPartial(directory, model, prefix, "\"revision-1\"")
        val connection = FakeHttpsConnection(
            url = URL(MIRROR),
            status = HttpURLConnection.HTTP_PARTIAL,
            body = bytes.copyOfRange(5, bytes.size),
            headers = mapOf(
                "Content-Range" to "bytes 5-9/10",
                "Content-Length" to "5",
                "ETag" to "\"revision-1\""
            )
        )

        ModelDownloadManager.forTesting(directory, connectionFactory = { connection }).download(model).toList()

        assertEquals("bytes=5-", connection.capturedRequestHeaders["Range"])
        assertEquals("\"revision-1\"", connection.capturedRequestHeaders["If-Range"])
        assertArrayEquals(bytes, File(directory, model.fileName).readBytes())
    }

    @Test
    fun restartsFromZeroWhenServerIgnoresRange() = runBlocking {
        val directory = temporaryFolder.newFolder("range-ignored")
        val bytes = "server-returned-the-whole-model".toByteArray()
        val model = model(bytes)
        createPartial(directory, model, "wrong-prefix".toByteArray(), "\"old\"")
        val connection = FakeHttpsConnection(
            url = URL(MIRROR),
            status = HttpURLConnection.HTTP_OK,
            body = bytes,
            headers = mapOf("Content-Length" to bytes.size.toString())
        )

        ModelDownloadManager.forTesting(directory, connectionFactory = { connection }).download(model).toList()

        assertEquals("bytes=12-", connection.capturedRequestHeaders["Range"])
        assertArrayEquals(bytes, File(directory, model.fileName).readBytes())
    }

    @Test
    fun rejectsWrongContentRangeAndDoesNotPublishPartialModel() = runBlocking {
        val directory = temporaryFolder.newFolder("wrong-range")
        val bytes = "0123456789".toByteArray()
        val model = model(bytes)
        val partial = createPartial(directory, model, bytes.copyOfRange(0, 5), "\"revision-1\"")
        val connection = FakeHttpsConnection(
            url = URL(MIRROR),
            status = HttpURLConnection.HTTP_PARTIAL,
            body = bytes.copyOfRange(5, bytes.size),
            headers = mapOf(
                "Content-Range" to "bytes 4-9/10",
                "Content-Length" to "6",
                "ETag" to "\"revision-1\""
            )
        )

        val error = runCatching {
            ModelDownloadManager.forTesting(directory, connectionFactory = { connection }).download(model).toList()
        }.exceptionOrNull()

        assertTrue(error is IOException)
        assertFalse(File(directory, model.fileName).exists())
        assertFalse(partial.exists())
    }

    @Test
    fun rejectsContentLengthThatDoesNotMatchContentRange() = runBlocking {
        val directory = temporaryFolder.newFolder("range-length-mismatch")
        val bytes = "0123456789".toByteArray()
        val model = model(bytes)
        val partial = createPartial(directory, model, bytes.copyOfRange(0, 5), "\"revision-1\"")
        val connection = FakeHttpsConnection(
            url = URL(MIRROR),
            status = HttpURLConnection.HTTP_PARTIAL,
            body = bytes.copyOfRange(5, bytes.size),
            headers = mapOf(
                "Content-Range" to "bytes 5-9/10",
                "Content-Length" to "6",
                "ETag" to "\"revision-1\""
            )
        )

        val error = runCatching {
            ModelDownloadManager.forTesting(
                directory,
                connectionFactory = { connection }
            ).download(model).toList()
        }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
        assertTrue(partial.isFile)
        assertFalse(File(directory, model.fileName).exists())
    }

    @Test
    fun checksumMismatchLeavesPreviouslyInstalledModelUntouched() = runBlocking {
        val directory = temporaryFolder.newFolder("checksum-mismatch")
        val expected = "trusted-model".toByteArray()
        val previous = "previous-installed-file".toByteArray()
        val incorrect = "different-model".toByteArray()
        val model = model(expected)
        val installed = File(directory, model.fileName)
        installed.writeBytes(previous)
        val connection = FakeHttpsConnection(
            url = URL(MIRROR),
            status = HttpURLConnection.HTTP_OK,
            body = incorrect,
            headers = mapOf("Content-Length" to incorrect.size.toString())
        )

        val error = runCatching {
            ModelDownloadManager.forTesting(directory, connectionFactory = { connection }).download(model).toList()
        }.exceptionOrNull()

        assertTrue(error is IllegalStateException)
        assertArrayEquals(previous, installed.readBytes())
    }

    private fun model(bytes: ByteArray): ModelDefinition = ModelDefinition(
        id = "test-model",
        displayName = "Test model",
        fileName = "test-model.onnx",
        revision = "test-revision-1",
        downloadUrls = listOf(MIRROR),
        sha256 = bytes.sha256(),
        maxBytes = 1024L * 1024L,
        task = ModelTask.SUPER_RESOLUTION,
        licenseSpdx = "BSD-3-Clause",
        licenseUrl = "https://example.com/LICENSE",
        provenanceUrl = "https://example.com/model",
        inputTensors = listOf(
            ModelTensorSpec("input", "FLOAT32", listOf(1L, 3L, -1L, -1L), "NCHW", "RGB", 0f, 1f)
        ),
        outputTensors = listOf(
            ModelTensorSpec("output", "FLOAT32", listOf(1L, 3L, -1L, -1L), "NCHW", "RGB", 0f, 1f)
        )
    )

    private fun createPartial(
        directory: File,
        model: ModelDefinition,
        prefix: ByteArray,
        validator: String
    ): File {
        val sourceHash = MIRROR.toByteArray().sha256().take(12)
        val part = File(directory, "${model.fileName}.$sourceHash.part")
        part.writeBytes(prefix)
        val resume = File(directory, "${model.fileName}.$sourceHash.resume")
        Properties().apply {
            setProperty("model_id", model.id)
            setProperty("sha256", model.sha256)
            setProperty("source_url", MIRROR)
            setProperty("validator", validator)
        }.store(resume.outputStream(), "test resume metadata")
        return part
    }

    private fun ByteArray.sha256(): String =
        MessageDigest.getInstance("SHA-256")
            .digest(this)
            .joinToString("") { "%02x".format(it) }

    private class FakeHttpsConnection(
        url: URL,
        private val status: Int,
        private val body: ByteArray,
        private val headers: Map<String, String>
    ) : HttpURLConnection(url) {
        val capturedRequestHeaders = mutableMapOf<String, String>()

        override fun connect() = Unit

        override fun disconnect() = Unit

        override fun usingProxy(): Boolean = false

        override fun getResponseCode(): Int = status

        override fun getContentLengthLong(): Long =
            headers["Content-Length"]?.toLong() ?: -1L

        override fun getHeaderField(name: String?): String? =
            name?.let { requested ->
                headers.entries.firstOrNull { it.key.equals(requested, ignoreCase = true) }?.value
            }

        override fun getInputStream() = ByteArrayInputStream(body)

        override fun setRequestProperty(key: String, value: String) {
            capturedRequestHeaders[key] = value
        }
    }

    private companion object {
        const val MIRROR = "https://models.example.test/test-model.onnx"
        const val SECONDARY_MIRROR = "https://mirror.example.test/test-model.onnx"
    }
}
