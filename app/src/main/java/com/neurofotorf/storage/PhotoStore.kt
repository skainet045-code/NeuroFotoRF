package com.neurofotorf.storage

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

object PhotoStore {
    fun save(context: Context, bitmap: Bitmap): Uri? {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "NeuroFoto_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/NeuroFoto")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null

        return try {
            val written = resolver.openOutputStream(uri)?.use { stream ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 95, stream)) {
                    "Не удалось записать JPEG"
                }
                true
            } ?: false
            check(written) { "Не удалось открыть файл для записи" }

            if (Build.VERSION.SDK_INT >= 29) {
                val published = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                check(resolver.update(uri, published, null, null) > 0) {
                    "Не удалось завершить сохранение фотографии"
                }
            }
            uri
        } catch (error: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw error
        }
    }

    fun shareFile(context: Context, bitmap: Bitmap): File {
        val directory = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(directory, "neurofoto-${UUID.randomUUID()}.jpg")
        try {
            FileOutputStream(file).use { stream ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 95, stream)) {
                    "Не удалось подготовить фотографию для отправки"
                }
                stream.fd.sync()
            }
            return file
        } catch (error: Exception) {
            file.delete()
            throw error
        }
    }
}
