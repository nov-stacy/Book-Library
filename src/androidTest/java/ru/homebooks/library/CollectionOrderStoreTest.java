package ru.homebooks.library;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class CollectionOrderStoreTest {
    static void legacyCollectionTables(SQLiteDatabase db){
        for(String table:new String[]{"collection_books","collection_choices"}){
            db.execSQL("ALTER TABLE "+table+" RENAME TO "+table+"_ordered_fixture");
            db.execSQL("CREATE TABLE "+table+" (collection_id INTEGER NOT NULL REFERENCES collections(id) ON DELETE CASCADE,isbn TEXT NOT NULL REFERENCES books(isbn) ON DELETE CASCADE,PRIMARY KEY(collection_id,isbn))");
            db.execSQL("INSERT INTO "+table+" SELECT collection_id,isbn FROM "+table+"_ordered_fixture");
            db.execSQL("DROP TABLE "+table+"_ordered_fixture");
        }
        db.execSQL("CREATE INDEX collection_books_isbn ON collection_books(isbn)");
        db.execSQL("CREATE UNIQUE INDEX one_collection_per_book ON collection_books(isbn)");
    }
    @Test public void orderSurvivesEditingReopenAndBackupAndNewBooksAppend() throws Exception {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertEquals("ru.homebooks.library.testbed",context.getPackageName());
        String name="collection-order-"+UUID.randomUUID()+".db",restoredName="collection-restored-"+UUID.randomUUID()+".db";
        LibraryStore store=new LibraryStore(context,name),restored=new LibraryStore(context,restoredName);
        String first=Book.newLocalId(),second=Book.newLocalId(),third=Book.newLocalId();
        try {
            store.save(new Book(first,"Первая","",1));store.save(new Book(second,"Вторая","",2));store.save(new Book(third,"Третья","",3));
            long group=store.createCollection("Любимые");store.setCollectionBooks(group,Arrays.asList(first,second));
            store.setCollectionBookOrder(group,Arrays.asList(second,first));
            store.saveWithCollections(new Book(second,"Правка","",2),Collections.singleton(group));
            assertEquals(Arrays.asList(second,first),store.orderedCollectionBookIds(group));
            store.setCollectionBooks(group,Arrays.asList(first,third,second));
            assertEquals(Arrays.asList(second,first,third),store.collection(group).isbns);
            try {store.setCollectionBookOrder(group,Arrays.asList(first,second));fail("Stale membership must fail atomically");}catch(IllegalStateException expected){}
            assertEquals(Arrays.asList(second,first,third),store.orderedCollectionBookIds(group));
            store.close();store=new LibraryStore(context,name);
            assertEquals(Arrays.asList(second,first,third),store.orderedCollectionBookIds(group));
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            LibraryBackup.write(bytes,store.all(),id->new File(context.getCacheDir(),"absent-"+id),store.collections());
            try(LibraryBackup.Archive archive=LibraryBackup.read(new ByteArrayInputStream(bytes.toByteArray()),context.getCacheDir())){
                restored.restoreMissing(archive);
                assertEquals(Arrays.asList(second,first,third),restored.collections().get(0).isbns);
                restored.setCollectionBookOrder(restored.collections().get(0).id,Arrays.asList(third,first,second));
                restored.restoreMissing(archive);
                assertEquals(Arrays.asList(third,first,second),restored.collections().get(0).isbns);
            }
            long other=store.createCollection("Другая");store.setBookCollections(first,Collections.singleton(other));
            assertEquals(Arrays.asList(second,third),store.orderedCollectionBookIds(group));
            assertEquals(Collections.singletonList(first),store.orderedCollectionBookIds(other));
        } finally {store.close();restored.close();context.deleteDatabase(name);context.deleteDatabase(restoredName);}
    }

    @Test public void migrationClearsOnlyPlaceholderAuthorsAndInitializesCollectionOrder() {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();String name="author-order-migration-"+UUID.randomUUID()+".db";
        SQLiteDatabase legacy=context.openOrCreateDatabase(name,0,null);
        legacy.execSQL("CREATE TABLE books (isbn TEXT PRIMARY KEY NOT NULL,title TEXT NOT NULL,author TEXT NOT NULL,added_at INTEGER NOT NULL,reading_status INTEGER NOT NULL DEFAULT 0,location INTEGER NOT NULL DEFAULT 0)");
        legacy.execSQL("CREATE TABLE collections (id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL,name_key TEXT NOT NULL UNIQUE)");
        legacy.execSQL("CREATE TABLE collection_books (collection_id INTEGER NOT NULL REFERENCES collections(id) ON DELETE CASCADE,isbn TEXT NOT NULL REFERENCES books(isbn) ON DELETE CASCADE,PRIMARY KEY(collection_id,isbn))");
        legacy.execSQL("INSERT INTO books VALUES ('9780306406157','Первая','Не определено',1,0,0)");
        legacy.execSQL("INSERT INTO books VALUES ('9780804429573','Вторая','Фрэнк Герберт',2,0,0)");
        legacy.execSQL("INSERT INTO collections VALUES (1,'Любимые','любимые')");
        legacy.execSQL("INSERT INTO collection_books VALUES (1,'9780306406157'),(1,'9780804429573')");legacy.setVersion(4);legacy.close();
        LibraryStore store=new LibraryStore(context,name);
        try {
            assertEquals("",store.find("9780306406157").author);assertEquals("Фрэнк Герберт",store.find("9780804429573").author);
            assertEquals(Arrays.asList("9780804429573","9780306406157"),store.orderedCollectionBookIds(1));
            store.save(new Book(Book.newLocalId(),"Новая"," Не определено ",3));assertEquals("",store.all().get(0).author);
        }finally{store.close();context.deleteDatabase(name);}
    }
}
