package ru.homebooks.library;

import android.content.Intent;
import android.graphics.*;
import android.view.*;
import android.view.inspector.WindowInspector;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class SearchPreviewTest {
    private static LibraryApp app(){LibraryApp app=(LibraryApp)InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();assertEquals("ru.homebooks.library.testbed",app.getPackageName());return app;}
    private static Object field(Object target,String name){try{Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);}catch(Exception e){throw new AssertionError(e);}}
    private static void call(Object target,String name,Class<?>[] types,Object...args){try{Method m=target.getClass().getDeclaredMethod(name,types);m.setAccessible(true);m.invoke(target,args);}catch(Exception e){throw new AssertionError(e);}}
    private static View text(View root,String label){if(root instanceof TextView&&label.contentEquals(((TextView)root).getText()))return root;if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++){View found=text(((ViewGroup)root).getChildAt(i),label);if(found!=null)return found;}return null;}
    private static View dialog(){List<View> roots=WindowInspector.getGlobalWindowViews();return roots.get(roots.size()-1);}
    private static Field transport()throws Exception{Field field=BookLookup.class.getDeclaredField("productionTransport");field.setAccessible(true);return field;}
    private static void preview(AddBookActivity activity,boolean coverOnly){
        call(activity,"newManualBook",new Class<?>[]{String.class},"9780306406157");((EditText)field(activity,"title")).setText("Мой черновик");call(activity,"capture",new Class<?>[0]);
        TitleBookSearch.Candidate candidate=new TitleBookSearch.Candidate("Найденная книга","Найденный автор","https://203.0.113.10/slow.jpg","Проверочный источник","9780306406157");
        call(activity,"previewTitleCandidate",new Class<?>[]{TitleBookSearch.Candidate.class,TitleBookSearch.Result.class,boolean.class},candidate,new TitleBookSearch.Result(Collections.singletonList(candidate),false),coverOnly);
    }
    private static void settle(LibraryApp app)throws Exception{app.io.submit(()->{}).get(5,TimeUnit.SECONDS);InstrumentationRegistry.getInstrumentation().waitForIdleSync();}
    @Test public void metadataIsVisibleDuringSlowCoverAndBackCancelsIt()throws Exception{
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT>=29);LibraryApp app=app();Field transport=transport();Object original=transport.get(null);CountDownLatch started=new CountDownLatch(1),cancelled=new CountDownLatch(1);
        transport.set(null,(BookLookup.Transport)(url,limit)->{started.countDown();try{new CountDownLatch(1).await(5,TimeUnit.SECONDS);throw new IOException("slow");}catch(InterruptedException e){cancelled.countDown();throw new InterruptedIOException();}});
        try(ActivityScenario<AddBookActivity> scenario=ActivityScenario.launch(new Intent(app,AddBookActivity.class))){
            scenario.onActivity(activity->preview(activity,false));assertTrue(started.await(2,TimeUnit.SECONDS));
            scenario.onActivity(activity->{assertFalse((Boolean)field(activity,"busy"));View root=dialog();assertNotNull(text(root,"Найденная книга"));assertNotNull(text(root,"Найденный автор"));assertTrue(text(root,"Да, использовать").isEnabled());
                Bitmap shot=Bitmap.createBitmap(root.getWidth(),root.getHeight(),Bitmap.Config.ARGB_8888);root.draw(new Canvas(shot));try(FileOutputStream output=new FileOutputStream(new File(app.getCacheDir(),"search-preview.jpg"))){shot.compress(Bitmap.CompressFormat.JPEG,90,output);}catch(IOException e){throw new AssertionError(e);}finally{shot.recycle();}
                text(root,"Назад").performClick();
            });assertTrue(cancelled.await(2,TimeUnit.SECONDS));settle(app);
            scenario.onActivity(activity->{assertEquals("Мой черновик",((EditText)field(activity,"title")).getText().toString());assertFalse(activity.isFinishing());assertNull(field(activity,"draftCoverPath"));});
        }finally{transport.set(null,original);}
    }
    @Test public void applyingMetadataDoesNotWaitForCoverOrSaveTheBook()throws Exception{
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT>=29);LibraryApp app=app();Field transport=transport();Object original=transport.get(null);CountDownLatch started=new CountDownLatch(1),cancelled=new CountDownLatch(1);
        transport.set(null,(BookLookup.Transport)(url,limit)->{started.countDown();try{new CountDownLatch(1).await(5,TimeUnit.SECONDS);throw new IOException("slow");}catch(InterruptedException e){cancelled.countDown();throw new InterruptedIOException();}});
        try(ActivityScenario<AddBookActivity> scenario=ActivityScenario.launch(new Intent(app,AddBookActivity.class))){
            scenario.onActivity(activity->preview(activity,false));assertTrue(started.await(2,TimeUnit.SECONDS));scenario.onActivity(activity->text(dialog(),"Да, использовать").performClick());assertTrue(cancelled.await(2,TimeUnit.SECONDS));settle(app);
            String[] id={null};scenario.onActivity(activity->{assertEquals("Найденная книга",field(activity,"draftTitle"));assertEquals("Найденный автор",field(activity,"draftAuthor"));assertNull(field(activity,"draftCoverPath"));id[0]=(String)field(activity,"isbn");});assertNull(app.io.submit(()->app.store.find(id[0])).get());
        }finally{transport.set(null,original);}
    }
    @Test public void coverCannotBeAppliedUntilImageIsDecoded()throws Exception{
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT>=29);LibraryApp app=app();Field transport=transport();Object original=transport.get(null);CountDownLatch started=new CountDownLatch(1),release=new CountDownLatch(1);
        Bitmap bitmap=Bitmap.createBitmap(8,12,Bitmap.Config.ARGB_8888);bitmap.eraseColor(Color.RED);ByteArrayOutputStream bytes=new ByteArrayOutputStream();bitmap.compress(Bitmap.CompressFormat.PNG,100,bytes);bitmap.recycle();
        transport.set(null,(BookLookup.Transport)(url,limit)->{started.countDown();try{release.await(5,TimeUnit.SECONDS);}catch(InterruptedException e){throw new InterruptedIOException();}return bytes.toByteArray();});
        try(ActivityScenario<AddBookActivity> scenario=ActivityScenario.launch(new Intent(app,AddBookActivity.class))){
            scenario.onActivity(activity->preview(activity,true));assertTrue(started.await(2,TimeUnit.SECONDS));Future<?>[] task={null};scenario.onActivity(activity->{assertFalse(text(dialog(),"Использовать обложку").isEnabled());task[0]=(Future<?>)field(activity,"networkTask");});release.countDown();task[0].get(5,TimeUnit.SECONDS);settle(app);
            scenario.onActivity(activity->{assertTrue(text(dialog(),"Использовать обложку").isEnabled());text(dialog(),"Использовать обложку").performClick();});settle(app);
            scenario.onActivity(activity->{assertNotNull(field(activity,"draftCoverPath"));assertEquals("Мой черновик",field(activity,"draftTitle"));});
        }finally{release.countDown();transport.set(null,original);}
    }
}
