package com.neurofotorf.image

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface

object PhotoDecoder {
    /** Bounds decoded dimensions to limit peak memory on high-resolution camera images. */
    fun decode(resolver:ContentResolver,uri:Uri,maxDimension:Int=4096):Bitmap? {
        val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,bounds) } ?: return null
        if(bounds.outWidth<=0||bounds.outHeight<=0) return null
        var sample=1
        while(maxOf(bounds.outWidth/sample,bounds.outHeight/sample)>maxDimension) sample*=2
        val bitmap=resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply {
                inSampleSize=sample; inPreferredConfig=Bitmap.Config.ARGB_8888
            })
        } ?: return null
        val orientation=resolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_NORMAL) }
            ?: ExifInterface.ORIENTATION_NORMAL
        val degrees=when(orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if(degrees==0f) return bitmap
        val matrix=Matrix().apply { postRotate(degrees) }
        val rotated=Bitmap.createBitmap(bitmap,0,0,bitmap.width,bitmap.height,matrix,true)
        if(rotated!==bitmap) bitmap.recycle()
        return rotated
    }
}
