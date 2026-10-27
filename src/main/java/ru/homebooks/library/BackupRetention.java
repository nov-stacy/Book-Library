package ru.homebooks.library;

import android.content.*;
import android.net.Uri;
import android.provider.DocumentsContract;
import java.io.IOException;
import java.util.*;

/** Called on the file queue only after the new ZIP stream has closed successfully. */
final class BackupRetention {
    static final String CLEANUP_ERROR="Новая копия сохранена, но старую удалить не удалось. Проверьте доступ к папке резервных копий.";
    interface Delete {void run(Uri uri)throws IOException;}
    static void delete(Context context,Uri uri)throws IOException{
        if(!DocumentsContract.deleteDocument(context.getContentResolver(),uri))throw new IOException("Document was not deleted");
    }
    static String manualSaved(Context context,Uri current){
        ContentResolver resolver=context.getContentResolver();
        try{resolver.takePersistableUriPermission(current,Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);}
        catch(SecurityException e){try{resolver.takePersistableUriPermission(current,Intent.FLAG_GRANT_WRITE_URI_PERMISSION);}catch(SecurityException ignored){}}
        return manualSaved(context,current,uri->{
            delete(context,uri);
            for(UriPermission permission:resolver.getPersistedUriPermissions())if(uri.equals(permission.getUri())){
                int flags=(permission.isReadPermission()?Intent.FLAG_GRANT_READ_URI_PERMISSION:0)|(permission.isWritePermission()?Intent.FLAG_GRANT_WRITE_URI_PERMISSION:0);
                try{resolver.releasePersistableUriPermission(uri,flags);}catch(SecurityException ignored){}
            }
        });
    }
    static String manualSaved(Context context,Uri current,Delete delete){
        SharedPreferences prefs=context.getSharedPreferences("manual-backup",Context.MODE_PRIVATE);
        Set<String> old=new HashSet<>(prefs.getStringSet("obsolete",Collections.emptySet()));
        String previous=prefs.getString("current","");
        if(!previous.isEmpty())old.add(previous);
        old.remove(current.toString());
        // Persist the new completed file first; failed deletions remain queued for the next export.
        if(!prefs.edit().putString("current",current.toString()).putStringSet("obsolete",old).commit())return CLEANUP_ERROR;
        for(String uri:new HashSet<>(old))try{delete.run(Uri.parse(uri));old.remove(uri);}catch(Exception ignored){}
        prefs.edit().putStringSet("obsolete",old).commit();
        return old.isEmpty()?"":CLEANUP_ERROR;
    }
}
