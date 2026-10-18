package ru.homebooks.library;

import android.content.Intent;
import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.view.*;
import android.view.inspector.WindowInspector;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** A delayed response must finish before the cover confirmation window opens. */
public class CoverPreviewFlowTest {
    @Test public void newBookWaitsForImageBeforeConfirmation()throws Exception{checkReadyPreview(false);}
    @Test public void editedBookWaitsForImageAndKeepsChangesInDraft()throws Exception{checkReadyPreview(true);}

    private void checkReadyPreview(boolean editing)throws Exception{
        try(Flow flow=new Flow(editing)){
            flow.start();flow.assertLoading();flow.fixture.release.countDown();flow.awaitReady();
            flow.scenario.onActivity(a->{
                View dialog=window("Найденная обложка");assertNotNull(dialog);
                ImageView image=image(dialog);assertNotNull(image);assertTrue(image.getDrawable() instanceof BitmapDrawable);
                assertFalse(((BitmapDrawable)image.getDrawable()).getBitmap().isRecycled());
                View use=text(dialog,"Использовать обложку");assertNotNull(use);assertTrue(use.isEnabled());assertTrue(use.performClick());
            });
            ready(flow.scenario);
            flow.scenario.onActivity(a->{
                assertEquals("Тестовая книга",((EditText)get(a,"title")).getText().toString());
                assertEquals("Тестовый автор",((EditText)get(a,"author")).getText().toString());
                assertEquals("",get(a,"knownIsbn"));
                String path=(String)get(a,"draftCoverPath");assertNotNull(path);assertTrue(new File(path).isFile());
                assertNull(window("Найденная обложка"));
            });
            if(editing){assertEquals("Исходная книга",flow.app.io.submit(()->flow.app.store.find(flow.id).title).get());assertArrayEquals(flow.originalCover,read(flow.app.store.cover(flow.id)));}
            else assertNull(flow.app.io.submit(()->flow.app.store.find(flow.id)).get());
        }
    }

    @Test public void cancellingDelayedPreviewKeepsDraftAndDiscardsLateImage()throws Exception{
        try(Flow flow=new Flow(true)){
            flow.start();flow.assertLoading();
            flow.scenario.onActivity(a->{call(a,"leave");assertFalse((Boolean)get(a,"busy"));assertFalse((Boolean)get(a,"coverSearch"));assertTrue((Boolean)get(a,"editMode"));assertEquals("Тестовая книга",((EditText)get(a,"title")).getText().toString());});
            flow.fixture.release.countDown();networkIdle(flow.app);InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            flow.scenario.onActivity(a->{assertNull(window("Найденная обложка"));assertNull(window("Обложку получить не удалось"));assertNull(get(a,"draftCoverPath"));});
            assertArrayEquals(flow.originalCover,read(flow.app.store.cover(flow.id)));
        }
    }

    @Test public void failedImageDoesNotOpenAnEmptyConfirmationWindow()throws Exception{
        try(Flow flow=new Flow(false)){
            flow.fixture.failPreview=true;flow.start();flow.assertLoading();flow.fixture.release.countDown();flow.awaitReady();
            flow.scenario.onActivity(a->{assertNull(window("Найденная обложка"));View dialog=window("Обложку получить не удалось");assertNotNull(dialog);assertTrue(text(dialog,"Вернуться").performClick());assertEquals("Тестовая книга",((EditText)get(a,"title")).getText().toString());assertNull(get(a,"draftCoverPath"));});
        }
    }

    private static final class Fixture implements BookLookup.Transport {
        final CountDownLatch loading=new CountDownLatch(1),release=new CountDownLatch(1);
        final AtomicInteger imageRequests=new AtomicInteger();
        final byte[] cover=jpeg(Color.BLUE);
        volatile boolean failPreview;
        public byte[] get(String url,int limit)throws IOException{
            if(url.startsWith("https://openlibrary.org/search.json"))return "{\"docs\":[{\"title\":\"Тестовая книга\",\"author_name\":[\"Тестовый автор\"],\"cover_i\":42}]}".getBytes(StandardCharsets.UTF_8);
            if(url.startsWith("https://covers.openlibrary.org/b/id/42-M.jpg")){
                // The first download verifies the search candidate; delay its confirmation preview.
                if(imageRequests.incrementAndGet()>1){loading.countDown();boolean done=false;long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(20);while(!done&&System.nanoTime()<deadline){try{done=release.await(100,TimeUnit.MILLISECONDS);}catch(InterruptedException ignored){/* Simulate a response arriving after cancellation. */}}if(!done)throw new IOException("Fixture timeout");if(failPreview)throw new IOException("Image unavailable");}
                return cover;
            }
            throw new IOException("Offline catalog fixture");
        }
    }

