package com.mxlfall.pandora

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class PandoraImageEditorEngineInstrumentedTest {
    private fun withEditorView(block:(PandoraImageEditorView)->Unit){
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync{
            val view=PandoraImageEditorView(instrumentation.targetContext)
            view.original=Bitmap.createBitmap(200,200,Bitmap.Config.ARGB_8888)
            val size=View.MeasureSpec.makeMeasureSpec(200,View.MeasureSpec.EXACTLY)
            view.measure(size,size);view.layout(0,0,200,200)
            try{block(view)}finally{view.release();view.original?.recycle()}
        }
    }

    private fun send(view:View,action:Int,x:Float,y:Float){
        val time=SystemClock.uptimeMillis()
        val event=MotionEvent.obtain(time,time,action,x,y,0)
        view.dispatchTouchEvent(event)
        event.recycle()
    }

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

    @Test fun cropGestureMovesRectangle(){
        withEditorView { view->
            view.changeTool(PandoraImageEditorView.Tool.CROP)
            view.spec=view.spec.copy(crop=PandoraEditCrop(.25f,.25f,.75f,.75f))
            send(view,MotionEvent.ACTION_DOWN,100f,100f)
            send(view,MotionEvent.ACTION_MOVE,125f,125f)
            send(view,MotionEvent.ACTION_UP,125f,125f)
            val crop=view.spec.crop!!
            assertEquals(.375f,crop.left,.02f)
            assertEquals(.375f,crop.top,.02f)
            assertEquals(.875f,crop.right,.02f)
            assertEquals(.875f,crop.bottom,.02f)
        }
    }

    @Test fun fixedRatioCornerGestureKeepsRatio(){
        withEditorView { view->
            view.changeTool(PandoraImageEditorView.Tool.CROP)
            view.applyCropRatio(1.0)
            send(view,MotionEvent.ACTION_DOWN,200f,200f)
            send(view,MotionEvent.ACTION_MOVE,150f,150f)
            send(view,MotionEvent.ACTION_UP,150f,150f)
            val crop=view.spec.crop!!
            assertEquals(.75f,crop.right,.02f)
            assertEquals(.75f,crop.bottom,.02f)
            assertEquals(crop.right-crop.left,crop.bottom-crop.top,.02f)
        }
    }

    @Test fun drawGestureAddsNormalizedStroke(){
        withEditorView { view->
            view.changeTool(PandoraImageEditorView.Tool.DRAW)
            send(view,MotionEvent.ACTION_DOWN,50f,50f)
            send(view,MotionEvent.ACTION_MOVE,100f,100f)
            send(view,MotionEvent.ACTION_UP,100f,100f)
            assertEquals(1,view.spec.strokes.size)
            val points=view.spec.strokes.single().points
            assertEquals(2,points.size)
            assertEquals(.5f,points.last().x,.02f)
            assertEquals(.5f,points.last().y,.02f)
        }
    }

    @Test fun comparisonAndViewZoomPreserveEditSpec(){
        withEditorView { view->
            view.original?.eraseColor(Color.RED)
            view.spec=view.spec.copy(rotation=90)
            val expected=view.spec
            view.showingOriginal=true
            assertEquals(expected,view.spec)
            view.showingOriginal=false
            view.zoomBy(2f)
            assertEquals(expected,view.spec)
            view.changeTool(PandoraImageEditorView.Tool.CROP)
            assertEquals(expected,view.spec)
            view.resetView()
            assertEquals(expected,view.spec)
        }
    }

    @Test fun focusTextAndStickerAreRendered(){
        val source=Bitmap.createBitmap(100,100,Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.RED)
        val spec=PandoraImageEditSpec(focus=100,
            text=PandoraEditText("T",color=Color.WHITE,size=.2f,x=.75f,y=.75f),
            sticker=PandoraEditSticker("circle",color=Color.BLUE,x=.25f,y=.25f,scale=.2f))
        val output=PandoraImageEditorEngine.render(source,spec)
        assertEquals(Color.BLUE,output.getPixel(25,25))
        assertNotEquals(Color.RED,output.getPixel(0,0))
        output.recycle();source.recycle()
    }

    @Test fun focusPreservesTransparentPixels(){
        val source=Bitmap.createBitmap(100,100,Bitmap.Config.ARGB_8888)
        val output=PandoraImageEditorEngine.render(source,PandoraImageEditSpec(focus=100))
        assertEquals(0,Color.alpha(output.getPixel(0,0)))
        assertEquals(0,Color.alpha(output.getPixel(50,50)))
        output.recycle();source.recycle()
    }

    @Test fun overlayIsDecodedAndExported(){
        val root=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"image-editor-overlay-test")
        root.deleteRecursively();assertTrue(root.mkdirs())
        try{
            val source=File(root,"source.png")
            val base=Bitmap.createBitmap(80,60,Bitmap.Config.ARGB_8888);base.eraseColor(Color.RED)
            source.outputStream().use{base.compress(Bitmap.CompressFormat.PNG,100,it)};base.recycle()
            val overlay=File(root,"pandora-editor-overlay-test.png")
            val second=Bitmap.createBitmap(20,20,Bitmap.Config.ARGB_8888);second.eraseColor(Color.BLUE)
            overlay.outputStream().use{second.compress(Bitmap.CompressFormat.PNG,100,it)};second.recycle()
            val folder=File(root,"output");assertTrue(folder.mkdirs())
            val target=PandoraImageEditorEngine.applyComposed(source,folder,PandoraImageEditSpec(
                overlay=PandoraEditOverlay(overlay.absolutePath,scale=.5f,opacity=100)),"png",90,2_000_000)
            val decoded=BitmapFactory.decodeFile(target.absolutePath)
            assertEquals(Color.BLUE,decoded.getPixel(decoded.width/2,decoded.height/2))
            decoded.recycle()
        }finally{root.deleteRecursively()}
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
