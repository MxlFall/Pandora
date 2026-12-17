package com.mxlfall.pandora

/** Cover remains single; subsequent spreads contain physical pages 2–3, 4–5, etc. */
internal object PandoraComicSpread {
    fun anchor(page:Long,dual:Boolean):Long=if(dual&&page>0&&page%2L==0L)page-1 else page
    fun last(page:Long,count:Long,dual:Boolean):Long =
        if(dual&&page>0)minOf(page+1,count-1)else page
    fun step(page:Long,direction:Int,dual:Boolean):Long {
        require(direction==1||direction== -1)
        if(!dual)return page+direction
        return if(direction>0){if(page==0L)1 else page+2}
        else if(page==1L)0 else if(page==0L)-1 else page-2
    }
}
