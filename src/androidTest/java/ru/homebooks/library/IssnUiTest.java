package ru.homebooks.library;

import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.view.*;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

public class IssnUiTest {
    private final Instrumentation runner=InstrumentationRegistry.getInstrumentation();
    private LibraryApp app(){org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT>=29);LibraryApp app=(LibraryApp)runner.getTargetContext().getApplicationContext();assertEquals("ru.homebooks.library.testbed",app.getPackageName());return app;}
    private static Object get(Object target,String name){try{Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);}catch(Exception e){throw new AssertionError(e);}}
    private static Object call(Object target,String name){try{Method m=target.getClass().getDeclaredMethod(name);m.setAccessible(true);return m.invoke(target);}catch(Exception e){throw new AssertionError(e);}}
    private static View top(){List<View> views=android.view.inspector.WindowInspector.getGlobalWindowViews();return views.get(views.size()-1);}
    private static <T extends View>T find(View root,Class<T> cls){if(cls.isInstance(root))return cls.cast(root);if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++){T found=find(((ViewGroup)root).getChildAt(i),cls);if(found!=null)return found;}return null;}
    private static TextView text(View root,String text){if(root instanceof TextView&&((TextView)root).getText().toString().equals(text))return (TextView)root;if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++){TextView found=text(((ViewGroup)root).getChildAt(i),text);if(found!=null)return found;}return null;}
    private static void click(String label){TextView view=text(top(),label);assertNotNull(label,view);assertTrue(view.performClick());}
    private static void openIssn(AddBookActivity a){TextView label=text((View)get(a,"propertyPanel"),"ISSN");assertNotNull("ISSN row",label);View row=label;while(row!=null&&!row.isClickable())row=row.getParent() instanceof View?(View)row.getParent():null;assertNotNull(row);assertTrue(row.performClick());}
    private static void enter(String value){EditText input=find(top(),EditText.class);assertNotNull(input);input.setText(value);}
    private static void awaitCard(ActivityScenario<AddBookActivity> scenario,boolean edit)throws Exception{
        AtomicBoolean ready=new AtomicBoolean();long until=System.currentTimeMillis()+8000;
        while(System.currentTimeMillis()<until){scenario.onActivity(a->ready.set(!Boolean.TRUE.equals(get(a,"busy"))&&Boolean.TRUE.equals(get(a,"editing"))&&Boolean.TRUE.equals(get(a,"editMode"))==edit));if(ready.get())return;Thread.sleep(25);}fail("Card did not load/save");
    }
    @Test public void issnOnlyEditValidatesCancelsRecreatesAndSaves()throws Exception{
        LibraryApp app=app();String id=Book.newLocalId();app.io.submit(()->app.store.save(new Book(id,"9780306406157","Журнал","",42,ReadingStatus.NONE,BookLocation.HOME,"",BookKind.MAGAZINE))).get();
        try(ActivityScenario<AddBookActivity> scenario=ActivityScenario.launch(new Intent(app,AddBookActivity.class).putExtra("isbn",id))){
            awaitCard(scenario,false);
            scenario.onActivity(a->{call(a,"beginBookEdit");openIssn(a);enter("1234-5678");click("Сохранить");assertNotNull(find(top(),EditText.class).getError());enter("2434561x");click("Сохранить");assertEquals(Boolean.TRUE,call(a,"hasUnsavedChanges"));});
            scenario.recreate();awaitCard(scenario,true);
            scenario.onActivity(a->{assertNotNull(text((View)get(a,"propertyPanel"),"2434-561X"));call(a,"cancelEdit");});awaitCard(scenario,false);
            assertEquals("",app.io.submit(()->app.store.find(id)).get().issn);
            scenario.onActivity(a->{call(a,"beginBookEdit");openIssn(a);enter("20493630");click("Сохранить");call(a,"save");});awaitCard(scenario,false);
            Book saved=app.io.submit(()->app.store.find(id)).get();assertEquals("2049-3630",saved.issn);assertEquals("9780306406157",saved.isbn);
            scenario.onActivity(a->{assertNotNull(text(a.getWindow().getDecorView(),"2049-3630"));assertEquals(Boolean.FALSE,call(a,"hasUnsavedChanges"));call(a,"beginBookEdit");openIssn(a);enter("");click("Отмена");assertNotNull(text((View)get(a,"propertyPanel"),"2049-3630"));openIssn(a);enter("");click("Сохранить");call(a,"save");});awaitCard(scenario,false);
            assertEquals("",app.io.submit(()->app.store.find(id)).get().issn);
        }finally{app.io.submit(()->app.store.delete(Collections.singleton(id))).get();}
    }
    @Test public void openIssnDialogKeepsUnappliedInputAcrossRecreation()throws Exception{
        LibraryApp app=app();String id=Book.newLocalId();app.io.submit(()->app.store.save(new Book(id,"Книга","",42))).get();
        try(ActivityScenario<AddBookActivity> scenario=ActivityScenario.launch(new Intent(app,AddBookActivity.class).putExtra("isbn",id))){
            awaitCard(scenario,false);
            scenario.onActivity(a->{call(a,"beginBookEdit");openIssn(a);enter("2434561x");});
            scenario.recreate();awaitCard(scenario,true);
            scenario.onActivity(a->{EditText input=find(top(),EditText.class);assertNotNull("Open ISSN input",input);assertEquals("2434561x",input.getText().toString());click("Сохранить");assertNotNull(text((View)get(a,"propertyPanel"),"2434-561X"));call(a,"save");});
            awaitCard(scenario,false);assertEquals("2434-561X",app.io.submit(()->app.store.find(id)).get().issn);
        }finally{app.io.submit(()->app.store.delete(Collections.singleton(id))).get();}
    }
    @Test public void newBookWithIssnAndSearchDemo()throws Exception{
        LibraryApp app=app();String[] id={null};String second=Book.newLocalId();
        try{
            try(ActivityScenario<AddBookActivity> scenario=ActivityScenario.launch(new Intent(app,AddBookActivity.class))){
                scenario.onActivity(a->{click("Добавить без ISBN");id[0]=(String)get(a,"isbn");((EditText)get(a,"title")).setText("Мастерская рисунка — выпуск 1");call(a,"chooseKind");ListView list=find(top(),ListView.class);list.performItemClick(null,BookKind.MAGAZINE.ordinal(),BookKind.MAGAZINE.ordinal());click("Сохранить");openIssn(a);enter("20493630");});
                shot(app,"01-input.png");
                scenario.onActivity(a->{click("Сохранить");call(a,"save");});
                long until=System.currentTimeMillis()+8000;while(System.currentTimeMillis()<until&&app.io.submit(()->app.store.find(id[0])).get()==null)Thread.sleep(25);
                assertEquals("2049-3630",app.io.submit(()->app.store.find(id[0])).get().issn);
            }
            app.io.submit(()->app.store.save(new Book(second,"","Мастерская рисунка — выпуск 2","",43,ReadingStatus.NONE,BookLocation.HOME,"",BookKind.MAGAZINE,"2049-3630"))).get();
            try(ActivityScenario<AddBookActivity> scenario=ActivityScenario.launch(new Intent(app,AddBookActivity.class).putExtra("isbn",id[0]))){
                awaitCard(scenario,false);
                scenario.onActivity(a->((ScrollView)get(a,"contentScroll")).fullScroll(View.FOCUS_DOWN));
                shot(app,"02-card.png");
            }
            try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(new Intent(app,MainActivity.class))){
                scenario.onActivity(a->((EditText)get(a,"search")).setText("20493630"));
                AtomicBoolean ready=new AtomicBoolean();long until=System.currentTimeMillis()+8000;
                while(System.currentTimeMillis()<until){scenario.onActivity(a->{Set<String> ids=new HashSet<>();for(Book b:(List<Book>)get(get(a,"adapter"),"items"))ids.add(b.id);ready.set(ids.containsAll(Arrays.asList(id[0],second)));});if(ready.get())break;Thread.sleep(25);}
                assertTrue("Search finds both issues sharing ISSN",ready.get());shot(app,"03-search.png");
            }
        }finally{app.io.submit(()->{List<String> ids=new ArrayList<>();if(id[0]!=null)ids.add(id[0]);ids.add(second);app.store.delete(ids);}).get();}
    }
    private void shot(LibraryApp app,String name)throws Exception{
        if(!"true".equals(InstrumentationRegistry.getArguments().getString("issnDemo")))return;
        runner.waitForIdleSync();Thread.sleep(400);File dir=new File(app.getExternalFilesDir(null),"issn-demo");assertTrue(dir.isDirectory()||dir.mkdirs());
        Bitmap screenshot=runner.getUiAutomation().takeScreenshot();assertNotNull(screenshot);try(OutputStream out=new FileOutputStream(new File(dir,name))){assertTrue(screenshot.compress(Bitmap.CompressFormat.PNG,100,out));}finally{screenshot.recycle();}
    }
}
