package com.mxlfall.pandora
import kotlin.math.abs
internal object PandoraVideoGestures {
    val steps=listOf(5,10,15,20,30,60)
    val ranges=listOf(30,60,120,300)
    fun step(value:Int)=if(value in steps)value else 10
    fun range(value:Int)=if(value in ranges)value else 120
    fun horizontal(dx:Float,dy:Float,threshold:Float)=abs(dx)>threshold&&abs(dx)>abs(dy)*1.4f
    fun vertical(dx:Float,dy:Float,threshold:Float,x:Float,width:Float)=
        width>0&&abs(dy)>threshold&&abs(dy)>abs(dx)*1.4f&&(x<width*.30f||x>width*.70f)
    // Keep the same gesture zoning in portrait and landscape.
    fun pageZone(relativeY:Float)=relativeY.isFinite()&&(relativeY<.20f||relativeY>.80f)
    fun resumePosition(position:Long,duration:Long,ended:Boolean):Long?{
        if(duration<=0||ended||position<1000||position>=duration)return null
        return position
    }
    fun contentSize(width:Float,height:Float,aspect:Float,mode:Int):Pair<Float,Float>{
        if(width<=0||height<=0||!aspect.isFinite()||aspect<=0)return width to height
        return when(mode){
            1->width to width/aspect // fixed width
            2->height*aspect to height // fixed height
            3->width to height // fill
            4->if(width/height>aspect)width to width/aspect else height*aspect to height // crop
            else->if(width/height>aspect)height*aspect to height else width to width/aspect
        }
    }
    fun target(base:Long,duration:Long,dx:Float,width:Float,seconds:Int):Long {
        if(duration<=0)return 0L
        val origin=base.coerceIn(0L,duration)
        if(width<=0||!dx.isFinite()||!width.isFinite())return origin
        val fraction=(dx/width).coerceIn(-1f,1f)
        val span=minOf(duration,range(seconds)*1000L)
        return (origin+(fraction*span).toLong()).coerceIn(0L,duration)
    }
}

/** One resume store shared by the foreground viewer and the background service. */
internal object PandoraVideoPosition {
    fun key(file:java.io.File)="pos."+java.util.UUID.nameUUIDFromBytes((file.absolutePath+":"+file.lastModified()+":"+file.length()).toByteArray()).toString()
    fun read(prefs:android.content.SharedPreferences,file:java.io.File):Long=prefs.getLong(key(file),0L).coerceAtLeast(0L)
    @Synchronized fun save(prefs:android.content.SharedPreferences,file:java.io.File,position:Long,duration:Long,ended:Boolean){
        if(duration<=0)return
        val key=key(file);val stamp="t."+key
        val value=PandoraVideoGestures.resumePosition(position,duration,ended)
        val edit=prefs.edit()
        if(value==null){edit.remove(key).remove(stamp);edit.apply();return}
        edit.putLong(key,value).putLong(stamp,System.currentTimeMillis())
        val others=prefs.all.filterKeys{it.startsWith("pos.")&&it!=key}.keys
        if(others.size>199)others.sortedBy{prefs.getLong("t."+it,0L)}.take(others.size-199).forEach{edit.remove(it).remove("t."+it)}
        edit.apply()
    }
    fun clear(prefs:android.content.SharedPreferences,file:java.io.File){
        val key=key(file);prefs.edit().remove(key).remove("t."+key).apply()
    }
}
