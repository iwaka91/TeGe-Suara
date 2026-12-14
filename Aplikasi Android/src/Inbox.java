package id.tege.suara;

import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsContract.Root;
import android.provider.DocumentsProvider;
import java.io.*;
import java.util.*;

public final class Inbox extends DocumentsProvider {
    static final String AUTH="id.tege.suara.fix.inbox", ROOT="inbox", TITLE="TeGe Terima";
    static final String[] COLUMNS={Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,
        Document.COLUMN_MIME_TYPE,Document.COLUMN_FLAGS,Document.COLUMN_SIZE,Document.COLUMN_LAST_MODIFIED};
    static File dir(Context c){return c.getDir("transfer",Context.MODE_PRIVATE);}
    static boolean valid(String id){return id!=null && id.matches("Tingang-[0-9]+-[a-f0-9]{8}\\.wav");}
    static File[] files(Context c){
        File[] list=dir(c).listFiles(f->valid(f.getName())&&f.isFile());
        if(list==null)return new File[0];
        Arrays.sort(list,(a,b)->Long.compare(b.lastModified(),a.lastModified()));
        return list;
    }
    @Override public boolean onCreate(){return true;}
    @Override public Cursor queryRoots(String[] projection){
        String[] def={Root.COLUMN_ROOT_ID,Root.COLUMN_DOCUMENT_ID,Root.COLUMN_FLAGS,Root.COLUMN_TITLE,
            Root.COLUMN_MIME_TYPES,Root.COLUMN_AVAILABLE_BYTES,Root.COLUMN_ICON};
        MatrixCursor c=new MatrixCursor(projection==null?def:projection);
        c.newRow().add(Root.COLUMN_ROOT_ID,ROOT).add(Root.COLUMN_DOCUMENT_ID,ROOT)
            .add(Root.COLUMN_TITLE,TITLE).add(Root.COLUMN_FLAGS,Root.FLAG_SUPPORTS_CREATE|Root.FLAG_LOCAL_ONLY)
            .add(Root.COLUMN_MIME_TYPES,"audio/wav\naudio/x-wav").add(Root.COLUMN_AVAILABLE_BYTES,dir(getContext()).getUsableSpace())
            .add(Root.COLUMN_ICON,getContext().getApplicationInfo().icon);
        return c;
    }
    File file(String id)throws FileNotFoundException{
        if(!valid(id))throw new FileNotFoundException();
        File f=new File(dir(getContext()),id);
        if(!f.isFile())throw new FileNotFoundException();
        return f;
    }
    void row(MatrixCursor c,File f){
        boolean isDir=f==null;
        c.newRow().add(Document.COLUMN_DOCUMENT_ID,isDir?ROOT:f.getName())
            .add(Document.COLUMN_DISPLAY_NAME,isDir?TITLE:f.getName())
            .add(Document.COLUMN_MIME_TYPE,isDir?Document.MIME_TYPE_DIR:"audio/wav")
            .add(Document.COLUMN_FLAGS,isDir?Document.FLAG_DIR_SUPPORTS_CREATE:Document.FLAG_SUPPORTS_WRITE|Document.FLAG_SUPPORTS_DELETE)
            .add(Document.COLUMN_SIZE,isDir?null:f.length()).add(Document.COLUMN_LAST_MODIFIED,isDir?null:f.lastModified());
    }
    @Override public Cursor queryDocument(String id,String[] projection)throws FileNotFoundException{
        MatrixCursor c=new MatrixCursor(projection==null?COLUMNS:projection);row(c,ROOT.equals(id)?null:file(id));return c;
    }
    @Override public Cursor queryChildDocuments(String parent,String[] projection,String sort)throws FileNotFoundException{
        if(!ROOT.equals(parent))throw new FileNotFoundException();
        MatrixCursor c=new MatrixCursor(projection==null?COLUMNS:projection);
        for(File f:files(getContext()))row(c,f);
        c.setNotificationUri(getContext().getContentResolver(),DocumentsContract.buildChildDocumentsUri(AUTH,ROOT));
        return c;
    }
    @Override public boolean isChildDocument(String parent,String id){return ROOT.equals(parent)&&valid(id);}
    void refresh(){getContext().getContentResolver().notifyChange(DocumentsContract.buildChildDocumentsUri(AUTH,ROOT),null);}
    @Override public String createDocument(String parent,String mime,String display)throws FileNotFoundException{
        if(!ROOT.equals(parent)||!("audio/wav".equals(mime)||"audio/x-wav".equals(mime)))throw new FileNotFoundException("WAV saja");
        String id="Tingang-"+System.currentTimeMillis()+"-"+UUID.randomUUID().toString().substring(0,8)+".wav";
        try{if(!new File(dir(getContext()),id).createNewFile())throw new IOException();}
        catch(IOException e){throw new FileNotFoundException("Gagal membuat WAV");}
        refresh();return id;
    }
    @Override public ParcelFileDescriptor openDocument(String id,String mode,CancellationSignal signal)throws FileNotFoundException{
        return ParcelFileDescriptor.open(file(id),ParcelFileDescriptor.parseMode(mode));
    }
    @Override public void deleteDocument(String id)throws FileNotFoundException{
        if(!file(id).delete())throw new FileNotFoundException();
        refresh();
    }
}
