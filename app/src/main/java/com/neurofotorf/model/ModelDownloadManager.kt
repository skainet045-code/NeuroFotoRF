package com.neurofotorf.model

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File
import java.io.FileOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Properties

/** Atomically installs a verified download while retaining the previous model on failure. */
internal fun installDownloadedModel(temporary: File, target: File, backup: File) {
    var previousModelMoved = false
    try {
        if (backup.exists()) check(backup.delete()) { "Could not remove a stale model backup" }
        if (target.exists()) {
            check(target.renameTo(backup)) { "Could not preserve the previous model file" }
            previousModelMoved = true
        }
        check(temporary.renameTo(target)) { "Could not finalize model file" }
        if (previousModelMoved) {
            backup.delete()
            previousModelMoved = false
        }
    } catch (error: Throwable) {
        if (previousModelMoved && !target.exists()) backup.renameTo(target)
        throw error
    }
}

internal fun resolveHttpsRedirect(baseUrl: URL, location: String): URL {
    require(location.isNotBlank()) { "Redirect response did not include a Location header" }
    return URL(baseUrl, location).also { nextUrl ->
        require(nextUrl.protocol.equals("https", ignoreCase = true)) {
            "Model download redirects must remain on HTTPS"
        }
    }
}

private val CONTENT_RANGE_PATTERN =
    Regex("^bytes\\s+(\\d+)-(\\d+)/(\\d+|\\*)$", RegexOption.IGNORE_CASE)

data class ContentRange(
    val start: Long,
    val endInclusive: Long,
    val totalBytes: Long?
) {
    /** Inclusive byte-range length, checked before adding one. */
    val lengthBytes: Long
        get() {
            require(start >= 0L && endInclusive >= start) { "Invalid Content-Range bounds" }
            val difference = endInclusive - start
            require(difference < Long.MAX_VALUE) { "Content-Range length exceeds the supported Long range" }
            return difference + 1L
        }
}

/** Adds a response length to an offset without allowing signed Long overflow or limit bypass. */
internal fun calculateBoundedByteTotal(
    offset: Long,
    responseLength: Long,
    maxBytes: Long
): Long {
    require(offset >= 0L && responseLength >= 0L && maxBytes > 0L) {
        "Byte offsets and limits must be non-negative, with a positive maximum"
    }
    require(offset <= maxBytes && responseLength <= maxBytes - offset) {
        "Model file exceeds the download size limit"
    }
    return offset + responseLength
}

enum class DownloadResponseMode {
    APPEND,
    RESTART
}

data class ModelDownloadProgress(
    val modelId: String,
    val downloadedBytes: Long,
    val totalBytes: Long?
) {
    val fraction: Float?
        get() = totalBytes?.takeIf { it > 0L }
            ?.let { (downloadedBytes.toFloat() / it.toFloat()).coerceIn(0f, 1f) }
}

/** Parses the single byte-range form accepted by this downloader. */
internal fun parseContentRange(header: String?): ContentRange {
    require(!header.isNullOrBlank()) { "Missing Content-Range response header" }
    val match = CONTENT_RANGE_PATTERN.matchEntire(header.trim())
        ?: throw IllegalArgumentException("Malformed Content-Range header")
    val start = match.groupValues[1].toLong()
    val end = match.groupValues[2].toLong()
    val total = match.groupValues[3].takeUnless { it == "*" }?.toLong()
    require(start >= 0L && end >= start) { "Invalid Content-Range bounds" }
    require(total == null || (total > 0L && end < total)) {
        "Invalid Content-Range total"
    }
    return ContentRange(start, end, total).also {
        // Validate the inclusive length now, not later when Content-Length is compared.
        it.lengthBytes
    }
}

/**
 * A 206 response is appendable only when it starts at the exact requested byte.
 * A 200 response means the server ignored Range and must replace the partial file.
 */
