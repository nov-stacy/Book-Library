package ru.homebooks.library;

import android.app.job.*;
import android.content.Context;
import android.net.Uri;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.io.*;
import java.util.*;
import static org.junit.Assert.*;

public class DailyBackupTest {
    @Test public void dailyArchiveRestoresAndFailedCopyKeepsPrevious()throws Exception{
        LibraryApp app=(LibraryApp)InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
        assertEquals("ru.homebooks.library.testbed",app.getPackageName());
        String id=Book.newLocalId();long group=app.store.createCollection("Daily test "+System.nanoTime());
        List<File> files=new ArrayList<>();
        boolean[] closed={false},failDelete={false};
        DailyBackup.Destination destination=new DailyBackup.Destination(){
            public Uri create(Uri tree,String name)throws IOException{closed[0]=false;File f=File.createTempFile("daily-test-",".zip",app.getCacheDir());files.add(f);return Uri.fromFile(f);}
            public OutputStream open(Uri file)throws IOException{return new FileOutputStream(new File(file.getPath())){public void close()throws IOException{super.close();closed[0]=true;}};}
            public void delete(Uri file)throws IOException{if(failDelete[0])throw new IOException("No delete permission");new File(file.getPath()).delete();}
            public List<Uri> previous(Uri tree){assertTrue("New archive must be closed before rotation",closed[0]);List<Uri> result=new ArrayList<>();for(File file:files)if(file.exists())result.add(Uri.fromFile(file));return result;}
        };
        try{
            app.store.saveWithCollections(new Book(id,"","Проверка копии","Автор",42L,ReadingStatus.READ,BookLocation.HOME,"2026-10-04"),Collections.singletonList(group));
            app.store.saveCover(id,new byte[]{1,2,3});
            DailyBackup.prefs(app).edit().putString("tree","content://test/tree/library").putLong("last",0).commit();
            assertTrue(app.files.submit(()->DailyBackup.writeIfDue(app,()->false,destination)).get());
            long last=DailyBackup.prefs(app).getLong("last",0);assertTrue(last>0);assertEquals(1,files.size());
            try(InputStream in=new FileInputStream(files.get(0));LibraryBackup.Archive archive=LibraryBackup.read(in,app.getCacheDir())){
                Book saved=null;for(Book b:archive.books)if(b.id.equals(id))saved=b;
                assertNotNull(saved);assertEquals("2026-10-04",saved.readOn);assertEquals(ReadingStatus.READ,saved.status);assertTrue(archive.cover(id).exists());
                assertTrue(archive.collections.stream().anyMatch(c->c.isbns.contains(id)));
            }
            assertTrue(app.files.submit(()->DailyBackup.writeIfDue(app,()->false,destination)).get());assertEquals(1,files.size());
            DailyBackup.schedule(app);DailyBackup.schedule(app);
            JobScheduler scheduler=(JobScheduler)app.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            int count=0;for(JobInfo job:scheduler.getAllPendingJobs())if(job.getId()==DailyBackup.JOB_ID){count++;assertTrue(job.isPersisted());assertTrue(job.isPeriodic());}assertEquals(1,count);
            DailyBackup.prefs(app).edit().putLong("last",last-DailyBackup.DAY).commit();
            DailyBackup.Destination failing=new DailyBackup.Destination(){
                public Uri create(Uri tree,String name)throws IOException{return destination.create(tree,name);}
                public OutputStream open(Uri file)throws IOException{throw new IOException("Disk full");}
                public void delete(Uri file)throws IOException{destination.delete(file);}
            };
            assertFalse(app.files.submit(()->DailyBackup.writeIfDue(app,()->false,failing)).get());
            assertTrue(files.get(0).exists());assertFalse(files.get(1).exists());assertEquals(last-DailyBackup.DAY,DailyBackup.prefs(app).getLong("last",0));assertFalse(DailyBackup.prefs(app).getString("error","").isEmpty());
            assertFalse(app.files.submit(()->DailyBackup.writeIfDue(app,()->true,destination)).get());assertEquals(2,files.size());
            assertTrue(app.files.submit(()->DailyBackup.writeIfDue(app,()->false,destination)).get());
            assertFalse(files.get(0).exists());assertTrue(files.get(2).exists());assertEquals("",DailyBackup.prefs(app).getString("error",""));
            DailyBackup.prefs(app).edit().putLong("last",0).commit();failDelete[0]=true;
            assertTrue(app.files.submit(()->DailyBackup.writeIfDue(app,()->false,destination)).get());
            assertTrue(files.get(2).exists());assertTrue(files.get(3).exists());assertTrue(DailyBackup.prefs(app).getLong("last",0)>0);
            assertEquals(BackupRetention.CLEANUP_ERROR,DailyBackup.prefs(app).getString("error",""));
            DailyBackup.prefs(app).edit().putLong("last",0).commit();failDelete[0]=false;
            assertTrue(app.files.submit(()->DailyBackup.writeIfDue(app,()->false,destination)).get());
            assertFalse(files.get(2).exists());assertFalse(files.get(3).exists());assertTrue(files.get(4).exists());
            DailyBackup.disable(app);assertFalse(DailyBackup.enabled(app));
            for(JobInfo job:scheduler.getAllPendingJobs())assertNotEquals(DailyBackup.JOB_ID,job.getId());
        }finally{DailyBackup.disable(app);DailyBackup.prefs(app).edit().clear().commit();app.store.delete(Collections.singleton(id));app.store.deleteCollection(group);for(File file:files)file.delete();}
    }
    @Test public void rotationRecognizesOnlyAutomaticLibraryArchives(){
        assertTrue(DailyBackup.automaticName("library-auto-2026-10-12-201003.zip"));
        assertTrue(DailyBackup.automaticName("library-auto-2026-10-12-201003 (1).zip"));
        assertFalse(DailyBackup.automaticName("library-2026-10-12-201003.zip"));
        assertFalse(DailyBackup.automaticName("drawings_backup_2026-10-13_14-03.zip"));
        assertFalse(DailyBackup.automaticName("library-auto-other.zip"));
        assertFalse(DailyBackup.automaticName(null));
    }
}
