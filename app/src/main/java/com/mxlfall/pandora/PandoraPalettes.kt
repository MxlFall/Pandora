package com.mxlfall.pandora

import android.content.Context

internal data class PandoraPalette(val background:Int,val card:Int,val surface:Int,val ink:Int,val muted:Int,val line:Int,val accent:Int,val bright:Int,val style:Int)
internal object PandoraPalettes {
    private fun color(hex:String)=android.graphics.Color.parseColor("#"+hex)
    private fun palette(bg:String,card:String,surface:String,ink:String,muted:String,line:String,accent:String,bright:String,style:Int)=PandoraPalette(color(bg),color(card),color(surface),color(ink),color(muted),color(line),color(accent),color(bright),style)
    private val palettes=mapOf(
        "light" to palette("f3ede3","fff9f0","e9dfd1","382e25","706050","bda98f","8c7254","34281e",R.style.PandoraViewerLightTheme),
        "dark" to palette("090a0c","191b1e","26282c","f5f3ed","bdbab3","37393c","eac16d","ffdc92",R.style.PandoraViewerTheme),
        "graphite" to palette("17191d","252930","30353d","edf0f5","aeb8c6","58616f","aebcd2","ffffff",R.style.PandoraViewerGraphiteTheme),
        "ocean" to palette("10242f","193746","234554","e2f2fa","b0cbd8","52798d","82c9e9","e8f8ff",R.style.PandoraViewerOceanTheme),
        "forest" to palette("1a2821","283d31","344c3d","e4f2e7","bacfbe","5a7866","a4d4ad","f0fff1",R.style.PandoraViewerForestTheme),
        "vibe" to palette("121212","24221D","1A1916","E8E0D0","B7AD9A","494233","C6A45E","E8E0D0",R.style.PandoraViewerVibeTheme)
    )
    val keys get()=palettes.keys
    fun systemKey(context:Context)=if((context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES)"dark" else "light"
    fun key(context:Context)=context.getSharedPreferences("pandora.appearance",0).getString("theme","dark").orEmpty().let{if(it=="system")systemKey(context) else if(it in keys)it else "dark"}
    fun textScale(context:Context):Float=when(context.getSharedPreferences("pandora.appearance",0).getString("textScale","normal")){"tiny"->.80f;"small"->.90f;"large"->1.12f;"larger"->1.22f;else->1f}
    fun get(context:Context)=palettes.getValue(key(context))
}
