package ru.homebooks.library;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.util.AtomicFile;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.*;
import java.io.*;
import java.util.*;
import static org.junit.Assert.*;

public class CoverJournalRecoveryTest {
    private Context context;
    private LibraryStore store;
    private String database;
    private Book original;
    private CoverJournal journal;
    private final byte[] previous = {1, 2, 3}, replacement = {4, 5, 6};

    @Before public void before() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertEquals("ru.homebooks.library.testbed", context.getPackageName());
        database = "journal-test-" + UUID.randomUUID() + ".db";
        store = new LibraryStore(context, database);
        original = new Book("", "Original", "Author", 42);
        journal = new CoverJournal(new File(context.getFilesDir(), "cover-journal/" + database));
    }
    @After public void after() {
        store.delete(Collections.singleton(original.id));
        store.close(); context.deleteDatabase(database);
    }

    @Test public void reopenRestoresAnUncommittedReplacement() throws Exception {
        store.save(original); store.saveCover(original.id, previous);
        CoverJournal.Entry entry = journal.prepare(original.id, new AtomicFile(store.cover(original.id)));
        replaceCover();
        SQLiteDatabase db = store.getWritableDatabase();
        db.beginTransaction();
        try { store.saveEdited(edited()); entry.commit(db); }
        finally { db.endTransaction(); }
        reopen();
        assertEquals("Original", store.find(original.id).title);
        assertArrayEquals(previous, readCover());
        assertFalse(entry.directory.exists());
    }

    @Test public void reopenKeepsTheCoverWhenMetadataWasCommitted() throws Exception {
        store.save(original); store.saveCover(original.id, previous);
        CoverJournal.Entry entry = journal.prepare(original.id, new AtomicFile(store.cover(original.id)));
        replaceCover();
        SQLiteDatabase db = store.getWritableDatabase();
        db.beginTransaction();
        try { store.saveEdited(edited()); entry.commit(db); db.setTransactionSuccessful(); }
        finally { db.endTransaction(); }
        reopen();
        assertEquals("Edited", store.find(original.id).title);
        assertArrayEquals(replacement, readCover());
        assertFalse(entry.directory.exists());
        assertTrue(android.database.DatabaseUtils.queryNumEntries(store.getReadableDatabase(), "cover_commits") == 0);
    }

    @Test public void uncommittedNewBookLeavesNoOrphanCover() throws Exception {
        store.getWritableDatabase();
        CoverJournal.Entry entry = journal.prepare(original.id, new AtomicFile(store.cover(original.id)));
        replaceCover(); reopen();
        assertNull(store.find(original.id));
        assertFalse(store.cover(original.id).exists());
        assertFalse(entry.directory.exists());
    }

    @Test public void recoveryFinishesBeforeTheNextCoverWrite() throws Exception {
        store.save(original); store.saveCover(original.id, previous);
        CoverJournal.Entry entry = journal.prepare(original.id, new AtomicFile(store.cover(original.id)));
        replaceCover();
        byte[] latest = {7, 8, 9};
        store.saveCover(original.id, latest); reopen();
        assertArrayEquals(latest, readCover());
        assertFalse(entry.directory.exists());
    }

    private Book edited() { return new Book(original.id, "Edited", "Author", 42); }
    private void reopen() { store.close(); store = new LibraryStore(context, database); store.getWritableDatabase(); }
    private void replaceCover() throws IOException {
        File file = store.cover(original.id); file.getParentFile().mkdirs();
        try (OutputStream out = new FileOutputStream(file)) { out.write(replacement); }
    }
    private byte[] readCover() throws IOException {
        try (InputStream in = new FileInputStream(store.cover(original.id)); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            LibraryExport.copy(in, out); return out.toByteArray();
        }
    }
}
