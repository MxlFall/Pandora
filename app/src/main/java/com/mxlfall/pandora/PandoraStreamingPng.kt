package com.mxlfall.pandora

import java.io.DataOutputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream

/** Streaming, lossless RGBA PNG. Each scanline is emitted exactly once, in order.
 * No Android Bitmap, complete image allocation, or unbounded compressed buffer. */
internal object PandoraStreamingPng {
    private val signature=byteArrayOf(-119,80,78,71,13,10,26,10)
    private fun chunk(out:DataOutputStream,type:String,bytes:ByteArray,count:Int=bytes.size){
        val tag=type.toByteArray(Charsets.US_ASCII)
        out.writeInt(count);out.write(tag);out.write(bytes,0,count)
        val crc=CRC32();crc.update(tag);crc.update(bytes,0,count);out.writeInt(crc.value.toInt())
    }
    fun write(output:OutputStream,width:Int,height:Int,produce:((Int,Int,IntArray)->Unit)->Unit){
        require(width in 1..30000&&height in 1..30000&&width.toLong()*height<=300_000_000L)
        val out=DataOutputStream(output)
        out.write(signature)
        val header=java.nio.ByteBuffer.allocate(13).putInt(width).putInt(height)
            .put(8.toByte()).put(6.toByte()).put(0.toByte()).put(0.toByte()).put(0.toByte()).array()
        chunk(out,"IHDR",header)
        val idat=object:OutputStream(){
            val buffer=ByteArray(65536)
            var size=0
            fun emit(){if(size>0){chunk(out,"IDAT",buffer,size);size=0}}
            override fun write(value:Int){buffer[size++]=value.toByte();if(size==buffer.size)emit()}
            override fun write(b:ByteArray,off:Int,len:Int){
                require(off>=0&&len>=0&&off<=b.size-len)
                var pos=off;var left=len
                while(left>0){
                    val n=minOf(left,buffer.size-size);b.copyInto(buffer,size,pos,pos+n)
                    size+=n;pos+=n;left-=n;if(size==buffer.size)emit()
                }
            }
            override fun flush(){emit()}
        }
        val compressor=Deflater(Deflater.DEFAULT_COMPRESSION)
        val compressed=DeflaterOutputStream(idat,compressor,32768)
        val row=ByteArray(1+width*4)
        var expected=0
        try{
            produce{start,rows,pixels->
                require(start==expected&&rows>0&&rows<=height-start&&pixels.size==width*rows){"Faixa PNG inválida."}
                for(y in 0 until rows){
                    if(Thread.currentThread().isInterrupted)throw java.io.InterruptedIOException()
                    // Sub filter (PNG filter 1) for better compression of flat artwork.
                    row[0]=1
                    var prev=0
                    for(x in 0 until width){
                        val p=pixels[y*width+x]
                        val at=1+x*4
                        row[at]=((p ushr 16 and 255)-(prev ushr 16 and 255)).toByte()
                        row[at+1]=((p ushr 8 and 255)-(prev ushr 8 and 255)).toByte()
                        row[at+2]=((p and 255)-(prev and 255)).toByte()
                        row[at+3]=((p ushr 24)-(prev ushr 24)).toByte()
                        prev=p
                    }
                    compressed.write(row)
                }
                expected+=rows
            }
            require(expected==height){"PNG incompleto."}
            compressed.finish();idat.flush()
            chunk(out,"IEND",ByteArray(0));out.flush()
        }finally{compressor.end()}
    }
}
