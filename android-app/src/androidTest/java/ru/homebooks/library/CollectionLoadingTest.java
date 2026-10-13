package ru.homebooks.library;

import android.content.Context;
import android.content.Intent;
import android.database.sqlite.SQLiteDatabase;
import android.os.SystemClock;
import android.view.View;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

public class CollectionLoadingTest {
    private static Context context(){Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();assertEquals("ru.homebooks.library.testbed",context.getPackageName());return context;}
    private static Object field(Object object,String name){try{Field field=object.getClass().getDeclaredField(name);field.setAccessible(true);return field.get(object);}catch(ReflectiveOperationException error){throw new AssertionError(error);}}
    private static List<String> ids(List<Book> books){List<String> ids=new ArrayList<>();for(Book book:books)ids.add(book.id);return ids;}
    private static void settle(LibraryApp app)throws Exception{app.io.submit(()->{}).get();InstrumentationRegistry.getInstrumentation().waitForIdleSync();app.io.submit(()->{}).get();InstrumentationRegistry.getInstrumentation().waitForIdleSync();}

    @Test public void scopedReadsKeepLegacyChoicesTypesSeriesAndStoredOrder(){
        Context context=context();String name="collection-scoped-"+UUID.randomUUID()+".db";LibraryStore store=new LibraryStore(context,name);
        try{
            Book a=new Book("","A","",1),b=new Book("","B","",2),outside=new Book("","Outside","",3);for(Book book:Arrays.asList(a,b,outside))store.save(book);
            long chosen=store.createCollection("Chosen"),other=store.createCollection("Other"),empty=store.createCollection("Empty");
            store.setCollectionBooks(chosen,Arrays.asList(a.id,b.id));store.setCollectionBookOrder(chosen,Arrays.asList(b.id,a.id));store.setBookCollections(outside.id,Collections.singleton(other));
            long type=store.bookTypes().get(0).id;store.setBookType(a.id,type);store.setBookType(outside.id,type);
            long series=store.createBookSeries("Magazine",BookSeries.PERIODICAL,null);store.setBookSeries(b.id,series,"","12","2026-10");store.setBookSeries(outside.id,series,"","13","");
            SQLiteDatabase db=store.getWritableDatabase();db.execSQL("DELETE FROM collection_books WHERE isbn=?",new Object[]{a.id});
            db.execSQL("INSERT INTO collection_choices(collection_id,isbn,sort_order) VALUES (?,?,?),(?,?,?)",new Object[]{chosen,a.id,1,other,a.id,0});
            assertEquals(Arrays.asList(b.id,a.id),store.collection(chosen).isbns);assertEquals(Arrays.asList(b.id,a.id),store.orderedCollectionBookIds(chosen));
            assertEquals(new HashSet<>(Arrays.asList(a.id,b.id)),new HashSet<>(ids(store.collectionBooks(chosen))));assertEquals(2,store.collectionBooks(chosen).size());
            Map<String,String> labels=store.collectionLabelsForCollection(chosen);assertEquals("Выбрать коллекцию",labels.get(a.id));assertEquals("Chosen",labels.get(b.id));assertFalse(labels.containsKey(outside.id));
            assertEquals(store.bookTypes().size(),store.bookTypesForCollection(chosen).size());int typed=0;for(BookType item:store.bookTypesForCollection(chosen))for(String id:item.bookIds){assertEquals(a.id,id);typed++;}assertEquals(1,typed);
            List<BookSeries> seriesRows=store.bookSeriesForCollection(chosen);assertEquals(1,seriesRows.size());assertEquals(1,seriesRows.get(0).members.size());assertEquals(b.id,seriesRows.get(0).members.get(0).bookId);assertEquals("12",seriesRows.get(0).members.get(0).issueNumber);
            assertTrue(store.collection(empty).isbns.isEmpty());assertTrue(store.collectionBooks(empty).isEmpty());assertTrue(store.bookSeriesForCollection(empty).isEmpty());assertNull(store.collection(-42));
        }finally{store.close();context.deleteDatabase(name);}
    }
    @Test public void targetedReadReturnsOnlyChosenBooksInLargeLibrary(){
        Context context=context();String name="collection-load-"+UUID.randomUUID()+".db";LibraryStore store=new LibraryStore(context,name);
        try{
            SQLiteDatabase db=store.getWritableDatabase();
            for(int[] size:new int[][]{{1000,40},{10000,200}}){int total=size[0],groups=size[1];
            db.execSQL("DELETE FROM collection_books");db.execSQL("DELETE FROM collections");db.execSQL("DELETE FROM books");
            db.beginTransaction();try{
                for(int i=1;i<=groups;i++)db.execSQL("INSERT INTO collections(id,name,name_key) VALUES (?,?,?)",new Object[]{i,"Group "+i,"group "+i});
                for(int i=0;i<total;i++){String id="local-"+new UUID(0,i);db.execSQL("INSERT INTO books(isbn,title,author,added_at) VALUES (?,?,?,?)",new Object[]{id,"Book "+i,"",i});db.execSQL("INSERT INTO collection_books(collection_id,isbn,sort_order) VALUES (?,?,?)",new Object[]{i%groups+1,id,i/groups});}
                db.setTransactionSuccessful();
            }finally{db.endTransaction();}
            long full=0,scoped=0;for(int i=0;i<5;i++){
                long start=SystemClock.elapsedRealtimeNanos();assertEquals(total,store.all().size());assertEquals(groups,store.collections().size());full+=SystemClock.elapsedRealtimeNanos()-start;
                start=SystemClock.elapsedRealtimeNanos();assertEquals(total/groups,store.collection(1).isbns.size());assertEquals(total/groups,store.collectionBooks(1).size());scoped+=SystemClock.elapsedRealtimeNanos()-start;
            }
            android.util.Log.i("CollectionLoadingTest",total+" books / "+groups+" collections; mean full SQL+models="+(full/5/1000000.0)+"ms; scoped="+(scoped/5/1000000.0)+"ms");
            // Wall-clock ratios depend on the device; row count is the deterministic regression check.
            assertEquals(total/groups,store.collectionLabelsForCollection(1).size());
            }
        }finally{store.close();context.deleteDatabase(name);}
    }
    @Test public void collectionRefreshDoesNotReplaceFullLibraryCaches()throws Exception{
        LibraryApp app=(LibraryApp)context().getApplicationContext();Book a=new Book("","Scoped "+UUID.randomUUID(),"",1),b=new Book("","Outside "+UUID.randomUUID(),"",2);
        long group=app.io.submit(()->{app.store.save(a);app.store.save(b);long id=app.store.createCollection("Cache "+UUID.randomUUID());app.store.setBookCollections(a.id,Collections.singleton(id));app.uiCache.books(app.store.all());app.uiCache.collections(app.store.collections());app.uiCache.types(app.store.bookTypes());app.uiCache.series(app.store.bookSeries());return id;}).get();
        List<Book> cachedBooks=app.uiCache.books();List<BookCollection> cachedCollections=app.uiCache.collections();List<BookType> cachedTypes=app.uiCache.types();List<BookSeries> cachedSeries=app.uiCache.series();
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(new Intent(app,MainActivity.class).putExtra("collectionId",group))){
            settle(app);AtomicBoolean ready=new AtomicBoolean();long until=SystemClock.uptimeMillis()+5000;
            while(!ready.get()&&SystemClock.uptimeMillis()<until){scenario.onActivity(activity->{List<?> items=(List<?>)field(field(activity,"adapter"),"items");ready.set(items.size()==1&&((Book)items.get(0)).id.equals(a.id));});if(!ready.get())Thread.sleep(20);}
            assertTrue("Collection contains only its member",ready.get());assertSame(cachedBooks,app.uiCache.books());assertSame(cachedCollections,app.uiCache.collections());assertSame(cachedTypes,app.uiCache.types());assertSame(cachedSeries,app.uiCache.series());assertTrue(ids(app.uiCache.books()).contains(b.id));
        }finally{app.io.submit(()->{app.store.deleteCollection(group);app.store.delete(Arrays.asList(a.id,b.id));app.uiCache.books(app.store.all());app.uiCache.collections(app.store.collections());}).get();}
    }
    @Test public void collectionListCreatesVisibleRowsAndReusesTheirViews()throws Exception{
        LibraryApp app=(LibraryApp)context().getApplicationContext();String prefix="Visible "+UUID.randomUUID()+" ";List<Book> books=new ArrayList<>();for(int i=0;i<5;i++)books.add(new Book("","Preview "+i,"",i));
        List<Long> groups=app.io.submit(()->{List<Long> ids=new ArrayList<>();for(int i=0;i<80;i++)ids.add(app.store.createCollection(prefix+i));for(int i=0;i<books.size();i++){app.store.save(books.get(i));app.store.setBookCollections(books.get(i).id,Collections.singleton(ids.get(i<4?0:1)));}app.uiCache.collections(app.store.collections());return ids;}).get();
        try(ActivityScenario<CollectionsActivity> scenario=ActivityScenario.launch(new Intent(app,CollectionsActivity.class))){
            settle(app);scenario.onActivity(activity->{((EditText)field(activity,"search")).setText(prefix);ListView list=(ListView)field(activity,"list");assertEquals(80,list.getAdapter().getCount());int a=-1,b=-1;for(int i=0;i<list.getAdapter().getCount();i++){long id=((BookCollection)list.getAdapter().getItem(i)).id;if(id==groups.get(0))a=i;if(id==groups.get(1))b=i;}assertTrue(a>=0&&b>=0);View first=list.getAdapter().getView(a,null,list),reused=list.getAdapter().getView(b,first,list);assertSame(first,reused);ImageView[] previews=(ImageView[])field(reused.getTag(),"covers");assertTrue(previews[0].getTag().toString().startsWith(books.get(4).id+":"));for(int i=1;i<4;i++){assertEquals(View.GONE,previews[i].getVisibility());assertNull(previews[i].getTag());}});
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();scenario.onActivity(activity->{ListView list=(ListView)field(activity,"list");assertTrue(list.getChildCount()>0);assertTrue("Offscreen collection cards must not all be inflated",list.getChildCount()<80);});
        }finally{app.io.submit(()->{for(long id:groups)app.store.deleteCollection(id);app.store.delete(ids(books));app.uiCache.collections(app.store.collections());}).get();}
    }
    @Test public void queuedRefreshesKeepTheLatestBookChange()throws Exception{
        LibraryApp app=(LibraryApp)context().getApplicationContext();Book book=new Book("","Before "+UUID.randomUUID(),"",1);
        long group=app.io.submit(()->{app.store.save(book);long id=app.store.createCollection("Latest "+UUID.randomUUID());app.store.setBookCollections(book.id,Collections.singleton(id));app.uiCache.books(app.store.all());app.uiCache.collections(app.store.collections());return id;}).get();
        java.util.concurrent.CountDownLatch entered=new java.util.concurrent.CountDownLatch(1),release=new java.util.concurrent.CountDownLatch(1);
        app.io.execute(()->{entered.countDown();try{release.await();}catch(InterruptedException e){Thread.currentThread().interrupt();}});assertTrue(entered.await(5,java.util.concurrent.TimeUnit.SECONDS));
        String latest="After "+UUID.randomUUID();app.io.execute(()->app.store.saveEdited(new Book(book.id,latest,"",1)));
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(new Intent(app,MainActivity.class).putExtra("collectionId",group))){
            scenario.onActivity(activity->{try{Method refresh=MainActivity.class.getDeclaredMethod("refresh");refresh.setAccessible(true);for(int i=0;i<12;i++)refresh.invoke(activity);assertEquals(Boolean.TRUE,field(activity,"refreshScheduled"));}catch(ReflectiveOperationException e){throw new AssertionError(e);}});
            release.countDown();settle(app);AtomicBoolean ready=new AtomicBoolean();long until=SystemClock.uptimeMillis()+5000;
            while(!ready.get()&&SystemClock.uptimeMillis()<until){scenario.onActivity(activity->{List<?> items=(List<?>)field(field(activity,"adapter"),"items");ready.set(items.size()==1&&latest.equals(((Book)items.get(0)).title)&&Boolean.FALSE.equals(field(activity,"refreshScheduled")));});if(!ready.get())Thread.sleep(20);}
            assertTrue("Repeated refreshes must publish the final queued change",ready.get());
        }finally{release.countDown();app.io.submit(()->{app.store.deleteCollection(group);app.store.delete(Collections.singletonList(book.id));app.uiCache.books(app.store.all());app.uiCache.collections(app.store.collections());}).get();}
    }

}
