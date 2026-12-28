package com.mxlfall.pandora

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.ImageDecoder
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal data class PandoraEditPoint(val x:Float,val y:Float)
internal data class PandoraEditStroke(val color:Int,val width:Float,val points:List<PandoraEditPoint>)
internal data class PandoraEditText(val value:String,val color:Int=0xffffffff.toInt(),val size:Float=0.08f,val x:Float=0.5f,val y:Float=0.5f)
internal data class PandoraEditSticker(val kind:String="circle",val color:Int=0xffc6a45e.toInt(),val x:Float=0.5f,val y:Float=0.5f,val scale:Float=0.2f)
internal data class PandoraEditOverlay(val path:String,val x:Float=0.5f,val y:Float=0.5f,val scale:Float=0.25f,val opacity:Int=100)
internal data class PandoraEditCrop(val left:Float,val top:Float,val right:Float,val bottom:Float)
internal data class PandoraEditRect(val left:Int,val top:Int,val right:Int,val bottom:Int){
    val width get()=right-left
    val height get()=bottom-top
}
internal data class PandoraImageEditSpec(
    val rotation:Int=0,
    val flipHorizontal:Boolean=false,
    val flipVertical:Boolean=false,
    val crop:PandoraEditCrop?=null,
    val filter:String="none",
    val brightness:Int=0,
    val contrast:Int=0,
    val saturation:Int=100,
    val strokes:List<PandoraEditStroke> = emptyList(),
    val resizeWidth:Int?=null,
    val resizeHeight:Int?=null,
    val keepAspectRatio:Boolean=true,
    val focus:Int=0,
    val text:PandoraEditText?=null,
    val sticker:PandoraEditSticker?=null,
    val overlay:PandoraEditOverlay?=null,
    val straighten:Int=0
)

internal object PandoraImageEditorEngine {
    val filters=setOf("none","gray","sepia","cold","warm","soft","contrast")
    private val rotations=setOf(0,90,180,270)
    private val stickerKinds=setOf("circle","star","heart")

    fun validate(spec:PandoraImageEditSpec){
        require(spec.rotation in rotations&&spec.straighten in -45..45){"Rotação inválida."}
        require(spec.filter in filters){"Filtro inválido."}
        PandoraImageEdit.checkColor(spec.brightness,spec.contrast,spec.saturation)
        spec.crop?.let{crop->
            require(crop.left.isFinite()&&crop.top.isFinite()&&crop.right.isFinite()&&crop.bottom.isFinite())
            require(crop.left>=0f&&crop.top>=0f&&crop.right<=1f&&crop.bottom<=1f&&crop.left<crop.right&&crop.top<crop.bottom){"Recorte inválido."}
        }
        require(spec.strokes.size<=200){"Quantidade de traços excessiva."}
        require(spec.strokes.sumOf{it.points.size}<=20000){"Quantidade de pontos de desenho excessiva."}
        for(stroke in spec.strokes){
            require(stroke.width.isFinite()&&stroke.width in 0.001f..0.2f){"Espessura de desenho inválida."}
            require(stroke.points.isNotEmpty()&&stroke.points.size<=5000){"Traçado de desenho inválido."}
            require(stroke.points.all{point->point.x.isFinite()&&point.y.isFinite()&&point.x in 0f..1f&&point.y in 0f..1f}){"Ponto de desenho inválido."}
        }
        spec.resizeWidth?.let{require(it in 1..4096){"Largura inválida."}}
        spec.resizeHeight?.let{require(it in 1..4096){"Altura inválida."}}
        require(spec.focus in 0..100){"Intensidade de foco inválida."}
        spec.text?.let{text->
            require(text.value.isNotBlank()&&text.value.length<=280&&!text.value.contains('\u0000')&&!text.value.contains('\n')&&!text.value.contains('\r')){"Texto inválido."}
            require(text.size.isFinite()&&text.size in 0.01f..0.5f){"Tamanho do texto inválido."}
            require(text.x in 0f..1f&&text.y in 0f..1f){"Posição do texto inválida."}
        }
        spec.sticker?.let{sticker->
            require(sticker.kind in stickerKinds){"Adesivo inválido."}
            require(sticker.x in 0f..1f&&sticker.y in 0f..1f&&sticker.scale.isFinite()&&sticker.scale in 0.02f..1f){"Propriedades do adesivo inválidas."}
        }
        spec.overlay?.let{overlay->
            require(overlay.path.isNotBlank()&&overlay.path.length<=4096&&!overlay.path.contains('\u0000')){"Caminho da sobreposição inválido."}
            require(overlay.x in 0f..1f&&overlay.y in 0f..1f&&overlay.scale.isFinite()&&overlay.scale in 0.02f..1f&&overlay.opacity in 0..100){"Propriedades da sobreposição inválidas."}
        }
    }

