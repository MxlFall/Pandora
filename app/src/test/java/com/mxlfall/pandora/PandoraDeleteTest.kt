package com.mxlfall.pandora

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PandoraDeleteTest {
    @get:Rule val tmp=TemporaryFolder()
    private val bin by lazy { PandoraTrash(File(tmp.root,"trash"),File(tmp.root,"index.json")) }
    private fun fresh(name:String)=tmp.newFile(name).apply{writeText("conteúdo de $name")}

    @Test fun recoverableAndPermanentAreSeparate(){
        val source=fresh("a")
        assertEquals(1,bin.deleteSelection(listOf(source),false).succeeded)
        assertFalse(source.exists())
        bin.restore(bin.list().single())
        assertEquals("conteúdo de a",source.readText())
        assertTrue(bin.list().isEmpty())
        val folder=tmp.newFolder("pasta")
        File(folder,"b").writeText("B")
        assertEquals(2,bin.deleteSelection(listOf(source,folder),true).succeeded)
        assertFalse(folder.exists());assertFalse(source.exists());assertTrue(bin.list().isEmpty())
    }
    @Test fun cancelledAndPartial(){
        val a=fresh("a");val b=fresh("b")
        PandoraOperation.current.set(PandoraOperation("cancel").apply{cancel()})
        try { assertEquals(0,bin.deleteSelection(listOf(a,b),true).succeeded) }
        finally { PandoraOperation.current.remove() }
        assertTrue(a.exists()&&b.exists())
        val denied=bin.deleteSelection(listOf(a,b),true,{if(it==a)it.delete() else throw SecurityException("denied")})
        assertEquals(1,denied.succeeded);assertEquals(1,denied.failures.size);assertTrue(b.exists())
    }
    @Test fun providerRefusalKeepsSourceAndRecoverableCopy(){
        val a=fresh("a")
        val result=bin.deleteSelection(listOf(a),false,{false})
        assertEquals(0,result.succeeded);assertTrue(result.failures.isNotEmpty())
        assertEquals(a.readText(),bin.stored(bin.list().single()).readText())
    }
    @Test fun noPermanentFallbackWhenBinFails(){
        val a=fresh("a")
        val broken=PandoraTrash(fresh("not-a-folder"),File(tmp.root,"x.json"))
        val result=broken.deleteSelection(listOf(a),false)
        assertEquals(0,result.succeeded);assertTrue(result.failures.isNotEmpty());assertTrue(a.exists())
    }
}
