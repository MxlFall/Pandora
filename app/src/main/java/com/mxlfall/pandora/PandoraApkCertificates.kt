package com.mxlfall.pandora

import java.io.ByteArrayInputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.cert.CertificateFactory

/** Read declared X.509 signer certificates from APK v2/v3 blocks when the
 * platform archive metadata omits them. This is NOT signature verification. */
internal object PandoraApkCertificates {
    private val schemes=listOf(0x1b93ad61,0xf05368c0.toInt(),0x7109871a)
    private val magic="APK Sig Block 42".toByteArray(Charsets.US_ASCII)
    private const val MAX_BLOCK=16*1024*1024L
    private const val MAX_VALUE=4*1024*1024
    private fun ByteBuffer.sliceField():ByteBuffer{
        require(remaining()>=4)
        val n=int
        require(n>=0&&n<=remaining())
        val child=slice().order(ByteOrder.LITTLE_ENDIAN)
        child.limit(n);position(position()+n);return child
    }
    private fun fingerprints(value:ByteArray):List<String>{
        val root=ByteBuffer.wrap(value).order(ByteOrder.LITTLE_ENDIAN)
        val signers=root.sliceField();val result=linkedSetOf<String>();var count=0
        while(signers.hasRemaining()){
            require(++count<=32)
            val signer=signers.sliceField()
            val data=signer.sliceField()
            data.sliceField() // digests
            val certs=data.sliceField()
            // The first certificate is the signing certificate of each signer.
            val certificate=certs.sliceField()
            require(certificate.remaining() in 1..128*1024)
            val bytes=ByteArray(certificate.remaining());certificate.get(bytes)
            val parsed=CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(bytes))
            result.add(MessageDigest.getInstance("SHA-256").digest(parsed.encoded).joinToString(":"){"%02X".format(it.toInt() and 255)})
        }
        return result.toList()
    }
    fun declaredFingerprints(file:File):List<String> = runCatching{
        RandomAccessFile(file,"r").use{r->
            val length=r.length()
            require(length>=22)
            val tail=ByteArray(minOf(length,65557).toInt());r.seek(length-tail.size);r.readFully(tail)
            val b=ByteBuffer.wrap(tail).order(ByteOrder.LITTLE_ENDIAN)
            val eocd=(tail.size-22 downTo 0).firstOrNull{i->
                b.getInt(i)==0x06054b50&&i+22+(b.getShort(i+20).toInt() and 65535)==tail.size
            }?:return@use emptyList()
            val central=b.getInt(eocd+16).toLong() and 0xffffffffL
            require(central>=32&&central<=length-tail.size+eocd)
            val footer=ByteArray(24);r.seek(central-24);r.readFully(footer)
            require(footer.copyOfRange(8,24).contentEquals(magic))
            val size=ByteBuffer.wrap(footer).order(ByteOrder.LITTLE_ENDIAN).long
            require(size in 24L..MAX_BLOCK&&central>=size+8)
            val start=central-size-8
            r.seek(start)
            fun readLongLE()=java.lang.Long.reverseBytes(r.readLong())
            require(readLongLE()==size)
            val found=HashMap<Int,ByteArray>();var count=0
            while(r.filePointer<central-24){
                require(++count<=1024&&central-24-r.filePointer>=8)
                val n=readLongLE();require(n>=4&&n<=central-24-r.filePointer)
                val id=Integer.reverseBytes(r.readInt())
                val end=r.filePointer+n-4
                if(id in schemes&&n-4<=MAX_VALUE){
                    require(id !in found)
                    found[id]=ByteArray((n-4).toInt()).also{r.readFully(it)}
                }else r.seek(end)
                require(r.filePointer==end)
            }
            require(r.filePointer==central-24)
            schemes.firstNotNullOfOrNull{id->found[id]?.let(::fingerprints)}.orEmpty()
        }
    }.getOrDefault(emptyList())
}