    fun transformedSize(width:Int,height:Int,rotation:Int):Pair<Int,Int>{
        require(width>0&&height>0&&rotation in rotations){"Dimensões inválidas."}
        return if(rotation==90||rotation==270)height to width else width to height
    }

    fun cropPixels(width:Int,height:Int,crop:PandoraEditCrop?):PandoraEditRect{
        require(width>0&&height>0){"Dimensões inválidas."}
        val value=crop?:PandoraEditCrop(0f,0f,1f,1f)
        require(value.left.isFinite()&&value.top.isFinite()&&value.right.isFinite()&&value.bottom.isFinite())
        require(value.left>=0f&&value.top>=0f&&value.right<=1f&&value.bottom<=1f&&value.left<value.right&&value.top<value.bottom){"Recorte inválido."}
        val left=(value.left*width).roundToInt().coerceIn(0,width-1)
        val top=(value.top*height).roundToInt().coerceIn(0,height-1)
        val right=(value.right*width).roundToInt().coerceIn(left+1,width)
        val bottom=(value.bottom*height).roundToInt().coerceIn(top+1,height)
        return PandoraEditRect(left,top,right,bottom)
    }

    fun rotateCrop(crop:PandoraEditCrop?,quarters:Int):PandoraEditCrop?{
        val initial=crop?:return null
        var value:PandoraEditCrop=initial
        repeat((quarters%4+4)%4){
            value=PandoraEditCrop(1f-value.bottom,value.left,1f-value.top,value.right)
        }
        return value
    }

    fun flipCrop(crop:PandoraEditCrop?,horizontal:Boolean,vertical:Boolean):PandoraEditCrop?{
        val initial=crop?:return null
        var value:PandoraEditCrop=initial
        if(horizontal)value=value.copy(left=1f-value.right,right=1f-value.left)
        if(vertical)value=value.copy(top=1f-value.bottom,bottom=1f-value.top)
        return value
    }

    fun restoreCrop(crop:PandoraEditCrop?,rotation:Int,horizontal:Boolean,vertical:Boolean):PandoraEditCrop?{
        val unflipped=flipCrop(crop,horizontal,vertical)?:return null
        return rotateCrop(unflipped,-rotation/90)
    }

    fun resolveResize(width:Int,height:Int,requestedWidth:Int?,requestedHeight:Int?,keepAspectRatio:Boolean):Pair<Int,Int>{
        require(width>0&&height>0){"Dimensões inválidas."}
        requestedWidth?.let{require(it in 1..4096){"Largura inválida."}}
        requestedHeight?.let{require(it in 1..4096){"Altura inválida."}}
        if(!keepAspectRatio)return (requestedWidth?:width) to (requestedHeight?:height)
        return when{
            requestedWidth!=null->requestedWidth to max(1,(requestedWidth.toDouble()*height/width).roundToInt())
            requestedHeight!=null->max(1,(requestedHeight.toDouble()*width/height).roundToInt()) to requestedHeight
            else->width to height
        }
    }

    fun outputSize(width:Int,height:Int,spec:PandoraImageEditSpec,previewLimit:Int=0):Pair<Int,Int>{
        validate(spec)
        require(previewLimit==0||previewLimit in 128..4096){"Limite de prévia inválido."}
        val transformed=transformedSize(width,height,spec.rotation)
        val crop=cropPixels(transformed.first,transformed.second,spec.crop)
        val resized=resolveResize(crop.width,crop.height,spec.resizeWidth,spec.resizeHeight,spec.keepAspectRatio)
        return if(previewLimit>0)PandoraImageEdit.fit(resized.first,resized.second,previewLimit) else resized
    }

