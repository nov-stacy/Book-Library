package ru.homebooks.library;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.*;
import androidx.test.platform.app.InstrumentationRegistry;
import org.json.*;
import org.junit.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.Assert.*;

public class ReadingMapStoreTest {
    private Context context(){Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();assertEquals("ru.homebooks.library.testbed",c.getPackageName());return c;}
    private ReadingMapCatalog seed()throws Exception{
        try(InputStream in=context().getAssets().open(ReadingMapCatalog.SEED_ASSET)){return new ReadingMapCatalog(new String(in.readAllBytes(),StandardCharsets.UTF_8));}
    }
    static void assertCatalog(ReadingMapCatalog expected,ReadingMapCatalog actual){
        assertEquals(expected.books.keySet(),actual.books.keySet());
        for(String id:expected.books.keySet()){assertEquals(expected.books.get(id).title,actual.books.get(id).title);assertEquals(expected.books.get(id).author,actual.books.get(id).author);}
        assertEquals(expected.routes.size(),actual.routes.size());
        for(int i=0;i<expected.routes.size();i++){
            ReadingMapCatalog.Route a=expected.routes.get(i),b=actual.routes.get(i);
            assertEquals(a.id,b.id);assertEquals(a.title,b.title);assertEquals(a.family,b.family);assertEquals(a.nodes.size(),b.nodes.size());assertEquals(a.edges.size(),b.edges.size());
            for(int j=0;j<a.nodes.size();j++){ReadingMapCatalog.Node x=a.nodes.get(j),y=b.nodes.get(j);assertEquals(x.id,y.id);assertEquals(x.selection,y.selection);assertEquals(x.books,y.books);}
            for(int j=0;j<a.edges.size();j++){ReadingMapCatalog.Edge x=a.edges.get(j),y=b.edges.get(j);assertEquals(x.from,y.from);assertEquals(x.to,y.to);assertEquals(x.kind,y.kind);}
        }
    }
    private static void healthy(SQLiteDatabase db){try(Cursor c=db.rawQuery("PRAGMA foreign_key_check",null)){assertEquals(0,c.getCount());}}
    @Test public void progressCountsEachReadBookOnceAndIgnoresReadingAndMissingBooks()throws Exception{
        Context c=context();String name="maps-progress-"+UUID.randomUUID()+".db",first=Book.newLocalId(),second=Book.newLocalId();
        JSONObject books=new JSONObject().put(first,new JSONObject().put("title","Первая")).put(second,new JSONObject().put("title","Вторая"));
        JSONArray nodes=new JSONArray().put(new JSONObject().put("id","a").put("books",new JSONArray().put(first))).put(new JSONObject().put("id","b").put("books",new JSONArray().put(first).put(second)));
        JSONObject route=new JSONObject().put("id","progress").put("title","Прогресс").put("family","IT").put("nodes",nodes).put("edges",new JSONArray().put(new JSONObject().put("from","a").put("to","b").put("kind","next")));
        ReadingMapCatalog catalog=new ReadingMapCatalog(new JSONObject().put("version",1).put("books",books).put("maps",new JSONArray().put(route)));
        try(LibraryStore store=new LibraryStore(c,name)){
            store.replaceReadingMaps(catalog);assertTrue(store.readingMapReadCounts().isEmpty());
            store.save(new Book(first,"Первая","",1,ReadingStatus.READ));store.save(new Book(second,"Вторая","",2,ReadingStatus.READING));
            assertEquals(Integer.valueOf(1),store.readingMapReadCounts().get("progress"));assertEquals(2,store.readingMaps().find("progress").bookIds().size());
            store.setStatus(second,ReadingStatus.READ);assertEquals(Integer.valueOf(2),store.readingMapReadCounts().get("progress"));
            store.delete(Collections.singleton(first));assertEquals(Integer.valueOf(1),store.readingMapReadCounts().get("progress"));
        }finally{c.deleteDatabase(name);}
    }

    @Test public void freshDatabaseContainsExactSeedWithoutCreatingLibraryBooks()throws Exception{
        Context c=context();String name="maps-fresh-"+UUID.randomUUID()+".db";
        try(LibraryStore store=new LibraryStore(c,name)){
            assertCatalog(seed(),store.readingMaps());assertTrue(store.all().isEmpty());healthy(store.getReadableDatabase());
        }finally{c.deleteDatabase(name);}
    }

