package com.mxlfall.pandora

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import java.util.zip.CRC32
import org.json.JSONArray
import org.json.JSONObject

/** User-initiated local APK bundles. Android is the final signature/compatibility authority. */
internal object PandoraAppPackages {
    private const val MAX_TOTAL=2L*1024*1024*1024
    private const val MAX_APKS=128
    internal fun mainApk(names:List<String>,pkg:String?):String?{
        val base=names.filter{it.substringAfterLast('/').equals("base.apk",true)}
        if(base.size==1)return base.single()
        if(base.size>1)return null
        if(!pkg.isNullOrBlank()){
            val named=names.filter{it.substringAfterLast('/').equals(pkg+".apk",true)}
            if(named.size==1)return named.single()
        }
        return names.singleOrNull()
    }
    private fun checkedPackage(pkg:String):String{
        require(pkg.length in 1..255&&pkg.matches(Regex("[A-Za-z0-9_.]+"))){"Pacote inválido."}
        return pkg
    }
    private fun copy(input:InputStream,out:OutputStream,expected:Long,crc:CRC32?=null){
        var total=0L
        val buffer=ByteArray(128*1024)
        while(true){
            PandoraOperation.check()
            if(Thread.currentThread().isInterrupted)throw java.io.IOException("Operação interrompida.")
            val read=input.read(buffer);if(read<0)break
            total+=read
            require(total<=expected){"Tamanho inesperado."}
            out.write(buffer,0,read);crc?.update(buffer,0,read)
            PandoraOperation.advance(read)
        }
        require(total==expected){"Arquivo incompleto."}
    }
    fun details(context:Context,pkg:String):JSONObject{
        val pm=context.packageManager
        val info=pm.getPackageInfo(checkedPackage(pkg),PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES)
        val app=info.applicationInfo?:error("Aplicativo indisponível.")
        val files=listOf(app.sourceDir)+app.splitSourceDirs.orEmpty().toList()
        val signatures=info.signingInfo?.apkContentsSigners.orEmpty().map{s->
            java.security.MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString(":"){"%02X".format(it.toInt() and 255)}
        }
        val permissions=info.requestedPermissions.orEmpty().mapIndexed{i,name->
            JSONObject().put("name",name).put("granted",((info.requestedPermissionsFlags?.getOrNull(i)?:0) and android.content.pm.PackageInfo.REQUESTED_PERMISSION_GRANTED)!=0)
        }
        return JSONObject().put("ok",true).put("package",pkg).put("name",pm.getApplicationLabel(app).toString())
            .put("version",info.versionName?:"").put("versionCode",info.longVersionCode)
            .put("minSdk",app.minSdkVersion).put("targetSdk",app.targetSdkVersion)
            .put("installedAt",info.firstInstallTime).put("updatedAt",info.lastUpdateTime)
            .put("size",files.sumOf{File(it).length()}).put("splits",files.size-1)
            .put("system",(app.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM)!=0)
            .put("signatures",JSONArray(signatures)).put("permissions",JSONArray(permissions))
    }
    fun backup(context:Context,pkg:String,folder:File):File{
        val pm=context.packageManager
        val info=pm.getPackageInfo(checkedPackage(pkg),0)
        val app=info.applicationInfo?:error("Aplicativo indisponível.")
        val files=(listOf(app.sourceDir)+app.splitSourceDirs.orEmpty().toList()).map(::File)
        require(files.size in 1..MAX_APKS&&files.all{it.isFile&&it.canRead()}){"APKs do aplicativo inacessíveis."}
        val stamps=files.map{it.length() to it.lastModified()}
        val total=stamps.sumOf{it.first}
        require(total in 1L..MAX_TOTAL&&stamps.all{it.first>0}){"Tamanho de backup não suportado."}
        require(folder.isDirectory||folder.mkdirs()){"Destino indisponível."}
        PandoraStorageErrors.requireSpace(folder,total+1024*1024)
        val token=UUID.randomUUID().toString()
        val output=File(folder,pkg+"_"+info.longVersionCode+"_"+token.take(8)+if(files.size==1)".apk" else ".apks")
        val stage=File(folder,".pandora-app-backup-"+token)
        val checks=mutableListOf<Long>()
        PandoraOperation.total(files.size)
        try{
            if(files.size==1){
                val crc=CRC32()
                PandoraOperation.item("base.apk",stamps[0].first)
                files[0].inputStream().use{input->stage.outputStream().use{copy(input,it,stamps[0].first,crc)}}
                val verify=CRC32()
                stage.inputStream().use{input->val buffer=ByteArray(128*1024);while(true){PandoraOperation.check();val count=input.read(buffer);if(count<0)break;verify.update(buffer,0,count)}}
                require(stage.length()==stamps[0].first&&verify.value==crc.value){"Backup incompleto."}
                PandoraOperation.next()
            }else{
                ZipOutputStream(stage.outputStream().buffered()).use{zip->
                    zip.setLevel(0)
                    files.forEachIndexed{i,file->
                        val name=if(i==0)"base.apk" else "split_"+i+".apk"
                        PandoraOperation.item(name,stamps[i].first)
                        val crc=CRC32()
                        zip.putNextEntry(ZipEntry(name));file.inputStream().use{copy(it,zip,stamps[i].first,crc)}
                        zip.closeEntry();checks.add(crc.value);PandoraOperation.next()
                    }
                }
                ZipFile(stage).use{zip->
                    require(zip.size()==files.size){"Backup incompleto."}
                    files.indices.forEach{i->
                        val entry=zip.getEntry(if(i==0)"base.apk" else "split_"+i+".apk")?:error("APK ausente.")
                        val crc=CRC32()
                        zip.getInputStream(entry).use{input->val buffer=ByteArray(128*1024);while(true){PandoraOperation.check();val count=input.read(buffer);if(count<0)break;crc.update(buffer,0,count)}}
                        require(entry.size==stamps[i].first&&crc.value==checks[i]){"Backup corrompido."}
                    }
                }
            }
            require(files.indices.all{files[it].length()==stamps[it].first&&files[it].lastModified()==stamps[it].second}){"Aplicativo atualizado durante o backup."}
            PandoraOperation.check()
            Files.move(stage.toPath(),output.toPath())
            return output
        }finally{stage.delete()}
    }
    fun installBundle(context:Context,file:File):String{
        require(file.isFile&&file.canRead()&&file.extension.lowercase() in setOf("xapk","apks")){"Pacote indisponível."}
        require(context.packageManager.canRequestPackageInstalls()){"Autorize a instalação de aplicativos desta fonte."}
        val installer=context.packageManager.packageInstaller
        ZipFile(file).use{zip->
            require(zip.size()<=4096){"Pacote contém itens demais."}
            val entries=zip.entries().asSequence().filterNot{it.isDirectory}.toList()
            require(entries.none{it.name.endsWith(".obb",true)}){"XAPK com dados OBB ainda não é suportado."}
            val apks=entries.filter{it.name.endsWith(".apk",true)}
            require(apks.size in 1..MAX_APKS&&apks.map{it.name}.distinct().size==apks.size){"Pacote de APKs inválido."}
            require(apks.all{it.size in 1L..MAX_TOTAL}){"Tamanho de APK inválido."}
            val total=apks.sumOf{it.size}
            require(total in 1L..MAX_TOTAL){"Pacote ultrapassa 2 GiB."}
            val manifest=entries.singleOrNull{it.name.equals("manifest.json",true)&&it.size in 1L..65536L}
            val pkg=manifest?.let{entry->
                runCatching{
                    val bytes=ByteArray(65537);var n=0
                    zip.getInputStream(entry).use{input->while(n<bytes.size){val count=input.read(bytes,n,bytes.size-n);if(count<0)break;n+=count}}
                    require(n<=65536)
                    JSONObject(String(bytes,0,n,Charsets.UTF_8)).optString("package_name")
                }.getOrNull()
            }
            val main=mainApk(apks.map{it.name},pkg)?:error("Não foi possível identificar o APK principal.")
            val ordered=apks.sortedBy{if(it.name==main)0 else 1}
            val params=PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setSize(total)
            if(Build.VERSION.SDK_INT>=31)params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            val id=installer.createSession(params)
            var committed=false
            try{
                installer.openSession(id).use{session->
                    ordered.forEachIndexed{i,entry->
                        val name=if(i==0)"base.apk" else "split_"+i+".apk"
                        session.openWrite(name,0,entry.size).use{out->
                            val crc=CRC32()
                            zip.getInputStream(entry).use{copy(it,out,entry.size,crc)}
                            require(crc.value==entry.crc){"APK interno corrompido."}
                            session.fsync(out)
                        }
                    }
                    val intent=Intent(context,PandoraInstallResultReceiver::class.java).setAction("com.mxlfall.pandora.INSTALL_RESULT")
                    val flags=PendingIntent.FLAG_UPDATE_CURRENT or if(Build.VERSION.SDK_INT>=31)PendingIntent.FLAG_MUTABLE else 0
                    val pending=PendingIntent.getBroadcast(context,id,intent,flags)
                    session.commit(pending.intentSender);committed=true
                }
            }finally{if(!committed)runCatching{installer.abandonSession(id)}}
        }
        return "Pacote preparado. Confirme a instalação na janela do Android."
    }
}

class PandoraInstallResultReceiver:BroadcastReceiver(){
    @Suppress("DEPRECATION")
    override fun onReceive(context:Context,intent:Intent){
        if(intent.action!="com.mxlfall.pandora.INSTALL_RESULT")return
        val status=intent.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE)
        if(status==PackageInstaller.STATUS_PENDING_USER_ACTION){
            val confirm=intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            if(confirm!=null){
                try{context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}
                catch(_:Exception){Toast.makeText(context,"Não foi possível abrir a confirmação do Android.",Toast.LENGTH_LONG).show()}
            }
        }else{
            val message=if(status==PackageInstaller.STATUS_SUCCESS)"Aplicativo instalado." else "Instalação não concluída: "+(intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)?:"cancelada ou incompatível")
            Toast.makeText(context,message,Toast.LENGTH_LONG).show()
        }
    }
}