    fun fitPixelBudget(width:Int,height:Int,maxPixels:Long):Pair<Int,Int>{
        require(width>0&&height>0&&maxPixels>0){"Orçamento inválido."}
        val scale=minOf(1.0,sqrt(maxPixels.toDouble()/(width.toDouble()*height)))
        var fittedWidth=max(1,(width*scale).toInt())
        var fittedHeight=max(1,(height*scale).toInt())
        while(fittedWidth.toLong()*fittedHeight.toLong()>maxPixels){
            if(fittedWidth>=fittedHeight&&fittedWidth>1)fittedWidth--
            else if(fittedHeight>1)fittedHeight--
            else break
        }
        require(fittedWidth.toLong()*fittedHeight.toLong()<=maxPixels){"Não foi possível limitar a imagem."}
        return fittedWidth to fittedHeight
    }

    private fun adjustmentMatrix(brightness:Int,contrast:Int,saturation:Int):ColorMatrix{
        PandoraImageEdit.checkColor(brightness,contrast,saturation)
        val factor=1f+contrast/100f
        val offset=128f*(1f-factor)+brightness*2.55f
        return ColorMatrix().apply{
            setSaturation(saturation/100f)
            postConcat(ColorMatrix(floatArrayOf(factor,0f,0f,0f,offset,0f,factor,0f,0f,offset,0f,0f,factor,0f,offset,0f,0f,0f,1f,0f)))
        }
    }

    private fun composedColorFilter(spec:PandoraImageEditSpec):ColorMatrixColorFilter{
        val matrix=when(spec.filter){
            "gray"->ColorMatrix().apply{setSaturation(0f)}
            "sepia"->ColorMatrix(floatArrayOf(0.393f,0.769f,0.189f,0f,0f,0.349f,0.686f,0.168f,0f,0f,0.272f,0.534f,0.131f,0f,0f,0f,0f,0f,1f,0f))
            "cold"->ColorMatrix(floatArrayOf(0.90f,0f,0f,0f,0f,0f,1f,0f,0f,0f,0f,0f,1.15f,0f,0f,0f,0f,0f,1f,0f))
            "warm"->ColorMatrix(floatArrayOf(1.15f,0f,0f,0f,0f,0f,1f,0f,0f,0f,0f,0f,0.85f,0f,0f,0f,0f,0f,1f,0f))
            "soft"->ColorMatrix().apply{setSaturation(0.80f);postConcat(ColorMatrix(floatArrayOf(0.90f,0f,0f,0f,12.8f,0f,0.90f,0f,0f,12.8f,0f,0f,0.90f,0f,12.8f,0f,0f,0f,1f,0f)))}
            "contrast"->ColorMatrix(floatArrayOf(1.25f,0f,0f,0f,-32f,0f,1.25f,0f,0f,-32f,0f,0f,1.25f,0f,-32f,0f,0f,0f,1f,0f))
            else->ColorMatrix()
        }
        matrix.postConcat(adjustmentMatrix(spec.brightness,spec.contrast,spec.saturation))
        return ColorMatrixColorFilter(matrix)
    }

    private fun drawStrokes(canvas:Canvas,width:Int,height:Int,strokes:List<PandoraEditStroke>){
        if(strokes.isEmpty())return
        val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{
            style=Paint.Style.STROKE
            strokeCap=Paint.Cap.ROUND
            strokeJoin=Paint.Join.ROUND
        }
        for(stroke in strokes){
            paint.color=stroke.color
            paint.strokeWidth=(stroke.width*width).coerceAtLeast(1f)
            if(stroke.points.size==1){
                val point=stroke.points.first()
                canvas.drawPoint(point.x*width,point.y*height,paint)
                continue
            }
            val path=Path()
            stroke.points.forEachIndexed{index,point->
                val x=point.x*width;val y=point.y*height
                if(index==0)path.moveTo(x,y)else path.lineTo(x,y)
            }
            canvas.drawPath(path,paint)
        }
    }

