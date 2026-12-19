package com.mxlfall.pandora

import org.json.JSONArray
import org.json.JSONObject

/** Small pages cross the WebView bridge, never a giant evaluateJavascript result.
 * A scan has one owner, one generation and stable append-only row indices. */
internal class PandoraModuleSnapshot(val id:String){
    private val rows=ArrayList<JSONObject>()
    @Synchronized fun add(row:JSONObject){rows.add(row)}
    @Synchronized fun clear(){rows.clear();rows.trimToSize()}
    @Synchronized fun page(offset:Int,limit:Int=180):JSONObject{
        val start=offset.coerceIn(0,rows.size)
        val end=minOf(start+limit.coerceIn(1,180),rows.size)
        val result=JSONArray()
        for(i in start until end)result.put(rows[i])
        return JSONObject().put("ok",true).put("items",result).put("next",end).put("available",rows.size)
    }
}
