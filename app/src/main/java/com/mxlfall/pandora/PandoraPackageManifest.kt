package com.mxlfall.pandora

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Bounded reader of Android's binary XML manifest. Only reads metadata; never
 * loads package classes, resources or executable code. The system still verifies signatures. */
internal object PandoraPackageManifest {
    const val MAX_BYTES=4*1024*1024
    private const val ANDROID="http://schemas.android.com/apk/res/android"
    data class Info(val pkg:String,val split:String?,val version:Long,val versionName:String,
        val minSdk:Int,val targetSdk:Int,val configFor:String?,val required:List<String>,
        val splitRequired:Boolean,val label:String)
    fun parse(bytes:ByteArray):Info{
        require(bytes.size in 8..MAX_BYTES){"Manifesto Android inválido ou grande demais."}
        val b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        fun u16(p:Int)=b.getShort(p).toInt() and 65535
        fun i32(p:Int)=b.getInt(p)
        fun bound(p:Int,n:Int,end:Int=bytes.size){require(p>=0&&n>=0&&p<=end&&n<=end-p){"Manifesto Android truncado."}}
        require(u16(0)==3&&u16(2)>=8&&i32(4)==bytes.size){"Manifesto Android binário inválido."}
        var strings:List<String>?=null
        fun str(idx:Int):String?{if(idx==-1)return null;val pool=strings?:error("Tabela de texto ausente.");require(idx in pool.indices){"Índice inválido no manifesto."};return pool[idx]}
        var pos=u16(2);var depth=0;var seen=false;var closed=false
        var pkg="";var split:String?=null;var version=0L;var versionName="";var min=1;var target=0
        var configFor:String?=null;val needs=linkedSetOf<String>();var splitRequired=false;var label=""
        var chunks=0
        while(pos<bytes.size){
            require(++chunks<=100000){"Manifesto contém registros demais."}
            bound(pos,8);val type=u16(pos);val header=u16(pos+2);val size=i32(pos+4)
            require(header>=8&&size>=header){"Registro Android inválido."};bound(pos,size)
            val end=pos+size
            when(type){
                1->{
                    require(strings==null&&header>=28){"Tabela Android inválida."}
                    val count=i32(pos+8);val styles=i32(pos+12);val utf8=i32(pos+16) and 0x100!=0
                    val start=i32(pos+20);val styleStart=i32(pos+24)
                    require(count in 1..100000&&styles in 0..100000&&start>=header&&(count.toLong()+styles)*4<=start-header&&start<size&&
                        (styleStart==0||styleStart in start..size)){"Tabela Android fora dos limites."}
                    val stringEnd=if(styleStart>0)pos+styleStart else end
                    var totalChars=0L
                    strings=List(count){i->
                        val offset=i32(pos+header+i*4);require(offset>=0&&offset<stringEnd-(pos+start))
                        var at=pos+start+offset
                        fun len8():Int{bound(at,1,stringEnd);val first=bytes[at++].toInt() and 255;if(first and 128==0)return first;bound(at,1,stringEnd);return ((first and 127) shl 8) or (bytes[at++].toInt() and 255)}
                        fun len16():Int{bound(at,2,stringEnd);val first=u16(at);at+=2;if(first and 32768==0)return first;bound(at,2,stringEnd);val second=u16(at);at+=2;return ((first and 32767) shl 16) or second}
                        val chars=if(utf8)len8()else len16()
                        require(chars in 0..65536);totalChars+=chars;require(totalChars<=2_000_000)
                        val n=if(utf8)len8()else chars*2
                        bound(at,n+(if(utf8)1 else 2),stringEnd)
                        require(bytes[at+n]==0.toByte()&&(utf8||bytes[at+n+1]==0.toByte()))
                        String(bytes,at,n,if(utf8)Charsets.UTF_8 else Charsets.UTF_16LE)
                    }
                }
                0x0102->{
                    require(header>=16&&!closed&&depth<128){"Estrutura XML inválida."}
                    val x=pos+header;bound(x,20,end);val name=str(i32(x+4))?:error("Elemento inválido.")
                    val start=u16(x+8);val stride=u16(x+10);val count=u16(x+12)
                    require(start>=20&&stride>=20&&count<=2048&&(start.toLong()+stride.toLong()*count)<=end-x)
                    val attrs=HashMap<Pair<String?,String>,Pair<String?,Long?>>()
                    for(i in 0 until count){
                        val a=x+start+i*stride;val ns=str(i32(a));val key=str(i32(a+4))?:error("Atributo inválido.")
                        val raw=str(i32(a+8));require(u16(a+12)==8)
                        val kind=bytes[a+15].toInt() and 255;val data=i32(a+16)
                        val value=raw?:if(kind==3)str(data)else null
                        val number=if(kind in 0x10..0x12)data.toLong() and 0xffffffffL else null
                        require(attrs.put(ns to key,value to number)==null){"Atributo duplicado."}
                    }
                    fun text(key:String,ns:String?=ANDROID)=attrs[ns to key]?.first
                    fun number(key:String,default:Long)=attrs[ANDROID to key]?.let{it.second?:it.first?.toLongOrNull()?:error("Valor Android inválido: "+key)}?:default
                    fun bool(key:String)=attrs[ANDROID to key]?.let{(it.second!=null&&it.second!=0L)||it.first=="true"}==true
                    if(depth==0){
                        require(!seen&&name=="manifest"){"Manifesto raiz inválido."};seen=true
                        pkg=text("package",null).orEmpty();split=text("split",null)?.takeIf{it.isNotEmpty()}
                        version=(number("versionCodeMajor",0) shl 32) or number("versionCode",0)
                        require(version>=0)
                        versionName=text("versionName").orEmpty()
                        configFor=(text("configForSplit",null)?:text("configForSplit"))?.takeIf{it.isNotEmpty()}
                    }else if(depth==1){
                        when(name){
                            "uses-sdk"->{min=number("minSdkVersion",1).also{require(it in 1..10000)}.toInt();target=number("targetSdkVersion",min.toLong()).also{require(it in 1..10000)}.toInt()}
                            "uses-split"->text("name")?.let{needs.add(it)}
                            "application"->{splitRequired=bool("isSplitRequired");label=text("label")?.takeUnless{it.startsWith("@")}.orEmpty()}
                        }
                    }
                    depth++
                }
                0x0103->{require(depth>0);depth--;if(depth==0)closed=true}
            }
            pos=end
        }
        require(seen&&closed&&depth==0&&pkg.matches(Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)*"))){"Identificador do aplicativo inválido."}
        fun validSplit(s:String)=s.length<=255&&s.matches(Regex("[A-Za-z0-9_.-]+"))
        require(listOfNotNull(split,configFor).all(::validSplit)&&needs.all(::validSplit)){"Nome de módulo Android inválido."}
        return Info(pkg,split,version,versionName.take(200),min,if(target==0)min else target,configFor,needs.toList(),splitRequired,label.take(200))
    }
}
