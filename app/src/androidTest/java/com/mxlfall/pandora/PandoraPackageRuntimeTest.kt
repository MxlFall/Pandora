package com.mxlfall.pandora

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class PandoraPackageRuntimeTest {
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private fun exercise(block:(File,File)->Unit){
        val context=instrumentation.targetContext
        val root=File(context.cacheDir,"package-test-"+UUID.randomUUID()).apply{check(mkdir())}
        // The app's own signed debug APK, not a third-party executable.
        val source=File(context.applicationInfo.sourceDir)
        try{block(root,source)}finally{root.deleteRecursively()}
    }
    private fun bundle(file:File,source:File,obb:Boolean=false,duplicate:Boolean=false):File{
        ZipOutputStream(file.outputStream().buffered()).use{zip->
            zip.setLevel(0)
            fun entry(name:String){zip.putNextEntry(ZipEntry(name));source.inputStream().use{it.copyTo(zip)};zip.closeEntry()}
            entry("unusual-name.apk")
            if(duplicate)entry("second-base.apk")
            if(obb){zip.putNextEntry(ZipEntry("Android/obb/com.mxlfall.pandora/main.1.com.mxlfall.pandora.obb"));zip.write(byteArrayOf(1,2,3));zip.closeEntry()}
        }
        return file
    }
    @Test fun readsRealSignedApkAndBundleWithoutReplacingOriginal()=exercise{root,source->
        val apk=File(root,"original.apk");source.copyTo(apk)
        val context=instrumentation.targetContext
        val direct=PandoraAppPackages.packageDetails(context,apk)
        assertEquals(context.packageName,direct.getString("package"))
        val signatures=direct.getJSONArray("signatures")
        assertTrue(signatures.length()>0)
        val installed= context.packageManager.getPackageInfo(context.packageName,android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
        val fingerprint=java.security.MessageDigest.getInstance("SHA-256").digest(installed.signingInfo!!.apkContentsSigners.first().toByteArray()).joinToString(":"){"%02X".format(it.toInt() and 255)}
        assertTrue((0 until signatures.length()).any{signatures.getString(it)==fingerprint})
        assertTrue(PandoraApkCertificates.declaredFingerprints(apk).contains(fingerprint))
        assertTrue(direct.getInt("minSdk")<=Build.VERSION.SDK_INT)
        val xapk=bundle(File(root,"original.xapk"),apk)
        val plan=PandoraPackagePlan.inspect(xapk,root)
        assertEquals("unusual-name.apk",plan.base.name);assertEquals(context.packageName,plan.base.manifest.pkg)
        assertNull(plan.issue);assertEquals(1,plan.selected.size)
        val inner=PandoraArchiveAccess.materialize(root,xapk,"unusual-name.apk")
        assertEquals(apk.length(),inner.length())
        assertTrue(apk.inputStream().use{a->inner.inputStream().use{b->
            val aa=ByteArray(65536);val bb=ByteArray(65536);var same=true
            while(true){val n=a.read(aa);val m=b.read(bb);if(n!=m){same=false;break};if(n<0)break;if(!aa.copyOf(n).contentEquals(bb.copyOf(m))){same=false;break}}
            same
        }})
        assertFalse(root.listFiles().orEmpty().any{it.name.startsWith("pandora-package-inspect-")})
    }
    @Test fun stageIntoRealSystemInstallerThenAbandonWithoutInstalling()=exercise{root,source->
        val context=instrumentation.targetContext
        val packageFile=bundle(File(root,"test.apks"),source)
        val installer=context.packageManager.packageInstaller
        val staged=PandoraAppPackages.stageInstall(context,packageFile)
        try{
            val info=installer.getSessionInfo(staged.sessionId)?:error("System session unavailable")
            assertEquals(context.packageName,info.appPackageName)
            installer.openSession(staged.sessionId).use{session->assertEquals(listOf("base.apk"),session.names.toList())}
        }finally{installer.abandonSession(staged.sessionId)}
        assertTrue(packageFile.isFile)
    }
    @Test fun signedSplitBundleUsesManifestIdentityAndSystemSession()=exercise{root,_->
        val context=instrumentation.targetContext
        val file=File(root,"signed-split.xapk")
        instrumentation.context.assets.open("package-fixtures/signed-split.xapk").use{input->file.outputStream().use{input.copyTo(it)}}
        val bytes=file.readBytes()
        val plan=PandoraPackagePlan.inspect(file,root)
        assertEquals("com.mxlfall.pandora.fixture",plan.base.manifest.pkg)
        assertEquals("nested/nonstandard-main.apk",plan.base.name)
        assertNull(plan.issue);assertEquals(2,plan.selected.size)
        val staged=PandoraAppPackages.stageInstall(context,file)
        val installer=context.packageManager.packageInstaller
        try{
            installer.openSession(staged.sessionId).use{session->assertEquals(setOf("base.apk","split_1.apk"),session.names.toSet())}
        }finally{installer.abandonSession(staged.sessionId)}
        assertArrayEquals(bytes,file.readBytes())
    }
    @Test fun obbAndMalformedBundlesAreNotSilentlyInstalled()=exercise{root,source->
        val context=instrumentation.targetContext
        val obb=bundle(File(root,"data.xapk"),source,obb=true)
        val data=PandoraPackagePlan.inspect(obb,root)
        assertEquals(1,data.obb.size)
        assertTrue(runCatching{PandoraAppPackages.stageInstall(context,obb)}.isFailure)
        val ambiguous=bundle(File(root,"ambiguous.apks"),source,duplicate=true)
        assertTrue(runCatching{PandoraPackagePlan.inspect(ambiguous,root)}.isFailure)
        assertTrue(obb.isFile&&ambiguous.isFile)
    }
}
