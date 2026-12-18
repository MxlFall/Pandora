package com.mxlfall.pandora

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/** Stage and verify all output before changing an original. No bitmap conversion. */
internal object PandoraPdfEditor {
    enum class Mode { EXTRACT, CUT_COPY, CUT_ORIGINAL }
    data class Outcome(val extracted:File,val remainder:File?,val replaced:Boolean)
    private fun scratch(context:Context)=MemoryUsageSetting.setupTempFileOnly().setTempDir(context.cacheDir)
    private fun checkPdf(file:File,expected:Int){
        require(file.length()>0){"PDF de saída vazio."}
        val fd=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer=try{PdfRenderer(fd)}catch(e:Exception){fd.close();throw e}
        renderer.use{require(it.pageCount==expected){"A quantidade de páginas da saída não confere."}}
        RandomAccessFile(file,"rw").use{it.fd.sync()}
    }
    private fun interrupted(){if(Thread.currentThread().isInterrupted)throw java.io.IOException("Operação interrompida.")}
    fun edit(context:Context,source:File,selection:String,mode:Mode):Outcome{
        PDFBoxResourceLoader.init(context.applicationContext)
        val input=source.canonicalFile
        require(input.isFile&&input.canRead()){"PDF inacessível."}
        require(!input.path.contains("/pandora-trash/")){"Retire o PDF da lixeira primeiro."}
        require(mode!=Mode.CUT_ORIGINAL||!PandoraPathPolicy.isInside(context.cacheDir.canonicalPath,input.path)){"Arquivo temporário somente leitura. Escolha criar cópia."}
        val root=android.os.Environment.getExternalStorageDirectory().canonicalFile
        val folder=File(root,"Documents/Pandora/PDF").canonicalFile
        require(PandoraPathPolicy.isChild(root.path,folder.path)){"Destino inválido."}
        val replace=mode==Mode.CUT_ORIGINAL
        val reads=if(replace)emptyList()else listOf(input.path)
        val writes=if(replace)listOf(input.path,folder.path)else listOf(folder.path)
        return PandoraFileTasks.locks.withAccess(reads,writes){
            require(folder.isDirectory||folder.mkdirs()){"Não foi possível criar Documents/Pandora/PDF."}
            val parent=input.parentFile?:error("Pasta original indisponível.")
            if(replace)require(parent.canWrite()&&input.canWrite()){"Sem acesso de escrita ao original. Escolha criar cópia."}
            val modified=input.lastModified();val size=input.length()
            val stem=input.nameWithoutExtension.take(90).ifBlank{"Documento"}
            val id=UUID.randomUUID().toString()
            val extracted=File(folder,stem+"_extraido_"+id.take(8)+".pdf")
            val remainder=when(mode){
                Mode.EXTRACT->null
                Mode.CUT_COPY->File(folder,stem+"_editado_"+id.take(8)+".pdf")
                Mode.CUT_ORIGINAL->input
            }
            val tmpExtract=File.createTempFile(".pandora-pdf-", ".part",folder)
            var tmpRemainder:File?=null
            var extractedPublished=false
            try{
                var selectedCount=0
                var remainingCount=0
                PDDocument.load(input,scratch(context)).use{doc->
                    require(!doc.isEncrypted){"PDF protegido: a edição não é suportada."}
                    require(doc.signatureDictionaries.isEmpty()){"PDF assinado digitalmente: edição bloqueada."}
                    require(doc.documentCatalog.acroForm==null){"PDF com formulário interativo: edição bloqueada."}
                    val selected=PandoraPdfSelection.parse(selection,doc.numberOfPages)
                    selectedCount=selected.size;remainingCount=doc.numberOfPages-selectedCount
                    require(mode==Mode.EXTRACT||remainingCount>0){"O corte deve manter pelo menos uma página."}
                    PDDocument(scratch(context)).use{out->
                        for(i in selected){
                            interrupted()
                            val original=doc.getPage(i)
                            val imported=out.importPage(original)
                            // Inherited page resources are not copied by importPage.
                            if(imported.resources==null&&original.resources!=null)imported.resources=original.resources
                        }
                        out.save(tmpExtract)
                    }
                    if(remainder!=null){
                        tmpRemainder=File.createTempFile(".pandora-pdf-", ".part",if(replace)parent else folder)
                        for(i in selected.asReversed()){interrupted();doc.removePage(i)}
                        doc.save(tmpRemainder!!)
                    }
                }
                checkPdf(tmpExtract,selectedCount)
                tmpRemainder?.let{checkPdf(it,remainingCount)}
                interrupted()
                require(input.isFile&&input.length()==size&&input.lastModified()==modified){"O original mudou durante a operação."}
                Files.move(tmpExtract.toPath(),extracted.toPath())
                extractedPublished=true
                if(remainder!=null){
                    interrupted()
                    require(input.isFile&&input.length()==size&&input.lastModified()==modified){"O original mudou durante a operação."}
                    if(replace){
                        // No copy/delete fallback: on unsupported filesystems the source stays untouched.
                        Files.move(tmpRemainder!!.toPath(),input.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
                    }else Files.move(tmpRemainder!!.toPath(),remainder.toPath())
                }
                runCatching{android.media.MediaScannerConnection.scanFile(context,listOfNotNull(extracted.path,remainder?.path).toTypedArray(),null,null)}
                Outcome(extracted,remainder,replace)
            }catch(e:Exception){
                if(extractedPublished)throw java.io.IOException("O PDF extraído foi salvo em "+extracted.name+". O corte não foi concluído: "+(e.message?:"erro de escrita."),e)
                throw e
            }finally{tmpExtract.delete();tmpRemainder?.delete()}
        }
    }
}
