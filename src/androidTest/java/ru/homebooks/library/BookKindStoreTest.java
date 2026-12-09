package ru.homebooks.library;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class BookKindStoreTest {
    private Context context(){Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();assertEquals("ru.homebooks.library.testbed",context.getPackageName());return context;}

    @Test public void versionThirteenMigrationPreservesMetadataAndDefaultsToBook(){
        Context context=context();String name="kind-migration-"+UUID.randomUUID()+".db";
        SQLiteDatabase db=context.openOrCreateDatabase(name,0,null);
        db.execSQL("CREATE TABLE books (isbn TEXT PRIMARY KEY NOT NULL,title TEXT NOT NULL,author TEXT NOT NULL,added_at INTEGER NOT NULL,reading_status INTEGER NOT NULL DEFAULT 0,location INTEGER NOT NULL DEFAULT 0,read_on TEXT NOT NULL DEFAULT '',isbn_value TEXT NOT NULL DEFAULT '')");
        db.execSQL("INSERT INTO books VALUES ('9780306406157','Книга','Автор',42,3,2,'2026-01-01','9780306406157')");
        CoverJournal.createTable(db);db.setVersion(13);db.close();
        try(LibraryStore store=new LibraryStore(context,name)){
            Book saved=store.find("9780306406157");assertEquals(BookKind.BOOK,saved.kind);assertEquals("Книга",saved.title);
            assertEquals("2026-01-01",saved.readOn);assertEquals(BookLocation.PARENTS,saved.location);assertEquals(42,saved.addedAt);
            assertEquals(Integer.valueOf(1),store.bookKindCounts().get(BookKind.BOOK));assertEquals(Integer.valueOf(0),store.bookKindCounts().get(BookKind.ZINE));
        }finally{context.deleteDatabase(name);}
    }
    @Test public void kindPersistsIndependentlyOfSubjectCollectionAndSeries(){
        Context context=context();String name="kind-store-"+UUID.randomUUID()+".db",id=Book.newLocalId();
        long subject,collection,series;
        try{
            try(LibraryStore store=new LibraryStore(context,name)){
                Book book=new Book(id,"","Зин","Автор",42,ReadingStatus.NONE,BookLocation.HOME,"",BookKind.ZINE);
                store.save(book);subject=store.bookTypes().get(0).id;collection=store.createCollection("Любимое");series=store.createBookSeries("Выпуски",BookSeries.PERIODICAL,null);
                store.setBookType(id,subject);store.setBookCollections(id,Collections.singleton(collection));store.setBookSeries(id,series,"","1","2026-10");
                store.saveEdited(new Book(id,"","Зин","Автор",42,ReadingStatus.NONE,BookLocation.HOME,"",BookKind.SKETCHBOOK));
                store.setStatus(id,ReadingStatus.READ);store.save(new Book(id,"Новое название","",42));
            }
            try(LibraryStore store=new LibraryStore(context,name)){
                assertEquals(BookKind.SKETCHBOOK,store.find(id).kind);assertEquals(ReadingStatus.READ,store.find(id).status);
                assertEquals(subject,store.bookTypeIdForBook(id).longValue());assertEquals(Collections.singletonList(id),store.collectionIsbns(collection));
                assertEquals(series,store.bookSeriesIdForBook(id).longValue());assertEquals("1",store.bookSeriesMembership(id).issueNumber);
                assertEquals(BookKind.SKETCHBOOK,store.collectionBooks(collection).get(0).kind);
                assertEquals(BookKind.SKETCHBOOK,store.all().get(0).kind);
                assertEquals(Integer.valueOf(0),store.bookKindCounts().get(BookKind.ZINE));assertEquals(Integer.valueOf(1),store.bookKindCounts().get(BookKind.SKETCHBOOK));
            }
        }finally{context.deleteDatabase(name);}
    }
}
