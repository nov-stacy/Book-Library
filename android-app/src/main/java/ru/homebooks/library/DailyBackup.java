package ru.homebooks.library;

import android.app.job.*;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Portable backups in a user-owned SAF directory, outside the app sandbox. */
final class DailyBackup {
    static final int JOB_ID=24001;
    static final long DAY=24L*60*60*1000;
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("daily-backup",Context.MODE_PRIVATE);}
    static boolean enabled(Context c){return !prefs(c).getString("tree","").isEmpty();}
    static String folderName(Context c){String tree=prefs(c).getString("tree","");if(tree.isEmpty())return "";String name=Uri.decode(Uri.parse(tree).getLastPathSegment());if(name==null)return "Папка резервных копий";int colon=name.indexOf(':');if(colon>=0)name=name.substring(colon+1);int slash=name.lastIndexOf('/');if(slash>=0)name=name.substring(slash+1);return name.isEmpty()?"Папка резервных копий":name;}
    static void choose(LibraryApp app,Uri tree){
        app.getContentResolver().takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        prefs(app).edit().putString("tree",tree.toString()).putLong("last",0).putString("error","").apply();
        schedule(app);app.files.execute(()->writeIfDue(app,()->false));
    }
    static void disable(Context c){prefs(c).edit().remove("tree").putString("error","").apply();((JobScheduler)c.getSystemService(Context.JOB_SCHEDULER_SERVICE)).cancel(JOB_ID);}
    static void schedule(Context c){
        if(!enabled(c))return;
        JobScheduler scheduler=(JobScheduler)c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        for(JobInfo job:scheduler.getAllPendingJobs())if(job.getId()==JOB_ID)return;
        int result=scheduler.schedule(new JobInfo.Builder(JOB_ID,new ComponentName(c,DailyBackupService.class)).setPeriodic(60L*60*1000).setPersisted(true).build());
        if(result!=JobScheduler.RESULT_SUCCESS)prefs(c).edit().putString("error","Не удалось включить расписание. Выберите папку повторно.").apply();
    }
    interface Stopped {boolean get();}
    interface Destination {
        Uri create(Uri tree,String name)throws IOException;
        OutputStream open(Uri file)throws IOException;
        void delete(Uri file)throws IOException;
        default List<Uri> previous(Uri tree)throws IOException{return Collections.emptyList();}
    }
    static boolean writeIfDue(LibraryApp app,Stopped stopped){
        return writeIfDue(app,stopped,new Destination(){
            public Uri create(Uri tree,String name)throws IOException{return DocumentsContract.createDocument(app.getContentResolver(),DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree)),"application/zip",name);}
            public OutputStream open(Uri file)throws IOException{return app.getContentResolver().openOutputStream(file,"wt");}
            public void delete(Uri file)throws IOException{BackupRetention.delete(app,file);}
            public List<Uri> previous(Uri tree)throws IOException{
                List<Uri> files=new ArrayList<>();
                Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
                String[] columns={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE};
                try(Cursor cursor=app.getContentResolver().query(children,columns,null,null,null)){
                    if(cursor==null)throw new IOException("Cannot list backups");
                    while(cursor.moveToNext())if(automaticName(cursor.getString(1))&&!DocumentsContract.Document.MIME_TYPE_DIR.equals(cursor.getString(2)))files.add(DocumentsContract.buildDocumentUriUsingTree(tree,cursor.getString(0)));
                }
                return files;
            }
        });
    }
    // File work waits only for a consistent local snapshot, then releases the database queue.
    static boolean writeIfDue(LibraryApp app,Stopped stopped,Destination destination){
        SharedPreferences p=prefs(app);String location=p.getString("tree","");
        if(location.isEmpty()||System.currentTimeMillis()-p.getLong("last",0)<DAY)return true;
        File staged=null;Uri created=null;
        try{
            staged=File.createTempFile("daily-backup-",".zip",app.getCacheDir());
            try(LibraryExport snapshot=LibraryExport.capture(app,true);OutputStream out=new FileOutputStream(staged)){snapshot.write(out,true);}
            if(stopped.get()||!location.equals(p.getString("tree","")))return false;
            Uri tree=Uri.parse(location);
            String name="library-auto-"+new SimpleDateFormat("yyyy-MM-dd-HHmmss",Locale.ROOT).format(new Date())+".zip";
            created=destination.create(tree,name);
            if(created==null)throw new IOException("No document");
            try(InputStream in=new FileInputStream(staged);OutputStream out=destination.open(created)){
                if(out==null)throw new IOException("No output");
                byte[] buffer=new byte[65536];int n;
                while((n=in.read(buffer))!=-1){if(stopped.get())throw new IOException("Stopped");out.write(buffer,0,n);}
            }
            if(stopped.get())throw new IOException("Stopped");
            Uri completed=created;created=null;
            if(location.equals(p.getString("tree",""))){
                p.edit().putLong("last",System.currentTimeMillis()).putString("error","").putString("file",name).apply();
                boolean cleaned=true;
                try{
                    for(Uri old:destination.previous(tree)){
                        if(stopped.get()||!location.equals(p.getString("tree","")))break;
                        if(!completed.equals(old))try{destination.delete(old);}catch(Exception e){cleaned=false;}
                    }
                }catch(Exception e){cleaned=false;}
                if(!cleaned&&location.equals(p.getString("tree","")))p.edit().putString("error",BackupRetention.CLEANUP_ERROR).apply();
            }
            return true;
        }catch(Exception e){if(location.equals(p.getString("tree","")))p.edit().putString("error","Копия не сохранена. Проверьте место и доступ к папке. При необходимости выберите папку заново.").apply();return false;}
        finally{
            if(staged!=null)staged.delete();
            if(created!=null)try{destination.delete(created);}catch(Exception ignored){}
        }
    }
    static boolean automaticName(String name){return name!=null&&name.matches("library-auto-[0-9]{4}-[0-9]{2}-[0-9]{2}-[0-9]{6}( \\([0-9]+\\))?\\.zip");}
    static String status(Context c){
        SharedPreferences p=prefs(c);if(!enabled(c))return "";
        long last=p.getLong("last",0);String error=p.getString("error","");
        String status=last==0?"":"Последняя копия: "+new SimpleDateFormat("dd.MM.yyyy HH:mm",Locale.getDefault()).format(new Date(last));
        return status+(error.isEmpty()?"":(status.isEmpty()?"":"\n")+error);
    }
}
