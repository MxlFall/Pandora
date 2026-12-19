package com.mxlfall.pandora

/** Append-only catalogue pages owned by one scan generation.
 * A release is terminal, including for a worker holding an older reference.
 * Serialisation is outside the lock; consumers get a bounded independent page.
 */
internal class PandoraIndexSnapshot<T:Any>(val id:String,private val pageLimit:Int) {
    init { require(pageLimit in 1..512) }
    internal data class Page<T>(val items:List<T>,val next:Int,val available:Int)
    private val rows=ArrayList<T>()
    private var released=false
    @Synchronized fun add(row:T) {
        if(!released)rows.add(row)
    }
    @Synchronized fun page(offset:Int):Page<T>? {
        if(released||offset<0||offset>rows.size)return null
        val end=offset+minOf(pageLimit,rows.size-offset)
        return Page(ArrayList(rows.subList(offset,end)),end,rows.size)
    }
    @Synchronized fun release(){
        released=true
        rows.clear()
        rows.trimToSize()
    }
}
