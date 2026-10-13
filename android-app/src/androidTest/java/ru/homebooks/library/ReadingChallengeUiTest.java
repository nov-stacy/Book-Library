package ru.homebooks.library;

import android.content.Intent;
import android.os.Build;
import android.view.*;
import android.view.inspector.WindowInspector;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.*;
import java.lang.reflect.*;
import java.util.*;
import static org.junit.Assert.*;

public class ReadingChallengeUiTest {
    private static View text(View root,String value){
        if(root instanceof TextView&&value.contentEquals(((TextView)root).getText()))return root;
        if(root instanceof ViewGroup){ViewGroup group=(ViewGroup)root;for(int i=0;i<group.getChildCount();i++){View found=text(group.getChildAt(i),value);if(found!=null)return found;}}
        return null;
    }
    private static View description(View root,String value){
        if(value.contentEquals(root.getContentDescription()==null?"":root.getContentDescription()))return root;
        if(root instanceof ViewGroup){ViewGroup group=(ViewGroup)root;for(int i=0;i<group.getChildCount();i++){View found=description(group.getChildAt(i),value);if(found!=null)return found;}}
        return null;
    }
    private static EditText input(View root){
        if(root instanceof EditText)return (EditText)root;
        if(root instanceof ViewGroup){ViewGroup group=(ViewGroup)root;for(int i=0;i<group.getChildCount();i++){EditText found=input(group.getChildAt(i));if(found!=null)return found;}}
        return null;
    }
    private static View dialog(){List<View> windows=WindowInspector.getGlobalWindowViews();return windows.get(windows.size()-1);}
    private static void settle(LibraryApp app)throws Exception{
        app.io.submit(()->{}).get();InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        app.io.submit(()->{}).get();InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    @Test public void createsEditsAndDeletesGoalThroughTheSameControls()throws Exception{
        Assume.assumeTrue(Build.VERSION.SDK_INT>=29);
        LibraryApp app=(LibraryApp)InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
        assertEquals("ru.homebooks.library.testbed",app.getPackageName());
        int year=2170;Integer previous=app.io.submit(()->app.store.readingChallenge(year)).get();
        app.io.submit(()->app.store.deleteReadingChallenge(year)).get();
        try(ActivityScenario<ReadingStatsActivity> scenario=ActivityScenario.launch(new Intent(app,ReadingStatsActivity.class))){
            settle(app);
            scenario.onActivity(activity->{try{
                Field selected=ReadingStatsActivity.class.getDeclaredField("selectedYear");selected.setAccessible(true);selected.setInt(activity,year);
                Method render=ReadingStatsActivity.class.getDeclaredMethod("render",boolean.class);render.setAccessible(true);render.invoke(activity,false);
                View create=text(activity.getWindow().getDecorView(),"Создать челлендж");assertNotNull(create);create.performClick();
                input(dialog()).setText("12");text(dialog(),"Сохранить").performClick();
            }catch(ReflectiveOperationException error){throw new AssertionError(error);}});
            settle(app);assertEquals(Integer.valueOf(12),app.io.submit(()->app.store.readingChallenge(year)).get());
            scenario.onActivity(activity->{
                View edit=description(activity.getWindow().getDecorView(),"Изменить цель на "+year);assertNotNull(edit);edit.performClick();
                input(dialog()).setText("9");text(dialog(),"Сохранить").performClick();
            });
            settle(app);assertEquals(Integer.valueOf(9),app.io.submit(()->app.store.readingChallenge(year)).get());
            scenario.onActivity(activity->{
                description(activity.getWindow().getDecorView(),"Изменить цель на "+year).performClick();text(dialog(),"Удалить цель").performClick();
            });
            settle(app);assertNull(app.io.submit(()->app.store.readingChallenge(year)).get());
            scenario.onActivity(activity->assertNotNull(text(activity.getWindow().getDecorView(),"Создать челлендж")));
        }finally{app.io.submit(()->{if(previous==null)app.store.deleteReadingChallenge(year);else app.store.setReadingChallenge(year,previous);}).get();}
    }
}
