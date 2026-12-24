package com.neurofotorf.storage
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
object PhotoStore {
    fun save(context:Context,bitmap:Bitmap):Uri? {
        val values=ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME,"NeuroFoto_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE,"image/jpeg")
            if(Build.VERSION.SDK_INT>=29) put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/NeuroFoto")
        }
        val uri=context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values) ?: return null
        context.contentResolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.JPEG,95,it) }
        return uri
    }
    fun shareFile(context:Context,bitmap:Bitmap):File {
        val dir=File(context.cacheDir,"shared").apply { mkdirs() }; val file=File(dir,"neurofoto.jpg")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG,95,it) }; return file
    }
}
