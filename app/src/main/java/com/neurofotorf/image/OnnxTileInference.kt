package com.neurofotorf.image
import android.graphics.Bitmap
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.FloatBuffer

/** Adapter for a verified RGB NCHW float model with [1,3,H,W] input/output. */
class OnnxTileInference(private val session:OrtSession,private val inputName:String,private val outputName:String):TileInference {
    override fun run(tile:Bitmap,mode:EnhancementMode):Bitmap {
        val w=tile.width; val h=tile.height; val p=IntArray(w*h); tile.getPixels(p,0,w,0,0,w,h)
        val b=FloatBuffer.allocate(3*w*h)
        for(c in 0..2) for(v in p) { val n=when(c){0->(v ushr 16) and 255;1->(v ushr 8) and 255;else->v and 255}; b.put(n/255f) }
        b.rewind()
        OnnxTensor.createTensor(OrtEnvironment.getEnvironment(),b,longArrayOf(1,3,h.toLong(),w.toLong())).use { tensor ->
            session.run(mapOf(inputName to tensor)).use { result ->
                @Suppress("UNCHECKED_CAST") val data=result.get(outputName).get().value as Array<Array<Array<FloatArray>>>
                val out=IntArray(w*h)
                for(y in 0 until h) for(x in 0 until w) {
                    fun ch(c:Int)=(data[0][c][y][x]*255f).toInt().coerceIn(0,255)
                    out[y*w+x]=(255 shl 24) or (ch(0) shl 16) or (ch(1) shl 8) or ch(2)
                }
                return Bitmap.createBitmap(out,w,h,Bitmap.Config.ARGB_8888)
            }
        }
    }
}