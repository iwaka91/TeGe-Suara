package id.tege.suara;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

public final class Studio extends Activity {
    static final int INK=0xff102d34, TEAL=0xff086757, MINT=0xff75ecc5, DIM=0xff50676b,
        BG=0xfff1f5f4, WHITE=0xffffffff, DARK=0xff163a40, SOFT=0xffe2f5ed;
    static final String[] LANG={"id","jv","bjn","en","ms","ja","ko","zh",""};
    static final String[] VOICE={"dani","hadi","feri","hariz","ahmad","neng","yani","wati","kasturi","leci","siti","siva"};
    static final String[] CHOICES={"Dani · cowok, dewasa muda","Hadi · cowok, paruh baya","Feri · cowok, remaja",
        "Hariz · cowok, remaja","Ahmad · cowok, anak","Neng · cewek, dewasa muda","Yani · cewek, dewasa muda",
        "Wati · cewek, paruh baya","Kasturi · cewek, remaja","Leci · cewek, anak","Siti · cewek, anak","Siva · cewek, anak",
        "Tambah suara (rekaman sendiri)"};
    static final int CLONE=12;
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    final ArrayList<View> controls=new ArrayList<>();
    Models models;
    SharedPreferences prefs;
    LinearLayout root,content,reference,output;
    ScrollView scroll;
    TextView status,modelTitle,info,modelNote,refLabel,metrics,count;
    EditText input,transcript;
    Spinner lang,style,steps,profile;
    Button generate,abort,play,download;
    ProgressBar progress;
    MediaPlayer player;
    boolean busy;
    volatile boolean cancel,nativeActive;
    int slot;
    File latest;
    String runtimeError;

