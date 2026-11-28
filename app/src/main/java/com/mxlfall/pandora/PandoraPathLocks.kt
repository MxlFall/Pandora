package com.mxlfall.pandora

/** Shared readers, exclusive writers; overlapping ancestor/descendant claims
 * conflict only when at least one claim writes. Same-thread nesting is safe. */
internal class PandoraPathLocks {
    private data class Claim(val path:String,val owner:Thread,val write:Boolean)
    private val active=mutableListOf<Claim>()
    @Synchronized private fun acquire(claims:List<Claim>){
        require(claims.none{p->active.any{a->a.owner!==p.owner&&(a.write||p.write)&&
            (PandoraPathPolicy.isInside(a.path,p.path)||PandoraPathPolicy.isInside(p.path,a.path))}}){
            "Outra operação está modificando este arquivo ou pasta, ou precisa de acesso exclusivo. Tente novamente após concluí-la."
        }
        active.addAll(claims)
    }
    @Synchronized private fun release(claims:List<Claim>){
        claims.forEach{active.remove(it)}
    }
    fun <T> withAccess(reads:List<String>,writes:List<String>,block:()->T):T{
        val owner=Thread.currentThread()
        val claims=reads.distinct().map{Claim(it,owner,false)}+writes.distinct().map{Claim(it,owner,true)}
        acquire(claims)
        try{return block()}finally{release(claims)}
    }
    fun <T> withPaths(paths:List<String>,block:()->T):T=withAccess(emptyList(),paths,block)
    fun <T> withReadPaths(paths:List<String>,block:()->T):T=withAccess(paths,emptyList(),block)
}
