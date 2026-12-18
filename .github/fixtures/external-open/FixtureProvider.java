package com.mxlfall.pandorafixture;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.zip.*;

public final class FixtureProvider extends ContentProvider {
    static String name(String id){
        switch(id){
            case "image": return "external-image.png";
            case "pdf": return "external-document.pdf";
            case "zip": return "external-archive.zip";
            case "xapk": return "external-package.xapk";
            case "denied": return "blocked-document.pdf";
            default: throw new IllegalArgumentException("Unknown fixture");
        }
    }
    static String mime(String id){
        switch(id){
            case "image": return "image/png";
            case "pdf": case "denied": return "application/pdf";
            case "zip": return "application/zip";
            case "xapk": return "application/octet-stream";
            default: throw new IllegalArgumentException("Unknown fixture");
        }
    }
    static void entry(ZipOutputStream zip,String name,byte[] data)throws IOException{
        zip.putNextEntry(new ZipEntry(name));zip.write(data);zip.closeEntry();
    }
    static File prepare(Context context,String id)throws IOException{
        File f=new File(context.getFilesDir(),name(id));
        if(f.isFile())return f;
        try(FileOutputStream out=new FileOutputStream(f)){
            if(id.equals("image")){
                Bitmap bitmap=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888);
                bitmap.eraseColor(Color.BLUE);bitmap.compress(Bitmap.CompressFormat.PNG,100,out);bitmap.recycle();
            }else if(id.equals("pdf")||id.equals("denied")){
                PdfDocument doc=new PdfDocument();
                PdfDocument.Page page=doc.startPage(new PdfDocument.PageInfo.Builder(128,128,1).create());
                page.getCanvas().drawColor(Color.WHITE);doc.finishPage(page);doc.writeTo(out);doc.close();
            }else{
                try(ZipOutputStream zip=new ZipOutputStream(out)){
                    if(id.equals("zip"))entry(zip,"case-folder/hello.txt",new byte[]{65});
                    else{
                        ByteArrayOutputStream apk=new ByteArrayOutputStream();
                        try(ZipOutputStream inner=new ZipOutputStream(apk)){entry(inner,"AndroidManifest.xml",new byte[]{1});}
                        entry(zip,"base.apk",apk.toByteArray());entry(zip,"manifest.json","{}".getBytes("UTF-8"));
                    }
                }
            }
        }
        return f;
    }
    private String id(Uri uri){return uri.getLastPathSegment();}
    @Override public boolean onCreate(){return true;}
    @Override public String getType(Uri uri){return mime(id(uri));}
    @Override public Cursor query(Uri uri,String[] projection,String sel,String[] args,String order){
        try{
            File f=prepare(getContext(),id(uri));
            String[] cols=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;
            MatrixCursor result=new MatrixCursor(cols);Object[] values=new Object[cols.length];
            for(int i=0;i<cols.length;i++){
                if(OpenableColumns.DISPLAY_NAME.equals(cols[i]))values[i]=name(id(uri));
                else if(OpenableColumns.SIZE.equals(cols[i]))values[i]=f.length();
            }
            result.addRow(values);return result;
        }catch(IOException e){throw new IllegalStateException(e);}
    }
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
        if(!mode.equals("r"))throw new SecurityException("Read only");
        try{return ParcelFileDescriptor.open(prepare(getContext(),id(uri)),ParcelFileDescriptor.MODE_READ_ONLY);}
        catch(IOException e){throw new FileNotFoundException(e.toString());}
    }
    @Override public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
    @Override public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
    @Override public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
}
