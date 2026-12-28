package com.mxlfall.pandora;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Non-executing inspection of game resources. All reads bounded. */
final class PandoraGameMetadata {
    private static long u32(byte[] b,int i,ByteOrder order){return Integer.toUnsignedLong(ByteBuffer.wrap(b,i,4).order(order).getInt());}
    private static int u16(byte[] b,int i,ByteOrder order){return Short.toUnsignedInt(ByteBuffer.wrap(b,i,2).order(order).getShort());}
    private static String ascii(byte[] b,int i,int n){return new String(b,i,n,StandardCharsets.US_ASCII);}
    static boolean playable(File file)throws IOException{
        byte[] b=head(file,16);String ext=extension(file);
        if(ext.equals("pmf"))return b.length>=16&&ascii(b,0,4).equals("PSMF")&&u32(b,8,ByteOrder.BIG_ENDIAN)>=16&&u32(b,8,ByteOrder.BIG_ENDIAN)<file.length();
        return ext.equals("at3")&&b.length>=12&&((ascii(b,0,4).equals("RIFF")&&ascii(b,8,4).equals("WAVE"))||ascii(b,0,3).equals("EA3")||ascii(b,0,3).equals("ea3"));
    }
    static String extension(File f){return f.getName().substring(f.getName().lastIndexOf('.')+1).toLowerCase(Locale.ROOT);}
    private static byte[] head(File file,int max)throws IOException{
        try(RandomAccessFile f=new RandomAccessFile(file,"r")){
            byte[] b=new byte[(int)Math.min(max,f.length())];f.readFully(b);return b;
        }
    }
    private static String printable(String s){return s.replaceAll("[\\p{Cntrl}&&[^\\t]]"," ").trim();}
    static String describe(File file)throws IOException{
        byte[] b=head(file,4096);String ext=extension(file);
        if(b.length>=20&&b[0]==0&&ascii(b,1,3).equals("PSF")){
            if(file.length()>1024*1024)return "PSF/SFO · tabela acima do limite de inspeção";
            return sfo(head(file,1024*1024));
        }
        if(b.length>=20&&b[0]==127&&ascii(b,1,3).equals("ELF")){
            ByteOrder order=b[5]==2?ByteOrder.BIG_ENDIAN:ByteOrder.LITTLE_ENDIAN;
            return "ELF / executável · somente leitura\nClasse: "+(b[4]==1?"32 bits":b[4]==2?"64 bits":"desconhecida")+"\nMáquina: "+u16(b,18,order)+"\nOrdem: "+order;
        }
        if(b.length>=4&&ascii(b,0,4).equals("~PSP"))return "Módulo PSP protegido (~PSP)\nNão é executado nem descriptografado.";
        if(b.length>=16&&ascii(b,0,4).equals("PSMF"))return "PSMF · vídeo PSP\nVersão: "+printable(ascii(b,4,4))+"\nOffset do fluxo: "+u32(b,8,ByteOrder.BIG_ENDIAN)+"\nBytes declarados: "+u32(b,12,ByteOrder.BIG_ENDIAN);
        if(b.length>=12&&ascii(b,0,4).equals("RIFF")&&ascii(b,8,4).equals("WAVE")){
            for(int p=12;p+8<=b.length;){
                long n=u32(b,p+4,ByteOrder.LITTLE_ENDIAN);
                if(ascii(b,p,4).equals("fmt ")&&n>=16&&p+24<=b.length){
                    int tag=u16(b,p+8,ByteOrder.LITTLE_ENDIAN);
                    return "RIFF/WAVE\nCódigo de áudio: 0x"+Integer.toHexString(tag)+"\nCanais: "+u16(b,p+10,ByteOrder.LITTLE_ENDIAN)+"\nAmostragem: "+u32(b,p+12,ByteOrder.LITTLE_ENDIAN)+" Hz";
                }
                long next=p+8L+n+(n&1);if(next>b.length||next<=p)break;p=(int)next;
            }
            return "RIFF/WAVE · cabeçalho de áudio";
        }
        if(ext.equals("at3")&&b.length>=3&&(ascii(b,0,3).equals("EA3")||ascii(b,0,3).equals("ea3")))return "Áudio Sony EA3 / OMA";
        if(b.length>=4&&ascii(b,0,4).equals("PK\003\004"))return "Assinatura ZIP";
        if(b.length>=8&&(b[0]&255)==137&&ascii(b,1,3).equals("PNG"))return "Assinatura PNG";
        return "Dados binários · "+file.length()+" bytes";
    }
    static String sfo(byte[] b)throws IOException{
        if(b.length<20||b[0]!=0||!ascii(b,1,3).equals("PSF"))throw new IOException("SFO inválido.");
        long keys=u32(b,8,ByteOrder.LITTLE_ENDIAN),values=u32(b,12,ByteOrder.LITTLE_ENDIAN),count=u32(b,16,ByteOrder.LITTLE_ENDIAN);
        if(count>1024||20+count*16>keys||keys>values||values>b.length)throw new IOException("Tabela SFO inválida.");
        StringBuilder out=new StringBuilder("PSF/SFO · metadados\n");
        for(int i=0;i<count;i++){
            int p=20+i*16;
            long key=keys+u16(b,p,ByteOrder.LITTLE_ENDIAN),len=u32(b,p+4,ByteOrder.LITTLE_ENDIAN),offset=values+u32(b,p+12,ByteOrder.LITTLE_ENDIAN);
            int format=u16(b,p+2,ByteOrder.LITTLE_ENDIAN);
            if(key<keys||key>=values||offset<values||offset>b.length||len>b.length-offset)throw new IOException("Entrada SFO inválida.");
            int end=(int)key;while(end<values&&b[end]!=0&&end-key<=256)end++;
            if(end>=values||end-key>256)throw new IOException("Nome SFO inválido.");
            out.append(printable(new String(b,(int)key,end-(int)key,StandardCharsets.UTF_8))).append(": ");
            if(format==0x0204)out.append(printable(new String(b,(int)offset,(int)Math.min(len,4096),StandardCharsets.UTF_8)));
            else if(format==0x0404&&len==4)out.append(u32(b,(int)offset,ByteOrder.LITTLE_ENDIAN));
            else out.append("[").append(len).append(" bytes]");
            out.append('\n');
            if(out.length()>65536)break;
        }
        return out.toString();
    }
}
