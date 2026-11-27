package com.mxlfall.pandora

import java.io.File

/** Only Android's external-storage provider has the volume:path ID convention.
 * Never treat arbitrary provider IDs or URI paths as filesystem paths. */
internal object PandoraSafPaths {
    const val AUTHORITY="com.android.externalstorage.documents"
    fun scope(root:File,documentId:String):File? {
        val split=documentId.indexOf(':')
        if(split<=0||!documentId.substring(0,split).equals(root.name,true))return null
        val relative=documentId.substring(split+1)
        return runCatching {
            val target=if(relative.isEmpty())root else relative.split('/').fold(root){parent,part->
                File(parent,PandoraPathPolicy.validateSegment(part))
            }
            require(PandoraPathPolicy.isInside(root.canonicalPath,target.canonicalPath))
            target.canonicalFile
        }.getOrNull()
    }
    fun covers(scope:File,target:File):Boolean=PandoraPathPolicy.isInside(scope.canonicalPath,target.canonicalPath)
}
internal class PandoraSafRequired(val folder:File):IllegalStateException("Autorize a escrita nesta pasta do armazenamento removível.")
