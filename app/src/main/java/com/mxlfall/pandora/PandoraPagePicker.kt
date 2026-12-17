package com.mxlfall.pandora

internal object PandoraPagePicker {
    const val BATCH=9L
    fun start(page:Long,count:Long):Long {
        require(count>0)
        return page.coerceIn(0,count-1)/BATCH*BATCH
    }
    fun end(start:Long,count:Long)=minOf(count,start+BATCH)
}
