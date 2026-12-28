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
    static boolean supports(File f) { return ext(f).equals("rpa") || ext(f).equals("iso"); }
    static List<Entry> read(File file) throws IOException {
        check(file.isFile()&&file.canRead(),"Arquivo inacessível");
        try(RandomAccessFile r=new RandomAccessFile(file,"r")){
            LinkedHashMap<String,Entry> entries=new LinkedHashMap<>();
            if(ext(file).equals("rpa")) rpa(r,entries); else if(ext(file).equals("iso")) iso(r,entries); else throw new IOException("Formato não suportado");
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
    static boolean hasRockRidge(File file) throws IOException {
        try(RandomAccessFile r=new RandomAccessFile(file,"r")){
            for(int i=16;i<256;i++){
                byte[] d=at(r,i*2048L,2048);
                if(!ascii(d,1,5).equals("CD001"))return false;
                if((d[0]&255)==255)return false;
                if((d[0]&255)!=1)continue;
                long off=le(d,158,4)*2048;
                byte[] root=at(r,off,2048);
                int n=root[0]&255;
                for(int p=34;p+7<=n;p++){
                    if(root[p]=='S'&&root[p+1]=='P'&&root[p+2]==7&&root[p+3]==1&&(root[p+4]&255)==0xbe&&(root[p+5]&255)==0xef)return true;
                }
                return false;
            }
            return false;
        }
    }
    static void iso(RandomAccessFile r,Map<String,Entry> entries)throws IOException{
        byte[] primary=null,joliet=null; boolean ended=false;
        for(int i=16;i<256;i++){
            byte[] d=at(r,i*2048L,2048); check(ascii(d,1,5).equals("CD001")&&d[6]==1,"ISO 9660 não reconhecida (UDF não suportado)");
            int type=d[0]&255; if(type==1)primary=d;
            if(type==2&&d[88]==37&&d[89]==47&&(d[90]==64||d[90]==67||d[90]==69))joliet=d;
            if(type==255){ended=true;break;}
        }
        check(primary!=null&&ended,"Descritores ISO incompletos");
        byte[] d=joliet!=null?joliet:primary; check(le(d,128,2)==2048,"Setor ISO não suportado");
        dir(r,entries,"",le(d,158,4)*2048,le(d,166,4),joliet!=null,new HashSet<>(),0,new long[]{0});
    }
    static void dir(RandomAccessFile r,Map<String,Entry> entries,String parent,long off,long len,boolean joliet,Set<Long> seen,int depth,long[] budget)throws IOException{
        check(depth<=32&&len<=MAX_INDEX&&off<=r.length()-len&&seen.add(off),"Diretório ISO inválido ou cíclico");
        budget[0]+=len;check(budget[0]<=64L*1024*1024,"Índice ISO grande demais");
        byte[] data=at(r,off,(int)len);
        for(int p=0;p<data.length;){
            check(!Thread.currentThread().isInterrupted(),"Leitura interrompida");
            int n=data[p]&255; if(n==0){p=(p/2048+1)*2048;continue;}
            check(n>=34&&p+n<=data.length&&p%2048+n<=2048,"Registro ISO inválido");
            int names=data[p+32]&255;check(names>0&&33+names<=n,"Nome ISO inválido");
            if(names==1&&(data[p+33]==0||data[p+33]==1)){p+=n;continue;}
            check(data[p+1]==0&&data[p+26]==0&&data[p+27]==0&&(data[p+25]&128)==0,"ISO com extensões de dados não suportadas");
            String name=new String(data,p+33,names,joliet?StandardCharsets.UTF_16BE:StandardCharsets.US_ASCII);
            name=name.replaceFirst(";[0-9]+$",""); if(name.endsWith("."))name=name.substring(0,name.length()-1);
            check(!name.contains("/"),"Nome ISO inválido");
            String full=parent.isEmpty()?name:parent+"/"+name; long start=le(data,p+2,4)*2048, size=le(data,p+10,4);
            check(start<=r.length()-size,"Extensão ISO fora do arquivo"); boolean folder=(data[p+25]&2)!=0;
            add(entries,new Entry(full,folder,folder?Collections.emptyList():Collections.singletonList(new Part(start,size,new byte[0]))));
            if(folder)dir(r,entries,full,start,size,joliet,seen,depth+1,budget);
            p+=n;
        }
    }
    static void rpa(RandomAccessFile r,Map<String,Entry> entries)throws IOException{
        ByteArrayOutputStream hbuf=new ByteArrayOutputStream(); int ch; while((ch=r.read())!=10){check(ch>=0&&hbuf.size()<79,"Cabeçalho RPA inválido");hbuf.write(ch);} String header=new String(hbuf.toByteArray(),StandardCharsets.US_ASCII);
        String[] h=header.split(" "); boolean v3=h.length==3&&h[0].equals("RPA-3.0");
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
                long offset=((Long)a[0])^key,len=((Long)a[1])^key;byte[] prefix=a.length==3?bytes(a[2]):new byte[0];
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
        final byte[] data;int p=0; final ArrayList<Object> stack=new ArrayList<>();final Map<Integer,Object> memo=new HashMap<>();final Object MARK=new Object(), CODEC=new Object(), EMPTY_BYTES=new Object();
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
        check(!e.folder,"Selecione um arquivo");long remaining=Math.min(e.size,limit);byte[] b=new byte[65536];
        try(RandomAccessFile r=new RandomAccessFile(file,"r")){for(Part p:e.parts){
            int prefix=(int)Math.min(remaining,p.prefix.length);out.write(p.prefix,0,prefix);remaining-=prefix;
            long n=Math.min(remaining,p.length);check(p.offset>=0&&p.offset<=r.length()-n,"Arquivo alterado");r.seek(p.offset);
            while(n>0){check(!Thread.currentThread().isInterrupted(),"Operação cancelada");int k=(int)Math.min(n,b.length);r.readFully(b,0,k);out.write(b,0,k);n-=k;remaining-=k;}
            if(remaining==0)break;
        }}
    }
}
