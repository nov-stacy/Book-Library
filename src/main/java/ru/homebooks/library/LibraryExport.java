package ru.homebooks.library;

import android.system.ErrnoException;
import android.system.Os;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ExecutionException;

/** Captures consistent files on app.io; ZIP compression and document providers run on app.files. */
final class LibraryExport implements AutoCloseable {
    final List<Book> books;
    private final List<BookCollection> collections;
    private final List<BookType> types;
    private final Map<Integer,Integer> challenges;
    private final List<BookSeries> series;
    private final ReadingMapCatalog readingMaps;
    private final File directory;

    private LibraryExport(LibraryStore store, File cache, boolean full) throws IOException {
        books = store.all();
        collections = full ? store.collections() : Collections.emptyList();
        types = full ? store.bookTypes() : Collections.emptyList();
        challenges = full ? store.readingChallenges() : Collections.emptyMap();
        series = full ? store.bookSeries() : Collections.emptyList();
        readingMaps = full ? store.readingMaps() : ReadingMapCatalog.empty();
        directory = full ? new File(cache, "export-" + UUID.randomUUID()) : null;
        if (directory == null) return;
        if (!directory.mkdirs()) throw new IOException("Cannot stage library export");
        try {
            for (Book book : books) {
                File cover = store.cover(book.id);
                if (cover.isFile()) {
                    File snapshot = new File(directory, book.id + ".jpg");
                    // Covers are atomically replaced, so a hard link keeps the old bytes without copying them.
                    try { Os.link(cover.getAbsolutePath(), snapshot.getAbsolutePath()); }
                    catch (ErrnoException unsupported) {
                        try (InputStream in = new FileInputStream(cover);
                             OutputStream out = new FileOutputStream(snapshot)) { copy(in, out); }
                    }
                }
            }
        } catch (IOException | RuntimeException error) { close(); throw error; }
    }

    static LibraryExport capture(LibraryApp app, boolean full) throws IOException {
        java.util.concurrent.FutureTask<LibraryExport> result = new java.util.concurrent.FutureTask<LibraryExport>(
            () -> new LibraryExport(app.store, app.getCacheDir(), full)) {
            @Override protected void set(LibraryExport snapshot) {
                super.set(snapshot);
                if (isCancelled()) snapshot.close();
            }
        };
        app.io.execute(result);
        try { return await(result); }
        catch (IOException error) {
            if (!result.cancel(false)) {
                try { result.get().close(); }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
                catch (ExecutionException failed) { /* A failed capture already removed its files. */ }
            }
            throw error;
        }
    }

    static <T> T await(java.util.concurrent.Future<T> result) throws IOException {
        try { return result.get(); }
        catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new java.io.InterruptedIOException("Library operation interrupted");
        } catch (ExecutionException error) {
            if (error.getCause() instanceof IOException) throw (IOException) error.getCause();
            throw new IOException("Could not read library", error.getCause());
        }
    }

    void write(OutputStream out, boolean full) throws IOException {
        if (full) LibraryBackup.write(out, books, id -> new File(directory, id + ".jpg"),
            collections, types, challenges, series, readingMaps);
        else Csv.write(new OutputStreamWriter(out, StandardCharsets.UTF_8), books);
    }

    static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[65536]; int count;
        while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
    }

    @Override public void close() { if (directory != null) remove(directory); }
    private static void remove(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) remove(child);
        if (file.exists() && !file.delete()) android.util.Log.w("LibraryExport", "Could not remove " + file);
    }
}
