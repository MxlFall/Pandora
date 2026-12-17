package com.mxlfall.pandora

/** Queue positions use the player's current timeline, not the original session list. */
internal object PandoraMusicQueue {
    fun nextPosition(selected:Int,current:Int,count:Int):Int? {
        require(count>0 && selected in 0 until count && current in 0 until count)
        if(selected==current || selected==current+1)return null
        return if(selected<current)current else current+1
    }
}
