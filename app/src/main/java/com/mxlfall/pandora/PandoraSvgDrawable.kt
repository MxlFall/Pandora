package com.mxlfall.pandora

import android.graphics.drawable.PictureDrawable
import com.caverock.androidsvg.SVG
import java.io.File
import kotlin.math.*

/** Preserve vector drawing commands; the zoom matrix scales paths rather than
 * magnifying a reduced bitmap. Use bounded intrinsic dimensions only to keep
 * layout and legacy raster-export budgets safe. No external SVG resources. */
internal object PandoraSvgDrawable {
    fun open(file:File,budget:Double):PictureDrawable{
        require(budget.isFinite()&&budget>0)
        val svg=SVG.getFromInputStream(PandoraSvgPreview.sanitized(file).inputStream())
        var w=svg.documentWidth;var h=svg.documentHeight
        if(!w.isFinite()||w<=0||!h.isFinite()||h<=0){
            val box=svg.documentViewBox;w=box?.width()?:1024f;h=box?.height()?:1024f
        }
        require(w.isFinite()&&h.isFinite()&&w>0&&h>0){"Dimensões SVG inválidas."}
        val factor=minOf(1.0,3072.0/max(w,h),sqrt(budget/(w.toDouble()*h)))
        val width=max(1,(w*factor).toInt());val height=max(1,(h*factor).toInt())
        return PictureDrawable(svg.renderToPicture(width,height))
    }
}
