package ru.homebooks.library;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.barcode.*;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.common.InputImage;
import org.junit.Test;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

public class IssnScanTest {
    private final Instrumentation runner=InstrumentationRegistry.getInstrumentation();
    private LibraryApp app(){LibraryApp a=(LibraryApp)runner.getTargetContext().getApplicationContext();assertEquals("ru.homebooks.library.testbed",a.getPackageName());return a;}
    private static Object get(Object target,String name){try{Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);}catch(Exception e){throw new AssertionError(e);}}
    private static Object call(Object target,String name,Class<?>[] types,Object... args){try{Method m=target.getClass().getDeclaredMethod(name,types);m.setAccessible(true);return m.invoke(target,args);}catch(Exception e){throw new AssertionError(e);}}
    private static void call(Object target,String name){call(target,name,new Class<?>[0]);}
    private static View top(){List<View> views=android.view.inspector.WindowInspector.getGlobalWindowViews();return views.get(views.size()-1);}
    private static TextView text(View v,String value){if(v instanceof TextView&&((TextView)v).getText().toString().equals(value))return (TextView)v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){TextView found=text(((ViewGroup)v).getChildAt(i),value);if(found!=null)return found;}return null;}
    private static EditText input(View v){if(v instanceof EditText)return (EditText)v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){EditText found=input(((ViewGroup)v).getChildAt(i));if(found!=null)return found;}return null;}
    private static void click(String value){TextView v=text(top(),value);assertNotNull(value,v);assertTrue(v.performClick());}
    private void grantCamera()throws Exception{
        try(ParcelFileDescriptor p=runner.getUiAutomation().executeShellCommand("pm grant ru.homebooks.library.testbed android.permission.CAMERA");InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(p)){while(in.read()!=-1){}}
    }
    private ScanActivity scanner()throws Exception{
        Instrumentation.ActivityMonitor monitor=runner.addMonitor(ScanActivity.class.getName(),null,false);
        ScanActivity activity=(ScanActivity)runner.waitForMonitorWithTimeout(monitor,5000);runner.removeMonitor(monitor);assertNotNull(activity);return activity;
    }
    private void deliver(ScanActivity activity,String raw){runner.runOnMainSync(()->assertEquals(Boolean.TRUE,call(activity,"deliverBarcode",new Class<?>[]{String.class},raw)));runner.waitForIdleSync();}
    private static void awaitReady(ActivityScenario<AddBookActivity> scenario)throws Exception{
        AtomicBoolean ready=new AtomicBoolean();long until=SystemClock.uptimeMillis()+8000;
        while(SystemClock.uptimeMillis()<until){scenario.onActivity(a->ready.set(!Boolean.TRUE.equals(get(a,"busy"))));if(ready.get())return;SystemClock.sleep(25);}fail("Card busy");
    }

    @Test public void actualMlKitDecoderReadsIssnEan13Fixture()throws Exception{
        Bitmap bitmap;try(InputStream in=runner.getContext().getAssets().open("issn-ean13.png")){bitmap=BitmapFactory.decodeStream(in);}
        assertNotNull(bitmap);BarcodeScanner scanner=BarcodeScanning.getClient(new BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_EAN_13).build());
        try{List<Barcode> codes=Tasks.await(scanner.process(InputImage.fromBitmap(bitmap,0)),15,TimeUnit.SECONDS);assertFalse(codes.isEmpty());assertEquals("9772434561006",codes.get(0).getRawValue());assertEquals("2434-561X",Issn.fromEan13(codes.get(0).getRawValue()));}
        finally{scanner.close();bitmap.recycle();}
    }

    @Test public void continuousScannerMakesDistinctCardsForTheSameIssnAndReceiptsOpenById()throws Exception{
        LibraryApp app=app();grantCamera();List<String> ids=new ArrayList<>();List<Activity> screens=new ArrayList<>();
        try(ActivityScenario<AddBookActivity> scenario=ActivityScenario.launch(new Intent(app,AddBookActivity.class))){
            scenario.onActivity(a->call(a,"startScan"));ScanActivity scan=scanner();screens.add(scan);
            for(int issue=1;issue<=2;issue++){
                deliver(scan,"9772049363002");awaitReady(scenario);
                String name="Сканированный выпуск "+issue;String[] key={null};
                scenario.onActivity(a->{assertEquals("2049-3630",get(a,"knownIssn"));assertEquals("",get(a,"knownIsbn"));assertEquals(Boolean.FALSE,get(a,"editing"));assertEquals(Boolean.TRUE,get(a,"continuous"));assertEquals("",get(a,"issueNumber"));key[0]=(String)get(a,"isbn");((EditText)get(a,"title")).setText(name);call(a,"save");});
                ids.add(key[0]);scan=scanner();screens.add(scan);
                assertEquals(key[0],scan.getIntent().getStringExtra("skipIsbn"));assertFalse(scan.getIntent().getBooleanExtra("alreadySaved",false));
                Book book=app.io.submit(()->app.store.find(key[0])).get();assertNotNull(book);assertEquals("2049-3630",book.issn);assertEquals("",book.isbn);
            }
            assertNotEquals(ids.get(0),ids.get(1));
            Instrumentation.ActivityMonitor monitor=runner.addMonitor(AddBookActivity.class.getName(),null,false);ScanActivity last=scan;
            long until=SystemClock.uptimeMillis()+5000;AtomicBoolean clickable=new AtomicBoolean();
            while(SystemClock.uptimeMillis()<until){runner.runOnMainSync(()->{View notice=findNotice(last.getWindow().getDecorView());clickable.set(notice!=null&&notice.isClickable());});if(clickable.get())break;SystemClock.sleep(25);}
            assertTrue(clickable.get());runner.runOnMainSync(()->findNotice(last.getWindow().getDecorView()).performClick());
            Activity card=runner.waitForMonitorWithTimeout(monitor,5000);runner.removeMonitor(monitor);assertNotNull(card);screens.add(card);assertEquals(ids.get(1),card.getIntent().getStringExtra("isbn"));
        }finally{runner.runOnMainSync(()->{for(Activity activity:screens)if(!activity.isDestroyed())activity.finish();});app.io.submit(()->app.store.delete(ids)).get();}
    }
    private static View findNotice(View v){if(v instanceof BookNotice)return v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View found=findNotice(((ViewGroup)v).getChildAt(i));if(found!=null)return found;}return null;}

    @Test public void propertyScanCanCancelRotateAndFillIssnWithoutChangingIsbn()throws Exception{
        LibraryApp app=app();grantCamera();String id=Book.newLocalId();app.io.submit(()->app.store.save(new Book(id,"9780306406157","Книга","",42,ReadingStatus.NONE,BookLocation.HOME,""))).get();List<Activity> screens=new ArrayList<>();
        try(ActivityScenario<AddBookActivity> scenario=ActivityScenario.launch(new Intent(app,AddBookActivity.class).putExtra("isbn",id))){
            awaitReady(scenario);scenario.onActivity(a->{call(a,"beginBookEdit");call(a,"editIssn");input(top()).setText("2434561x");click("Сканировать ISSN");});
            ScanActivity first=scanner();screens.add(first);assertEquals("issn",first.getIntent().getStringExtra("identifierType"));
            Instrumentation.ActivityMonitor rotatedMonitor=runner.addMonitor(ScanActivity.class.getName(),null,false);
            runner.runOnMainSync(()->first.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
            ScanActivity rotated=(ScanActivity)runner.waitForMonitorWithTimeout(rotatedMonitor,5000);runner.removeMonitor(rotatedMonitor);assertNotNull("Scanner recreated after rotation",rotated);screens.add(rotated);
            runner.runOnMainSync(rotated::finish);runner.waitForIdleSync();awaitReady(scenario);
            scenario.onActivity(a->{assertEquals("2434561x",input(top()).getText().toString());click("Сканировать ISSN");});
            ScanActivity next=scanner();screens.add(next);
            runner.runOnMainSync(()->{assertEquals(Boolean.FALSE,call(next,"deliverBarcode",new Class<?>[]{String.class},"9780306406157"));assertEquals(Boolean.FALSE,call(next,"deliverBarcode",new Class<?>[]{String.class},"9772049363003"));});
            deliver(next,"9772049363002");awaitReady(scenario);
            screenshot(app);
            scenario.onActivity(a->{assertEquals("2049-3630",input(top()).getText().toString());click("Сохранить");call(a,"save");});awaitReady(scenario);
            Book book=app.io.submit(()->app.store.find(id)).get();assertEquals("9780306406157",book.isbn);assertEquals("2049-3630",book.issn);
        }finally{runner.runOnMainSync(()->{for(Activity activity:screens)if(!activity.isDestroyed())activity.finish();});app.io.submit(()->app.store.delete(Collections.singleton(id))).get();}
    }
    @Test public void isbnOnlyScannerRejectsIssnAndNoLookupEntryAcceptsIt()throws Exception{
        LibraryApp app=app();grantCamera();List<Activity> screens=new ArrayList<>();
        try(ActivityScenario<AddBookActivity> scenario=ActivityScenario.launch(new Intent(app,AddBookActivity.class).putExtra("bookKindId",BookKind.ZINE.id))){
            scenario.onActivity(a->click("Сканировать ISBN или ISSN без поиска"));ScanActivity scan=scanner();screens.add(scan);deliver(scan,"9772434561006");awaitReady(scenario);
            scenario.onActivity(a->{assertEquals("2434-561X",get(a,"knownIssn"));assertEquals(Boolean.FALSE,get(a,"continuous"));assertEquals(Boolean.FALSE,get(a,"busy"));assertEquals(BookKind.ZINE,get(a,"kind"));call(a,"editIsbn");click("Сканировать ISBN");});
            ScanActivity isbn=scanner();screens.add(isbn);assertEquals("isbn",isbn.getIntent().getStringExtra("identifierType"));runner.runOnMainSync(()->assertEquals(Boolean.FALSE,call(isbn,"deliverBarcode",new Class<?>[]{String.class},"9772434561006")));deliver(isbn,"9780306406157");awaitReady(scenario);
            scenario.onActivity(a->{assertEquals("9780306406157",input(top()).getText().toString());click("Отмена");});
        }finally{runner.runOnMainSync(()->{for(Activity activity:screens)if(!activity.isDestroyed())activity.finish();});}
    }
    private void screenshot(LibraryApp app)throws Exception{
        if(!"true".equals(InstrumentationRegistry.getArguments().getString("issnScanDemo")))return;
        runner.waitForIdleSync();SystemClock.sleep(300);
        File dir=new File(app.getExternalFilesDir(null),"issn-scan-demo");assertTrue(dir.isDirectory()||dir.mkdirs());
        Bitmap image=runner.getUiAutomation().takeScreenshot();assertNotNull(image);
        try(OutputStream out=new FileOutputStream(new File(dir,"scanned-issn.png"))){assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,out));}finally{image.recycle();}
    }
}
