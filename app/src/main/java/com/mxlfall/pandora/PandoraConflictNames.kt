package com.mxlfall.pandora

internal object PandoraConflictNames {
    fun fit(stem:String,suffix:String):String{
        val max=255-suffix.toByteArray(Charsets.UTF_8).size
        require(max>0){"Nome de destino muito longo."}
        var end=stem.length
        while(end>0&&stem.substring(0,end).toByteArray(Charsets.UTF_8).size>max)end=stem.offsetByCodePoints(end,-1)
        return PandoraPathPolicy.validateSegment(stem.substring(0,end)+suffix)
    }
    fun candidate(name:String,directory:Boolean,index:Int):String{
        require(index in 1..10000)
        val dot=if(directory)-1 else name.lastIndexOf('.')
        val extension=if(dot>0)name.substring(dot)else ""
        val stem=if(dot>0)name.substring(0,dot)else name
        val suffix=" ("+index.toString().padStart(2,'0')+")"
        val max=255-extension.toByteArray(Charsets.UTF_8).size-suffix.length
        require(max>0){"Nome de destino muito longo."}
        var end=stem.length
        while(end>0&&stem.substring(0,end).toByteArray(Charsets.UTF_8).size>max){
            end=stem.offsetByCodePoints(end,-1)
        }
        return PandoraPathPolicy.validateSegment(stem.substring(0,end)+suffix+extension)
    }
}
