package id.tege.suara;

import java.io.*;
import java.nio.*;
import java.util.*;

final class Sound {
    static final int RATE=24000;
    static byte[] header(int samples) {
        return ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0x46464952).putInt(36+2*samples).putInt(0x45564157).putInt(0x20746d66)
            .putInt(16).putShort((short)1).putShort((short)1).putInt(RATE).putInt(RATE*2)
            .putShort((short)2).putShort((short)16).putInt(0x61746164).putInt(samples*2).array();
    }
    static float[] readWav(InputStream input) throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] buf=new byte[32768];
        int n;
        while((n=input.read(buf))!=-1) {
            if(out.size()+n>10*1024*1024) throw new IOException("Ukuran WAV maksimal 10 MB");
            out.write(buf,0,n);
        }
        ByteBuffer b=ByteBuffer.wrap(out.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
        IOException fmt=new IOException("Pilih WAV PCM 16-bit mono atau stereo, 3–12 detik");
        if(b.limit()<44 || b.getInt()!=0x46464952 || b.getInt(8)!=0x45564157) throw fmt;
        int hz=0, ch=0;
        b.position(12);
        while(b.remaining()>=8) {
            int type=b.getInt(), size=b.getInt(), pos=b.position();
            if(size<0 || size>b.remaining()) throw fmt;
            if(type==0x20746d66) {
                if(size<16 || b.getShort()!=1 || b.getShort(pos+14)!=16) throw fmt;
                ch=b.getShort(); hz=b.getInt();
                if(ch<1 || ch>2 || hz<8000 || hz>192000) throw fmt;
            } else if(type==0x61746164 && ch>0) {
                int frames=size/(ch*2);
                if(frames<hz*3 || frames>hz*12) throw fmt;
                float[] pcm=new float[(int)((long)frames*RATE/hz)];
                float peak=0;
                for(int i=0;i<pcm.length;i++) {
                    double idx=i*(double)hz/RATE;
                    int j=(int)idx, k=Math.min(j+1,frames-1);
                    for(int c=0;c<ch;c++) {
                        int v=b.getShort(pos+2*(j*ch+c)), w=b.getShort(pos+2*(k*ch+c));
                        pcm[i]+=(v+(w-v)*(idx-j))/(32768.0*ch);
                    }
                    peak=Math.max(peak,Math.abs(pcm[i]));
                }
                if(peak<0.003f) throw new IOException("Suara referensi terlalu pelan");
                return pcm;
            }
            if(pos+size+(size&1)>b.limit()) throw fmt;
            b.position(pos+size+(size&1));
        }
        throw fmt;
    }
    static List<String> split(String raw) {
        List<String> result=new ArrayList<>();
        for(String part:raw.trim().split("\\n+|(?<=[.!?])\\s+")) {
            String s=part.trim();
            while(s.length()>180) {
                int cut=s.lastIndexOf(' ',180);
                if(cut<50) cut=Character.isHighSurrogate(s.charAt(179))?179:180;
                result.add(s.substring(0,cut));
                s=s.substring(cut).trim();
            }
            if(!s.isEmpty()) result.add(s);
        }
        return result;
    }
    static String stamp(int samples) {
        int ms=samples/24;
        return String.format(Locale.ROOT,"%02d:%02d:%02d,%03d",ms/3600000,ms/60000%60,ms/1000%60,ms%1000);
    }
    static byte[] bytes(short[] pcm) {
        ByteBuffer b=ByteBuffer.allocate(2*pcm.length).order(ByteOrder.LITTLE_ENDIAN);
        b.asShortBuffer().put(pcm);
        return b.array();
    }
}
