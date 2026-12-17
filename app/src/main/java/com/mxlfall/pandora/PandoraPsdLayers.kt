package com.mxlfall.pandora

import java.io.File
import java.io.RandomAccessFile
import kotlin.math.*

/** Read-only, bounded raster layers from 8-bit RGB/gray PSD and PSB.
 * Unsupported structures fail closed; the existing flattened preview remains available.
 */
internal object PandoraPsdLayers {
    private const val MAX_LAYERS=512
    private const val MAX_SIDE=30000
    private const val MAX_PIXELS=300_000_000L
    private const val MAX_WORK=160_000_000L
    private val modes=setOf("norm","mul ","scrn","dark","lite","lbrn","lddg","over","hLit","sLit","diff")
    data class Channel(val id:Int,val start:Long,val end:Long,val compression:Int)
    data class Layer(val name:String,val left:Int,val top:Int,val right:Int,val bottom:Int,
        val opacity:Int,val visible:Boolean,val mode:String,val channels:List<Channel>)
    data class Document(val file:File,val length:Long,val modified:Long,val version:Int,val width:Int,
        val height:Int,val color:Int,val layers:List<Layer>,val composite:Long,val compositeChannels:Int)
    private data class Pending(val name:String,val left:Int,val top:Int,val right:Int,val bottom:Int,
        val opacity:Int,val visible:Boolean,val mode:String,val channels:List<Pair<Int,Long>>)
    private fun RandomAccessFile.check(n:Long,end:Long=length()){
        require(n>=0&&filePointer<=end&&n<=end-filePointer){"PSD truncado ou seção inválida."}
    }
    private fun RandomAccessFile.u32()=readInt().toLong() and 0xffffffffL
    private fun RandomAccessFile.bound(n:Long,end:Long=length()):Long{check(n,end);return filePointer+n}
    private fun RandomAccessFile.skip(n:Long,end:Long=length()){seek(bound(n,end))}
    private fun RandomAccessFile.ascii(n:Int)=String(ByteArray(n).also{readFully(it)},Charsets.US_ASCII)
    private fun interrupted(){if(Thread.currentThread().isInterrupted)throw java.io.InterruptedIOException("Leitura interrompida.")}
    fun read(file:File):Document=RandomAccessFile(file,"r").use{r->
        require(r.ascii(4)=="8BPS"){"Assinatura Photoshop inválida."}
        val version=r.readUnsignedShort();require(version in 1..2)
        r.skip(6)
        val channels=r.readUnsignedShort();val height=r.readInt();val width=r.readInt()
        val bits=r.readUnsignedShort();val color=r.readUnsignedShort()
        require(width in 1..MAX_SIDE&&height in 1..MAX_SIDE&&width.toLong()*height<=MAX_PIXELS)
        require(bits==8&&color in setOf(1,3)&&channels in (if(color==3)3 else 1)..6){"Camadas disponíveis somente em RGB/cinza de 8 bits."}
        r.skip(r.u32());r.skip(r.u32())
        val section=r.bound(if(version==2)r.readLong()else r.u32())
        require(section>r.filePointer){"Documento sem camadas raster."}
        val info=r.bound(if(version==2)r.readLong()else r.u32(),section)
        r.check(2,info)
        val count=abs(r.readShort().toInt());require(count in 1..MAX_LAYERS){"Quantidade de camadas não suportada."}
        val pending=ArrayList<Pending>(count)
        repeat(count){index->
            interrupted();r.check(18,info)
            val top=r.readInt();val left=r.readInt();val bottom=r.readInt();val right=r.readInt()
            val w=right.toLong()-left;val h=bottom.toLong()-top
            require(w in 0L..MAX_SIDE.toLong()&&h in 0L..MAX_SIDE.toLong()&&w*h<=MAX_PIXELS){"Dimensões de camada inválidas."}
            val n=r.readUnsignedShort();require(n in 0..4)
            val ids=ArrayList<Pair<Int,Long>>(n)
            repeat(n){r.check(if(version==2)10 else 6,info);val id=r.readShort().toInt();val len=if(version==2)r.readLong()else r.u32()
                require(id in (if(color==3)setOf(-1,0,1,2)else setOf(-1,0))&&len>=2&&ids.none{it.first==id}){"Canal ou máscara não suportado."}
                ids.add(id to len)
            }
            r.check(16,info);require(r.ascii(4)=="8BIM")
            val mode=r.ascii(4);val opacity=r.readUnsignedByte();val clipping=r.readUnsignedByte();val flags=r.readUnsignedByte();r.readUnsignedByte()
            require(mode in modes&&clipping==0&&flags and 16==0){"Modo, recorte ou camada especial não suportado."}
            val extra=r.bound(r.u32(),info)
            r.check(4,extra);val mask=r.u32();require(mask==0L){"Máscaras de camada ainda não suportadas."}
            r.check(4,extra);val ranges=r.u32()
            require(ranges<=64L&&ranges%8==0L){"Intervalos de mesclagem não suportados."}
            r.check(ranges,extra)
            repeat((ranges/8).toInt()){require(r.readInt()==0x0000ffff&&r.readInt()==0x0000ffff){"Intervalos personalizados não suportados."}}
            r.check(1,extra);val length=r.readUnsignedByte();r.check(length.toLong(),extra)
            var name=String(ByteArray(length).also{r.readFully(it)},Charsets.ISO_8859_1)
            r.skip(((4-(length+1)%4)%4).toLong(),extra)
            while(extra-r.filePointer>=12){
                val signature=r.ascii(4);val key=r.ascii(4)
                require(signature=="8BIM"){"Bloco de camada especial não suportado."}
                val len=r.u32();val end=r.bound(len,extra)
                when(key){
                    "luni"->{r.check(4,end);val chars=r.u32();require(chars<=4096&&chars*2<=end-r.filePointer);name=String(ByteArray((chars*2).toInt()).also{r.readFully(it)},Charsets.UTF_16BE).trimEnd('\u0000')}
                    "lyid","lspf","lclr"->Unit
                    else->error("Recurso de camada não suportado: "+key)
                }
                r.seek(end);if(len%2==1L)r.skip(1,extra)
            }
            r.seek(extra)
            if(w>0&&h>0)require(ids.any{it.first==0}&&(color==1||ids.any{it.first==1}&&ids.any{it.first==2})){"Canais de cor ausentes."}
            pending.add(Pending(name.ifBlank{"Camada "+(index+1)},left,top,right,bottom,opacity,flags and 2==0,mode,ids))
        }
        val layers=pending.map{p->
            val cs=p.channels.map{(id,len)->
                val start=r.filePointer;val end=r.bound(len,info)
                val compression=r.readUnsignedShort();require(compression in 0..1){"Compressão de camada não suportada (RAW/RLE)."}
                r.seek(end);Channel(id,start+2,end,compression)
            }
            Layer(p.name,p.left,p.top,p.right,p.bottom,p.opacity,p.visible,p.mode,cs)
        }
        require(layers.any{it.right>it.left&&it.bottom>it.top})
        Document(file,r.length(),file.lastModified(),version,width,height,color,layers,section,channels)
    }
    private fun packbits(data:ByteArray,width:Int):ByteArray{
        val out=ByteArray(width);var i=0;var j=0
        while(i<data.size&&j<width){
            val code=data[i++].toInt()
            when{
                code>=0->{val n=code+1;require(n<=data.size-i&&n<=width-j);data.copyInto(out,j,i,i+n);i+=n;j+=n}
                code>=-127->{val n=1-code;require(i<data.size&&n<=width-j);out.fill(data[i++],j,j+n);j+=n}
            }
        }
        require(j==width){"Linha RLE incompleta."};return out
    }
    private fun rowOffsets(r:RandomAccessFile,c:Channel,w:Int,h:Int,version:Int):LongArray{
        r.seek(c.start)
        val offsets=LongArray(h+1)
        if(c.compression==0){
            require(w.toLong()*h<=c.end-c.start)
            for(i in 0..h)offsets[i]=c.start+i.toLong()*w
        }else{
            val unit=if(version==2)4 else 2
            r.check(h.toLong()*unit,c.end)
            var at=c.start+h.toLong()*unit
            for(i in 0 until h){
                val len=if(version==2)r.u32()else r.readUnsignedShort().toLong()
                require(len<=w.toLong()*2+1024&&len<=c.end-at){"Linha RLE inválida."}
                offsets[i]=at;at+=len
            }
            offsets[h]=at
        }
        return offsets
    }
    private fun row(r:RandomAccessFile,c:Channel,offsets:LongArray,y:Int,w:Int):ByteArray{
        interrupted()
        val size=offsets[y+1]-offsets[y];r.seek(offsets[y])
        val data=ByteArray(size.toInt()).also{r.readFully(it)}
        return if(c.compression==0)data else packbits(data,w)
    }
    private fun put(pixel:Int,id:Int,value:Int,color:Int):Int=when(id){
        -1->(pixel and 0x00ffffff) or (value shl 24)
        0->if(color==1)(pixel and -0x1000000) or (value shl 16) or (value shl 8) or value else (pixel and 0xff00ffff.toInt()) or (value shl 16)
        1->(pixel and 0xffff00ff.toInt()) or (value shl 8)
        2->(pixel and 0xffffff00.toInt()) or value
        else->pixel
    }
    internal fun blendChannel(b:Double,s:Double,mode:String):Double=when(mode){
        "mul "->b*s;"scrn"->b+s-b*s;"dark"->min(b,s);"lite"->max(b,s)
        "lbrn"->max(0.0,b+s-1);"lddg"->min(1.0,b+s)
        "over"->if(b<=.5)2*b*s else 1-2*(1-b)*(1-s)
        "hLit"->if(s<=.5)2*b*s else 1-2*(1-b)*(1-s)
        "sLit"->if(s<=.5)b-(1-2*s)*b*(1-b) else b+(2*s-1)*((if(b<=.25)((16*b-12)*b+4)*b else sqrt(b))-b)
        "diff"->abs(b-s)
        else->s
    }
    internal fun blend(dst:Int,src:Int,opacity:Int,mode:String):Int{
        val sa=(src ushr 24)*opacity/65025.0
        if(sa==0.0)return dst
        if(sa==1.0&&mode=="norm")return src
        val ba=(dst ushr 24)/255.0;val a=sa+ba*(1-sa)
        if(ba==0.0)return (src and 0xffffff) or ((a*255).roundToInt() shl 24)
        var out=(a*255).roundToInt() shl 24
        for(shift in 16 downTo 0 step 8){
            val b=(dst ushr shift and 255)/255.0;val s=(src ushr shift and 255)/255.0
            val v=((1-sa)*ba*b+sa*(1-ba)*s+sa*ba*blendChannel(b,s,mode))/a
            out=out or ((v*255).roundToInt().coerceIn(0,255) shl shift)
        }
        return out
    }
    fun exportDimensions(doc:Document,maxPixels:Long,visibleCount:Int):Pair<Int,Int>{
        require(visibleCount in 0..doc.layers.size)
        return dimensions(doc,minOf(maxPixels,MAX_WORK/max(1,visibleCount)),MAX_SIDE)
    }
    fun dimensions(doc:Document,maxPixels:Long,maxSide:Int):Pair<Int,Int>{
        require(maxPixels in 1..16_000_000L&&maxSide in 1..MAX_SIDE)
        val scale=minOf(1.0,maxSide.toDouble()/max(doc.width,doc.height),sqrt(maxPixels.toDouble()/(doc.width.toDouble()*doc.height)))
        return max(1,(doc.width*scale).toInt()) to max(1,(doc.height*scale).toInt())
    }
    fun render(doc:Document,visible:Set<Int>,forward:Boolean,w:Int,h:Int):IntArray{
        require(w in 1..doc.width&&h in 1..doc.height&&w.toLong()*h<=16_000_000L&&visible.all{it in doc.layers.indices})
        require(w.toLong()*h*visible.size<=MAX_WORK){"Muitas camadas para esta resolução."}
        return renderBand(doc,visible,forward,w,h,0,h)
    }