    private fun drawFocus(canvas:Canvas,width:Int,height:Int,intensity:Int){
        if(intensity<=0)return
        val alpha=(intensity*1.8f).roundToInt().coerceIn(0,180)
        val shader=RadialGradient(width/2f,height/2f,max(width,height)*0.75f,
            intArrayOf(Color.TRANSPARENT,Color.argb(alpha,0,0,0)),floatArrayOf(0.35f,1f),Shader.TileMode.CLAMP)
        canvas.drawRect(0f,0f,width.toFloat(),height.toFloat(),Paint().apply{
            this.shader=shader;xfermode=PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        })
    }
    private fun drawText(canvas:Canvas,width:Int,height:Int,text:PandoraEditText){
        var size=min(width,height)*text.size
        val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{
            color=text.color;textAlign=Paint.Align.CENTER;typeface=Typeface.DEFAULT_BOLD
            setShadowLayer(2f,1f,1f,0x80000000.toInt())
        }
        paint.textSize=size
        val measured=paint.measureText(text.value)
        val available=width*0.9f
        if(measured>available&&measured>0f){size*=available/measured;paint.textSize=size}
        canvas.drawText(text.value,text.x*width,text.y*height,paint)
    }
    private fun stickerPath(sticker:PandoraEditSticker,width:Int,height:Int):Path{
        val x=sticker.x*width;val y=sticker.y*height;val radius=min(width,height)*sticker.scale/2f
        val path=Path()
        when(sticker.kind){
            "star"->{
                for(index in 0 until 10){
                    val angle=-Math.PI/2+index*Math.PI/5
                    val distance=if(index%2==0)radius else radius*0.45f
                    val px=(x+cos(angle)*distance).toFloat();val py=(y+sin(angle)*distance).toFloat()
                    if(index==0)path.moveTo(px,py)else path.lineTo(px,py)
                }
                path.close()
            }
            "heart"->{
                path.moveTo(x,y+radius*0.85f)
                path.cubicTo(x-radius*1.2f,y+radius*0.1f,x-radius*0.9f,y-radius*0.9f,x,y-radius*0.25f)
                path.cubicTo(x+radius*0.9f,y-radius*0.9f,x+radius*1.2f,y+radius*0.1f,x,y+radius*0.85f)
                path.close()
            }
            else->path.addCircle(x,y,radius,Path.Direction.CW)
        }
        return path
    }
    private fun drawSticker(canvas:Canvas,width:Int,height:Int,sticker:PandoraEditSticker){
        val path=stickerPath(sticker,width,height)
        canvas.drawPath(path,Paint(Paint.ANTI_ALIAS_FLAG).apply{color=sticker.color;style=Paint.Style.FILL})
        val radius=min(width,height)*sticker.scale/2f
        canvas.drawPath(path,Paint(Paint.ANTI_ALIAS_FLAG).apply{color=0x66ffffff;style=Paint.Style.STROKE;strokeWidth=max(1f,radius*0.06f)})
    }

    private fun drawOverlay(canvas:Canvas,width:Int,height:Int,overlay:PandoraEditOverlay,bitmap:Bitmap){
        require(!bitmap.isRecycled&&bitmap.width>0&&bitmap.height>0){"Sobreposição indisponível."}
        val scale=min(width*overlay.scale/bitmap.width,height*overlay.scale/bitmap.height)
        val overlayWidth=(bitmap.width*scale).roundToInt().coerceAtLeast(1)
        val overlayHeight=(bitmap.height*scale).roundToInt().coerceAtLeast(1)
        val left=(overlay.x*width-overlayWidth/2f).roundToInt()
        val top=(overlay.y*height-overlayHeight/2f).roundToInt()
        val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply{alpha=overlay.opacity*255/100}
        canvas.drawBitmap(bitmap,null,RectF(left.toFloat(),top.toFloat(),(left+overlayWidth).toFloat(),(top+overlayHeight).toFloat()),paint)
    }

