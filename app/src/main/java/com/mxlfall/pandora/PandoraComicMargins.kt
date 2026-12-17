package com.mxlfall.pandora

/** Conservative white-border trimming, restricted to the outer eighth of a page.
 * Fully white or ambiguous sides are left intact. A small safety margin is retained. */
internal object PandoraComicMargins {
    data class Crop(val left:Int,val top:Int,val right:Int,val bottom:Int)
    fun white(pixel:Int):Boolean =
        (pixel ushr 24)>=250 && ((pixel ushr 16) and 255)>=248 &&
        ((pixel ushr 8) and 255)>=248 && (pixel and 255)>=248

    fun find(width:Int,height:Int,whiteRow:(Int)->Boolean,whiteColumn:(Int)->Boolean):Crop? {
        if(width<32||height<32)return null
        fun margin(size:Int,blank:(Int)->Boolean):Int{
            val limit=size/8
            var n=0
            while(n<limit&&blank(n))n++
            // A very broad white area may be part of the drawing; do not cut it.
            return if(n==limit)0 else (n-2).coerceAtLeast(0)
        }
        val top=margin(height,whiteRow)
        val bottom=margin(height){whiteRow(height-1-it)}
        val left=margin(width,whiteColumn)
        val right=margin(width){whiteColumn(width-1-it)}
        if(top+bottom+left+right==0)return null
        return Crop(left,top,width-right,height-bottom)
    }
}
