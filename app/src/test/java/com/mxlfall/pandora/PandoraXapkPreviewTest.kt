package com.mxlfall.pandora

import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class PandoraXapkPreviewTest {
    @Test fun selectsUnambiguousMainApk(){
        assertEquals("base.apk",PandoraXapkPreview.chooseApk(listOf("base.apk","split_config.arm64.apk"),null))
        assertEquals("com.example.apk",PandoraXapkPreview.chooseApk(listOf("com.example.apk","config.en.apk"),"com.example"))
        assertEquals("app.apk",PandoraXapkPreview.chooseApk(listOf("manifest.json","app.apk"),null))
        assertNull(PandoraXapkPreview.chooseApk(listOf("a.apk","b.apk"),null))
        assertNull(PandoraXapkPreview.chooseApk(listOf("base.apk","other/base.apk"),null))
        assertNull(PandoraXapkPreview.chooseApk(listOf("config.en.apk"),null))
        assertNull(PandoraXapkPreview.chooseApk(listOf("../base.apk"),null))
        assertNull(PandoraXapkPreview.chooseApk(listOf("base.apk","base.apk"),null))
    }

    @Test fun acceptsOnlyExactSafeBoundedDeclaredIcon(){
        val entry=ZipEntry("images/icon.png").apply{size=64;crc=123}
        assertSame(entry,PandoraXapkPreview.declaredIconEntry(listOf(entry),"images/icon.png"))
        for(name in listOf("../images/icon.png","/images/icon.png","images//icon.png","images/./icon.png","images\\icon.png","images:icon.png","images/icon.svg")){
            assertNull(PandoraXapkPreview.declaredIconEntry(listOf(ZipEntry(name).apply{size=64;crc=123}),name))
        }
        assertNull(PandoraXapkPreview.declaredIconEntry(listOf(entry,entry),"images/icon.png"))
        val huge=ZipEntry("icon.png").apply{size=3L*1024*1024;crc=123}
        assertNull(PandoraXapkPreview.declaredIconEntry(listOf(huge),"icon.png"))
    }

    @Test fun rejectsInvalidSizesAndCrc(){
        val f=File.createTempFile("xapk-preview-test-",".xapk")
        try{
            val payload=byteArrayOf(19,42,103,87)
            ZipOutputStream(f.outputStream()).use{zip->
                val entry=ZipEntry("icon.png").apply{
                    method=ZipEntry.STORED;size=payload.size.toLong();compressedSize=size
                    crc=CRC32().apply{update(payload)}.value
                }
                zip.putNextEntry(entry);zip.write(payload);zip.closeEntry()
            }
            ZipFile(f).use{zip->
                val e=zip.getEntry("icon.png")
                assertArrayEquals(payload,PandoraXapkPreview.readVerified(zip,e,4))
                assertTrue(runCatching{PandoraXapkPreview.readVerified(zip,e,3)}.isFailure)
            }
            // Stored ZIP local header is 30 bytes followed by its name and
            // optional extra field; mutate only a data byte, not central CRC.
            java.io.RandomAccessFile(f,"rw").use{r->
                r.seek(26)
                fun littleShort():Int=r.readUnsignedByte() or (r.readUnsignedByte() shl 8)
                val start=30L+littleShort()+littleShort()
                r.seek(start);r.writeByte(20)
            }
            ZipFile(f).use{zip->
                assertTrue(runCatching{PandoraXapkPreview.readVerified(zip,zip.getEntry("icon.png"),4)}.isFailure)
            }
        }finally{f.delete()}
    }
}
