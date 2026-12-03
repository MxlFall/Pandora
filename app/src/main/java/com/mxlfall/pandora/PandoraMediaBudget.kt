package com.mxlfall.pandora

/** Per-process budgets based on Android's application heap class, not device RAM. */
internal object PandoraMediaBudget {
    val diskThumbnailLimitsMb = listOf(0, 32, 64, 128, 256)
    fun thumbnailLimitMb(value: Int): Int = if (value in diskThumbnailLimitsMb) value else 64
    fun thumbnailDiskBytes(value: Int): Long = thumbnailLimitMb(value) * 1024L * 1024L
    fun archiveThumbnailBytes(memoryClass: Int, lowRam: Boolean): Int =
        if (low(memoryClass,lowRam)) 4*1024*1024 else 8*1024*1024
    fun low(memoryClass:Int,lowRam:Boolean)=lowRam||memoryClass<=192
    fun thumbnailBytes(memoryClass:Int,lowRam:Boolean)=if(low(memoryClass,lowRam))8*1024*1024 else 16*1024*1024
    fun previewBytes(memoryClass:Int,lowRam:Boolean)=if(low(memoryClass,lowRam))4*1024*1024 else 8*1024*1024
    fun nextImageBytes(memoryClass:Int,lowRam:Boolean)=if(low(memoryClass,lowRam))4*1024*1024 else 12*1024*1024
    fun imagePixels(memoryClass:Int,lowRam:Boolean)=if(low(memoryClass,lowRam))6_000_000.0 else 12_000_000.0
    fun documentPixels(memoryClass:Int,lowRam:Boolean)=if(low(memoryClass,lowRam))2_000_000L else 3_000_000L
    fun adjacentBytes(memoryClass:Int,lowRam:Boolean)=if(low(memoryClass,lowRam))12L*1024*1024 else 24L*1024*1024
}
