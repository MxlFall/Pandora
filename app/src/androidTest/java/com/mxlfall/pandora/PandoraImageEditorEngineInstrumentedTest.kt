package com.mxlfall.pandora

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class PandoraImageEditorEngineInstrumentedTest {
    @Test fun rotationPreservesImageAndDimensions(){
        val source=Bitmap.createBitmap(100,50,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(source)
        canvas.drawColor(Color.RED)
        canvas.drawRect(50f,0f,100f,50f,Paint().apply{color=Color.BLUE})
        val output=PandoraImageEditorEngine.render(source,PandoraImageEditSpec(rotation=90))
        assertEquals(50,output.width)
        assertEquals(100,output.height)
        assertEquals(Color.RED,output.getPixel(25,10))
        assertEquals(Color.BLUE,output.getPixel(25,90))
        output.recycle();source.recycle()
    }

    @Test fun drawIsRenderedAtNormalizedPosition(){
        val source=Bitmap.createBitmap(100,100,Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.RED)
        val spec=PandoraImageEditSpec(strokes=listOf(PandoraEditStroke(Color.BLUE,.2f,listOf(PandoraEditPoint(.5f,.5f)))))
        val output=PandoraImageEditorEngine.render(source,spec)
        assertEquals(Color.BLUE,output.getPixel(50,50))
        output.recycle();source.recycle()
    }

    @Test fun composedExportCreatesReadableCopy(){
        val root=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"image-editor-test")
        root.deleteRecursively()
        try{
            assertTrue(root.mkdirs())
            val source=File(root,"source.png")
            val bitmap=Bitmap.createBitmap(80,60,Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.RED)
            source.outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
            bitmap.recycle()
            val length=source.length();val modified=source.lastModified()
            val folder=File(root,"output");assertTrue(folder.mkdirs())
            val target=PandoraImageEditorEngine.applyComposed(source,folder,PandoraImageEditSpec(rotation=90,resizeWidth=40),"png",90,2_000_000)
            assertTrue(target.isFile)
            assertEquals(length,source.length())
            assertEquals(modified,source.lastModified())
            val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            BitmapFactory.decodeFile(target.absolutePath,bounds)
            assertEquals(40,bounds.outWidth)
            assertEquals(53,bounds.outHeight)
        }finally{root.deleteRecursively()}
    }
}
