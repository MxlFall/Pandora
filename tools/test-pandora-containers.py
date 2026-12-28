#!/usr/bin/env python3
"""Offline synthetic format regression; run from repository root with Python 3 and JDK 17+."""
import pickle, zlib, struct, tempfile, subprocess
from pathlib import Path

with tempfile.TemporaryDirectory() as tmp:
    p=Path(tmp)
    for version,protocol in [(2,2),(3,2),(3,4)]:
        key=0x12345678 if version==3 else 0
        def hdr(off):
            return (f'RPA-{version}.0 {off:016x}'+(f' {key:08x}' if version==3 else '')+'\n').encode()
        start=len(hdr(0)); payload=b'ello!'
        idx={'dir/example.txt':[(start^key,len(payload)^key,b'H')] if version==3 else [(start,len(payload))]}
        (p/f'rpa{version}-{protocol}.rpa').write_bytes(hdr(start+len(payload))+payload+zlib.compress(pickle.dumps(idx,protocol=protocol)))
    img=bytearray(23*2048)
    def record(name,extent,length,folder=False):
        sz=33+len(name)+(len(name)%2==0); r=bytearray(sz); r[0]=sz
        r[2:10]=struct.pack('<I',extent)+struct.pack('>I',extent)
        r[10:18]=struct.pack('<I',length)+struct.pack('>I',length)
        r[25]=2 if folder else 0; r[28:32]=b'\x01\x00\x00\x01';r[32]=len(name);r[33:33+len(name)]=name
        return r
    d=memoryview(img)[16*2048:17*2048];d[0:7]=b'\x01CD001\x01';d[128:132]=b'\x00\x08\x08\x00';d[156:190]=record(b'\0',20,2048,True)
    img[17*2048:17*2048+7]=b'\xffCD001\x01'
    for sector,items in [(20,[record(b'\0',20,2048,True),record(b'\1',20,2048,True),record(b'PSP_GAME',21,2048,True)]),(21,[record(b'\0',21,2048,True),record(b'\1',20,2048,True),record(b'TEST.BIN;1',22,5)])]:
        data=b''.join(items);img[sector*2048:sector*2048+len(data)]=data
    img[22*2048:22*2048+5]=b'hello';(p/'test.iso').write_bytes(img)
    # CSO v1 mixes compressed and plain sectors and uses aligned index offsets.
    def cso(data, alignment=2):
        sectors=[data[i:i+2048] for i in range(0,len(data),2048)]
        header=struct.pack('<4sIQIBB2x',b'CISO',24,len(data),2048,1,alignment)
        base=24+4*(len(sectors)+1); result=bytearray(header+bytes(4*(len(sectors)+1)))
        indexes=[]
        for i,block in enumerate(sectors):
            result.extend(bytes((-len(result))%(1<<alignment)))
            raw=i%3==0
            indexes.append((len(result)>>alignment)|(0x80000000 if raw else 0))
            compressor=zlib.compressobj(9,zlib.DEFLATED,-15)
            result.extend(block if raw else compressor.compress(block)+compressor.flush())
        result.extend(bytes((-len(result))%(1<<alignment)));indexes.append(len(result)>>alignment)
        struct.pack_into('<'+'I'*len(indexes),result,24,*indexes)
        return result
    (p/'test.cso').write_bytes(cso(img))
    bad=cso(img);struct.pack_into('<I',bad,24+16*4,0);(p/'bad.cso').write_bytes(bad)
    bad=cso(img);bad[20]=2;(p/'v2.cso').write_bytes(bad)
    # ISO level 3 multiple extents: two non-contiguous file data records.
    multi=bytearray(img);first=record(b'TEST.BIN;1',22,5);first[25]=128
    second=record(b'TEST.BIN;1',23,5)
    multi.extend(bytes(2048));multi[23*2048:23*2048+5]=b'world'
    directory=b''.join([record(b'\0',21,2048,True),record(b'\1',20,2048,True),first,second])
    multi[21*2048:22*2048]=directory+bytes(2048-len(directory))
    (p/'multi.iso').write_bytes(multi)
    (p/'multi.cso').write_bytes(cso(multi))
    # PBP offsets: only two nonempty sections, no decryption or execution.
    payloads=[b'hello',b'',b'',b'',b'',b'',b'',b'raw psar']
    offsets=[];pos=40
    for blob in payloads:offsets.append(pos);pos+=len(blob)
    pbp=struct.pack('<4sI8I',b'\0PBP',0x10000,*offsets)+b''.join(payloads)
    (p/'test.pbp').write_bytes(pbp)
    bad=bytearray(pbp);struct.pack_into('<I',bad,12,0xffffffff);(p/'bad.pbp').write_bytes(bad)
    # SFO title; a malformed offset must fail safely.
    psf=bytearray(48)
    struct.pack_into('<4sIIII',psf,0,b'\0PSF',0x101,36,44,1)
    struct.pack_into('<HHIII',psf,20,0,0x0204,4,4,0)
    psf[36:42]=b'TITLE\0';psf[44:48]=b'Test'
    (p/'PARAM.SFO').write_bytes(psf)
    bad=bytearray(psf);struct.pack_into('<I',bad,32,0xffffffff)
    (p/'invalid.sfo').write_bytes(bad)
    (p/'encrypted.prx').write_bytes(b'~PSP'+bytes(64))
    (p/'movie.pmf').write_bytes(b'PSMF0015'+struct.pack('>II',32,64)+bytes(80))
    # Valid payload offset, malicious traversal name; no execution of pickle globals.
    start=len(b'RPA-2.0 0000000000000000\n')
    for n,idx in [('unsafe',{'../x':[(start,1)]}),('global',{'foo':__import__('os').system}),('offset',{'foo':[(999999,1)]})]:
        (p/(n+'.rpa')).write_bytes(f'RPA-2.0 {start+1:016x}\n'.encode()+b'x'+zlib.compress(pickle.dumps(idx,2)))
    harness=p/'PandoraContainerCheck.java'
    harness.write_text('''package com.mxlfall.pandora;
import java.io.*;
class PandoraContainerCheck {
 public static void main(String[] args)throws Exception {
 if(!PandoraGameMetadata.describe(new File(args[0],"PARAM.SFO")).contains("TITLE: Test"))throw new AssertionError("SFO");
 if(!PandoraGameMetadata.describe(new File(args[0],"encrypted.prx")).contains("~PSP"))throw new AssertionError("PRX");
 if(!PandoraGameMetadata.playable(new File(args[0],"movie.pmf")))throw new AssertionError("PSMF");
 try{PandoraGameMetadata.describe(new File(args[0],"invalid.sfo"));throw new AssertionError("invalid SFO");}catch(IOException expected){}
 System.out.println("PASS metadata SFO, invalid SFO, PRX, PMF header");
 for(String n:new String[]{"rpa2-2.rpa","rpa3-2.rpa","rpa3-4.rpa","test.iso","test.cso","multi.iso","multi.cso","test.pbp"}){
 File f=new File(args[0],n);var es=PandoraContainers.read(f);
 var e=es.stream().filter(x->!x.folder).findFirst().orElseThrow();
 if(!n.endsWith(".pbp")&&es.stream().noneMatch(x->x.folder))throw new AssertionError("Missing directory");
 var out=new ByteArrayOutputStream();PandoraContainers.copy(f,e,out,e.size);
 String expected=n.startsWith("rpa2")?"ello!":n.startsWith("rpa3")?"Hello!":n.startsWith("multi")?"helloworld":"hello";
 if(!out.toString().equals(expected))throw new AssertionError(n+" "+out);
 System.out.println("PASS "+n+" "+e.name);}
 for(String n:new String[]{"unsafe.rpa","global.rpa","offset.rpa","bad.cso","v2.cso","bad.pbp"}){
 try{PandoraContainers.read(new File(args[0],n));throw new AssertionError("accepted "+n);}
 catch(IOException expected){System.out.println("PASS reject "+n+": "+expected.getMessage());}}
 }
}''')
    subprocess.run(['java','com.sun.tools.javac.Main','-d',str(p),'app/src/main/java/com/mxlfall/pandora/PandoraContainers.java','app/src/main/java/com/mxlfall/pandora/PandoraGameMetadata.java',str(harness)],check=True)
    subprocess.run(['java','-cp',str(p),'com.mxlfall.pandora.PandoraContainerCheck',str(p)],check=True)
