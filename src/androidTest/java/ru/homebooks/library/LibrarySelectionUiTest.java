package ru.homebooks.library;

import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

/** Exercises multi-selection through the real dialogs against the isolated QA library. */
public class LibrarySelectionUiTest {
    private static LibraryApp app() {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT>=29);
        LibraryApp app=(LibraryApp)InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
        assertEquals("ru.homebooks.library.testbed",app.getPackageName());return app;
    }
    private static Object field(Object target,String name){
        try{Field field=target.getClass().getDeclaredField(name);field.setAccessible(true);return field.get(target);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private static void toggle(MainActivity activity,String id){
        try{Method method=MainActivity.class.getDeclaredMethod("toggle",String.class);method.setAccessible(true);method.invoke(activity,id);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private static View topWindow(){
        List<View> windows=android.view.inspector.WindowInspector.getGlobalWindowViews();return windows.get(windows.size()-1);
    }
    private static <T extends View>T find(View view,Class<T> type){
        if(type.isInstance(view))return type.cast(view);
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){T found=find(group.getChildAt(i),type);if(found!=null)return found;}}
        return null;
    }
    private static Button button(View view,String label){
        if(view instanceof Button&&((Button)view).getText().toString().equals(label))return (Button)view;
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){Button found=button(group.getChildAt(i),label);if(found!=null)return found;}}
        return null;
    }
    private static void click(String label){Button button=button(topWindow(),label);assertNotNull("Missing action: "+label,button);assertTrue(button.performClick());}
    private static void choose(String label){
        ListView list=find(topWindow(),ListView.class);if(list==null){BookFilterTestUi.choose(label);return;}ListAdapter adapter=list.getAdapter();
        for(int i=0;i<adapter.getCount();i++){
            Object item=adapter.getItem(i);String title=item instanceof BookType?((BookType)item).name:item instanceof SelectionList.Item?((SelectionList.Item)item).title:item.toString();
            if(label.equals(title)){assertTrue(list.performItemClick(null,i,adapter.getItemId(i)));return;}
        }
        fail("Missing choice: "+label);
    }
    @SuppressWarnings("unchecked") private static Set<String> visible(MainActivity activity){
        List<Book> books=(List<Book>)field(field(activity,"adapter"),"items");Set<String> ids=new HashSet<>();for(Book book:books)ids.add(book.id);return ids;
    }
    private static void awaitVisible(ActivityScenario<MainActivity> scenario,Set<String> expected)throws Exception{
        AtomicBoolean ready=new AtomicBoolean();long until=System.currentTimeMillis()+5000;
        while(System.currentTimeMillis()<until){scenario.onActivity(activity->ready.set(visible(activity).equals(expected)));if(ready.get())return;Thread.sleep(20);}
        scenario.onActivity(activity->assertEquals(expected,visible(activity)));
    }
    private static void awaitButton(ActivityScenario<MainActivity> scenario,String label)throws Exception{
        AtomicBoolean ready=new AtomicBoolean();long until=System.currentTimeMillis()+5000;
        while(System.currentTimeMillis()<until){scenario.onActivity(activity->ready.set(button(topWindow(),label)!=null));if(ready.get())return;Thread.sleep(20);}
        fail("Dialog did not open: "+label);
    }
    @Test public void typeFilterAppliesOrCancelsAndSurvivesRecreation()throws Exception{
        LibraryApp app=app();String prefix="Types "+UUID.randomUUID();
        Book first=new Book("",prefix+" A","",1),second=new Book("",prefix+" B","",2),untyped=new Book("",prefix+" C","",3);
        long[] types=app.io.submit(()->{
            app.store.save(first);app.store.save(second);app.store.save(untyped);
            int[] colors=BookType.suggestions(app.store.bookTypes(),2);assertEquals(2,colors.length);
            long a=app.store.createBookType(prefix+" One","tag",colors[0]),b=app.store.createBookType(prefix+" Two","tag",colors[1]);
            app.store.setBookType(first.id,a);app.store.setBookType(second.id,b);return new long[]{a,b};
        }).get();
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(new Intent(app,MainActivity.class))){
            scenario.onActivity(activity->((EditText)field(activity,"search")).setText(prefix));
            Set<String> all=new HashSet<>(Arrays.asList(first.id,second.id,untyped.id));awaitVisible(scenario,all);
            scenario.onActivity(activity->{BookFilterTestUi.open(activity);BookFilterTestUi.section("Тематики");choose(prefix+" One");click("Отмена");});awaitVisible(scenario,all);
            scenario.onActivity(activity->{BookFilterTestUi.open(activity);BookFilterTestUi.section("Тематики");choose(prefix+" One");choose(prefix+" Two");});
            BookFilterTestUi.apply(InstrumentationRegistry.getInstrumentation(),app);
            Set<String> typed=new HashSet<>(Arrays.asList(first.id,second.id));awaitVisible(scenario,typed);scenario.recreate();awaitVisible(scenario,typed);
            scenario.onActivity(activity->{BookFilterTestUi.open(activity);BookFilterTestUi.section("Тематики");choose(prefix+" Two");choose("Без тематики");});
            BookFilterTestUi.apply(InstrumentationRegistry.getInstrumentation(),app);
            awaitVisible(scenario,new HashSet<>(Arrays.asList(first.id,untyped.id)));
            scenario.onActivity(activity->{BookFilterTestUi.open(activity);BookFilterTestUi.section("Тематики");choose("Все тематики");});
            BookFilterTestUi.apply(InstrumentationRegistry.getInstrumentation(),app);awaitVisible(scenario,all);
        }finally{app.io.submit(()->{app.store.delete(Arrays.asList(first.id,second.id,untyped.id));app.store.deleteBookType(types[0]);app.store.deleteBookType(types[1]);}).get();}
    }
    @Test public void selectedBooksMoveToOneCollectionAndCanChangeTypeTogether()throws Exception{
        LibraryApp app=app();String prefix="Bulk "+UUID.randomUUID();Book first=new Book("",prefix+" A","",1),second=new Book("",prefix+" B","",2);
        long[] groups=app.io.submit(()->{app.store.save(first);app.store.save(second);long a=app.store.createCollection(prefix+" Old"),b=app.store.createCollection(prefix+" New");app.store.setBookCollections(first.id,Collections.singleton(a));return new long[]{a,b};}).get();
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(new Intent(app,MainActivity.class))){
            scenario.onActivity(activity->((EditText)field(activity,"search")).setText(prefix));awaitVisible(scenario,new HashSet<>(Arrays.asList(first.id,second.id)));
            scenario.onActivity(activity->{((Button)field(activity,"selectButton")).performClick();toggle(activity,first.id);toggle(activity,second.id);((Button)field(activity,"primaryAction")).performClick();click("В коллекцию");});
            awaitButton(scenario,"Сохранить");scenario.onActivity(activity->{choose(prefix+" New");click("Сохранить");});
            AtomicBoolean complete=new AtomicBoolean();long until=System.currentTimeMillis()+5000;
            while(System.currentTimeMillis()<until){scenario.onActivity(activity->complete.set(!(Boolean)field(activity,"selecting")));if(complete.get())break;Thread.sleep(20);}
            assertTrue("Bulk action did not finish",complete.get());
            app.io.submit(()->{assertFalse(app.store.collectionIsbns(groups[0]).contains(first.id));assertTrue(app.store.collectionIsbns(groups[1]).containsAll(Arrays.asList(first.id,second.id)));}).get();
            long type=app.io.submit(()->app.store.bookTypes().get(0).id).get();
            app.io.submit(()->{app.store.setBookType(first.id,type);app.store.setBookType(second.id,type);}).get();
            scenario.onActivity(activity->{((Button)field(activity,"selectButton")).performClick();toggle(activity,first.id);toggle(activity,second.id);((Button)field(activity,"primaryAction")).performClick();click("Изменить тематику");});
            awaitButton(scenario,"Сохранить");scenario.onActivity(activity->{choose("Без тематики");click("Сохранить");});
            complete.set(false);until=System.currentTimeMillis()+5000;
            while(System.currentTimeMillis()<until){scenario.onActivity(activity->complete.set(!(Boolean)field(activity,"selecting")));if(complete.get())break;Thread.sleep(20);}
            assertTrue("Bulk type change did not finish",complete.get());
            app.io.submit(()->{assertNull(app.store.bookTypeIdForBook(first.id));assertNull(app.store.bookTypeIdForBook(second.id));}).get();
        }finally{app.io.submit(()->{app.store.delete(Arrays.asList(first.id,second.id));app.store.deleteCollection(groups[0]);app.store.deleteCollection(groups[1]);}).get();}
    }
}