    private static final class Flow implements AutoCloseable {
        final LibraryApp app=(LibraryApp)InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
        final Fixture fixture=new Fixture();final Field transport;final Object originalTransport;
        final byte[] originalCover=jpeg(Color.RED);String id;ActivityScenario<AddBookActivity> scenario;
        Flow(boolean editing)throws Exception{
            org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT>=29);assertEquals("ru.homebooks.library.testbed",app.getPackageName());
            transport=BookLookup.class.getDeclaredField("productionTransport");transport.setAccessible(true);originalTransport=transport.get(null);transport.set(null,fixture);
            Intent intent=new Intent(app,AddBookActivity.class);
            if(editing){Book book=new Book("","Исходная книга","Исходный автор",42);id=book.id;app.io.submit(()->{app.store.save(book);app.store.saveCover(book.id,originalCover);return null;}).get();intent.putExtra("isbn",id);}
            scenario=ActivityScenario.launch(intent);ready(scenario);
            scenario.onActivity(a->{a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);if(editing)call(a,"beginBookEdit");else call(a,"newManualBook",new Class<?>[]{String.class},"");id=(String)get(a,"isbn");((EditText)get(a,"title")).setText("Тестовая книга");((EditText)get(a,"author")).setText("Тестовый автор");});
        }
        void start(){scenario.onActivity(a->call(a,"lookupMissingCover"));}
        void assertLoading()throws Exception{
            assertTrue("Preview download was not started",fixture.loading.await(15,TimeUnit.SECONDS));
            scenario.onActivity(a->{assertTrue((Boolean)get(a,"busy"));assertTrue((Boolean)get(a,"coverSearch"));assertNull(window("Найденная обложка"));assertNull(text(a.getWindow().getDecorView(),"Сохранить книгу"));});
        }
        void awaitReady()throws Exception{ready(scenario);InstrumentationRegistry.getInstrumentation().waitForIdleSync();}
        public void close()throws Exception{fixture.release.countDown();try{if(scenario!=null)scenario.close();networkIdle(app);}finally{transport.set(null,originalTransport);if(id!=null)app.io.submit(()->app.store.delete(Collections.singleton(id))).get();}}
    }

    private static void networkIdle(LibraryApp app)throws Exception{long until=System.currentTimeMillis()+5000;while(System.currentTimeMillis()<until){if(((ThreadPoolExecutor)app.network).getActiveCount()==0)return;Thread.sleep(20);}fail("Network worker did not finish");}
    private static void ready(ActivityScenario<AddBookActivity> scenario)throws Exception{AtomicBoolean ready=new AtomicBoolean();long until=System.currentTimeMillis()+15000;while(System.currentTimeMillis()<until){scenario.onActivity(a->ready.set(!(Boolean)get(a,"busy")));if(ready.get())return;Thread.sleep(20);}fail("Book did not become ready");}
    private static View window(String label){for(View root:WindowInspector.getGlobalWindowViews())if(text(root,label)!=null)return root;return null;}
    private static View text(View root,String label){if(root instanceof TextView&&label.contentEquals(((TextView)root).getText()))return root;if(root instanceof ViewGroup){ViewGroup g=(ViewGroup)root;for(int i=0;i<g.getChildCount();i++){View found=text(g.getChildAt(i),label);if(found!=null)return found;}}return null;}
    private static ImageView image(View root){if(root instanceof ImageView&&root.getContentDescription()!=null&&"Обложка найденной книги".contentEquals(root.getContentDescription()))return (ImageView)root;if(root instanceof ViewGroup){ViewGroup g=(ViewGroup)root;for(int i=0;i<g.getChildCount();i++){ImageView found=image(g.getChildAt(i));if(found!=null)return found;}}return null;}
    private static byte[] jpeg(int color){Bitmap bitmap=Bitmap.createBitmap(100,160,Bitmap.Config.ARGB_8888);bitmap.eraseColor(color);ByteArrayOutputStream out=new ByteArrayOutputStream();bitmap.compress(Bitmap.CompressFormat.JPEG,90,out);bitmap.recycle();return out.toByteArray();}
    private static byte[] read(File file)throws IOException{try(InputStream in=new FileInputStream(file);ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buffer=new byte[4096];int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);return out.toByteArray();}}
    private static Object get(Object target,String name){try{Field field=target.getClass().getDeclaredField(name);field.setAccessible(true);return field.get(target);}catch(Exception e){throw new AssertionError(e);}}
    private static void call(Object target,String name){call(target,name,new Class<?>[0]);}
    private static void call(Object target,String name,Class<?>[] types,Object...args){try{Method method=target.getClass().getDeclaredMethod(name,types);method.setAccessible(true);method.invoke(target,args);}catch(Exception e){throw new AssertionError(e);}}
}
