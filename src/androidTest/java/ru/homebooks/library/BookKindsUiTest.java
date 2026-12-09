package ru.homebooks.library;

import android.app.*;
import android.content.Intent;
import android.view.*;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

public class BookKindsUiTest {
    private final Instrumentation runner=InstrumentationRegistry.getInstrumentation();
    private LibraryApp app(){
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT>=29);
        LibraryApp app=(LibraryApp)runner.getTargetContext().getApplicationContext();assertEquals("ru.homebooks.library.testbed",app.getPackageName());return app;
    }
    private static Object get(Object target,String name){
        try{Field field=target.getClass().getDeclaredField(name);field.setAccessible(true);return field.get(target);}
        catch(ReflectiveOperationException error){throw new AssertionError(error);}
    }
    private static void call(Object target,String name){
        try{Method method=target.getClass().getDeclaredMethod(name);method.setAccessible(true);method.invoke(target);}
        catch(ReflectiveOperationException error){throw new AssertionError(error);}
    }
    private static View top(){List<View> windows=android.view.inspector.WindowInspector.getGlobalWindowViews();return windows.get(windows.size()-1);}
    private static <T extends View>T find(View view,Class<T> type){
        if(type.isInstance(view))return type.cast(view);
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++){T found=find(((ViewGroup)view).getChildAt(i),type);if(found!=null)return found;}
        return null;
    }
    private static Button button(View view,String text,boolean prefix){
        if(view instanceof Button&&(prefix?((Button)view).getText().toString().startsWith(text):((Button)view).getText().toString().equals(text)))return (Button)view;
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++){Button found=button(((ViewGroup)view).getChildAt(i),text,prefix);if(found!=null)return found;}
        return null;
    }
    private static void click(String text){Button button=button(top(),text,false);assertNotNull(text,button);assertTrue(button.performClick());}
    private static void choose(BookKind kind){ListView list=find(top(),ListView.class);assertNotNull(list);list.performItemClick(null,kind.ordinal(),kind.ordinal());}
    private static void awaitCard(ActivityScenario<AddBookActivity> scenario,boolean edit)throws Exception{
        AtomicBoolean ready=new AtomicBoolean();long until=System.currentTimeMillis()+5000;
        while(System.currentTimeMillis()<until){scenario.onActivity(a->ready.set(!Boolean.TRUE.equals(get(a,"busy"))&&Boolean.TRUE.equals(get(a,"editing"))&&Boolean.TRUE.equals(get(a,"editMode"))==edit));if(ready.get())return;Thread.sleep(20);}
        fail("Card did not load or save");
    }
    @Test public void typeOnlyEditCanCancelAndSurvivesRecreationAndSave()throws Exception{
        LibraryApp app=app();String id=Book.newLocalId();Book book=new Book(id,"","Зин","Автор",42,ReadingStatus.NONE,BookLocation.HOME,"",BookKind.ZINE);
        app.io.submit(()->{app.store.save(book);app.store.setBookType(id,app.store.bookTypes().get(0).id);}).get();
        try(ActivityScenario<AddBookActivity> scenario=ActivityScenario.launch(new Intent(app,AddBookActivity.class).putExtra("isbn",id))){
            awaitCard(scenario,false);
            scenario.onActivity(a->{call(a,"beginBookEdit");call(a,"chooseKind");choose(BookKind.SKETCHBOOK);click("Отмена");assertEquals(BookKind.ZINE,get(a,"kind"));
                call(a,"chooseKind");choose(BookKind.COLORING_BOOK);click("Сохранить");assertEquals(Boolean.TRUE,result(a,"hasUnsavedChanges"));});
            assertEquals(BookKind.ZINE,app.io.submit(()->app.store.find(id)).get().kind);
            scenario.recreate();awaitCard(scenario,true);
            scenario.onActivity(a->{assertEquals(BookKind.COLORING_BOOK,get(a,"kind"));assertEquals(BookKind.ZINE,get(a,"originalKind"));call(a,"cancelEdit");assertEquals(BookKind.ZINE,get(a,"kind"));
                call(a,"beginBookEdit");call(a,"chooseKind");choose(BookKind.SKETCHBOOK);click("Сохранить");call(a,"save");});
            awaitCard(scenario,false);assertEquals(BookKind.SKETCHBOOK,app.io.submit(()->app.store.find(id)).get().kind);
            assertNotNull(app.io.submit(()->app.store.bookTypeIdForBook(id)).get());
            scenario.onActivity(a->{assertEquals(BookKind.SKETCHBOOK,get(a,"kind"));assertEquals(Boolean.FALSE,result(a,"hasUnsavedChanges"));});
        }finally{app.io.submit(()->app.store.delete(Collections.singleton(id))).get();}
    }
    private static Object result(Object target,String name){
        try{Method method=target.getClass().getDeclaredMethod(name);method.setAccessible(true);return method.invoke(target);}
        catch(ReflectiveOperationException error){throw new AssertionError(error);}
    }
    @Test public void drawerOpensTypesAndKindListKeepsItsFilterAndNewBookDefault()throws Exception{
        LibraryApp app=app();String prefix="Kinds "+UUID.randomUUID();String zineId=Book.newLocalId(),bookId=Book.newLocalId();
        app.io.submit(()->{app.store.save(new Book(zineId,"",prefix+" Зин","",1,ReadingStatus.NONE,BookLocation.HOME,"",BookKind.ZINE));app.store.save(new Book(bookId,prefix+" Книга","",2));}).get();
        Instrumentation.ActivityMonitor kindsMonitor=runner.addMonitor(BookKindsActivity.class.getName(),null,false),listMonitor=runner.addMonitor(MainActivity.class.getName(),null,false),editorMonitor=runner.addMonitor(AddBookActivity.class.getName(),null,false);
        Activity kinds=null,list=null,editor=null;
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(new Intent(app,MainActivity.class))){
            // Discard the launch event before watching the list opened from Types.
            runner.waitForMonitorWithTimeout(listMonitor,1000);
            runner.addMonitor(listMonitor);
            scenario.onActivity(a->{Navigation.show(a,false);assertNotNull(button(top(),"Тематики",false));click("Типы");});
            kinds=runner.waitForMonitorWithTimeout(kindsMonitor,5000);assertNotNull(kinds);Activity kindsPage=kinds;
            runner.runOnMainSync(()->{for(BookKind kind:BookKind.values())assertNotNull(button(kindsPage.getWindow().getDecorView(),kind.plural+" ·",true));button(kindsPage.getWindow().getDecorView(),"Зины ·",true).performClick();});
            list=runner.waitForMonitorWithTimeout(listMonitor,5000);assertNotNull(list);MainActivity kindList=(MainActivity)list;
            runner.runOnMainSync(()->{assertEquals(BookKind.ZINE,get(kindList,"kindFilter"));((EditText)get(kindList,"search")).setText(prefix);});
            AtomicBoolean ready=new AtomicBoolean();long until=System.currentTimeMillis()+5000;
            while(System.currentTimeMillis()<until){runner.runOnMainSync(()->ready.set(visible(kindList).equals(Collections.singleton(zineId))));if(ready.get())break;Thread.sleep(20);}
            assertTrue("Only the zine is listed",ready.get());
            runner.runOnMainSync(()->((Button)get(kindList,"primaryAction")).performClick());
            editor=runner.waitForMonitorWithTimeout(editorMonitor,5000);assertNotNull(editor);Activity newBook=editor;
            runner.runOnMainSync(()->{button(newBook.getWindow().getDecorView(),"Добавить без ISBN",false).performClick();assertEquals(BookKind.ZINE,get(newBook,"kind"));});
        }finally{
            for(Activity activity:new Activity[]{editor,list,kinds})if(activity!=null)runner.runOnMainSync(activity::finish);
            runner.removeMonitor(kindsMonitor);runner.removeMonitor(listMonitor);runner.removeMonitor(editorMonitor);
            app.io.submit(()->app.store.delete(Arrays.asList(zineId,bookId))).get();
        }
    }
    @SuppressWarnings("unchecked") private static Set<String> visible(MainActivity activity){
        Set<String> ids=new HashSet<>();for(Book book:(List<Book>)get(get(activity,"adapter"),"items"))ids.add(book.id);return ids;
    }
}
