package ru.homebooks.library;

import android.app.Activity;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.view.ViewGroup;
import org.json.JSONTokener;
import org.json.JSONException;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

/** Reads the rendered Google page, including its JavaScript-generated search results. */
final class LocalGoogleBrowser {
    private final Activity activity;
    LocalGoogleBrowser(Activity activity) { this.activity = activity; }

    String read(String address) throws IOException {
        CompletableFuture<String> result = new CompletableFuture<>();
        AtomicReference<WebView> view = new AtomicReference<>();
        activity.runOnUiThread(() -> {
            if (result.isDone() || activity.isFinishing()) { result.completeExceptionally(new IOException("Экран поиска закрыт.")); return; }
            WebView browser = new WebView(activity);
            view.set(browser);
            browser.getSettings().setJavaScriptEnabled(true);
            browser.getSettings().setDomStorageEnabled(true);
            browser.getSettings().setAllowFileAccess(false);
            browser.getSettings().setAllowContentAccess(false);
            activity.addContentView(browser, new ViewGroup.LayoutParams(-1, -1));
            long readyDeadline = android.os.SystemClock.elapsedRealtime() + 20000;
            browser.setWebViewClient(new WebViewClient() {
                private String previousText = "";
                private long unchangedSince;
                private boolean scrolled;
                @Override public void onPageFinished(WebView web, String url) {
                    capture(web);
                }
                private void capture(WebView web) {
                    if (result.isDone()) return;
                    web.evaluateJavascript("document.documentElement.outerHTML", encoded -> {
                        try {
                            Object value = new JSONTokener(encoded).nextValue();
                            if (!(value instanceof String)) { result.completeExceptionally(new IOException("Google не вернул страницу поиска.")); return; }
                            String html = (String) value;
                            try {
                                String text = LocalGoogleBookSearch.visibleResults(html);
                                long now = android.os.SystemClock.elapsedRealtime();
                                if (!scrolled) { scrolled = true; web.evaluateJavascript("window.scrollTo(0,document.body.scrollHeight)", null); }
                                if (!text.equals(previousText)) { previousText = text; unchangedSince = now; }
                                if (now - unchangedSince >= 1000 || now >= readyDeadline) result.complete(html);
                                else web.postDelayed(() -> capture(web), 250);
                            } catch (IOException loading) {
                                if (android.os.SystemClock.elapsedRealtime() >= readyDeadline) result.complete(html);
                                else web.postDelayed(() -> capture(web), 250);
                            }
                        } catch (JSONException e) { result.completeExceptionally(new IOException("Не удалось прочитать результаты Google.", e)); }
                    });
                }
                @Override public void onReceivedError(WebView web, WebResourceRequest request, WebResourceError error) {
                    if (request.isForMainFrame()) result.completeExceptionally(new IOException("Не удалось открыть Google: " + error.getDescription()));
                }
            });
            browser.loadUrl(address);
        });
        try { return result.get(25, TimeUnit.SECONDS); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new InterruptedIOException("Поиск отменён."); }
        catch (TimeoutException e) { throw new IOException("Google не ответил вовремя.", e); }
        catch (ExecutionException e) { throw new IOException(e.getCause()); }
        finally {
            result.cancel(false);
            activity.runOnUiThread(() -> {
                WebView browser = view.get();
                if (browser == null) return;
                browser.stopLoading();
                if (browser.getParent() instanceof ViewGroup) ((ViewGroup) browser.getParent()).removeView(browser);
                browser.destroy();
            });
        }
    }
}
