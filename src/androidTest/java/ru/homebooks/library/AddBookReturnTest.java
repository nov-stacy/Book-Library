package ru.homebooks.library;

import android.app.Instrumentation;
import android.content.Intent;
import android.os.ParcelFileDescriptor;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.concurrent.FutureTask;
import org.junit.Test;
import static org.junit.Assert.*;

/** Returning from an unfinished addition keeps the method chooser inside the add flow. QA only. */
public class AddBookReturnTest {
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();

    private LibraryApp app() {
        LibraryApp app = (LibraryApp) instrumentation.getTargetContext().getApplicationContext();
        assertEquals("ru.homebooks.library.testbed", app.getPackageName());
        return app;
    }

    @Test public void backFromBlankBookAndManualIsbnReturnsToMethods() throws Exception {
        try (ActivityScenario<AddBookActivity> scenario = ActivityScenario.launch(new Intent(app(), AddBookActivity.class))) {
            scenario.onActivity(activity -> {
                click(activity, "Добавить без ISBN");
                activity.getOnBackPressedDispatcher().onBackPressed();
                assertMethods(activity);
                click(activity, "Ввести ISBN вручную");
                ((EditText) get(activity, "isbnInput")).setText("9780306406157");
                View back = description(activity.getWindow().getDecorView(), "Назад");
                assertNotNull(back);
                back.performClick();
                assertMethods(activity);
            });
            scenario.recreate();
            scenario.onActivity(AddBookReturnTest::assertMethods);
        }
    }

    @Test public void closeBlankBookReturnsToMethodsAndBackFromMethodsExits() {
        try (ActivityScenario<AddBookActivity> scenario = ActivityScenario.launch(new Intent(app(), AddBookActivity.class))) {
            scenario.onActivity(activity -> {
                click(activity, "Добавить без ISBN");
                View close = description(activity.getWindow().getDecorView(), "Закрыть");
                assertNotNull(close);
                close.performClick();
                assertMethods(activity);
                activity.getOnBackPressedDispatcher().onBackPressed();
                assertTrue(activity.isFinishing());
            });
        }
    }

    @Test public void authorWithoutTitleIsProtectedAndDiscardReturnsToMethods() throws Exception {
        try (ActivityScenario<AddBookActivity> scenario = ActivityScenario.launch(new Intent(app(), AddBookActivity.class))) {
            scenario.onActivity(activity -> {
                click(activity, "Добавить без ISBN");
                ((EditText) get(activity, "author")).setText("Автор черновика");
                activity.getOnBackPressedDispatcher().onBackPressed();
            });
            dialogAction("Продолжить редактирование");
            scenario.onActivity(activity -> {
                assertEquals("Автор черновика", ((EditText) get(activity, "author")).getText().toString());
                assertNotNull(get(activity, "isbn"));
                activity.getOnBackPressedDispatcher().onBackPressed();
            });
            dialogAction("Не сохранять");
            scenario.onActivity(activity -> {
                assertMethods(activity);
                click(activity, "Добавить без ISBN");
                assertEquals("", ((EditText) get(activity, "author")).getText().toString());
            });
        }
    }

    @Test public void propertiesWithoutTitleAreProtectedAndDoNotLeakToNextBook() throws Exception {
        try (ActivityScenario<AddBookActivity> scenario = ActivityScenario.launch(new Intent(app(), AddBookActivity.class))) {
            scenario.onActivity(activity -> {
                click(activity, "Добавить без ISBN");
                set(activity, "readingStatus", ReadingStatus.READ);
                set(activity, "draftTypeId", 123L);
                ((Set<String>) get(activity, "draftCollections")).add("456");
                activity.getOnBackPressedDispatcher().onBackPressed();
            });
            dialogAction("Не сохранять");
            scenario.onActivity(activity -> {
                assertMethods(activity);
                click(activity, "Добавить без ISBN");
                assertEquals(ReadingStatus.NONE, get(activity, "readingStatus"));
                assertNull(get(activity, "draftTypeId"));
                assertTrue(((Set<?>) get(activity, "draftCollections")).isEmpty());
            });
        }
    }

    @Test public void coverWithoutTitleIsProtectedAndDiscardDeletesItsDraft() throws Exception {
        LibraryApp app = app();
        File cover = File.createTempFile("return-test-cover-", ".jpg", app.getCacheDir());
        try (ActivityScenario<AddBookActivity> scenario = ActivityScenario.launch(new Intent(app, AddBookActivity.class))) {
            scenario.onActivity(activity -> {
                click(activity, "Добавить без ISBN");
                set(activity, "draftCoverPath", cover.getAbsolutePath());
                activity.getOnBackPressedDispatcher().onBackPressed();
            });
            dialogAction("Продолжить редактирование");
            assertTrue(cover.exists());
            scenario.onActivity(activity -> activity.getOnBackPressedDispatcher().onBackPressed());
            dialogAction("Не сохранять");
            app.io.submit(() -> {}).get();
            assertFalse(cover.exists());
            scenario.onActivity(AddBookReturnTest::assertMethods);
        } finally { cover.delete(); }
    }

