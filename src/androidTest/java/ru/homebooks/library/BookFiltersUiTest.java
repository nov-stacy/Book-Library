package ru.homebooks.library;

import android.content.Intent;
import android.graphics.*;
import android.view.View;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.io.*;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

public class BookFiltersUiTest {
    private static LibraryApp app() {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT>=29);
        LibraryApp app=(LibraryApp)InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
        assertEquals("ru.homebooks.library.testbed",app.getPackageName());return app;
    }
    private static Object field(Object target,String name) {
        try{Field field=target.getClass().getDeclaredField(name);field.setAccessible(true);return field.get(target);}
        catch(ReflectiveOperationException error){throw new AssertionError(error);}
    }
    @SuppressWarnings("unchecked") private static Set<String> visible(MainActivity activity) {
        List<Book> books=(List<Book>)field(field(activity,"adapter"),"items");Set<String> ids=new HashSet<>();
        for(Book book:books)ids.add(book.id);return ids;
    }
    private static void awaitVisible(ActivityScenario<MainActivity> scenario,String... ids)throws Exception {
        Set<String> expected=new HashSet<>(Arrays.asList(ids));AtomicBoolean ready=new AtomicBoolean();
        long until=System.currentTimeMillis()+5000;
        while(System.currentTimeMillis()<until){scenario.onActivity(a->ready.set(visible(a).equals(expected)));if(ready.get())return;Thread.sleep(20);}
        scenario.onActivity(a->assertEquals(expected,visible(a)));
    }
    private static void apply(LibraryApp app)throws Exception {BookFilterTestUi.apply(InstrumentationRegistry.getInstrumentation(),app);}
    private static void capture(LibraryApp app,String name) {
        View root=BookFilterTestUi.dialog();Bitmap image=Bitmap.createBitmap(root.getWidth(),root.getHeight(),Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(image));File folder=new File(app.getCacheDir(),"filter-audit");assertTrue(folder.isDirectory()||folder.mkdirs());
        try(OutputStream out=new FileOutputStream(new File(folder,name+".png"))){assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,out));}
        catch(IOException error){throw new AssertionError(error);}finally{image.recycle();}
    }
    @Test public void statusesAndTopicsApplyTogetherCancelResetAndSurviveRecreation()throws Exception {
        LibraryApp app=app();String prefix="Filters "+UUID.randomUUID();
        Book reading=new Book(Book.newLocalId(),"",prefix+" reading","",1,ReadingStatus.READING,BookLocation.HOME,"");
        Book want=new Book(Book.newLocalId(),"",prefix+" want","",2,ReadingStatus.WANT,BookLocation.HOME,"");
        Book unread=new Book(Book.newLocalId(),"",prefix+" unread","",3,ReadingStatus.NONE,BookLocation.HOME,"");
        Book read=new Book(Book.newLocalId(),"",prefix+" read","",4,ReadingStatus.READ,BookLocation.HOME,"");
        List<String> ids=Arrays.asList(reading.id,want.id,unread.id,read.id);
        long type=app.io.submit(()->{
            for(Book book:Arrays.asList(reading,want,unread,read))app.store.save(book);
            long value=app.store.createBookType(prefix+" тема","tag",BookType.suggestions(app.store.bookTypes(),1)[0]);
            app.store.setBookType(reading.id,value);app.store.setBookType(unread.id,value);return value;
        }).get();
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(new Intent(app,MainActivity.class))){
            scenario.onActivity(a->((EditText)field(a,"search")).setText(prefix));awaitVisible(scenario,reading.id,want.id,unread.id,read.id);
            scenario.onActivity(a->{BookFilterTestUi.open(a);BookFilterTestUi.choose("Хочу прочитать");BookFilterTestUi.choose("Прочитано");});
            app.filtering.submit(()->{}).get();InstrumentationRegistry.getInstrumentation().waitForIdleSync();Thread.sleep(100);
            scenario.onActivity(a->{
                View root=BookFilterTestUi.dialog();View badge=BookFilterTestUi.text(root,"Хочу прочитать");
                assertTrue("Status colour stays on a compact badge",badge.getWidth()<((View)badge.getParent().getParent()).getWidth()/2);
                View all=BookFilterTestUi.text(root,"Все статусы");assertTrue("All statuses is a compact action",all.getWidth()<((View)all.getParent()).getWidth()/2);
                Rect header=new Rect(),action=new Rect();root.findViewWithTag("filter-group-statuses").getGlobalVisibleRect(header);all.getGlobalVisibleRect(action);
                assertTrue("Header and choices have breathing room",action.top-header.bottom>=Ui.dp(app,8));capture(app,"statuses-normal");
                BookFilterTestUi.section("Тематики");BookFilterTestUi.choose(prefix+" тема");
            });
            app.filtering.submit(()->{}).get();InstrumentationRegistry.getInstrumentation().waitForIdleSync();Thread.sleep(100);
            scenario.onActivity(a->capture(app,"topics-normal"));
            apply(app);awaitVisible(scenario,reading.id,unread.id);
            scenario.onActivity(a->assertEquals("Фильтры · 2",((Button)field(a,"filterButton")).getText().toString()));
            scenario.recreate();awaitVisible(scenario,reading.id,unread.id);
            scenario.onActivity(a->{BookFilterTestUi.open(a);BookFilterTestUi.choose("Непрочитано");BookFilterTestUi.section("Тематики");BookFilterTestUi.choose("Все тематики");BookFilterTestUi.choose("Отмена");});
            awaitVisible(scenario,reading.id,unread.id);
            scenario.onActivity(a->{BookFilterTestUi.open(a);BookFilterTestUi.choose("Сбросить");BookFilterTestUi.choose("Читаю");BookFilterTestUi.choose("Хочу прочитать");BookFilterTestUi.choose("Прочитано");});
            apply(app);awaitVisible(scenario,unread.id);
            scenario.onActivity(a->{BookFilterTestUi.open(a);BookFilterTestUi.choose("Непрочитано");Button apply=BookFilterTestUi.prefix(BookFilterTestUi.dialog(),"Выберите статус");assertNotNull(apply);assertFalse(apply.isEnabled());BookFilterTestUi.choose("Все статусы");BookFilterTestUi.section("Тематики");BookFilterTestUi.choose("Без тематики");});
            apply(app);awaitVisible(scenario,want.id,read.id);
            scenario.onActivity(a->{BookFilterTestUi.open(a);BookFilterTestUi.choose("Сбросить");});apply(app);
            awaitVisible(scenario,reading.id,want.id,unread.id,read.id);
            scenario.onActivity(a->{assertEquals(prefix,((EditText)field(a,"search")).getText().toString());assertEquals("Фильтры",((Button)field(a,"filterButton")).getText().toString());});
        }finally{app.io.submit(()->{app.store.delete(ids);app.store.deleteBookType(type);}).get();}
    }

    @Test public void languagesFilterAppliesResetsAndSurvivesRecreation() throws Exception {
        LibraryApp app = app();
        String prefix = "Language filter " + UUID.randomUUID();
        Book russian = new Book(Book.newLocalId(), "", prefix + " Russian", "", 1, ReadingStatus.READ,
            BookLocation.HOME, "", BookKind.BOOK, "", BookLanguage.RUSSIAN);
        Book french = new Book(Book.newLocalId(), "", prefix + " French", "", 2, ReadingStatus.NONE,
            BookLocation.HOME, "", BookKind.BOOK, "", BookLanguage.FRENCH);
        Book unspecified = new Book("", prefix + " unspecified", "", 3);
        List<String> ids = Arrays.asList(russian.id, french.id, unspecified.id);
        app.io.submit(() -> {
            app.store.save(russian);
            app.store.save(french);
            app.store.save(unspecified);
        }).get();
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(new Intent(app, MainActivity.class))) {
            scenario.onActivity(a -> ((EditText) field(a, "search")).setText(prefix));
            awaitVisible(scenario, russian.id, french.id, unspecified.id);
            scenario.onActivity(a -> {
                BookFilterTestUi.open(a);
                BookFilterTestUi.section("Язык книги");
                BookFilterTestUi.choose("Французский");
                BookFilterTestUi.choose("Язык не указан");
            });
            apply(app);
            awaitVisible(scenario, french.id, unspecified.id);
            scenario.recreate();
            awaitVisible(scenario, french.id, unspecified.id);
            scenario.onActivity(a -> {
                BookFilterTestUi.open(a);
                BookFilterTestUi.choose("Сбросить");
            });
            apply(app);
            awaitVisible(scenario, russian.id, french.id, unspecified.id);
        } finally {
            app.io.submit(() -> app.store.delete(ids)).get();
        }
    }

    @Test public void longTopicListKeepsApplyAndCancelVisibleAtLargeFont()throws Exception {
        LibraryApp app=app();String prefix="Long "+UUID.randomUUID().toString().substring(0,8);
        List<Long> created=app.io.submit(()->{
            List<Long> result=new ArrayList<>();int[] colors=BookType.suggestions(app.store.bookTypes(),24);
            for(int i=0;i<24;i++)result.add(app.store.createBookType(prefix+" Очень длинное название тематики "+i,"tag",colors[i]));return result;
        }).get();
        android.content.res.Configuration original=new android.content.res.Configuration(app.getResources().getConfiguration());
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(()->{
                android.content.res.Configuration scaled=new android.content.res.Configuration(original);scaled.fontScale=1.3f;
                app.getResources().updateConfiguration(scaled,app.getResources().getDisplayMetrics());
            });
            try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(new Intent(app,MainActivity.class))){
                app.io.submit(()->{}).get();InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(a->{BookFilterTestUi.open(a);BookFilterTestUi.section("Тематики");});
                app.filtering.submit(()->{}).get();InstrumentationRegistry.getInstrumentation().waitForIdleSync();Thread.sleep(100);
                scenario.onActivity(a->{
                    View root=BookFilterTestUi.dialog();Button apply=BookFilterTestUi.prefix(root,"Показать книги · ");assertNotNull(apply);
                    for(View action:new View[]{apply,BookFilterTestUi.text(root,"Отмена"),BookFilterTestUi.text(root,"Сбросить")}){
                        Rect bounds=new Rect();assertTrue("Action is visible",action.getGlobalVisibleRect(bounds));
                        assertEquals("Action is not clipped",action.getHeight(),bounds.height());
                    }
                    Bitmap image=Bitmap.createBitmap(root.getWidth(),root.getHeight(),Bitmap.Config.ARGB_8888);root.draw(new Canvas(image));
                    File folder=new File(app.getCacheDir(),"filter-audit");assertTrue(folder.isDirectory()||folder.mkdirs());
                    try(OutputStream out=new FileOutputStream(new File(folder,"topics-large.png"))){assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,out));}
                    catch(IOException error){throw new AssertionError(error);}finally{image.recycle();}
                    BookFilterTestUi.choose("Отмена");
                });
            }
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(()->app.getResources().updateConfiguration(original,app.getResources().getDisplayMetrics()));
            app.io.submit(()->{for(long id:created)app.store.deleteBookType(id);}).get();
        }
    }
}
