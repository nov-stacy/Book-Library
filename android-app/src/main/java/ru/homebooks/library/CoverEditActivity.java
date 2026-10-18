package ru.homebooks.library;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.lifecycle.ViewModelProvider;
import java.util.Locale;

/** Editing prepares a local cover draft; only the book editor writes to the library. */
public final class CoverEditActivity extends ComponentActivity {
    private CoverEditSession session;
    private CoverGeometry geometry = new CoverGeometry(), cropDraft;
    private int brightness, contrast, filter;
    private boolean cropping, renderedSource;
    private Bundle viewport;
    private LinearLayout root, content;
    private ImageView preview;
    private Bitmap previewBitmap;
    private CoverCropView cropView;
    private TextView cropSize, zoomValue;
    private SeekBar zoomSlider;
    private Button[] modeButtons, ratioButtons, filterButtons;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            geometry = restoreGeometry(state.getBundle("geometry"));
            brightness = state.getInt("brightness");
            contrast = state.getInt("contrast");
            filter = state.getInt("filter");
            cropping = state.getBoolean("cropping");
            if (cropping) cropDraft = restoreGeometry(state.getBundle("cropDraft"));
            viewport = state.getBundle("viewport");
        }
        session = new ViewModelProvider(this).get(CoverEditSession.class);
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { back(); }
        });
        render();
        session.changes.observe(this, value -> {
            if (isDestroyed() || isFinishing()) return;
            if (session.resultPath != null) {
                setResult(RESULT_OK, new Intent().putExtra("coverPath", session.takeResult())
                        .putExtra("bookId", getIntent().getStringExtra("bookId")));
                finish();
                return;
            }
            if (session.loaded && session.source == null) {
                toast(session.error == null ? "Не удалось открыть фотографию" : session.error);
                finish();
                return;
            }
            if (session.source != null && !renderedSource) render();
            EditorOperation.enable(root, session.source != null && !session.busy);
            if (session.error != null && !session.loading) { toast(session.error); session.error = null; }
        });
        session.load(getIntent().getStringExtra("imagePath"));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBundle("geometry", saveGeometry(geometry));
        state.putInt("brightness", brightness);
        state.putInt("contrast", contrast);
        state.putInt("filter", filter);
        state.putBoolean("cropping", cropping);
        if (cropDraft != null) state.putBundle("cropDraft", saveGeometry(cropDraft));
        if (cropView != null) { viewport = new Bundle(); cropView.saveViewport(viewport); }
        state.putBundle("viewport", viewport);
        super.onSaveInstanceState(state);
    }

    private static Bundle saveGeometry(CoverGeometry crop) {
        Bundle state = new Bundle();
        state.putFloatArray("points", crop.points.clone());
        state.putInt("rotation", crop.rotation);
        state.putInt("mode", crop.mode);
        state.putFloat("aspect", crop.aspect);
        return state;
    }
    private static CoverGeometry restoreGeometry(Bundle state) {
        CoverGeometry crop = new CoverGeometry();
        if (state == null || !CoverGeometry.validQuad(state.getFloatArray("points"))) return crop;
        System.arraycopy(state.getFloatArray("points"), 0, crop.points, 0, 8);
        int rotation = state.getInt("rotation"), mode = state.getInt("mode");
        crop.rotation = rotation >= 0 && rotation < 360 && rotation % 90 == 0 ? rotation : 0;
        crop.mode = mode == CoverGeometry.CORNERS ? mode : CoverGeometry.FREE;
        float aspect = state.getFloat("aspect");
        crop.aspect = Float.isFinite(aspect) && aspect >= 0 ? aspect : 0;
        return crop;
    }

    private void render() {
        releaseViews();
        renderedSource = session.source != null;
        root = Ui.column(this);
        root.setBackgroundColor(Ui.PAPER);
        setContentView(root);
        Ui.insets(root);
        root.addView(Ui.toolbar(this, cropping ? "Обрезка" : "Обложка", this::back));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        content = Ui.column(this);
        content.setPadding(dp(16), 0, dp(16), dp(8));
        scroll.addView(content);
        if (cropping && session.source != null) cropScreen(scroll); else editorScreen(scroll);
        LinearLayout footer = Ui.column(this);
        footer.setPadding(dp(16), dp(8), dp(16), dp(8));
        Button cancel = secondary("Отмена", null, cropping ? () -> leaveCrop(false) : this::back);
        Button done = Ui.primary(this, cropping ? "Применить" : "Готово", cropping ? () -> leaveCrop(true) : this::apply);
        footer.addView(Ui.actionPair(this, done, cancel));
        root.addView(footer);
        EditorOperation.enable(root, session.source != null && !session.busy);
    }

    private void editorScreen(ScrollView scroll) {
        preview = new ImageView(this);
        preview.setContentDescription("Предпросмотр обложки");
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setBackground(Ui.round(Ui.TINT, this));
        preview.setClipToOutline(true);
        LinearLayout.LayoutParams imageParams = new LinearLayout.LayoutParams(-1, dp(258));
        content.addView(preview, imageParams);
        Ui.gap(content, 12);
        Ui.AdaptiveRow tools = new Ui.AdaptiveRow(this, false);
        tools.addView(secondary("Обрезать", "crop", this::enterCrop));
        tools.addView(secondary("Повернуть", "refresh", () -> {
            if (!ready()) return;
            geometry.rotateClockwise();
            refreshPreview();
        }));
        content.addView(tools);
        Ui.gap(content, 20);
        content.addView(Ui.text(this, "Фильтр", 15));
        Ui.gap(content, 8);
        filterButtons = segments(content, new String[]{"Оригинал", "Ч/б", "Тёплый"}, index -> {
            filter = index;
            refreshColors();
        });
        adjustment("Яркость", brightness, value -> { brightness = value; refreshColors(); });
        adjustment("Контраст", contrast, value -> { contrast = value; refreshColors(); });
        Ui.gap(content, 14);
        Button reset = Ui.quietAction(this, "Сбросить изменения", "refresh", () -> {
            if (!ready()) return;
            geometry = new CoverGeometry();
            brightness = contrast = filter = 0;
            render();
        });
        reset.setGravity(Gravity.CENTER);
        content.addView(reset, new LinearLayout.LayoutParams(-1, -2));
        shrinkImage(scroll, imageParams, preview, 180);
        refreshPreview();
    }

    private void cropScreen(ScrollView scroll) {
        modeButtons = segments(content, new String[]{"Свободная рамка", "Четыре угла"}, index -> {
            cropDraft.setMode(index);
            cropView.geometryChanged(false);
        });
        Ui.gap(content, 16);
        cropView = new CoverCropView(this, session.source, cropDraft, colors());
        cropView.setBackground(Ui.round(Ui.TINT, this));
        cropView.setClipToOutline(true);
        LinearLayout.LayoutParams imageParams = new LinearLayout.LayoutParams(-1, dp(350));
        content.addView(cropView, imageParams);
        Ui.gap(content, 16);
        LinearLayout formats = new LinearLayout(this);
        formats.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout ratios = Ui.column(this);
        ratioButtons = segments(ratios, new String[]{"Свободно", "1:1", "4:5"}, index -> {
            float ratio = index == 0 ? 0 : index == 1 ? 1 : cropDraft.aspect > 1.01f ? 1.25f : .8f;
            cropDraft.setAspect(ratio, cropDraft.imageAspect(session.source.getWidth(), session.source.getHeight()));
            cropView.geometryChanged(false);
        });
        formats.addView(ratios, new LinearLayout.LayoutParams(0, -2, 1));
        ImageButton turn = Ui.iconButton(this, "refresh", "Повернуть на 90 градусов", () -> {
            cropDraft.rotateClockwise();
            cropView.geometryChanged(true);
        });
        turn.setBackground(new RippleDrawable(ColorStateList.valueOf(0x14735081), Ui.surface(this, Color.WHITE, Ui.LINE, 12), null));
        LinearLayout.LayoutParams turnParams = new LinearLayout.LayoutParams(dp(48), dp(48));
        turnParams.setMarginStart(dp(8));
        formats.addView(turn, turnParams);
        content.addView(formats);
        Ui.gap(content, 16);
        LinearLayout dimensions = new LinearLayout(this);
        dimensions.addView(Ui.muted(this, "Размер кадра", 13), new LinearLayout.LayoutParams(0, -2, 1));
        cropSize = Ui.muted(this, "", 13);
        dimensions.addView(cropSize);
        content.addView(dimensions);
        Ui.gap(content, 20);
        LinearLayout zoomHeader = new LinearLayout(this);
        zoomHeader.addView(Ui.text(this, "Приближение", 15), new LinearLayout.LayoutParams(0, -2, 1));
        zoomValue = Ui.muted(this, "1,0×", 13);
        zoomHeader.addView(zoomValue);
        content.addView(zoomHeader);
        zoomSlider = slider("Приближение для точной обрезки", 200, 0);
        content.addView(zoomSlider, new LinearLayout.LayoutParams(-1, dp(48)));
        zoomSlider.setOnSeekBarChangeListener(new SliderListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean user) {
                if (user) { cropView.setZoom(1 + progress / 100f); refreshCropControls(); }
            }
        });
        cropView.setOnChangeListener(this::refreshCropControls);
        cropView.restoreViewport(viewport);
        cropView.geometryChanged(false);
        shrinkImage(scroll, imageParams, cropView, 220);
    }

    /** Keeps the image large while allowing the complete form to scroll on small/large-font screens. */
    private void shrinkImage(ScrollView scroll, LinearLayout.LayoutParams params, View image, int minimum) {
        scroll.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
            int overflow = content.getMeasuredHeight() - (b - t);
            if (b > t && overflow > 0) {
                int height = Math.max(dp(minimum), params.height - overflow);
                if (height < params.height) { params.height = height; image.setLayoutParams(params); }
            }
        });
    }

    private interface Choice { void selected(int index); }
    private Button[] segments(LinearLayout parent, String[] names, Choice selected) {
        Ui.AdaptiveRow row = new Ui.AdaptiveRow(this, false);
        row.minimumHorizontalWidth = 0;
        row.setPadding(dp(4), dp(4), dp(4), dp(4));
        row.setBackground(Ui.round(Ui.TINT, this));
        Button[] buttons = new Button[names.length];
        for (int i = 0; i < names.length; i++) {
            int index = i;
            Button button = secondary(names[i], null, () -> selected.selected(index));
            button.setTextSize(14);
            button.setPadding(dp(7), dp(8), dp(7), dp(8));
            buttons[i] = button;
            row.addView(button);
        }
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return buttons;
    }
    private void select(Button button, boolean selected) {
        button.setSelected(selected);
        button.setTextColor(selected ? Ui.INK : Ui.MUTED);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x14735081),
                Ui.surface(this, selected ? Color.WHITE : Ui.TINT, selected ? Ui.LINE : Ui.TINT, 9), null));
        button.setContentDescription(button.getText() + (selected ? ", выбран" : ", не выбран"));
    }
    private interface Adjustment { void changed(int value); }
    private void adjustment(String label, int initial, Adjustment adjustment) {
        Ui.gap(content, 20);
        LinearLayout header = new LinearLayout(this);
        header.addView(Ui.text(this, label, 15), new LinearLayout.LayoutParams(0, -2, 1));
        TextView value = Ui.muted(this, signed(initial), 13);
        header.addView(value);
        content.addView(header);
        SeekBar slider = slider(label, 200, initial + 100);
        content.addView(slider, new LinearLayout.LayoutParams(-1, dp(48)));
        slider.setOnSeekBarChangeListener(new SliderListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean user) {
                int adjusted = progress - 100;
                value.setText(signed(adjusted));
                adjustment.changed(adjusted);
            }
        });
    }
    private SeekBar slider(String description, int maximum, int initial) {
        SeekBar slider = new SeekBar(this);
        slider.setMax(maximum);
        slider.setProgress(initial);
        slider.setContentDescription(description);
        slider.setProgressTintList(ColorStateList.valueOf(Ui.GREEN));
        slider.setThumbTintList(ColorStateList.valueOf(Ui.GREEN));
        slider.setProgressBackgroundTintList(ColorStateList.valueOf(Ui.LINE));
        slider.setMinimumHeight(dp(48));
        return slider;
    }
    private abstract static class SliderListener implements SeekBar.OnSeekBarChangeListener {
        public void onStartTrackingTouch(SeekBar bar) {}
        public void onStopTrackingTouch(SeekBar bar) {}
    }
    private Button secondary(String title, String icon, Runnable action) {
        Button button = Ui.outlinedAction(this, title, action);
        button.setGravity(Gravity.CENTER);
        if (icon != null) Ui.withIcon(this, button, icon, Ui.GREEN);
        return button;
    }
    private void refreshPreview() {
        if (session.source == null || preview == null) return;
        preview.setImageDrawable(null);
        if (previewBitmap != null) previewBitmap.recycle();
        previewBitmap = CoverRenderer.apply(session.source, geometry);
        preview.setImageBitmap(previewBitmap);
        refreshColors();
    }
    private ColorMatrixColorFilter colors() { return new ColorMatrixColorFilter(CoverAdjustments.matrix(brightness, contrast, filter)); }
    private void refreshColors() {
        if (preview != null) preview.setColorFilter(colors());
        if (filterButtons != null) for (int i = 0; i < filterButtons.length; i++) select(filterButtons[i], i == filter);
    }
    private void refreshCropControls() {
        for (int i = 0; i < modeButtons.length; i++) select(modeButtons[i], i == cropDraft.mode);
        ratioButtons[0].setText(cropDraft.mode == CoverGeometry.CORNERS ? "По обложке" : "Свободно");
        ratioButtons[2].setText(cropDraft.aspect > 1.01f ? "5:4" : "4:5");
        for (int i = 0; i < ratioButtons.length; i++) select(ratioButtons[i],
                i == 0 ? cropDraft.aspect == 0 : i == 1 ? cropDraft.aspect == 1 : cropDraft.aspect > 0 && cropDraft.aspect != 1);
        int[] size = cropDraft.dimensions(session.source.getWidth(), session.source.getHeight());
        float scale = Math.min(1f, 1024f / Math.max(size[0], size[1]));
        cropSize.setText(Math.max(1, Math.round(size[0] * scale)) + " × " + Math.max(1, Math.round(size[1] * scale)));
        zoomSlider.setProgress(Math.round((cropView.getZoom() - 1) * 100));
        zoomValue.setText(String.format(Locale.forLanguageTag("ru"), "%.1f×", cropView.getZoom()));
    }
    private void enterCrop() {
        if (!ready()) return;
        cropDraft = geometry.copy();
        cropping = true;
        viewport = null;
        render();
    }
    private void leaveCrop(boolean apply) {
        if (!ready()) return;
        if (apply) geometry = cropDraft.copy();
        cropping = false;
        cropDraft = null;
        viewport = null;
        render();
    }
    private void apply() { if (ready()) session.save(geometry, brightness, contrast, filter); }
    private void back() {
        if (session.busy) return;
        if (cropping) leaveCrop(false); else finish();
    }
    private boolean ready() { return session.source != null && !session.busy; }
    static Bitmap transformed(Bitmap bitmap, float[] points) {
        CoverGeometry crop = new CoverGeometry();
        if (!CoverCrop.valid(points)) throw new IllegalArgumentException("Invalid crop");
        System.arraycopy(points, 0, crop.points, 0, 8);
        return CoverRenderer.apply(bitmap, crop);
    }
    private void releaseViews() {
        if (cropView != null) { cropView.release(); cropView = null; }
        if (preview != null) { preview.setImageDrawable(null); preview = null; }
        if (previewBitmap != null) { previewBitmap.recycle(); previewBitmap = null; }
        modeButtons = ratioButtons = filterButtons = null;
    }
    @Override protected void onDestroy() { releaseViews(); super.onDestroy(); }
    private int dp(int value) { return Ui.dp(this, value); }
    private static String signed(int value) { return value > 0 ? "+" + value : Integer.toString(value); }
    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); }
}
