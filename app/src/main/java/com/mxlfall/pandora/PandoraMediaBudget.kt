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
    fun regionPixels(memoryClass:Int,lowRam:Boolean):Long=if(low(memoryClass,lowRam))1_250_000L else 2_500_000L
    /** Power-of-two region sampling: bound decoded pixels even for extreme aspect ratios. */
    fun regionSample(width:Int,height:Int,budget:Long):Int{
        require(width>0&&height>0&&budget>0)
        var sample=1
        while(((width.toLong()+sample-1)/sample)*((height.toLong()+sample-1)/sample)>budget){
            if(sample>=1 shl 30)return Int.MAX_VALUE
            sample*=2
        }
        return sample
    }
    fun imagePixels(memoryClass:Int,lowRam:Boolean)=if(low(memoryClass,lowRam))6_000_000.0 else 12_000_000.0
    fun documentPixels(memoryClass:Int,lowRam:Boolean)=if(low(memoryClass,lowRam))2_000_000L else 3_000_000L
    fun adjacentBytes(memoryClass:Int,lowRam:Boolean)=if(low(memoryClass,lowRam))12L*1024*1024 else 24L*1024*1024
}
