package ru.homebooks.library;

import android.app.Application;
import java.util.concurrent.*;
import android.os.*;

public final class LibraryApp extends Application {
    public final ExecutorService io = Executors.newSingleThreadExecutor();
    public final ExecutorService network = Executors.newFixedThreadPool(2);
    final ExecutorService files = Executors.newSingleThreadExecutor();
    final ExecutorService filtering = Executors.newSingleThreadExecutor();
    final LibraryUiCache uiCache=new LibraryUiCache();
    public LibraryStore store;
    CoverLoader covers;
    @Override public void onCreate() {
        super.onCreate();
        BookLookup.configureCache(getFilesDir());
        store = new LibraryStore(this);
        covers = new CoverLoader(this);
        // Recover file transactions before any worker can publish a cover or a backup.
        io.execute(() -> store.getWritableDatabase());
        covers.start();
        DailyBackup.schedule(this);
        new Handler(Looper.getMainLooper()).postDelayed(
            () -> files.execute(() -> DailyBackup.writeIfDue(this, () -> false)), 1500);
    }
}
