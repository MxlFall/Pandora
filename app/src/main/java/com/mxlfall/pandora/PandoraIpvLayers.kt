package com.mxlfall.pandora

import java.io.Closeable
import java.io.File
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.file.Files
import kotlin.math.abs
import kotlin.math.sqrt

/** Plain IPV layers in the recognized saved profile. Store decoded pixels in
 * disposable private files, not in full-canvas Android bitmaps. No source writes. */
internal object PandoraIpvLayers {
    private const val CACHE_LIMIT = 256L*1024*1024
    private const val PREVIEW_LIMIT = 3_000_000L
    data class Layer(val meta: PandoraIpvMetadata.Layer, val raster: PandoraIpvRaster.Raster, val pixels: File)
    class Document internal constructor(
        val file: File, val length: Long, val modified: Long, val width: Int, val height: Int,
        val layers: List<Layer>, private val cache: File
    ): Closeable {
        var whiteBackground: Boolean = true
            internal set
        val original: Set<Int> get() = layers.filter { it.meta.visible }.map { it.meta.id }.toSet()
        internal fun verifySource() {
            require(file.length() == length && file.lastModified() == modified) { "Projeto IPV foi alterado." }
        }
        override fun close() { cache.deleteRecursively() }
    }
    data class Thumbnail(val pixels: IntArray, val width: Int, val height: Int)

    fun open(file: File, cacheDir: File): Document {
        val length = file.length()
        val modified = file.lastModified()
        val meta = PandoraIpvMetadata.read(file)
        val rasters = PandoraIpvRaster.read(file).associateBy { it.id }
        val preview = PandoraIpvPreview.savedPreview(file) ?: error("Composição IPV indisponível.")
        require(meta.width == preview.width && meta.height == preview.height &&
            meta.width <= 30000 && meta.height <= 30000 &&
            rasters.keys == meta.layers.map { it.id }.toSet())
        require(rasters.values.all { it.canvasWidth == meta.width && it.canvasHeight == meta.height })
        val total = rasters.values.sumOf { it.width.toLong()*it.height*4 }
        val packed = rasters.values.maxOf { it.packedWidth.toLong()*it.packedHeight*4 }
        require(total+packed <= CACHE_LIMIT) { "Camadas IPV excedem o limite de cache de 256 MiB." }
        require(rasters.values.sumOf { it.width.toLong()*8 } <= 8L*1024*1024 &&
            meta.width.toLong()*meta.height <= 100_000_000L) {
            "Camadas IPV excedem o orçamento de leitura."
        }
        require(cacheDir.isDirectory && cacheDir.usableSpace >= total+packed+4*1024*1024) {
            "Espaço insuficiente para ler as camadas IPV."
        }
        val dir = Files.createTempDirectory(cacheDir.toPath(),"pandora-ipv-").toFile()
        try {
            val layers = meta.layers.map { m ->
                if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                val raster = rasters.getValue(m.id)
                val packedFile = File(dir,"packed.part")
                val raw = File(dir,"layer-" + m.id + ".argb")
                try {
                    packedFile.outputStream().buffered().use { out ->
                        val bytes = ByteArray(raster.packedWidth*4)
                        val b = ByteBuffer.wrap(bytes)
                        PandoraIpvPng.read(file,raster.pngOffset,raster.pngSize,raster.packedWidth,raster.packedHeight) { _, row ->
                            b.clear()
                            row.forEach { b.putInt(it) }
                            out.write(bytes)
                        }
                    }
                    RandomAccessFile(packedFile,"r").use { source ->
                        require(source.length() == raster.packedWidth.toLong()*raster.packedHeight*4)
                        RandomAccessFile(raw,"rw").use { out ->
                            val packedBytes = ByteArray(raster.packedWidth*4)
                            val packedBuffer = ByteBuffer.wrap(packedBytes).asIntBuffer()
                            val rawBytes = ByteArray(raster.width*4)
                            val rawBuffer = ByteBuffer.wrap(rawBytes).asIntBuffer()
                            PandoraIpvRaster.expand(raster,{ y,row ->
                                source.seek(y.toLong()*packedBytes.size)
                                source.readFully(packedBytes)
                                packedBuffer.position(0); packedBuffer.get(row)
                            },{ _,y,row ->
                                rawBuffer.position(0); rawBuffer.put(row)
                                out.seek((y-raster.top).toLong()*rawBytes.size)
                                out.write(rawBytes)
                            })
                            require(out.length() == raster.width.toLong()*raster.height*4)
                        }
                    }
                } finally { packedFile.delete() }
                Layer(m,raster,raw)
            }
            val doc = Document(file,length,modified,meta.width,meta.height,layers,dir)
            doc.verifySource()
            // The footer order is bottom-to-top in the reference. Refuse any
            // project whose saved composite cannot be reproduced within one
            // quantization step per channel, even if its metadata parses.
            doc.whiteBackground = matches(doc,preview,true)
            require(doc.whiteBackground || matches(doc,preview,false)) {
                "A composição das camadas IPV não corresponde à imagem salva."
            }
            doc.verifySource()
            return doc
        } catch (e: Throwable) {
            dir.deleteRecursively()
            throw e
        }
    }