internal fun resolveDownloadResponseMode(
    statusCode: Int,
    requestedOffset: Long,
    contentRangeHeader: String?
): DownloadResponseMode {
    require(requestedOffset >= 0L) { "Requested byte offset cannot be negative" }
    return when (statusCode) {
        HttpURLConnection.HTTP_OK -> DownloadResponseMode.RESTART
        HttpURLConnection.HTTP_PARTIAL -> {
            val range = parseContentRange(contentRangeHeader)
            require(range.start == requestedOffset) {
                "Server resumed at ${range.start}, expected $requestedOffset"
            }
            DownloadResponseMode.APPEND
        }
        else -> throw IllegalArgumentException(
            "Unexpected HTTP status for model download: $statusCode"
        )
    }
}

/**
 * Downloads pinned models into app-private storage. Partial files are isolated
 * per mirror and are installed only after a complete SHA-256 verification.
 */
class ModelDownloadManager private constructor(
    private val modelsDirectory: File,
    private val connectionFactory: (URL) -> HttpURLConnection,
    private val maxBytes: Long
) {
    constructor(context: Context, maxBytes: Long = DEFAULT_MAX_BYTES) : this(
        File(context.applicationContext.filesDir, "models"),
        { url -> url.openConnection() as HttpURLConnection },
        maxBytes
    )

    init {
        require(maxBytes > 0L) { "Download size limit must be positive" }
    }

    fun download(model: ModelDefinition): Flow<ModelDownloadProgress> = flow {
        require(model.downloadUrls.isNotEmpty())
        val directory = modelsDirectory.apply {
            check(isDirectory || mkdirs()) { "Cannot create private model directory" }
        }
        val target = File(directory, model.fileName)
        val limit = minOf(maxBytes, model.maxBytes)

        if (target.isFile && target.length() > 0L &&
            target.sha256().equals(model.sha256, ignoreCase = true)
        ) {
            emit(ModelDownloadProgress(model.id, target.length(), target.length()))
            return@flow
        }

        var lastError: Exception? = null
        var lastRetryableError: IOException? = null
        for (mirror in model.downloadUrls) {
            try {
                downloadFromMirror(model, mirror, directory, target, limit) { emit(it) }
                // A model was installed and verified. Stale partials from unused
                // mirrors are now safe to remove.
                model.downloadUrls.filterNot { it == mirror }.forEach { unused ->
                    val unusedPart = partialFile(directory, model, unused)
                    unusedPart.delete()
                    resumeFile(unusedPart).delete()
                }
                return@flow
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: IOException) {
                lastError = error
                lastRetryableError = error
            } catch (error: Exception) {
                lastError = error
            }
        }
        throw lastRetryableError ?: lastError ?: IOException("No model mirror could be used")
    }.flowOn(Dispatchers.IO)

    private suspend fun downloadFromMirror(
        model: ModelDefinition,
        mirror: String,
        directory: File,
        target: File,
        sizeLimit: Long,
        report: suspend (ModelDownloadProgress) -> Unit
    ) {
        val part = partialFile(directory, model, mirror)
        val resume = resumeFile(part)
        val properties = loadResumeMetadata(resume, model, mirror, part)
        var offset = if (part.isFile) part.length() else 0L
        if (offset > sizeLimit) {
            part.delete()
            resume.delete()
            properties.clear()
            offset = 0L
        }

        val previousValidator = properties.getProperty(KEY_VALIDATOR)?.takeIf { it.isNotBlank() }
        val connection = openHttpsConnection(URL(mirror), offset, previousValidator)
        try {
            val status = connection.responseCode
            if (status == 416 && offset > 0L) {
                part.delete()
                resume.delete()
                throw IOException("The saved partial range is no longer available; restarting download")
            }
            if (status == 408 || status == 425 || status == 429 || status in 500..599) {
                throw IOException("Temporary model server error: HTTP $status")
            }
            require(status == HttpURLConnection.HTTP_OK ||
                status == HttpURLConnection.HTTP_PARTIAL) {
                "Model server returned HTTP $status"
            }

            val mode = try {
                resolveDownloadResponseMode(
                    statusCode = status,
                    requestedOffset = offset,
                    contentRangeHeader = connection.getHeaderField("Content-Range")
                )
            } catch (error: IllegalArgumentException) {
                if (status == HttpURLConnection.HTTP_PARTIAL) {
                    check(part.delete() || !part.exists()) { "Could not discard an invalid partial model file" }
                    resume.delete()
                    throw IOException("Model server returned an invalid byte range; retrying from zero", error)
                }
                throw error
            }
            if (mode == DownloadResponseMode.RESTART) {
                // The server ignored Range or If-Range. Never append a full body
                // to the old prefix.
                part.delete()
                offset = 0L
                properties.clear()
            } else if (offset > 0L && previousValidator != null) {
                val returnedValidator = connection.getHeaderField("ETag")
                    ?: connection.getHeaderField("Last-Modified")
                if (returnedValidator != null && returnedValidator != previousValidator) {
                    check(part.delete() || !part.exists()) { "Could not discard a partial model from an old revision" }
                    resume.delete()
                    throw IOException("Model mirror changed; restarting the download from zero")
                }
            }

            val contentRange = if (status == HttpURLConnection.HTTP_PARTIAL) {
                parseContentRange(connection.getHeaderField("Content-Range"))
            } else {
                null
            }
            val remainingBytes = connection.contentLengthLong
            val responseTotalBytes = if (remainingBytes >= 0L) {
                // Check the bound before addition; offset + Content-Length can overflow Long.
                calculateBoundedByteTotal(offset, remainingBytes, sizeLimit)
            } else {
                null
            }
            if (contentRange != null && remainingBytes >= 0L) {
                require(remainingBytes == contentRange.lengthBytes) {
                    "Content-Length does not match the declared Content-Range"
                }
            }
            val totalBytes = contentRange?.totalBytes
                ?: model.expectedSizeBytes
                ?: responseTotalBytes

            if (totalBytes != null) {
                require(totalBytes in 1L..sizeLimit) { "Model file exceeds the download size limit" }
                require(model.expectedSizeBytes == null || totalBytes == model.expectedSizeBytes) {
                    "Model mirror returned an unexpected file size"
                }
            }

            val currentValidator = connection.getHeaderField("ETag")
                ?: connection.getHeaderField("Last-Modified")
            val validator = currentValidator ?: if (mode == DownloadResponseMode.APPEND) {
                previousValidator.orEmpty()
            } else {
                ""
            }
            properties.setProperty(KEY_MODEL_ID, model.id)
            properties.setProperty(KEY_SHA256, model.sha256.lowercase())
            properties.setProperty(KEY_SOURCE_URL, mirror)
            properties.setProperty(KEY_VALIDATOR, validator)
            resume.parentFile?.mkdirs()
            resume.outputStream().buffered().use { properties.store(it, "NeuroFoto model resume metadata") }

            report(ModelDownloadProgress(model.id, offset, totalBytes))
            var copiedThisRequest = 0L
            var lastSyncedAt = offset

            connection.inputStream.use { input ->
                FileOutputStream(part, mode == DownloadResponseMode.APPEND && offset > 0L).use { output ->
                    try {
                        val buffer = ByteArray(BUFFER_SIZE)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            copiedThisRequest = calculateBoundedByteTotal(
                                copiedThisRequest,
                                count.toLong(),
                                sizeLimit
                            )
                            val downloaded = calculateBoundedByteTotal(
                                offset,
                                copiedThisRequest,
                                sizeLimit
                            )
                            if (totalBytes != null) {
                                require(downloaded <= totalBytes) {
                                    "Model server sent more bytes than declared"
                                }
                            }
                            output.write(buffer, 0, count)
                            if (downloaded - lastSyncedAt >= SYNC_INTERVAL_BYTES) {
                                output.flush()
                                output.fd.sync()
                                lastSyncedAt = downloaded
                            }
                            report(ModelDownloadProgress(model.id, downloaded, totalBytes))
                        }
                    } finally {
                        // Persist bytes received since the last periodic sync even
                        // when WorkManager cancels the coroutine.
                        output.flush()
                        output.fd.sync()
                    }
                }
            }

            if (remainingBytes >= 0L) {
                if (copiedThisRequest != remainingBytes) {
                    throw EOFException("Model download ended before the declared Content-Length")
                }
            }
            if (totalBytes != null) {
                if (part.length() != totalBytes) {
                    throw EOFException("Model download is incomplete relative to Content-Range")
                }
            }
            require(part.isFile && part.length() > 0L) { "Downloaded model file is empty" }

            val actualSha256 = part.sha256()
            if (!actualSha256.equals(model.sha256, ignoreCase = true)) {
                part.delete()
                resume.delete()
                throw IllegalStateException("Model SHA-256 checksum mismatch")
            }

            val backup = File(directory, "${model.fileName}.previous")
            installDownloadedModel(part, target, backup)
            resume.delete()
            report(ModelDownloadProgress(model.id, target.length(), target.length()))
        } finally {
            connection.disconnect()
        }
    }

    private fun loadResumeMetadata(
        file: File,
        model: ModelDefinition,
        mirror: String,
        part: File
    ): Properties {
        val properties = Properties()
        if (file.isFile) {
            try {
                file.inputStream().buffered().use { properties.load(it) }
            } catch (_: Exception) {
                file.delete()
                part.delete()
                properties.clear()
            }
        }
        val matches = properties.getProperty(KEY_MODEL_ID) == model.id &&
            properties.getProperty(KEY_SHA256)?.equals(model.sha256, ignoreCase = true) == true &&
            properties.getProperty(KEY_SOURCE_URL) == mirror
        if (!matches) {
            file.delete()
            part.delete()
            properties.clear()
        }
        return properties
    }

    private fun openHttpsConnection(
        initialUrl: URL,
        offset: Long,
        validator: String?
    ): HttpURLConnection {
        var currentUrl = initialUrl
        repeat(MAX_REDIRECTS + 1) { redirectCount ->
            require(currentUrl.protocol.equals("https", ignoreCase = true)) {
                "Model downloads and redirects must remain on HTTPS"
            }
            val current = connectionFactory(currentUrl).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                useCaches = false
                instanceFollowRedirects = false
                setRequestProperty("Accept-Encoding", "identity")
                if (offset > 0L) {
                    setRequestProperty("Range", "bytes=$offset-")
                    if (!validator.isNullOrBlank()) setRequestProperty("If-Range", validator)
                }
            }
            val status = try {
                current.responseCode
            } catch (error: Throwable) {
                current.disconnect()
                throw error
            }
            if (status in REDIRECT_CODES) {
                val location = current.getHeaderField("Location")
                current.disconnect()
                require(redirectCount < MAX_REDIRECTS) { "Too many model download redirects" }
                currentUrl = resolveHttpsRedirect(currentUrl, location.orEmpty())
            } else {
                return current
            }
        }
        throw IOException("Too many model download redirects")
    }

    private fun partialFile(directory: File, model: ModelDefinition, mirror: String): File {
        val sourceHash = mirror.toByteArray(Charsets.UTF_8).sha256().take(12)
        return File(directory, "${model.fileName}.$sourceHash.part")
    }

    private fun resumeFile(part: File): File =
        File(part.parentFile, part.name.removeSuffix(".part") + ".resume")

    private suspend fun File.sha256(): String {
        val digest = MessageDigest.getInstance("SHA-256")
        inputStream().buffered().use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                currentCoroutineContext().ensureActive()
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().toHex()
    }

    private fun ByteArray.sha256(): String =
        MessageDigest.getInstance("SHA-256").digest(this).toHex()

    private fun ByteArray.toHex(): String =
        joinToString("") { "%02x".format(it) }

    internal companion object {
        private const val DEFAULT_MAX_BYTES = 256L * 1024L * 1024L

        internal fun forTesting(
            modelsDirectory: File,
            connectionFactory: (URL) -> HttpURLConnection,
            maxBytes: Long = DEFAULT_MAX_BYTES
        ): ModelDownloadManager = ModelDownloadManager(
            modelsDirectory,
            connectionFactory,
            maxBytes
        )
        const val BUFFER_SIZE = 64 * 1024
        const val SYNC_INTERVAL_BYTES = 1024L * 1024L
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 30_000
        const val MAX_REDIRECTS = 5
        const val KEY_MODEL_ID = "model_id"
        const val KEY_SHA256 = "sha256"
        const val KEY_SOURCE_URL = "source_url"
        const val KEY_VALIDATOR = "validator"
        val REDIRECT_CODES = setOf(
            HttpURLConnection.HTTP_MOVED_PERM,
            HttpURLConnection.HTTP_MOVED_TEMP,
            HttpURLConnection.HTTP_SEE_OTHER,
            307,
            308
        )
    }
}
