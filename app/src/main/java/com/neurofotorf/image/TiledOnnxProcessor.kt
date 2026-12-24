package com.neurofotorf.image
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

enum class EnhancementMode { PORTRAIT, SUPER_SHARP_X2, COLOR }
fun interface TileInference { fun run(tile: Bitmap, mode: EnhancementMode): Bitmap }

/**
 * Processes fixed-size model inputs off the UI thread. Edge tiles are padded by
 * extending their last row/column, then clipped back to the source dimensions.
 */
class TiledOnnxProcessor(private val inference: TileInference?=null, private val tileSize:Int=256, private val overlap:Int=16) {
    init {
        require(tileSize > 0 && overlap >= 0 && overlap * 2 < tileSize)
    }

    fun process(source:Bitmap,mode:EnhancementMode):Flow<Float> = flow {
        val tiles=TileGeometry.create(source.width,source.height,tileSize,overlap)
        emit(0f)
        tiles.forEachIndexed { i,t ->
            currentCoroutineContext().ensureActive()
            val input=createPaddedTile(source,t,tileSize)
            val enhanced=try { inference?.run(input,mode) ?: KotlinFallback.enhance(input,mode) } finally { input.recycle() }
            require(enhanced.width == tileSize && enhanced.height == tileSize) {
                "Tile inference must return a ${tileSize}x${tileSize} bitmap"
            }
            enhanced.recycle()
            emit((i+1f)/tiles.size)
        }
    }.flowOn(Dispatchers.Default)

    suspend fun processToBitmap(source:Bitmap,mode:EnhancementMode,onProgress:(Float)->Unit={}):Bitmap = withContext(Dispatchers.Default) {
        val tiles=TileGeometry.create(source.width,source.height,tileSize,overlap)
        onProgress(0f)
        val out=Bitmap.createBitmap(source.width,source.height,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(out); val paint=Paint(Paint.FILTER_BITMAP_FLAG)
        try {
            tiles.forEachIndexed { i,t ->
                currentCoroutineContext().ensureActive()
                val input=createPaddedTile(source,t,tileSize)
                val enhanced=try { inference?.run(input,mode) ?: KotlinFallback.enhance(input,mode) } finally { input.recycle() }
                try {
                    require(enhanced.width == tileSize && enhanced.height == tileSize) {
                        "Tile inference must return a ${tileSize}x${tileSize} bitmap"
                    }
                    val clipped=if(t.width==tileSize && t.height==tileSize) enhanced
                        else Bitmap.createBitmap(enhanced,0,0,t.width,t.height)
                    try {
                        val blended=FeatherBlend.apply(clipped,overlap,t.left==0,t.top==0,t.right==source.width,t.bottom==source.height)
                        try { canvas.drawBitmap(blended,t.left.toFloat(),t.top.toFloat(),paint) }
                        finally { if(blended!==clipped) blended.recycle() }
                    } finally { if(clipped!==enhanced) clipped.recycle() }
                } finally { enhanced.recycle() }
                onProgress((i+1f)/tiles.size)
            }
            out
        } catch (error: Throwable) {
            out.recycle()
            throw error
        }
    }

    private fun createPaddedTile(source:Bitmap,tile:Tile,size:Int):Bitmap {
        val sourcePixels=IntArray(tile.width*tile.height)
        source.getPixels(sourcePixels,0,tile.width,tile.left,tile.top,tile.width,tile.height)
        val padded=IntArray(size*size)
        for(y in 0 until size) {
            val sy=minOf(y,tile.height-1)
            for(x in 0 until size) {
                val sx=minOf(x,tile.width-1)
                padded[y*size+x]=sourcePixels[sy*tile.width+sx]
            }
        }
        return Bitmap.createBitmap(padded,size,size,Bitmap.Config.ARGB_8888)
    }
}
private object FeatherBlend {
    fun apply(src:Bitmap,o:Int,firstX:Boolean,firstY:Boolean,lastX:Boolean,lastY:Boolean):Bitmap {
        if(o==0 || (firstX&&firstY&&lastX&&lastY)) return src
        val w=src.width; val h=src.height; val p=IntArray(w*h); src.getPixels(p,0,w,0,0,w,h)
        for(y in 0 until h) for(x in 0 until w) {
            var a=255
            if(!firstX&&x<o) a=minOf(a,255*(x+1)/o)
            if(!lastX&&x>=w-o) a=minOf(a,255*(w-x)/o)
            if(!firstY&&y<o) a=minOf(a,255*(y+1)/o)
            if(!lastY&&y>=h-o) a=minOf(a,255*(h-y)/o)
            p[y*w+x]=(p[y*w+x] and 0x00FFFFFF) or (a shl 24)
        }
        return Bitmap.createBitmap(p,w,h,Bitmap.Config.ARGB_8888)
    }
}
private object KotlinFallback {
    fun enhance(src:Bitmap,mode:EnhancementMode):Bitmap {
        val w=src.width; val h=src.height; val p=IntArray(w*h); src.getPixels(p,0,w,0,0,w,h); val out=IntArray(p.size)
        for(y in 0 until h) for(x in 0 until w) {
            val i=y*w+x; val c=p[i]; val a=c ushr 24
            val r=(c ushr 16) and 255; val g=(c ushr 8) and 255; val b=c and 255
            var sr=0; var sg=0; var sb=0; var n=0
            for(dy in -1..1) for(dx in -1..1) { val xx=x+dx; val yy=y+dy
                if(xx in 0 until w&&yy in 0 until h) { val v=p[yy*w+xx]; sr+=(v ushr 16) and 255; sg+=(v ushr 8) and 255; sb+=v and 255; n++ }
            }
            val ar=sr/n; val ag=sg/n; val ab=sb/n
            fun cl(v:Float)=v.toInt().coerceIn(0,255)
            val q=when(mode) {
                EnhancementMode.PORTRAIT -> intArrayOf(cl(r*.75f+ar*.25f),cl(g*.75f+ag*.25f),cl(b*.75f+ab*.25f))
                EnhancementMode.SUPER_SHARP_X2 -> intArrayOf(cl(r+(r-ar)*.8f),cl(g+(g-ag)*.8f),cl(b+(b-ab)*.8f))
                EnhancementMode.COLOR -> { val l=.2126f*r+.7152f*g+.0722f*b; intArrayOf(cl(l+(r-l)*1.12f),cl(l+(g-l)*1.12f),cl(l+(b-l)*1.12f)) }
            }
            out[i]=(a shl 24) or (q[0] shl 16) or (q[1] shl 8) or q[2]
        }
        return Bitmap.createBitmap(out,w,h,Bitmap.Config.ARGB_8888)
    }
}