    /** Original-resolution export uses bounded strips, not a full canvas bitmap.
     * Keep the global sampling coordinates so joining strips never creates seams. */
    fun renderBands(doc:Document,visible:Set<Int>,forward:Boolean,w:Int,h:Int,maxBandPixels:Int=524288,
                    consume:(Int,Int,IntArray)->Unit){
        require(w in 1..doc.width&&h in 1..doc.height&&w.toLong()*h<=MAX_PIXELS)
        require(visible.all{it in doc.layers.indices}&&maxBandPixels in w..2_097_152)
        val rows=(maxBandPixels/w).coerceAtLeast(1)
        var y=0
        while(y<h){
            interrupted()
            val n=minOf(rows,h-y)
            consume(y,n,renderBand(doc,visible,forward,w,h,y,n))
            y+=n
        }
    }
    private fun renderBand(doc:Document,visible:Set<Int>,forward:Boolean,w:Int,h:Int,start:Int,rows:Int):IntArray{
        require(doc.file.length()==doc.length&&doc.file.lastModified()==doc.modified){"Documento alterado. Abra novamente."}
        val result=IntArray(w*rows)
        val xs=IntArray(w){(it.toLong()*doc.width/w).toInt()}
        val ys=IntArray(rows){((start+it).toLong()*doc.height/h).toInt()}
        RandomAccessFile(doc.file,"r").use{r->
            val indices=if(forward)doc.layers.indices else doc.layers.indices.reversed()
            for(i in indices){
                interrupted()
                val layer=doc.layers[i];if(i !in visible||layer.opacity==0)continue
                val x0=xs.indexOfFirst{it>=layer.left};val y0=ys.indexOfFirst{it>=layer.top}
                if(x0<0||y0<0)continue
                val x1=xs.indexOfFirst{it>=layer.right}.let{if(it<0)w else it}
                val y1=ys.indexOfFirst{it>=layer.bottom}.let{if(it<0)rows else it}
                if(x1<=x0||y1<=y0)continue
                val lw=layer.right-layer.left;val lh=layer.bottom-layer.top
                val offsets=layer.channels.map{rowOffsets(r,it,lw,lh,doc.version)}
                val pixels=IntArray(x1-x0)
                var last=-1
                for(y in y0 until y1){
                    interrupted()
                    val ly=ys[y]-layer.top
                    if(ly!=last){
                        pixels.fill(0xff000000.toInt())
                        for((j,c) in layer.channels.withIndex()){
                            val bytes=row(r,c,offsets[j],ly,lw)
                            for(x in x0 until x1)pixels[x-x0]=put(pixels[x-x0],c.id,bytes[xs[x]-layer.left].toInt() and 255,doc.color)
                        }
                        last=ly
                    }
                    for(x in x0 until x1){val p=y*w+x;result[p]=blend(result[p],pixels[x-x0],layer.opacity,layer.mode)}
                }
            }
        }
        require(doc.file.length()==doc.length&&doc.file.lastModified()==doc.modified){"Documento alterado durante a leitura."}
        return result
    }
    data class Thumbnail(val width:Int,val height:Int,val pixels:IntArray)

