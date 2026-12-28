package com.mxlfall.pandora

import android.system.Os
import java.io.File

/** Emulated shared storage uses Android's symlink-free external-storage view.
 * Require the same real mounted device as well as the same emulated user root.
 * Unknown filesystems keep the strict recursive validation / verified fallback. */
internal object PandoraSharedVolume {
    fun sameEmulatedMount(source: File, destination: File): Boolean = runCatching {
        val a = source.canonicalPath
        val b = destination.canonicalPath
        val pattern = Regex("^/storage/emulated/([0-9]+)(/|$)")
        val owner = pattern.find(a)?.groupValues?.get(1) ?: return false
        if (pattern.find(b)?.groupValues?.get(1) != owner) return false
        val mounts = File("/proc/self/mountinfo").readLines().mapNotNull { line ->
            val fields = line.substringBefore(" - ").split(' ')
            val fs = line.substringAfter(" - ", "").substringBefore(' ')
            if (fields.size < 6) null else Triple(fields[0],fields[4],fs)
        }
        fun mount(path: String) = mounts.filter { (_, point, _) ->
            path == point || path.startsWith(point.trimEnd('/') + "/")
        }.maxByOrNull { it.second.length }
        val first = mount(a) ?: return false
        val second = mount(b) ?: return false
        first.first == second.first && first.third in setOf("fuse","sdcardfs","esdfs") &&
            Os.stat(a).st_dev == Os.stat(b).st_dev
    }.getOrDefault(false)
}
