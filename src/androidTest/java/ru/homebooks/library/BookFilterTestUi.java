package ru.homebooks.library;

import android.app.Instrumentation;
import android.view.*;
import android.widget.*;
import java.lang.reflect.Field;
import java.util.List;
import static org.junit.Assert.*;

/** Helpers shared by the filter behavior and visual regression checks (QA only). */
final class BookFilterTestUi {
    static View dialog() {
        List<View> windows=android.view.inspector.WindowInspector.getGlobalWindowViews();
        return windows.get(windows.size()-1);
    }
    static View text(View root,String label) {
        if(root instanceof TextView&&label.contentEquals(((TextView)root).getText())){
            View ancestor=root;boolean summary=false;
            while(ancestor.getParent() instanceof View){ancestor=(View)ancestor.getParent();if(String.valueOf(ancestor.getTag()).startsWith("filter-group-")){summary=true;break;}}
            if(!summary)return root;
        }
        if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++){
            View result=text(((ViewGroup)root).getChildAt(i),label);if(result!=null)return result;
        }
        return null;
    }
    static Button prefix(View root,String label) {
        if(root instanceof Button&&((Button)root).getText().toString().startsWith(label))return (Button)root;
        if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++){
            Button result=prefix(((ViewGroup)root).getChildAt(i),label);if(result!=null)return result;
        }
        return null;
    }
    static void open(MainActivity activity) {
        try{Field field=MainActivity.class.getDeclaredField("filterButton");field.setAccessible(true);assertTrue(((Button)field.get(activity)).performClick());}
        catch(ReflectiveOperationException error){throw new AssertionError(error);}
    }
    static void section(String name) {
        String key = switch (name) {
            case "Тематики" -> "topics";
            case "Язык книги" -> "languages";
            case "Статус чтения" -> "statuses";
            default -> throw new AssertionError("Unknown filter section: " + name);
        };
        View header = dialog().findViewWithTag("filter-group-" + key);
        assertNotNull(header);
        ViewGroup parent=(ViewGroup)header.getParent();View body=parent.getChildAt(parent.indexOfChild(header)+1);
        if(body.getVisibility()!=View.VISIBLE)assertTrue(header.performClick());
    }
    static void choose(String label) {
        View choice=prefix(dialog(),label);
        if(!(choice instanceof Button)||!label.contentEquals(((Button)choice).getText()))choice=text(dialog(),label);
        assertNotNull("Missing choice: "+label,choice);
        if(choice instanceof CheckBox){boolean before=((CheckBox)choice).isChecked();choice.performClick();assertNotEquals(before,((CheckBox)choice).isChecked());}
        else {while(!choice.isClickable()&&choice.getParent() instanceof View)choice=(View)choice.getParent();assertTrue(choice.performClick());}
    }
    static void apply(Instrumentation instrumentation,LibraryApp app)throws Exception {
        app.filtering.submit(()->{}).get();
        instrumentation.runOnMainSync(()->{
            Button apply=prefix(dialog(),"Показать книги · ");assertNotNull("Preview did not finish",apply);
            assertTrue(apply.isEnabled());assertTrue(apply.performClick());
        });
        app.filtering.submit(()->{}).get();instrumentation.waitForIdleSync();
    }
}