    @Test public void cancellingBookLookupCancelsTaskAndRejectsLateResponse() {
        try (ActivityScenario<AddBookActivity> scenario = ActivityScenario.launch(new Intent(app(), AddBookActivity.class))) {
            scenario.onActivity(activity -> {
                click(activity, "Добавить без ISBN");
                int previous = (Integer) get(activity, "request");
                FutureTask<Void> lookup = new FutureTask<>(() -> null);
                set(activity, "networkTask", lookup);
                set(activity, "busy", true);
                call(activity, "editor");
                activity.getOnBackPressedDispatcher().onBackPressed();
                assertMethods(activity);
                assertTrue(lookup.isCancelled());
                assertNull(get(activity, "networkTask"));
                assertTrue((Integer) get(activity, "request") > previous);
                assertFalse((Boolean) call(activity, "active", new Class<?>[]{int.class}, previous));
            });
        }
    }

    @Test public void cancellingNormalScannerReturnsToMethods() throws Exception {
        LibraryApp app = app();
        try (ParcelFileDescriptor command = instrumentation.getUiAutomation().executeShellCommand(
            "pm grant ru.homebooks.library.testbed android.permission.CAMERA")) {
            try (java.io.InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(command)) { while (in.read() != -1) {} }
        }
        Instrumentation.ActivityMonitor monitor = instrumentation.addMonitor(ScanActivity.class.getName(), null, false);
        ScanActivity scanner = null;
        try (ActivityScenario<AddBookActivity> scenario = ActivityScenario.launch(new Intent(app, AddBookActivity.class))) {
            scenario.onActivity(activity -> click(activity, "Начать сканирование"));
            scanner = (ScanActivity) instrumentation.waitForMonitorWithTimeout(monitor, 5000);
            assertNotNull(scanner);
            ScanActivity opened = scanner;
            instrumentation.runOnMainSync(() -> opened.getOnBackPressedDispatcher().onBackPressed());
            instrumentation.waitForIdleSync();
            scenario.onActivity(AddBookReturnTest::assertMethods);
        } finally {
            instrumentation.removeMonitor(monitor);
            ScanActivity opened = scanner;
            if (opened != null) instrumentation.runOnMainSync(() -> { if (!opened.isDestroyed()) opened.finish(); });
        }
    }

    private static void assertMethods(AddBookActivity activity) {
        assertFalse(activity.isFinishing());
        assertNull(get(activity, "isbn"));
        assertFalse((Boolean) get(activity, "busy"));
        assertFalse((Boolean) get(activity, "continuous"));
        assertNotNull(text(activity.getWindow().getDecorView(), "Начать сканирование"));
        assertNotNull(text(activity.getWindow().getDecorView(), "Сканировать ISBN или ISSN без поиска"));
        assertNotNull(text(activity.getWindow().getDecorView(), "Добавить без ISBN"));
    }

    private void dialogAction(String label) throws Exception {
        long until = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < until) {
            android.view.accessibility.AccessibilityNodeInfo root = instrumentation.getUiAutomation().getRootInActiveWindow();
            if (root != null) for (android.view.accessibility.AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(label)) {
                if (label.contentEquals(node.getText())) {
                    assertTrue(node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK));
                    instrumentation.waitForIdleSync();
                    return;
                }
            }
            Thread.sleep(25);
        }
        fail("Missing dialog action: " + label);
    }

    private static void click(AddBookActivity activity, String label) {
        View view = text(activity.getWindow().getDecorView(), label);
        assertNotNull(label, view);
        assertTrue(view.performClick());
    }
    private static View text(View root, String label) {
        if (root instanceof TextView && label.contentEquals(((TextView) root).getText())) return root;
        if (root instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) root).getChildCount(); i++) {
            View found = text(((ViewGroup) root).getChildAt(i), label); if (found != null) return found;
        }
        return null;
    }
    private static View description(View root, String label) {
        if (root.getContentDescription() != null && label.contentEquals(root.getContentDescription())) return root;
        if (root instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) root).getChildCount(); i++) {
            View found = description(((ViewGroup) root).getChildAt(i), label); if (found != null) return found;
        }
        return null;
    }
    private static Object get(Object target, String name) {
        try { Field field = target.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(target); }
        catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }
    private static void set(Object target, String name, Object value) {
        try { Field field = target.getClass().getDeclaredField(name); field.setAccessible(true); field.set(target, value); }
        catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }
    private static void call(Object target, String name) { call(target, name, new Class<?>[0]); }
    private static Object call(Object target, String name, Class<?>[] types, Object... args) {
        try { Method method = target.getClass().getDeclaredMethod(name, types); method.setAccessible(true); return method.invoke(target, args); }
        catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }
}
