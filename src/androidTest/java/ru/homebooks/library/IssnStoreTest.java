package ru.homebooks.library;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.io.*;
import java.util.*;
import static org.junit.Assert.*;

public class IssnStoreTest {
    private Context context(){Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();assertEquals("ru.homebooks.library.testbed",c.getPackageName());return c;}
    private Book issue(String id,String issn){return new Book(id,"","Выпуск","Автор",42,ReadingStatus.READ,BookLocation.PARENTS,"2026-12-01",BookKind.MAGAZINE,issn);}

    @Test public void migrationFromFifteenPreservesExistingBookAndStartsWithEmptyIssn(){
        Context context=context();String name="issn-migration-"+UUID.randomUUID()+".db";
        SQLiteDatabase db=context.openOrCreateDatabase(name,0,null);
        db.execSQL("CREATE TABLE books (isbn TEXT PRIMARY KEY NOT NULL,title TEXT NOT NULL,author TEXT NOT NULL,added_at INTEGER NOT NULL,reading_status INTEGER NOT NULL DEFAULT 0,location INTEGER NOT NULL DEFAULT 0,read_on TEXT NOT NULL DEFAULT '',isbn_value TEXT NOT NULL DEFAULT '',publication_kind INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("INSERT INTO books VALUES ('9780306406157','Старая книга','Автор',42,3,2,'2026-01-01','9780306406157',1)");
        CoverJournal.createTable(db);db.setVersion(15);db.close();
        try(LibraryStore store=new LibraryStore(context,name)){
            Book book=store.find("9780306406157");assertEquals("",book.issn);assertEquals("Старая книга",book.title);assertEquals(BookKind.MAGAZINE,book.kind);
            assertEquals(42,book.addedAt);assertEquals("2026-01-01",book.readOn);assertEquals(BookLocation.PARENTS,book.location);
            store.saveEdited(new Book(book.id,book.isbn,book.title,book.author,book.addedAt,book.status,book.location,book.readOn,book.kind,"2434-561X"));
            assertEquals("2434-561X",store.findByIsbn(book.isbn).issn);
        }finally{context.deleteDatabase(name);}
    }
    @Test public void sharedIssnPersistsThroughEditsCsvAndBackupWithoutChangingRelationships()throws Exception{
        Context context=context();String name="issn-store-"+UUID.randomUUID()+".db",a=Book.newLocalId(),b=Book.newLocalId();
        try(LibraryStore store=new LibraryStore(context,name)){
            store.save(issue(a,"2049-3630"));store.save(issue(b,"2049-3630"));
            long group=store.createCollection("Выпуски");store.setBookCollections(a,Collections.singleton(group));
            store.save(new Book(a,"Обновлённое название","",999));store.setStatus(a,ReadingStatus.READING);
            assertEquals("2049-3630",store.find(a).issn);assertEquals("2049-3630",store.collectionBooks(group).get(0).issn);
            assertEquals(Collections.singletonList(a),store.collectionIsbns(group));assertEquals(42,store.find(a).addedAt);
            StringWriter csv=new StringWriter();Csv.write(csv,store.all());ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            LibraryBackup.write(bytes,store.all(),store::cover,store.collections());
            store.delete(Arrays.asList(a,b));assertEquals(2,store.importMissing(Csv.read(new StringReader(csv.toString()))));assertEquals("2049-3630",store.find(b).issn);
            store.delete(Arrays.asList(a,b));
            try(LibraryBackup.Archive archive=LibraryBackup.read(new ByteArrayInputStream(bytes.toByteArray()),context.getCacheDir())){
                assertEquals(2,store.restoreMissing(archive));assertEquals("2049-3630",store.find(a).issn);assertEquals(Collections.singletonList(a),store.collectionIsbns(group));
            }
            store.saveEdited(issue(a,""));assertEquals("",store.find(a).issn);assertEquals("2049-3630",store.find(b).issn);
        }finally{context.deleteDatabase(name);}
    }
    @Test public void importAndRestoreFillMissingIssnButKeepOwnersExistingValue()throws Exception{
        Context context=context();String name="issn-merge-"+UUID.randomUUID()+".db",id=Book.newLocalId();
        try(LibraryStore store=new LibraryStore(context,name)){
            store.save(issue(id,""));assertEquals(0,store.importMissing(Collections.singletonList(issue(id,"2434-561X"))));assertEquals("2434-561X",store.find(id).issn);
            try(LibraryBackup.Archive archive=new LibraryBackup.Archive(Collections.singletonList(issue(id,"2049-3630")),new File(context.getCacheDir(),"issn-"+UUID.randomUUID()))){
                store.restoreMissing(archive);assertEquals("2434-561X",store.find(id).issn);
                store.saveEdited(issue(id,""));store.restoreMissing(archive);assertEquals("2049-3630",store.find(id).issn);
            }
        }finally{context.deleteDatabase(name);}
    }
}
