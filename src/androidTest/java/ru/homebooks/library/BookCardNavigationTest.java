package ru.homebooks.library;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.activity.ComponentActivity;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.util.Collections;
import java.util.UUID;
import static org.junit.Assert.*;

public class BookCardNavigationTest {
    private final Instrumentation instrumentation=InstrumentationRegistry.getInstrumentation();
    private LibraryApp app(){
        LibraryApp app=(LibraryApp)instrumentation.getTargetContext().getApplicationContext();
        assertEquals("ru.homebooks.library.testbed",app.getPackageName());return app;
    }
    private void settle(LibraryApp app)throws Exception{
        for(int i=0;i<3;i++){app.io.submit(()->{}).get();instrumentation.waitForIdleSync();}
    }
    private static View text(View root,String value){
        if(root instanceof TextView&&value.contentEquals(((TextView)root).getText()))return root;
        if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++){
            View found=text(((ViewGroup)root).getChildAt(i),value);if(found!=null)return found;
        }return null;
    }
    private static View row(Activity activity,String label){
        View value=text(activity.getWindow().getDecorView(),label);assertNotNull(label,value);
        return (View)value.getParent().getParent();
    }
    @Test public void collectionOpensItsBooksAndBackReturnsToCard()throws Exception{
        LibraryApp app=app();String book=Book.newLocalId(),name="Коллекция "+UUID.randomUUID();
        long collection=app.io.submit(()->{app.store.save(new Book(book,"Книга для перехода","",1));long id=app.store.createCollection(name);app.store.setBookCollections(book,Collections.singletonList(id));return id;}).get();
        Instrumentation.ActivityMonitor monitor=instrumentation.addMonitor(MainActivity.class.getName(),null,false);Activity opened=null;
        try(ActivityScenario<AddBookActivity> scenario=ActivityScenario.launch(new Intent(app,AddBookActivity.class).putExtra("isbn",book))){
            settle(app);scenario.recreate();settle(app);
            scenario.onActivity(activity->assertTrue(row(activity,name).performClick()));
            opened=instrumentation.waitForMonitorWithTimeout(monitor,5000);assertNotNull(opened);settle(app);
            assertEquals(collection,opened.getIntent().getLongExtra("collectionId",-1));
            Activity target=opened;instrumentation.runOnMainSync(()->{
                assertNotNull(text(target.getWindow().getDecorView(),name));
                assertNotNull(text(target.getWindow().getDecorView(),"Книга для перехода"));
                ((ComponentActivity)target).getOnBackPressedDispatcher().onBackPressed();assertTrue(target.isFinishing());
            });settle(app);scenario.onActivity(activity->{assertFalse(activity.isFinishing());assertNotNull(text(activity.getWindow().getDecorView(),"О книге"));});
        }finally{instrumentation.removeMonitor(monitor);Activity target=opened;if(target!=null)instrumentation.runOnMainSync(target::finish);app.io.submit(()->{app.store.deleteCollection(collection);app.store.delete(Collections.singleton(book));}).get();}
    }
    @Test public void seriesAndJournalOpenTheirOwnDetail()throws Exception{
        for(int kind:new int[]{BookSeries.BOOKS,BookSeries.PERIODICAL}){
            LibraryApp app=app();String book=Book.newLocalId(),name="Серия "+UUID.randomUUID();
            long series=app.io.submit(()->{app.store.save(new Book(book,"Участник серии","",1));long id=app.store.createBookSeries(name,kind,null);app.store.setBookSeries(book,id,"1","2","");return id;}).get();
            Instrumentation.ActivityMonitor monitor=instrumentation.addMonitor(SeriesDetailActivity.class.getName(),null,false);Activity opened=null;
            try(ActivityScenario<AddBookActivity> scenario=ActivityScenario.launch(new Intent(app,AddBookActivity.class).putExtra("isbn",book))){
                settle(app);scenario.onActivity(activity->assertTrue(row(activity,name).performClick()));
                opened=instrumentation.waitForMonitorWithTimeout(monitor,5000);assertNotNull(opened);settle(app);
                assertEquals(series,opened.getIntent().getLongExtra("seriesId",-1));Activity target=opened;
                instrumentation.runOnMainSync(()->{assertNotNull(text(target.getWindow().getDecorView(),name));((ComponentActivity)target).getOnBackPressedDispatcher().onBackPressed();});
                settle(app);scenario.onActivity(activity->assertNotNull(text(activity.getWindow().getDecorView(),"О книге")));
            }finally{instrumentation.removeMonitor(monitor);Activity target=opened;if(target!=null)instrumentation.runOnMainSync(target::finish);app.io.submit(()->{app.store.deleteBookSeries(series);app.store.delete(Collections.singleton(book));}).get();}
        }
    }
    @Test public void unassignedPropertiesHaveNoNavigation()throws Exception{
        LibraryApp app=app();String book=Book.newLocalId();app.io.submit(()->app.store.save(new Book(book,"Без групп","",1))).get();
        try(ActivityScenario<AddBookActivity> scenario=ActivityScenario.launch(new Intent(app,AddBookActivity.class).putExtra("isbn",book))){
            settle(app);scenario.onActivity(activity->{assertFalse(row(activity,"Без коллекции").isClickable());assertFalse(row(activity,"Вне серии").isClickable());});
        }finally{app.io.submit(()->app.store.delete(Collections.singleton(book))).get();}
    }
}
