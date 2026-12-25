package com.neurofotorf.image

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File

object PhotoDecoder {
    /**
     * Copies the selected content URI to a temporary cache file first. Some gallery/cloud
     * providers expose streams that cannot be reliably reopened; decoding a single cached
     * copy makes bounds, EXIF and bitmap reads consistent without holding the whole photo
     * in memory. The temporary file is always removed.
     */
    fun decode(
        resolver: ContentResolver,
        uri: Uri,
        cacheDir: File,
        maxDimension: Int = 4096,
        maxSourceBytes: Long = DEFAULT_MAX_SOURCE_BYTES
    ): Bitmap? {
        require(maxDimension > 0) { "maxDimension must be positive" }
        require(maxSourceBytes > 0L) { "maxSourceBytes must be positive" }
        if (!cacheDir.exists() && !cacheDir.mkdirs()) {
            throw IllegalStateException("Не удалось создать временную папку")
        }

        val tempFile = File.createTempFile("neurofoto-photo-", ".img", cacheDir)
        try {
            val copied = resolver.openInputStream(uri)?.use { input ->
                tempFile.outputStream().buffered().use { output ->
                    val buffer = ByteArray(DEFAULT_COPY_BUFFER_BYTES)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= maxSourceBytes) {
                            "Файл фотографии превышает допустимый размер"
                        }
                        output.write(buffer, 0, count)
                    }
                    total
                }
            } ?: return null
            if (copied <= 0L || !tempFile.isFile || tempFile.length() <= 0L) return null

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tempFile.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            while (maxOf(bounds.outWidth / sample, bounds.outHeight / sample) > maxDimension) {
                sample *= 2
            }

            val orientation = runCatching {
                ExifInterface(tempFile.absolutePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

            val bitmap = BitmapFactory.decodeFile(
                tempFile.absolutePath,
                BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
            ) ?: return null

            val matrix = orientationMatrix(orientation) ?: return bitmap
            return try {
                Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true).also {
                    if (it !== bitmap) bitmap.recycle()
                }
            } catch (error: Throwable) {
                bitmap.recycle()
                throw error
            }
        } finally {
            tempFile.delete()
        }
    }

    private const val DEFAULT_MAX_SOURCE_BYTES = 256L * 1024L * 1024L
    private const val DEFAULT_COPY_BUFFER_BYTES = 64 * 1024

    private fun orientationMatrix(orientation: Int): Matrix? = Matrix().let { matrix ->
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.setRotate(180f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return null
        }
        matrix
    }
}
