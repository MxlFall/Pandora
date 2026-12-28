package com.mxlfall.pandora

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.media.ExifInterface
import java.io.File

/** Region coordinates are in display orientation, matching ImageDecoder.
 * Map EXIF rotations/reflections to source pixels before decoding a small tile. */
internal object PandoraImageRegions {
    private fun options(sample:Int)=BitmapFactory.Options().apply{
        inSampleSize=sample
        inPreferredConfig=Bitmap.Config.ARGB_8888
    }

    internal fun orientationMatrix(orientation:Int):Matrix=Matrix().apply {
        val values=when(orientation){
            2->floatArrayOf(-1f,0f,0f, 0f,1f,0f, 0f,0f,1f)
            3->floatArrayOf(-1f,0f,0f, 0f,-1f,0f, 0f,0f,1f)
            4->floatArrayOf(1f,0f,0f, 0f,-1f,0f, 0f,0f,1f)
            5->floatArrayOf(0f,1f,0f, 1f,0f,0f, 0f,0f,1f)
            6->floatArrayOf(0f,-1f,0f, 1f,0f,0f, 0f,0f,1f)
            7->floatArrayOf(0f,-1f,0f, -1f,0f,0f, 0f,0f,1f)
            8->floatArrayOf(0f,1f,0f, -1f,0f,0f, 0f,0f,1f)
            else->floatArrayOf(1f,0f,0f, 0f,1f,0f, 0f,0f,1f)
        }
        setValues(values)
    }

    internal fun sourceRect(rect:Rect,width:Int,height:Int,orientation:Int):Rect{
        val matrix=orientationMatrix(orientation)
        val bounds=RectF(0f,0f,width.toFloat(),height.toFloat())
        matrix.mapRect(bounds)
        matrix.postTranslate(-bounds.left,-bounds.top)
        val inverse=Matrix()
        require(matrix.invert(inverse))
        val raw=RectF(rect)
        inverse.mapRect(raw)
        val result=Rect()
        raw.roundOut(result)
        require(result.intersect(0,0,width,height)&&!result.isEmpty)
        return result
    }

    fun file(file:File,rect:Rect,sample:Int):Bitmap?{
        val orientation=runCatching{ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION,1)}.getOrDefault(1)
        val decoder=BitmapRegionDecoder.newInstance(file.absolutePath,false)?:return null
        try{
            val raw=sourceRect(rect,decoder.width,decoder.height,orientation)
            val decoded=decoder.decodeRegion(raw,options(sample))?:return null
            if(orientation !in 2..8)return decoded
            try{
                val transformed=Bitmap.createBitmap(decoded,0,0,decoded.width,decoded.height,orientationMatrix(orientation),false)
                if(transformed!==decoded)decoded.recycle()
                return transformed
            }catch(e:Throwable){decoded.recycle();throw e}
        }finally{decoder.recycle()}
    }

    fun png(bytes:ByteArray,rect:Rect,sample:Int):Bitmap?{
        val decoder=BitmapRegionDecoder.newInstance(bytes,0,bytes.size,false)?:return null
        try{return decoder.decodeRegion(rect,options(sample))}finally{decoder.recycle()}
    }
}
