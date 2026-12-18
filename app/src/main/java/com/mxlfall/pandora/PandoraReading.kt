package com.mxlfall.pandora

import android.content.Context
import java.io.File
import java.util.UUID
import org.json.JSONObject

/** Keep the reader's original key so upgrades can resume existing books. */
internal object PandoraReading {
    fun key(file:File)=key(file,file.lastModified(),file.length())

    /** Same persistent key from a metadata snapshot already read by the index. */
    fun key(file:File,modified:Long,size:Long)=UUID.nameUUIDFromBytes(
        (file.absolutePath+":"+modified+":"+size).toByteArray(Charsets.UTF_8)
    ).toString()

    fun state(context:Context,key:String):JSONObject {
        val prefs=context.getSharedPreferences("pandora.reading",0)
        return JSONObject().put("readingKey",key)
            .put("page",prefs.getLong(key,-1L)+1)
            .put("pages",prefs.getLong("pages_"+key,0L))
            .put("readAt",prefs.getLong("readAt_"+key,0L))
    }
    fun relocate(context:Context,previous:Map<String,String>,destinations:Map<String,String>,folder:File){
        if(previous.isEmpty()||destinations.isEmpty())return
        val prefs=context.getSharedPreferences("pandora.reading",0)
        val editor=prefs.edit()
        for((oldName,newName) in destinations){
            val from=previous[oldName]?:continue
            if(!prefs.contains(from))continue
            val to=key(File(folder,newName))
            if(from==to)continue
            for(prefix in listOf("","pages_","readAt_")){
                if(prefs.contains(prefix+from))editor.putLong(prefix+to,prefs.getLong(prefix+from,0))
            }
            prefs.getStringSet("marks_"+from,null)?.let{editor.putStringSet("marks_"+to,it.toSet())}
            if(prefs.getString("last",null)==from)editor.putString("last",to)
        }
        editor.apply()
    }
    fun last(context:Context):String{
        val key=context.getSharedPreferences("pandora.reading",0).getString("last",null)?:return "{}"
        return state(context,key).toString()
    }
}
