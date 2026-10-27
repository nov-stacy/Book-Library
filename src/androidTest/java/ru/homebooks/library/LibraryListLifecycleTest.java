package ru.homebooks.library;

import android.content.Intent;
import android.widget.EditText;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

public class LibraryListLifecycleTest {
    private static Object get(Object target, String name) {
        try { Field field = target.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(target); }
        catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }
    private static void missingCovers(MainActivity activity) {
        try {
            assertTrue(((android.widget.Button)get(activity,"filterButton")).performClick());
            List<android.view.View> windows=android.view.inspector.WindowInspector.getGlobalWindowViews();
            android.widget.ListView choices=findList(windows.get(windows.size()-1));
            assertNotNull("Filter choices must open",choices);
            choices.performItemClick(null,4,choices.getAdapter().getItemId(4));
            Method refresh = activity.getClass().getDeclaredMethod("refresh"); refresh.setAccessible(true); refresh.invoke(activity);
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }
    private static android.widget.ListView findList(android.view.View root){
        if(root instanceof android.widget.ListView)return (android.widget.ListView)root;
        if(root instanceof android.view.ViewGroup){android.view.ViewGroup group=(android.view.ViewGroup)root;for(int i=0;i<group.getChildCount();i++){android.widget.ListView found=findList(group.getChildAt(i));if(found!=null)return found;}}
        return null;
    }
    @SuppressWarnings("unchecked") private static List<Book> visible(MainActivity activity) {
        return (List<Book>) get(get(activity, "adapter"), "items");
    }
    private static void await(ActivityScenario<MainActivity> scenario, String expected, String excluded) throws Exception {
        AtomicBoolean ready = new AtomicBoolean(); long until = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < until) {
            scenario.onActivity(activity -> {
                List<Book> books = visible(activity);
                ready.set(books.stream().anyMatch(book -> book.id.equals(expected))
                    && books.stream().noneMatch(book -> book.id.equals(excluded)));
            });
            if (ready.get()) return; Thread.sleep(20);
        }
        scenario.onActivity(activity -> fail("Missing-cover filter did not settle: expected="+expected
            +", excluded="+excluded+", query="+((EditText)get(activity,"search")).getText()
            +", flag="+get(activity,"withoutCover")+", covers="+get(activity,"booksWithCovers")
            +", visible="+visible(activity).stream().map(book->book.id+":"+book.title).collect(java.util.stream.Collectors.joining(","))));
    }

    @Test public void missingCoverFilterSurvivesCachedActivityRecreation() throws Exception {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT>=29);
        LibraryApp app = (LibraryApp) InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
        assertEquals("ru.homebooks.library.testbed", app.getPackageName());
        String prefix = "Filter " + UUID.randomUUID();
        Book covered = new Book("", prefix + " A", "", 42), missing = new Book("", prefix + " B", "", 43);
        app.io.submit(() -> { app.store.save(covered); app.store.save(missing); app.store.saveCover(covered.id, new byte[]{1, 2, 3}); return null; }).get();
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(new Intent(app, MainActivity.class))) {
            scenario.onActivity(activity -> { ((EditText) get(activity, "search")).setText(prefix); missingCovers(activity); });
            await(scenario, missing.id, covered.id);
            scenario.recreate(); await(scenario, missing.id, covered.id);
            app.io.submit(() -> { app.store.saveCover(missing.id, new byte[]{4, 5, 6}); return null; }).get();
            scenario.onActivity(LibraryListLifecycleTest::missingCovers);
            AtomicBoolean empty = new AtomicBoolean(); long until = System.currentTimeMillis() + 5000;
            while (System.currentTimeMillis() < until) {
                scenario.onActivity(activity -> empty.set(visible(activity).isEmpty()));
                if (empty.get()) break; Thread.sleep(20);
            }
            assertTrue("Cover-only edits must refresh the filtered list", empty.get());
        } finally { app.io.submit(() -> app.store.delete(Arrays.asList(covered.id, missing.id))).get(); }
    }
}
