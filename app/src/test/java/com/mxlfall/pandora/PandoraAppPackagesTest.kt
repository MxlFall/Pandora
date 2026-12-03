package com.mxlfall.pandora
import org.junit.Assert.*
import org.junit.Test
class PandoraAppPackagesTest{
    @Test fun mainApkMustBeUnambiguous(){
        assertEquals("base.apk",PandoraAppPackages.mainApk(listOf("base.apk","split_1.apk"),null))
        assertEquals("com.test.apk",PandoraAppPackages.mainApk(listOf("com.test.apk","config.apk"),"com.test"))
        assertEquals("one.apk",PandoraAppPackages.mainApk(listOf("one.apk"),null))
        assertNull(PandoraAppPackages.mainApk(listOf("one.apk","two.apk"),null))
        assertNull(PandoraAppPackages.mainApk(listOf("base.apk","dir/base.apk"),null))
    }
}
