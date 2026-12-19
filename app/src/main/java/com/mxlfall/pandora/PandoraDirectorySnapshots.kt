package com.mxlfall.pandora

/** Short-lock storage for directory snapshots. Disk IO always belongs to the
 * caller. Generation checks prevent publication after a roots/lifecycle reset.
 * The idle expiry is renewed per page, not a deadline for an active listing.
 */
internal class PandoraDirectorySnapshots<T:Any>(
    private val maxSnapshots:Int,
    private val idleMillis:Long,
    private val now:()->Long
){
    init { require(maxSnapshots>0&&idleMillis>0) }
    private data class Entry<T>(val value:T,var touched:Long)
    private val entries=LinkedHashMap<String,Entry<T>>()
    private var epoch=0L
    @Synchronized fun generation():Long=epoch
    private fun prune(time:Long){entries.entries.removeAll{time-it.value.touched>=idleMillis}}
    @Synchronized fun publish(generation:Long,id:String,value:T):Boolean{
        if(generation!=epoch)return false
        val time=now()
        prune(time)
        entries.remove(id)
        entries[id]=Entry(value,time)
        while(entries.size>maxSnapshots)entries.remove(entries.keys.first())
        return true
    }
    @Synchronized fun get(id:String):T?{
        val time=now()
        prune(time)
        val entry=entries.remove(id)?:return null
        entry.touched=time
        entries[id]=entry
        return entry.value
    }
    @Synchronized fun finishPage(id:String,expected:T,complete:Boolean):Boolean{
        val entry=entries[id]?:return false
        if(entry.value!==expected)return false
        entries.remove(id)
        if(!complete){entry.touched=now();entries[id]=entry}
        return true
    }
    @Synchronized fun remove(id:String){entries.remove(id)}
    @Synchronized fun clear(){epoch++;entries.clear()}
}
