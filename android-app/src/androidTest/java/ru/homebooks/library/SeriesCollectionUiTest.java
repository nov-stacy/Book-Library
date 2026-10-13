package ru.homebooks.library;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.os.Build;
import android.view.*;
import android.view.inspector.WindowInspector;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.*;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.util.*;
import static org.junit.Assert.*;

public class SeriesCollectionUiTest {
    private static LibraryApp app(){LibraryApp app=(LibraryApp)InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();assertEquals("ru.homebooks.library.testbed",app.getPackageName());return app;}
    private static View text(View root,String value){if(root instanceof TextView&&value.contentEquals(((TextView)root).getText()))return root;if(root instanceof ViewGroup){ViewGroup group=(ViewGroup)root;for(int i=0;i<group.getChildCount();i++){View found=text(group.getChildAt(i),value);if(found!=null)return found;}}return null;}
    private static View description(View root,String value){if(value.contentEquals(root.getContentDescription()==null?"":root.getContentDescription()))return root;if(root instanceof ViewGroup){ViewGroup group=(ViewGroup)root;for(int i=0;i<group.getChildCount();i++){View found=description(group.getChildAt(i),value);if(found!=null)return found;}}return null;}
    private static EditText input(View root){if(root instanceof EditText)return (EditText)root;if(root instanceof ViewGroup){ViewGroup group=(ViewGroup)root;for(int i=0;i<group.getChildCount();i++){EditText found=input(group.getChildAt(i));if(found!=null)return found;}}return null;}
    private static ListView list(View root){if(root instanceof ListView)return (ListView)root;if(root instanceof ViewGroup){ViewGroup group=(ViewGroup)root;for(int i=0;i<group.getChildCount();i++){ListView found=list(group.getChildAt(i));if(found!=null)return found;}}return null;}
    private static View dialog(){List<View> windows=WindowInspector.getGlobalWindowViews();return windows.get(windows.size()-1);}
    private static Object field(Object object,String name){try{Field field=object.getClass().getDeclaredField(name);field.setAccessible(true);return field.get(object);}catch(ReflectiveOperationException error){throw new AssertionError(error);}}
    private static void settle(LibraryApp app)throws Exception{app.io.submit(()->{}).get();InstrumentationRegistry.getInstrumentation().waitForIdleSync();app.io.submit(()->{}).get();InstrumentationRegistry.getInstrumentation().waitForIdleSync();}
    private static List<String> rowTitles(View root,String first,String second){List<String> result=new ArrayList<>();collectTitles(root,first,second,result);return result;}
    private static void collectTitles(View root,String first,String second,List<String> out){if(root instanceof TextView){String value=((TextView)root).getText().toString();if(value.equals(first)||value.equals(second))out.add(value);}if(root instanceof ViewGroup){ViewGroup group=(ViewGroup)root;for(int i=0;i<group.getChildCount();i++)collectTitles(group.getChildAt(i),first,second,out);}}

