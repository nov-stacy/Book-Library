package ru.homebooks.library;

import android.content.Intent;
import android.widget.EditText;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

public class EditorLifecycleTest {
    private LibraryApp app(){
        LibraryApp app=(LibraryApp)InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
        assertEquals("ru.homebooks.library.testbed",app.getPackageName());return app;
    }
    private static Object get(Object target,String name){
        try{Field field=target.getClass().getDeclaredField(name);field.setAccessible(true);return field.get(target);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private static void set(Object target,String name,Object value){
        try{Field field=target.getClass().getDeclaredField(name);field.setAccessible(true);field.set(target,value);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private <T extends android.app.Activity> void ready(ActivityScenario<T> scenario)throws Exception{
        AtomicBoolean ready=new AtomicBoolean();long end=System.currentTimeMillis()+5000;
        while(System.currentTimeMillis()<end){scenario.onActivity(a->ready.set(Boolean.TRUE.equals(get(a,"draftReady"))));if(ready.get())return;Thread.sleep(25);}
        fail("Editor did not load");
    }
    @Test public void typeDraftAndAutomaticColorSurviveRecreation()throws Exception{
        LibraryApp app=app();int[] color={0};
        try(ActivityScenario<BookTypeEditorActivity> scenario=ActivityScenario.launch(new Intent(app,BookTypeEditorActivity.class))){
            ready(scenario);scenario.onActivity(a->{((EditText)get(a,"name")).setText("Черновик тематики");set(a,"selectedIcon","camera");color[0]=(Integer)get(a,"selectedColor");});
            scenario.recreate();ready(scenario);
            scenario.onActivity(a->{assertEquals("Черновик тематики",((EditText)get(a,"name")).getText().toString());assertEquals(color[0],get(a,"selectedColor"));assertEquals("camera",get(a,"selectedIcon"));assertTrue(((android.widget.Button)get(a,"save")).isEnabled());});
        }
    }
    @Test public void seriesDraftAndSelectedMembersSurviveRecreation()throws Exception{
        LibraryApp app=app();String id=Book.newLocalId();app.io.submit(()->app.store.save(new Book(id,"Тестовая книга","",1))).get();
        try(ActivityScenario<SeriesEditorActivity> scenario=ActivityScenario.launch(new Intent(app,SeriesEditorActivity.class))){
            ready(scenario);scenario.onActivity(a->{((EditText)get(a,"name")).setText("Черновик серии");((EditText)get(a,"total")).setText("12");members(a).add(id);});
            scenario.recreate();ready(scenario);
            scenario.onActivity(a->{assertEquals("Черновик серии",((EditText)get(a,"name")).getText().toString());assertEquals("12",((EditText)get(a,"total")).getText().toString());assertEquals(Collections.singleton(id),members(a));});
        }finally{app.io.submit(()->app.store.delete(Collections.singleton(id))).get();}
    }
    @SuppressWarnings("unchecked") private Set<String> members(SeriesEditorActivity activity){return (Set<String>)get(activity,"selectedBooks");}
    @Test public void queuedSaveSurvivesRotationAndUsesCapturedValues()throws Exception{
        LibraryApp app=app();String title="Snapshot "+UUID.randomUUID();CountDownLatch blocked=new CountDownLatch(1),release=new CountDownLatch(1);
        int color=app.io.submit(()->BookType.suggestions(app.store.bookTypes(),1)[0]).get();
        try(ActivityScenario<BookTypeEditorActivity> scenario=ActivityScenario.launch(new Intent(app,BookTypeEditorActivity.class))){
            ready(scenario);
            app.io.execute(()->{blocked.countDown();try{release.await(5,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}});
            assertTrue(blocked.await(2,TimeUnit.SECONDS));
            scenario.onActivity(a->{((EditText)get(a,"name")).setText(title);set(a,"selectedIcon","camera");((android.widget.Button)get(a,"save")).performClick();assertTrue(((EditorOperation)get(a,"operation")).busy());set(a,"selectedIcon","film");set(a,"selectedColor",0xFF654321);});
            scenario.recreate();release.countDown();app.io.submit(()->{}).get(5,TimeUnit.SECONDS);
            List<BookType> matches=app.io.submit(()->{List<BookType> result=new ArrayList<>();for(BookType item:app.store.bookTypes())if(item.name.equals(title))result.add(item);return result;}).get();
            assertEquals(1,matches.size());assertEquals("camera",matches.get(0).icon);assertEquals(color,matches.get(0).color);
        }finally{release.countDown();app.io.submit(()->{for(BookType type:app.store.bookTypes())if(type.name.equals(title))app.store.deleteBookType(type.id);}).get();}
    }
}
