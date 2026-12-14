package id.tege.suara;

import java.io.*;
import java.net.*;
import java.security.*;
import java.util.*;
import java.nio.file.*;

final class Models {
    static final String URL_PREFIX="https://huggingface.co/Serveurperso/OmniVoice-GGUF/resolve/361609388ae572a820d085185bbbe2a2aac4b30e/";
    static final String[] NAMES={"omnivoice-base-Q8_0.gguf","omnivoice-tokenizer-F32.gguf"};
    static final long[] SIZE={656395008L,734300704L};
    static final String[] HASH={"2882d887921798aea13d45236556bdf8012842ab6f8cd2690943eead6289f298",
        "83820c6316da023076af7c1d06de5e38dcd09ae9f42203675bf8b3bd9a58e330"};
    final File dir;
    Models(File dir) { this.dir=dir; }
    File file(int i) { return new File(dir,NAMES[i]); }
    File part(int i) { return new File(dir,NAMES[i]+".part"); }
    boolean ok(int i) {return file(i).length()==SIZE[i];}
    boolean ready(){return ok(0)&&ok(1);}
    interface Report { void update(String text,int percent) throws IOException; }
    void verify(int i,File path,Report r) throws Exception {
        if(path.length()!=SIZE[i]) throw new IOException("Ukuran berkas belum sesuai. Lanjutkan unduhan.");
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(path)) {
            byte[] buf=new byte[262144]; int n; long total=0;
            while((n=in.read(buf))!=-1) {
                md.update(buf,0,n); total+=n;
                if(total%8388608==0)r.update("Verifikasi model "+(i+1)+"/2",(int)(100*total/SIZE[i]));
            }
        }
        StringBuilder s=new StringBuilder();
        for(byte b:md.digest()) s.append(String.format(Locale.ROOT,"%02x",b&255));
        if(!HASH[i].equals(s.toString())) {
            Files.deleteIfExists(path.toPath());
            throw new IOException("SHA-256 tidak cocok. Berkas rusak dihapus, unduh ulang.");
        }
        if(!path.equals(file(i))) Files.move(path.toPath(),file(i).toPath(),StandardCopyOption.REPLACE_EXISTING);
    }
    void copy(int i,InputStream in,File dest,long have,Report r) throws Exception {
        if(dir.getUsableSpace()<SIZE[i]-have+67108864L) throw new IOException("Kosongkan ruang penyimpanan dahulu");
        byte[] buf=new byte[131072];
        try(OutputStream out=new FileOutputStream(dest,have>0)) {
            int n; long last=0;
            while((n=in.read(buf))!=-1) {
                if(have+n>SIZE[i])throw new IOException("Berkas tidak cocok dengan model yang dipilih");
                out.write(buf,0,n); have+=n;
                if(have-last>=524288 || have==SIZE[i]) {
                    r.update("Model "+(i+1)+"/2   ·   "+have/1000000+" / "+SIZE[i]/1000000+" MB",(int)(100*have/SIZE[i]));
                    last=have;
                }
            }
        }
        verify(i,dest,r);
    }
    void download(Report r) throws Exception {
        for(int i=0;i<2;i++) {
            if(ok(i)) continue;
            File dest=part(i);
            long have=dest.length();
            if(have==SIZE[i]) {verify(i,dest,r); continue;}
            r.update("Menghubungkan ke Hugging Face…",0);
            URL url=new URL(URL_PREFIX+NAMES[i]+"?download=true");
            for(int hop=0;hop<=8;hop++) {
                if(!"https".equals(url.getProtocol()))throw new IOException("Sambungan tidak aman");
                HttpURLConnection c=(HttpURLConnection)url.openConnection();
                try {
                    c.setInstanceFollowRedirects(false);
                    c.setRequestProperty("Accept-Encoding","identity");
                    if(have>0)c.setRequestProperty("Range","bytes="+have+"-");
                    c.setConnectTimeout(20000); c.setReadTimeout(30000);
                    int code=c.getResponseCode();
                    if(code>=300&&code<400&&c.getHeaderField("Location")!=null){
                        url=new URL(url,c.getHeaderField("Location")); continue;
                    }
                    if(code==200)have=0;
                    else if(code!=206 || !String.valueOf(c.getHeaderField("Content-Range")).startsWith("bytes "+have+"-"))
                        throw new IOException("Unduhan gagal (HTTP "+code+"). Coba lagi atau impor GGUF.");
                    try(InputStream in=c.getInputStream()){copy(i,in,dest,have,r);}
                    break;
                } finally { c.disconnect(); }
            }
            if(!ok(i))throw new IOException("Unduhan terputus. Silakan lanjutkan.");
        }
    }
}