    @Test public void journalShowsRealCoverAndSortsByNumberWithoutDateOrNumberFilter()throws Exception{
        Assume.assumeTrue(Build.VERSION.SDK_INT>=29);LibraryApp app=app();String two=Book.newLocalId(),ten=Book.newLocalId(),title="Журнал "+UUID.randomUUID();
        long series=app.io.submit(()->{app.store.save(new Book(two,"Выпуск два","",1));app.store.save(new Book(ten,"Выпуск десять","",2));long id=app.store.createBookSeries(title,BookSeries.PERIODICAL,null);app.store.setBookSeries(two,id,"","2","2026-10");app.store.setBookSeries(ten,id,"","10","2001-01");return id;}).get();
        Bitmap cover=Bitmap.createBitmap(12,18,Bitmap.Config.ARGB_8888);cover.eraseColor(Color.RED);try(FileOutputStream out=new FileOutputStream(app.store.cover(two))){cover.compress(Bitmap.CompressFormat.JPEG,100,out);}
        InstrumentationRegistry.getInstrumentation().runOnMainSync(()->app.uiCache.covers.put(LibraryUiCache.coverKey(two,app.store.cover(two))+":"+Ui.dp(app,120),cover));
        try(ActivityScenario<SeriesDetailActivity> scenario=ActivityScenario.launch(new Intent(app,SeriesDetailActivity.class).putExtra("seriesId",series))){
            settle(app);scenario.onActivity(activity->{View root=activity.getWindow().getDecorView();assertEquals(Arrays.asList("Выпуск два","Выпуск десять"),rowTitles(root,"Выпуск два","Выпуск десять"));assertNull(text(root,"2026"));assertNull(text(root,"2001"));assertNull(text(root,"Все номера книг  ▾"));assertNotNull(text(root,"Выпуск № 2"));
                LinearLayout words=(LinearLayout)text(root,"Выпуск два").getParent();ImageView image=(ImageView)((LinearLayout)words.getParent()).getChildAt(0);assertTrue(image.getDrawable() instanceof BitmapDrawable);
                assertNull(text(root,"По номеру ↑  ▾"));assertNull(text(root,"По номеру ↓  ▾"));
            });scenario.recreate();settle(app);
            scenario.onActivity(activity->{View root=activity.getWindow().getDecorView();assertEquals(Arrays.asList("Выпуск два","Выпуск десять"),rowTitles(root,"Выпуск два","Выпуск десять"));assertNull(text(root,"По номеру ↑  ▾"));assertTrue(description(root,"Изменить номер «Выпуск два»").performClick());});settle(app);
            scenario.onActivity(activity->{assertNotNull(input(dialog()));input(dialog()).setText("12");assertTrue(text(dialog(),"Сохранить").performClick());});settle(app);
            BookSeries.Member member=app.io.submit(()->app.store.bookSeriesMembership(two)).get();assertEquals("12",member.issueNumber);assertEquals("2026-10",member.issueDate);
            scenario.onActivity(activity->assertEquals(Arrays.asList("Выпуск десять","Выпуск два"),rowTitles(activity.getWindow().getDecorView(),"Выпуск два","Выпуск десять")));
        }finally{app.io.submit(()->{app.store.deleteBookSeries(series);app.store.delete(Arrays.asList(two,ten));}).get();}
    }
    @Test public void bookSeriesAlwaysShowsAllBooksInAscendingNumberOrder()throws Exception{
        Assume.assumeTrue(Build.VERSION.SDK_INT>=29);LibraryApp app=app();String two=Book.newLocalId(),ten=Book.newLocalId();
        long series=app.io.submit(()->{app.store.save(new Book(ten,"Десятая книга","",1));app.store.save(new Book(two,"Вторая книга","",2));long id=app.store.createBookSeries("Порядок серии "+UUID.randomUUID(),BookSeries.BOOKS,null);app.store.setBookSeries(ten,id,"10","","");app.store.setBookSeries(two,id,"2","","");return id;}).get();
        try(ActivityScenario<SeriesDetailActivity> scenario=ActivityScenario.launch(new Intent(app,SeriesDetailActivity.class).putExtra("seriesId",series))){
            settle(app);scenario.onActivity(activity->{View root=activity.getWindow().getDecorView();assertEquals(Arrays.asList("Вторая книга","Десятая книга"),rowTitles(root,"Вторая книга","Десятая книга"));assertNull(text(root,"Все номера книг  ▾"));assertNull(text(root,"По номеру ↑  ▾"));assertNull(text(root,"По номеру ↓  ▾"));assertNotNull(text(root,"Книга 2"));assertNotNull(text(root,"Книга 10"));
            });scenario.recreate();settle(app);
            scenario.onActivity(activity->{View root=activity.getWindow().getDecorView();assertEquals(Arrays.asList("Вторая книга","Десятая книга"),rowTitles(root,"Вторая книга","Десятая книга"));assertNull(text(root,"По номеру ↓  ▾"));description(root,"Изменить номер «Вторая книга»").performClick();});settle(app);
            scenario.onActivity(activity->{input(dialog()).setText("12");text(dialog(),"Сохранить").performClick();});settle(app);
            scenario.onActivity(activity->{View root=activity.getWindow().getDecorView();assertEquals(Arrays.asList("Десятая книга","Вторая книга"),rowTitles(root,"Вторая книга","Десятая книга"));assertNotNull(text(root,"Книга 12"));});
        }finally{app.io.submit(()->{app.store.deleteBookSeries(series);app.store.delete(Arrays.asList(two,ten));}).get();}
    }
    @Test public void collectionRenameUsesOneFormAndKeepsBooks()throws Exception{
        Assume.assumeTrue(Build.VERSION.SDK_INT>=29);LibraryApp app=app();String book=Book.newLocalId(),title="Коллекция "+UUID.randomUUID(),renamed=title+" новая";
        long collection=app.io.submit(()->{app.store.save(new Book(book,"Книга коллекции","",1));long id=app.store.createCollection(title);app.store.setCollectionBooks(id,Collections.singletonList(book));return id;}).get();
        try(ActivityScenario<CollectionEditorActivity> scenario=ActivityScenario.launch(new Intent(app,CollectionEditorActivity.class).putExtra("collectionId",collection))){settle(app);
            scenario.onActivity(activity->{View root=activity.getWindow().getDecorView();assertEquals(title,input(root).getText().toString());assertNotNull(text(root,"Отмена"));assertNotNull(text(root,"Удалить коллекцию"));assertNotNull(text(root,"Порядок книг"));input(root).setText(renamed);text(root,"Сохранить").performClick();});settle(app);
            assertEquals(renamed,app.io.submit(()->app.store.collection(collection).name).get());assertEquals(Collections.singletonList(book),app.io.submit(()->app.store.orderedCollectionBookIds(collection)).get());
        }finally{app.io.submit(()->{app.store.deleteCollection(collection);app.store.delete(Collections.singletonList(book));}).get();}
    }
    @Test public void collectionNameAndOrderDraftSurviveRotationAndSaveTogether()throws Exception{
        LibraryApp app=app();String a=Book.newLocalId(),b=Book.newLocalId();long collection=app.io.submit(()->{app.store.save(new Book(a,"Первая книга","",1));app.store.save(new Book(b,"Вторая книга","",2));long id=app.store.createCollection("Порядок "+UUID.randomUUID());app.store.setCollectionBooks(id,Arrays.asList(a,b));app.store.setCollectionBookOrder(id,Arrays.asList(a,b));return id;}).get();
        try(ActivityScenario<CollectionEditorActivity> scenario=ActivityScenario.launch(new Intent(app,CollectionEditorActivity.class).putExtra("collectionId",collection))){settle(app);
            scenario.onActivity(activity->{input(activity.getWindow().getDecorView()).setText("Обновлённая коллекция "+collection);description(activity.getWindow().getDecorView(),"Перетащить «Вторая книга»").performClick();});settle(app);
            scenario.onActivity(activity->{View up=description(activity.getWindow().getDecorView(),"Поднять «Вторая книга»");assertNotNull("Selected row exposes its move action",up);up.performClick();assertEquals(Arrays.asList(b,a),field(activity,"order"));});
            assertEquals(Arrays.asList(a,b),app.io.submit(()->app.store.orderedCollectionBookIds(collection)).get());scenario.recreate();settle(app);
            scenario.onActivity(activity->{assertEquals(Arrays.asList(b,a),field(activity,"order"));assertEquals("Обновлённая коллекция "+collection,input(activity.getWindow().getDecorView()).getText().toString());text(activity.getWindow().getDecorView(),"Сохранить").performClick();});settle(app);
            assertEquals("Обновлённая коллекция "+collection,app.io.submit(()->app.store.collection(collection).name).get());assertEquals(Arrays.asList(b,a),app.io.submit(()->app.store.orderedCollectionBookIds(collection)).get());assertNotNull(app.io.submit(()->app.store.find(a)).get());assertNotNull(app.io.submit(()->app.store.find(b)).get());
        }finally{app.io.submit(()->{app.store.deleteCollection(collection);app.store.delete(Arrays.asList(a,b));}).get();}
    }
    @Test public void discardingCollectionChangesLeavesStoredNameAndOrderUntouched()throws Exception{
        Assume.assumeTrue(Build.VERSION.SDK_INT>=29);LibraryApp app=app();String a=Book.newLocalId(),b=Book.newLocalId();long collection=app.io.submit(()->{app.store.save(new Book(a,"Первая книга","",1));app.store.save(new Book(b,"Вторая книга","",2));long id=app.store.createCollection("Отмена порядка "+UUID.randomUUID());app.store.setCollectionBooks(id,Arrays.asList(a,b));app.store.setCollectionBookOrder(id,Arrays.asList(a,b));return id;}).get();
        try(ActivityScenario<CollectionEditorActivity> scenario=ActivityScenario.launch(new Intent(app,CollectionEditorActivity.class).putExtra("collectionId",collection))){settle(app);String original=app.io.submit(()->app.store.collection(collection).name).get();scenario.onActivity(activity->{input(activity.getWindow().getDecorView()).setText("Несохранённая коллекция");description(activity.getWindow().getDecorView(),"Перетащить «Вторая книга»").performClick();});settle(app);scenario.onActivity(activity->{View up=description(activity.getWindow().getDecorView(),"Поднять «Вторая книга»");assertNotNull(up);up.performClick();text(activity.getWindow().getDecorView(),"Отмена").performClick();});settle(app);scenario.onActivity(activity->text(dialog(),"Не сохранять").performClick());settle(app);assertEquals(original,app.io.submit(()->app.store.collection(collection).name).get());assertEquals(Arrays.asList(a,b),app.io.submit(()->app.store.orderedCollectionBookIds(collection)).get());
        }finally{app.io.submit(()->{app.store.deleteCollection(collection);app.store.delete(Arrays.asList(a,b));}).get();}
    }
}
