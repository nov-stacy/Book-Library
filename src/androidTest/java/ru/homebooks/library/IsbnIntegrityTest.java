package ru.homebooks.library;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.*;
import java.io.File;
import java.util.*;
import static org.junit.Assert.*;

public class IsbnIntegrityTest {
    private Context context;
    private LibraryStore store;
    private String database;
    private final String isbn="9780306406157";
    @Before public void setUp(){
        context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertEquals("ru.homebooks.library.testbed",context.getPackageName());
        database="isbn-integrity-"+UUID.randomUUID()+".db";store=new LibraryStore(context,database);
    }
    @After public void tearDown(){store.close();context.deleteDatabase(database);}
    private Book book(String id,String code){return new Book(id,code,"Книга","Автор",1,ReadingStatus.NONE,BookLocation.HOME,"");}
    @Test public void importConflictRollsBackTheWholeBatch(){
        String owner=Book.newLocalId(),fresh=Book.newLocalId(),conflict=Book.newLocalId();
        store.save(book(owner,isbn));
        try{store.importMissing(Arrays.asList(book(fresh,""),book(conflict,isbn)));fail("Conflict must reject import");}catch(IllegalStateException expected){}
        assertEquals(1,store.all().size());assertNull(store.find(fresh));assertNull(store.find(conflict));assertEquals(owner,store.findByIsbn(isbn).id);
    }
    @Test public void restoreCannotEnrichWithAnOccupiedIsbn()throws Exception{
        String owner=Book.newLocalId(),target=Book.newLocalId();store.save(book(owner,isbn));store.save(book(target,""));
        File folder=new File(context.getCacheDir(),"isbn-restore-"+UUID.randomUUID());assertTrue(folder.mkdirs());
        try(LibraryBackup.Archive archive=new LibraryBackup.Archive(Collections.singletonList(book(target,isbn)),folder)){
            try{store.restoreMissing(archive);fail("Conflict must reject restore");}catch(IllegalStateException expected){}
        }
        assertEquals("",store.find(target).isbn);assertEquals(owner,store.findByIsbn(isbn).id);
    }
    @Test public void migrationPreservesLegacyDuplicatesButBlocksNewAssignments(){
        String first=Book.newLocalId(),second=Book.newLocalId(),third=Book.newLocalId();
        SQLiteDatabase db=store.getWritableDatabase();db.execSQL("DROP TRIGGER books_isbn_insert");db.execSQL("DROP TRIGGER books_isbn_update");
        store.save(book(first,isbn));
        db.execSQL("INSERT INTO books(isbn,title,author,added_at,isbn_value) VALUES(?,?,?,?,?)",new Object[]{second,"Вторая","",1,isbn});
        CollectionOrderStoreTest.legacyCollectionTables(db);db.setVersion(10);store.close();store=new LibraryStore(context,database);
        assertEquals(2,store.all().size());assertEquals(isbn,store.find(second).isbn);
        store.saveEdited(book(second,isbn)); // Unrelated edits must still work on legacy conflicts.
        store.save(book(third,""));
        try{store.getWritableDatabase().execSQL("UPDATE books SET isbn_value=? WHERE isbn=?",new Object[]{isbn,third});fail("Raw writes must also reject conflicts");}catch(android.database.sqlite.SQLiteConstraintException expected){}
        assertEquals("",store.find(third).isbn);
        store.saveEdited(book(second,"9780804429573"));assertEquals(second,store.findByIsbn("9780804429573").id);
    }
}
