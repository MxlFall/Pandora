package com.mxlfall.pandora

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.media.MediaMetadataRetriever
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.zip.ZipFile

@RunWith(AndroidJUnit4::class)
class PandoraConversionRuntimeTest {
    private fun exercise(block:(File,File)->Unit){
        val root=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"conversion-"+UUID.randomUUID())
        check(root.mkdir())
        val output=File(root,"output").apply{check(mkdir())}
        try{block(root,output)}finally{root.deleteRecursively()}
    }
    private fun png(file:File,color:Int):File{
        val bitmap=Bitmap.createBitmap(32,24,Bitmap.Config.ARGB_8888)
        try{
            bitmap.eraseColor(color)
            bitmap.setPixel(0,0,Color.TRANSPARENT)
            file.outputStream().use{assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))}
        }finally{bitmap.recycle()}
        return file
    }
    private fun convert(source:File,output:File,route:String,quality:Int=95)=
        PandoraModuleConversion.convert(source,output,route,4_000_000L,quality){error("Unexpected RPG decoder")}
    private fun pixels(file:File,w:Int,h:Int){
        val image=BitmapFactory.decodeFile(file.absolutePath)?:error("Image output could not be decoded")
        try{assertEquals(w,image.width);assertEquals(h,image.height)}finally{image.recycle()}
    }
    private fun pages(file:File,count:Int){
        val fd=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY)
        PdfRenderer(fd).use{assertEquals(count,it.pageCount)}
    }
    @Test fun localImagesKeepOriginalsAndAvoidOverwrite()=exercise{root,output->
        val source=png(File(root,"source.png"),Color.RED)
        val original=source.readBytes()
        val webp=convert(source,output,"image-webp",100)
        pixels(webp,32,24)
        assertEquals("RIFF",webp.inputStream().use{String(ByteArray(4).also{bytes->java.io.DataInputStream(it).readFully(bytes)},Charsets.US_ASCII)})
        val jpeg=convert(source,output,"image-jpg",95)
        pixels(jpeg,32,24)
        val duplicate=convert(source,output,"image-jpg")
        assertNotEquals(jpeg.name,duplicate.name)
        val back=convert(webp,output,"image-png")
        pixels(back,32,24)
        assertArrayEquals(original,source.readBytes())
        val invalid=File(root,"bad.png").apply{writeText("invalid")}
        assertTrue(runCatching{convert(invalid,output,"image-webp")}.isFailure)
        assertFalse(output.listFiles().orEmpty().any{it.name.startsWith(".pandora-")})
    }
    @Test fun sanitizedVectorIsRasterizedLocally()=exercise{root,output->
        val source=File(root,"drawing.svg").apply{writeText("""<svg xmlns="http://www.w3.org/2000/svg" width="48" height="32" viewBox="0 0 48 32"><rect width="48" height="32" fill="#ff0000"/></svg>""")}
        val original=source.readBytes()
        val file=convert(source,output,"image-png")
        val bitmap=BitmapFactory.decodeFile(file.absolutePath)?:error("Missing PNG")
        try{assertEquals(48,bitmap.width);assertEquals(32,bitmap.height);assertEquals(Color.RED,bitmap.getPixel(24,16))}finally{bitmap.recycle()}
        assertArrayEquals(original,source.readBytes())
    }
    @Test fun documentsPreserveSelectionOrderAndPageCount()=exercise{root,output->
        val selected=listOf(png(File(root,"z.png"),Color.RED),png(File(root,"a.png"),Color.BLUE))
        val originals=selected.map{it.readBytes()}
        val pdf=PandoraConversionDocuments.convert(selected,output,"images-pdf",4_000_000)
        pages(pdf,2)
        val cbz=PandoraConversionDocuments.convert(selected,output,"images-cbz",4_000_000)
        ZipFile(cbz).use{zip->
            assertArrayEquals(originals[0],zip.getInputStream(zip.getEntry("pagina_001.png")).use{it.readBytes()})
            assertArrayEquals(originals[1],zip.getInputStream(zip.getEntry("pagina_002.png")).use{it.readBytes()})
        }
        pages(PandoraConversionDocuments.convert(listOf(cbz),output,"comic-pdf",4_000_000),2)
        ZipFile(PandoraConversionDocuments.convert(listOf(pdf),output,"pdf-cbz",4_000_000)).use{assertEquals(2,it.size())}
        val directory=convert(pdf,output,"pdf-png")
        assertEquals(listOf("pagina_001.png","pagina_002.png"),directory.list().orEmpty().sorted())
        selected.forEachIndexed{i,f->assertArrayEquals(originals[i],f.readBytes())}
        assertFalse(output.listFiles().orEmpty().any{it.name.startsWith(".pandora-")})
    }
    private fun wav(file:File):File{
        // One second of synthetic silence, no third-party audio.
        val frames=44100
        val buffer=ByteBuffer.allocate(44+frames*2).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray()).putInt(36+frames*2).put("WAVEfmt ".toByteArray())
        buffer.putInt(16).putShort(1).putShort(1).putInt(44100).putInt(88200).putShort(2).putShort(16)
        buffer.put("data".toByteArray()).putInt(frames*2)
        file.writeBytes(buffer.array())
        return file
    }
    private fun duration(file:File){
        val retriever=MediaMetadataRetriever()
        try{
            retriever.setDataSource(file.absolutePath)
            val ms=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            assertTrue("Invalid audio duration: "+ms,ms!=null&&ms in 850L..1200L)
        }finally{retriever.release()}
    }
    @Test fun offlineAudioProducesRealContainersAndCleansFailures()=exercise{root,output->
        val source=wav(File(root,"source.wav"))
        val original=source.readBytes()
        val aac=convert(source,output,"media-m4a")
        duration(aac)
        val flac=convert(source,output,"media-flac")
        assertEquals("fLaC",flac.inputStream().use{String(ByteArray(4).also{bytes->java.io.DataInputStream(it).readFully(bytes)},Charsets.US_ASCII)})
        duration(flac)
        val decoded=convert(flac,output,"media-wav")
        duration(decoded)
        assertArrayEquals(original,source.readBytes())
        val invalid=File(root,"broken.mp3").apply{writeText("not an audio file")}
        assertTrue(runCatching{convert(invalid,output,"media-wav")}.isFailure)
        assertFalse(output.listFiles().orEmpty().any{it.name.startsWith(".pandora-")})
    }
    @Test fun extractsAudioFromLocalVideo()=exercise{root,output->
        val source=wav(File(root,"audio.wav"))
        val video=File(root,"video.mp4")
        val fixture=FFmpegKit.executeWithArguments(arrayOf("-hide_banner","-loglevel","error","-f","lavfi","-i","color=c=black:s=64x48:r=5:d=1","-i",source.absolutePath,"-c:v","mpeg4","-c:a","aac","-shortest","-y",video.absolutePath))
        assertTrue("Synthetic video creation failed: "+fixture.output,ReturnCode.isSuccess(fixture.returnCode))
        val original=video.readBytes()
        duration(convert(video,output,"media-wav"))
        assertArrayEquals(original,video.readBytes())
    }
}
