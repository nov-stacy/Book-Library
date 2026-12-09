package ru.homebooks.library;

import android.content.Intent;
import android.view.*;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;
import static org.junit.Assert.*;

public class BookEditorChangesTest {
    private LibraryApp app(){LibraryApp app=(LibraryApp)InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();assertEquals("ru.homebooks.library.testbed",app.getPackageName());return app;}
    private static Object get(Object target,String name){try{Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);}catch(Exception e){throw new AssertionError(e);}}
    private static void set(Object target,String name,Object value){try{Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);f.set(target,value);}catch(Exception e){throw new AssertionError(e);}}
    private static void call(Object target,String name){call(target,name,new Class<?>[0]);}
    private static void call(Object target,String name,Class<?>[] types,Object...args){try{Method m=target.getClass().getDeclaredMethod(name,types);m.setAccessible(true);m.invoke(target,args);}catch(Exception e){throw new AssertionError(e);}}
    private static View text(View root,String label){if(root instanceof TextView&&label.contentEquals(((TextView)root).getText()))return root;if(root instanceof ViewGroup){ViewGroup g=(ViewGroup)root;for(int i=0;i<g.getChildCount();i++){View v=text(g.getChildAt(i),label);if(v!=null)return v;}}return null;}
    private static void ready(ActivityScenario<AddBookActivity> scenario)throws Exception{AtomicBoolean ready=new AtomicBoolean();long until=System.currentTimeMillis()+5000;while(System.currentTimeMillis()<until){scenario.onActivity(a->ready.set(!(Boolean)get(a,"busy")));if(ready.get())return;Thread.sleep(20);}fail("Book did not load");}

    @Test public void separateAddMethodLeavesMetadataEmptyAndSaveStaysBelowTheForm()throws Exception{
        LibraryApp app=app();
        try(ActivityScenario<AddBookActivity> scenario=ActivityScenario.launch(new Intent(app,AddBookActivity.class))){
            scenario.onActivity(a->{assertNotNull(text(a.getWindow().getDecorView(),"Сканировать ISBN или ISSN без поиска"));call(a,"newManualBook",new Class<?>[]{String.class},"9780306406157");assertEquals("9780306406157",get(a,"knownIsbn"));assertEquals("",get(a,"draftTitle"));assertEquals("",get(a,"draftAuthor"));assertFalse((Boolean)get(a,"busy"));assertFalse((Boolean)get(a,"lookupEntry"));assertNull(text(a.getWindow().getDecorView(),"Сканировать ISBN"));});
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(a->{View save=text(a.getWindow().getDecorView(),"Сохранить книгу");assertNotNull(save);ScrollView form=(ScrollView)get(a,"contentScroll");assertFalse(isDescendant(save,form));int[] savePosition=new int[2],formPosition=new int[2];save.getLocationOnScreen(savePosition);form.getLocationOnScreen(formPosition);assertTrue(savePosition[1]>=formPosition[1]+form.getHeight());});
        }
    }
    private static boolean isDescendant(View view,View ancestor){for(ViewParent p=view.getParent();p instanceof View;p=p.getParent())if(p==ancestor)return true;return false;}

    @Test public void existingBookShowsIssueNumberAndIsbnEditorHasScanner()throws Exception{
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT>=29);LibraryApp app=app();Book book=new Book("","Тестовый выпуск","",1);long journal=app.io.submit(()->{app.store.save(book);long id=app.store.createBookSeries("Журнал "+UUID.randomUUID(),BookSeries.PERIODICAL,null);app.store.setBookSeries(book.id,id,"","12","2025-03");return id;}).get();
        try(ActivityScenario<AddBookActivity> scenario=ActivityScenario.launch(new Intent(app,AddBookActivity.class).putExtra("isbn",book.id))){
            ready(scenario);scenario.onActivity(a->{assertNotNull(text(a.getWindow().getDecorView(),"Номер выпуска"));assertNotNull(text(a.getWindow().getDecorView(),"12"));assertNull(text(a.getWindow().getDecorView(),"Дата выпуска"));call(a,"beginBookEdit");call(a,"editIsbn");List<View> windows=android.view.inspector.WindowInspector.getGlobalWindowViews();View top=windows.get(windows.size()-1);assertNotNull(text(top,"Сканировать ISBN"));text(top,"Отмена").performClick();});
            assertEquals("2025-03",app.io.submit(()->app.store.bookSeriesMembership(book.id).issueDate).get());
        }finally{app.io.submit(()->{app.store.delete(Collections.singleton(book.id));app.store.deleteBookSeries(journal);}).get();}
    }

    @Test public void bookLanguageUsesFixedChoicesAndSurvivesRecreation() throws Exception {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 29);
        LibraryApp app = app();
        Book book = new Book("", "Книга для проверки языка", "", 1);
        app.io.submit(() -> app.store.save(book)).get();
        try (ActivityScenario<AddBookActivity> scenario = ActivityScenario.launch(
                new Intent(app, AddBookActivity.class).putExtra("isbn", book.id))) {
            ready(scenario);
            scenario.onActivity(a -> {
                call(a, "beginBookEdit");
                View row = ((View) get(a, "propertyPanel")).findViewWithTag("book-language");
                assertNotNull(row);
                assertTrue(row.performClick());
            });
            scenario.onActivity(a -> selectLanguageOption("Русский"));
            scenario.recreate();
            scenario.onActivity(a -> {
                assertNotNull(text((View) get(a, "propertyPanel"), "Русский"));
                call(a, "save");
            });
            ready(scenario);
            scenario.onActivity(a -> {
                assertNotNull(text(a.getWindow().getDecorView(), "Русский"));
                call(a, "beginBookEdit");
                View row = ((View) get(a, "propertyPanel")).findViewWithTag("book-language");
                assertTrue(row.performClick());
            });
            scenario.onActivity(a -> {
                selectLanguageOption("Французский");
                call(a, "cancelEdit");
                assertNotNull(text(a.getWindow().getDecorView(), "Русский"));
            });
            assertEquals(BookLanguage.RUSSIAN, app.io.submit(() -> app.store.find(book.id).language).get());
        } finally {
            app.io.submit(() -> app.store.delete(Collections.singleton(book.id))).get();
        }
    }

    private static void selectLanguageOption(String label) {
        View option = text(BookFilterTestUi.dialog(), label);
        assertNotNull(option);
        View list = option;
        while (list.getParent() instanceof View && !(list instanceof ListView)) list = (View) list.getParent();
        assertTrue(list instanceof ListView);
        ListView languages = (ListView) list;
        int position = languages.getPositionForView(option);
        assertTrue(languages.performItemClick(option, position, languages.getItemIdAtPosition(position)));
        BookFilterTestUi.choose("Сохранить");
    }

    @Test public void cancellingCoverSearchKeepsDraftAndInvalidatesLateResults()throws Exception{
        LibraryApp app=app();
        try(ActivityScenario<AddBookActivity> scenario=ActivityScenario.launch(new Intent(app,AddBookActivity.class))){
            scenario.onActivity(a->{call(a,"newManualBook",new Class<?>[]{String.class},"9780306406157");((EditText)get(a,"title")).setText("Мой черновик");((EditText)get(a,"author")).setText("Мой автор");call(a,"capture");int request=(Integer)get(a,"request");set(a,"coverSearch",true);set(a,"busy",true);call(a,"editor");call(a,"leave");assertFalse(a.isFinishing());assertFalse((Boolean)get(a,"busy"));assertFalse((Boolean)get(a,"coverSearch"));assertTrue((Integer)get(a,"request")>request);assertEquals("Мой черновик",((EditText)get(a,"title")).getText().toString());assertEquals("Мой автор",((EditText)get(a,"author")).getText().toString());});
        }
    }
}