    @Test public void versionFourteenMigrationPreservesBooksAndRelationships()throws Exception{
        Context c=context();String name="maps-upgrade-"+UUID.randomUUID()+".db",id=Book.newLocalId();long collection;
        try{
            try(LibraryStore store=new LibraryStore(c,name)){
                store.save(new Book(id,"","Учебник","Автор",42,ReadingStatus.READ,BookLocation.PARENTS,"2026-11-01",BookKind.SKETCHBOOK));
                collection=store.createCollection("Сохранить");store.setBookCollections(id,Collections.singleton(collection));store.setReadingChallenge(2026,40);
                SQLiteDatabase db=store.getWritableDatabase();
                for(String table:new String[]{"reading_map_edges","reading_map_node_books","reading_map_nodes","reading_maps","reading_map_books"})db.execSQL("DROP TABLE "+table);
                db.setVersion(14);
            }
            try(LibraryStore store=new LibraryStore(c,name)){
                assertCatalog(seed(),store.readingMaps());assertEquals(15,store.getReadableDatabase().getVersion());
                Book book=store.find(id);assertEquals("Учебник",book.title);assertEquals(ReadingStatus.READ,book.status);assertEquals(BookKind.SKETCHBOOK,book.kind);assertEquals(BookLocation.PARENTS,book.location);assertEquals("2026-11-01",book.readOn);assertEquals(42,book.addedAt);
                assertEquals(Collections.singletonList(id),store.collectionIsbns(collection));assertEquals(Integer.valueOf(40),store.readingChallenge(2026));healthy(store.getReadableDatabase());
            }
        }finally{c.deleteDatabase(name);}
    }

    @Test public void changedCatalogAndEmptyCatalogSurviveReopenAndDeletedBooks()throws Exception{
        Context c=context();String name="maps-persist-"+UUID.randomUUID()+".db";
        JSONObject json=seed().toJson();JSONArray maps=json.getJSONArray("maps");
        JSONObject route=maps.getJSONObject(1);route.put("title","Из базы");json.put("maps",new JSONArray().put(route).put(maps.getJSONObject(0)));
        ReadingMapCatalog changed=new ReadingMapCatalog(json);String id=changed.routes.get(0).nodes.get(0).books.get(0);
        try{
            try(LibraryStore store=new LibraryStore(c,name)){
                store.replaceReadingMaps(changed);store.save(new Book(id,"","В библиотеке","",1,ReadingStatus.NONE,BookLocation.HOME,""));store.delete(Collections.singleton(id));
                assertCatalog(changed,store.readingMaps());healthy(store.getReadableDatabase());
            }
            try(LibraryStore store=new LibraryStore(c,name)){assertCatalog(changed,store.readingMaps());store.replaceReadingMaps(ReadingMapCatalog.empty());}
            try(LibraryStore store=new LibraryStore(c,name)){assertCatalog(ReadingMapCatalog.empty(),store.readingMaps());healthy(store.getReadableDatabase());}
        }finally{c.deleteDatabase(name);}
    }

    @Test public void failedReplacementRollsBackAllGraphTables()throws Exception{
        Context c=context();String name="maps-rollback-"+UUID.randomUUID()+".db";
        try(LibraryStore store=new LibraryStore(c,name)){
            ReadingMapCatalog before=store.readingMaps();JSONObject changed=before.toJson();changed.getJSONArray("maps").getJSONObject(0).put("title","Не сохранять");
            store.getWritableDatabase().execSQL("CREATE TRIGGER fail_map_insert BEFORE INSERT ON reading_map_edges BEGIN SELECT RAISE(ABORT,'test failure'); END");
            try{store.replaceReadingMaps(new ReadingMapCatalog(changed));fail("Partial write accepted");}catch(SQLiteException expected){}
            assertCatalog(before,store.readingMaps());healthy(store.getReadableDatabase());
        }finally{c.deleteDatabase(name);}
    }

    @Test public void backupRestoresMissingRoutesWithoutOverwritingExistingOnes()throws Exception{
        Context c=context();String name="maps-restore-"+UUID.randomUUID()+".db";ReadingMapCatalog source=seed();
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        LibraryBackup.write(bytes,Collections.emptyList(),id->new File(c.getCacheDir(),"absent"),Collections.emptyList(),Collections.emptyList(),Collections.emptyMap(),Collections.emptyList(),source);
        try(LibraryStore store=new LibraryStore(c,name);LibraryBackup.Archive archive=LibraryBackup.read(new ByteArrayInputStream(bytes.toByteArray()),c.getCacheDir())){
            store.replaceReadingMaps(ReadingMapCatalog.empty());store.restoreMissing(archive);assertCatalog(source,store.readingMaps());
            JSONObject json=source.toJson();json.getJSONArray("maps").getJSONObject(0).put("title","Моя правка");json.put("maps",new JSONArray().put(json.getJSONArray("maps").getJSONObject(0)));
            store.replaceReadingMaps(new ReadingMapCatalog(json));store.restoreMissing(archive);store.restoreMissing(archive);
            ReadingMapCatalog result=store.readingMaps();assertEquals(source.routes.size(),result.routes.size());assertEquals("Моя правка",result.routes.get(0).title);
            assertEquals(source.routes.get(1).title,result.routes.get(1).title);healthy(store.getReadableDatabase());
        }finally{c.deleteDatabase(name);}
    }
}
