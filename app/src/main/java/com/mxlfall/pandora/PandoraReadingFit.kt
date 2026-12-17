package com.mxlfall.pandora

internal object PandoraReadingFit {
    const val CONTAIN=0
    const val WIDTH=1
    const val HEIGHT=2
    fun normalize(mode:Int)=mode.coerceIn(CONTAIN,HEIGHT)
    fun scale(viewWidth:Float,viewHeight:Float,imageWidth:Float,imageHeight:Float,mode:Int):Float{
        val x=viewWidth.coerceAtLeast(1f)/imageWidth.coerceAtLeast(1f)
        val y=viewHeight.coerceAtLeast(1f)/imageHeight.coerceAtLeast(1f)
        return when(mode){WIDTH->x;HEIGHT->y;else->minOf(x,y)}.coerceAtLeast(.000001f)
    }
    fun canTurn(viewWidth:Float,viewHeight:Float,imageWidth:Float,imageHeight:Float,mode:Int,vertical:Boolean):Boolean{
        val scale=scale(viewWidth,viewHeight,imageWidth,imageHeight,mode)
        return if(vertical)imageHeight*scale<=viewHeight+1f else imageWidth*scale<=viewWidth+1f
    }
}
