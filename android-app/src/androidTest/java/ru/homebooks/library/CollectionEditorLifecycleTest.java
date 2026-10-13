package ru.homebooks.library;

import android.content.Intent;
import android.os.Build;
import android.view.*;
import android.view.inspector.WindowInspector;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.*;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.Assert.*;

public class CollectionEditorLifecycleTest {
    private static LibraryApp app(){LibraryApp app=(LibraryApp)InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();assertEquals("ru.homebooks.library.testbed",app.getPackageName());return app;}
    private static View text(View root,String value){if(root instanceof TextView&&value.contentEquals(((TextView)root).getText()))return root;if(root instanceof ViewGroup){ViewGroup group=(ViewGroup)root;for(int i=0;i<group.getChildCount();i++){View found=text(group.getChildAt(i),value);if(found!=null)return found;}}return null;}
    private static Object field(Object target,String name){try{Field field=target.getClass().getDeclaredField(name);field.setAccessible(true);return field.get(target);}catch(ReflectiveOperationException e){throw new AssertionError(e);}}
    private static View dialog(){List<View> windows=WindowInspector.getGlobalWindowViews();return windows.get(windows.size()-1);}
    private static void settle(LibraryApp app)throws Exception{app.io.submit(()->{}).get(5,TimeUnit.SECONDS);InstrumentationRegistry.getInstrumentation().waitForIdleSync();app.io.submit(()->{}).get(5,TimeUnit.SECONDS);InstrumentationRegistry.getInstrumentation().waitForIdleSync();}
    @SuppressWarnings("unchecked") private static List<String> order(CollectionEditorActivity activity){return (List<String>)field(activity,"order");}

    @Test public void queuedNameAndOrderSaveSurvivesRotationAndUsesCapturedDraft()throws Exception{
        LibraryApp app=app();String a=Book.newLocalId(),b=Book.newLocalId(),savedName="Сохранённый черновик "+UUID.randomUUID();
        long collection=app.io.submit(()->{app.store.save(new Book(a,"Первая книга","",1));app.store.save(new Book(b,"Вторая книга","",2));long id=app.store.createCollection("До сохранения "+UUID.randomUUID());app.store.setCollectionBooks(id,Arrays.asList(a,b));app.store.setCollectionBookOrder(id,Arrays.asList(a,b));return id;}).get();
        CountDownLatch blocked=new CountDownLatch(1),release=new CountDownLatch(1);
        try(ActivityScenario<CollectionEditorActivity> scenario=ActivityScenario.launch(new Intent(app,CollectionEditorActivity.class).putExtra("collectionId",collection))){
            settle(app);app.io.execute(()->{blocked.countDown();try{release.await(5,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}});assertTrue(blocked.await(2,TimeUnit.SECONDS));
            scenario.onActivity(activity->{EditText name=(EditText)field(activity,"name");name.setText(savedName);Collections.reverse(order(activity));((BaseAdapter)field(activity,"adapter")).notifyDataSetChanged();((Button)field(activity,"save")).performClick();assertTrue(((EditorOperation)field(activity,"operation")).busy());assertFalse(name.isEnabled());assertFalse(((Button)field(activity,"remove")).isEnabled());name.setText("Позднее изменение");Collections.reverse(order(activity));});
            scenario.recreate();release.countDown();settle(app);
            assertEquals(savedName,app.io.submit(()->app.store.collection(collection).name).get());assertEquals(Arrays.asList(b,a),app.io.submit(()->app.store.orderedCollectionBookIds(collection)).get());
        }finally{release.countDown();app.io.submit(()->{app.store.deleteCollection(collection);app.store.delete(Arrays.asList(a,b));}).get();}
    }
    @Test public void duplicateNameFailureKeepsBothDraftsAndStoredCollectionUnchanged()throws Exception{
        LibraryApp app=app();String a=Book.newLocalId(),b=Book.newLocalId(),originalName="Оригинал "+UUID.randomUUID(),occupiedName="Другое имя "+UUID.randomUUID();
        long[] ids=app.io.submit(()->{app.store.save(new Book(a,"Первая книга","",1));app.store.save(new Book(b,"Вторая книга","",2));long id=app.store.createCollection(originalName),other=app.store.createCollection(occupiedName);app.store.setCollectionBooks(id,Arrays.asList(a,b));app.store.setCollectionBookOrder(id,Arrays.asList(a,b));return new long[]{id,other};}).get();
        try(ActivityScenario<CollectionEditorActivity> scenario=ActivityScenario.launch(new Intent(app,CollectionEditorActivity.class).putExtra("collectionId",ids[0]))){settle(app);
            scenario.onActivity(activity->{((EditText)field(activity,"name")).setText(occupiedName);Collections.reverse(order(activity));((BaseAdapter)field(activity,"adapter")).notifyDataSetChanged();((Button)field(activity,"save")).performClick();});settle(app);
            scenario.onActivity(activity->{assertEquals(occupiedName,((EditText)field(activity,"name")).getText().toString());assertEquals(Arrays.asList(b,a),order(activity));assertTrue(((Button)field(activity,"save")).isEnabled());assertNotNull(((EditText)field(activity,"name")).getError());});
            assertEquals(originalName,app.io.submit(()->app.store.collection(ids[0]).name).get());assertEquals(Arrays.asList(a,b),app.io.submit(()->app.store.orderedCollectionBookIds(ids[0])).get());
        }finally{app.io.submit(()->{app.store.deleteCollection(ids[0]);app.store.deleteCollection(ids[1]);app.store.delete(Arrays.asList(a,b));}).get();}
    }
    @Test public void deletingCollectionKeepsItsBooksAndDoesNotSaveNameDraft()throws Exception{
        Assume.assumeTrue(Build.VERSION.SDK_INT>=29);LibraryApp app=app();String book=Book.newLocalId();long collection=app.io.submit(()->{app.store.save(new Book(book,"Книга остаётся","",1));long id=app.store.createCollection("Удаление "+UUID.randomUUID());app.store.setCollectionBooks(id,Collections.singletonList(book));return id;}).get();
        try(ActivityScenario<CollectionEditorActivity> scenario=ActivityScenario.launch(new Intent(app,CollectionEditorActivity.class).putExtra("collectionId",collection))){settle(app);
            scenario.onActivity(activity->{((EditText)field(activity,"name")).setText("Несохранённое имя");((Button)field(activity,"remove")).performClick();});settle(app);
            scenario.onActivity(activity->{assertNotNull(text(dialog(),"Удалить коллекцию?"));text(dialog(),"Удалить").performClick();});settle(app);
            assertNull(app.io.submit(()->app.store.collection(collection)).get());assertNotNull(app.io.submit(()->app.store.find(book)).get());
        }finally{app.io.submit(()->{app.store.deleteCollection(collection);app.store.delete(Collections.singletonList(book));}).get();}
    }
}
