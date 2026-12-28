package com.mxlfall.pandora;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** Read-only, bounded parsers. No Python interpreter, mount or executable loading. */
final class PandoraContainers {
    static final int MAX_ENTRIES = 25000, MAX_INDEX = 16 * 1024 * 1024;
    static final long MAX_EXTRACT = 6L * 1024 * 1024 * 1024;
    static final class Part {
        final long offset, length; final byte[] prefix;
        Part(long o, long n, byte[] p) { offset=o; length=n; prefix=p; }
    }
    static final class Entry {
        final String name; final boolean folder; final List<Part> parts; final long size;
        Entry(String name, boolean folder, List<Part> parts) throws IOException {
            safe(name); this.name=name; this.folder=folder; this.parts=parts;
            long n=0; for (Part p:parts) { check(p.length <= Long.MAX_VALUE-n-p.prefix.length,"Tamanho inválido"); n+=p.length+p.prefix.length; } size=n;
        }
    }
    static void check(boolean b,String message) throws IOException { if(!b) throw new IOException(message); }
    static void safe(String name) throws IOException {
        check(name.length()<=4096 && name.chars().noneMatch(c->c<32||c==127) && !name.contains("\\") && !name.contains(":") && !name.contains("\0"),"Caminho inválido");
        String[] components=name.split("/",-1); check(components.length<=32,"Pastas demais");
        for(String s:components) check(!s.isEmpty()&&!s.equals(".")&&!s.equals("..")&&s.length()<=255,"Caminho inválido");
    }
    static String ext(File f) { String n=f.getName(); return n.substring(n.lastIndexOf('.')+1).toLowerCase(Locale.ROOT); }
    static boolean supports(File f) { String x=ext(f);return x.equals("rpa")||x.equals("iso")||x.equals("cso")||x.equals("pbp"); }
    static List<Entry> read(File file) throws IOException {
        check(file.isFile()&&file.canRead(),"Arquivo inacessível");
        {
            LinkedHashMap<String,Entry> entries=new LinkedHashMap<>();
            switch(ext(file)){
                case "rpa": try(RandomAccessFile r=new RandomAccessFile(file,"r")){rpa(r,entries);} break;
                case "pbp": try(RandomAccessFile r=new RandomAccessFile(file,"r")){pbp(r,entries);} break;
                case "iso": case "cso": try(Image r=openImage(file)){iso(r,entries);} break;
                default: throw new IOException("Formato não suportado");
            }
            long chars=0; for(Entry e:new ArrayList<>(entries.values())){
                chars+=e.name.length();check(chars<=8_000_000,"Índice grande demais");
                String p=e.name; int i;
                while((i=p.lastIndexOf('/'))>=0){ p=p.substring(0,i); Entry old=entries.get(p);
                    if(old==null) add(entries,new Entry(p,true,Collections.emptyList())); else check(old.folder,"Conflito de nomes");
                }
            }
            return new ArrayList<>(entries.values());
        }
    }
    static void add(Map<String,Entry> entries,Entry e) throws IOException {
        check(entries.size()<MAX_ENTRIES&&!entries.containsKey(e.name),"Entradas demais ou repetidas"); entries.put(e.name,e);
    }
    static byte[] at(RandomAccessFile r,long off,int n) throws IOException {
        check(off>=0&&n>=0&&off<=r.length()-n,"Dados fora do arquivo"); byte[] b=new byte[n]; r.seek(off);r.readFully(b);return b;
    }
    static long le(byte[] b,int p,int n) {long v=0;for(int i=0;i<n;i++)v|=(long)(b[p+i]&255)<<(8*i);return v;}
    static String ascii(byte[] b,int p,int n){return new String(b,p,n,StandardCharsets.US_ASCII);}
    /** Logical random-access image, without unpacking a CSO to disk. */
    private interface Image extends Closeable {
        long length();
        void read(long off,byte[] target,int start,int n)throws IOException;
    }
    private static final class RawImage implements Image {
        final RandomAccessFile file; final long length;
        RawImage(File input)throws IOException{file=new RandomAccessFile(input,"r");length=file.length();}
        public long length(){return length;}
        public void read(long off,byte[] target,int start,int n)throws IOException{
            check(off>=0&&n>=0&&off<=length-n,"Dados fora da imagem");file.seek(off);file.readFully(target,start,n);
        }
        public void close()throws IOException{file.close();}
    }
    private static Image openImage(File f)throws IOException{
        return ext(f).equals("cso")?new CsoImage(f):new RawImage(f);
    }
    private static byte[] at(Image r,long off,int n)throws IOException{
        check(off>=0&&n>=0&&off<=r.length()-n,"Dados fora da imagem");
        byte[] b=new byte[n];r.read(off,b,0,n);return b;
    }
    /** CISO v1: index offsets are shifted by alignment; top bit marks raw blocks.
     * Cache one decompressed block and one index page to keep RAM independent of ISO size. */
    private static final class CsoImage implements Image {
        final RandomAccessFile file; final long length,blocks,indexStart,indexEnd; final int blockSize,shift;
        final byte[] block; final byte[] indexPage=new byte[65536];
        long cachedBlock=-1,pageStart=-1; int pageLength=0;
        CsoImage(File input)throws IOException{
            file=new RandomAccessFile(input,"r");
            try{
                byte[] h=at(file,0,24);
                check(ascii(h,0,4).equals("CISO"),"Cabeçalho CSO inválido");
                check((h[20]&255)==1,"CSO: somente CISO versão 1 (DEFLATE) é suportado");
                long header=le(h,4,4);indexStart=header==0?24:header;
                length=le(h,8,8);long bs=le(h,16,4);
                check(length>0&&length<=MAX_EXTRACT&&length%2048==0&&bs>=2048&&bs<=65536&&(bs&(bs-1))==0,"Tamanho de CSO inválido");
                blockSize=(int)bs;shift=h[21]&255;check(shift<=16&&indexStart>=24,"Alinhamento CSO inválido");
                blocks=(length+blockSize-1)/blockSize;indexEnd=indexStart+(blocks+1)*4L;
                check(indexEnd>=indexStart&&indexEnd<=file.length(),"Índice CSO truncado");
                block=new byte[blockSize];
            }catch(IOException|RuntimeException e){try{file.close();}catch(IOException ignored){}throw e;}
        }
        public long length(){return length;}
        private long index(long number)throws IOException{
            check(number>=0&&number<=blocks,"Bloco CSO inválido");
            long off=indexStart+number*4;
            if(pageStart<0||off<pageStart||off+4>pageStart+pageLength){
                pageStart=indexStart+((off-indexStart)/indexPage.length)*indexPage.length;
                pageLength=(int)Math.min(indexPage.length,indexEnd-pageStart);file.seek(pageStart);file.readFully(indexPage,0,pageLength);
            }
            return le(indexPage,(int)(off-pageStart),4);
        }
        private void load(long number)throws IOException{
            if(cachedBlock==number)return;
            check(!Thread.currentThread().isInterrupted(),"Leitura interrompida");
            long a=index(number),b=index(number+1);
            long start=(a&0x7fffffffL)<<shift,end=(b&0x7fffffffL)<<shift;
            int expected=(int)Math.min(blockSize,length-number*blockSize);
            check(start>=indexEnd&&end>start&&end<=file.length()+(1L<<shift)-1&&start<=file.length(),"Offsets CSO inválidos");
            if((a&0x80000000L)!=0){
                check(end-start>=expected&&start<=file.length()-expected,"Bloco CSO truncado");
                file.seek(start);file.readFully(block,0,expected);
            }else{
                int packed=(int)Math.min(Math.min(end-start,file.length()-start),blockSize+1024L);
                check(packed>0,"Bloco CSO vazio");
                byte[] compressed=at(file,start,packed);
                Inflater inflater=new Inflater(true);
                try{
                    inflater.setInput(compressed);int done=0;
                    while(done<expected&&!inflater.finished()){
                        int n=inflater.inflate(block,done,expected-done);
                        check(n>0,"Bloco CSO corrompido");done+=n;
                    }
                    // Require the complete raw DEFLATE stream, not only a matching prefix.
                    if(done==expected&&!inflater.finished()){
                        byte[] extra=new byte[1];check(inflater.inflate(extra)==0,"Bloco CSO maior que o declarado");
                    }
                    check(done==expected&&inflater.finished(),"Bloco CSO incompleto");
                }catch(DataFormatException error){throw new IOException("Bloco CSO corrompido",error);}
                finally{inflater.end();}
            }
            cachedBlock=number;
        }
        public void read(long off,byte[] target,int start,int n)throws IOException{
            check(off>=0&&n>=0&&off<=length-n,"Dados fora da imagem CSO");
            while(n>0){
                long number=off/blockSize;load(number);int inside=(int)(off%blockSize);
                int count=Math.min(n,blockSize-inside);System.arraycopy(block,inside,target,start,count);
                n-=count;off+=count;start+=count;
            }
        }
        public void close()throws IOException{file.close();}
    }
    static boolean hasRockRidge(File file) throws IOException {
        try(Image r=openImage(file)){
            for(int i=16;i<256;i++){
                byte[] d=at(r,i*2048L,2048);
                if(!ascii(d,1,5).equals("CD001"))return false;
                if((d[0]&255)==255)return false;
                if((d[0]&255)!=1)continue;
                long off=(le(d,158,4)+(d[157]&255))*2048;
                byte[] root=at(r,off,2048);int n=root[0]&255;
                for(int p=34;p+7<=n;p++){
                    if(root[p]=='S'&&root[p+1]=='P'&&root[p+2]==7&&root[p+3]==1&&(root[p+4]&255)==0xbe&&(root[p+5]&255)==0xef)return true;
                }
                return false;
            }
            return false;
        }
    }
    static void iso(Image r,Map<String,Entry> entries)throws IOException{
        byte[] primary=null,joliet=null; boolean ended=false;
        for(int i=16;i<256;i++){
            check(!Thread.currentThread().isInterrupted(),"Leitura interrompida");
            byte[] d=at(r,i*2048L,2048); check(ascii(d,1,5).equals("CD001")&&d[6]==1,"ISO 9660 não reconhecida (UDF não suportado)");
            int type=d[0]&255; if(type==1&&primary==null)primary=d;
            if(type==2&&d[88]==37&&d[89]==47&&(d[90]==64||d[90]==67||d[90]==69))joliet=d;
            if(type==255){ended=true;break;}
        }
        check(primary!=null&&ended,"Descritores ISO incompletos");
        byte[] d=joliet!=null?joliet:primary; check(le(d,128,2)==2048,"Setor ISO não suportado");
        dir(r,entries,"",(le(d,158,4)+(d[157]&255))*2048,le(d,166,4),joliet!=null,new HashSet<>(),0,new long[]{0});
    }
    static void dir(Image r,Map<String,Entry> entries,String parent,long off,long len,boolean joliet,Set<Long> seen,int depth,long[] budget)throws IOException{
        check(depth<=32&&len>0&&len<=MAX_INDEX&&off>=0&&off<=r.length()-len&&seen.add(off),"Diretório ISO inválido ou cíclico");
        budget[0]+=len;check(budget[0]<=64L*1024*1024,"Índice ISO grande demais");
        // Read directory one sector at a time instead of keeping all parent directories in RAM.
        String pending=null;List<Part> parts=new ArrayList<>();
        for(long pos=0;pos<len;pos+=2048){
            byte[] data=at(r,off+pos,(int)Math.min(2048,len-pos));
            for(int p=0;p<data.length;){
                check(!Thread.currentThread().isInterrupted(),"Leitura interrompida");
                int n=data[p]&255;if(n==0)break;
                check(n>=34&&p+n<=data.length,"Registro ISO inválido");
                int names=data[p+32]&255;check(names>0&&33+names<=n,"Nome ISO inválido");
                if(names==1&&(data[p+33]==0||data[p+33]==1)){p+=n;continue;}
                check(data[p+26]==0&&data[p+27]==0&&(!joliet||(names%2)==0),"ISO com extensões de dados não suportadas");
                String name=new String(data,p+33,names,joliet?StandardCharsets.UTF_16BE:StandardCharsets.US_ASCII);
                name=name.replaceFirst(";[0-9]+$","");if(name.endsWith("."))name=name.substring(0,name.length()-1);
                check(!name.contains("/"),"Nome ISO inválido");
                String full=parent.isEmpty()?name:parent+"/"+name;
                long start=(le(data,p+2,4)+(data[p+1]&255))*2048,size=le(data,p+10,4);
                check(start<=r.length()-size,"Extensão ISO fora do arquivo");
                boolean folder=(data[p+25]&2)!=0,more=(data[p+25]&128)!=0;
                if(folder){
                    check(pending==null&&!more,"Diretório ISO com extensões inválidas");
                    add(entries,new Entry(full,true,Collections.emptyList()));dir(r,entries,full,start,size,joliet,seen,depth+1,budget);
                }else{
                    check(pending==null||pending.equals(full),"Extensões ISO não consecutivas");
                    check(parts.size()<4096,"Extensões ISO demais");parts.add(new Part(start,size,new byte[0]));
                    if(more){pending=full;}else{add(entries,new Entry(full,false,parts));parts=new ArrayList<>();pending=null;}
                }
                p+=n;
            }
        }
        check(pending==null,"Extensão ISO incompleta");
    }
    /** EBOOT.PBP exposes its eight sections; encrypted DATA.PSP/PSAR are raw bytes, not decrypted. */
    static void pbp(RandomAccessFile r,Map<String,Entry> entries)throws IOException{
        byte[] h=at(r,0,40);check(h[0]==0&&ascii(h,1,3).equals("PBP"),"Cabeçalho PBP inválido");
        String[] names={"PARAM.SFO","ICON0.PNG","ICON1.PMF","PIC0.PNG","PIC1.PNG","SND0.AT3","DATA.PSP","DATA.PSAR"};
        long previous=40;
        for(int i=0;i<8;i++){
            long start=le(h,8+4*i,4),end=i==7?r.length():le(h,12+4*i,4);
            check(start>=previous&&end>=start&&end<=r.length(),"Offsets PBP inválidos");
            if(end>start)add(entries,new Entry(names[i],false,Collections.singletonList(new Part(start,end-start,new byte[0]))));
            previous=end;
        }
    }
    static void rpa(RandomAccessFile r,Map<String,Entry> entries)throws IOException{
        ByteArrayOutputStream hbuf=new ByteArrayOutputStream(); int ch; while((ch=r.read())!=10){check(ch>=0&&hbuf.size()<79,"Cabeçalho RPA inválido");hbuf.write(ch);} String header=new String(hbuf.toByteArray(),StandardCharsets.US_ASCII);
        String[] h=header.trim().split("\\s+"); boolean v3=h.length==3&&h[0].equals("RPA-3.0");
        check(v3||(h.length==2&&h[0].equals("RPA-2.0")),"Versão RPA não suportada");
        long index=Long.parseLong(h[1],16), key=v3?Long.parseLong(h[2],16):0;
        long firstPayload=r.getFilePointer();check(index>=firstPayload&&index<r.length()&&r.length()-index<=MAX_INDEX,"Índice RPA inválido");
        byte[] packed=at(r,index,(int)(r.length()-index)); ByteArrayOutputStream out=new ByteArrayOutputStream();
        try(InputStream in=new InflaterInputStream(new ByteArrayInputStream(packed))){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){check(out.size()+n<=MAX_INDEX,"Índice RPA grande demais");out.write(b,0,n);}}
        Object root=new Pickle(out.toByteArray()).parse(); check(root instanceof Map,"Índice RPA inválido");
        int totalParts=0;
        for(Map.Entry<?,?> item:((Map<?,?>)root).entrySet()){
            String name=string(item.getKey());check(item.getValue() instanceof List,"Entrada RPA inválida");
            List<Part> parts=new ArrayList<>();
            for(Object obj:(List<?>)item.getValue()){
                check(obj instanceof Object[],"Fragmento RPA inválido");Object[] a=(Object[])obj;
                check(a.length==2||a.length==3,"Fragmento RPA inválido");
                check(a[0] instanceof Long&&a[1] instanceof Long,"Offset RPA inválido");
                long offset=((Long)a[0])^key,len=((Long)a[1])^key;byte[] prefix=a.length==3&&a[2]!=Pickle.NONE?bytes(a[2]):new byte[0];
                check(++totalParts<=100000&&prefix.length<=65536&&offset>=0&&len>=0&&(len==0||offset>=firstPayload)&&offset<=index-len,"Fragmento RPA fora do arquivo");
                parts.add(new Part(offset,len,prefix));
            }
            add(entries,new Entry(name,false,parts));
        }
    }
    static String string(Object x)throws IOException{if(x instanceof String)return (String)x;check(x instanceof byte[],"Nome RPA inválido");return new String((byte[])x,StandardCharsets.UTF_8);}
    static byte[] bytes(Object x)throws IOException{if(x instanceof byte[])return (byte[])x;check(x instanceof String,"Prefixo RPA inválido");return ((String)x).getBytes(StandardCharsets.ISO_8859_1);}
    /** Restricted data-only pickle VM. Rejects imports, arbitrary REDUCE, objects and persistent IDs. */
    static final class Pickle {
        final byte[] data;int p=0; final ArrayList<Object> stack=new ArrayList<>();final Map<Integer,Object> memo=new HashMap<>();static final Object NONE=new Object();final Object MARK=new Object(), CODEC=new Object(), EMPTY_BYTES=new Object();
        Pickle(byte[] d){data=d;}
        int u()throws IOException{check(p<data.length,"Pickle truncado");return data[p++]&255;}
        byte[] take(int n)throws IOException{check(n>=0&&n<=data.length-p,"Pickle truncado");byte[] a=Arrays.copyOfRange(data,p,p+n);p+=n;return a;}
        int i()throws IOException{return (int)le(take(4),0,4);}
        Object pop()throws IOException{check(!stack.isEmpty(),"Pilha inválida");return stack.remove(stack.size()-1);}
        Object top()throws IOException{check(!stack.isEmpty(),"Pilha inválida");return stack.get(stack.size()-1);}
        void push(Object o)throws IOException{check(stack.size()<100000,"Pilha excessiva");stack.add(o);}
        List<Object> marked()throws IOException{int k=stack.lastIndexOf(MARK);check(k>=0,"Marca ausente");List<Object> a=new ArrayList<>(stack.subList(k+1,stack.size()));stack.subList(k,stack.size()).clear();return a;}
        String line()throws IOException{int s=p;while(u()!=10){}return ascii(data,s,p-s-1);}
        void put(int k)throws IOException{check(k>=0&&k<200000,"Memo inválido");memo.put(k,top());}
        @SuppressWarnings("unchecked") void set(Map<Object,Object> m,Object k,Object v)throws IOException{check((k instanceof String||k instanceof byte[])&&m.size()<MAX_ENTRIES&&!m.containsKey(k),"Chave inválida");m.put(k,v);}
        @SuppressWarnings("unchecked") Object parse()throws IOException{
            int ops=0;while(true){check(!Thread.currentThread().isInterrupted(),"Leitura interrompida");check(++ops<2000000,"Índice excessivo");int op=u();
                switch(op){
                    case 0x80:check(u()<=5,"Protocolo pickle não suportado");break;
                    case 0x95:long frame=le(take(8),0,8);check(frame>=0&&frame<=data.length-p,"Frame inválido");break;
                    case '.':check(stack.size()==1,"Pilha inválida");return pop();
                    case '(':push(MARK);break;
                    case '}':push(new LinkedHashMap<>());break;
                    case ']':push(new ArrayList<>());break;
                    case ')':push(new Object[0]);break;
                    case 'N':push(NONE);break;
                    case 'K':push((long)u());break;
                    case 'M':push(le(take(2),0,2));break;
                    case 'J':push((long)i());break;
                    case 0x8a:case 0x8b:{int n=op==0x8a?u():i();check(n<=8,"Inteiro pickle inválido");byte[] b=take(n);long v=le(b,0,n);if(n>0&&n<8&&(b[n-1]&128)!=0)v|=(-1L)<<(8*n);push(v);break;}
                    case 'X':push(new String(take(i()),StandardCharsets.UTF_8));break;
                    case 0x8c:push(new String(take(u()),StandardCharsets.UTF_8));break;
                    case 'U':case 'C':push(take(u()));break;
                    case 'T':case 'B':push(take(i()));break;
                    case 'q':put(u());break;case 'r':put(i());break;case 0x94:put(memo.size());break;
                    case 'h':case 'j':{int k=op=='h'?u():i();check(memo.containsKey(k),"Memo ausente");push(memo.get(k));break;}
                    case 0x85:case 0x86:case 0x87:{Object[] a=new Object[op-0x84];for(int j=a.length-1;j>=0;j--)a[j]=pop();push(a);break;}
                    case 't':push(marked().toArray());break;
                    case 'l':push(marked());break;
                    case 'a':{Object v=pop();List<Object> a=(List<Object>)top();check(a.size()<100000,"Lista excessiva");a.add(v);break;}
                    case 'e':{List<Object> v=marked();List<Object>a=(List<Object>)top();check(a.size()+v.size()<=100000,"Lista excessiva");a.addAll(v);break;}
                    case 's':{Object v=pop(),k=pop();set((Map<Object,Object>)top(),k,v);break;}
                    case 'u':case 'd':{List<Object>a=marked();check(a.size()%2==0,"Mapa inválido");Map<Object,Object>m=op=='d'?new LinkedHashMap<>(): (Map<Object,Object>)top();for(int j=0;j<a.size();j+=2)set(m,a.get(j),a.get(j+1));if(op=='d')push(m);break;}
                    case 'c':{String module=line(), symbol=line();if(module.equals("_codecs")&&symbol.equals("encode"))push(CODEC);else if((module.equals("__builtin__")||module.equals("builtins"))&&symbol.equals("bytes"))push(EMPTY_BYTES);else throw new IOException("Importação pickle proibida");break;}
                    case 'R':{Object args=pop(), callable=pop();check(args instanceof Object[],"REDUCE proibido");Object[] a=(Object[])args;if(callable==EMPTY_BYTES&&a.length==0)push(new byte[0]);else {check(callable==CODEC&&a.length==2&&a[0] instanceof String&&"latin1".equals(a[1]),"Codec pickle proibido");push(bytes(a[0]));}break;}
                    default:throw new IOException("Operação pickle não suportada: "+op);
                }
            }
        }
    }
    static void copy(File file,Entry e,OutputStream out,long limit)throws IOException{
        check(!e.folder&&limit>=0,"Selecione um arquivo");long remaining=Math.min(e.size,limit);byte[] b=new byte[65536];
        try(Image r=openImage(file)){for(Part p:e.parts){
            int prefix=(int)Math.min(remaining,p.prefix.length);out.write(p.prefix,0,prefix);remaining-=prefix;
            long n=Math.min(remaining,p.length),off=p.offset;check(off>=0&&off<=r.length()-n,"Arquivo alterado");
            while(n>0){check(!Thread.currentThread().isInterrupted(),"Operação cancelada");int k=(int)Math.min(n,b.length);r.read(off,b,0,k);out.write(b,0,k);n-=k;remaining-=k;off+=k;}
            if(remaining==0)break;
        }}
        check(remaining==0,"Entrada incompleta");
    }
}
