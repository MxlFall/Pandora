package com.mxlfall.pandora
import android.content.Context
import org.json.JSONObject

internal object PandoraVideoHistory {
    private const val PREF="pandora.video.history.v1"
    @Synchronized fun record(context:Context,path:String,position:Long,duration:Long,ended:Boolean){
        if(path.length>8192||duration<=0)return
        val prefs=context.getSharedPreferences(PREF,0)
        val data=runCatching{JSONObject(prefs.getString("entries","{}").orEmpty())}.getOrElse{JSONObject()}
        val pos=position.coerceIn(0L,duration)
        val existing=data.optJSONObject(path)
        if(existing!=null&&existing.optLong("position")==pos&&existing.optBoolean("completed")== (ended||duration-pos<2000L))return
        data.put(path,JSONObject().put("position",pos).put("duration",duration).put("completed",ended||duration-pos<2000L).put("time",System.currentTimeMillis()))
        val keys=data.keys().asSequence().toList().sortedByDescending{data.optJSONObject(it)?.optLong("time")?:0L}
        keys.drop(200).forEach{data.remove(it)}
        prefs.edit().putString("entries",data.toString()).apply()
    }
    fun json(context:Context):String=context.getSharedPreferences(PREF,0).getString("entries","{}").orEmpty()
    fun clear(context:Context){context.getSharedPreferences(PREF,0).edit().remove("entries").apply()}
}
