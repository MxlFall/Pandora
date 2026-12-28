package com.mxlfall.pandora

import android.system.Os
import java.io.File

/** Emulated shared storage uses Android's symlink-free external-storage view.
 * Require the same real mounted device as well as the same emulated user root.
 * Unknown filesystems keep the strict recursive validation / verified fallback. */
internal object PandoraSharedVolume {
    private val emulated=Regex("^/storage/emulated/([0-9]+)(/|$)")
    fun sameEmulatedMount(source:File,destination:File):Boolean = detector()(source,destination)

    /** Load the mount table once per user operation rather than once per file. */
    fun detector():(File,File)->Boolean {
        val mounts by lazy {
            File("/proc/self/mountinfo").readLines().mapNotNull { line ->
                val fields = line.substringBefore(" - ").split(' ')
                val fs = line.substringAfter(" - ", "").substringBefore(' ')
                if (fields.size < 6) null else Triple(fields[0],fields[4],fs)
            }
        }
        fun mount(path:String) = mounts.filter { (_, point, _) ->
            path == point || path.startsWith(point.trimEnd('/') + "/")
        }.maxByOrNull { it.second.length }
        return check@{source,destination->
            runCatching {
                val a=source.canonicalPath
                val b=destination.canonicalPath
                val owner=emulated.find(a)?.groupValues?.get(1) ?: return@check false
                if(emulated.find(b)?.groupValues?.get(1)!=owner)return@check false
                val first=mount(a) ?: return@check false
                val second=mount(b) ?: return@check false
                first.first==second.first && first.third in setOf("fuse","sdcardfs","esdfs") &&
                    Os.stat(a).st_dev==Os.stat(b).st_dev
            }.getOrDefault(false)
        }
    }
}
