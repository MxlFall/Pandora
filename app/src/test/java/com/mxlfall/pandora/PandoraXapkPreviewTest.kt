package com.mxlfall.pandora
import org.junit.Assert.*
import org.junit.Test
class PandoraXapkPreviewTest {
    @Test fun selectsUnambiguousMainApk(){
        assertEquals("base.apk",PandoraXapkPreview.chooseApk(listOf("base.apk","split_config.arm64.apk"),null))
        assertEquals("com.example.apk",PandoraXapkPreview.chooseApk(listOf("com.example.apk","config.en.apk"),"com.example"))
        assertEquals("app.apk",PandoraXapkPreview.chooseApk(listOf("manifest.json","app.apk"),null))
        assertNull(PandoraXapkPreview.chooseApk(listOf("a.apk","b.apk"),null))
        assertNull(PandoraXapkPreview.chooseApk(listOf("base.apk","other/base.apk"),null))
    }
}