    int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    GradientDrawable bg(int color,int radius){
        GradientDrawable d=new GradientDrawable(); d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    LinearLayout box(LinearLayout parent,boolean horizontal,int color,int pad,int radius){
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(horizontal?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        l.setPadding(dp(pad),dp(pad),dp(pad),dp(pad));l.setBackground(bg(color,radius));
        if(horizontal)l.setGravity(Gravity.CENTER_VERTICAL);
        if(parent!=null)parent.addView(l,new LinearLayout.LayoutParams(-1,-2));return l;
    }
    void space(LinearLayout p,int size){p.addView(new Space(this),dp(size),dp(size));}
    void flex(View v){v.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));}
    TextView label(LinearLayout p,String value,int sp,int color,boolean bold){
        TextView t=new TextView(this); t.setText(value); t.setTextSize(sp); t.setTextColor(color);
        if(bold)t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        t.setLineSpacing(dp(1),1f);p.addView(t);return t;
    }
    Button button(LinearLayout p,String title,int color,int fg,Runnable task){
        Button b=new Button(this); b.setAllCaps(false);b.setText(title);b.setTextSize(14);
        b.setTextColor(fg);b.setMinHeight(dp(48));b.setMinWidth(0);b.setMinimumWidth(0);
        b.setPadding(dp(10),dp(6),dp(10),dp(6)); b.setBackground(bg(color,13));
        b.setElevation(0); b.setStateListAnimator(null);
        b.setOnClickListener(v->task.run());p.addView(b,-1,-2);controls.add(b);return b;
    }
    EditText edit(LinearLayout p,String hint,int lines,int max){
        EditText e=new EditText(this);e.setTextSize(16);e.setTextColor(INK);e.setHintTextColor(DIM);
        e.setHint(hint); e.setMinLines(lines);e.setMaxLines(lines+5);e.setGravity(Gravity.TOP|Gravity.START);
        e.setBackground(bg(BG,12)); e.setPadding(dp(12),dp(12),dp(12),dp(12));
        e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});
        p.addView(e,-1,-2);controls.add(e);return e;
    }
    Spinner select(LinearLayout p,String title,String... choices){
        label(p,title,13,DIM,true);Spinner s=new Spinner(this);
        ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,choices);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(a);s.setMinimumHeight(dp(48));p.addView(s,-1,-2);controls.add(s);return s;
    }
    void changed(Spinner s,Runnable action){
        s.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> a,View v,int i,long id){action.run();}
            public void onNothingSelected(AdapterView<?> a){}
        });
    }
    void message(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    void bottom(){scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        models=new Models(getNoBackupFilesDir());
        prefs=getSharedPreferences("studio",MODE_PRIVATE);
        try{ Engine.stop(false); }catch(LinkageError e){runtimeError="Mesin ARM64 gagal dimuat. "+e.getMessage();}
        root=box(null,false,INK,0,0);root.setFocusableInTouchMode(true);
        setContentView(root);
        root.setOnApplyWindowInsetsListener((v,w)->{
            if(Build.VERSION.SDK_INT>=30){
                android.graphics.Insets i=w.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                v.setPadding(i.left,i.top,i.right,i.bottom);
            } else v.setPadding(w.getSystemWindowInsetLeft(),w.getSystemWindowInsetTop(),w.getSystemWindowInsetRight(),w.getSystemWindowInsetBottom());
            return Build.VERSION.SDK_INT>=30?WindowInsets.CONSUMED:w.consumeSystemWindowInsets();
        });
        if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(INK);getWindow().setNavigationBarColor(INK);
        LinearLayout bar=box(root,true,INK,14,0);
        ImageView icon=new ImageView(this);icon.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));
        bar.addView(icon,dp(40),dp(40));space(bar,6);
        flex(label(bar,"TéGé Suara",22,WHITE,true));
        Button about=button(bar,"Info",DARK,MINT,this::about);about.setLayoutParams(new LinearLayout.LayoutParams(dp(66),-2));
        scroll=new ScrollView(this);scroll.setBackgroundColor(BG);scroll.setFillViewport(true);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        content=box(null,false,BG,14,0);scroll.addView(content,-1,-2);
        LinearLayout recovery=box(content,false,WHITE,14,18);
        label(recovery,"Terima WAV dari versi lama",17,INK,true);
        space(recovery,4);
        label(recovery,"Di aplikasi lama, pilih Simpan WAV lalu buka menu ☰ dan pilih TeGe Terima. Kembali ke sini untuk membuka hasil. Tidak perlu mengunduh model.",13,DIM,false);
        space(recovery,8);
        LinearLayout recoveryActions=box(recovery,true,0,0,0);
        flex(button(recoveryActions,"Buka kiriman",TEAL,WHITE,this::inbox));
        space(recoveryActions,6);
        flex(button(recoveryActions,"Uji simpan",SOFT,TEAL,this::testSave));
        space(content,12);
        LinearLayout model=box(content,false,DARK,16,19);
        modelTitle=label(model,"",17,MINT,true);space(model,4);
        modelNote=label(model,"",13,WHITE,false);space(model,10);
        LinearLayout actions=box(model,true,0,0,0);
        download=button(actions,"Unduh model",MINT,INK,()->manage());flex(download);
        space(actions,8);flex(button(actions,"Impor GGUF",INK,WHITE,()->chooseModel()));
        space(content,12);
        LinearLayout script=box(content,false,WHITE,16,19);
        LinearLayout title=box(script,true,0,0,0);flex(label(title,"Naskah",19,INK,true));
        count=label(title,"",12,DIM,false);space(script,10);
        input=edit(script,"Ketik atau tempel naskah di sini…",4,4000);
        input.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int c,int a){}
            public void onTextChanged(CharSequence s,int st,int b,int c){count.setText(s.length()+" / 4000");}
            public void afterTextChanged(Editable e){}
        });
        input.setText(prefs.getString("text","Halo, saya Tingang. Hari ini kita akan belajar sejarah Indonesia."));
        space(script,14);
        lang=select(script,"Bahasa","Indonesia","Jawa","Banjar","Inggris","Melayu","Jepang","Korea","Mandarin","Otomatis");
        style=select(script,"Suara",CHOICES);
        lang.setSelection(prefs.getInt("lang",0));style.setSelection(Math.min(prefs.getInt("voice",0),CLONE));
        reference=box(script,false,0,0,0);
        profile=select(reference,"Profil lokal","Suara 1","Suara 2","Suara 3");
        slot=prefs.getInt("slot",0);profile.setSelection(slot);
        refLabel=label(reference,"",13,TEAL,true);space(reference,8);
        LinearLayout refActions=box(reference,true,0,0,0);
        flex(button(refActions,"Pilih WAV",TEAL,WHITE,()->pick(20)));
        space(refActions,6);flex(button(refActions,"Hapus profil",SOFT,TEAL,this::deleteProfile));
        space(reference,8);
        label(reference,"Gunakan suara sendiri atau yang sudah mendapat izin pemiliknya. WAV PCM 16-bit, 3–12 detik.",13,DIM,false);
        space(reference,8); transcript=edit(reference,"Ketik persis ucapan dalam rekaman…",2,500);
        loadSlot();
        changed(profile,()->{saveSlot();slot=profile.getSelectedItemPosition();loadSlot();});
        changed(style,this::showReference);showReference();
        space(script,6);
        steps=select(script,"Langkah sintesis","8  ·  Uji cepat","16  ·  Seimbang","32  ·  Lebih lama");
        steps.setSelection(prefs.getInt("steps",1));
        label(script,"Waktu pemrosesan bergantung pada panjang naskah dan kemampuan ponsel.",13,DIM,false);
        space(content,12);
        output=box(content,false,WHITE,16,19);label(output,"Hasil terakhir",18,INK,true);
        metrics=label(output,"",13,DIM,false);space(output,10);
        play=button(output,"Putar audio",TEAL,WHITE,this::listen);
        space(output,8);LinearLayout save=box(output,true,0,0,0);
        flex(button(save,"Simpan WAV",SOFT,TEAL,()->export(30)));space(save,8);
        flex(button(save,"Simpan SRT",SOFT,TEAL,()->export(31)));
        space(output,8);button(output,"Simpan WAV dalam ZIP",SOFT,TEAL,()->export(32));
        space(content,8);info=label(content,"OmniVoice  •  CPU ARM64  •  24 kHz  •  v0.1.2",12,DIM,false);
        info.setGravity(Gravity.CENTER);
        LinearLayout dock=box(root,false,INK,14,0);
        status=label(dock,"",13,WHITE,false);space(dock,6);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(MINT));dock.addView(progress,-1,dp(6));
        space(dock,6);generate=button(dock,"Buat suara",MINT,INK,this::generate);
        abort=button(dock,"Batalkan",DARK,WHITE,this::cancelTask);controls.remove(abort);
        space(dock,6);label(dock,"TeGe Suara ©2026 | totogutomo.com",11,0xffa9bfc2,false).setGravity(Gravity.CENTER);
        latest=new File(getFilesDir(),prefs.getString("last","empty"));
        if(!new File(latest,"audio.wav").isFile() || !new File(latest,"audio.srt").isFile())latest=null;
        metrics.setText(prefs.getString("metrics",""));
        refresh();finishBusy(runtimeError!=null?runtimeError:models.ready()?"Siap membuat narasi secara offline.":"Siapkan model untuk memulai.");
        root.requestFocus();
    }
    void showReference(){reference.setVisibility(style.getSelectedItemPosition()==CLONE?View.VISIBLE:View.GONE);}
    File voice(){return new File(getFilesDir(),"profil-"+slot+".wav");}
    void saveSlot(){prefs.edit().putString("ref"+slot,transcript.getText().toString()).apply();}
    void loadSlot(){
        transcript.setText(prefs.getString("ref"+slot,""));
        refLabel.setText(voice().isFile()?"Rekaman tersimpan di perangkat":"Belum ada rekaman");
    }
    void deleteProfile(){
        new AlertDialog.Builder(this).setTitle("Hapus rekaman dan transkrip profil ini?")
            .setPositiveButton("Hapus",(d,w)->{voice().delete();transcript.setText("");saveSlot();loadSlot();})
            .setNegativeButton("Batal",null).show();
    }
    void refresh(){
        boolean ready=models.ready();
        modelTitle.setText(ready?"OmniVoice   ·   Siap offline":"OmniVoice   ·   Q8_0");
        modelNote.setText(ready?"Dua berkas model sudah tersimpan di ponsel.":"Unduhan satu kali, 1,39 GB. Gunakan Wi-Fi dan biarkan aplikasi terbuka.");
        download.setText(ready?"Kelola model":models.ok(0)||models.ok(1)||models.part(0).exists()||models.part(1).exists()?"Lanjut unduh":"Unduh model");
        generate.setText(ready?"Buat suara":"Siapkan model");
        output.setVisibility(latest==null?View.GONE:View.VISIBLE);
    }
    void about(){
        StringBuilder t=new StringBuilder("TéGé Suara 0.1.2\nToto Gutomo\nGuru SMA Negeri 3 Maliku\ntotogutomo.com\n\nDukung pengembang dg traktir:\nhttps://saweria.co/totogutomo\n\n12 suara bawaan dibuat dengan voice design OmniVoice, bukan tiruan suara orang.\n\nOmniVoice • k2-fsa, Han Zhu dkk.\nBobot CC BY-NC, hanya untuk penggunaan nonkomersial.\nhttps://huggingface.co/k2-fsa/OmniVoice\n\nKonversi GGUF oleh Serveurperso.\nhttps://huggingface.co/Serveurperso/OmniVoice-GGUF\n\nNaskah dan rekaman diproses di perangkat. Internet hanya dipakai saat mengunduh model. SRT mengikuti durasi tiap segmen audio, tanpa penyelarasan per kata.\n");
        for(String f:new String[]{"OmniVoice.txt","GGML.txt"})try(BufferedReader r=new BufferedReader(new InputStreamReader(getAssets().open(f)))){
            t.append("\n").append(f).append("\n");String line;while((line=r.readLine())!=null)t.append(line).append('\n');
        }catch(Exception ignored){}
        new AlertDialog.Builder(this).setTitle("Tentang & lisensi").setMessage(t.toString()).setPositiveButton("Tutup",null)
            .setNeutralButton("Traktir",(d,w)->{
                try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://saweria.co/totogutomo")));}
                catch(ActivityNotFoundException e){message("https://saweria.co/totogutomo");}
            }).show();
    }
    void license(Runnable next){
        new AlertDialog.Builder(this).setTitle("Gunakan model OmniVoice?")
            .setMessage("Model k2-fsa/OmniVoice berlisensi CC BY-NC untuk penggunaan nonkomersial. Gunakan rekaman dengan izin pemilik suara. Dua berkas GGUF berukuran total 1,39 GB akan disimpan di ponsel.")
            .setPositiveButton("Setuju",(d,w)->next.run()).setNegativeButton("Batal",null).show();
    }
    void manage(){
        if(models.ready()){
            new AlertDialog.Builder(this).setTitle("Kelola model")
                .setItems(new String[]{"Periksa SHA-256","Hapus kedua model (1,39 GB)"},(d,w)->{
                    if(w==0)task("Memeriksa model…",()->{
                        for(int i=0;i<2;i++)models.verify(i,models.file(i),this::report);
                        return "Integritas kedua berkas terverifikasi.";});
                    else new AlertDialog.Builder(this).setMessage("Hapus model? Hasil audio dan profil tetap disimpan.")
                        .setPositiveButton("Hapus",(a,b)->{
                            for(int i=0;i<2;i++){models.file(i).delete();models.part(i).delete();}
                            refresh();status.setText("Siapkan model untuk memulai.");})
                        .setNegativeButton("Batal",null).show();
                }).show();
        }else license(()->task("Menyiapkan unduhan…",()->{models.download(this::report);return "Model siap. Sintesis kini bisa dilakukan offline.";}));
    }
    void chooseModel(){
        license(()->new AlertDialog.Builder(this).setTitle("Pilih berkas yang akan diimpor")
            .setItems(Models.NAMES,(d,i)->pick(10+i)).show());
    }
    void pick(int request){
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),request);
    }
    void export(int req){
        if(latest==null){message("Hasil belum tersedia");return;}
        saveCopy(new File(latest,req==31?"audio.srt":"audio.wav"),req==32);
    }
    void saveCopy(File source,boolean asZip){
        task("Menyalin dan memeriksa isi…",()->{
            File tmp=new File(getCacheDir(),"export.zip");
            try{
                if(asZip)Exports.zip(source,tmp);
                String ext=asZip?"zip":source.getName().endsWith(".wav")?"wav":"srt";
                return publish(asZip?tmp:source,"TeGe",ext);
            }finally{if(asZip)tmp.delete();}
        });
    }
    String publish(File source,String prefix,String ext)throws Exception{
        Exports.Saved saved=Exports.save(getContentResolver(),source,prefix,ext);
        String summary=Exports.DIR+saved.name+"\n"+saved.size+" byte • Isi terverifikasi";
        runOnUiThread(()->{
            if(isDestroyed()||isFinishing())return;
            new AlertDialog.Builder(this).setTitle("Berkas tersimpan").setMessage(summary)
                .setPositiveButton("Bagikan",(d,w)->{
                    Intent send=new Intent(Intent.ACTION_SEND)
                        .setType(ext.equals("wav")?"audio/wav":ext.equals("zip")?"application/zip":"application/x-subrip")
                        .putExtra(Intent.EXTRA_STREAM,saved.uri);
                    send.setClipData(ClipData.newRawUri(saved.name,saved.uri));
                    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    try{startActivity(Intent.createChooser(send,"Bagikan berkas"));}
                    catch(ActivityNotFoundException e){message("Buka berkas dari Download/TeGe-Suara.");}
                }).setNegativeButton("Tutup",null).show();
        });
        return summary;
    }
    void inbox(){
        File[] items=Inbox.files(this);
        if(items.length==0){
            message("Belum ada WAV. Pilih TeGe Terima dari menu Simpan WAV di aplikasi lama.");return;
        }
        String[] titles=new String[items.length];
        for(int i=0;i<items.length;i++){
            File f=items[i];
            titles[i]=android.text.format.DateFormat.format("dd MMM  HH:mm:ss",f.lastModified())+"  •  "+f.length()+" byte";
        }
        new AlertDialog.Builder(this).setTitle("Kiriman WAV").setItems(titles,(d,i)->{
            File src=items[i];
            new AlertDialog.Builder(this).setTitle(titles[i])
                .setItems(new String[]{"Simpan WAV","Simpan ZIP","Hapus kiriman"},(a,j)->{
                    if(j<2){saveCopy(src,j==1);return;}
                    new AlertDialog.Builder(this).setMessage("Hapus salinan ini dari kotak masuk?")
                        .setPositiveButton("Hapus",(dlg,x)->message(src.delete()?"Salinan dihapus.":"Gagal menghapus."))
                        .setNegativeButton("Batal",null).show();
                }).show();
        }).show();
    }
    // Use the same save path as generated audio, without loading either model.
    void testSave(){
        task("Menguji penyimpanan WAV…",()->{
            File sample=new File(getCacheDir(),"uji.wav");
            short[] tone=new short[Sound.RATE];
            for(int i=0;i<tone.length;i++)tone[i]=(short)(3000*Math.sin(2*Math.PI*440*i/Sound.RATE));
            try{
                try(FileOutputStream out=new FileOutputStream(sample)){
                    out.write(Sound.header(tone.length));out.write(Sound.bytes(tone));
                }
                return publish(sample,"Uji-TeGe","wav");
            }finally{sample.delete();}
        });
    }
    static void transfer(InputStream in,OutputStream out,int max)throws IOException{
        byte[] b=new byte[65536];int n;
        while((n=in.read(b))!=-1){max-=n;if(max<0)throw new IOException("Berkas terlalu besar");out.write(b,0,n);}
    }
    @Override protected void onActivityResult(int req,int res,Intent data){
        super.onActivityResult(req,res,data);
        if(res!=RESULT_OK||data==null||data.getData()==null||busy)return;
        Uri uri=data.getData();
        if(req==20){
            File dest=voice();int index=slot;
            task("Memeriksa WAV…",()->{
                File temp=new File(getCacheDir(),"ref.tmp");
                try {
                    try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(temp)){
                        transfer(in,out,10*1024*1024);
                    }
                    try(InputStream in=new FileInputStream(temp)){Sound.readWav(in);}
                    Files.move(temp.toPath(),dest.toPath(),StandardCopyOption.REPLACE_EXISTING);
                    prefs.edit().remove("ref"+index).apply();
                    runOnUiThread(this::loadSlot);
                }finally{temp.delete();}
                return "Rekaman siap. Masukkan transkripnya.";
            });
        }else if(req==10||req==11){
            int i=req-10;
            task("Mengimpor model…",()->{
                File tmp=new File(models.dir,"import.tmp");
                try(InputStream in=getContentResolver().openInputStream(uri)){
                    models.copy(i,in,tmp,0,this::report);models.part(i).delete();
                }finally{tmp.delete();}
                return models.ready()?"Model siap digunakan.":"Impor satu berkas lainnya atau lanjut unduh.";
            });
        }
    }
    interface Work { String run() throws Exception; }
    void task(String text,Work work){
        if(busy)return;
        busy=true;cancel=false;stopPlayer();
        for(View v:controls){v.setEnabled(false);v.setAlpha(.65f);}
        status.setText(text);progress.setVisibility(View.VISIBLE);progress.setIndeterminate(true);
        generate.setVisibility(View.GONE);abort.setVisibility(View.VISIBLE);abort.setEnabled(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        worker.execute(()->{
            String result;
            try{result=work.run();}
            catch(Exception|LinkageError|OutOfMemoryError e){
                result=cancel?"Proses dibatalkan.":e instanceof OutOfMemoryError?"RAM tidak cukup. Tutup aplikasi lain.":"Gagal. "+e.getMessage();
            }
            String message=result;
            runOnUiThread(()->{if(!isDestroyed())finishBusy(message);});
        });
    }
    void finishBusy(String message){
        busy=false;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        for(View v:controls){v.setEnabled(true);v.setAlpha(1);}
        status.setText(message);progress.setVisibility(View.GONE);abort.setVisibility(View.GONE);
        generate.setVisibility(View.VISIBLE);refresh();
    }
    void cancelTask(){
        cancel=true;if(nativeActive)Engine.stop(true);
        abort.setEnabled(false);status.setText("Menunggu proses berhenti…");
    }
    void check() throws IOException{if(cancel)throw new IOException("Dibatalkan");}
    void report(String text,int percent)throws IOException{
        check();
        runOnUiThread(()->{if(!cancel&&!isDestroyed()){
            status.setText(text);progress.setIndeterminate(percent<0);
            if(percent>=0)progress.setProgress(percent);
        }});
    }
    static byte[] utf(String s){return s.getBytes(StandardCharsets.UTF_8);}
    void generate(){
        if(runtimeError!=null){message(runtimeError);return;}
        if(!models.ready()){manage();return;}
        String script=input.getText().toString().trim();
        String trans=transcript.getText().toString().trim();
        int choice=style.getSelectedItemPosition(),num=8<<steps.getSelectedItemPosition();
        String language=LANG[lang.getSelectedItemPosition()];
        if(script.isEmpty()){input.setError("Isi naskah dahulu");return;}
        File ref=choice==CLONE?voice():null;
        String builtin=choice<CLONE?VOICE[choice]:null;
        if(ref!=null&&(!ref.exists()||trans.isEmpty())){message("Pilih WAV dan isi transkripnya dahulu.");return;}
        List<String> parts=Sound.split(script);
        if(parts.size()>150){message("Batasi hingga 150 segmen per proses.");return;}
        persist();
        task("Memuat OmniVoice ke memori…",()->synth(parts,language,builtin,num,ref,trans));
    }
    String synth(List<String> parts,String language,String builtin,int num,File ref,String trans)throws Exception{
        long begin=SystemClock.elapsedRealtime();
        float[] samples=null;
        if(ref!=null){
            try(InputStream in=new FileInputStream(ref)){samples=Sound.readWav(in);}
        }else if(builtin!=null){
            try(InputStream in=getAssets().open("suara/"+builtin+"/kunci_suara.wav")){samples=Sound.readWav(in);}
            ByteArrayOutputStream key=new ByteArrayOutputStream();
            try(InputStream in=getAssets().open("suara/"+builtin+"/kunci_suara.txt")){transfer(in,key,65536);}
            trans=new String(key.toByteArray(),StandardCharsets.UTF_8).trim();
        }
        Engine.stop(false);nativeActive=true;
        long ctx=0;
        File dir=new File(getFilesDir(),"TeGe-"+System.currentTimeMillis());
        File wav=new File(dir,"audio.wav"),srt=new File(dir,"audio.srt");
        boolean complete=false;
        int frames=0;
        try{
            check();
            ctx=Engine.open(utf(models.file(0).getPath()),utf(models.file(1).getPath()));
            if(!dir.mkdir())throw new IOException("Tidak bisa membuat folder hasil");
            try(RandomAccessFile out=new RandomAccessFile(wav,"rw");
                Writer sub=new OutputStreamWriter(new FileOutputStream(srt),StandardCharsets.UTF_8)){
                out.write(Sound.header(0));
                for(int i=0;i<parts.size();i++){
                    String text=parts.get(i);
                    report("Segmen "+(i+1)+" / "+parts.size()+"   ·   "+num+" langkah   ·   CPU",i*100/parts.size());
                    short[] pcm=Engine.speak(ctx,utf(text),utf(language),utf(""),num,42,samples,utf(trans));
                    check();
                    if(frames>0){out.write(new byte[9600]);frames+=4800;}
                    int start=frames;
                    frames+=pcm.length;
                    out.write(Sound.bytes(pcm));
                    sub.write((i+1)+"\n"+Sound.stamp(start)+" --> "+Sound.stamp(frames)+"\n"+text+"\n\n");
                }
                out.seek(0);out.write(Sound.header(frames));
            }
            check();complete=true;
        }finally{
            nativeActive=false;Engine.close(ctx);
            if(!complete){wav.delete();srt.delete();dir.delete();}
        }
        double elapsed=(SystemClock.elapsedRealtime()-begin)/1000.0,sec=frames/24000.0;
        String stats=String.format(Locale.ROOT,"Audio %.1f dtk  •  Proses %.1f dtk  •  RTF %.2f\n%d segmen  •  %d langkah  •  WAV mono",sec,elapsed,elapsed/sec,parts.size(),num);
        prefs.edit().putString("last",dir.getName()).putString("metrics",stats).commit();
        runOnUiThread(()->{
            File old=latest;latest=dir;metrics.setText(stats);
            if(old!=null&&!old.equals(dir)){
                new File(old,"audio.wav").delete();new File(old,"audio.srt").delete();old.delete();
            }
            refresh();bottom();
        });
        return "Selesai. Simpan hasil sebelum membuat narasi berikutnya.";
    }
    void listen(){
        if(player!=null){stopPlayer();return;}
        try{
            player=new MediaPlayer();player.setDataSource(new File(latest,"audio.wav").getPath());
            player.setOnCompletionListener(mp->stopPlayer());
            player.setOnErrorListener((mp,what,extra)->{stopPlayer();message("Audio gagal diputar");return true;});
            player.prepare();player.start();play.setText("Hentikan audio");
        }catch(Exception e){stopPlayer();message("Audio gagal diputar");}
    }
    void stopPlayer(){if(player!=null){player.release();player=null;play.setText("Putar audio");}}
    void persist(){
        saveSlot();
        prefs.edit().putString("text",input.getText().toString()).putInt("voice",style.getSelectedItemPosition())
            .putInt("lang",lang.getSelectedItemPosition()).putInt("steps",steps.getSelectedItemPosition()).putInt("slot",slot).apply();
    }
    @Override protected void onPause(){persist();super.onPause();}
    @Override protected void onStop(){stopPlayer();super.onStop();}
    @Override public void onBackPressed(){
        if(busy){new AlertDialog.Builder(this).setMessage("Batalkan proses yang berjalan?")
            .setPositiveButton("Batalkan proses",(d,w)->cancelTask()).setNegativeButton("Lanjutkan",null).show();}
        else super.onBackPressed();
    }
    @Override protected void onDestroy(){if(busy)cancelTask();worker.shutdown();super.onDestroy();}
}
