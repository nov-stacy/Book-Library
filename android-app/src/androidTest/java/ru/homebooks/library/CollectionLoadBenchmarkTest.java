package ru.homebooks.library;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteStatement;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Measures collection snapshot work in isolated QA databases, including cover file checks. */
public class CollectionLoadBenchmarkTest {
    @Test public void measureFullAndScopedCollectionSnapshots() throws Exception {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertEquals("ru.homebooks.library.testbed",context.getPackageName());JSONArray results=new JSONArray();
        for(int[] size:new int[][]{{1000,40},{10000,200}}){
            String database="collection-benchmark-"+UUID.randomUUID()+".db";LibraryStore store=new LibraryStore(context,database);
            try {
                long selected=populate(store,size[0],size[1]);int expected=size[0]/size[1];
                long[] full=new long[5],scoped=new long[5];
                for(int run=0;run<full.length;run++){
                    long start=System.nanoTime();List<Book> all=store.all();store.collections();store.bookTypes();store.bookSeries();
                    for(Book book:all){File cover=store.cover(book.id);if(cover.isFile())cover.length();}
                    full[run]=System.nanoTime()-start;
                    start=System.nanoTime();BookCollection group=store.collection(selected);List<Book> books=store.collectionBooks(selected);store.bookTypesForCollection(selected);store.bookSeriesForCollection(selected);store.collectionLabelsForCollection(selected);
                    for(Book book:books){File cover=store.cover(book.id);if(cover.isFile())cover.length();}
                    scoped[run]=System.nanoTime()-start;
                    assertEquals(size[0],all.size());assertEquals(expected,books.size());assertEquals(expected,group.isbns.size());
                    Set<String> actual=new HashSet<>();for(Book book:books)actual.add(book.id);assertEquals(new HashSet<>(group.isbns),actual);
                }
                JSONObject row=new JSONObject();row.put("books",size[0]);row.put("collections",size[1]);row.put("selectedBooks",expected);
                row.put("fullFirstMs",full[0]/1000000d);row.put("scopedFirstMs",scoped[0]/1000000d);
                Arrays.sort(full);Arrays.sort(scoped);row.put("fullMedianMs",full[2]/1000000d);row.put("scopedMedianMs",scoped[2]/1000000d);results.put(row);
            }finally{store.close();context.deleteDatabase(database);}
        }
        JSONObject report=new JSONObject();report.put("environment","QA Android emulator");report.put("measurement","database snapshot queries and cover file checks; excludes rendering and image decoding");report.put("runs",5);report.put("results",results);
        File output=new File(context.getCacheDir(),"collection-load-benchmark.json");try(OutputStream out=new FileOutputStream(output)){out.write(report.toString(2).getBytes(StandardCharsets.UTF_8));}
        System.out.println("COLLECTION_LOAD_BENCHMARK "+report);
    }
    private long populate(LibraryStore store,int count,int groupCount){
        SQLiteDatabase db=store.getWritableDatabase();db.beginTransaction();
        try {
            long[] groups=new long[groupCount];for(int i=0;i<groups.length;i++)groups[i]=store.createCollection("Коллекция "+i);
            List<BookType> types=store.bookTypes();
            try(SQLiteStatement book=db.compileStatement("INSERT INTO books(isbn,title,author,added_at) VALUES(?,?,'',?)");
                SQLiteStatement member=db.compileStatement("INSERT INTO collection_books(collection_id,isbn,sort_order) VALUES(?,?,?)");
                SQLiteStatement type=db.compileStatement("INSERT INTO book_type_books(type_id,isbn) VALUES(?,?)")){
                for(int i=0;i<count;i++){
                    String id=Book.newLocalId();book.bindString(1,id);book.bindString(2,"Книга "+i);book.bindLong(3,i);book.executeInsert();
                    member.bindLong(1,groups[i%groupCount]);member.bindString(2,id);member.bindLong(3,i/groupCount);member.executeInsert();
                    type.bindLong(1,types.get(i%types.size()).id);type.bindString(2,id);type.executeInsert();
                }
            }
            db.setTransactionSuccessful();return groups[0];
        }finally{db.endTransaction();}
    }
}
