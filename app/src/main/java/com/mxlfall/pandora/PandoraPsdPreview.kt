package com.mxlfall.pandora

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.max

/**
 * Reads the merged/composite bitmap embedded in an 8-bit Photoshop PSD/PSB.
 * Layers, effects and smart objects are NOT editable. Only RGB and grayscale
 * composites with RAW or PackBits (RLE) encoding are supported initially.
 *
 * Strict dimension/byte checks prevent untrusted PSD files from exhausting
 * the phone's memory. Larger files require a future tiled native decoder.
 */
internal object PandoraPsdPreview {
    private const val MAX_PIXELS = 300_000_000L
    private const val MAX_PREVIEW_PIXELS = 6_000_000.0
    private const val MAX_CHANNELS = 6

    private fun skip(raf: RandomAccessFile, count: Long) {
        require(count >= 0 && count <= raf.length() - raf.filePointer) {
            "Arquivo Photoshop truncado."
        }
        raf.seek(raf.filePointer + count)
    }

    private fun packbits(data: ByteArray, width: Int): ByteArray {
        val out = ByteArray(width)
        var source = 0
        var written = 0
        while (source < data.size && written < width) {
            val count = data[source++].toInt()
            when {
                count in 0..127 -> {
                    val n = count + 1
                    require(source + n <= data.size && written + n <= width) {
                        "Linha RLE inválida."
                    }
                    data.copyInto(out, written, source, source + n)
                    source += n
                    written += n
                }
                count in -127..-1 -> {
                    val n = 1 - count
                    require(source < data.size && written + n <= width) {
                        "Linha RLE inválida."
                    }
                    out.fill(data[source++], written, written + n)
                    written += n
                }
                else -> Unit // -128 is a no-op in PackBits
            }
        }
        require(written == width) { "Linha RLE incompleta." }
        return out
    }

    private data class Composite(val width:Int,val height:Int,val channels:Int,val color:Int,
        val compression:Int,val offsets:LongArray)

    private fun header(raf:RandomAccessFile):Composite {
        require(raf.readInt()==0x38425053) { "Assinatura PSD inválida." }
        val version=raf.readUnsignedShort()
        require(version in 1..2)
        skip(raf,6)
        val channels=raf.readUnsignedShort();val height=raf.readInt();val width=raf.readInt()
        val bits=raf.readUnsignedShort();val color=raf.readUnsignedShort()
        require(channels in 1..MAX_CHANNELS&&width in 1..30000&&height in 1..30000&&width.toLong()*height<=MAX_PIXELS)
        require(bits==8&&color in setOf(1,3)&&channels>=(if(color==3)3 else 1)) {
            "Prévia disponível para PSD/PSB RGB ou tons de cinza de 8 bits."
        }
        repeat(2){skip(raf,raf.readInt().toLong() and 0xffffffffL)}
        skip(raf,if(version==2)raf.readLong() else raf.readInt().toLong() and 0xffffffffL)
        val compression=raf.readUnsignedShort()
        require(compression in 0..1){"Método de compressão Photoshop ainda não suportado."}
        val count=channels*height
        val offsets=LongArray(count+1)
        if(compression==1){
            for(i in 0 until count)offsets[i+1]=if(version==2)raf.readInt().toLong() and 0xffffffffL else raf.readUnsignedShort().toLong()
        }else for(i in 0 until count)offsets[i+1]=width.toLong()
        offsets[0]=raf.filePointer
        for(i in 0 until count){
            require(offsets[i+1] in 1..(width.toLong()*2+1024))
            offsets[i+1]+=offsets[i]
            require(offsets[i+1]<=raf.length()){"Arquivo Photoshop truncado."}
        }
        return Composite(width,height,channels,color,compression,offsets)
    }

    fun size(file:File):android.util.Size=RandomAccessFile(file,"r").use{
        val h=header(it);android.util.Size(h.width,h.height)
    }

    private fun bitmap(raf:RandomAccessFile,h:Composite,xs:IntArray,ys:IntArray):Bitmap {
        val w=xs.size;val rows=ys.size
        require(w>0&&rows>0&&w.toLong()*rows<=MAX_PREVIEW_PIXELS)
        val pixels=IntArray(w*rows){0xff000000.toInt()}
        for(channel in 0 until minOf(h.channels,if(h.color==3)4 else 2)){
            for(y in ys.indices){
                if(Thread.currentThread().isInterrupted)throw java.io.InterruptedIOException()
                val index=channel*h.height+ys[y]
                raf.seek(h.offsets[index])
                val encoded=ByteArray((h.offsets[index+1]-h.offsets[index]).toInt()).also{raf.readFully(it)}
                val data=if(h.compression==0)encoded else packbits(encoded,h.width)
                for(x in xs.indices){
                    val i=y*w+x;val value=data[xs[x]].toInt() and 255;val p=pixels[i]
                    pixels[i]=if(h.color==1){
                        if(channel==0)(p and -0x1000000) or (value shl 16) or (value shl 8) or value
                        else (p and 0xffffff) or (value shl 24)
                    }else when(channel){
                        0->(p and 0xff00ffff.toInt()) or (value shl 16)
                        1->(p and 0xffff00ff.toInt()) or (value shl 8)
                        2->(p and 0xffffff00.toInt()) or value
                        else->(p and 0xffffff) or (value shl 24)
                    }
                }
            }
        }
        return Bitmap.createBitmap(pixels,w,rows,Bitmap.Config.ARGB_8888)
    }

    /** Read only the source rows needed by the visible rectangle. */
    fun region(file:File,rect:android.graphics.Rect,sample:Int):Bitmap=RandomAccessFile(file,"r").use{raf->
        val h=header(raf)
        require(sample>=1&&rect.left>=0&&rect.top>=0&&rect.right<=h.width&&rect.bottom<=h.height&&rect.width()>0&&rect.height()>0)
        val w=(rect.width()-1)/sample+1;val rows=(rect.height()-1)/sample+1
        require(w.toLong()*rows<=MAX_PREVIEW_PIXELS)
        bitmap(raf,h,IntArray(w){rect.left+it*sample},IntArray(rows){rect.top+it*sample})
    }

    fun png(file:File,maxSide:Int=3000):ByteArray=RandomAccessFile(file,"r").use{raf->
        require(maxSide in 64..4096)
        val h=header(raf)
        val scale=minOf(1.0,maxSide.toDouble()/max(h.width,h.height),kotlin.math.sqrt(MAX_PREVIEW_PIXELS/(h.width.toDouble()*h.height)))
        val w=max(1,(h.width*scale).toInt());val rows=max(1,(h.height*scale).toInt())
        val bitmap=bitmap(raf,h,IntArray(w){(it.toLong()*h.width/w).toInt()},IntArray(rows){(it.toLong()*h.height/rows).toInt()})
        try{ByteArrayOutputStream().use{stream->
            require(bitmap.compress(Bitmap.CompressFormat.PNG,100,stream))
            stream.toByteArray()
        }}finally{bitmap.recycle()}
    }
}