    fun render(source:Bitmap,spec:PandoraImageEditSpec,previewLimit:Int=0,maxPixels:Long=Long.MAX_VALUE,overlay:Bitmap?=null):Bitmap{
        require(!source.isRecycled&&maxPixels>0){"Imagem indisponível."}
        if(spec.overlay!=null)require(overlay!=null&&!overlay.isRecycled){"Sobreposição indisponível."}
        val (outputWidth,outputHeight)=outputSize(source.width,source.height,spec,previewLimit)
        require(outputWidth.toLong()*outputHeight.toLong()<=maxPixels){"Imagem acima do limite de memória deste aparelho."}
        val output=Bitmap.createBitmap(outputWidth,outputHeight,Bitmap.Config.ARGB_8888)
        try{
            val canvas=Canvas(output)
            val matrix=Matrix()
            val centerX=source.width/2f;val centerY=source.height/2f
            matrix.setRotate(spec.rotation.toFloat(),centerX,centerY)
            if(spec.flipHorizontal||spec.flipVertical){
                matrix.postScale(if(spec.flipHorizontal)-1f else 1f,if(spec.flipVertical)-1f else 1f,centerX,centerY)
            }
            val bounds=RectF(0f,0f,source.width.toFloat(),source.height.toFloat())
            matrix.mapRect(bounds)
            matrix.postTranslate(-bounds.left,-bounds.top)
            val transformed=transformedSize(source.width,source.height,spec.rotation)
            // Fine rotation in the oriented image frame; expand just enough to
            // keep the original rectangular crop covered without black wedges.
            if(spec.straighten!=0){
                val radians=Math.toRadians(kotlin.math.abs(spec.straighten).toDouble())
                val tw=transformed.first.toDouble();val th=transformed.second.toDouble()
                val zoom=maxOf((tw*cos(radians)+th*sin(radians))/tw,(th*cos(radians)+tw*sin(radians))/th).toFloat()
                val cx=transformed.first/2f;val cy=transformed.second/2f
                matrix.postRotate(spec.straighten.toFloat(),cx,cy)
                matrix.postScale(zoom,zoom,cx,cy)
            }
            val crop=cropPixels(transformed.first,transformed.second,spec.crop)
            matrix.postTranslate(-crop.left.toFloat(),-crop.top.toFloat())
            matrix.postScale(outputWidth.toFloat()/crop.width,outputHeight.toFloat()/crop.height)
            val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply{colorFilter=composedColorFilter(spec)}
            canvas.drawBitmap(source,matrix,paint)
            drawFocus(canvas,outputWidth,outputHeight,spec.focus)
            spec.overlay?.let{drawOverlay(canvas,outputWidth,outputHeight,it,overlay!!)}
            drawStrokes(canvas,outputWidth,outputHeight,spec.strokes)
            spec.text?.let{drawText(canvas,outputWidth,outputHeight,it)}
            spec.sticker?.let{drawSticker(canvas,outputWidth,outputHeight,it)}
            return output
        }catch(error:Throwable){
            output.recycle()
            throw error
        }
    }

    private fun decode(source:File,maxPixels:Long):Bitmap=ImageDecoder.decodeBitmap(ImageDecoder.createSource(source)){decoder,info,_->
        require(!info.isAnimated){"Imagens animadas não são editadas."}
        decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
        val (width,height)=fitPixelBudget(info.size.width,info.size.height,maxPixels)
        if(width!=info.size.width||height!=info.size.height)decoder.setTargetSize(width,height)
    }

