package com.mxlfall.pandora

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.DataOutputStream
import java.io.File

@RunWith(AndroidJUnit4::class)
class PandoraImageViewerRuntimeTest {
    @Test fun psdRegionsPreserveOriginalPixels(){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        for(version in 1..2)for(rle in listOf(false,true)){
            val f=File.createTempFile("viewer",".psd",context.cacheDir)
            try{
                DataOutputStream(f.outputStream()).use{out->
                    out.writeBytes("8BPS");out.writeShort(version);out.write(ByteArray(6))
                    out.writeShort(3);out.writeInt(4);out.writeInt(8);out.writeShort(8);out.writeShort(3)
                    out.writeInt(0);out.writeInt(0)
                    if(version==2)out.writeLong(0)else out.writeInt(0)
                    out.writeShort(if(rle)1 else 0)
                    if(rle)repeat(12){if(version==2)out.writeInt(9)else out.writeShort(9)}
                    for(c in 0..2)for(y in 0..3){
                        if(rle)out.writeByte(7)
                        for(x in 0..7)out.writeByte((c*60+y*8+x)%256)
                    }
                }
                assertEquals(8,PandoraPsdPreview.size(f).width)
                val b=PandoraPsdPreview.region(f,Rect(2,1,6,4),1)
                try{
                    assertEquals(4,b.width);assertEquals(3,b.height)
                    for(y in 0 until b.height)for(x in 0 until b.width){
                        val v=(y+1)*8+x+2
                        assertEquals(0xff000000.toInt() or (v shl 16) or ((v+60) shl 8) or (v+120),b.getPixel(x,y))
                    }
                }finally{b.recycle()}
                val sampled=PandoraPsdPreview.region(f,Rect(2,1,6,4),2)
                try{assertEquals(2,sampled.width);assertEquals(2,sampled.height);assertEquals(0xff1c5894.toInt(),sampled.getPixel(1,1))}
                finally{sampled.recycle()}
            }finally{f.delete()}
        }
    }

