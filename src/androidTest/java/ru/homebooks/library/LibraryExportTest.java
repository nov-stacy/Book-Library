package ru.homebooks.library;

import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.Assert.*;

public class LibraryExportTest {
    @Test public void capturedArchiveKeepsMapsFromDatabaseAfterReplacement()throws Exception{
        LibraryApp app=app();ReadingMapCatalog original=app.io.submit(()->app.store.readingMaps()).get();
        try(LibraryExport snapshot=LibraryExport.capture(app,true)){
            app.io.submit(()->app.store.replaceReadingMaps(ReadingMapCatalog.empty())).get();
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();snapshot.write(bytes,true);
            try(LibraryBackup.Archive archive=LibraryBackup.read(new ByteArrayInputStream(bytes.toByteArray()),app.getCacheDir())){ReadingMapStoreTest.assertCatalog(original,archive.readingMaps);}
        }finally{app.io.submit(()->app.store.replaceReadingMaps(original)).get();}
    }
    private LibraryApp app() {
        LibraryApp app = (LibraryApp) InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
        assertEquals("ru.homebooks.library.testbed", app.getPackageName()); return app;
    }

    @Test public void capturedArchiveKeepsOriginalMetadataAndCoverAfterAnEdit() throws Exception {
        LibraryApp app = app();
        Book original = new Book("", "Original", "Author", 42);
        byte[] previous = {1, 2, 3}, next = {4, 5, 6};
        app.io.submit(() -> {
            app.store.save(original);
            app.store.saveCover(original.id, previous);
            return null;
        }).get();
        try (LibraryExport snapshot = LibraryExport.capture(app, true)) {
            app.io.submit(() -> {
                app.store.saveEdited(new Book(original.id, "Edited", "Author", 42));
                app.store.saveCover(original.id, next);
                return null;
            }).get();
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(); snapshot.write(bytes, true);
            try (LibraryBackup.Archive archive = LibraryBackup.read(new ByteArrayInputStream(bytes.toByteArray()), app.getCacheDir())) {
                Book saved = null;
                for (Book book : archive.books) if (book.id.equals(original.id)) saved = book;
                assertNotNull(saved); assertEquals("Original", saved.title);
                try (InputStream in = new FileInputStream(archive.cover(original.id)); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                    LibraryExport.copy(in, out); assertArrayEquals(previous, out.toByteArray());
                }
            }
            assertEquals("Edited", app.io.submit(() -> app.store.find(original.id)).get().title);
        } finally { app.io.submit(() -> app.store.delete(Collections.singleton(original.id))).get(); }
    }

    @Test public void slowArchiveOutputDoesNotBlockDatabaseReadsOrWrites() throws Exception {
        LibraryApp app = app();
        CountDownLatch writing = new CountDownLatch(1), release = new CountDownLatch(1);
        Book original = new Book("", "Original", "", 42);
        app.io.submit(() -> app.store.save(original)).get();
        Future<?> export = app.files.submit(() -> {
            try (LibraryExport snapshot = LibraryExport.capture(app, true)) {
                snapshot.write(new OutputStream() {
                    @Override public void write(int value) throws IOException {
                        writing.countDown();
                        try { if (!release.await(5, TimeUnit.SECONDS)) throw new IOException("Test timeout"); }
                        catch (InterruptedException error) { Thread.currentThread().interrupt(); throw new IOException(error); }
                    }
                }, true);
            } catch (IOException error) { throw new RuntimeException(error); }
        });
        try {
            assertTrue(writing.await(5, TimeUnit.SECONDS));
            assertEquals("Original", app.io.submit(() -> app.store.find(original.id)).get(1, TimeUnit.SECONDS).title);
            app.io.submit(() -> app.store.saveEdited(new Book(original.id, "Edited", "", 42))).get(1, TimeUnit.SECONDS);
        } finally {
            release.countDown(); export.get(5, TimeUnit.SECONDS);
            app.io.submit(() -> app.store.delete(Collections.singleton(original.id))).get();
        }
    }
}
