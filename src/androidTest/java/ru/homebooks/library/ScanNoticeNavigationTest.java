package ru.homebooks.library;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.activity.ComponentActivity;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

public class ScanNoticeNavigationTest {
    private final Instrumentation instrumentation=InstrumentationRegistry.getInstrumentation();
    private final List<Activity> activities=new ArrayList<>();
    private LibraryApp app(){
        LibraryApp app=(LibraryApp)instrumentation.getTargetContext().getApplicationContext();
        assertEquals("ru.homebooks.library.testbed",app.getPackageName());return app;
    }

    @Test public void duplicateWithMissingCorruptOrValidCoverOpensCardOnlyOnTap()throws Exception{
        LibraryApp app=app();
        String isbn=randomIsbn(),id=Book.newLocalId();
        String otherIsbn=randomIsbn();
        assertNull(app.store.find(isbn));assertNull(app.store.findByIsbn(isbn));
        // A book can retain its old ISBN as its stable ID after the ISBN is edited.
        app.io.submit(()->{
            app.store.save(new Book(isbn,otherIsbn,"Другая книга","",1,ReadingStatus.NONE,BookLocation.HOME,""));
            app.store.save(new Book(id,isbn,"Книга для проверки плашки","Автор",42,ReadingStatus.READ,BookLocation.PARENTS,"2025-03-12"));
        }).get();
        Instrumentation.ActivityMonitor scannerMonitor=null;
        Instrumentation.ActivityMonitor cardMonitor=null;
        try{
            for(int coverState=0;coverState<3;coverState++){
                if(coverState==1)app.store.saveCover(id,new byte[]{1,2,3});
                if(coverState==2){
                    Bitmap bitmap=Bitmap.createBitmap(50,80,Bitmap.Config.ARGB_8888);bitmap.eraseColor(Color.BLUE);
                    ByteArrayOutputStream out=new ByteArrayOutputStream();bitmap.compress(Bitmap.CompressFormat.JPEG,90,out);bitmap.recycle();app.store.saveCover(id,out.toByteArray());
                }
                byte[] before=app.store.cover(id).exists()?java.nio.file.Files.readAllBytes(app.store.cover(id).toPath()):null;
                AddBookActivity host=(AddBookActivity)instrumentation.startActivitySync(new Intent(app,AddBookActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_MULTIPLE_TASK));activities.add(host);
                scannerMonitor=instrumentation.addMonitor(ScanActivity.class.getName(),null,false);
                instrumentation.runOnMainSync(()->{
                    set(host,"continuous",true);set(host,"lookupEntry",true);
                    invoke(host,"openIsbn",new Class[]{String.class},isbn);
                });
                ScanActivity scanner=(ScanActivity)instrumentation.waitForMonitorWithTimeout(scannerMonitor,5000);scannerMonitor=null;assertNotNull("Duplicate should return directly to scanning",scanner);activities.add(scanner);settle(app);
                assertTrue(scanner.getIntent().getBooleanExtra("alreadySaved",false));
                assertEquals("Книга для проверки плашки",scanner.getIntent().getStringExtra("savedTitle"));
                for(int visit=0;visit<2;visit++){
                    cardMonitor=instrumentation.addMonitor(AddBookActivity.class.getName(),null,false);
                    instrumentation.runOnMainSync(()->{
                        View notice=findNotice(scanner.getWindow().getDecorView());assertNotNull(notice);assertTrue(notice.isFocusable());assertTrue(notice.performClick());
                        assertTrue(((AtomicBoolean)get(scanner,"delivered")).get());
                    });
                    AddBookActivity card=(AddBookActivity)instrumentation.waitForMonitorWithTimeout(cardMonitor,5000);cardMonitor=null;assertNotNull("Card should open on visit "+visit+", cover state "+coverState,card);activities.add(card);settle(app);
                    assertEquals(id,card.getIntent().getStringExtra("isbn"));
                    instrumentation.runOnMainSync(()->{
                        assertNotNull(text(card.getWindow().getDecorView(),"О книге"));
                        assertNotNull(text(card.getWindow().getDecorView(),"Книга для проверки плашки"));
                        ((ComponentActivity)card).getOnBackPressedDispatcher().onBackPressed();
                    });
                    long until=SystemClock.uptimeMillis()+5000;
                    while(((AtomicBoolean)get(scanner,"delivered")).get()&&SystemClock.uptimeMillis()<until)SystemClock.sleep(25);
                    assertFalse("Scanning must resume after leaving the card",((AtomicBoolean)get(scanner,"delivered")).get());
                    assertFalse(scanner.isFinishing());
                }
                Book saved=app.store.find(id);assertEquals("Книга для проверки плашки",saved.title);assertEquals(ReadingStatus.READ,saved.status);assertEquals(BookLocation.PARENTS,saved.location);assertEquals("2025-03-12",saved.readOn);
                if(before==null)assertFalse(app.store.cover(id).exists());else assertArrayEquals(before,java.nio.file.Files.readAllBytes(app.store.cover(id).toPath()));
                instrumentation.runOnMainSync(()->{scanner.finish();host.finish();});settle(app);
            }
        }finally{
            if(scannerMonitor!=null)instrumentation.removeMonitor(scannerMonitor);if(cardMonitor!=null)instrumentation.removeMonitor(cardMonitor);
            instrumentation.runOnMainSync(()->{for(Activity activity:activities)if(!activity.isDestroyed())activity.finish();});settle(app);
            app.io.submit(()->app.store.delete(Arrays.asList(id,isbn))).get();
        }
    }

    private void settle(LibraryApp app)throws Exception{
        for(int i=0;i<4;i++){app.io.submit(()->{}).get();instrumentation.waitForIdleSync();}
    }
    private static String randomIsbn(){
        String prefix="978"+String.format(java.util.Locale.ROOT,"%09d",new java.util.Random().nextInt(1000000000));int sum=0;
        for(int i=0;i<12;i++)sum+=(prefix.charAt(i)-'0')*(i%2==0?1:3);
        return prefix+(10-sum%10)%10;
    }
    private static View findNotice(View root){
        if(root instanceof BookNotice)return root;
        if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++){View found=findNotice(((ViewGroup)root).getChildAt(i));if(found!=null)return found;}
        return null;
    }
    private static View text(View root,String value){
        if(root instanceof TextView&&value.contentEquals(((TextView)root).getText()))return root;
        if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++){View found=text(((ViewGroup)root).getChildAt(i),value);if(found!=null)return found;}
        return null;
    }
    private static Object get(Object target,String name){try{Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);}catch(Exception e){throw new AssertionError(e);}}
    private static void set(Object target,String name,Object value){try{Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);f.set(target,value);}catch(Exception e){throw new AssertionError(e);}}
    private static void invoke(Object target,String name,Class[] types,Object... args){try{Method m=target.getClass().getDeclaredMethod(name,types);m.setAccessible(true);m.invoke(target,args);}catch(Exception e){throw new AssertionError(e);}}
}