    private fun decodeOverlay(file:File,maxPixels:Long):Bitmap{
        require(file.isFile&&file.canRead()&&!Files.isSymbolicLink(file.toPath())&&file.length() in 1..16L*1024*1024){"Sobreposição inacessível ou grande demais."}
        val budget=minOf(4_000_000L,(maxPixels/4).coerceAtLeast(128_000L))
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)){decoder,info,_->
            require(!info.isAnimated){"Imagens animadas não são aceitas como sobreposição."}
            decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
            val(width,height)=fitPixelBudget(info.size.width,info.size.height,budget)
            if(width!=info.size.width||height!=info.size.height)decoder.setTargetSize(width,height)
        }
    }

    private fun metadataTags():List<String> = listOf(
        android.media.ExifInterface.TAG_DATETIME,
        android.media.ExifInterface.TAG_DATETIME_ORIGINAL,
        android.media.ExifInterface.TAG_DATETIME_DIGITIZED,
        android.media.ExifInterface.TAG_MAKE,
        android.media.ExifInterface.TAG_MODEL,
        android.media.ExifInterface.TAG_IMAGE_DESCRIPTION,
        android.media.ExifInterface.TAG_USER_COMMENT,
        android.media.ExifInterface.TAG_COPYRIGHT,
        android.media.ExifInterface.TAG_ARTIST,
        android.media.ExifInterface.TAG_GPS_LATITUDE,
        android.media.ExifInterface.TAG_GPS_LATITUDE_REF,
        android.media.ExifInterface.TAG_GPS_LONGITUDE,
        android.media.ExifInterface.TAG_GPS_LONGITUDE_REF,
        android.media.ExifInterface.TAG_GPS_ALTITUDE,
        android.media.ExifInterface.TAG_GPS_ALTITUDE_REF
    )

    private fun copyMetadata(source:File,target:File){
        val input=android.media.ExifInterface(source.absolutePath)
        val output=android.media.ExifInterface(target.absolutePath)
        for(tag in metadataTags())input.getAttribute(tag)?.let{output.setAttribute(tag,it)}
        output.saveAttributes()
    }

    fun applyComposed(source:File,folder:File,spec:PandoraImageEditSpec,ext:String,quality:Int,maxPixels:Long):File{
        validate(spec)
        require(ext in setOf("png","jpg")&&quality in 1..100&&maxPixels>0){"Configuração inválida."}
        require(source.isFile&&source.canRead()&&!Files.isSymbolicLink(source.toPath())&&source.extension.lowercase() in PandoraImageEdit.supported){"Formato de origem não suportado."}
        require(folder.isDirectory&&folder.canWrite()){"Pasta de saída indisponível."}
        val length=source.length();val modified=source.lastModified()
        PandoraOperation.item(source.name,length)
        val decoded=decode(source,maxPixels)
        var overlayBitmap:Bitmap?=null
        var output:Bitmap?=null
        var flattened:Bitmap?=null
        val temp=File(folder,".pandora-edit-"+UUID.randomUUID()+".part")
        try{
            overlayBitmap=spec.overlay?.let{decodeOverlay(File(it.path),maxPixels)}
            val rendered=render(decoded,spec,maxPixels=maxPixels,overlay=overlayBitmap)
            output=rendered
            val final=if(ext=="jpg"&&rendered.hasAlpha()){
                Bitmap.createBitmap(rendered.width,rendered.height,Bitmap.Config.ARGB_8888).also{flat->
                    flattened=flat
                    Canvas(flat).apply{drawColor(android.graphics.Color.WHITE);drawBitmap(rendered,0f,0f,null)}
                }
            }else rendered
            PandoraStorageErrors.requireSpace(folder,final.width.toLong()*final.height*4+65536)
            temp.outputStream().use{out->
                require(final.compress(if(ext=="jpg")Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG,quality,out)){"Falha ao codificar imagem."}
                out.fd.sync()
            }
            val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            BitmapFactory.decodeFile(temp.absolutePath,bounds)
            require(temp.length()>0&&bounds.outWidth==final.width&&bounds.outHeight==final.height){"Imagem de saída inválida."}
            PandoraOperation.check()
            require(source.length()==length&&source.lastModified()==modified){"Origem alterada durante a edição."}
            val name=PandoraConflictNames.fit(source.nameWithoutExtension,"_editada.$ext")
            var target=File(folder,PandoraPathPolicy.validateSegment(name))
            for(i in 1..10000){if(!target.exists())break;target=File(folder,PandoraConflictNames.candidate(name,false,i))}
            require(!target.exists()){"Não foi possível escolher nome de saída."}
            Files.move(temp.toPath(),target.toPath())
            runCatching{copyMetadata(source,target)}
            return target
        }finally{
            temp.delete()
            flattened?.recycle()
            output?.recycle()
            overlayBitmap?.recycle()
            decoded.recycle()
        }
    }
}