    @Test fun exifRegionsMatchDisplayOrientation(){
        val target=Rect(1,2,3,5)
        val expected=listOf(
            Rect(1,2,3,5),Rect(5,2,7,5),Rect(5,1,7,4),Rect(1,1,3,4),
            Rect(2,1,5,3),Rect(2,3,5,5),Rect(3,3,6,5),Rect(3,1,6,3))
        for(o in 1..8)assertEquals("EXIF $o",expected[o-1],PandoraImageRegions.sourceRect(target,8,6,o))
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val file=File.createTempFile("viewer-exif",".jpg",context.cacheDir)
        try{
            val original=Bitmap.createBitmap(96,64,Bitmap.Config.ARGB_8888)
            for(y in 0 until 64)for(x in 0 until 96)original.setPixel(x,y,
                android.graphics.Color.rgb(x*2,y*3,(x+y)))
            try{file.outputStream().use{assertTrue(original.compress(Bitmap.CompressFormat.JPEG,100,it))}}
            finally{original.recycle()}
            android.media.ExifInterface(file.absolutePath).apply{
                setAttribute(android.media.ExifInterface.TAG_ORIENTATION,"6");saveAttributes()
            }
            val full=android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(file)){d,_,_->d.allocator=android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE}
            val rect=Rect(10,18,32,44)
            val tile=checkNotNull(PandoraImageRegions.file(file,rect,1))
            try{
                assertEquals(64,full.width);assertEquals(96,full.height)
                assertEquals(rect.width(),tile.width);assertEquals(rect.height(),tile.height)
                for(y in 2 until tile.height-2)for(x in 2 until tile.width-2){
                    val a=full.getPixel(rect.left+x,rect.top+y);val b=tile.getPixel(x,y)
                    for(shift in listOf(0,8,16))assertTrue(kotlin.math.abs((a shr shift and 255)-(b shr shift and 255))<=8)
                }
            }finally{full.recycle();tile.recycle()}
        }finally{file.delete()}
    }

    @Test fun pngRegionRetainsTransparencyAndOriginalPixels(){
        val bmp=Bitmap.createBitmap(8,6,Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.TRANSPARENT)
        bmp.setPixel(3,2,0x80800000.toInt())
        val bytes=java.io.ByteArrayOutputStream().use{out->
            assertTrue(bmp.compress(Bitmap.CompressFormat.PNG,100,out));out.toByteArray()
        }
        bmp.recycle()
        val tile=checkNotNull(PandoraImageRegions.png(bytes,Rect(2,1,6,4),1))
        try{
            assertEquals(4,tile.width);assertEquals(3,tile.height)
            assertEquals(0,tile.getPixel(0,0));assertEquals(0x80800000.toInt(),tile.getPixel(1,1))
        }finally{tile.recycle()}
    }

    @Test fun svgZoomRendersVectorNotScaledRaster(){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val f=File.createTempFile("vector",".svg",context.cacheDir)
        try{
            f.writeText("""<svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" viewBox="0 0 16 16"><rect width="16" height="16" fill="white"/><rect x="7.25" width="0.25" height="16" fill="black"/></svg>""")
            val vector=PandoraSvgDrawable.open(f,256.0)
            assertEquals(16,vector.intrinsicWidth)
            val bmp=Bitmap.createBitmap(256,256,Bitmap.Config.ARGB_8888)
            try{
                val canvas=android.graphics.Canvas(bmp)
                vector.setBounds(0,0,16,16);canvas.scale(16f,16f);vector.draw(canvas)
                assertEquals(android.graphics.Color.WHITE,bmp.getPixel(112,128))
                assertEquals(android.graphics.Color.BLACK,bmp.getPixel(118,128))
                assertEquals(android.graphics.Color.WHITE,bmp.getPixel(124,128))
            }finally{bmp.recycle()}
        }finally{f.delete()}
    }

    @Test fun pinchIsContinuousAndKeepsTheTouchedPoint(){
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync{
            val context=instrumentation.targetContext
            val view=MediaZoomView(context)
            val bitmap=Bitmap.createBitmap(1000,1000,Bitmap.Config.ARGB_8888)
            try{
                view.setImageBitmap(bitmap);view.layout(0,0,500,500);view.resetZoom()
                val start=FloatArray(9);view.imageMatrix.getValues(start)
                val down=android.os.SystemClock.uptimeMillis()
                fun send(action:Int,x1:Float,x2:Float?=null){
                    val points=if(x2==null)floatArrayOf(x1)else floatArrayOf(x1,x2)
                    val props=Array(points.size){i->android.view.MotionEvent.PointerProperties().apply{id=i;toolType=android.view.MotionEvent.TOOL_TYPE_FINGER}}
                    val coords=Array(points.size){i->android.view.MotionEvent.PointerCoords().apply{x=points[i];y=250f;pressure=1f;size=1f}}
                    val e=android.view.MotionEvent.obtain(down,android.os.SystemClock.uptimeMillis(),action,points.size,props,coords,0,0,1f,1f,0,0,android.view.InputDevice.SOURCE_TOUCHSCREEN,0)
                    try{view.onTouchEvent(e)}finally{e.recycle()}
                }
                send(android.view.MotionEvent.ACTION_DOWN,200f)
                send(android.view.MotionEvent.ACTION_POINTER_DOWN or (1 shl android.view.MotionEvent.ACTION_POINTER_INDEX_SHIFT),200f,300f)
                send(android.view.MotionEvent.ACTION_MOVE,199f,301f)
                val after=FloatArray(9);view.imageMatrix.getValues(after)
                assertEquals(start[0]*1.02f,after[0],0.001f)
                send(android.view.MotionEvent.ACTION_POINTER_UP or (1 shl android.view.MotionEvent.ACTION_POINTER_INDEX_SHIFT),199f,301f)
                send(android.view.MotionEvent.ACTION_UP,199f)
            }finally{view.closeRegions();view.setImageDrawable(null);bitmap.recycle()}
        }
    }
}
