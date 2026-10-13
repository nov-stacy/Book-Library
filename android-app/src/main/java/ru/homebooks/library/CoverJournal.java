package ru.homebooks.library;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.AtomicFile;
import java.io.*;
import java.util.UUID;

/** The SQLite commit marker tells startup whether a replaced JPEG must be rolled back. */
final class CoverJournal {
    interface Writer { void write(String id, InputStream in) throws IOException; }
    private final File root;

    CoverJournal(File root) { this.root = root; }

    static void createTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS cover_commits (token TEXT PRIMARY KEY NOT NULL)");
    }

    Entry prepare(String id, AtomicFile current) throws IOException {
        File directory = new File(root, UUID.randomUUID().toString());
        if (!directory.mkdirs()) throw new IOException("Cannot prepare cover recovery");
        Entry entry = new Entry(directory, id, false);
        try {
            try (InputStream in = current.openRead()) {
                entry.hadPrevious = true;
                AtomicFile previous = new AtomicFile(entry.previous());
                FileOutputStream out = previous.startWrite();
                try { copy(in, out); previous.finishWrite(out); }
                catch (IOException | RuntimeException error) { previous.failWrite(out); throw error; }
            } catch (FileNotFoundException missing) {
                if (current.getBaseFile().exists()) throw missing;
            }
            AtomicFile manifest = new AtomicFile(new File(directory, "manifest"));
            FileOutputStream out = manifest.startWrite();
            try {
                DataOutputStream data = new DataOutputStream(out);
                data.writeUTF(id);
                data.writeBoolean(entry.hadPrevious);
                data.flush();
                manifest.finishWrite(out);
            } catch (IOException | RuntimeException error) { manifest.failWrite(out); throw error; }
            return entry;
        } catch (IOException | RuntimeException error) {
            try { remove(directory); } catch (IOException cleanup) { error.addSuppressed(cleanup); }
            throw error;
        }
    }

    void recover(SQLiteDatabase db, Writer writer, File covers) throws IOException {
        File[] directories = root.listFiles();
        if (directories == null) {
            if (root.exists()) throw new IOException("Cannot read cover recovery directory");
        } else for (File directory : directories) {
            AtomicFile manifest = new AtomicFile(new File(directory, "manifest"));
            Entry entry;
            try (DataInputStream in = new DataInputStream(manifest.openRead())) {
                String id = in.readUTF();
                if (!Book.validId(id)) throw new IOException("Invalid cover recovery ID");
                entry = new Entry(directory, id, in.readBoolean());
            } catch (FileNotFoundException incomplete) {
                // Replacement only starts after the manifest is durable.
                remove(directory);
                continue;
            }
            finish(db, entry, writer, covers);
        }
        db.delete("cover_commits", null, null);
    }

    void finish(SQLiteDatabase db, Entry entry, Writer writer, File covers) throws IOException {
        if (!entry.committed(db)) {
            if (entry.hadPrevious) {
                try (InputStream in = new AtomicFile(entry.previous()).openRead()) { writer.write(entry.id, in); }
            } else new AtomicFile(new File(covers, entry.id + ".jpg")).delete();
        }
        remove(entry.directory);
        db.delete("cover_commits", "token=?", new String[]{entry.token()});
    }

    static final class Entry {
        final File directory;
        final String id;
        boolean hadPrevious;
        Entry(File directory, String id, boolean hadPrevious) {
            this.directory = directory; this.id = id; this.hadPrevious = hadPrevious;
        }
        String token() { return directory.getName(); }
        File previous() { return new File(directory, "previous.jpg"); }
        void commit(SQLiteDatabase db) {
            ContentValues values = new ContentValues(); values.put("token", token());
            db.insertOrThrow("cover_commits", null, values);
        }
        boolean committed(SQLiteDatabase db) {
            try (Cursor cursor = db.rawQuery("SELECT 1 FROM cover_commits WHERE token=?", new String[]{token()})) {
                return cursor.moveToFirst();
            }
        }
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[16384]; int count;
        while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
    }
    private static void remove(File file) throws IOException {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) remove(child);
        if (file.exists() && !file.delete()) throw new IOException("Cannot remove cover recovery file");
    }
}
