package com.mxlfall.pandora

import java.io.File
import java.io.RandomAccessFile
import java.io.InterruptedIOException
import kotlin.math.roundToInt

/** Saved layer descriptors in the observed v14.1.x footer profile. Unknown
 * profiles must keep the ordinary flattened preview, not fabricate layers. */
internal object PandoraIpvMetadata {
    data class Layer(val id: Int, val visible: Boolean, val opacity: Int, val name: String? = null)
    data class Document(val width: Int, val height: Int, val layers: List<Layer>)

    private fun hex(s: String): ByteArray = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    // The two plain raster descriptor profiles present in the reference file.
    // The rest of the descriptor includes undocumented flags: do not infer
    // clipping, masks, groups or blend modes from unknown bits.
    private val plain = hex("ffffffff800000000000ffffffff00000000fffffffb0000000080000000ffffffff")
    private val plainAlt = hex("fffffffffffffffc0000ffffffff00000000fffffffb0000000080000000ffffffff")
    private val plainZero = hex("ffffffff000000000000ffffffff00000000fffffffb0000000080000000ffffffff")
    private val special = hex("ffffffff800000000000ffffffff00000000800000000000000080000000ffffffff")
    private const val IMAGE = 0x01000500
    private const val END = 0x01000600
    private const val HEADER = 0x01000100

    fun read(file: File): Document = RandomAccessFile(file, "r").use { r ->
        val length = r.length()
        val modified = file.lastModified()
        require(length >= 12 && r.readInt() == HEADER) { "Estrutura IPV desconhecida." }
        var at = 0L
        var records = 0
        val images = linkedSetOf<Int>()
        var invalidImages = false
        var composite = false
        var background = false
        var backgroundSize:Pair<Int,Int>?=null
        while (at < length) {
            if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
            require(++records <= 2_000_000 && length-at >= 12)
            r.seek(at)
            val type = r.readInt()
            val n = r.readInt()
            require(type ushr 24 in 1..3 && type and 255 == 0 && n in 0..Int.MAX_VALUE-8 &&
                n.toLong() <= length-at-12)
            val payload = at+8
            val end = payload+n
            if (type == IMAGE) {
                if (n < 22) invalidImages = true
                else {
                    r.seek(payload+8)
                    val id = r.readInt()
                    val flag = r.readInt()
                    val code = r.readUnsignedShort()
                    val bytes = r.readInt()
                    if (bytes != n-22 || composite) invalidImages = true
                    else if (id >= 0 && !background && flag == 1 && code == 0x0400 &&
                        bytes >= 4 && r.readInt() == 0x52504e47) {
                        if (images.size >= 512 || !images.add(id)) invalidImages = true
                    } else if (id == -1 && flag == 1 && code == 0x0400 && !background) {
                        // Newer files store an empty RPNG descriptor for the special background.
                        if(bytes==0) background=true
                        else if(bytes==53 && r.readInt()==0x52504e47 && r.readInt()==45 && r.readInt()==0 && r.readUnsignedByte() in setOf(0,4)){
                            val w=r.readInt();val h=r.readInt()
                            val empty=(0 until 7).all{r.readInt()==0}
                            val fill=r.readInt()
                            if(empty&&w in 1..32768&&h in 1..32768&&fill and 255==0){background=true;backgroundSize=w to h}
                            else invalidImages=true
                        }else invalidImages=true
                    } else if (id == -1 && flag == 0 && code == 0 && bytes >= 33) composite = true
                    else invalidImages = true
                }
            } else if (type == END) {
                require(end+4 == length && n in 1..2_097_152 && !invalidImages && composite &&
                    background && images.isNotEmpty()) { "Seção final de camadas IPV não reconhecida." }
                r.seek(payload)
                val footer = ByteArray(n).also { r.readFully(it) }
                require(r.readInt() == -(n+8) && r.length() == length && file.lastModified() == modified)
                val doc = parseFooter(footer)
                require(backgroundSize==null||backgroundSize==(doc.width to doc.height)){"Fundo IPV incompatível."}
                require(doc.layers.map { it.id }.toSet() == images) { "Camadas IPV incompletas." }
                return@use doc
            } else {
                images.clear()
                invalidImages = false
                composite = false
                background = false
                backgroundSize=null
            }
            r.seek(end)
            require(r.readInt() == -(n+8))
            at = end+4
        }
        error("Projeto IPV incompleto.")
    }

    internal fun parseFooter(footer: ByteArray): Document {
        val b = java.nio.ByteBuffer.wrap(footer)
        require(b.int == 0x582) { "Versão de camadas IPV não reconhecida." }
        fun skipText() {
            val len = b.short.toInt() and 0xffff
            require(len <= b.remaining())
            b.position(b.position()+len)
        }
        skipText() // document identifier
        skipText() // title
        require(b.remaining() >= 58)
        b.position(b.position()+50)
        val w = b.int
        val h = b.int
        require(w in 1..32768 && h in 1..32768 && w.toLong()*h <= 300_000_000L)
        skipText() // author
        require(b.remaining() >= 14)
        // Six reserved bytes in the recognized profile.
        repeat(6) { require(b.get().toInt() == 0) }
        val count = b.int
        val descriptors = b.int
        require(count in 1..512 && descriptors == count+1 && b.remaining() >= descriptors*59)
        val layers = ArrayList<Layer>(count)
        repeat(descriptors) { i ->
            require(b.int == 0x03000402)
            val size=b.int
            require(size in 47..4143&&b.remaining()>=size+4)
            val end=b.position()+size
            val id = b.int
            val visible = b.get().toInt()
            val opacity = b.float
            require(visible in 0..1 && opacity.isFinite() && opacity in 0f..1f && b.int == 0) {
                "Visibilidade, opacidade ou modo IPV não suportado."
            }
            // A UTF-8 layer name can be inserted after the first eight flag bytes.
            val prefix=ByteArray(8).also{b.get(it)}
            val nameLength=b.short.toInt() and 0xffff
            require(nameLength==size-47)
            val nameBytes=ByteArray(nameLength).also{b.get(it)}
            val name=if(nameLength==0)null else Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(nameBytes)).toString()
            val suffix=ByteArray(24).also{b.get(it)}
            val flags=prefix+byteArrayOf(0,0)+suffix
            require(b.position()==end&&b.int==-(size+8))
            if (i == count) {
                require(id == -1 && visible == 1 && flags.contentEquals(special)) {
                    "Fundo especial IPV não reconhecido."
                }
            } else {
                require(id >= 0 && layers.none { it.id == id } &&
                    (flags.contentEquals(plain) || flags.contentEquals(plainAlt) || flags.contentEquals(plainZero))) {
                    "Camada IPV com recursos não suportados."
                }
                layers.add(Layer(id, visible == 1, (opacity*255f).roundToInt(),name))
            }
        }
        return Document(w,h,layers)
    }
}
