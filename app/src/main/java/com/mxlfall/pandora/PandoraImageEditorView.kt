package com.mxlfall.pandora

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.ImageDecoder
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

internal class PandoraImageEditorView(context:Context):View(context){
    enum class Tool{NONE,CROP,DRAW}
    private var currentSpec=PandoraImageEditSpec()
    var spec:PandoraImageEditSpec
        get()=currentSpec
        set(value){
            val path=value.overlay?.path
            if(path!=overlayPath){
                overlayPath=path;overlayBitmap?.recycle();overlayBitmap=null;overlayBitmap=loadOverlay(path)
            }
            currentSpec=value;render()
        }
    var original:Bitmap?=null
        set(value){field=value;render()}
    var showingOriginal=false
        set(value){field=value;render()}
    var tool=Tool.NONE
        set(value){field=value;currentStroke=null;drawingPoints.clear();render()}
    var cropRatio:Double?=null
    var drawColor=Color.BLACK
    var drawWidth=.01f
    var onSpecChanged:(()->Unit)?=null
    private var rendered:Bitmap?=null
    private var overlayPath:String?=null
    private var overlayBitmap:Bitmap?=null
    private val imageRect=RectF()
    private var currentStroke:PandoraEditStroke?=null
    private var drawingPoints=mutableListOf<PandoraEditPoint>()
    private var dragMode=0
    private var dragStartX=0f
    private var dragStartY=0f
    private var cropStart:PandoraEditCrop?=null
    private val borderPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeWidth=2f;color=PandoraPalettes.get(context).accent}
    private val gridPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeWidth=1f;color=0x99ffffff.toInt()}
    private val shadePaint=Paint().apply{color=0x99000000.toInt()}
    private val handlePaint=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.FILL;color=Color.WHITE}
    private var viewScale=1f
    private var viewDx=0f
    private var viewDy=0f
    private var panStartX=0f
    private var panStartY=0f
    private val scaling=ScaleGestureDetector(context,object:ScaleGestureDetector.SimpleOnScaleGestureListener(){
        override fun onScale(detector:ScaleGestureDetector):Boolean{
            val old=viewScale
            viewScale=(viewScale*detector.scaleFactor).coerceIn(1f,8f)
            val ratio=viewScale/old
            viewDx=(viewDx-(detector.focusX-width/2f))*ratio+(detector.focusX-width/2f)
            viewDy=(viewDy-(detector.focusY-height/2f))*ratio+(detector.focusY-height/2f)
            clampView();invalidate();return true
        }
    }).apply{isQuickScaleEnabled=false}

    private fun dp(value:Int)=(value*resources.displayMetrics.density+.5f).toInt()
    private fun clampView(){
        val maxX=imageRect.width()*(viewScale-1f)/2f
        val maxY=imageRect.height()*(viewScale-1f)/2f
        viewDx=viewDx.coerceIn(-maxX,maxX);viewDy=viewDy.coerceIn(-maxY,maxY)
    }
    fun resetView(){viewScale=1f;viewDx=0f;viewDy=0f;invalidate()}
    fun zoomBy(factor:Float){viewScale=(viewScale*factor).coerceIn(1f,8f);clampView();invalidate()}

    fun changeTool(value:Tool){tool=value;if(value!=Tool.NONE)resetView()}
    fun straighten(value:Int){spec=currentSpec.copy(straighten=value.coerceIn(-45,45));onSpecChanged?.invoke()}
    fun changeDrawColor(value:Int){drawColor=value}
    fun changeDrawWidth(value:Float){drawWidth=value.coerceIn(.001f,.2f)}
    fun updateCrop(value:PandoraEditCrop?){
        currentSpec=currentSpec.copy(crop=value)
        invalidate()
    }
    fun rotate(delta:Int){
        val quarters=delta/90
        spec=currentSpec.copy(rotation=(currentSpec.rotation+delta+360)%360,crop=PandoraImageEditorEngine.rotateCrop(currentSpec.crop,quarters))
        onSpecChanged?.invoke()
    }
    fun flip(horizontal:Boolean){
        spec=if(horizontal)currentSpec.copy(flipHorizontal=!currentSpec.flipHorizontal,crop=PandoraImageEditorEngine.flipCrop(currentSpec.crop,true,false))
        else currentSpec.copy(flipVertical=!currentSpec.flipVertical,crop=PandoraImageEditorEngine.flipCrop(currentSpec.crop,false,true))
        onSpecChanged?.invoke()
    }
    fun resetTransform(){
        spec=currentSpec.copy(
            rotation=0,
            straighten=0,
            flipHorizontal=false,
            flipVertical=false,
            crop=PandoraImageEditorEngine.restoreCrop(currentSpec.crop,currentSpec.rotation,currentSpec.flipHorizontal,currentSpec.flipVertical)
        )
        onSpecChanged?.invoke()
    }
    fun applyCropRatio(value:Double?){
        cropRatio=value
        val source=original?:return
        if(value==null){
            if(currentSpec.crop==null)updateCrop(PandoraEditCrop(0f,0f,1f,1f))
            return
        }
        val transformed=PandoraImageEditorEngine.transformedSize(source.width,source.height,currentSpec.rotation)
        val (width,height)=PandoraImageEdit.cropSize(transformed.first,transformed.second,value)
        val crop=PandoraEditCrop((transformed.first-width).toFloat()/2f/transformed.first,(transformed.second-height).toFloat()/2f/transformed.second,(transformed.first+width).toFloat()/2f/transformed.first,(transformed.second+height).toFloat()/2f/transformed.second)
        spec=currentSpec.copy(crop=crop)
        onSpecChanged?.invoke()
    }
    fun centerCrop(){
        if(original==null)return
        val ratio=cropRatio
        if(ratio!=null){applyCropRatio(ratio);return}
        val current=currentSpec.crop
        if(current==null){
            spec=currentSpec.copy(crop=null)
            onSpecChanged?.invoke()
            return
        }
        val width=current.right-current.left;val height=current.bottom-current.top
        spec=currentSpec.copy(crop=PandoraEditCrop((1f-width)/2f,(1f-height)/2f,(1f+width)/2f,(1f+height)/2f))
        onSpecChanged?.invoke()
    }
    private fun loadOverlay(path:String?):Bitmap?{
        if(path==null)return null
        return try{
            val file=File(path)
            val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            BitmapFactory.decodeFile(file.absolutePath,bounds)
            require(file.length() in 1..16L*1024*1024&&bounds.outWidth>0&&bounds.outHeight>0){"Sobreposição inválida ou grande demais."}
            val(width,height)=PandoraImageEditorEngine.fitPixelBudget(bounds.outWidth,bounds.outHeight,640_000L)
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)){decoder,info,_->
                require(!info.isAnimated){"Imagens animadas não são aceitas."}
                decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
                if(width!=info.size.width||height!=info.size.height)decoder.setTargetSize(width,height)
            }
        }catch(_:Exception){null}catch(_:OutOfMemoryError){null}
    }

    fun release(){rendered?.recycle();rendered=null;overlayPath=null;overlayBitmap?.recycle();overlayBitmap=null;currentStroke=null;drawingPoints.clear()}

    private fun render(){
        val source=original
        if(source==null||source.isRecycled){rendered?.recycle();rendered=null;invalidate();return}
        if(showingOriginal){rendered?.recycle();rendered=null;invalidate();return}
        val renderSpec=if(tool==Tool.CROP)currentSpec.copy(crop=null,strokes=emptyList())else currentSpec
        val next=try{PandoraImageEditorEngine.render(source,renderSpec,900,overlay=overlayBitmap)}catch(_:Exception){null}catch(_:OutOfMemoryError){null}
        if(next==null){rendered?.recycle();rendered=null;invalidate();return}
        rendered?.recycle()
        rendered=next
        invalidate()
    }

    private fun updateImageRect(){
        val bitmap=if(showingOriginal) original else rendered
        if(bitmap==null)return
        val availableWidth=(width-paddingLeft-paddingRight).coerceAtLeast(1)
        val availableHeight=(height-paddingTop-paddingBottom).coerceAtLeast(1)
        val scale=min(availableWidth.toFloat()/bitmap.width,availableHeight.toFloat()/bitmap.height)
        val rectWidth=bitmap.width*scale;val rectHeight=bitmap.height*scale
        val left=paddingLeft+(availableWidth-rectWidth)/2f
        val top=paddingTop+(availableHeight-rectHeight)/2f
        imageRect.set(left,top,left+rectWidth,top+rectHeight)
    }

    private fun currentCrop():PandoraEditCrop=currentSpec.crop?:PandoraEditCrop(0f,0f,1f,1f)
    private fun cropViewRect():RectF{
        val crop=currentCrop()
        return RectF(imageRect.left+crop.left*imageRect.width(),imageRect.top+crop.top*imageRect.height(),imageRect.left+crop.right*imageRect.width(),imageRect.top+crop.bottom*imageRect.height())
    }
    private fun normalizedPoint(x:Float,y:Float)=PandoraEditPoint(((x-imageRect.left)/imageRect.width()).coerceIn(0f,1f),((y-imageRect.top)/imageRect.height()).coerceIn(0f,1f))
    private fun normalizedCrop(value:PandoraEditCrop):PandoraEditCrop{
        val left=value.left.coerceIn(0f,.98f);val top=value.top.coerceIn(0f,.98f)
        val right=value.right.coerceIn(left+.02f,1f);val bottom=value.bottom.coerceIn(top+.02f,1f)
        return PandoraEditCrop(left,top,right,bottom)
    }
    private fun nearCorner(rect:RectF,x:Float,y:Float):Int{
        val radius=min(dp(28).toFloat(),min(rect.width(),rect.height())/3f).coerceAtLeast(1f)
        val corners=listOf(floatArrayOf(rect.left,rect.top),floatArrayOf(rect.right,rect.top),floatArrayOf(rect.right,rect.bottom),floatArrayOf(rect.left,rect.bottom))
        corners.forEachIndexed{index,point->if(abs(x-point[0])<=radius&&abs(y-point[1])<=radius)return index+3}
        return 0
    }
    private fun drawCrop(canvas:Canvas){
        val rect=cropViewRect()
        canvas.drawRect(imageRect.left,imageRect.top,imageRect.right,rect.top,shadePaint)
        canvas.drawRect(imageRect.left,rect.bottom,imageRect.right,imageRect.bottom,shadePaint)
        canvas.drawRect(imageRect.left,rect.top,rect.left,rect.bottom,shadePaint)
        canvas.drawRect(rect.right,rect.top,imageRect.right,rect.bottom,shadePaint)
        canvas.drawRect(rect,borderPaint)
        for(index in 1..2){
            val x=rect.left+rect.width()*index/3f
            val y=rect.top+rect.height()*index/3f
            canvas.drawLine(x,rect.top,x,rect.bottom,gridPaint)
            canvas.drawLine(rect.left,y,rect.right,y,gridPaint)
        }
        val radius=dp(5).toFloat()
        listOf(floatArrayOf(rect.left,rect.top),floatArrayOf(rect.right,rect.top),floatArrayOf(rect.right,rect.bottom),floatArrayOf(rect.left,rect.bottom)).forEach{point->canvas.drawCircle(point[0],point[1],radius,handlePaint)}
    }
    private fun drawCurrentStroke(canvas:Canvas){
        val stroke=currentStroke?:return
        if(drawingPoints.isEmpty())return
        val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND;color=stroke.color;strokeWidth=(stroke.width*imageRect.width()).coerceAtLeast(1f)}
        if(drawingPoints.size==1){
            val point=drawingPoints.first();canvas.drawPoint(imageRect.left+point.x*imageRect.width(),imageRect.top+point.y*imageRect.height(),paint)
            return
        }
        val path=Path()
        drawingPoints.forEachIndexed{index,point->
            val x=imageRect.left+point.x*imageRect.width();val y=imageRect.top+point.y*imageRect.height()
            if(index==0)path.moveTo(x,y)else path.lineTo(x,y)
        }
        canvas.drawPath(path,paint)
    }

    override fun onDraw(canvas:Canvas){
        super.onDraw(canvas)
        updateImageRect()
        val bitmap=if(showingOriginal) original else rendered
        if(bitmap==null)return
        canvas.save()
        canvas.translate(viewDx,viewDy)
        canvas.scale(viewScale,viewScale,imageRect.centerX(),imageRect.centerY())
        canvas.drawBitmap(bitmap,null,imageRect,null)
        if(!showingOriginal&&tool==Tool.CROP)drawCrop(canvas)
        if(!showingOriginal&&currentStroke!=null)drawCurrentStroke(canvas)
        canvas.restore()
    }
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int){super.onSizeChanged(w,h,oldw,oldh);updateImageRect();clampView()}

    private fun fixedRatioCrop(corner:Int,x:Float,y:Float):PandoraEditCrop?{
        val ratio=cropRatio?.toFloat()?:return null
        if(ratio<=0||!ratio.isFinite())return null
        val start=cropStart?:return null
        val startRect=RectF(imageRect.left+start.left*imageRect.width(),imageRect.top+start.top*imageRect.height(),imageRect.left+start.right*imageRect.width(),imageRect.top+start.bottom*imageRect.height())
        val anchorX=if(corner==3||corner==6)startRect.right else startRect.left
        val anchorY=if(corner==3||corner==4)startRect.bottom else startRect.top
        var width=max(abs(x-anchorX),abs(y-anchorY)*ratio)
        if(width<=0f)return start
        var height=width/ratio
        val maxWidth=(if(corner==3||corner==6)anchorX-imageRect.left else imageRect.right-anchorX).coerceAtLeast(1f)
        val maxHeight=(if(corner==3||corner==4)anchorY-imageRect.top else imageRect.bottom-anchorY).coerceAtLeast(1f)
        val scale=min(1f,min(maxWidth/width,maxHeight/height))
        width*=scale;height*=scale
        var left=anchorX;var top=anchorY;var right=anchorX;var bottom=anchorY
        when(corner){
            3->{right=anchorX;bottom=anchorY;left=right-width;top=bottom-height}
            4->{left=anchorX;bottom=anchorY;right=left+width;top=bottom-height}
            5->{left=anchorX;top=anchorY;right=left+width;bottom=top+height}
            else->{right=anchorX;top=anchorY;left=right-width;bottom=top+height}
        }
        return PandoraEditCrop(
            ((left-imageRect.left)/imageRect.width()).coerceIn(0f,1f),
            ((top-imageRect.top)/imageRect.height()).coerceIn(0f,1f),
            ((right-imageRect.left)/imageRect.width()).coerceIn(0f,1f),
            ((bottom-imageRect.top)/imageRect.height()).coerceIn(0f,1f)
        )
    }

    private fun touchCrop(event:MotionEvent):Boolean{
        updateImageRect()
        if(imageRect.isEmpty())return false
        when(event.actionMasked){
            MotionEvent.ACTION_DOWN->{
                parent?.requestDisallowInterceptTouchEvent(true)
                dragStartX=event.x;dragStartY=event.y;cropStart=currentCrop()
                val rect=cropViewRect()
                dragMode=nearCorner(rect,event.x,event.y)
                if(dragMode==0&&rect.contains(event.x,event.y))dragMode=1
                if(dragMode==0&&cropRatio==null)dragMode=2
                return dragMode!=0
            }
            MotionEvent.ACTION_MOVE->{
                if(dragMode==0)return true
                val start=cropStart?:return true
                val dx=(event.x-dragStartX)/imageRect.width();val dy=(event.y-dragStartY)/imageRect.height()
                val updated=if(dragMode in 3..6&&cropRatio!=null){
                    fixedRatioCrop(dragMode,event.x,event.y)?:start
                }else when(dragMode){
                    1->{
                        val width=start.right-start.left;val height=start.bottom-start.top
                        PandoraEditCrop((start.left+dx).coerceIn(0f,1f-width),(start.top+dy).coerceIn(0f,1f-height),(start.left+dx).coerceIn(0f,1f-width)+width,(start.top+dy).coerceIn(0f,1f-height)+height)
                    }
                    2->{
                        val startPoint=normalizedPoint(dragStartX,dragStartY);val end=normalizedPoint(event.x,event.y)
                        PandoraEditCrop(min(startPoint.x,end.x),min(startPoint.y,end.y),max(startPoint.x,end.x),max(startPoint.y,end.y))
                    }
                    3->start.copy(left=(start.left+dx).coerceIn(0f,start.right-.02f),top=(start.top+dy).coerceIn(0f,start.bottom-.02f))
                    4->start.copy(right=(start.right+dx).coerceIn(start.left+.02f,1f),top=(start.top+dy).coerceIn(0f,start.bottom-.02f))
                    5->start.copy(right=(start.right+dx).coerceIn(start.left+.02f,1f),bottom=(start.bottom+dy).coerceIn(start.top+.02f,1f))
                    else->start.copy(left=(start.left+dx).coerceIn(0f,start.right-.02f),bottom=(start.bottom+dy).coerceIn(start.top+.02f,1f))
                }
                updateCrop(normalizedCrop(updated))
                return true
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->{
                parent?.requestDisallowInterceptTouchEvent(false)
                if(dragMode!=0)onSpecChanged?.invoke()
                dragMode=0;cropStart=null
                return true
            }
        }
        return true
    }

    private fun touchDraw(event:MotionEvent):Boolean{
        updateImageRect()
        if(imageRect.isEmpty())return false
        when(event.actionMasked){
            MotionEvent.ACTION_DOWN->{
                if(!imageRect.contains(event.x,event.y))return false
                parent?.requestDisallowInterceptTouchEvent(true)
                drawingPoints=mutableListOf(normalizedPoint(event.x,event.y))
                currentStroke=PandoraEditStroke(drawColor,drawWidth,emptyList())
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE->{
                if(currentStroke==null)return false
                val point=normalizedPoint(event.x,event.y)
                val previous=drawingPoints.last()
                if(abs(point.x-previous.x)+abs(point.y-previous.y)<.002f)return true
                if(currentSpec.strokes.sumOf{it.points.size}+drawingPoints.size<20000)drawingPoints.add(point)
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->{
                parent?.requestDisallowInterceptTouchEvent(false)
                val stroke=currentStroke?.copy(points=drawingPoints.toList())
                currentStroke=null;drawingPoints.clear()
                if(event.actionMasked==MotionEvent.ACTION_UP&&stroke!=null&&currentSpec.strokes.size<200&&currentSpec.strokes.sumOf{it.points.size}+stroke.points.size<=20000){
                    spec=currentSpec.copy(strokes=currentSpec.strokes+stroke)
                }else render()
                onSpecChanged?.invoke()
                return true
            }
        }
        return true
    }

    private fun touchView(event:MotionEvent):Boolean{
        scaling.onTouchEvent(event)
        when(event.actionMasked){
            MotionEvent.ACTION_DOWN->{
                panStartX=event.x;panStartY=event.y;parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE->{
                if(event.pointerCount==1&&viewScale>1f){
                    viewDx+=event.x-panStartX;viewDy+=event.y-panStartY;clampView();invalidate()
                }
                panStartX=event.x;panStartY=event.y
            }
            MotionEvent.ACTION_POINTER_UP->{panStartX=event.x;panStartY=event.y}
            MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->parent?.requestDisallowInterceptTouchEvent(false)
        }
        return true
    }

    override fun onTouchEvent(event:MotionEvent):Boolean=when(tool){
        Tool.CROP->touchCrop(event)
        Tool.DRAW->touchDraw(event)
        Tool.NONE->touchView(event)
    }
}
