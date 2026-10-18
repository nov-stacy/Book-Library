package ru.homebooks.library;

import android.app.Application;
import android.graphics.*;
import android.os.Handler;
import android.os.Looper;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;
import java.io.*;

/** Owns bitmaps and cache files until background work ends, including across recreation. */
public final class CoverEditSession extends AndroidViewModel {
    final MutableLiveData<Integer> changes = new MutableLiveData<>(0);
    Bitmap source;
    boolean busy, loading, loaded, closed, transferred;
    String resultPath, error;
    private File input;
    private int jobs;
    private final Handler main = new Handler(Looper.getMainLooper());

    public CoverEditSession(Application application) { super(application); }
    private void changed() { changes.setValue(changes.getValue() + 1); }

    void load(String path) {
        if (loading || loaded) return;
        loading = busy = true;
        jobs++;
        LibraryApp app = getApplication();
        app.io.execute(() -> {
            Bitmap decoded = null;
            File valid = null;
            try {
                File file = new File(path);
                if (!file.getCanonicalPath().startsWith(app.getCacheDir().getCanonicalPath() + File.separator)) throw new IOException();
                valid = file;
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(file.getAbsolutePath(), options);
                if (options.outWidth <= 0 || options.outHeight <= 0) throw new IOException();
                options.inSampleSize = 1;
                while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 2048) options.inSampleSize *= 2;
                options.inJustDecodeBounds = false;
                options.inPreferredConfig = Bitmap.Config.ARGB_8888;
                decoded = BitmapFactory.decodeFile(file.getAbsolutePath(), options);
                if (decoded == null) throw new IOException();
            } catch (Exception e) { errorOnMain("Не удалось открыть фотографию"); }
            Bitmap ready = decoded;
            File readyFile = valid;
            main.post(() -> {
                jobs--;
                input = readyFile;
                source = ready;
                loaded = true;
                loading = busy = false;
                if (closed) cleanup(); else changed();
            });
        });
    }

    void save(CoverGeometry geometry, int brightness, int contrast, int filter) {
        if (busy || source == null || resultPath != null) return;
        CoverGeometry snapshot = geometry.copy();
        Bitmap original = source;
        float[] colors = CoverAdjustments.matrix(brightness, contrast, filter);
        busy = true;
        error = null;
        jobs++;
        changed();
        LibraryApp app = getApplication();
        app.io.execute(() -> {
            File file = null;
            Bitmap cropped = null, output = null;
            String failure = null;
            try {
                cropped = CoverRenderer.apply(original, snapshot);
                output = Bitmap.createBitmap(cropped.getWidth(), cropped.getHeight(), Bitmap.Config.ARGB_8888);
                Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                paint.setColorFilter(new ColorMatrixColorFilter(colors));
                new Canvas(output).drawBitmap(cropped, 0, 0, paint);
                file = File.createTempFile("book-cover-edited-", ".jpg", app.getCacheDir());
                try (OutputStream out = new FileOutputStream(file)) {
                    if (!output.compress(Bitmap.CompressFormat.JPEG, 94, out)) throw new IOException();
                }
            } catch (Exception e) {
                if (file != null) file.delete();
                file = null;
                failure = "Не удалось сохранить обложку. Попробуйте ещё раз.";
            } finally {
                if (cropped != null) cropped.recycle();
                if (output != null) output.recycle();
            }
            File ready = file;
            String message = failure;
            main.post(() -> {
                jobs--;
                busy = false;
                resultPath = ready == null ? null : ready.getAbsolutePath();
                error = message;
                if (closed) cleanup(); else changed();
            });
        });
    }

    private void errorOnMain(String message) { main.post(() -> error = message); }
    String takeResult() { transferred = true; return resultPath; }
    @Override protected void onCleared() { closed = true; cleanup(); }
    private void cleanup() {
        if (jobs != 0) return;
        if (source != null) { source.recycle(); source = null; }
        if (input != null) input.delete();
        if (!transferred && resultPath != null) new File(resultPath).delete();
    }
}
