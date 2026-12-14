package id.tege.suara;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import java.io.*;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.zip.*;

final class Exports {
    static final String DIR=Environment.DIRECTORY_DOWNLOADS+"/TeGe-Suara/";
    static final class Saved {
        final Uri uri; final String name; final long size;
        Saved(Uri uri,String name,long size){this.uri=uri;this.name=name;this.size=size;}
    }
    // Only accept the canonical 24 kHz mono PCM16 files produced by this app.
    static void validate(File source) throws IOException {
        long size=source.length();
        if(!source.isFile() || size<=0)throw new IOException("Berkas sumber kosong. Coba simpan lagi dari aplikasi asal.");
        if(source.getName().endsWith(".wav")){
            if(size<=44 || (size&1)!=0 || size>Integer.MAX_VALUE)throw new IOException("WAV kosong atau terpotong.");
            byte[] header=new byte[44];
            try(DataInputStream in=new DataInputStream(new FileInputStream(source))){in.readFully(header);}
            if(!Arrays.equals(header,Sound.header((int)((size-44)/2))))throw new IOException("WAV belum lengkap atau formatnya berbeda.");
        }
    }
    static void zip(File source,File target)throws IOException{
        validate(source);
        try(ZipOutputStream out=new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(target)));
            FileInputStream in=new FileInputStream(source)){
            out.putNextEntry(new ZipEntry("TeGe-Suara.wav"));
            Studio.transfer(in,out,Integer.MAX_VALUE);
            out.closeEntry();
        }
    }
    static byte[] digest(InputStream in,long expected)throws Exception{
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        long n=0;byte[] b=new byte[65536];
        try(InputStream stream=in){
            if(stream==null)throw new IOException("Berkas tidak bisa dibaca ulang.");
            int k;while((k=stream.read(b))!=-1){md.update(b,0,k);n+=k;}
        }
        if(n!=expected||n==0)throw new IOException("Ukuran berkas salah. Terbaca "+n+" dari "+expected+" byte.");
        return md.digest();
    }
    static void verify(ContentResolver cr,Uri uri,byte[] expected,long size)throws Exception{
        if(!Arrays.equals(expected,digest(cr.openInputStream(uri),size)))
            throw new IOException("Isi salinan berbeda dari sumber.");
    }
    static Saved save(ContentResolver cr,File source,String prefix,String ext)throws Exception{
        validate(source);
        long size=source.length();
        byte[] expected=digest(new FileInputStream(source),size);
        String name=prefix+"-"+System.currentTimeMillis()+"."+ext;
        ContentValues values=new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME,name);
        values.put(MediaStore.MediaColumns.MIME_TYPE,ext.equals("wav")?"audio/wav":ext.equals("zip")?"application/zip":"application/x-subrip");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH,DIR);
        values.put(MediaStore.MediaColumns.IS_PENDING,1);
        Uri uri=cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);
        if(uri==null)throw new IOException("Folder Download tidak dapat ditulis.");
        boolean ok=false;
        try {
            try(InputStream in=new FileInputStream(source);OutputStream out=cr.openOutputStream(uri,"w")){
                if(out==null)throw new IOException("Gagal membuka tujuan.");
                Studio.transfer(in,out,Integer.MAX_VALUE);out.flush();
            }
            verify(cr,uri,expected,size);
            values.clear();values.put(MediaStore.MediaColumns.IS_PENDING,0);
            if(cr.update(uri,values,null,null)!=1)throw new IOException("Gagal menerbitkan berkas.");
            verify(cr,uri,expected,size);
            try(android.database.Cursor c=cr.query(uri,new String[]{MediaStore.MediaColumns.DISPLAY_NAME},null,null,null)){
                if(c!=null&&c.moveToFirst())name=c.getString(0);
            }
            ok=true;return new Saved(uri,name,size);
        }finally{
            if(!ok)try{cr.delete(uri,null,null);}catch(RuntimeException ignored){}
        }
    }
}
