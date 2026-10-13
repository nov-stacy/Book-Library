package ru.homebooks.library;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class BackupRetentionTest {
    @Test public void manualRotationKeepsNewestAndRetriesFailedDeletion()throws Exception{
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertEquals("ru.homebooks.library.testbed",context.getPackageName());
        SharedPreferences prefs=context.getSharedPreferences("manual-backup",Context.MODE_PRIVATE);prefs.edit().clear().commit();
        List<File> files=new ArrayList<>();
        try{
            for(int i=0;i<4;i++){File file=File.createTempFile("manual-retention-",".zip",context.getCacheDir());files.add(file);try(FileOutputStream out=new FileOutputStream(file)){out.write(i);}}
            Uri first=Uri.fromFile(files.get(0)),second=Uri.fromFile(files.get(1)),third=Uri.fromFile(files.get(2));
            BackupRetention.Delete delete=uri->{assertEquals("Completed new URI must already be recorded",third.toString(),prefs.getString("current",""));assertTrue(files.get(2).isFile());assertTrue(new File(uri.getPath()).delete());};
            assertEquals("",BackupRetention.manualSaved(context,first,uri->{fail("No previous manual backup");}));
            assertEquals(BackupRetention.CLEANUP_ERROR,BackupRetention.manualSaved(context,second,uri->{throw new IOException("Permission revoked");}));
            assertTrue(files.get(0).exists());assertTrue(files.get(1).exists());
            assertEquals(second.toString(),prefs.getString("current",""));
            assertEquals("",BackupRetention.manualSaved(context,third,delete));
            assertFalse(files.get(0).exists());assertFalse(files.get(1).exists());assertTrue(files.get(2).exists());
            assertTrue("An untracked ZIP is never removed",files.get(3).exists());
            assertTrue(prefs.getStringSet("obsolete",Collections.emptySet()).isEmpty());
            assertEquals("",BackupRetention.manualSaved(context,third,uri->{fail("Never delete the current URI, even if reused");}));
            assertTrue(files.get(2).exists());
        }finally{prefs.edit().clear().commit();for(File file:files)file.delete();}
    }
}
