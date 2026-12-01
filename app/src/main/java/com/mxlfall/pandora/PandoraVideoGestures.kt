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
    fun target(base:Long,duration:Long,dx:Float,width:Float,seconds:Int):Long {
        if(duration<=0)return 0L
        val origin=base.coerceIn(0L,duration)
        if(width<=0||!dx.isFinite()||!width.isFinite())return origin
        val fraction=(dx/width).coerceIn(-1f,1f)
        val span=minOf(duration,range(seconds)*1000L)
        return (origin+(fraction*span).toLong()).coerceIn(0L,duration)
    }
}
