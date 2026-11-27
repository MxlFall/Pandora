package com.mxlfall.pandora

/** A task may reserve extra destination names on its own thread; other tasks
 * may mutate siblings but never an ancestor/descendant of an active item. */
internal class PandoraPathLocks {
    private val active=mutableMapOf<String,Pair<Thread,Int>>()
    @Synchronized private fun acquire(paths:Set<String>){
        val owner=Thread.currentThread()
        require(paths.none{p->active.any{(a,claim)->claim.first!==owner&&(PandoraPathPolicy.isInside(a,p)||PandoraPathPolicy.isInside(p,a))}}){
            "Outra operação usa este arquivo ou pasta. Tente novamente após concluí-la."
        }
        for(path in paths)active[path]=owner to ((active[path]?.second?:0)+1)
    }
    @Synchronized private fun release(paths:Set<String>){
        for(path in paths){
            val claim=active[path]?:continue
            if(claim.second<=1)active.remove(path)else active[path]=claim.first to claim.second-1
        }
    }
    fun <T> withPaths(paths:List<String>,block:()->T):T{
        val keys=paths.toSet()
        acquire(keys)
        try{return block()}finally{release(keys)}
    }
}
