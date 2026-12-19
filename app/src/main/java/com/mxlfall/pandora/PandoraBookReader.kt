package com.mxlfall.pandora

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.InputStream
import java.io.FilterInputStream
import java.net.URI
import java.util.zip.ZipFile

/** Read-only reflowed text. No extraction, scripting, external requests or DTDs. */
internal object PandoraBookReader {
    private const val MAX_XML=16L*1024*1024
    private const val MAX_BOOK=4_000_000
    private const val LARGE_EPUB_CHARS=32_000_000
    private const val SPILL_AFTER=1_000_000
    private const val PAGE=8000
    private class Limited(input:InputStream):FilterInputStream(input){
        private var readBytes=0L
        private fun check(n:Int){if(n>0){readBytes+=n;require(readBytes<=MAX_XML){"Seção do documento grande demais."}}}
        override fun read():Int=super.read().also{if(it>=0)check(1)}
        override fun read(b:ByteArray,off:Int,len:Int):Int=super.read(b,off,len).also{check(it)}
    }
    private fun parse(input:InputStream,visit:(XmlPullParser,Int)->Unit){
        Limited(input).use{stream->
            val x=XmlPullParserFactory.newInstance().newPullParser()
            x.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES,true)
            runCatching{x.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL,false)}
            x.setInput(stream,null)
            var events=0
            while(true){
                if(Thread.currentThread().isInterrupted)throw InterruptedException("Leitura interrompida.")
                val event=x.nextToken()
                if(event==XmlPullParser.END_DOCUMENT)break
                if(event==XmlPullParser.DOCDECL){
                    val declaration=x.text.orEmpty().trim()
                    require(!declaration.contains('[')&&declaration.startsWith("html",true)){"Documento com DTD personalizado não suportado."}
                }
                require(++events<=2_000_000&&x.depth<=128){"Estrutura do documento grande demais."}
                visit(x,event)
            }
        }
    }
    private fun entry(zip:ZipFile,name:String):InputStream{
        val e=zip.getEntry(name)?:error("Parte do documento ausente: "+name)
        require(!e.isDirectory&&e.size in 0L..MAX_XML){"Parte do documento grande demais."}
        return zip.getInputStream(e)
    }
    private fun resolve(base:String,href:String):String{
        require(href.isNotBlank()&&!href.contains('\\')){"Endereço de capítulo inválido."}
        val root=URI("https://pandora.invalid/")
        val baseUri=URI("https","pandora.invalid","/"+base,null)
        val uri=baseUri.resolve(URI(href)).normalize()
        require(uri.scheme==root.scheme&&uri.host==root.host&&uri.rawAuthority==root.rawAuthority&&uri.query==null){"Referência externa não suportada."}
        val path=uri.path.removePrefix("/")
        require(path.isNotBlank()&&!path.contains('\\')&&path.split('/').none{it==".."||it=="."||it.isEmpty()}){"Caminho de capítulo inválido."}
        return path
    }
    private fun append(out:StringBuilder,value:String){
        require(value.length<=MAX_BOOK-out.length){"Livro acima do limite de texto deste leitor."}
        out.append(value)
    }
    private fun line(out:StringBuilder){
        if(out.isNotEmpty()&&out.last()!='\n')append(out,"\n")
    }
    private fun docx(zip:ZipFile):List<String>{
        val out=StringBuilder()
        var textDepth=-1
        parse(entry(zip,"word/document.xml")){x,event->
            val word=x.namespace.orEmpty() in setOf("http://schemas.openxmlformats.org/wordprocessingml/2006/main","http://purl.oclc.org/ooxml/wordprocessingml/main")
            if(event==XmlPullParser.START_TAG&&word){
                when(x.name){
                    "t"->textDepth=x.depth
                    "tab"->append(out,"\t")
                    "br","cr"->line(out)
                }
            }else if(event in setOf(XmlPullParser.TEXT,XmlPullParser.CDSECT,XmlPullParser.ENTITY_REF)&&textDepth>=0)append(out,x.text.orEmpty())
            else if(event==XmlPullParser.END_TAG&&word){
                if(x.name=="t"&&textDepth==x.depth)textDepth=-1
                if(x.name=="p"||x.name=="tr")line(out)
            }
        }
        return pages(out.toString())
    }
    private fun prose(input:InputStream,fb2:Boolean=false):String{
        val out=StringBuilder()
        var body=-1;var skip=-1;var imageTitle=""
        val blocks=setOf("p","div","section","article","h1","h2","h3","h4","h5","h6","li","tr","title","subtitle","v","stanza","blockquote","br","empty-line")
        parse(input){x,event->
            if(event==XmlPullParser.START_TAG){
                val tag=x.name.lowercase()
                if(tag=="body"&&body<0)body=x.depth
                if(body>=0&&skip<0){
                    if(tag in setOf("script","style","svg","math","iframe","object","head"))skip=x.depth
                    else if(tag in blocks){line(out);if(tag=="li")append(out,"• ")}
                    else if(tag=="img"||tag=="image"){
                        imageTitle=x.getAttributeValue(null,"alt").orEmpty()
                        if(imageTitle.isNotBlank())append(out,"["+imageTitle.take(300)+"]")
                    }
                }
            }else if(event in setOf(XmlPullParser.TEXT,XmlPullParser.CDSECT,XmlPullParser.ENTITY_REF)&&body>=0&&skip<0){
                val value=x.text.orEmpty().replace(Regex("\\s+")," ")
                if(value.isNotBlank())append(out,value)
                else if(out.isNotEmpty()&&!out.last().isWhitespace())append(out," ")
            }else if(event==XmlPullParser.END_TAG){
                if(skip==x.depth)skip=-1
                else if(body>=0&&skip<0&&x.name.lowercase() in blocks)line(out)
                if(body==x.depth&&x.name.equals("body",true))body=-1
            }
        }
        return out.toString().trim()
    }
    /** Resolve only a declared raster cover, not arbitrary images or external URLs. */
    fun epubCover(zip:ZipFile):String?{
        if(zip.size()>20000||zip.getEntry("META-INF/encryption.xml")!=null)return null
        var opf=""
        parse(entry(zip,"META-INF/container.xml")){x,event->
            if(event==XmlPullParser.START_TAG&&x.name=="rootfile"&&opf.isEmpty())opf=x.getAttributeValue(null,"full-path").orEmpty()
        }
        if(opf.isBlank())return null
        opf=resolve("",opf)
        val items=linkedMapOf<String,String>()
        var coverId="";var coverProperty=""
        parse(entry(zip,opf)){x,event->
            if(event==XmlPullParser.START_TAG)when(x.name){
                "meta"->if(x.getAttributeValue(null,"name")=="cover")coverId=x.getAttributeValue(null,"content").orEmpty()
                "item"->{
                    val id=x.getAttributeValue(null,"id")
                    val href=x.getAttributeValue(null,"href")
                    val mime=x.getAttributeValue(null,"media-type")
                    if(id!=null&&href!=null&&mime in setOf("image/jpeg","image/png","image/webp")){
                        items[id]=href
                        if(x.getAttributeValue(null,"properties").orEmpty().split(Regex("\\s+")).contains("cover-image")&&coverProperty.isEmpty())coverProperty=id
                        require(items.size<=5000){"EPUB com muitas imagens."}
                    }
                }
            }
        }
        val href=items[coverProperty]?:items[coverId]?:return null
        return resolve(opf,href)
    }

    private fun epub(zip:ZipFile,tempDir:File?,spillAfter:Int):List<String>{
        if(zip.getEntry("META-INF/encryption.xml")!=null)error("EPUB protegido ou com recursos criptografados. Use um leitor compatível.")
        var opf=""
        parse(entry(zip,"META-INF/container.xml")){x,event->
            if(event==XmlPullParser.START_TAG&&x.name=="rootfile"&&opf.isEmpty())opf=x.getAttributeValue(null,"full-path").orEmpty()
        }
        require(opf.isNotBlank()){"Estrutura EPUB inválida."}
        opf=resolve("",opf)
        val manifest=linkedMapOf<String,String>();val spine=mutableListOf<String>()
        parse(entry(zip,opf)){x,event->
            if(event==XmlPullParser.START_TAG)when(x.name){
                "item"->{val id=x.getAttributeValue(null,"id");val href=x.getAttributeValue(null,"href");val mime=x.getAttributeValue(null,"media-type")
                    if(id!=null&&href!=null&&mime in setOf("application/xhtml+xml","text/html"))manifest[id]=href
                    require(manifest.size<=5000){"EPUB com muitas seções."}}
                "itemref"->{x.getAttributeValue(null,"idref")?.let{spine.add(it)};require(spine.size<=1000){"EPUB com muitos capítulos."}}
            }
        }
        val store=PageStore();var total=0
        val maxChars=if(tempDir!=null)LARGE_EPUB_CHARS else MAX_BOOK
        for(id in spine){
            val href=manifest[id]?:continue
            val text=prose(entry(zip,resolve(opf,href)))
            if(text.isBlank())continue
            require(text.length<=MAX_BOOK){"Capítulo de EPUB grande demais para este leitor."}
            total+=text.length;require(total<=maxChars){"Livro acima do limite de texto deste leitor."}
            for(page in pages(text))store.add(page,tempDir,spillAfter)
        }
        require(store.isNotEmpty()){"Nenhum texto legível encontrado no EPUB."}
        return store.finish()
    }
    private fun pages(text:String):List<String>{
        require(text.isNotBlank()){"Nenhum texto legível encontrado. Imagens e documentos digitalizados ainda não são renderizados."}
        val result=mutableListOf<String>();var at=0
        while(at<text.length){
            var end=minOf(at+PAGE,text.length)
            if(end<text.length){
                val line=text.lastIndexOf('\n',end-1)
                if(line>at+PAGE/2)end=line+1
                else if(Character.isHighSurrogate(text[end-1]))end--
            }
            result.add(text.substring(at,end));at=end
        }
        return result
    }
    /** Lista de páginas persistida em arquivo temporário: lê somente a página pedida,
     *  limitando a memória em livros grandes. O arquivo é removido em close(). */
    internal class DiskBackedPages private constructor(private val file:File):AbstractList<String>() {
        private val offsets=mutableListOf<Long>()
        private val lengths=mutableListOf<Int>()
        private val raf=java.io.RandomAccessFile(file,"rw")
        companion object {
            fun create(dir:File):DiskBackedPages {
                dir.mkdirs()
                return DiskBackedPages(File.createTempFile(".pandora-book-",".pages",dir))
            }
        }
        fun append(page:String){
            val bytes=page.toByteArray(Charsets.UTF_8)
            raf.seek(raf.length())
            offsets.add(raf.length());lengths.add(bytes.size)
            raf.write(bytes)
        }
        override val size: Int get() = offsets.size
        override fun get(index:Int):String{
            if(index !in offsets.indices)throw IndexOutOfBoundsException(index.toString())
            raf.seek(offsets[index])
            val bytes=ByteArray(lengths[index])
            raf.readFully(bytes)
            return String(bytes,Charsets.UTF_8)
        }
        fun close(){
            runCatching{raf.close()}
            runCatching{file.delete()}
        }
    }

    /** Acumula páginas em memória até o limite e derrama para disco em livros grandes. */
    private class PageStore {
        private val memory=mutableListOf<String>()
        private var disk:DiskBackedPages?=null
        private var chars=0
        fun add(page:String,tempDir:File?,spillAfter:Int){
            disk?.let{it.append(page);return}
            if(tempDir!=null&&chars+page.length>spillAfter){
                val created=DiskBackedPages.create(tempDir)
                for(existing in memory)created.append(existing)
                memory.clear()
                created.append(page)
                disk=created
            }else{
                memory.add(page)
                chars+=page.length
            }
        }
        fun isNotEmpty()=disk!=null||memory.isNotEmpty()
        fun finish():List<String> = disk ?: memory
    }

    fun read(file:File,kind:String,tempDir:File?=null,spillAfter:Int= SPILL_AFTER):List<String>{
        if(kind=="fb2")return pages(prose(file.inputStream(),true))
        return ZipFile(file).use{zip->
            require(zip.size()<=20000){"Documento com entradas demais."}
            when(kind){"docx"->docx(zip);"epub"->epub(zip,tempDir,spillAfter);else->error("Formato de livro não suportado.")}
        }
    }
}
