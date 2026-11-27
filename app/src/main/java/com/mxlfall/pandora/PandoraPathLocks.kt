package com.mxlfall.pandora

/** Reject overlapping mutations rather than blocking the fast-operation worker.
 * Claims use canonical paths, including descendants. Destination directories
 * are claimed conservatively to avoid races over duplicate names.
 */
internal class PandoraPathLocks {
    private val active=mutableSetOf<String>()
    @Synchronized private fun acquire(paths:Set<String>){
        require(paths.none{p->active.any{a->PandoraPathPolicy.isInside(a,p)||PandoraPathPolicy.isInside(p,a)}}){
            "Outra operação usa este arquivo ou pasta. Tente novamente após concluí-la."
        }
        active.addAll(paths)
    }
    @Synchronized private fun release(paths:Set<String>){active.removeAll(paths)}
    fun <T> withPaths(paths:List<String>,block:()->T):T{
        val keys=paths.toSet()
        acquire(keys)
        try{return block()}finally{release(keys)}
    }
}