    /** Isolated layer pixels, including hidden layers, cropped to the layer bounds.
     * Decode only sampled rows; never allocate a full-sized layer bitmap. */
    fun thumbnail(doc:Document,index:Int,maxSide:Int=64):Thumbnail{
        require(index in doc.layers.indices&&maxSide in 16..128)
        val layer=doc.layers[index]
        val width=layer.right-layer.left;val height=layer.bottom-layer.top
        if(width==0||height==0)return Thumbnail(1,1,intArrayOf(0))
        require(doc.file.length()==doc.length&&doc.file.lastModified()==doc.modified){"Documento alterado."}
        val scale=minOf(1.0,maxSide.toDouble()/max(width,height))
        val w=max(1,(width*scale).toInt());val h=max(1,(height*scale).toInt())
        val pixels=IntArray(w*h){0xff000000.toInt()}
        val xs=IntArray(w){(it.toLong()*width/w).toInt()}
        RandomAccessFile(doc.file,"r").use{r->
            val offsets=layer.channels.map{rowOffsets(r,it,width,height,doc.version)}
            for(y in 0 until h){
                interrupted()
                val ly=(y.toLong()*height/h).toInt()
                for((j,c) in layer.channels.withIndex()){
                    val bytes=row(r,c,offsets[j],ly,width)
                    for(x in 0 until w){
                        val at=y*w+x
                        pixels[at]=put(pixels[at],c.id,bytes[xs[x]].toInt() and 255,doc.color)
                    }
                }
            }
        }
        require(doc.file.length()==doc.length&&doc.file.lastModified()==doc.modified){"Documento alterado."}
        return Thumbnail(w,h,pixels)
    }

    /** The merged bitmap provides an independent reference for selecting layer order.
     * Ibis exports can use the opposite order to other PSD writers. Never guess when
     * the two candidate compositions visibly disagree with the merged reference.
     */
    fun chooseOrder(doc:Document,reference:IntArray,w:Int,h:Int):Boolean{
        require(reference.size==w*h)
        val visible=doc.layers.indices.filter{doc.layers[it].visible}.toSet()
        fun error(pixels:IntArray):Double{
            var sum=0.0
            for(i in pixels.indices){
                val a=pixels[i];val b=reference[i]
                val alphaA=(a ushr 24)/255.0;val alphaB=(b ushr 24)/255.0
                sum+=abs((a ushr 24)-(b ushr 24))
                for(shift in intArrayOf(16,8,0))sum+=abs((a ushr shift and 255)*alphaA-(b ushr shift and 255)*alphaB)
            }
            return sum/(pixels.size*4)
        }
        val forward=error(render(doc,visible,true,w,h));val reverse=error(render(doc,visible,false,w,h))
        require(min(forward,reverse)<=3.0){"A composição das camadas não corresponde à prévia original."}
        return forward<reverse
    }
}
