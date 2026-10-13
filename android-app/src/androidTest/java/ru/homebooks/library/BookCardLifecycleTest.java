package ru.homebooks.library;

import android.content.Intent;
import android.widget.EditText;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

public class BookCardLifecycleTest {
    private LibraryApp app() {
        LibraryApp app = (LibraryApp) InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
        assertEquals("ru.homebooks.library.testbed", app.getPackageName()); return app;
    }
    private static Object get(Object target, String name) {
        try { Field field = target.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(target); }
        catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }
    private static void call(Object target, String name) {
        try { Method method = target.getClass().getDeclaredMethod(name); method.setAccessible(true); method.invoke(target); }
        catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }
    private static void waitFor(ActivityScenario<AddBookActivity> scenario, boolean editing) throws Exception {
        AtomicBoolean ready = new AtomicBoolean(); long until = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < until) {
            scenario.onActivity(activity -> ready.set(!Boolean.TRUE.equals(get(activity, "busy"))
                && Boolean.TRUE.equals(get(activity, "editMode")) == editing));
            if (ready.get()) return; Thread.sleep(20);
        }
        fail("Card did not finish its operation");
    }

    @Test public void queuedSaveSurvivesRecreationAndReturnsToTheSavedCard() throws Exception {
        LibraryApp app = app(); Book book = new Book("", "Original", "", 42);
        app.io.submit(() -> app.store.save(book)).get();
        CountDownLatch blocked = new CountDownLatch(1), release = new CountDownLatch(1);
        try (ActivityScenario<AddBookActivity> scenario = ActivityScenario.launch(new Intent(app, AddBookActivity.class).putExtra("isbn", book.id))) {
            waitFor(scenario, false);
            scenario.onActivity(activity -> { call(activity, "beginBookEdit"); ((EditText) get(activity, "title")).setText("Edited"); });
            app.io.execute(() -> { blocked.countDown(); try { release.await(5, TimeUnit.SECONDS); } catch (InterruptedException error) { Thread.currentThread().interrupt(); } });
            assertTrue(blocked.await(2, TimeUnit.SECONDS));
            scenario.onActivity(activity -> { call(activity, "save"); assertTrue((Boolean) get(activity, "busy")); });
            scenario.recreate();
            scenario.onActivity(activity -> assertTrue((Boolean) get(activity, "busy")));
            release.countDown(); waitFor(scenario, false);
            assertEquals("Edited", app.io.submit(() -> app.store.find(book.id)).get().title);
            scenario.onActivity(activity -> {
                assertEquals("Edited", get(activity, "draftTitle"));
                assertFalse(((BookCardOperation) get(activity, "saveOperation")).pending());
            });
        } finally { release.countDown(); app.io.submit(() -> app.store.delete(Collections.singleton(book.id))).get(); }
    }

    @Test public void failedSaveAfterRecreationKeepsTheEditableDraft() throws Exception {
        LibraryApp app = app(); Book book = new Book("", "Original", "", 42);
        app.io.submit(() -> app.store.save(book)).get();
        CountDownLatch blocked = new CountDownLatch(1), release = new CountDownLatch(1);
        try (ActivityScenario<AddBookActivity> scenario = ActivityScenario.launch(new Intent(app, AddBookActivity.class).putExtra("isbn", book.id))) {
            waitFor(scenario, false);
            scenario.onActivity(activity -> {
                call(activity, "beginBookEdit"); ((EditText) get(activity, "title")).setText("Draft");
                try { Field field = activity.getClass().getDeclaredField("draftSeriesId"); field.setAccessible(true); field.set(activity, Long.MAX_VALUE); }
                catch (ReflectiveOperationException error) { throw new AssertionError(error); }
            });
            app.io.execute(() -> { blocked.countDown(); try { release.await(5, TimeUnit.SECONDS); } catch (InterruptedException error) { Thread.currentThread().interrupt(); } });
            assertTrue(blocked.await(2, TimeUnit.SECONDS));
            scenario.onActivity(activity -> call(activity, "save")); scenario.recreate();
            release.countDown(); waitFor(scenario, true);
            assertEquals("Original", app.io.submit(() -> app.store.find(book.id)).get().title);
            scenario.onActivity(activity -> assertEquals("Draft", ((EditText) get(activity, "title")).getText().toString()));
        } finally { release.countDown(); app.io.submit(() -> app.store.delete(Collections.singleton(book.id))).get(); }
    }

    @Test public void newBookSaveSurvivesRecreationWithoutCreatingDuplicates() throws Exception {
        LibraryApp app = app();
        String[] id = {null};
        CountDownLatch blocked = new CountDownLatch(1), release = new CountDownLatch(1);
        try (ActivityScenario<AddBookActivity> scenario = ActivityScenario.launch(new Intent(app, AddBookActivity.class))) {
            scenario.onActivity(activity -> {
                android.view.View root = activity.getWindow().getDecorView();
                find(root, "Добавить без ISBN").performClick();
                id[0] = (String) get(activity, "isbn");
                ((EditText) get(activity, "title")).setText("New book after rotation");
            });
            app.io.execute(() -> { blocked.countDown(); try { release.await(10, TimeUnit.SECONDS); } catch (InterruptedException error) { Thread.currentThread().interrupt(); } });
            assertTrue(blocked.await(2, TimeUnit.SECONDS));
            scenario.onActivity(activity -> call(activity, "save"));
            scenario.recreate();
            scenario.onActivity(activity -> assertTrue((Boolean) get(activity, "busy")));
            release.countDown();
            app.io.submit(() -> {}).get(5, TimeUnit.SECONDS);
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            assertEquals("New book after rotation", app.io.submit(() -> app.store.find(id[0])).get().title);
            assertEquals(1, app.io.submit(() -> app.store.all().stream().filter(book -> book.id.equals(id[0])).count()).get().longValue());
            long until=System.currentTimeMillis()+5000;
            while(scenario.getState()!=androidx.lifecycle.Lifecycle.State.DESTROYED&&System.currentTimeMillis()<until)Thread.sleep(20);
            assertEquals(androidx.lifecycle.Lifecycle.State.DESTROYED,scenario.getState());
        } finally {
            release.countDown();
            if(id[0]!=null)app.io.submit(() -> app.store.delete(Collections.singleton(id[0]))).get();
        }
    }

    private static android.view.View find(android.view.View root,String label){
        if(root instanceof android.widget.TextView&&label.contentEquals(((android.widget.TextView)root).getText()))return root;
        if(root instanceof android.view.ViewGroup){android.view.ViewGroup group=(android.view.ViewGroup)root;for(int i=0;i<group.getChildCount();i++){android.view.View found=find(group.getChildAt(i),label);if(found!=null)return found;}}
        return null;
    }
}
