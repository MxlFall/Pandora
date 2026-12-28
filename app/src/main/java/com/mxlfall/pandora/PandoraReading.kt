package com.mxlfall.pandora

import android.content.Context
import java.io.File
import java.util.UUID
import org.json.JSONObject
import org.json.JSONArray

/** Keep the reader's original key so upgrades can resume existing books. */
internal object PandoraReading {
    fun key(file:File)=key(file,file.lastModified(),file.length())

    /** Same persistent key from a metadata snapshot already read by the index. */
    fun key(file:File,modified:Long,size:Long)=UUID.nameUUIDFromBytes(
        (file.absolutePath+":"+modified+":"+size).toByteArray(Charsets.UTF_8)
    ).toString()

    internal data class Progress(val page:Long,val pages:Long,val through:Long,val readAt:Long){
        val completed get()=pages>0&&through>=pages
    }
    // The resume position is distinct from the last page reached. In a spread
    // the right/left second page is reached without becoming the resume anchor.
    internal fun progress(current:Long,pages:Long,through:Long,readAt:Long):Progress{
        val count=pages.coerceAtLeast(0L)
        val page=(current.coerceIn(-1L,Long.MAX_VALUE-1)+1).let{if(count>0)it.coerceAtMost(count)else it}
        val reached=maxOf(page,through.coerceAtLeast(0)).let{if(count>0)it.coerceAtMost(count)else it}
        return Progress(page,count,reached,readAt.coerceAtLeast(0))
    }
    private fun json(key:String,p:Progress)=JSONObject().put("readingKey",key).put("page",p.page)
        .put("pages",p.pages).put("through",p.through).put("completed",p.completed).put("readAt",p.readAt)
    fun state(context:Context,key:String):JSONObject {
        val prefs=context.getSharedPreferences("pandora.reading",0)
        return json(key,progress(prefs.getLong(key,-1L),prefs.getLong("pages_"+key,0L),
            prefs.getLong("through_"+key,0L),prefs.getLong("readAt_"+key,0L)))
    }
    fun save(context:Context,key:String,displayed:Long,pages:Long,displayedLast:Long,font:Float?=null,scroll:Float?=null){
        if(displayed !in 0 until pages||displayedLast !in displayed until pages)return
        val prefs=context.getSharedPreferences("pandora.reading",0)
        val legacyPage=prefs.getLong(key,-1L)
        val through=maxOf(displayedLast+1,prefs.getLong("through_"+key,0L),legacyPage.coerceIn(-1L,Long.MAX_VALUE-1)+1).coerceAtMost(pages)
        val edit=prefs.edit().putLong(key,displayed).putLong("pages_"+key,pages)
            .putLong("through_"+key,through).putLong("readAt_"+key,System.currentTimeMillis()).putString("last",key)
        font?.let{edit.putFloat("font",it)}
        scroll?.let{edit.putFloat("scroll_"+key,it.coerceIn(0f,1f))}
        edit.apply()
    }
    /** Return every book touched during a viewer session, not just the last. */
    fun updates(context:Context,since:Long):String{
        val all=context.getSharedPreferences("pandora.reading",0).all
        fun number(key:String,default:Long=0L)=(all[key] as? Long)?:default
        val out=JSONArray()
        for((name,value) in all){
            if(!name.startsWith("readAt_")||value !is Long||value<since)continue
            val key=name.removePrefix("readAt_")
            if(!all.containsKey(key))continue
            out.put(json(key,progress(number(key,-1L),number("pages_"+key),number("through_"+key),value)))
        }
        return JSONObject().put("items",out).toString()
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
            for(prefix in listOf("","pages_","readAt_","through_")){
                if(prefs.contains(prefix+from))editor.putLong(prefix+to,prefs.getLong(prefix+from,0))
            }
            if(prefs.contains("scroll_"+from))editor.putFloat("scroll_"+to,prefs.getFloat("scroll_"+from,0f))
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