    private class Rows(private val layer: Layer): Closeable {
        private val file = RandomAccessFile(layer.pixels,"r")
        val bytes = ByteArray(layer.raster.width*4)
        val pixels = IntArray(layer.raster.width)
        val buffer = ByteBuffer.wrap(bytes).asIntBuffer()
        private var previous = -1
        fun at(y: Int): IntArray {
            if (previous != y) {
                require(y in 0 until layer.raster.height)
                file.seek(y.toLong()*bytes.size)
                file.readFully(bytes)
                buffer.position(0);buffer.get(pixels)
                previous = y
            }
            return pixels
        }
        override fun close() { file.close() }
    }

    private class Composer(doc: Document, ids: Set<Int>, private val white: Boolean): Closeable {
        private val rows = ArrayList<Pair<Layer,Rows>>()
        init {
            require(ids.all { id -> doc.layers.any { it.meta.id == id } })
            try {
                for (layer in doc.layers) if (layer.meta.id in ids && layer.meta.opacity > 0)
                    rows.add(layer to Rows(layer))
            } catch (e: Throwable) { close(); throw e }
        }
        fun row(sourceY: Int, xs: IntArray, result: IntArray) {
            if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
            result.fill(if (white) -1 else 0)
            for ((layer, reader) in rows) {
                val r = layer.raster
                if (sourceY < r.top || sourceY >= r.top+r.height) continue
                val pixels = reader.at(sourceY-r.top)
                val first = lowerBound(xs,r.left)
                val end = lowerBound(xs,r.left+r.width)
                for (i in first until end)
                    result[i] = over(result[i],pixels[xs[i]-r.left],layer.meta.opacity)
            }
        }
        private fun lowerBound(values: IntArray, value: Int): Int {
            var lo = 0
            var hi = values.size
            while (lo < hi) {
                val mid = (lo+hi)/2
                if (values[mid] < value) lo = mid+1 else hi = mid
            }
            return lo
        }
        override fun close() { rows.forEach { runCatching { it.second.close() } };rows.clear() }
    }

    private fun matches(doc: Document, preview: PandoraIpvPreview.Preview, white: Boolean): Boolean {
        val xs = IntArray(doc.width) { it }
        val expected = IntArray(doc.width)
        var valid = true
        Composer(doc,doc.original,white).use { composer ->
            PandoraIpvPng.read(doc.file,preview.offset,preview.size,doc.width,doc.height) { y,saved ->
                if (!valid) return@read
                composer.row(y,xs,expected)
                for (x in saved.indices) {
                    val a = saved[x]; val b = expected[x]
                    // Fully transparent RGB values have no visible meaning.
                    if (a ushr 24 == 0 && b ushr 24 == 0) continue
                    if (abs((a ushr 24)-(b ushr 24)) > 1 ||
                        abs((a ushr 16 and 255)-(b ushr 16 and 255)) > 1 ||
                        abs((a ushr 8 and 255)-(b ushr 8 and 255)) > 1 ||
                        abs((a and 255)-(b and 255)) > 1) {
                        valid = false
                        break
                    }
                }
            }
        }
        return valid
    }

