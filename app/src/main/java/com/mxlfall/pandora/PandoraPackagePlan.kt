package com.mxlfall.pandora

import android.os.Build
import java.io.File
import java.util.zip.ZipFile
import org.json.JSONArray
import org.json.JSONObject

/** Read-only preflight for APK and single-variant split bundles. */
internal object PandoraPackagePlan {
    private const val MAX_TOTAL=2L*1024*1024*1024
    private const val MAX_APKS=128
    private val knownAbis=setOf("arm64-v8a","armeabi-v7a","armeabi","x86","x86_64","mips","mips64","riscv64")
    data class Part(val name:String,val size:Long,val manifest:PandoraPackageManifest.Info,val abis:Set<String>)
    data class Plan(val base:Part,val parts:List<Part>,val selected:List<Part>,val obb:List<String>,val issue:String?,val skipped:List<String>){
        fun json()=JSONObject().put("ok",true).put("package",base.manifest.pkg).put("name",base.manifest.label.ifBlank{base.manifest.pkg})
            .put("version",base.manifest.versionName).put("versionCode",base.manifest.version).put("minSdk",base.manifest.minSdk)
            .put("targetSdk",base.manifest.targetSdk).put("splits",parts.size-1).put("size",parts.sumOf{it.size})
            .put("abis",JSONArray(parts.flatMap{it.abis}.distinct().sorted())).put("obb",JSONArray(obb))
            .put("installable",issue==null).put("issue",issue.orEmpty()).put("selected",JSONArray(selected.map{it.name}))
            .put("skipped",JSONArray(skipped)).put("entries",JSONArray(parts.map{JSONObject().put("name",it.name).put("split",it.manifest.split.orEmpty()).put("size",it.size).put("abis",JSONArray(it.abis.sorted()))}))
    }
    private fun part(file:File,name:String,size:Long):Part=ZipFile(file).use{zip->
        require(zip.size() in 1..100000){"APK contém entradas demais."}
        val manifests=zip.entries().asSequence().filter{it.name=="AndroidManifest.xml"&&!it.isDirectory}.toList()
        require(manifests.size==1){"AndroidManifest.xml ausente ou duplicado."}
        val info=PandoraPackageManifest.parse(PandoraXapkPreview.readVerified(zip,manifests.single(),PandoraPackageManifest.MAX_BYTES))
        val nativeAbis=zip.entries().asSequence().filterNot{it.isDirectory}.mapNotNull{entry->
            val path=entry.name.split('/')
            path.getOrNull(1)?.takeIf{path.size==3&&path[0]=="lib"&&path[2].endsWith(".so")&&it in knownAbis}
        }.toSet()
        val declared=info.split?.substringAfterLast("config.", "")?.replace('_','-')?.let{if(it=="x86-64")"x86_64" else it}?.takeIf{it in knownAbis}
        Part(name,size,info,nativeAbis+listOfNotNull(declared))
    }
    fun inspect(file:File,cache:File,sdk:Int=Build.VERSION.SDK_INT,deviceAbis:List<String> = Build.SUPPORTED_ABIS.toList()):Plan{
        require(file.isFile&&file.canRead()&&file.length() in 1L..MAX_TOTAL&&!java.nio.file.Files.isSymbolicLink(file.toPath())){"Pacote inválido ou acima de 2 GiB."}
        val length=file.length();val modified=file.lastModified()
        val result=if(file.extension.equals("apk",true)){
            makePlan(listOf(part(file,file.name,length)),emptyList(),sdk,deviceAbis)
        }else{
            require(file.extension.lowercase() in setOf("xapk","apks")){"Formato de pacote indisponível."}
            ZipFile(file).use{zip->
                require(zip.size() in 1..4096){"Pacote contém itens demais."}
                val entries=zip.entries().asSequence().filterNot{it.isDirectory}.toList()
                require(entries.all{PandoraXapkPreview.safeName(it.name)}&&entries.map{it.name}.distinct().size==entries.size){"Caminhos inválidos ou duplicados no pacote."}
                val apks=entries.filter{it.name.endsWith(".apk",true)}
                require(apks.size in 1..MAX_APKS&&apks.all{it.size in 1L..MAX_TOTAL&&it.crc>=0}){"APKs internos inválidos."}
                require(apks.sumOf{it.size}<=MAX_TOTAL){"Pacote ultrapassa 2 GiB."}
                PandoraOperation.total(apks.size)
                val stages=apks.map{entry->
                    PandoraOperation.check();PandoraOperation.item(entry.name,entry.size);require(cache.usableSpace>=entry.size+32L*1024*1024){"Espaço insuficiente para examinar o pacote."}
                    val temp=File.createTempFile("pandora-package-inspect-",".apk",cache)
                    try{
                        val crc=java.util.zip.CRC32();var n=0L
                        zip.getInputStream(entry).use{input->temp.outputStream().use{out->
                            val buf=ByteArray(128*1024)
                            while(true){PandoraOperation.check();if(Thread.currentThread().isInterrupted)throw java.io.InterruptedIOException()
                                val read=input.read(buf);if(read<0)break;n+=read;require(n<=entry.size);crc.update(buf,0,read);out.write(buf,0,read);PandoraOperation.advance(read)}
                        }}
                        require(n==entry.size&&crc.value==entry.crc){"APK interno corrompido: "+entry.name}
                        part(temp,entry.name,entry.size).also{PandoraOperation.next()}
                    }finally{temp.delete()}
                }
                makePlan(stages,entries.filter{it.name.endsWith(".obb",true)}.map{it.name},sdk,deviceAbis)
            }
        }
        require(file.length()==length&&file.lastModified()==modified){"Pacote alterado durante a inspeção."}
        return result
    }
    internal fun makePlan(parts:List<Part>,obb:List<String>,sdk:Int,deviceAbis:List<String>):Plan{
        require(parts.isNotEmpty())
        val bases=parts.filter{it.manifest.split==null}
        val base=bases.singleOrNull()?:error(if(bases.isEmpty())"APK principal ausente; este arquivo é um módulo separado." else "Mais de um APK principal (variantes diferentes). Extraia e selecione o conjunto correto.")
        val info=base.manifest
        require(parts.all{it.manifest.pkg==info.pkg&&it.manifest.version==info.version}){"APKs de aplicativos ou versões diferentes."}
        val splits=parts.mapNotNull{it.manifest.split}
        require(splits.distinct().size==splits.size){"Módulos APK duplicados; pacote com variantes incompatíveis."}
        val allAbis=parts.flatMap{it.abis}.toSet()
        fun abiConfig(p:Part)=p.manifest.split?.let{it.startsWith("config.")||it.contains(".config.")||p.manifest.configFor!=null}==true
        val nativeRequired=parts.filter{it.abis.isNotEmpty()&&!abiConfig(it)}
        val configGroups=parts.filter{it.abis.isNotEmpty()&&abiConfig(it)}.groupBy{it.manifest.configFor?:""}.values
        val chosen=deviceAbis.firstOrNull{candidate->candidate in allAbis&&nativeRequired.all{candidate in it.abis}&&configGroups.all{group->group.any{candidate in it.abis}}}
        val selected=parts.filter{it.abis.isEmpty()||!abiConfig(it)||(chosen!=null&&chosen in it.abis)}
        val selectedNames=selected.mapNotNull{it.manifest.split}.toSet()
        val missing=selected.flatMap{listOfNotNull(it.manifest.configFor)+it.manifest.required}.filter{it !in selectedNames}.distinct()
        // If a feature's native-only configuration is present, do not drop all
        // of its ABI variants silently; let the device choose a compatible ABI.
        val incompatibleModules=parts.filter{it.abis.isNotEmpty()&&abiConfig(it)}
            .groupBy{it.manifest.configFor?:""}.filterValues{group->group.none{chosen!=null&&chosen in it.abis}}.keys
        val issue=when{
            selected.any{it.manifest.minSdk>sdk}->"Exige Android API "+selected.maxOf{it.manifest.minSdk}+"; este aparelho usa API "+sdk+"."
            allAbis.isNotEmpty()&&chosen==null->"Arquitetura incompatível com este aparelho."
            selected.any{it.abis.isNotEmpty()&&(chosen==null||chosen !in it.abis)}||incompatibleModules.isNotEmpty()->"Um módulo não possui bibliotecas para a arquitetura selecionada."
            missing.isNotEmpty()->"Módulos obrigatórios ausentes: "+missing.joinToString()
            info.splitRequired&&selected.size==1->"O aplicativo exige seus APKs complementares."
            else->null
        }
        return Plan(base,parts,listOf(base)+selected.filter{it!==base},obb,issue,parts.filter{it !in selected}.map{it.name})
    }
}
