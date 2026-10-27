package ru.homebooks.library;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.io.*;
import java.lang.reflect.Field;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

/** Runs only in the isolated testbed and creates temporary covers, never library records. */
public class CoverEditorTest {
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private LibraryApp app() {
        LibraryApp app = (LibraryApp) instrumentation.getTargetContext().getApplicationContext();
        assertEquals("ru.homebooks.library.testbed",app.getPackageName());
        return app;
    }
    private File input() throws Exception {
        File file = File.createTempFile("cover-editor-check-", ".jpg", app().getCacheDir());
        try(InputStream in=instrumentation.getContext().getAssets().open("mockup-covers/wolf.jpg");OutputStream out=new FileOutputStream(file)) {
            byte[] buffer=new byte[4096];int count;while((count=in.read(buffer))!=-1)out.write(buffer,0,count);
        }
        return file;
    }
    private Intent intent(File source) {return new Intent(app(),CoverEditActivity.class).putExtra("imagePath",source.getAbsolutePath()).putExtra("bookId","test-cover-id");}
    private Object get(Object target,String name) {
        try {Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);}
        catch(Exception e) {throw new AssertionError(e);}
    }
    private CoverGeometry geometry(CoverEditActivity activity,String field) {return (CoverGeometry)get(activity,field);}
    private CoverEditSession session(CoverEditActivity activity) {return (CoverEditSession)get(activity,"session");}
    private void ready(ActivityScenario<CoverEditActivity> scenario) throws Exception {
        AtomicBoolean ready=new AtomicBoolean();long end=System.currentTimeMillis()+8000;
        while(System.currentTimeMillis()<end) {scenario.onActivity(a->ready.set(session(a).source!=null&&!session(a).busy));if(ready.get()){instrumentation.waitForIdleSync();return;}Thread.sleep(25);}
        fail("Cover editor did not load");
    }
    private View find(View view,String text) {
        if(view instanceof TextView&&text.contentEquals(((TextView)view).getText()))return view;
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++){View found=find(((ViewGroup)view).getChildAt(i),text);if(found!=null)return found;}
        return null;
    }
    private void click(ActivityScenario<CoverEditActivity> scenario,String label) {
        scenario.onActivity(a->{View button=find(a.getWindow().getDecorView(),label);assertNotNull(label,button);assertTrue(label,button.isEnabled());assertTrue(button.performClick());});
        instrumentation.waitForIdleSync();
    }
    @Test public void cropCancellationAndResetKeepSourceAndUseFullWidth() throws Exception {
        File source=input();
        try(ActivityScenario<CoverEditActivity> scenario=ActivityScenario.launch(intent(source))) {
            ready(scenario);click(scenario,"Обрезать");click(scenario,"1:1");click(scenario,"Отмена");
            scenario.onActivity(a->assertTrue(geometry(a,"geometry").isFullImage()));
            click(scenario,"Обрезать");click(scenario,"1:1");click(scenario,"Применить");click(scenario,"Тёплый");
            scenario.onActivity(a->{assertEquals(1,geometry(a,"geometry").aspect,0);assertEquals(CoverAdjustments.WARM,get(a,"filter"));});
            click(scenario,"Сбросить изменения");
            scenario.onActivity(a->{assertTrue(geometry(a,"geometry").isFullImage());assertEquals(0,get(a,"filter"));View reset=find(a.getWindow().getDecorView(),"Сбросить изменения");View parent=(View)reset.getParent();assertEquals(parent.getWidth()-parent.getPaddingLeft()-parent.getPaddingRight(),reset.getWidth());assertFalse(session(a).source.isRecycled());});
        }
        assertFalse("Cancelled source must be removed",source.exists());
    }
    @Test public void cropDraftAndViewportSurviveRecreationWithoutApplying() throws Exception {
        File source=input();
        try(ActivityScenario<CoverEditActivity> scenario=ActivityScenario.launch(intent(source))) {
            ready(scenario);click(scenario,"Обрезать");click(scenario,"Четыре угла");
            scenario.onActivity(a->{CoverCropView view=(CoverCropView)get(a,"cropView");geometry(a,"cropDraft").moveHandle(0,.12f,.08f,284f/430,.01f,.01f);view.geometryChanged(false);view.setZoom(2);});
            scenario.recreate();ready(scenario);
            scenario.onActivity(a->{assertTrue((Boolean)get(a,"cropping"));assertEquals(.12f,geometry(a,"cropDraft").points[0],.0001f);assertEquals(CoverGeometry.CORNERS,geometry(a,"cropDraft").mode);assertEquals(2,((CoverCropView)get(a,"cropView")).getZoom(),0);assertTrue(geometry(a,"geometry").isFullImage());});
            click(scenario,"Применить");scenario.recreate();ready(scenario);
            scenario.onActivity(a->{assertFalse((Boolean)get(a,"cropping"));assertEquals(.12f,geometry(a,"geometry").points[0],.0001f);});
        }
        assertFalse(source.exists());
    }
    @Test public void saveSurvivesRecreationAndReturnsFilteredDraftWithoutTouchingLibrary() throws Exception {
        File source=input();CountDownLatch blocked=new CountDownLatch(1),release=new CountDownLatch(1);
        File[] result={null};
        try(ActivityScenario<CoverEditActivity> scenario=ActivityScenario.launchActivityForResult(intent(source))) {
            ready(scenario);click(scenario,"Ч/б");click(scenario,"Повернуть");
            app().io.execute(()->{blocked.countDown();try{release.await(15,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}});
            assertTrue(blocked.await(2,TimeUnit.SECONDS));click(scenario,"Готово");
            scenario.onActivity(a->{assertTrue(session(a).busy);assertFalse(find(a.getWindow().getDecorView(),"Отмена").isEnabled());a.getOnBackPressedDispatcher().onBackPressed();assertFalse(a.isFinishing());});
            scenario.recreate();
            scenario.onActivity(a->{assertTrue(session(a).busy);assertFalse(session(a).source.isRecycled());});
            release.countDown();
            long end=System.currentTimeMillis()+8000;
            while(scenario.getState()!=Lifecycle.State.DESTROYED&&System.currentTimeMillis()<end)Thread.sleep(25);
            Instrumentation.ActivityResult returned=scenario.getResult();
            assertEquals(Activity.RESULT_OK,returned.getResultCode());assertEquals("test-cover-id",returned.getResultData().getStringExtra("bookId"));
            result[0]=new File(returned.getResultData().getStringExtra("coverPath"));assertTrue(result[0].isFile());
            Bitmap image=BitmapFactory.decodeFile(result[0].getAbsolutePath());assertEquals(430,image.getWidth());assertEquals(284,image.getHeight());
            int pixel=image.getPixel(200,140);assertEquals(Color.red(pixel),Color.green(pixel),3);assertEquals(Color.green(pixel),Color.blue(pixel),3);image.recycle();
        } finally {release.countDown();if(result[0]!=null)result[0].delete();}
        assertFalse(source.exists());
    }
    @Test public void layoutAndScreenshots() throws Exception {
        File source=input();
        try(ActivityScenario<CoverEditActivity> scenario=ActivityScenario.launch(intent(source))) {
            ready(scenario);capture(scenario,"editor");click(scenario,"Обрезать");capture(scenario,"free");click(scenario,"Четыре угла");capture(scenario,"corners");
            scenario.onActivity(a->{CoverCropView view=(CoverCropView)get(a,"cropView");view.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT,new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT));assertTrue(geometry(a,"cropDraft").points[0]>0);});
        }
    }
    private void capture(ActivityScenario<CoverEditActivity> scenario,String name) throws Exception {
        instrumentation.waitForIdleSync();
        Thread.sleep(250);
        File output=new File(app().getCacheDir(),"cover-editor-review");assertTrue(output.isDirectory()||output.mkdirs());
        Bitmap[] frame={null};String[] suffix={null};
        scenario.onActivity(a->{View root=a.getWindow().getDecorView();audit(root);View done=find(root,name.equals("editor")?"Готово":"Применить");Rect visible=new Rect();int[] position=new int[2];done.getLocationOnScreen(position);assertTrue("Footer outside screen: "+name+" y="+position[1]+" height="+done.getHeight()+" root="+root.getHeight(),done.getGlobalVisibleRect(visible));assertEquals("Clipped footer: "+name,done.getHeight(),visible.height());suffix[0]=a.getResources().getConfiguration().fontScale>=1.2f?"large":"normal";});
        Bitmap screenshot=instrumentation.getUiAutomation().takeScreenshot();assertNotNull(screenshot);
        frame[0]=Bitmap.createScaledBitmap(screenshot,720,Math.round(screenshot.getHeight()*720f/screenshot.getWidth()),true);
        if(frame[0]!=screenshot)screenshot.recycle();
        try(OutputStream out=new FileOutputStream(new File(output,name+"-"+suffix[0]+".png"))){assertTrue(frame[0].compress(Bitmap.CompressFormat.PNG,100,out));}finally{frame[0].recycle();}
    }
    private void audit(View view) {
        if(view.getVisibility()!=View.VISIBLE)return;
        if(view instanceof Button||view instanceof ImageButton){assertTrue("Touch target: "+view.getContentDescription(),view.getHeight()>=Ui.dp(app(),48)-1);if(view instanceof Button){TextView text=(TextView)view;android.text.Layout layout=text.getLayout();assertNotNull(layout);for(int i=0;i<layout.getLineCount();i++){assertEquals("Truncated: "+text.getText(),0,layout.getEllipsisCount(i));assertTrue("Text too wide: "+text.getText(),layout.getLineWidth(i)<=text.getWidth()-text.getCompoundPaddingLeft()-text.getCompoundPaddingRight()+2);}}}
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++)audit(((ViewGroup)view).getChildAt(i));
    }
}