    internal fun over(dst: Int,src: Int,opacity: Int): Int {
        val alpha = (src ushr 24)*opacity
        if (alpha == 0) return dst
        if (alpha == 65025) return src
        val da = dst ushr 24
        val inverse = 65025-alpha
        if (da == 255) {
            fun c(shift: Int) = (((src ushr shift and 255)*alpha+(dst ushr shift and 255)*inverse+32512)/65025)
            return (255 shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
        }
        val sw = alpha*255L
        val dw = inverse*da.toLong()
        val weight = sw+dw
        fun c(shift: Int) = (((src ushr shift and 255)*sw+(dst ushr shift and 255)*dw+weight/2)/weight).toInt()
        val a = ((weight+32512)/65025).toInt()
        return (a shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
    }

    fun dimensions(doc: Document, maxPixels: Long, maxSide: Int): Pair<Int,Int> {
        val factor = minOf(1.0, maxSide.toDouble()/maxOf(doc.width,doc.height),
            sqrt(maxPixels.toDouble()/(doc.width.toDouble()*doc.height)))
        return maxOf(1,(doc.width*factor).toInt()) to maxOf(1,(doc.height*factor).toInt())
    }
    private fun coordinate(i: Int, source: Int, dest: Int): Int =
        (((2L*i+1)*source)/(2L*dest)).toInt().coerceAtMost(source-1)

    fun renderBands(doc: Document, ids: Set<Int>, w: Int, h: Int,
                    emit: (Int,Int,IntArray)->Unit) {
        require(w in 1..doc.width && h in 1..doc.height)
        doc.verifySource()
        val xs = IntArray(w) { coordinate(it,doc.width,w) }
        val row = IntArray(w)
        Composer(doc,ids,doc.whiteBackground).use { composer ->
            for (y in 0 until h) {
                composer.row(coordinate(y,doc.height,h),xs,row)
                emit(y,1,row)
            }
        }
        doc.verifySource()
    }
    fun render(doc: Document, ids: Set<Int>, w: Int, h: Int): IntArray {
        require(w > 0 && h > 0 && w.toLong()*h <= PREVIEW_LIMIT)
        val result = IntArray(w*h)
        renderBands(doc,ids,w,h) { y,_,row -> row.copyInto(result,y*w) }
        return result
    }
    fun renderRegion(doc:Document,ids:Set<Int>,left:Int,top:Int,right:Int,bottom:Int,sample:Int):IntArray{
        require(left in 0 until right&&top in 0 until bottom&&right<=doc.width&&bottom<=doc.height&&sample>0)
        val w=(right-left-1)/sample+1;val h=(bottom-top-1)/sample+1
        require(w.toLong()*h<=PREVIEW_LIMIT)
        doc.verifySource()
        val xs=IntArray(w){left+it*sample};val row=IntArray(w);val result=IntArray(w*h)
        Composer(doc,ids,doc.whiteBackground).use{composer->
            for(y in 0 until h){composer.row(top+y*sample,xs,row);row.copyInto(result,y*w)}
        }
        doc.verifySource()
        return result
    }
    fun thumbnail(doc: Document, id: Int): Thumbnail {
        doc.verifySource()
        val layer = doc.layers.first { it.meta.id == id }
        val r = layer.raster
        val scale = minOf(1.0,64.0/maxOf(r.width,r.height))
        val w = maxOf(1,(r.width*scale).toInt());val h = maxOf(1,(r.height*scale).toInt())
        val pixels = IntArray(w*h)
        Rows(layer).use { raw ->
            for (y in 0 until h) {
                if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                val row = raw.at(coordinate(y,r.height,h))
                for (x in 0 until w) pixels[y*w+x] = row[coordinate(x,r.width,w)]
            }
        }
        doc.verifySource()
        return Thumbnail(pixels,w,h)
    }
}
