package id.tege.suara;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public class Probe {
    static byte[] utf(String s){return s.getBytes(StandardCharsets.UTF_8);}
    public static void main(String[] args) throws Exception {
        assert Sound.stamp(24000*65+4800).equals("00:01:05,200");
        assert Sound.split("Satu. Dua?\nTiga!").size()==3;
        assert Sound.split("sejarah ".repeat(100)).stream().allMatch(s->s.length()<=180);
        short[] test=new short[96000];
        Arrays.fill(test,(short)4200);
        ByteArrayOutputStream wav=new ByteArrayOutputStream();
        wav.write(Sound.header(test.length)); wav.write(Sound.bytes(test));
        float[] samples=Sound.readWav(new ByteArrayInputStream(wav.toByteArray()));
        assert samples.length==96000 && samples[7]>0.12;
        try { Sound.readWav(new ByteArrayInputStream(new byte[80])); throw new AssertionError(); }
        catch(IOException expected){}
        File[] keys=new File("../Aplikasi Windows/app/suara").listFiles(File::isDirectory);
        assert keys!=null && keys.length==12;
        for(File k:keys){
            try(InputStream in=new FileInputStream(new File(k,"kunci_suara.wav"))){assert Sound.readWav(in).length>0;}
            assert new File(k,"kunci_suara.txt").length()>20;
        }
        System.out.println("WAV, SRT, segmentation, 12 voice keys OK");
        if(args.length==0)return;
        Models m=new Models(new File("out"));
        Models.Report log=(s,p)->{if(p==100) System.out.println(s);};
        m.download(log);
        assert m.ready();
        for(int i=0;i<2;i++)m.verify(i,m.file(i),log);
        long ctx=Engine.open(utf(m.file(0).getPath()),utf(m.file(1).getPath()));
        try {
            String sentence="Selamat pagi. Hari ini kita belajar sejarah Indonesia.";
            short[] pcm=Engine.speak(ctx,utf(sentence),utf("id"),utf("female, young adult"),8,42,null,utf(""));
            System.out.println("Indonesian TTS produced "+pcm.length+" samples");
            assert pcm.length>12000;
            float[] voice=new float[Math.min(240000,pcm.length)];
            for(int i=0;i<voice.length;i++)voice[i]=pcm[i]/32768f;
            short[] clone=Engine.speak(ctx,utf("Halo, saya Tingang."),utf("id"),utf(""),8,42,voice,utf(sentence));
            assert clone.length>6000;
            System.out.println("Reference mode produced "+clone.length+" samples");
        } finally {Engine.close(ctx);}
    }
}
