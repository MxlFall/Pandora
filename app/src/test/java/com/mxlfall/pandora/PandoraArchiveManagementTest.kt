package com.mxlfall.pandora
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PandoraArchiveManagementTest {
    @get:Rule val temp=TemporaryFolder()
    @Test fun moveVerifiesExactContentsBeforeRemoving(){
        val root=temp.newFolder("source")
        File(root,"a.txt").writeText("original")
        File(root,"empty").mkdir()
        val zip=PandoraArchiveWriter.create(listOf(root),temp.root,"destination.zip","ZIP",1)
        val snapshot=PandoraArchiveManagement.snapshot(root)
        PandoraArchiveManagement.verifyRoot(zip,"","source",snapshot)
        File(root,"a.txt").writeText("modified")
        assertTrue(runCatching{PandoraArchiveManagement.removeVerified(root,snapshot)}.isFailure)
        assertTrue(root.exists())
        File(root,"a.txt").writeText("original")
        PandoraArchiveManagement.removeVerified(root,snapshot)
        assertFalse(root.exists())
        PandoraArchiveManagement.verifyRoot(zip,"","source",snapshot)
    }
    @Test fun conflictNamesAndAliasedAdd(){
        val first=temp.newFile("a.txt").apply{writeText("old")}
        val zip=PandoraArchiveWriter.create(listOf(first),temp.root,"file.zip","ZIP",1)
        val second=File(temp.newFolder("new"),"a.txt").apply{writeText("new")}
        val names=mutableSetOf("a.txt")
        val alias=PandoraArchiveManagement.uniqueName("a.txt",false,names)
        assertEquals("a (01).txt",alias)
        PandoraArchiveEditor.edit(zip,"","add",emptyList(),inputs=listOf(second),aliases=mapOf("a.txt" to alias))
        assertEquals("old" to false,PandoraArchiveBrowser.textPreview(zip,"a.txt"))
        assertEquals("new" to false,PandoraArchiveBrowser.textPreview(zip,alias))
        assertEquals(2,PandoraArchiveBrowser.allItems(zip).size)
    }
}
